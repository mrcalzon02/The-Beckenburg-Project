package org.beckenburg;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Host-authoritative TCP LAN case with room mode and physically validated 3D hunter mode.
 * A socket is bound to one seat; remote peers cannot submit a Source or authoritative damage.
 */
public final class LanHost implements AutoCloseable {
    private ProfileStore campaignProfile;
    private ProfileStore freePlayProfile;
    private ProfileStore inventoryProfile(){return campaignProfile!=null?campaignProfile:freePlayProfile;}
    public void configureFreePlay(ProfileStore profile){
        synchronized(mutex){
            if(everStarted||connected()>0)throw new IllegalStateException("Fresh host required");
            freePlayProfile=Objects.requireNonNull(profile);
            equipment[0].configureCampaign(profile);
            for(var kind:FieldSupplies.Kind.values())for(var tier:FieldSupplies.Tier.values())
                supplies[0].setStock(kind,tier,profile.supplyCount(kind,tier));
        }
    }
    private CampaignStory.Chapter campaignChapter;
    private int deployedMembers;
    private final java.util.List<CampaignGuestBot> campaignBots=new ArrayList<>();
    private ContractRewards.Settlement pendingCampaignSettlement;
    private final ServerSocket listener;
    private final int tickPeriodMillis;
    private final hbnet.Hbnet.Server secureTransport;
    private final boolean consoleAuthorityOnly;
    private final Semaphore transportSlots=new Semaphore(16);
    private final Set<Socket> transports=ConcurrentHashMap.newKeySet();
    public void configureCampaign(ProfileStore profile,CampaignStory.Chapter chapter){
        synchronized(mutex){
            if(everStarted||connected()>0||ownerJoinSecret==null||ownerSeat!=0)
                throw new IllegalStateException("Campaign requires a fresh hunter-owned host");
            if(!profile.campaignChapter(chapter.ordinal()).equals(chapter)
                    ||map.site()!=SiteCatalog.mapFor(chapter.map())||ghostType!=chapter.ghost())
                throw new IllegalArgumentException("Campaign assignment mismatch");
            campaignProfile=Objects.requireNonNull(profile);campaignChapter=chapter;
            // The host owns the campaign supply stock. Guests do not import their saves.
            for(int i=0;i<HUNTERS;i++){supplies[i].resetCredits(0);equipment[i].configureCampaign(profile);}
            for(var kind:FieldSupplies.Kind.values())for(var tier:FieldSupplies.Tier.values())
                supplies[0].setStock(kind,tier,profile.supplyCount(kind,tier));
            mission.configureHardEvidence(contract.evidenceLevel(),CampaignStory.missionSeed(profile.storySeed(),chapter.ordinal()));
        }
    }
    /** Fill remaining ordinary seats only after every human is ready. Never exceeds six. */
    public void prepareCampaignBots(int requested)throws IOException{
        int count;
        synchronized(mutex){
            if(campaignProfile==null||everStarted)throw new IllegalStateException("Campaign lobby required");
            if(!campaignBots.isEmpty())return;
            if(requested<0||requested>campaignProfile.missionHires())throw new IllegalArgumentException("Unreserved hires");
            int humans=0;
            for(int i=0;i<HUNTERS;i++)if(seats[i]!=null){
                if(!seats[i].ready)throw new IllegalArgumentException("Ready all human hunters first");humans++;
            }
            if(seats[0]==null)throw new IllegalStateException("Host must join first");
            count=Math.min(requested,6-humans);
        }
        // No socket handshakes while holding the simulation lock.
        try{
            for(int n=0;n<count;n++){
                CampaignGuestBot bot=new CampaignGuestBot(port(),"Hired Hunter "+(n+1),
                    lobbyPassword,map.site(),n+1,tickPeriodMillis);
                try{bot.issueSpecialistTool(campaignProfile,n+1);}
                catch(IOException|RuntimeException failure){bot.close();throw failure;}
                int seat=bot.seat();
                synchronized(mutex){if(closed){bot.close();throw new IOException("Lobby closed while preparing team");}seats[seat].ready=true;campaignBots.add(bot);broadcastLobby();}
            }
        }catch(IOException|RuntimeException failure){
            for(var bot:campaignBots)bot.close();campaignBots.clear();throw failure;
        }
    }
    /** Developer-only local snapshots, never an untrusted network endpoint. */
    java.util.List<CampaignGuestBot.LocalDiagnostic> devCampaignBotDiagnostics(){
        synchronized(mutex){
            return campaignBots.stream().map(CampaignGuestBot::localDiagnostic).toList();
        }
    }
    /** Failed disk saves remain retryable from the owning lobby until saved. */
    public boolean retryCampaignSettlement()throws IOException{
        synchronized(mutex){
            if(pendingCampaignSettlement==null)return false;
            var role=InvestigationSession.Role.valueOf(mission.discipline(0).name());
            campaignProfile.settleCoop(campaignChapter,pendingCampaignSettlement,deployedMembers,tick,role);
            pendingCampaignSettlement=null;
            notifyAllPeers(CastleRelations.hostView(campaignProfile).frame());
            return true;
        }
    }
    /** UDP media socket on the same numeric port as TCP. LAN-only, not encrypted. */
    private final LanVoiceRelay voice;
    private final ExecutorService workers=Executors.newCachedThreadPool(r->{Thread t=new Thread(r,"beckenburg-lan-peer");t.setDaemon(true);return t;});
    private final ScheduledExecutorService clock=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"beckenburg-lan-tick");t.setDaemon(true);return t;});
    private final Object mutex=new Object();
    /** Explicit local opt-in; never expose host contention or session telemetry over LAN. */
    private final LanHostLockTelemetry hostLockTelemetry=
        new LanHostLockTelemetry(Boolean.getBoolean("beckenburg.host.lockProfile"));
    private int lastLockLogTick=-1;
    LanHostLockTelemetry.Snapshot devHostLockSnapshot(){return hostLockTelemetry.snapshot();}
    private int lastRealtimeApparitionTick=-1;
    /** Preserve exact host-owned hearing, but avoid redundant 50Hz updates. */
    private void sendGhostListening(Peer peer,boolean heartbeat){
        boolean listening=ghostPose.listening(tick);
        if(peer.hearingFeed.send(listening,heartbeat))
            reply(peer,"GLISTEN|"+(listening?1:0)+"|"+tick);
    }
    private static final int HUNTERS=6,GHOST_SEAT=HUNTERS;
    private final Peer[] seats=new Peer[HUNTERS+1];
    private final Reservation[] reserved=new Reservation[HUNTERS+1];
    private static final java.security.SecureRandom RESUME_RANDOM=new java.security.SecureRandom();
    private int reconnectGraceSeconds=120;
    private String lobbyPassword="";
    private boolean lobbyLocked;
    private final int[] hunterRooms=new int[HUNTERS];
    private final long[] hunterSequences=new long[HUNTERS];
    private final HouseMap map;
    private final HouseEncounter houseEncounter;
    private final PinesRegisterEncounter pinesRegister;
    private final RoomLighting lights=new RoomLighting();
    private final AmbientSanity ambientSanity=new AmbientSanity();
    private final LanWorld world;
    private final LanGhostSpatial ghostPose;
    /** Persistent independently simulated AI sister whenever this case is Twins. */
    private final TwinCompanionAi twinCompanion;
    private final GhostDomain ghost;
    private final GhostActionCadence actionCadence;
    private final LanCase mission;
    private final LanEvidenceJournal casefile=new LanEvidenceJournal();
    /** One reply per actual host vocal event per hunter; scans cannot replay proof. */
    private final int[] lastSpiritReplyEventTick={-1,-1,-1,-1,-1,-1};
    /** Host-only audit of actual inflicted damage, never a LAN or ghost AI frame. */
    private final ArrayDeque<DevAdminSnapshot.CombatEvent> devCombatEvents=new ArrayDeque<>();

    private final GhostWriting writingBook=new GhostWriting();
    /** Persistent placement from real hunter coordinates, never supplied by clients. */
    private record SensorStation(String id,int room,double x,double z){}
    private final Map<Integer,SensorStation> sensorStations=new HashMap<>();
    private final VanSensorStations vanSensors=new VanSensorStations();
    private final FieldSensorDetection fieldDetectors=new FieldSensorDetection();
    private final Map<Integer,String> latestSensorReadings=new HashMap<>();
    private final VanTripods tripods=new VanTripods();
    private final LanPortableLights portableLights=new LanPortableLights();
    private final LanDotsProjectors dots=new LanDotsProjectors();
    private final LanVideoCameras cameras=new LanVideoCameras();
    private final FieldJournal fieldNotes=new FieldJournal();
    // Radio history is bounded and investigator-only. Local speech has no global replay.
    private final java.util.ArrayDeque<LanChat.Entry> radioHistory=new java.util.ArrayDeque<>();
    private final LanGhostPursuit ai;
    /** Per-session, opt-in timings only; never sent over LAN or exposed as ghost observations. */
    private final org.beckenburg.editor.ai.NpcAiTelemetry aiDiagnostics=new org.beckenburg.editor.ai.NpcAiTelemetry();
    private final GhostIdentity.Type ghostType;
    private final boolean ghostMayStart;
    private final int ownerSeat;
    private final String ownerJoinSecret;
    private LobbyGhostAvatar.Look ghostLobbyLook;
    private final LanGhostAnimation animation=new LanGhostAnimation();
    private final GhostHauntingFolio hauntingFolio=
        new GhostHauntingFolio(java.util.concurrent.ThreadLocalRandom.current().nextLong());
    /** The sound source is the actual ghost or independently positioned Twin. */
    private record HauntTrack(GhostHauntingFolio.Occurrence event,LanGhostSpatial.Pose source){}
    private final ArrayDeque<HauntTrack> hauntTracks=new ArrayDeque<>();
    private final HunterCounters counters=new HunterCounters();
    private final UvEvidenceMarks uvEvidence=new UvEvidenceMarks();
    private LanCameraSight.Orb cameraOrb;
    private final AdditionalEvidence.Deposits surfaceDeposits=new AdditionalEvidence.Deposits();
    private final CustomContract contract;
    private final MissionWeather weather;
    private final ContractRewards rewards;
    private final VanTelemetry monitor=new VanTelemetry(20261017L);
    private final FieldSupplies[] supplies=new FieldSupplies[HUNTERS];
    private final FieldEquipment[] equipment=new FieldEquipment[HUNTERS];
    private final LanDroppedGear droppedGear=new LanDroppedGear();
    private final FieldSoundRecorder[] recorders=new FieldSoundRecorder[HUNTERS];
    private final int[] lastRecordingPlayback={-10000,-10000,-10000,-10000,-10000,-10000};
    private record OpticalContact(LanGhostSpatial.Pose pose,int tick){}
    private final OpticalContact[] lastLocalPattern=new OpticalContact[HUNTERS];
    private final Map<Integer,java.util.EnumSet<GhostFieldGuide.Clue>> capturedPhotoClues=new HashMap<>();
    private final java.util.EnumSet<GhostFieldGuide.Clue> reportedPrints=java.util.EnumSet.noneOf(GhostFieldGuide.Clue.class);
    private final int[] lastHunterSound={-10000,-10000,-10000,-10000,-10000,-10000};
    private final FootstepStimulusCadence footstepStimulus=new FootstepStimulusCadence(HUNTERS);
    private volatile boolean closed;
    private boolean running,everStarted;
    private long hostGhostActionSequence=-1;
    private int tick;
    private int lastGhostSoundTick=-10000;
    /** Last genuinely audible source room, not a readout of silent hunter occupancy. */
    private int lastGhostSoundRoom=-1;
    /** Recent authorized spectral events provide genuine transient EMF peaks. */
    private int lastEvidenceEventTick=-10000,lastEvidenceEventRoom=-1,lastEvidenceEventPower;
    private GhostDomain.Action lastEvidenceEventAction=GhostDomain.Action.DRIFT;
    /** A vocal event outlives unrelated EMF/physical events for its real window. */
    private int lastVocalEventTick=-1,lastVocalEventRoom=-1;
    private final int[] lastGhostFootstepCueTick=new int[HUNTERS];
    private final int[] lastVoiceCueTick=new int[HUNTERS];
    private LanTelegraphedStrike.Pending pendingStrike;
    private final GhostFrenzy frenzy;
    private int lastHumanFrenzyAttackTick=-10000;
    private int lastHorrorStingTick=-10000;
    private final int[] lastSealedDoorRattleTick={-10000,-10000,-10000,-10000,-10000,-10000};
    private final String bindAddress;

    public LanHost(String ip,int port)throws IOException{
        this(ip,port,GhostIdentity.Type.SPIRIT,false,CustomContract.standard(3),false,false);
    }
    /** Legacy three-hunter host is retained for existing integration tests. */
    public LanHost(String ip,int port,GhostIdentity.Type type)throws IOException{
        this(ip,port,type,true,CustomContract.standard(3),false,false);
    }
    public LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config)throws IOException{
        this(ip,port,type,true,config,false,false);
    }
    /** Hosting as a ghost is possible only when the local host explicitly selected it. */
    public LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config,
            boolean hostAsGhost)throws IOException{
        this(ip,port,type,true,config,hostAsGhost,false);
    }
    /** Production local host: reserve its actual player seat before accepting guests. */
    public LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config,
            boolean hostAsGhost,boolean secureLocalOwner)throws IOException {
        this(ip,port,type,true,config,hostAsGhost,secureLocalOwner);
    }
    /** Explicit site selection is host-only; all clients receive a named layout snapshot. */
    public LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config,
            boolean hostAsGhost,boolean secureLocalOwner,HouseMap.Site site)throws IOException{
        this(ip,port,type,true,config,hostAsGhost,secureLocalOwner,site);
    }
    private LanHost(String ip,int port,GhostIdentity.Type type,boolean identityMode,
            CustomContract config,boolean hostAsGhost,boolean secureLocalOwner)throws IOException{
        this(ip,port,type,identityMode,config,hostAsGhost,secureLocalOwner,HouseMap.Site.HOUSE);
    }
    private LanHost(String ip,int port,GhostIdentity.Type type,boolean identityMode,
            CustomContract config,boolean hostAsGhost,boolean secureLocalOwner,
            HouseMap.Site site)throws IOException {
        this(ip,port,type,identityMode,config,hostAsGhost,secureLocalOwner,site,null);
    }
    /** TLS uses the same case/role validator. UDP voice is disabled, never downgraded. */
    public LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config,
            boolean hostAsGhost,HouseMap.Site site,hbnet.Hbnet.Server transport)throws IOException{
        this(ip,port,type,true,config,hostAsGhost,true,site,Objects.requireNonNull(transport));
    }
    private LanHost(String ip,int port,GhostIdentity.Type type,boolean identityMode,
            CustomContract config,boolean hostAsGhost,boolean secureLocalOwner,
            HouseMap.Site site,hbnet.Hbnet.Server transport)throws IOException {
        this(ip,port,type,identityMode,config,hostAsGhost,secureLocalOwner,site,transport,false);
    }
    public static LanHost dedicated(String ip,int port,GhostIdentity.Type type,CustomContract config,
            HouseMap.Site site,hbnet.Hbnet.Server transport)throws IOException{
        var map=new HouseMap(site);
        long seed=ThreadLocalRandom.current().nextLong();
        int anchor=chooseAnchor(map,seed);
        return new LanHost(ip,port,type,true,config,false,false,site,
            Objects.requireNonNull(transport),true,map,anchor,100,seed);
    }
    /** The normal lobby and local launchers use the saved campaign seed on retries. */
    static LanHost investigation(String ip,int port,GhostIdentity.Type type,CustomContract config,
            boolean hostAsGhost,HouseMap.Site site,hbnet.Hbnet.Server transport,long seed)throws IOException{
        return investigation(ip,port,type,config,hostAsGhost,site,transport,seed,100);
    }
    /** In-process diagnostics can advance the same simulation ticks at a shorter wall interval. */
    static LanHost investigation(String ip,int port,GhostIdentity.Type type,CustomContract config,
            boolean hostAsGhost,HouseMap.Site site,hbnet.Hbnet.Server transport,long seed,int tickMillis)throws IOException{
        if(tickMillis<5||tickMillis>100)throw new IllegalArgumentException("tick interval out of range");
        var map=new HouseMap(site);
        return new LanHost(ip,port,type,true,config,hostAsGhost,true,site,transport,false,map,
            chooseAnchor(map,seed),tickMillis,seed);
    }
    static int chooseAnchor(HouseMap map,long seed){
        var candidates=new ArrayList<Integer>();
        for(int room=0;room<map.interiorRoomCount();room++){
            var spawn=SafeAreaBarrier.ghostSpawn(map,room);
            if(spawn!=null&&map.roomAt(spawn.x(),spawn.y(),spawn.z())==room
                    &&map.traversable(spawn.x(),spawn.y(),spawn.z())&&!map.ghostExits(room).isEmpty())
                candidates.add(room);
        }
        if(candidates.isEmpty())throw new IllegalArgumentException("no playable haunting anchor");
        return candidates.get(new Random(seed).nextInt(candidates.size()));
    }
    private LanHost(String ip,int port,GhostIdentity.Type type,boolean identityMode,
            CustomContract config,boolean hostAsGhost,boolean secureLocalOwner,
            HouseMap.Site site,hbnet.Hbnet.Server transport,boolean consoleOnly)throws IOException {
        this(ip,port,type,identityMode,config,hostAsGhost,secureLocalOwner,site,transport,consoleOnly,
            new HouseMap(Objects.requireNonNull(site)),4);
    }
    /** Host an immutable authored construction source through the ordinary case validator.
     * Package scope keeps editor/test previews out of the public lobby selection. */
    LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config,HouseMap authored)throws IOException{
        this(ip,port,type,config,authored,4);
    }
    LanHost(String ip,int port,GhostIdentity.Type type,CustomContract config,
            HouseMap authored,int anchor)throws IOException{
        this(ip,port,type,true,config,false,false,authored.site(),null,false,authored,anchor);
    }
    private LanHost(String ip,int port,GhostIdentity.Type type,boolean identityMode,
            CustomContract config,boolean hostAsGhost,boolean secureLocalOwner,
            HouseMap.Site site,hbnet.Hbnet.Server transport,boolean consoleOnly,HouseMap authored,int anchor)throws IOException {
        this(ip,port,type,identityMode,config,hostAsGhost,secureLocalOwner,site,transport,consoleOnly,authored,anchor,100,20261016L);
    }
    private LanHost(String ip,int port,GhostIdentity.Type type,boolean identityMode,
            CustomContract config,boolean hostAsGhost,boolean secureLocalOwner,
            HouseMap.Site site,hbnet.Hbnet.Server transport,boolean consoleOnly,HouseMap authored,int anchor,int tickMillis,long aiSeed)throws IOException {
        tickPeriodMillis=tickMillis;
        consoleAuthorityOnly=consoleOnly;
        secureTransport=transport;
        if(port<0||port>65535)throw new IllegalArgumentException("invalid port");
        map=Objects.requireNonNull(authored);
        if(map.site()!=site)throw new IllegalArgumentException("Authored site mismatch");
        world=new LanWorld(map);
        houseEncounter=new HouseEncounter(map);
        pinesRegister=new PinesRegisterEncounter(map);
        ghostPose=new LanGhostSpatial(map,anchor);
        if(!map.valid()||!RitualSites.valid(map))
            throw new IllegalArgumentException("unplayable authored investigation site");
        ghostType=Objects.requireNonNull(type);
        // Local host opt-in; there is deliberately no LAN command to enable or read this.
        aiDiagnostics.setEnabled(Boolean.getBoolean("beckenburg.ai.profile"));
        contract=Objects.requireNonNull(config);
        ghostMayStart=hostAsGhost;
        // Legacy host constructors preserve H1 ownership; production GUI hosts
        // explicitly claim their selected H1 or ghost role with a local secret.
        ownerSeat=secureLocalOwner&&hostAsGhost?GHOST_SEAT:0;
        ownerJoinSecret=secureLocalOwner?newResumeToken():null;
        Arrays.fill(hunterRooms,HouseMap.EXTRACTION_ROOM);
        Arrays.fill(hunterSequences,-1);
        Arrays.fill(lastGhostFootstepCueTick,-10000);
        Arrays.fill(lastVoiceCueTick,-10000);
        for(int i=0;i<HUNTERS;i++){
            supplies[i]=new FieldSupplies();
            equipment[i]=new FieldEquipment();
            recorders[i]=new FieldSoundRecorder();
        }
        world.configure(contract);
        ghostPose.configureSpeed(contract.ghostSpeed());
        ghostPose.configureBurst(ghostType,contract.ghostSprintSeconds());
        twinCompanion=ghostType.baseType()==GhostIdentity.Type.TWINS
            ?new TwinCompanionAi(map,ghostPose.pose(),0x7477696e73L+ghostType.ordinal()):null;
        ghost=new GhostDomain(map,anchor,type);
        frenzy=new GhostFrenzy(type);
        actionCadence=new GhostActionCadence(type);
        mission=new LanCase(anchor,map);
        mission.configureHunters(contract.hunters());
        mission.configurePartyThreat(contract.partyDifficulty());
        mission.setStartingSanity(contract.startingSanity());
        mission.configureSanityDrain(contract.sanityDrain());
        ghost.configureRecovery(contract.energyRecovery());
        mission.configure(type,identityMode);
        mission.configureHardEvidence(contract.evidenceLevel(),
            java.util.concurrent.ThreadLocalRandom.current().nextLong());
        rewards=new ContractRewards(java.util.UUID.randomUUID(),
            java.time.LocalDate.now(java.time.ZoneOffset.UTC));
        // One host-owned climate snapshot per session: all rooms share the season
        // and weather while their indoor heating and local anomalies still vary.
        java.time.LocalDateTime climateClock=java.time.LocalDateTime.now();
        EvidenceSignals.Season season=switch(climateClock.getMonthValue()){
            case 12,1,2->EvidenceSignals.Season.WINTER;
            case 3,4,5->EvidenceSignals.Season.SPRING;
            case 6,7,8->EvidenceSignals.Season.SUMMER;
            default->EvidenceSignals.Season.AUTUMN;
        };
        // Contract-selected host weather: fixed, evolving or random-at-start.
        weather=new MissionWeather(season,contract.weatherMode(),contract.fixedWeather(),
            contract.weatherIntensity(),java.util.concurrent.ThreadLocalRandom.current().nextLong());
        mission.configureEvidenceClimate(season,weather.state().weather(),
            climateClock.getHour(),true,GhostEvidenceProfile.thermal(ghostType));
        mission.updateEvidenceWeather(weather.state().weather(),weather.state().intensity());
        ai=new LanGhostPursuit(map,aiSeed,type,aiDiagnostics);
        ai.configureFrequency(contract.eventFrequency());
        bindAddress=Objects.requireNonNull(ip);
        listener=transport==null?new ServerSocket():transport.listen(ip,port);
        if(transport==null){listener.setReuseAddress(true);listener.bind(new InetSocketAddress(InetAddress.getByName(ip),port),8);}
        // TCP and UDP use distinct transport namespaces. Binding voice to the TCP
        // ephemeral port can collide with an unrelated occupied Windows UDP port.
        // Bind UDP port zero and advertise its real allocation in VOICEKEY.
        try{voice=transport==null?new LanVoiceRelay(listener.getInetAddress(),0,this::routeVoice):null;}
        catch(SocketException failure){listener.close();throw failure;}
        workers.execute(this::acceptLoop);
        if(tickPeriodMillis==100)
            clock.scheduleAtFixedRate(this::tickSafely,100,100,TimeUnit.MILLISECONDS);
        else
            // An overloaded diagnostic must slow down in wall time, not burst network frames.
            clock.scheduleWithFixedDelay(this::tickSafely,tickPeriodMillis,tickPeriodMillis,TimeUnit.MILLISECONDS);
    }
    /** Returned only to the in-process launcher, never in a lobby broadcast. */
    public String localOwnerCredential(){
        if(ownerJoinSecret==null)throw new IllegalStateException("local owner claim not enabled");
        return ownerJoinSecret;
    }
    private int partyMembers(){return campaignProfile!=null&&deployedMembers>0?deployedMembers:contract.hunters();}
    public int port(){return listener.getLocalPort();}
    public int voicePort(){return voice==null?0:voice.port();}
    public String bindAddress(){return bindAddress;}
    /** Developer-only in-process diagnostics, not a network command or player UI packet. */
    public void enableAiDiagnostics(boolean enabled){aiDiagnostics.setEnabled(enabled);}
    public org.beckenburg.editor.ai.NpcAiTelemetry.Snapshot aiDiagnosticsSnapshot(){
        return aiDiagnostics.snapshot();
    }
    /** Only the local JVM can read this; it is never a GhostDomain or LAN observation. */
    public String aiDiagnosticsCsv(){
        return org.beckenburg.editor.ai.NpcAiTelemetryReport.csv(aiDiagnostics.snapshot());
    }
    /** Host-local readback. No protocol frame carries these counters. */
    public record GhostBudget(int energy,int gained,int spent,int ordinarySpent,int frenzySpent,
            int repelled,int homeGained,int frenzyStarts,int claws,int dreads,
            Map<GhostDomain.Action,Integer> actions){}
    record RackExchange(int tick,int seat,int slot,String tool){}
    private final ArrayDeque<RackExchange> rackEvents=new ArrayDeque<>();
    List<RackExchange> devRackExchanges(){
        synchronized(mutex){return List.copyOf(rackEvents);}
    }
    public GhostBudget devGhostBudget(){
        synchronized(mutex){
            int spent=ghost.ordinarySpent()+ghost.frenzySpent()+ghost.repelled();
            return new GhostBudget(ghost.energy(),ghost.gained(),spent,ghost.ordinarySpent(),
                ghost.frenzySpent(),ghost.repelled(),ghost.homeGained(),frenzy.attempts(),
                frenzy.claws(),frenzy.dreads(),ghost.actionCounts());
        }
    }
    /**
     * Local developer inspector only: never sent in broadcastWorld(), included in
     * seats[], or exposed to bot controllers. All fields refer to one host tick.
     */
    public DevAdminSnapshot devAdminSnapshot(){
        synchronized(mutex){
            List<DevAdminSnapshot.Hunter> hunters=new ArrayList<>(HUNTERS);
            for(int i=0;i<HUNTERS;i++){
                Peer player=seats[i];
                hunters.add(new DevAdminSnapshot.Hunter("H"+(i+1),
                    player!=null,player!=null&&player.ready,world.body(i),
                    mission.health(i),mission.stress(i),mission.alive(i)));
            }
            Peer spectral=seats[GHOST_SEAT];
            return new DevAdminSnapshot(tick,running,hunters,
                new DevAdminSnapshot.Ghost(spectral!=null,spectral!=null&&spectral.ready,
                    spectral==null,ghostPose.pose(),ghost.energy(),ghost.manifested(),
                    GhostAbilityBar.inspect(ghost,frenzy)),
                ghostType,mission.identified(),mission.outcome(),map.doorSnapshot(),map.windowSnapshot(),casefile.snapshot(),List.copyOf(devCombatEvents));
        }
    }
    public boolean running(){synchronized(mutex){return running;}}
    public int connected(){synchronized(mutex){int count=0;for(Peer peer:seats)if(peer!=null)count++;return count;}}
    public int reservedSeats(){synchronized(mutex){int count=0;for(Reservation r:reserved)if(r!=null)count++;return count;}}
    public void setReconnectGraceSeconds(int seconds){
        if(seconds<1||seconds>300)throw new IllegalArgumentException("grace must be 1..300 seconds");
        synchronized(mutex){if(running||everStarted)throw new IllegalStateException("match already started");
            reconnectGraceSeconds=seconds;}
    }
    /** Host-only local administration. Never expose setter as an unprivileged packet. */
    public void setLobbyPassword(String password){
        if(password==null||password.length()>64||password.indexOf('|')>=0
                ||password.chars().anyMatch(ch->ch<32||ch>126))
            throw new IllegalArgumentException("password must be at most 64 printable ASCII characters");
        synchronized(mutex){
            if(running||everStarted||connected()>0)throw new IllegalStateException("configure password before joining");
            lobbyPassword=password;
        }
    }
    public void setLobbyLocked(boolean locked){synchronized(mutex){lobbyLocked=locked;}}
    public boolean lobbyLocked(){synchronized(mutex){return lobbyLocked;}}
    private static String newResumeToken(){
        byte[] bytes=new byte[24];RESUME_RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
    private static boolean resumeTokenMatches(String expected,String submitted){
        return expected!=null && submitted!=null && submitted.matches("[0-9a-f]{48}")
            && java.security.MessageDigest.isEqual(
                expected.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                submitted.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    }
    private static int parseSeat(String label){
        if("GHOST".equals(label))return GHOST_SEAT;
        if(label.matches("H[1-6]"))return Integer.parseInt(label.substring(1))-1;
        return -1;
    }
    private static String seatName(int slot){return slot==GHOST_SEAT?"GHOST":"H"+(slot+1);}
    private long seatSequenceHighWater(Peer peer){
        // Authoritative replay high-water mark survives loss of the client's volatile
        // counters. Recovery must not rely on a potentially stale disk ticket.
        return peer.slot==GHOST_SEAT
            ?Math.max(0,Math.max(peer.lastGhostActionSequence,peer.lastGhostPoseSequence))
            :Math.max(0,hunterSequences[peer.slot]);
    }
    /** Local STDIN administration only; uses the exact same start validator as listen hosts. */
    public void startDedicated()throws IOException{synchronized(mutex){if(!consoleAuthorityOnly)throw new IllegalStateException("Dedicated console required");beginMatch();}}
    private void beginMatch()throws IOException{
                    if(running||everStarted)throw new IllegalArgumentException("fresh host required for another match");
                    for(int i=0;i<contract.hunters();i++)
                        if((campaignProfile==null&&seats[i]==null)||(seats[i]!=null&&!seats[i].ready))
                            throw new IllegalArgumentException("configured hunter party must be ready");
                    if(seats[GHOST_SEAT]!=null&&!seats[GHOST_SEAT].ready)throw new IllegalArgumentException("ghost must be ready");
                    if(campaignProfile!=null){
                        deployedMembers=0;boolean[] present=new boolean[HUNTERS];
                        for(int i=0;i<HUNTERS;i++)if(seats[i]!=null){deployedMembers++;present[i]=true;}
                        campaignProfile.consumeMissionHunters(campaignBots.size());
                        mission.configureHunterSeats(present);
                        mission.configureCampaignCareer(0,campaignProfile.level(InvestigationSession.Role.valueOf(mission.discipline(0).name())));
                        mission.configurePartyThreat(deployedMembers);
                        ghost.configureRecovery(CampaignPartyRules.recoveryRate(deployedMembers));
                    }
                    running=true;everStarted=true;tick=0;
                    notifyAllPeers("SITE|"+map.site().name()+"|"+map.level().revision());
                    notifyAllPeers("INFO|mission started with "+(seats[GHOST_SEAT]==null?"AI":"human")+" ghost");
                    notifyAllPeers(weather.state().packet());
                    notifyHunters(rewards.objectivesPacket());
                    notifyHunters("EVIDENCELEVEL|"+contract.evidenceLevel().name()+
                        "|"+mission.guaranteedEvidenceCount());
                    if(seats[GHOST_SEAT]!=null)sendGhostPrompt();
                    if(mission.identificationRequired())notifyHunters(ritualSitesFrame());
                    broadcastState();broadcastProgress();broadcastWorld();
                    notifyHunters("PARTY|"+partyMembers()+"|"+partyMembers());
    }
    private void acceptLoop(){
        while(!closed){try{Socket socket=listener.accept();socket.setTcpNoDelay(true);
            if(!transportSlots.tryAcquire()){socket.close();continue;}transports.add(socket);
            try {
                workers.execute(()->{try{serve(socket);}
                    finally{transports.remove(socket);transportSlots.release();}});
            }catch(java.util.concurrent.RejectedExecutionException shutdown){
                // A socket may arrive between listener.accept() and close().
                // This is an orderly shutdown race, not a new worker failure.
                transports.remove(socket);
                transportSlots.release();
                try{socket.close();}catch(IOException ignored){}
                if(!closed)System.err.println("LAN worker admission unavailable (NET-04)");
            }
        }catch(IOException e){if(!closed)System.err.println("LAN accept unavailable (NET-04)");}}
    }
    private void serve(Socket socket){
        Peer peer=null;
        try(socket){socket.setSoTimeout(5000);
            if(secureTransport==null&&!hbnet.Hbnet.trustedLan(socket.getInetAddress()))return;
            String signer=secureTransport==null?null:secureTransport.admit(socket,"beckenburg");
            Reader in=LanProtocol.reader(socket.getInputStream());
            Writer out=LanProtocol.writer(socket.getOutputStream());
            String initial=LanProtocol.read(in);
            List<String> hello=LanProtocol.parts(initial);
            boolean fresh=(hello.size()>=4&&hello.size()<=6)&&"JOIN".equals(hello.get(0))&&String.valueOf(LanProtocol.VERSION).equals(hello.get(1));
            boolean resume=hello.size()==4&&"RESUME".equals(hello.get(0))&&String.valueOf(LanProtocol.VERSION).equals(hello.get(1));
            if(!fresh&&!resume){LanProtocol.write(out,"REJECT|protocol version or handshake");return;}
            synchronized(mutex){
                if(resume){
                    int slot=parseSeat(hello.get(2));
                    Reservation waiting=slot>=0?reserved[slot]:null;
                    if(!running||waiting==null||seats[slot]!=null
                            ||!Objects.equals(signer,waiting.signer)
                            ||System.nanoTime()-waiting.expiresNanos>=0
                            ||!resumeTokenMatches(waiting.token,hello.get(3))
                                &&!resumeTokenMatches(waiting.previousToken,hello.get(3))){
                        LanProtocol.write(out,"REJECT|reconnect seat expired or unavailable");return;
                    }
                    peer=new Peer(socket,in,out,slot,waiting.name);
                    peer.signer=signer;
                    peer.hunterVisual=waiting.hunterVisual;
                    if(slot!=GHOST_SEAT)mission.selectDiscipline(slot,CharacterVisuals.Hunter.valueOf(
                        peer.hunterVisual.toUpperCase(java.util.Locale.ROOT)));
                    peer.lastPongTick=tick;
                    peer.lastGhostActionSequence=waiting.lastActionSequence;
                    peer.lastGhostPoseSequence=waiting.lastPoseSequence;
                    // Until the replacement token has been durably saved and
                    // acknowledged, the previous recovery capability remains valid
                    // ONLY for a disconnected reserved seat, never a live controller.
                    peer.previousResumeToken=waiting.previousToken==null
                            ?waiting.token:waiting.previousToken;
                    peer.unconfirmedResumeDeadlineNanos=waiting.expiresNanos;
                    // The old reservation must survive a failed WELCOME write.
                    // Never consume a seat until its new credentials are sent.
                    LanProtocol.write(out,"WELCOME|"+seatName(slot)+"|"+LanProtocol.VERSION+"|"+peer.resumeToken+"|"+seatSequenceHighWater(peer));
                    peer.outbound.start(workers);
                    if(slot!=GHOST_SEAT){reply(peer,"OPTICS|WITNESSES");reply(peer,"SENSOR3D|AVAILABLE");}
                    reserved[slot]=null;seats[slot]=peer;
                    if(campaignProfile!=null){
                        reply(peer,"MODE|CAMPAIGN");
                        reply(peer,CastleRelations.hostView(campaignProfile).frame());
                    }
                    reply(peer,"SITE|"+map.site().name()+"|"+map.level().revision());
                    reply(peer,"INFO|mission resumed - reopen 3D view");
                    if(slot!=GHOST_SEAT){
                        for(int i=0;i<HUNTERS;i++)if(i!=slot&&seats[i]!=null)
                            reply(peer,"PLAYERNAME|"+i+"|"+seats[i].name);
                        notifyHunters("PLAYERNAME|"+slot+"|"+peer.name);
                        reply(peer,supplies[slot].frame());sendEquipmentState(peer);
                        sendHunterVisuals(peer);
                        notifyHunters("VISUAL|"+slot+"|"+peer.hunterVisual);
                        reply(peer,"PARTY|"+partyMembers()+"|"+partyMembers());
                    }else notifyHunters("INFO|human ghost reconnected - AI released control");
                    broadcastLobby();broadcastState();broadcastProgress();broadcastWorld();
                }else{
                    boolean wantsGhost=switch(hello.get(2)){
                        case "GHOST" -> true;case "HUNTER" -> false;
                        default -> throw new IllegalArgumentException("invalid role");
                    };
                    if(campaignProfile!=null&&wantsGhost){LanProtocol.write(out,"REJECT|campaign has no human ghost seat");return;}
                    String nickname=LanProtocol.cleanName(hello.get(3));
                    if(lobbyLocked){LanProtocol.write(out,"REJECT|lobby locked");return;}
                    boolean ownerClaim=hello.size()==6;
                    if(ownerClaim){
                        boolean roleMatches=wantsGhost==(ownerSeat==GHOST_SEAT);
                        String attempt=hello.get(5);
                        if(ownerJoinSecret==null||!roleMatches||!socket.getInetAddress().isLoopbackAddress()
                                ||!java.security.MessageDigest.isEqual(
                                    ownerJoinSecret.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                                    attempt.getBytes(java.nio.charset.StandardCharsets.US_ASCII))){
                            LanProtocol.write(out,"REJECT|unauthorized owner claim");return;
                        }
                    }else if(ownerJoinSecret!=null&&wantsGhost&&(ownerSeat==GHOST_SEAT)){
                        LanProtocol.write(out,"REJECT|host ghost seat reserved");return;
                    }
                    String supplied=hello.size()>=5?hello.get(4):"";
                    if(!java.security.MessageDigest.isEqual(
                            lobbyPassword.getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                            supplied.getBytes(java.nio.charset.StandardCharsets.US_ASCII))){
                        LanProtocol.write(out,"REJECT|incorrect room password");return;
                    }
                    if(running||everStarted){LanProtocol.write(out,"REJECT|match already running or finished - reconnect needed");return;}
                    int slot=wantsGhost?GHOST_SEAT:firstVacantHunter(ownerClaim);
                    if(slot<0||seats[slot]!=null){LanProtocol.write(out,"REJECT|seat unavailable");return;}
                    if(signer!=null){for(Peer active:seats)if(active!=null&&signer.equals(active.signer)){LanProtocol.write(out,"REJECT|identity already connected");return;}}
                    peer=new Peer(socket,in,out,slot,nickname);peer.signer=signer;peer.lastPongTick=tick;seats[slot]=peer;
                    if(wantsGhost)ghostLobbyLook=LobbyGhostAvatar.random(
                        java.util.concurrent.ThreadLocalRandom.current());
                    LanProtocol.write(out,"WELCOME|"+seatName(slot)+"|"+LanProtocol.VERSION+"|"+peer.resumeToken+"|"+seatSequenceHighWater(peer));
                    peer.outbound.start(workers);
                    if(slot!=GHOST_SEAT){reply(peer,"OPTICS|WITNESSES");reply(peer,"SENSOR3D|AVAILABLE");}
                    if(campaignProfile!=null){
                        reply(peer,"MODE|CAMPAIGN");
                        reply(peer,CastleRelations.hostView(campaignProfile).frame());
                    }
                    reply(peer,"SITE|"+map.site().name()+"|"+map.level().revision());
                    if(slot!=GHOST_SEAT){
                        // A new lobby occupant must not inherit the departed
                        // hunter's class merely because it reuses that seat.
                        mission.selectDiscipline(slot,CharacterVisuals.Hunter.valueOf(
                            peer.hunterVisual.toUpperCase(java.util.Locale.ROOT)));
                        for(int i=0;i<HUNTERS;i++)if(i!=slot&&seats[i]!=null)
                            reply(peer,"PLAYERNAME|"+i+"|"+seats[i].name);
                        notifyHunters("PLAYERNAME|"+slot+"|"+nickname);
                        reply(peer,supplies[slot].frame());sendEquipmentState(peer);
                        sendHunterVisuals(peer);
                        notifyHunters("VISUAL|"+slot+"|"+peer.hunterVisual);
                    }
                    broadcastLobby();
                }
            }
            socket.setSoTimeout(0);
            while(!closed){String frame=LanProtocol.read(in);if(frame==null)break;
                long queuedAt=hostLockTelemetry.enabled()?System.nanoTime():0;
                synchronized(mutex){
                    long enteredAt=queuedAt==0?0:System.nanoTime();
                    try{if(closed)break;handle(peer,frame);}
                    finally{
                        if(enteredAt!=0)hostLockTelemetry.record(
                            frame.startsWith("HINPUT|")||frame.startsWith("GINPUT|")
                                ?LanHostLockTelemetry.Section.REALTIME_INPUT
                                :LanHostLockTelemetry.Section.OTHER_COMMAND,
                            enteredAt-queuedAt,System.nanoTime()-enteredAt);
                    }
                }
            }
        }catch(Exception e){if(!closed&&peer!=null){synchronized(mutex){reply(peer,"REJECT|connection terminated");}}}
        finally {
            if(peer!=null)peer.outbound.stop();
            if(peer!=null) synchronized(mutex){
                if(seats[peer.slot]==peer){
                    pinesRegister.readerDisconnected(peer.slot);
                    seats[peer.slot]=null;
                    if(voice!=null)voice.unregister(peer.slot);
                    if(peer.slot==GHOST_SEAT&&(peer.intentionalLeave||!running))ghostLobbyLook=null;
                    if(running){
                        if(!peer.intentionalLeave){
                            // Even the local owner's CLIENT socket can fail while this
                            // authoritative host process stays alive; only an explicit
                            // owner Leave or actual host shutdown ends that match.
                            long expires=System.nanoTime()
                                    +TimeUnit.SECONDS.toNanos(reconnectGraceSeconds);
                            // Failed token rotations cannot renew an old capability's
                            // reservation forever. Acknowledged sessions get a new grace.
                            if(peer.previousResumeToken!=null)
                                expires=Math.min(expires,peer.unconfirmedResumeDeadlineNanos);
                            reserved[peer.slot]=new Reservation(peer,expires);
                            if(peer.slot==GHOST_SEAT){
                                ai.forget();
                                notifyHunters("INFO|human ghost disconnected - AI has taken control");
                            }else{
                                notifyHunters("PEER|LOST|"+peer.slot);
                                notifyHunters("INFO|hunter "+(peer.slot+1)+" disconnected - reconnect reserved");
                            }
                            broadcastState();broadcastWorld();
                        }else if(peer.slot==ownerSeat){
                            // Listen-host ownership follows the player who ACTUALLY hosted,
                            // which can be a human ghost. A guest H1 isn't the owner then.
                            running=false;
                            notifyAllPeers("INFO|match stopped after host departure");
                        }else if(peer.slot==GHOST_SEAT){
                            ai.forget();
                            notifyHunters("INFO|human ghost disconnected - AI has taken control");
                            broadcastState();
                        }else{
                            // A guest hunter cannot destroy the other players' investigation.
                            mission.depart(peer.slot);
                            notifyHunters("PEER|LEFT|"+peer.slot);
                            notifyHunters("INFO|hunter "+(peer.slot+1)+" departed - "
                                    +mission.remainingHunters()+" investigator(s) remaining");
                            broadcastState();broadcastWorld();broadcastProgress();
                            finishIfComplete();
                        }
                    }
                    broadcastLobby();
                }
            }
        }
    }
    private int firstVacantHunter(boolean ownerClaim){
        for(int i=0;i<contract.hunters();i++){
            if(ownerJoinSecret!=null&&!ownerClaim&&i==ownerSeat)continue;
            if(ownerClaim&&i!=ownerSeat)continue;
            if(seats[i]==null&&reserved[i]==null)return i;
        }
        return -1;
    }
    private void expireDisconnectedSeats(){
        long now=System.nanoTime();
        for(int i=0;i<reserved.length;i++){
            Reservation seat=reserved[i];
            if(seat==null||now-seat.expiresNanos<0)continue;
            reserved[i]=null;
            if(i==GHOST_SEAT){ghostLobbyLook=null;broadcastLobby();continue;}
            mission.depart(i);
            notifyHunters("PEER|LEFT|"+i);
            notifyHunters("INFO|hunter "+(i+1)+" reconnect expired - "+mission.remainingHunters()+" investigator(s) remaining");
            broadcastWorld();broadcastProgress();
        }
        finishIfComplete();
    }
    private void handle(Peer peer,String frame){
        List<String> p;
        try{p=LanProtocol.parts(frame);}catch(IllegalArgumentException ex){reply(peer,"REJECT|invalid frame");return;}
        try{
            switch(p.get(0)){
                case "OPTICS" -> {
                    if(peer.slot==GHOST_SEAT||!p.equals(List.of("OPTICS","ENABLE")))
                        throw new IllegalArgumentException("invalid optics capability");
                    peer.witnessOptics=true;
                }
                case "SENSOR3D" -> {
                    if(peer.slot==GHOST_SEAT||!p.equals(List.of("SENSOR3D","ENABLE")))
                        throw new IllegalArgumentException("invalid sensor elevation capability");
                    if(!peer.sensorElevation){
                        peer.sensorElevation=true;
                        // If VIEW3D raced the capability, replace only the
                        // placement records. Do not erase readings or alerts.
                        if(peer.worldMode)for(var station:vanSensors.all())reply(peer,station.frame(true));
                    }
                }
                case "WATCH" -> {
                    if(!peer.witnessOptics||!running||!peer.worldMode||peer.slot==GHOST_SEAT)
                        throw new IllegalArgumentException("hunter camera view unavailable");
                    if(p.equals(List.of("WATCH","NONE")))peer.cameraWatch=-1;
                    else if(p.equals(List.of("WATCH","LENS"))&&heldCamera(peer)!=null)peer.cameraWatch=-2;
                    else if(p.size()==3&&p.get(1).equals("CAMERA")&&insideVan(peer.slot)&&mission.alive(peer.slot)){
                        int owner=LanProtocol.integer(p.get(2),0,HUNTERS-1);
                        if(!poweredCamera(owner))throw new IllegalArgumentException("camera offline");
                        peer.cameraWatch=owner;
                    }else throw new IllegalArgumentException("camera view unavailable");
                    reply(peer,"ACCEPT|"+String.join("|",p));
                }
                case "LEAVE" -> {
                    if(p.size()!=1)throw new IllegalArgumentException("invalid departure");
                    peer.intentionalLeave=true;
                    try{peer.socket.close();}catch(IOException ignored){}
                }
                case "PONG" -> {
                    if(p.size()!=2)throw new IllegalArgumentException("invalid heartbeat");
                    int acknowledged=LanProtocol.integer(p.get(1),0,99999999);
                    if(peer.expectedPongTick==acknowledged){
                        peer.expectedPongTick=-1;
                        peer.lastPongTick=tick;
                        long elapsed=System.nanoTime()-peer.pingSentNanos;
                        int latency=(int)Math.min(60000,Math.max(0,
                                TimeUnit.NANOSECONDS.toMillis(elapsed)));
                        reply(peer,"NETSTATS|"+latency);
                    }
                    // A late response to an older ping is not a new authorization.
                }
                case "RESUMEACK" -> {
                    // This message is a post-persistence confirmation, not an
                    // elevation of privileges. It is bound to this socket's seat.
                    if(p.size()!=2||peer.previousResumeToken==null
                            ||!resumeTokenMatches(peer.resumeToken,p.get(1)))
                        throw new IllegalArgumentException("invalid recovery acknowledgement");
                    peer.previousResumeToken=null;
                    peer.unconfirmedResumeDeadlineNanos=0;
                    reply(peer,"ACCEPT|RESUMEACK");
                }
                case "LOBBYCHAT" -> {
                    if(running||p.size()!=2)throw new IllegalArgumentException("lobby chat only before match");
                    String words=LanChat.clean(p.get(1));
                    long now=System.nanoTime();
                    if(peer.lastLobbyChatNanos!=0 &&
                            now-peer.lastLobbyChatNanos<500_000_000L)
                        throw new IllegalArgumentException("lobby chat cooling down");
                    peer.lastLobbyChatNanos=now;
                    notifyAllPeers("LOBBYCHAT|"+(peer.slot==GHOST_SEAT?"GHOST":"H"+(peer.slot+1))
                        +"|"+peer.name+"|"+words);
                }
                case "VISUAL" -> {
                    // Cosmetic selection is explicitly role-filtered. A ghost
                    // never receives hunter costume metadata through this channel.
                    if(p.size()!=2||peer.slot>=HUNTERS||running)
                        throw new IllegalArgumentException("hunter appearance can be chosen only in lobby");
                    peer.hunterVisual=CharacterVisuals.hunter(p.get(1));
                    mission.selectDiscipline(peer.slot,
                        CharacterVisuals.Hunter.valueOf(peer.hunterVisual.toUpperCase(java.util.Locale.ROOT)));
                    notifyHunters("VISUAL|"+peer.slot+"|"+peer.hunterVisual);
                }
                case "READY" -> {
                    if(p.size()!=1||running)throw new IllegalArgumentException("invalid ready command");
                    peer.ready=!peer.ready;
                    // Per-seat acknowledgement prevents GUI launch from racing the
                    // host-owned ready state (aggregate LOBBY counts are ambiguous).
                    reply(peer,"OWNREADY|"+(peer.ready?"YES":"NO"));
                    broadcastLobby();
                }
                case "START" -> {
                    if(consoleAuthorityOnly||p.size()!=1||(ownerJoinSecret!=null
                            ?peer.slot!=ownerSeat
                            :(peer.slot!=0&&!(ghostMayStart&&peer.slot==GHOST_SEAT))))
                        throw new IllegalArgumentException("only verified hosting player may start");
                    beginMatch();
                }
                case "VIEW3D" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=1)throw new IllegalArgumentException("3D view requires active hunter");
                    peer.worldMode=true;
                    peer.uvVisibilityFeed.invalidate(); // Reentered/rebuilt viewport requires one fresh snapshot.
                    rackSent.remove(peer);
                    reply(peer,"ACCEPT|VIEW3D");
                    if(campaignProfile!=null){
                        reply(peer,"MODE|CAMPAIGN");
                        reply(peer,CastleRelations.hostView(campaignProfile).frame());
                    }
                    reply(peer,"SITE|"+map.site().name()+"|"+map.level().revision());
                    reply(peer,world.staminaFrame(peer.slot,tick));
                    reply(peer,weather.state().packet());
                    reply(peer,rewards.objectivesPacket());
                    reply(peer,"EVIDENCELEVEL|"+contract.evidenceLevel().name()+
                        "|"+mission.guaranteedEvidenceCount());
                    // Replay real investigator nicknames to newly opened hunter windows.
                    // Ghost seats cannot enter VIEW3D and are never name recipients.
                    for(int i=0;i<HUNTERS;i++)
                        if(i!=peer.slot&&seats[i]!=null)
                            reply(peer,"PLAYERNAME|"+i+"|"+seats[i].name);
                    sendHunterVisuals(peer);
                    broadcastWorld();broadcastApparitions();broadcastCounters();sendCounterAmmo(peer);
                    reply(peer,"CAMERA|RESET");
                    for(LanVideoCameras.Camera station:cameras.all()){
                        reply(peer,station.frame());
                        reply(peer,"CAMERA|POWER|"+station.owner()+"|"+
                            (equipment[station.owner()].powered("VIDEO_CAMERA")?1:0));
                    }
                    reply(peer,"DOTS|RESET");
                    for(LanDotsProjectors.Placement placed:dots.all())reply(peer,placed.frame());
                    for(String sensorPacket:vanSensors.snapshot(peer.sensorElevation))reply(peer,sensorPacket);
                    for(String readingPacket:latestSensorReadings.values())reply(peer,readingPacket);
                    if(writingBook.placed())reply(peer,writingBook.physicallyPlaced()
                        ?writingBook.deploymentFrame():"BOOK|DEPLOYED|"+writingBook.room());
                    if(writingBook.page()!=null)reply(peer,writingBook.writingFrame());
                    reply(peer,"TRIPOD|RESET");
                    for(VanTripods.Stand stand:tripods.all())reply(peer,stand.frame());
                    for(String portablePacket:portableLights.snapshot())reply(peer,portablePacket);
                    reply(peer,"GEARDROP|RESET");
                    for(var dropped:droppedGear.snapshot())reply(peer,dropped.frame());
                    reply(peer,supplies[peer.slot].frame());
                    sendEquipmentState(peer);
                    reply(peer,"PARTY|"+partyMembers()+"|"+partyMembers());
                    if(mission.identified()!=null)
                        reply(peer,"IDENTIFIED|"+mission.identified()+"|"+mission.identified().rite());
                    if(mission.ritualProgress()>=0&&mission.activeRite()!=null)
                        reply(peer,"RITUAL|STARTED|"+mission.activeRite());
                    reply(peer,frenzyFrame());
                    reply(peer,"HIDECONFIG|"+contract.hidingSpots());
                    reply(peer,"LIGHTS|"+lights.snapshot()+"|"+(lights.breaker()?1:0));
                    if(map.hasGenerator())reply(peer,"SOURCE|"+(lights.sourceRunning()?1:0));
                    // Recover only this investigator's current hiding and imminent threat.
                    // Never reset the pending strike's original authoritative impact tick.
                    reply(peer,"HIDING|"+(world.hidden(peer.slot)?1:0));
                    if(pendingStrike!=null && pendingStrike.impactTick()>tick
                            && hunterRooms[peer.slot]==pendingStrike.room())
                        reply(peer,"THREAT|START|"+(pendingStrike.impactTick()-tick)+"|"+pendingStrike.targetSeat());
                    // Re-entering a view (including after socket recovery) must supply
                    // the current personal progression and all authorized case notes.
                    if(mission.identificationRequired())reply(peer,ritualSitesFrame());
                    reply(peer,mission.privateState(peer.slot));
                    sendCaseFile(peer);
                    if(voice!=null)reply(peer,"VOICEKEY|"+voice.port()+"|"+voice.register(peer.slot,peer.socket.getInetAddress()));else reply(peer,"INFO|Voice disabled on secure transport (NET-VOICE)");
                    for(LanChat.Entry line:radioHistory)reply(peer,line.frame());
                }
                case "GVIEW3D" -> {
                    if(!running||peer.slot!=GHOST_SEAT||p.size()!=1)throw new IllegalArgumentException("ghost view requires active ghost seat");
                    peer.ghostWorldMode=true;
                    reply(peer,"ACCEPT|GVIEW3D");
                    if(campaignProfile!=null){
                        reply(peer,"MODE|CAMPAIGN");
                        reply(peer,CastleRelations.hostView(campaignProfile).frame());
                    }
                    reply(peer,"SITE|"+map.site().name()+"|"+map.level().revision());
                    reply(peer,"HIDECONFIG|"+contract.hidingSpots());
                    reply(peer,"LIGHTS|"+lights.snapshot()+"|"+(lights.breaker()?1:0));
                    if(map.hasGenerator())reply(peer,"SOURCE|"+(lights.sourceRunning()?1:0));
                    reply(peer,"DOORS|"+map.doorSnapshot());
                    reply(peer,"WINDOWS|"+map.windowSnapshot());
                    reply(peer,ghostPose.staminaFrame(tick));
                    reply(peer,weather.state().packet());
                    if(voice!=null)reply(peer,"VOICEKEY|"+voice.port()+"|"+voice.register(peer.slot,peer.socket.getInetAddress()));else reply(peer,"INFO|Voice disabled on secure transport (NET-VOICE)");
                    reply(peer,"GTYPE|"+ghostType+"|"+ghostType.behavior());
                    for(String safeFrame:SafeAreaBarrier.wardFrames(map,tick))reply(peer,safeFrame);
                    reply(peer,ghostPose.frame(tick));sendGhostListening(peer,true);reply(peer,frenzyFrame());
                    if(twinCompanion!=null)reply(peer,twinCompanion.playerFrame(ghostType.ancient(),tick));
                    broadcastState();sendGhostPrompt();
                }
                case "GINPUT" -> {
                    if(!running||peer.slot!=GHOST_SEAT||!peer.ghostWorldMode||p.size()!=5)
                        throw new IllegalArgumentException("spectral input requires ghost view");
                    int dx=LanProtocol.integer(p.get(1),-100,100),dz=LanProtocol.integer(p.get(2),-100,100);
                    boolean bursting=LanProtocol.integer(p.get(3),0,1)==1;
                    acceptGhostPoseSequence(peer,LanProtocol.sequence(p.get(4)));
                    peer.realtimeInputMode=true;
                    if(dx==0&&dz==0){ghostPose.stopRealtime();return;}
                    int staminaBefore=ghostPose.stamina();
                    boolean moved;
                    try{moved=ghostPose.stepRealtime(dx,dz,tick,bursting,System.nanoTime());}
                    catch(IllegalArgumentException boundary){
                        if("spectral room boundary; use DRIFT".equals(boundary.getMessage())
                                ||"spectral hiding pocket is inaccessible".equals(boundary.getMessage())
                                ||"anti-ghost safe-area barrier".equals(boundary.getMessage()))return;
                        throw boundary;
                    }
                    if(!moved)return;
                    animation.moved(tick,ghostPose.stamina()<staminaBefore);
                    reply(peer,ghostPose.frame(tick));
                    sendGhostListening(peer,false);
                    if(lastRealtimeApparitionTick!=tick){
                        lastRealtimeApparitionTick=tick;
                        broadcastApparitions();
                        if(ghost.manifested()&&tick%5==0)broadcastGhostSound(LanSound.Cue.FOOTFALL);
                    }
                }
                case "GSTEP" -> {
                    if(!running||peer.slot!=GHOST_SEAT||!peer.ghostWorldMode||peer.realtimeInputMode
                            ||(p.size()!=4&&p.size()!=5))
                        throw new IllegalArgumentException("spectral movement requires ghost view");
                    int dx=LanProtocol.integer(p.get(1),-100,100),dz=LanProtocol.integer(p.get(2),-100,100);
                    boolean bursting=p.size()==5&&LanProtocol.integer(p.get(3),0,1)==1;
                    acceptGhostPoseSequence(peer,LanProtocol.sequence(p.get(p.size()-1)));
                    int staminaBefore=ghostPose.stamina();
                    ghostPose.step(dx,dz,tick,bursting);
                    animation.moved(tick,ghostPose.stamina()<staminaBefore);
                    reply(peer,"ACCEPT|GSTEP");reply(peer,ghostPose.frame(tick));
                    sendGhostListening(peer,true);
                    broadcastApparitions();
                    if(ghost.manifested()&&tick%5==0)broadcastGhostSound(LanSound.Cue.FOOTFALL);
                }
                case "GTURN" -> {
                    if(!running||peer.slot!=GHOST_SEAT||!peer.ghostWorldMode||p.size()!=3)
                        throw new IllegalArgumentException("spectral heading requires ghost view");
                    int heading=LanProtocol.integer(p.get(1),0,359);
                    acceptGhostPoseSequence(peer,LanProtocol.sequence(p.get(2)));
                    ghostPose.turn(heading);reply(peer,ghostPose.frame(tick));
                }
                case "HINPUT" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=5)
                        throw new IllegalArgumentException("hunter input requires world view");
                    int dx=LanProtocol.integer(p.get(1),-100,100),dz=LanProtocol.integer(p.get(2),-100,100);
                    boolean fast=LanProtocol.integer(p.get(3),0,1)==1;
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(4)));
                    peer.realtimeInputMode=true;
                    ensureActiveHunter(peer);
                    if(dx==0&&dz==0){world.stopRealtime(peer.slot);return;}
                    int oldRoom=hunterRooms[peer.slot];
                    boolean moved;
                    try{moved=world.moveRealtime(peer.slot,dx,dz,tick,fast,System.nanoTime());}
                    catch(IllegalArgumentException blocked){
                        if("blocked by world collision".equals(blocked.getMessage()))return;
                        if("frenzy sealed the van extraction threshold".equals(blocked.getMessage()))
                            sealedDoorRattle(peer);
                        throw blocked;
                    }
                    if(!moved)return;
                    hunterRooms[peer.slot]=world.body(peer.slot).room();
                    // HINPUT may arrive five times per host tick. Legacy STEP
                    // and MOVE keep separate, location-sensitive footsteps.
                    if(footstepStimulus.accept(peer.slot,tick))
                        recordSound(peer.slot,LanGhostPursuit.Sound.FOOTSTEP);
                    // Live motion must not resend every fixture, door, and body.
                    notifyHunters(world.bodyFrame(peer.slot,tick));
                    reply(peer,"HIDING|"+(world.hidden(peer.slot)?1:0));
                    if(oldRoom!=hunterRooms[peer.slot])broadcastState();
                }
                case "STEP" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||peer.realtimeInputMode||(p.size()!=4&&p.size()!=5))
                        throw new IllegalArgumentException("3D movement unavailable");
                    int dx=LanProtocol.integer(p.get(1),-100,100),dz=LanProtocol.integer(p.get(2),-100,100);
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(p.size()-1)));
                    ensureActiveHunter(peer);
                    boolean runningFast=p.size()==5&&LanProtocol.integer(p.get(3),0,1)==1;
                    boolean stepped;
                    try{
                        stepped=world.move(peer.slot,dx,dz,tick,runningFast);
                    }catch(IllegalArgumentException movementBlocked){
                        if("frenzy sealed the van extraction threshold".equals(movementBlocked.getMessage()))
                            sealedDoorRattle(peer);
                        throw movementBlocked;
                    }
                    hunterRooms[peer.slot]=world.body(peer.slot).room();
                    if(stepped)recordSound(peer.slot,LanGhostPursuit.Sound.FOOTSTEP);
                    reply(peer,"ACCEPT|STEP");broadcastWorld();broadcastState();
                }
                case "TURN" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||(p.size()!=3&&p.size()!=4))throw new IllegalArgumentException("3D heading unavailable");
                    int heading=LanProtocol.integer(p.get(1),0,359);
                    double pitch=p.size()==4?LanProtocol.integer(p.get(2),-1400,1400)/1000.0:peer.lensPitch;
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(p.size()-1)));
                    peer.lensPitch=pitch;
                    if(world.body(peer.slot).heading()!=heading){world.turn(peer.slot,heading);broadcastWorld();}
                }
                case "INTERACT" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=6)
                        throw new IllegalArgumentException("hunter interaction required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(5)));ensureActiveHunter(peer);
                    if(tick-peer.lastLightTick<3)throw new IllegalArgumentException("interaction refreshing");
                    double yaw=LanProtocol.integer(p.get(3),-3142,3142)/1000.0,pitch=LanProtocol.integer(p.get(4),-1400,1400)/1000.0;
                    var b=world.body(peer.slot);
                    if(Math.abs(Math.atan2(Math.sin(yaw-Math.toRadians(b.heading())),Math.cos(yaw-Math.toRadians(b.heading()))))>.025)
                        throw new IllegalArgumentException("interaction heading changed");
                    var observer=new LooseClutter.Observer(peer.slot,b.x(),b.y(),b.z(),yaw,pitch,!world.hidden(peer.slot),HunterPosture.eye(world.crouched(peer.slot)));
                    boolean[] present=new boolean[HUNTERS];for(int n=0;n<HUNTERS;n++)present[n]=seats[n]!=null||reserved[n]!=null;
                    var target=InteractionFocus.pick(map,observer,VanRackStock.aggregate(equipment,supplies,counters,present,droppedGear.worldKeys()));
                    if(target==null||!target.kind().name().equals(p.get(1))||!target.id().equals(p.get(2)))
                        throw new IllegalArgumentException("look directly at the visible object within reach");
                    switch(target.kind()){
                        case CLUTTER -> map.clutter().takeFocused(Integer.parseInt(target.id()),observer,tick);
                        case FIXTURE -> map.fixtures().toggleFocused(Integer.parseInt(target.id()),observer,tick);
                        case RACK -> {
                            String[] unit=target.id().split(":");String id=unit[0];var tier=EquipmentTiers.Tier.valueOf(unit[1]);
                            if(FieldEquipment.functional(id)){
                                if(equipment[peer.slot].owned(id)!=tier)throw new IllegalArgumentException("this tier belongs to another investigator");
                                if(droppedGear.heldInWorld(peer.slot,id))throw new IllegalArgumentException("instrument is physically dropped in the world");
                                equipment[peer.slot].equip(equipment[peer.slot].activeSlot(),id);sendEquipmentState(peer);
                            }else if(id.equals("HEALTH_SUPPLIES")||id.equals("SANITY_MEDICATION")){
                                var kind=id.equals("HEALTH_SUPPLIES")?FieldSupplies.Kind.HEALTH:FieldSupplies.Kind.SANITY;
                                var medicine=FieldSupplies.Tier.values()[tier.ordinal()];
                                if(supplies[peer.slot].stock(kind,medicine)==0)throw new IllegalArgumentException("medicine belongs to another investigator");
                                useMedicine(peer,kind,medicine);reply(peer,supplies[peer.slot].frame());broadcastProgress();
                            }else throw new IllegalArgumentException("deploy salt from K field actions or the held salt pouch");
                        }
                        case INTERFACE -> {
                            reply(peer,"INTERACTED|INTERFACE|"+target.id());
                            pinesRegister.acceptedStory(tick,target,observer);
                        }
                        case SWITCH -> {lights.toggle(Integer.parseInt(target.id()));notifyAllPeers("LIGHTS|"+lights.snapshot()+"|"+(lights.breaker()?1:0));}
                        case GENERATOR -> {if(!map.hasGenerator())throw new IllegalArgumentException("No remote generator");lights.setSourceRunning(!lights.sourceRunning());map.fixtures().power(lights.supplied());notifyAllPeers("SOURCE|"+(lights.sourceRunning()?1:0));}
                        case BREAKER -> {lights.setBreaker(!lights.breaker());map.fixtures().power(lights.supplied());notifyAllPeers("LIGHTS|"+lights.snapshot()+"|"+(lights.breaker()?1:0));}
                        case WINDOW -> map.toggleWindow(Integer.parseInt(target.id()));
                        case DOOR -> {
                            int id=Integer.parseInt(target.id());map.toggleDoor(id);
                            for(int n=0;n<HUNTERS;n++)if((seats[n]!=null||reserved[n]!=null)&&!map.traversable(world.body(n).x(),world.body(n).y(),world.body(n).z())){
                                map.toggleDoor(id);throw new IllegalArgumentException("doorway occupied");
                            }
                        }
                        case VAN_DOOR -> closeVanDoorsAndFinish(peer);
                    }
                    peer.lastLightTick=tick;reply(peer,"ACCEPT|INTERACT|"+target.name());
                    boolean rackMedicine=target.kind()==InteractionFocus.Kind.RACK
                        &&(target.id().startsWith("HEALTH_SUPPLIES:")
                            ||target.id().startsWith("SANITY_MEDICATION:"));
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,
                        AudioActionRouting.interaction(target.kind(),rackMedicine));
                    broadcastWorld();
                    if(target.kind()==InteractionFocus.Kind.VAN_DOOR)finishIfComplete();
                }
                case "TORCH" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));ensureActiveHunter(peer);
                    if(portableLights.at(peer.slot,"FLASHLIGHT")!=null)
                        throw new IllegalArgumentException("retrieve the placed flashlight first");
                    FieldEquipment torchKit=equipment[peer.slot];
                    if(torchKit.owned("FLASHLIGHT")==null||droppedGear.heldInWorld(peer.slot,"FLASHLIGHT"))
                        throw new IllegalArgumentException("flashlight not carried");
                    boolean enabled=!torchKit.powered("FLASHLIGHT");
                    torchKit.setPower("FLASHLIGHT",enabled);
                    notifyHunters("GEARFX|"+peer.slot+"|FLASHLIGHT|"+(enabled?1:0));
                    reply(peer,"ACCEPT|TORCH|"+(enabled?1:0));
                    actorCue(peer.slot,enabled?LanSound.Cue.DEVICE_ON:LanSound.Cue.DEVICE_OFF);
                }
                case "LIGHT" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter 3D light interaction required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    LanWorld.Body body=world.body(peer.slot);
                    int at=lights.aimed(map,body.x(),body.y(),body.z(),Math.toRadians(body.heading()));
                    if(at<0)throw new IllegalArgumentException("look toward a nearby wall switch");
                    if(tick-peer.lastLightTick<5)throw new IllegalArgumentException("switch cooling down");
                    peer.lastLightTick=tick;
                    boolean on=lights.toggle(at);
                    notifyAllPeers("LIGHTS|"+lights.snapshot()+"|"+(lights.breaker()?1:0));
                    reply(peer,"ACCEPT|LIGHT|"+at+"|"+(on?"ON":"OFF"));
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.SWITCH);
                }
                case "POWER" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter 3D breaker required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    LanWorld.Body body=world.body(peer.slot);
                    var breaker=RoomLighting.breaker(map);
                    if(breaker==null||body.room()!=breaker.room()||Math.abs(body.y()+1.3-breaker.y())>1.5||Math.hypot(body.x()-breaker.x(),body.z()-breaker.z())>1.5)throw new IllegalArgumentException("breaker out of reach");
                    lights.setBreaker(!lights.breaker());map.fixtures().power(lights.supplied());
                    notifyAllPeers("LIGHTS|"+lights.snapshot()+"|"+(lights.breaker()?1:0));
                    reply(peer,"ACCEPT|POWER|"+(lights.breaker()?"ON":"OFF"));
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.BREAKER);
                    if(lights.supplied())actorCue(peer.slot,LanSound.Cue.ELECTRIC_HUM);
                }
                case "VANDOOR" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter at cargo button required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    if(tick-peer.lastLightTick<4)
                        throw new IllegalArgumentException("door control cooling down");
                    LanWorld.Body user=world.body(peer.slot);
                    if(!map.van().nearDoorButton(user.x(),user.z()))
                        throw new IllegalArgumentException("van door button out of reach");
                    closeVanDoorsAndFinish(peer);
                    peer.lastLightTick=tick;
                    reply(peer,"ACCEPT|VANDOOR|CLOSED");
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.VAN_DOOR);
                    broadcastWorld();
                    finishIfComplete();
                }
                case "WINDOW" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)throw new IllegalArgumentException("window command unavailable");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    if(!world.window(peer.slot,tick))throw new IllegalArgumentException("no reachable window");
                    recordSound(peer.slot,LanGhostPursuit.Sound.DOOR);
                    reply(peer,"ACCEPT|WINDOW");broadcastWorld();
                }
                case "DEVICE" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=4)throw new IllegalArgumentException("device use unavailable");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));ensureActiveHunter(peer);
                    var b=world.body(peer.slot);map.fixtures().toggle(LanProtocol.integer(p.get(1),1,100),new LooseClutter.Observer(peer.slot,b.x(),b.y(),b.z(),Math.toRadians(b.heading()),LanProtocol.integer(p.get(2),-1400,1400)/1000.0,!world.hidden(peer.slot),HunterPosture.eye(world.crouched(peer.slot))),tick);
                    reply(peer,"ACCEPT|DEVICE");broadcastFixtures();
                }
                case "OBJECT" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=5)throw new IllegalArgumentException("physical object command unavailable");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(4)));ensureActiveHunter(peer);
                    if(world.hidden(peer.slot))throw new IllegalArgumentException("emerge before handling objects");
                    var body=world.body(peer.slot);
                    var observer=new LooseClutter.Observer(peer.slot,body.x(),body.y(),body.z(),Math.toRadians(body.heading()),LanProtocol.integer(p.get(3),-1400,1400)/1000.0,true,HunterPosture.eye(world.crouched(peer.slot)));
                    map.clutter().action(p.get(1),LanProtocol.integer(p.get(2),1,500),observer,tick);
                    reply(peer,"ACCEPT|OBJECT");broadcastClutter();
                }
                case "DOOR","OPENDOOR" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)throw new IllegalArgumentException("door command unavailable");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    if(p.get(0).equals("OPENDOOR")){
                        var body=world.body(peer.slot);
                        var nearest=map.nearestDoor(body.x(),body.y(),body.z());
                        if(nearest!=null&&map.doorOpen(nearest.id())){
                            reply(peer,"ACCEPT|DOOR");break;
                        }
                    }
                    if(!world.door(peer.slot,tick))throw new IllegalArgumentException("no reachable door");
                    recordSound(peer.slot,LanGhostPursuit.Sound.DOOR);
                    reply(peer,"ACCEPT|DOOR");broadcastWorld();
                }
                case "MOVE" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=3)throw new IllegalArgumentException("hunter command unavailable");
                    if(peer.worldMode)throw new IllegalArgumentException("room jumps disabled in 3D mode");
                    int target=LanProtocol.integer(p.get(1),0,HouseMap.ROOM_COUNT-1);
                    long seq=LanProtocol.sequence(p.get(2));
                    acceptHunterSequence(peer,seq);
                    ensureActiveHunter(peer);
                    int at=hunterRooms[peer.slot];
                    if(target==at||!map.adjacentRooms(at).contains(target))
                        throw new IllegalArgumentException("room not adjacent");
                    if(frenzy.sealed()&&target==HouseMap.EXTRACTION_ROOM
                            &&at!=HouseMap.EXTRACTION_ROOM){
                        sealedDoorRattle(peer);
                        throw new IllegalArgumentException("frenzy sealed the extraction threshold");
                    }
                    // Room-level topology proof only; physical door and body collision still need synced transform validation.
                    hunterRooms[peer.slot]=target;world.setRoom(peer.slot,target);recordSound(peer.slot,LanGhostPursuit.Sound.FOOTSTEP);reply(peer,"ACCEPT|MOVE|"+target);broadcastState();broadcastWorld();
                }
                case "JUMP" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter jump requires world view");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));ensureActiveHunter(peer);
                    world.jump(peer.slot,tick);reply(peer,"ACCEPT|JUMP");broadcastWorld();
                }
                case "CROUCH" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=3)throw new IllegalArgumentException("hunter posture requires world view");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));ensureActiveHunter(peer);
                    world.posture(peer.slot,LanProtocol.integer(p.get(1),0,1)==1);
                    reply(peer,"HIDING|"+(world.hidden(peer.slot)?1:0));broadcastWorld();
                }
                case "HIDE" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter hiding requires world view");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    boolean concealed=world.toggleHide(peer.slot);
                    reply(peer,"HIDING|"+(concealed?1:0));
                }
                case "VANMON" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter van display required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    if(!contract.sanityMonitor()&&!contract.activityMonitor())
                        throw new IllegalArgumentException("monitors disabled by contract");
                    if(!insideVan(peer.slot))throw new IllegalArgumentException("van monitors are only usable in the van");
                    if(tick-peer.lastMonitorTick<5)throw new IllegalArgumentException("monitor update cooldown");
                    boolean monitorActivation=tick-peer.lastMonitorTick>100;
                    peer.lastMonitorTick=tick;
                    int[] sane=new int[HUNTERS];
                    for(int i=0;i<HUNTERS;i++)
                        sane[i]=contract.sanityMonitor()&&seats[i]!=null?100-mission.stress(i):-1;
                    int activity=contract.activityMonitor()?monitor.sample(tick,ghost.energy()):0;
                    reply(peer,new VanTelemetry.Display(tick,activity,sane).frame());
                    if(monitorActivation)actorCue(peer.slot,LanSound.Cue.MONITOR_HUM);
                }
                case "GEARSTATE" -> {
                    if(peer.slot==GHOST_SEAT||p.size()!=1)throw new IllegalArgumentException("hunter rack state only");
                    reply(peer,supplies[peer.slot].frame());
                    sendEquipmentState(peer);
                }
                case "GEARREFILL" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter equipment service only");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    if(map.van().stationAt(world.body(peer.slot).x(),world.body(peer.slot).z())
                            !=VanStaging.Station.EQUIPMENT)
                        throw new IllegalArgumentException("recharge at the actual van equipment rack");
                    if(cameras.at(peer.slot)!=null)
                        throw new IllegalArgumentException("retrieve deployed camera before recharging");
                    if(droppedGear.hasOwner(peer.slot))
                        throw new IllegalArgumentException("retrieve dropped equipment before rack service");
                    if(recorders[peer.slot].recording())stopRecording(peer.slot);
                    equipment[peer.slot].rechargeAtVan();
                    reply(peer,"ACCEPT|GEARREFILL|FILM, COLLECTION KITS AND BATTERIES RESTORED");
                    actorCue(peer.slot,LanSound.Cue.DEVICE_ON);
                    sendEquipmentState(peer);
                }
                case "GEARBUY" -> {
                    if(peer.slot==GHOST_SEAT||p.size()!=4||(!running&&everStarted)||(running&&!peer.worldMode))
                        throw new IllegalArgumentException("hunter equipment purchase only");
                    String id=p.get(1);
                    EquipmentTiers.Tier tier=EquipmentTiers.Tier.valueOf(p.get(2));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));
                    ensureActiveHunter(peer);
                    if(running&&map.van().stationAt(world.body(peer.slot).x(),world.body(peer.slot).z())
                            !=VanStaging.Station.EQUIPMENT)
                        throw new IllegalArgumentException("purchase upgrades at the equipment rack");
                    if(id.equals("SOUND_RECORDER")&&recorders[peer.slot].recording())
                        throw new IllegalArgumentException("stop recording before upgrading hardware");
                    if(inventoryProfile()!=null)throw new IllegalArgumentException("Saved gear is issued; buy supplies at the host campaign depot");
                    if(droppedGear.heldInWorld(peer.slot,id))
                        throw new IllegalArgumentException("retrieve dropped instrument before upgrading");
                    int cost=equipment[peer.slot].upgradePrice(id,tier);
                    if(!supplies[peer.slot].spend(cost))
                        throw new IllegalArgumentException("insufficient credits for instrument");
                    equipment[peer.slot].upgrade(id,tier);
                    reply(peer,"ACCEPT|GEARBUY|"+id+"|"+tier);
                    actorCue(peer.slot,LanSound.Cue.PURCHASE);
                    reply(peer,supplies[peer.slot].frame());
                    sendEquipmentState(peer);
                }
                case "GEAREQUIP" -> {
                    if(peer.slot==GHOST_SEAT||p.size()!=4||(!running&&everStarted)||(running&&!peer.worldMode))
                        throw new IllegalArgumentException("hunter loadout only");
                    int slot=LanProtocol.integer(p.get(1),0,FieldEquipment.SLOTS-1);
                    String id=p.get(2);
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));
                    ensureActiveHunter(peer);
                    if(running&&map.van().stationAt(world.body(peer.slot).x(),world.body(peer.slot).z())
                            !=VanStaging.Station.EQUIPMENT)
                        throw new IllegalArgumentException("change field equipment at the van rack");
                    if(droppedGear.heldInWorld(peer.slot,id))
                        throw new IllegalArgumentException("instrument is dropped in the world, not on the rack");
                    equipment[peer.slot].equip(slot,id);
                    if(running){
                        if(rackEvents.size()>=256)rackEvents.removeFirst();
                        rackEvents.addLast(new RackExchange(tick,peer.slot,slot,id));
                    }
                    reply(peer,"ACCEPT|GEAREQUIP|"+slot+"|"+id);
                    actorCue(peer.slot,LanSound.Cue.PICKUP);
                    sendEquipmentState(peer);
                }
                case "GEARSLOT" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=3)
                        throw new IllegalArgumentException("hunter gear slot only");
                    int slot=LanProtocol.integer(p.get(1),0,FieldEquipment.SLOTS-1);
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));
                    ensureActiveHunter(peer);
                    equipment[peer.slot].selectSlot(slot);
                    actorCue(peer.slot,LanSound.Cue.SELECT);
                    sendEquipmentState(peer);
                }
                case "GEARDROP" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter required to drop equipment");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));ensureActiveHunter(peer);
                    FieldEquipment kit=equipment[peer.slot];String tool=kit.active();
                    if(portableLights.at(peer.slot,tool)!=null
                            ||tool.equals("DOTS_PROJECTOR")&&dots.at(peer.slot)!=null
                            ||tool.equals("VIDEO_CAMERA")&&cameras.at(peer.slot)!=null
                            ||tool.equals("TRIPOD")&&tripods.at(peer.slot)!=null
                            ||tool.equals("GHOST_WRITING_BOOK")&&writingBook.placed()
                            ||vanSensors.count(peer.slot,tool)>0
                            ||tool.equals("SOUND_RECORDER")&&recorders[peer.slot].recording())
                        throw new IllegalArgumentException("retrieve or stop deployed equipment before dropping it");
                    var item=droppedGear.drop(equipment[peer.slot],peer.slot,world.body(peer.slot),map);
                    if(kit.powered(tool)){
                        kit.setPower(tool,false);notifyHunters("GEARFX|"+peer.slot+"|"+tool+"|0");
                    }
                    notifyHunters(item.frame());reply(peer,"ACCEPT|GEARDROP|"+item.id());
                    sendEquipmentState(peer);broadcastRack();actorCue(peer.slot,LanSound.Cue.DROP);
                }
                case "GEARPICK" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=3)
                        throw new IllegalArgumentException("physical hunter required to pick up equipment");
                    long id=LanProtocol.integer(p.get(1),1,LanDroppedGear.MAX_ID);
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));ensureActiveHunter(peer);
                    var item=droppedGear.pickup(equipment[peer.slot],peer.slot,id,world.body(peer.slot),map);
                    notifyHunters("GEARDROP|TAKE|"+item.id());reply(peer,"ACCEPT|GEARPICK|"+item.id());
                    sendEquipmentState(peer);broadcastRack();actorCue(peer.slot,LanSound.Cue.PICKUP);
                }
                case "RECPLAY" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("hunter recorder playback only");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    if(!equipment[peer.slot].active().equals("SOUND_RECORDER"))
                        throw new IllegalArgumentException("hold the sound recorder");
                    if(recorders[peer.slot].recording())
                        throw new IllegalArgumentException("stop recording before playback");
                    if(tick-lastRecordingPlayback[peer.slot]<20)
                        throw new IllegalArgumentException("recorder playback refreshing");
                    var clip=recorders[peer.slot].latest();
                    if(!equipment[peer.slot].ready("SOUND_RECORDER",tick))
                        throw new IllegalArgumentException("recorder refreshing or battery empty");
                    lastRecordingPlayback[peer.slot]=tick;
                    equipment[peer.slot].sampled("SOUND_RECORDER",tick);
                    for(String packet:clip.frames())reply(peer,packet);
                    reply(peer,"ACCEPT|RECPLAY|"+clip.samples().size()+" recorded sounds");
                    actorCue(peer.slot,LanSound.Cue.DEVICE_ON);
                }
                case "GEARPLACE" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    FieldEquipment gear=equipment[peer.slot];
                    String tool=gear.active();
                    if(!tool.equals("FIRELIGHT")&&!tool.equals("FLASHLIGHT"))
                        throw new IllegalArgumentException("held tool is not a portable ground light");
                    LanWorld.Body body=world.body(peer.slot);
                    if(body.room()>=HouseMap.INDOOR_ROOMS)
                        throw new IllegalArgumentException("portable light requires an indoor floor");
                    LanPortableLights.Light installed=portableLights.placeOrRetrieve(
                        peer.slot,tool,body,gear.owned(tool),gear.powered(tool));
                    if(installed==null){
                        notifyHunters("PORTABLE|CLEAR|"+peer.slot+"|"+tool);
                        reply(peer,"ACCEPT|GEARPLACE|RETRIEVED");
                    }else{
                        notifyHunters(installed.frame());
                        reply(peer,"ACCEPT|GEARPLACE|PLACED");
                    }
                    actorCue(peer.slot,AudioActionRouting.portableLight(installed!=null));
                }
                case "GEARUSE" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||(p.size()!=2&&p.size()!=3))
                        throw new IllegalArgumentException("hunter instrument required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    FieldEquipment gear=equipment[peer.slot];
                    String id=gear.active();
                    if(FieldEquipment.EMPTY.equals(id))
                        throw new IllegalArgumentException("empty equipment slot cannot use a device");
                    int rotation=p.size()==3?LanProtocol.integer(p.get(2),0,359):0;
                    if(rotation!=0&&!ToolBeltHud.placeable(id))
                        throw new IllegalArgumentException("rotation requires a placeable tool");
                    // Picking up a deployed instrument requires reach, even when its battery is flat.
                    boolean retrieving=id.equals("DOTS_PROJECTOR")&&dots.at(peer.slot)!=null
                        ||id.equals("VIDEO_CAMERA")&&cameras.at(peer.slot)!=null;
                    if(!retrieving&&!gear.ready(id,tick))
                        throw new IllegalArgumentException(
                            gear.batterySecondsLeft(id)==0?
                                "battery empty - recharge at van":"instrument refreshing");
                    int room=world.body(peer.slot).room();
                    EquipmentTiers.Stage stage=gear.stage(id);
                    String reading;
                    SpiritBoxResponses.Phrase spiritReply=null;
                    switch(id){
                        case "EMF_READER", "THERMOMETER" -> {
                            // The probe ALWAYS measures the current air/field.
                            // Its reach limits whether it receives a *distant ghost event*,
                            // not whether ordinary environmental readings exist.
                            double distance=Math.hypot(
                                world.body(peer.slot).x()-ghostPose.pose().x(),
                                world.body(peer.slot).z()-ghostPose.pose().z());
                            int eventAge=tick-lastEvidenceEventTick;
                            int eventPower=eventAge>=0&&eventAge<=40
                                ?Math.max(0,lastEvidenceEventPower-eventAge/7):0;
                            boolean inReach=distance<=stage.reachCm()/100.0;
                            int origin=inReach?lastEvidenceEventRoom:-1;
                            boolean thermal=id.equals("THERMOMETER");
                            mission.setEvidenceHeating(lights.supplied());
                            LanCase.Report measure=mission.scanMeasured(peer.slot,
                                thermal?LanCase.Tool.THERMOMETER:LanCase.Tool.EMF,
                                room,ghost.room(),tick,origin,inReach?eventPower:0,
                                GhostEvidenceProfile.emfSuppressed(ghostType));
                            if(!measure.accepted())throw new IllegalArgumentException("instrument unavailable");
                            taskDone(thermal?ContractRewards.Task.THERMAL_SAMPLE:ContractRewards.Task.EMF_SAMPLE);
                            reading=measure.message().substring(measure.message().indexOf(" - ")+3)
                                .replace("Â°","deg ");
                            // Never append a supernatural validity assessment.
                        }
                        case "SPIRIT_BOX" -> {
                            // This instrument responds ONLY to a real, recent host
                            // vocal action that is within this actual tier's reach.
                            boolean voiced=lastVocalEventTick>=0;
                            double distance=Math.hypot(world.body(peer.slot).x()-ghostPose.pose().x(),
                                world.body(peer.slot).z()-ghostPose.pose().z());
                            boolean replyNow=SpiritBoxResponses.qualifies(room,ghost.room(),
                                lastVocalEventRoom,lastVocalEventTick,tick,voiced,
                                mission.allowsEvidence(HardEvidenceQuota.Family.SPIRIT_BOX),
                                distance,stage.reachCm()/100.0,
                                lastSpiritReplyEventTick[peer.slot]);
                            if(replyNow){
                                spiritReply=SpiritBoxResponses.choose(lastVocalEventTick,peer.slot);
                                lastSpiritReplyEventTick[peer.slot]=lastVocalEventTick;
                            }
                            taskDone(ContractRewards.Task.SPIRIT_SAMPLE);
                            reading=SpiritBoxResponses.observation(spiritReply);
                        }
                        case "SOUND_RECORDER" -> {
                            if(recorders[peer.slot].recording()){
                                stopRecording(peer.slot);
                            }else{
                                recorders[peer.slot].start(gear.owned(id),tick);
                                gear.setPower(id,true);
                            }
                            reading=recorders[peer.slot].status(tick);
                        }
                        case "DOTS_PROJECTOR" -> {
                            if(room>=HouseMap.INDOOR_ROOMS)
                                throw new IllegalArgumentException("D.O.T.S. projection requires a room");
                            LanDotsProjectors.Placement placed=dots.placeOrRemove(peer.slot,room,
                                world.body(peer.slot).x(),world.body(peer.slot).y(),world.body(peer.slot).z(),
                                gear.owned(id),Math.floorMod(world.body(peer.slot).heading()+rotation,360));
                            if(placed==null){
                                gear.setPower(id,false);notifyHunters("DOTS|POWER|"+peer.slot+"|0");
                                reading="Projector retrieved / emission ended";
                                notifyHunters("DOTS|CLEAR|"+peer.slot);
                            }else{
                                gear.setPower(id,true);notifyHunters("DOTS|POWER|"+peer.slot+"|1");
                                reading="Projector placed / projected field active";
                                notifyHunters(placed.frame());
                            }
                        }
                        case "UV_LIGHT" -> {
                            boolean enabled=gear.toggle(id);
                            notifyHunters("GEARFX|"+peer.slot+"|UV_LIGHT|"+(enabled?1:0));
                            reading=enabled&&!uvEvidence.visible(map,world.body(peer.slot),gear.owned(id),tick,true,world.crouched(peer.slot)).isEmpty()
                                ?"UV light / genuine surface trace":"UV light / no visible trace";
                        }
                        case "FLASHLIGHT","HEAD_GEAR","FIRELIGHT" -> {
                            LanPortableLights.Light placed=portableLights.at(peer.slot,id);
                            LanWorld.Body holder=world.body(peer.slot);
                            if(placed!=null&&(placed.room()!=holder.room()
                                    ||Math.hypot(placed.x()-holder.x(),placed.z()-holder.z())>1.5))
                                throw new IllegalArgumentException("toggle placed light at its location");
                            boolean enabled=gear.toggle(id);
                            LanPortableLights.Light changed=portableLights.powered(
                                peer.slot,id,enabled);
                            if(changed!=null)notifyHunters(changed.frame());
                            reading=switch(id){
                                case "FLASHLIGHT" -> "Flashlight "+(enabled?"on":"off");
                                case "HEAD_GEAR" -> "Night vision "+(enabled?"on":"off");
                                default -> "Firelight "+(enabled?"lit":"extinguished");
                            };
                            notifyHunters("GEARFX|"+peer.slot+"|"+id+"|"+(enabled?1:0));
                        }
                        case "VIDEO_CAMERA" -> {
                            if(cameras.at(peer.slot)==null&&gear.batterySecondsLeft(id)==0)
                                throw new IllegalArgumentException("camera battery empty: return to van");
                            LanWorld.Body cameraBody=world.body(peer.slot);
                            if(rotation!=0)cameraBody=new LanWorld.Body(cameraBody.x(),
                                cameraBody.y(),cameraBody.z(),
                                Math.floorMod(cameraBody.heading()+rotation,360),cameraBody.room());
                            LanVideoCameras.Camera station=cameras.placeOrRetrieve(
                                peer.slot,cameraBody,gear.owned(id),
                                tripods.near(cameraBody,.9));
                            gear.setPower(id,station!=null);
                            if(station==null){
                                reading="Video camera retrieved / feed ended";
                                notifyHunters("CAMERA|CLEAR|"+peer.slot);
                            }else{
                                reading="Video camera recording / live feed available in van";
                                notifyHunters(station.frame());
                                notifyHunters("CAMERA|POWER|"+peer.slot+"|1");
                            }
                        }
                        case "PHOTO_CAMERA" -> {
                            int remaining=gear.expend(id);
                            var lens=heldCamera(peer);
                            var print=capturedPhotoClues.computeIfAbsent(peer.slot,
                                key->java.util.EnumSet.noneOf(GhostFieldGuide.Clue.class));
                            if(lens!=null){
                                var primary=ghostPose.pose();
                                boolean signature=animation.signatureVisible(tick);
                                if(exposeFigure(peer,lens,"a",primary,signature))
                                    print.add(GhostFieldGuide.figureClue(GhostFieldGuide.FigureView.PHOTO,livingHuntersIn(primary.room())));
                                if(twinCompanion!=null&&exposeFigure(peer,lens,"b",twinCompanion.pose(),signature))
                                    print.add(GhostFieldGuide.figureClue(GhostFieldGuide.FigureView.PHOTO,livingHuntersIn(twinCompanion.pose().room())));
                            }
                            var contact=lastLocalPattern[peer.slot];
                            boolean pattern=lens!=null&&contact!=null&&tick-contact.tick()<=3
                                &&LanCameraSight.seesHeld(map,lens,contact.pose(),true,ghostType,"a",false,
                                    world.crouched(peer.slot),peer.lensPitch,true);
                            if(!print.isEmpty()||pattern)print.add(GhostFieldGuide.Clue.PHOTO_SHAPE);
                            reading="Exposure captured / "+remaining+" frames remaining";
                        }
                        case "IGNITER" -> {
                            int remaining=gear.expend(id);
                            reading="Igniter sparked / "+remaining+" uses remaining";
                            notifyHunters("GEARFX|"+peer.slot+"|IGNITER|1");
                        }
                        case "INCENSE" -> {
                            int remaining=gear.expend(id);
                            reading="Incense burning / "+remaining+" bundles remaining";
                            LanWorld.Body body=world.body(peer.slot);
                            int duration=EquipmentTiers.stage(id,gear.owned(id)).batterySeconds()*10;
                            notifyHunters("BURN|INCENSE|"+room+"|"+
                                Math.round(body.x()*1000)+"|"+Math.round(body.z()*1000)+
                                "|"+(tick+Math.max(10,duration)));
                        }
                        case "ECTOPLASM_SAMPLER","RESONANCE_TUNER",
                                "BAROMETRIC_PROBE","SEISMIC_RECORDER","SPECTRAL_PRISM",
                                "OBJECT_IMPRINT_SCANNER",
                                "SPECTRAL_FREQUENCY_ANALYZER" -> {
                            LanWorld.Body body=world.body(peer.slot);
                            boolean stationary=id.equals("SEISMIC_RECORDER")
                                ||id.equals("LASER_GRID");
                            SensorStation station=sensorStations.get(peer.slot);
                            if(stationary&&(station==null||!station.id().equals(id))){
                                if(room>=HouseMap.INDOOR_ROOMS)
                                    throw new IllegalArgumentException("place the sensor indoors");
                                station=new SensorStation(id,room,body.x(),body.z());
                                sensorStations.put(peer.slot,station);
                                notifyHunters("FIELD|"+id+" PLACED IN "+map.roomName(body.x(),body.z()));
                            }
                            double originX=stationary?station.x():body.x();
                            double originZ=stationary?station.z():body.z();
                            int sourceRoom=stationary?station.room():room;
                            double range=Math.hypot(originX-ghostPose.pose().x(),
                                originZ-ghostPose.pose().z());
                            boolean collector=id.equals("ECTOPLASM_SAMPLER")||id.equals("OBJECT_IMPRINT_SCANNER");
                            if(collector&&gear.remaining(id)<1)
                                throw new IllegalArgumentException("collection kit empty");
                            boolean sourceInView=sourceRoom==lastEvidenceEventRoom;
                            if(id.equals("SPECTRAL_PRISM")){
                                var lens=new LanVideoCameras.Camera(peer.slot,room,body.x(),body.y(),body.z(),
                                    body.heading(),gear.owned(id));
                                var primary=ghostPose.pose();
                                var companion=twinCompanion==null?null:twinCompanion.pose();
                                boolean signature=animation.signatureVisible(tick);
                                boolean first=primary.room()==lastEvidenceEventRoom&&cameraFigure(peer,lens,primary,
                                    "a",livingHuntersIn(primary.room()),signature,false);
                                boolean second=companion!=null&&companion.room()==lastEvidenceEventRoom
                                    &&cameraFigure(peer,lens,companion,"b",livingHuntersIn(companion.room()),signature,false);
                                sourceInView=first||second;
                                range=first?Math.hypot(body.x()-primary.x(),body.z()-primary.z()):Double.MAX_VALUE;
                                if(second)range=Math.min(range,Math.hypot(body.x()-companion.x(),body.z()-companion.z()));
                            }
                            AdditionalEvidence.Sample sample=collector
                                ?surfaceDeposits.collect(id,ghostType,mission.hardEvidenceQuota(),tick,body,stage)
                                :AdditionalEvidence.measure(id,ghostType,mission.hardEvidenceQuota(),tick,
                                    lastEvidenceEventTick,lastEvidenceEventPower,lastEvidenceEventAction,
                                    sourceInView,range,stage);
                            reading=sample.reading();
                            // Only a successful physical collection spends a charge.
                            if(sample.detected()&&collector)gear.expend(id);
                        }
                        case "EMF_ARRAY","THERMAL_BEACON","MOTION_SENSOR","SOUND_SENSOR","LASER_GRID" -> {
                            LanWorld.Body body=world.body(peer.slot);
                            if(room>=HouseMap.INDOOR_ROOMS)
                                throw new IllegalArgumentException("deploy the probe inside");
                            VanSensorStations.Change change=vanSensors.placeOrRetrieve(
                                peer.slot,id,room,body.x(),body.y(),body.z(),gear.owned(id));
                            if(change.removed()!=null){
                                int removed=change.removed().id();
                                latestSensorReadings.remove(removed);
                                fieldDetectors.removed(removed);
                                notifyHunters("SENSOR|CLEAR|"+removed);
                                reading="Node "+removed+" retrieved / "+
                                    vanSensors.count(peer.slot,id)+" stations active";
                            }else{
                                for(int n=0;n<HUNTERS;n++)if(seats[n]!=null)
                                    reply(seats[n],change.placed().frame(seats[n].sensorElevation));
                                reading="Node "+change.placed().id()+" placed in "+
                                    map.roomName(room)+" / "+vanSensors.count(peer.slot,id)+
                                    " of "+VanSensorStations.capacity(id,gear.owned(id));
                            }
                            gear.setPower(id,vanSensors.count(peer.slot,id)>0);
                            if(id.equals("LASER_GRID"))notifyHunters("LASER|POWER|"+peer.slot+"|"+(gear.powered(id)?1:0));
                        }
                        case "ANCHOR_TRIANGULATOR" -> {
                            LanWorld.Body body=world.body(peer.slot);
                            if(lastEvidenceEventRoom<0||tick-lastEvidenceEventTick>80
                                    ||lastEvidenceEventRoom!=room)
                                reading="No recent source bearing / sweep another room";
                            else{
                                double bearing=Math.toDegrees(Math.atan2(
                                    ghostPose.pose().z()-body.z(),ghostPose.pose().x()-body.x()));
                                // Bearing is coarse because this is a survey aid,
                                // not a forbidden exact ghost-coordinate client feed.
                                int compass=Math.floorMod((int)Math.round(bearing/45.0),8);
                                reading="Recent source bearing sector "+compass+"/8";
                            }
                        }
                        case "RITUAL_ANCHOR_METER" -> {
                            boolean nearAnchor=room==mission.ritualRoom()
                                &&mission.ritualProgress()>=0;
                            reading=nearAnchor?"Anchor needle "+mission.ritualProgress()+
                                "% / "+(mission.activeRite()==null?"no pattern":
                                mission.activeRite().name()):"No local anchor oscillation";
                        }
                        case "WARD_STABILITY_PROBE" -> {
                            LanWorld.Body body=world.body(peer.slot);
                            reading=counters.wardsAt(body.x(),body.y(),body.z(),tick)
                                ?"Ward field stable / local barrier active":
                                "No active ward field detected";
                        }
                        case "CHALK_SIGIL_KIT" -> {
                            if(gear.remaining(id)<1)
                                throw new IllegalArgumentException("no chalk charges left");
                            if(counters.charges(peer.slot,HunterCounters.Kind.WARD)<1)
                                throw new IllegalArgumentException("no ward capacity remaining");
                            HunterCounters.Marker marker=counters.deploy(peer.slot,
                                HunterCounters.Kind.WARD,world.body(peer.slot),map,tick);
                            int remaining=gear.expend(id);
                            notifyHunters(marker.frame());
                            reading="Chalk ward drawn / "+remaining+" chalk charges left";
                        }
                        case "TRIPOD" -> {
                            LanWorld.Body body=world.body(peer.slot);
                            if(room>=HouseMap.INDOOR_ROOMS)
                                throw new IllegalArgumentException("tripod requires an indoor room");
                            VanTripods.Stand existing=tripods.at(peer.slot);
                            if(existing!=null&&existing.room()==body.room()
                                    &&Math.hypot(existing.x()-body.x(),existing.z()-body.z())<=1.5)
                                for(LanVideoCameras.Camera camera:cameras.all())
                                    if(camera.room()==existing.room()
                                            &&Math.hypot(camera.x()-existing.x(),
                                                camera.z()-existing.z())<=.25)
                                        throw new IllegalArgumentException(
                                            "retrieve mounted camera before tripod");
                            VanTripods.Stand stand=tripods.placeOrRetrieve(
                                peer.slot,body,gear.owned(id));
                            if(stand==null){
                                reading="Camera stand folded and retrieved";
                                notifyHunters("TRIPOD|CLEAR|"+peer.slot);
                            }else{
                                reading="Camera tripod planted in "+map.roomName(stand.room());
                                notifyHunters(stand.frame());
                            }
                        }
                        case "CRUCIFIX","SALT" -> {
                            HunterCounters.Kind kind=id.equals("CRUCIFIX")
                                ?HunterCounters.Kind.CROSS:HunterCounters.Kind.SALT;
                            var marker=counters.deploy(peer.slot,kind,
                                world.body(peer.slot),map,tick);
                            if(stage.capacity()>0)gear.expend(id);
                            notifyHunters(marker.frame());
                            sendCounterAmmo(peer);
                            reading=id.equals("CRUCIFIX")
                                ?"Protective cross physically deployed"
                                :"Salt placed on the floor for passing entities";
                        }
                        case "SANITY_MEDICATION" -> {
                            var medicine=supplies[peer.slot].best(FieldSupplies.Kind.SANITY);
                            if(medicine==null)throw new IllegalArgumentException(
                                "no purchased sanity medication available");
                            useMedicine(peer,FieldSupplies.Kind.SANITY,medicine);
                            reply(peer,supplies[peer.slot].frame());
                            reading="Sanity medicine administered / stress "+
                                mission.stress(peer.slot);
                            broadcastProgress();
                        }
                        case "PARABOLIC_MICROPHONE" -> {
                            var body=world.body(peer.slot);
                            boolean audible=tick>=lastGhostSoundTick
                                &&tick-lastGhostSoundTick<=30&&room==ghost.room()
                                &&Math.hypot(body.x()-ghostPose.pose().x(),
                                    body.z()-ghostPose.pose().z())
                                    <=stage.reachCm()/100.0;
                            reading=audible?"Directional microphone / recent audible pulse":
                                "Directional microphone / ambient noise only";
                        }
                        case "CLIPBOARDS","OBJECTIVE_BOARD" -> {
                            sendCaseFile(peer);
                            reading=id.equals("CLIPBOARDS")
                                ?"Case notes refreshed / open investigation journal"
                                :"Contract board / "+mission.testedCount()+
                                    " direct tests recorded";
                        }
                        case "COMPUTER","SITE_MAP","SANITY_MONITOR",
                                "SITE_ACTIVITY_MONITOR","SOUND_MONITOR" -> {
                            if(room!=HouseMap.EXTRACTION_ROOM)
                                throw new IllegalArgumentException(
                                    "fixed monitoring console is installed in the van");
                            reading=switch(id){
                                case "COMPUTER" -> "Camera console / "+cameras.all().size()+
                                    " active source feeds";
                                case "SITE_MAP" -> "Site map / "+
                                    map.roomName(room)+" / inspect installed sensor coverage";
                                case "SANITY_MONITOR" -> "Hunter "+peer.slot+
                                    " / health "+mission.health(peer.slot)+
                                    " / stress "+mission.stress(peer.slot);
                                case "SITE_ACTIVITY_MONITOR" -> "Activity meter / "+
                                    (tick>=lastEvidenceEventTick&&tick-lastEvidenceEventTick<=40
                                        ?Math.max(0,lastEvidenceEventPower-
                                            (tick-lastEvidenceEventTick)/7):0)+"/10";
                                case "SOUND_MONITOR" -> "Audio monitor / "+
                                    (tick>=lastGhostSoundTick&&tick-lastGhostSoundTick<=30
                                        ?"recent audio pulse":"no recent audio pulse");
                                default -> throw new AssertionError(id);
                            };
                        }
                        case "GHOST_WRITING_BOOK" -> {
                            if(room>=HouseMap.INDOOR_ROOMS)
                                throw new IllegalArgumentException("writing book requires an interior room");
                            LanWorld.Body body=world.body(peer.slot);
                            if(!writingBook.placed()){
                                writingBook.place(peer.slot,room,tick,body.x(),body.y(),body.z(),
                                    gear.owned(id));
                                notifyHunters(writingBook.deploymentFrame());
                                reading="Writing book placed at physical location / page blank";
                            }else if(writingBook.reachable(body,1.6)){
                                reading="Writing book / "+writingBook.inspect(room);
                            }else reading="No writing book within reach";
                        }
                        default -> throw new IllegalArgumentException("device has no working backend");
                    }
                    if(!retrieving)gear.sampled(id,tick);
                    if(gear.batterySecondsLeft(id)>=0)
                        reply(peer,"GEARPOWER|"+id+"|"+gear.batterySecondsLeft(id)+
                            "|"+(gear.powered(id)?1:0));
                    if(!id.equals("VIDEO_CAMERA")&&!id.equals("PHOTO_CAMERA"))
                        notifyHunters(casefile.recordDevice(tick,peer.slot,room,id,
                            LanEvidenceJournal.Finding.OBSERVED,reading));
                    reply(peer,"ACCEPT|GEARUSE|"+id+"|"+reading);
                    LanSound.Cue deviceCue=switch(id){
                        case "PHOTO_CAMERA"->LanSound.Cue.CAMERA;
                        case "GHOST_WRITING_BOOK"->reading.startsWith("Writing book placed")
                            ?LanSound.Cue.DROP:LanSound.Cue.BOOK;
                        case "SPIRIT_BOX"->LanSound.Cue.SPIRIT_BOX_STATIC;
                        case "EMF_READER","THERMOMETER","UV_LIGHT",
                                "SOUND_RECORDER"->LanSound.Cue.SCANNER;
                        case "DOTS_PROJECTOR"->dots.at(peer.slot)==null
                                    ?LanSound.Cue.DOTS_STOP:LanSound.Cue.DOTS_MOTOR;
                        case "FIRELIGHT"->gear.powered(id)
                                    ?LanSound.Cue.FIRELIGHT_IGNITE:LanSound.Cue.FIRELIGHT_OUT;
                        case "FLASHLIGHT","HEAD_GEAR","VIDEO_CAMERA"->gear.powered(id)
                                    ?LanSound.Cue.DEVICE_ON:LanSound.Cue.DEVICE_OFF;
                        case "IGNITER"->LanSound.Cue.SPARK;
                        case "INCENSE"->LanSound.Cue.INCENSE_BURN;
                        default->LanSound.Cue.EQUIPMENT;
                    };
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,deviceCue);
                    if(spiritReply!=null)emitSpiritBoxPhrase(peer.slot,spiritReply.cue);
                }
                case "BUY" -> {
                    if(peer.slot==GHOST_SEAT||p.size()!=4||(!running&&everStarted)||(running&&!peer.worldMode))
                        throw new IllegalArgumentException("hunter store required");
                    FieldSupplies.Kind kind=FieldSupplies.Kind.valueOf(p.get(1));
                    FieldSupplies.Tier tier=FieldSupplies.Tier.valueOf(p.get(2));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));
                    ensureActiveHunter(peer);
                    if(running&&map.van().stationAt(world.body(peer.slot).x(),world.body(peer.slot).z())
                        !=VanStaging.Station.EQUIPMENT)
                        throw new IllegalArgumentException("purchase supplies at the van equipment rack");
                    if(inventoryProfile()!=null)throw new IllegalArgumentException("Buy expedition supplies at the host depot before dispatch");
                    if(!supplies[peer.slot].purchase(kind,tier))
                        throw new IllegalArgumentException("insufficient credits or full stock");
                    reply(peer,"ACCEPT|BUY|"+kind+"|"+tier);
                    actorCue(peer.slot,LanSound.Cue.PURCHASE);
                    reply(peer,supplies[peer.slot].frame());
                }
                case "USESUPPLY" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=4)
                        throw new IllegalArgumentException("hunter medicine required");
                    FieldSupplies.Kind kind=FieldSupplies.Kind.valueOf(p.get(1));
                    FieldSupplies.Tier tier=FieldSupplies.Tier.valueOf(p.get(2));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));
                    ensureActiveHunter(peer);
                    if(supplies[peer.slot].stock(kind,tier)==0)
                        throw new IllegalArgumentException("medicine not purchased");
                    useMedicine(peer,kind,tier);
                    reply(peer,"ACCEPT|USESUPPLY|"+kind+"|"+tier);
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.POTION);
                    reply(peer,supplies[peer.slot].frame());
                    broadcastProgress();
                }
                case "DEPLOY" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=3)
                        throw new IllegalArgumentException("physical hunter view required");
                    HunterCounters.Kind kind=HunterCounters.Kind.valueOf(p.get(1));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));
                    ensureActiveHunter(peer);
                    counters.launch(peer.slot,kind,world.body(peer.slot),map,tick);
                    reply(peer,"ACCEPT|DEPLOY|"+kind);
                    sendCounterAmmo(peer);
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,
                        AudioActionRouting.counter(kind));
                    broadcastCounters();
                }
                case "PLACEBOOK" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    if(!equipment[peer.slot].active().equals("GHOST_WRITING_BOOK"))
                        throw new IllegalArgumentException("hold the writing book to deploy it");
                    int room=world.body(peer.slot).room();
                    if(room<0||room>=HouseMap.INDOOR_ROOMS||writingBook.placed())
                        throw new IllegalArgumentException("book unavailable or already deployed");
                    LanWorld.Body bookBody=world.body(peer.slot);
                    writingBook.place(peer.slot,room,tick,bookBody.x(),bookBody.y(),
                        bookBody.z(),equipment[peer.slot].owned("GHOST_WRITING_BOOK"));
                    reply(peer,"ACCEPT|PLACEBOOK|"+room);
                    notifyHunters(writingBook.deploymentFrame());
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.DROP);
                }
                case "READBOOK" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    int room=world.body(peer.slot).room();
                    GhostWriting.Page page=writingBook.page();
                    boolean found=page!=null&&page.room()==room
                        &&writingBook.reachable(world.body(peer.slot),1.6);
                    if(found)taskDone(ContractRewards.Task.WRITING_EVENT);
                    String words=writingBook.reachable(world.body(peer.slot),1.6)
                        ?writingBook.inspect(room):"Writing book not within reach";
                    reply(peer,"ACCEPT|READBOOK|"+words);
                    notifyHunters(casefile.recordDevice(tick,peer.slot,room,"GHOST_WRITING_BOOK",
                        LanEvidenceJournal.Finding.OBSERVED,
                        "Book inspection - "+words));
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.BOOK);
                }
                case "TAKEBOOK" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    int room=world.body(peer.slot).room();
                    if(!writingBook.removeNear(peer.slot,world.body(peer.slot)))
                        throw new IllegalArgumentException("writing book not within reach");
                    notifyHunters("BOOK|REMOVED|"+room);
                    reply(peer,"ACCEPT|TAKEBOOK|"+room);
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.BOOK);
                }
                case "UVSCAN" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=2)
                        throw new IllegalArgumentException("physical hunter view required");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    ensureActiveHunter(peer);
                    int room=world.body(peer.slot).room();
                    FieldEquipment kit=equipment[peer.slot];
                    if(!kit.active().equals("UV_LIGHT")||!kit.powered("UV_LIGHT"))
                        throw new IllegalArgumentException("hold a powered UV lamp to inspect a surface");
                    boolean trace=mission.allowsEvidence(HardEvidenceQuota.Family.UV)
                        &&!uvEvidence.visible(map,world.body(peer.slot),kit.owned("UV_LIGHT"),tick,true).isEmpty();
                    reply(peer,"ACCEPT|UVSCAN|"+(trace?"FRESH SURFACE TRACE":"NO RECENT TRACE"));
                    String uvNote=casefile.recordDevice(tick,peer.slot,room,"UV_LAMP",
                        LanEvidenceJournal.Finding.OBSERVED,
                        trace?"UV lamp - fresh surface trace":"UV lamp - no recent trace");
                    notifyHunters(uvNote);
                    recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,LanSound.Cue.SCANNER);
                }
                case "SCAN" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=3)throw new IllegalArgumentException("hunter action unavailable");
                    LanCase.Tool tool=LanCase.Tool.valueOf(p.get(1));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));
                    String instrument=switch(tool){
                        case EMF->"EMF_READER";
                        case THERMOMETER->"THERMOMETER";
                        case SPIRIT_BOX->"SPIRIT_BOX";
                    };
                    FieldEquipment kit=equipment[peer.slot];
                    if(!kit.carries(instrument)||kit.batterySecondsLeft(instrument)==0)
                        throw new IllegalArgumentException("a charged instrument on your belt is required");
                    int eventAge=tick-lastEvidenceEventTick;
                    int eventPower=eventAge>=0&&eventAge<=40
                        ?Math.max(0,lastEvidenceEventPower-eventAge/7):0;
                    // A nearby ghost isn't itself a talking radio. Only a real
                    // WHISPER/SIGNATURE with remaining strength can yield a reply.
                    boolean actualVoice=lastVocalEventTick>=0;
                    int scanEventRoom=tool==LanCase.Tool.SPIRIT_BOX
                        ?lastVocalEventRoom:lastEvidenceEventRoom;
                    int scanEventPower=tool==LanCase.Tool.SPIRIT_BOX
                        ?0:eventPower;
                    mission.setEvidenceHeating(lights.supplied());
                    LanCase.Report result=peer.worldMode
                        ?mission.scanSpatialMeasured(peer.slot,tool,world.body(peer.slot),
                            ghost.room(),map,tick,scanEventRoom,scanEventPower,
                            GhostEvidenceProfile.emfSuppressed(ghostType))
                        :mission.scanMeasured(peer.slot,tool,hunterRooms[peer.slot],
                            ghost.room(),tick,scanEventRoom,scanEventPower,
                            GhostEvidenceProfile.emfSuppressed(ghostType));
                    SpiritBoxResponses.Phrase scannedReply=null;
                    if(tool==LanCase.Tool.SPIRIT_BOX&&result.accepted()){
                        int sourceRoom=peer.worldMode?world.body(peer.slot).room():hunterRooms[peer.slot];
                        boolean voiced=lastVocalEventTick>=0;
                        boolean fresh=SpiritBoxResponses.qualifies(sourceRoom,ghost.room(),
                            lastVocalEventRoom,lastVocalEventTick,tick,voiced,
                            mission.allowsEvidence(HardEvidenceQuota.Family.SPIRIT_BOX),
                            peer.worldMode?Math.hypot(world.body(peer.slot).x()-ghostPose.pose().x(),
                                world.body(peer.slot).z()-ghostPose.pose().z()):Double.POSITIVE_INFINITY,
                            2.1,lastSpiritReplyEventTick[peer.slot]);
                        if(fresh){
                            scannedReply=SpiritBoxResponses.choose(lastVocalEventTick,peer.slot);
                            lastSpiritReplyEventTick[peer.slot]=lastVocalEventTick;
                        }
                        result=new LanCase.Report(true,"READING SPIRIT_BOX in "+sourceRoom+
                            " - "+SpiritBoxResponses.observation(scannedReply));
                    }
                    answerHunter(peer,"SCAN",result);
                    if(result.accepted()){
                        taskDone(switch(tool){
                            case EMF->ContractRewards.Task.EMF_SAMPLE;
                            case THERMOMETER->ContractRewards.Task.THERMAL_SAMPLE;
                            case SPIRIT_BOX->ContractRewards.Task.SPIRIT_SAMPLE;
                        });
                        recordSound(peer.slot,LanGhostPursuit.Sound.EQUIPMENT,
                            tool==LanCase.Tool.SPIRIT_BOX
                                ?LanSound.Cue.SPIRIT_BOX_STATIC:LanSound.Cue.SCANNER);
                        if(scannedReply!=null&&peer.worldMode)
                            emitSpiritBoxPhrase(peer.slot,scannedReply.cue);
                        String note=casefile.record(tick,peer.slot,hunterRooms[peer.slot],tool,result);
                        if(note!=null)notifyHunters(note);
                    }
                    broadcastProgress();
                }
                case "JOURNAL" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=1)
                        throw new IllegalArgumentException("active hunter required for casefile");
                    sendCaseFile(peer);
                    reply(peer,"ACCEPT|JOURNAL");
                }
                case "SAY" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=4)
                        throw new IllegalArgumentException("hunter world chat required");
                    LanChat.Channel channel=LanChat.Channel.valueOf(p.get(1));
                    String message=LanChat.clean(p.get(2));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));
                    ensureActiveHunter(peer);
                    if(tick-peer.lastChatTick<6)
                        throw new IllegalArgumentException("chat cooling down");
                    peer.lastChatTick=tick;
                    LanChat.Entry line=new LanChat.Entry(channel,peer.slot,tick,message);
                    LanWorld.Body from=world.body(peer.slot);
                    for(int i=0;i<HUNTERS;i++){
                        Peer recipient=seats[i];
                        if(recipient==null||!recipient.worldMode)continue;
                        if(channel==LanChat.Channel.RADIO ||
                           i==peer.slot||LanChat.localVisible(map,from,world.body(i)))
                            reply(recipient,line.frame());
                    }
                    if(channel==LanChat.Channel.RADIO){
                        radioHistory.addLast(line);
                        if(radioHistory.size()>16)radioHistory.removeFirst();
                    }
                    // The physical act of speaking creates a coarse ghost hearing cue,
                    // but the ghost receives neither transcript nor speaker identity.
                    recordSound(peer.slot,LanGhostPursuit.Sound.CHAT,
                        GhostSoundProfile.chat(message.length()));
                    reply(peer,"ACCEPT|SAY|"+channel);
                }
                case "EMOTE" -> {
                    if(!running||peer.slot==GHOST_SEAT||!peer.worldMode||p.size()!=3)
                        throw new IllegalArgumentException("hunter world emote required");
                    HunterEmote action=HunterEmote.valueOf(p.get(1));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));
                    ensureActiveHunter(peer);
                    if(tick-peer.lastEmoteTick<8)
                        throw new IllegalArgumentException("emote cooling down");
                    peer.lastEmoteTick=tick;
                    LanWorld.Body actor=world.body(peer.slot);
                    for(int i=0;i<HUNTERS;i++){
                        Peer recipient=seats[i];
                        if(recipient==null||!recipient.worldMode)continue;
                        LanWorld.Body observer=world.body(i);
                        double distance=Math.hypot(Math.hypot(actor.x()-observer.x(),
                            actor.z()-observer.z()),actor.y()-observer.y());
                        if(i==peer.slot||(actor.room()==observer.room()&&distance<=8
                            &&map.clearLineOfSight(actor.x(),actor.y()+1.1,actor.z(),
                                observer.x(),observer.y()+1.1,observer.z())))
                            reply(recipient,"EMOTE|"+peer.slot+"|"+action+"|"+tick);
                    }
                    recordSound(peer.slot,LanGhostPursuit.Sound.EMOTE);
                    reply(peer,"ACCEPT|EMOTE|"+action);
                }
                case "NOTE" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=4)
                        throw new IllegalArgumentException("active hunter notes required");
                    GhostFieldGuide.Clue clue=GhostFieldGuide.Clue.valueOf(p.get(1));
                    FieldJournal.Status status=FieldJournal.Status.valueOf(p.get(2));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(3)));
                    ensureActiveHunter(peer);
                    FieldJournal.Note note=fieldNotes.set(clue,status,peer.slot,tick);
                    // A player may mark any observation. The response is identical for a hit or a mistaken claim.
                    var print=capturedPhotoClues.get(peer.slot);
                    if(status!=FieldJournal.Status.SEEN)reportedPrints.remove(clue);
                    else if(print!=null&&print.contains(clue))reportedPrints.add(clue);
                    notifyHunters(note.frame());
                    reply(peer,"ACCEPT|NOTE|"+clue);
                }
                case "IDENTIFY" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=3)throw new IllegalArgumentException("hunter identification required");
                    GhostIdentity.Type guess=GhostIdentity.Type.valueOf(p.get(1));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));
                    LanCase.Report result=mission.identify(peer.slot,guess,tick);
                    answerHunter(peer,"IDENTIFY",result);
                    if(result.accepted())notifyHunters("IDENTIFIED|"+guess+"|"+guess.rite());
                    broadcastProgress();
                }
                case "SKILL" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=3)
                        throw new IllegalArgumentException("hunter ability unavailable");
                    HunterDiscipline.Ability skill=HunterDiscipline.Ability.valueOf(p.get(1));
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(2)));
                    ensureActiveHunter(peer);
                    boolean[] near=new boolean[HUNTERS];
                    var actor=world.body(peer.slot);
                    for(int i=0;i<HUNTERS;i++){
                        if(i==peer.slot){near[i]=true;continue;}
                        if((seats[i]==null&&reserved[i]==null)||!mission.alive(i)
                                ||hunterRooms[i]!=hunterRooms[peer.slot])continue;
                        var other=world.body(i);
                        near[i]=Math.hypot(actor.x()-other.x(),actor.z()-other.z())<=5.5
                            ||!peer.worldMode&&seats[i]!=null&&!seats[i].worldMode;
                    }
                    LanCase.Report outcome=mission.classAbility(peer.slot,skill,tick,near);
                    answerHunter(peer,"SKILL",outcome);
                    if(outcome.accepted()){
                        if(skill==HunterDiscipline.Ability.SURVEY){
                            mission.setEvidenceHeating(lights.supplied());
                            int room=hunterRooms[peer.slot];
                            int age=tick-lastEvidenceEventTick;
                            int event=age>=0&&age<=40
                                ?Math.max(0,lastEvidenceEventPower-age/7):0;
                            for(LanCase.Tool tool:new LanCase.Tool[]{
                                    LanCase.Tool.EMF,LanCase.Tool.THERMOMETER}){
                                LanCase.Report sample=mission.stationMeasured(tool,room,
                                    ghost.room(),tick,lastEvidenceEventRoom,event);
                                if(sample.accepted())reply(peer,"INFO|SURVEY "+sample.message());
                            }
                        }
                        if(skill==HunterDiscipline.Ability.INVOKE)
                            frenzy.provoke(24);
                        recordSound(peer.slot,LanGhostPursuit.Sound.RITUAL,
                            skill==HunterDiscipline.Ability.SURVEY
                                ?LanSound.Cue.SCANNER:LanSound.Cue.WARD);
                        notifyHunters("CLASSFX|"+peer.slot+"|"+skill+"|"+tick);
                    }
                    broadcastProgress();
                }
                case "WARD", "CLEANSE", "BANISH", "ABSOLVE", "EXTRACT" -> {
                    if(!running||peer.slot==GHOST_SEAT||p.size()!=2)throw new IllegalArgumentException("hunter action unavailable");
                    acceptHunterSequence(peer,LanProtocol.sequence(p.get(1)));
                    int here=hunterRooms[peer.slot];
                    LanCase.Report result=switch(p.get(0)){
                        case "WARD" -> mission.ward(peer.slot,here);
                        case "CLEANSE", "BANISH", "ABSOLVE" -> {
                            GhostIdentity.Rite rite=switch(p.get(0)){
                                case "CLEANSE"->GhostIdentity.Rite.CLEANSING;
                                case "BANISH"->GhostIdentity.Rite.BANISHMENT;
                                default->GhostIdentity.Rite.ABSOLUTION;
                            };
                            boolean near=!peer.worldMode||RitualSites.site(map,rite).near(world.body(peer.slot));
                            yield mission.performRite(peer.slot,rite,here,near);
                        }
                        case "EXTRACT" -> {
                            // Room-mode clients retain the abstract staging action.
                            // Physical clients must operate the actual cargo control.
                            if(peer.worldMode)
                                throw new IllegalArgumentException("physical hunters must use the van door control");
                            closeVanDoorsAndFinish(peer);
                            yield new LanCase.Report(true,"TEAM WITHDREW - haunting unresolved");
                        }
                        default -> throw new AssertionError();
                    };
                    answerHunter(peer,p.get(0),result);
                    if(result.accepted()&&p.get(0).equals("WARD"))
                        taskDone(ContractRewards.Task.WARD_SITE);
                    if(result.accepted()&&!p.get(0).equals("EXTRACT"))
                        recordSound(peer.slot,LanGhostPursuit.Sound.RITUAL,
                            p.get(0).equals("WARD")?LanSound.Cue.WARD:LanSound.Cue.RITUAL_START);
                    if(result.accepted()&&(p.get(0).equals("CLEANSE")||p.get(0).equals("BANISH")||p.get(0).equals("ABSOLVE"))){
                        frenzy.provoke(32);
                        notifyHunters("RITUAL|STARTED|"+mission.activeRite());
                    }
                    broadcastProgress();finishIfComplete();
                }
                case "FATTACK" -> {
                    if(!running||peer.slot!=GHOST_SEAT||p.size()!=3)
                        throw new IllegalArgumentException("spectral seat required");
                    GhostFrenzy.Attack attack=GhostFrenzy.Attack.valueOf(p.get(1));
                    long seq=LanProtocol.sequence(p.get(2));
                    if(seq<=peer.lastGhostActionSequence)
                        throw new IllegalArgumentException("stale frenzy attack sequence");
                    peer.lastGhostActionSequence=seq;
                    if(!performFrenzyAttack(attack))
                        throw new IllegalArgumentException("frenzy attack unavailable, out of energy or target concealed");
                    lastHumanFrenzyAttackTick=tick;
                    reply(peer,"ACCEPT|FATTACK|"+attack+"|"+ghost.energy());
                    broadcastProgress();
                }
                case "FRENZY" -> {
                    if(!running||peer.slot!=GHOST_SEAT||p.size()!=2)
                        throw new IllegalArgumentException("spectral seat required");
                    long seq=LanProtocol.sequence(p.get(1));
                    if(seq<=peer.lastGhostActionSequence)
                        throw new IllegalArgumentException("stale frenzy sequence");
                    peer.lastGhostActionSequence=seq;
                    if(!startFrenzy(GhostFrenzy.Cause.GHOST_PLAYER))
                        throw new IllegalArgumentException("frenzy requires sufficient energy, living hunters and no recovery");
                    reply(peer,"ACCEPT|FRENZY");
                    broadcastState();
                }
                case "GDEVICE" -> {
                    if(!running||peer.slot!=GHOST_SEAT||!peer.ghostWorldMode||p.size()!=3)throw new IllegalArgumentException("spectral device use unavailable");
                    long seq=LanProtocol.sequence(p.get(2));if(seq<=peer.lastGhostActionSequence)throw new IllegalArgumentException("stale spectral device request");peer.lastGhostActionSequence=seq;
                    int id=LanProtocol.integer(p.get(1),1,100);
                    if(!reachableGhostFixture(map.fixtures().state(id)))throw new IllegalArgumentException("fixture outside spectral reach");
                    var result=ghost.dispatch(new GhostDomain.Command(GhostDomain.Action.DISTURB,ghost.room(),++hostGhostActionSequence,GhostDomain.Source.HUMAN));
                    if(!result.applied())throw new IllegalArgumentException(result.reason());
                    actionCadence.completed(tick,result);resolveGhostAction(result,id);reply(peer,"ACCEPT|GDEVICE");broadcastState();broadcastFixtures();
                }
                case "GHOST" -> {
                    if(!running||peer.slot!=GHOST_SEAT||p.size()!=4)throw new IllegalArgumentException("ghost seat required");
                    GhostDomain.Action action=GhostDomain.Action.valueOf(p.get(1));
                    int room=LanProtocol.integer(p.get(2),0,HouseMap.ROOM_COUNT-1);
                    long seq=LanProtocol.sequence(p.get(3));
                    // Consume the input sequence even for out-of-reach attacks, preventing late replays.
                    if(seq<=peer.lastGhostActionSequence)throw new IllegalArgumentException("stale ghost action sequence");
                    peer.lastGhostActionSequence=seq;
                    // Spatial reach is checked by the host BEFORE consuming the ability's energy.
                    if(frenzy.phase()!=GhostFrenzy.Phase.CALM
                            && action!=GhostDomain.Action.DRIFT)
                        throw new IllegalArgumentException("use frenzy abilities while the major state is active");
                    if(action==GhostDomain.Action.STRIKE && ghost.observe().legalActions().contains(action)
                            && !LanSpatialCombat.any(strikeVictims()))
                        throw new IllegalArgumentException("no hunter within striking reach");
                    int from=ghost.room();
                    GhostDomain.Resolution result=ghost.dispatch(new GhostDomain.Command(action,room,++hostGhostActionSequence,GhostDomain.Source.HUMAN));
                    if(!result.applied())throw new IllegalArgumentException(result.reason());
                    actionCadence.completed(tick,result);
                    ghostPose.syncRoom(ghost.room());
                    reply(peer,"ACCEPT|GHOST|"+action+"|"+result.energy());
                    onGhostTravel(from,ghost.room());
                    resolveGhostAction(result);
                    if(peer.ghostWorldMode)reply(peer,ghostPose.frame(tick));
                    broadcastState();broadcastApparitions();broadcastProgress();finishIfComplete();
                    sendGhostPrompt();
                }
                default -> throw new IllegalArgumentException("unknown command");
            }
        }catch(IOException ex){reply(peer,"REJECT|save failed - retry before leaving");}
        catch(IllegalArgumentException ex){reply(peer,"REJECT|"+safeReason(ex.getMessage()));}
    }
    private void acceptGhostPoseSequence(Peer peer,long sequence){
        if(sequence<=peer.lastGhostPoseSequence)throw new IllegalArgumentException("stale spectral command sequence");
        peer.lastGhostPoseSequence=sequence;
    }
    /** Keep anti-replay sequences consumed before rejecting incapacitated movement.
     * Look/viewport operations remain available as inert first-person spectating.
     */
    private void useMedicine(Peer peer,FieldSupplies.Kind kind,FieldSupplies.Tier tier)throws IOException{
        if(supplies[peer.slot].stock(kind,tier)==0)throw new IllegalArgumentException("medicine not purchased");
        if((kind==FieldSupplies.Kind.HEALTH&&mission.health(peer.slot)>=mission.maxHealth(peer.slot))
                ||(kind==FieldSupplies.Kind.SANITY&&mission.stress(peer.slot)==0))
            throw new IllegalArgumentException("no treatment necessary");
        // Persist consumption before changing health: a disk failure cannot grant free healing.
        if(inventoryProfile()!=null&&peer.slot==0&&!inventoryProfile().consume(kind,tier))
            throw new IllegalArgumentException("Campaign stock unavailable");
        if(kind==FieldSupplies.Kind.HEALTH)mission.heal(peer.slot,tier.restore(kind));
        else mission.calm(peer.slot,tier.restore(kind));
        supplies[peer.slot].consume(kind,tier);
    }
    private void ensureActiveHunter(Peer peer){
        if(peer.slot>=HUNTERS||!mission.alive(peer.slot))
            throw new IllegalArgumentException("hunter incapacitated");
    }
    private void acceptHunterSequence(Peer peer,long sequence){
        if(sequence<=hunterSequences[peer.slot])throw new IllegalArgumentException("stale hunter command sequence");
        hunterSequences[peer.slot]=sequence;
    }
    private static void answerHunter(Peer peer,String action,LanCase.Report result){
        reply(peer,(result.accepted()?"ACCEPT":"REJECT")+"|"+action+"|"+result.message());
    }
    /** Only accepted hunter actions create sounds. Both controller paths use the
     * same host door graph; a human gets a bounded bearing, never exact positions.
     */
    /** Authenticated, rate-limited UDP input; every recipient is chosen using live host state. */
    private void routeVoice(int seat,LanVoicePacket.Frame frame){
        synchronized(mutex){
            if(closed||!running||seat<0||seat>=HUNTERS
                ||seats[seat]==null||!seats[seat].worldMode||!mission.alive(seat))return;
            LanWorld.Body speaker=world.body(seat);
            for(int i=0;i<HUNTERS;i++){
                Peer listener=seats[i];
                if(i==seat||listener==null||!listener.worldMode)continue;
                if(frame.channel()==LanChat.Channel.RADIO ||
                    LanChat.localVisible(map,speaker,world.body(i))){
                    double distance=Math.hypot(Math.hypot(speaker.x()-world.body(i).x(),
                                               speaker.z()-world.body(i).z()),speaker.y()-world.body(i).y());
                    int gain=frame.channel()==LanChat.Channel.RADIO?85:
                        Math.max(18,100-(int)(distance*8));
                    if(frame.channel()==LanChat.Channel.LOCAL &&speaker.room()!=world.body(i).room())
                        gain=Math.max(15,gain-20);
                    voice.forward(i,seat,frame,gain);
                }
            }
            // The ghost hears a nearby physical voice, including somebody speaking
            // into a radio. The ghost cannot listen to the RADIO broadcast itself.
            if(speaker.room()>=0&&speaker.room()<HouseMap.EXTRACTION_ROOM){
                var spectralPose=ghostPose.pose();
                int attenuation=LanAcoustics.costAt(map,ghost.room(),
                    new LevelDefinition.Vec(spectralPose.x(),spectralPose.y(),spectralPose.z()),
                    speaker.room(),new LevelDefinition.Vec(speaker.x(),speaker.y(),speaker.z()));
                double range=Math.hypot(Math.hypot(speaker.x()-spectralPose.x(),
                                        speaker.z()-spectralPose.z()),speaker.y()-spectralPose.y());
                // Match the exact masking used by GHEAR/GRIPPLE. A noisy
                // storm must not relay intelligible private voice when its
                // physical event is acoustically inaudible. Calculate the
                // authored doorway loss only once for this 20ms audio frame.
                int masking=weather.state().noiseMask()/4;
                if(map.outside(ghost.room())||map.outside(speaker.room()))masking*=2;
                int voiceReach=Math.max(0,LanGhostPursuit.Sound.VOICE.budget-masking);
                if(attenuation<=voiceReach&&range<=9&&ghostPose.listening(tick)){
                    Peer spectral=seats[GHOST_SEAT];
                    if(spectral!=null&&spectral.ghostWorldMode)
                        voice.forward(GHOST_SEAT,seat,frame,
                            Math.max(12,70-attenuation*13-(int)(range*4)));
                }
            }
            // One coarse ghost clue per second, not fifty high-resolution positions.
            if(tick-lastVoiceCueTick[seat]>=10){
                lastVoiceCueTick[seat]=tick;
                recordSound(seat,LanGhostPursuit.Sound.VOICE);
            }
        }
    }
    private void recordSound(int seat,LanGhostPursuit.Sound type){
        recordSound(seat,type,null,GhostSoundProfile.forSound(type));
    }
    private void recordSound(int seat,LanGhostPursuit.Sound type,LanSound.Cue cue){
        recordSound(seat,type,cue,GhostSoundProfile.forSound(type));
    }
    private void recordSound(int seat,LanGhostPursuit.Sound type,GhostSoundProfile.Profile profile){
        recordSound(seat,type,null,profile);
    }
    /** The handheld box, not an omnipresent ghost, produces this spoken sample.
     * Its real physical location determines listeners and live recorder capture.
     * Audio never grants proof or reveals hidden entity coordinates. */
    private void emitSpiritBoxPhrase(int speakerSeat,LanSound.Cue voice){
        LanWorld.Body speaker=world.body(speakerSeat);
        for(int listener=0;listener<HUNTERS;listener++){
            Peer peer=seats[listener];
            if(peer==null||!peer.worldMode)continue;
            LanWorld.Body target=world.body(listener);
            LanSound.CueEvent sound=LanSound.project(map,target,speaker.room(),
                speaker.x(),speaker.y(),speaker.z(),voice,tick);
            sound=LanSound.weatherMask(sound,weather.state(),
                map.outside(speaker.room())||map.outside(target.room()));
            if(sound==null)continue;
            reply(peer,sound.frame());
            recorders[listener].capture(sound,
                Math.hypot(speaker.x()-target.x(),speaker.z()-target.z()));
        }
    }
    private void sealedDoorRattle(Peer peer){
        if(peer.slot<0||peer.slot>=HUNTERS||tick-lastSealedDoorRattleTick[peer.slot]<18)return;
        lastSealedDoorRattleTick[peer.slot]=tick;
        actorCue(peer.slot,LanSound.Cue.LOCKED_DOOR_RATTLE);
    }
    private void actorCue(int seat,LanSound.Cue cue){
        Peer actor=seats[seat];
        if(actor!=null&&actor.worldMode)
            reply(actor,new LanSound.CueEvent(cue,0,Math.min(100,cue.baseGain),tick).frame());
    }
    /** Host owns the sound source and ghost hearing stimulus; cue picks only its texture. */
    private void recordSound(int seat,LanGhostPursuit.Sound type,LanSound.Cue selectedCue,
                             GhostSoundProfile.Profile profile){
        // Legacy room travel and other actual sound sources must be evaluated
        // independently even when several arrive within the same host tick.
        // Only the high-frequency HINPUT caller gates duplicate stimuli.
        LanWorld.Body body=world.body(seat);
        // Chat and live voice use ghost cues but never invent speech PCM for
        // other hunters; actual voice packets continue through the UDP relay.
        if(type==LanGhostPursuit.Sound.CHAT||type==LanGhostPursuit.Sound.VOICE)
            sensorSound(body.room(),body.x(),body.y(),body.z(),Math.max(1,profile.intensity()/12));
        if(type!=LanGhostPursuit.Sound.VOICE&&type!=LanGhostPursuit.Sound.CHAT
                &&(type!=LanGhostPursuit.Sound.FOOTSTEP
                    ||tick-lastHunterSound[seat]>=4)){
            lastHunterSound[seat]=tick;
            LanSound.Cue cue=selectedCue!=null?selectedCue:switch(type){
                case FOOTSTEP,EMOTE->LanSound.stepCue(map,body.room());
                case DOOR->LanSound.Cue.DOOR;
                case RITUAL->LanSound.Cue.RITUAL;
                default->LanSound.Cue.EQUIPMENT;
            };
            sensorSound(body.room(),body.x(),body.y(),body.z(),Math.max(1,cue.baseGain/10));
            for(int listener=0;listener<HUNTERS;listener++){
                LanSound.CueEvent sound=LanSound.project(map,world.body(listener),body.room(),
                    body.x(),body.y(),body.z(),cue,tick);
                sound=LanSound.weatherMask(sound,weather.state(),
                    map.outside(world.body(listener).room())||map.outside(body.room()));
                if(sound==null)continue;
                if(seats[listener]!=null&&seats[listener].worldMode)reply(seats[listener],sound.frame());
                recorders[listener].capture(sound,Math.hypot(body.x()-world.body(listener).x(),
                    body.z()-world.body(listener).z()));
            }
            if(body.room()==HouseMap.EXTRACTION_ROOM&&type!=LanGhostPursuit.Sound.VOICE)
                actorCue(seat,cue);
        }
        if(twinCompanion!=null)
            twinCompanion.heard(hunterRooms[seat],body.x(),body.y(),body.z(),
                type,tick,weather.state(),profile);
        long acousticStart=aiDiagnostics.begin();
        boolean heard;
        var spectral=ghostPose.pose();
        try{heard=LanAcoustics.audibleAt(map,ghost.room(),
            new LevelDefinition.Vec(spectral.x(),spectral.y(),spectral.z()),
            hunterRooms[seat],new LevelDefinition.Vec(body.x(),body.y(),body.z()),
            type,weather.state(),profile);}
        finally{aiDiagnostics.end(org.beckenburg.editor.ai.NpcAiTelemetry.Metric.HEARING,acousticStart);}
        // Both controllers must stop and listen. The independent Twin heard
        // the event above from its own pose.
        if(!ghostPose.listening(tick))heard=false;
        if(heard){
            lastGhostSoundTick=tick;
            lastGhostSoundRoom=hunterRooms[seat];
            if(!frenzy.active()&&frenzy.phase()==GhostFrenzy.Phase.CALM){
                switch(type){
                    case RITUAL -> frenzy.provoke(18);
                    case VOICE,CHAT -> frenzy.provoke(6);
                    case EQUIPMENT -> frenzy.provoke(3);
                    case DOOR -> frenzy.provoke(2);
                    case FOOTSTEP,EMOTE -> { /* quiet movement and emotes do not guarantee provocation */ }
                }
            }
        }
        if(heard&&seats[GHOST_SEAT]==null){
            ai.heard(spectral,hunterRooms[seat],body.x(),body.y(),body.z(),type,tick,profile);
        }else if(heard&&seats[GHOST_SEAT]!=null&&seats[GHOST_SEAT].ghostWorldMode){
            LanGhostHearing.Event cue=LanGhostHearing.project(map,spectral,
                    hunterRooms[seat],body.x(),body.z(),type,tick,profile);
            if(cue!=null&&(type!=LanGhostPursuit.Sound.FOOTSTEP
                    ||tick-lastGhostFootstepCueTick[seat]>=4)){
                reply(seats[GHOST_SEAT],cue.frame());
                // Event-only source position, visible through walls, never
                // a continuous BODY or TEAMMAP stream for a silent hunter.
                reply(seats[GHOST_SEAT],
                    new GhostSoundRipples.Ripple(type,body.x(),body.y(),body.z(),tick,profile).frame());
                if(type==LanGhostPursuit.Sound.FOOTSTEP)lastGhostFootstepCueTick[seat]=tick;
            }
        }
    }
    /** Host-only atomic shutter/retreat transition. All LAN commands already hold mutex.
     * This never requires every hunter to return, and never teleports missing seats.
     * The legacy team settlement remains separate pending per-seat economy policy.
     */
    private void closeVanDoorsAndFinish(Peer peer){
        if(!aboardForRetreat(peer.slot))throw new IllegalArgumentException("operate the exit from inside the van");
        if(map.van().cargoDoorClosed())throw new IllegalArgumentException("van doors already sealed");
        for(int i=0;i<HUNTERS;i++)
            if((seats[i]!=null||reserved[i]!=null)&&map.van().occupiesCargoDoor(
                    world.body(i),HunterPosture.height(world.crouched(i))))
                throw new IllegalArgumentException("van doorway occupied");
        map.van().setCargoDoorClosed(true);
        boolean[] aboard=new boolean[HUNTERS];
        for(int i=0;i<HUNTERS;i++)
            aboard[i]=aboardForRetreat(i);
        LanCase.Report report=mission.extractWithRoster(peer.slot,HouseMap.EXTRACTION_ROOM,aboard);
        if(!report.accepted()){
            map.van().setCargoDoorClosed(false);
            throw new IllegalArgumentException(report.message());
        }
        notifyHunters("VANDOOR|1");
        // Explicit status is not a per-player payout policy: outsiders are never
        // silently represented as aboard, even while legacy team rewards persist.
        for(int i=0;i<HUNTERS;i++)
            notifyHunters("EXTRACTION|"+i+"|"+(mission.extracted(i)?1:0));
    }
    /** Room-mode staging is an intentional abstract control. A 3D hunter must
     * physically be inside the cargo area; disconnected seats never count.
     */
    private boolean aboardForRetreat(int seat){
        Peer occupant=seats[seat];
        return occupant!=null&&mission.alive(seat)
            &&(occupant.worldMode?insideVan(seat)
                :hunterRooms[seat]==HouseMap.EXTRACTION_ROOM);
    }
    private boolean insideVan(int seat){
        LanWorld.Body body=world.body(seat);
        VanStaging.Position p=map.van().local(body.x(),body.z());
        return body.room()==HouseMap.EXTRACTION_ROOM&&
            Math.abs(p.x())<VanStaging.HALF_WIDTH-.2&&
            p.z()>=VanStaging.FRONT&&p.z()<VanStaging.REAR-.2;
    }
    private void sendEquipmentState(Peer peer){
        if(peer.slot==GHOST_SEAT)throw new IllegalArgumentException("ghost cannot access equipment");
        reply(peer,equipment[peer.slot].frame(supplies[peer.slot].credits()));
        for(String packet:equipment[peer.slot].inventoryFrames())reply(peer,packet);
        for(String id:FieldEquipment.workingTools())
            if(equipment[peer.slot].batterySecondsLeft(id)>=0)
                reply(peer,"GEARPOWER|"+id+"|"+
                    equipment[peer.slot].batterySecondsLeft(id)+"|"+
                    (equipment[peer.slot].powered(id)?1:0));
        sendRecorderState(peer.slot);
        reply(peer,"GEARFX|"+peer.slot+"|UV_LIGHT|"+(equipment[peer.slot].powered("UV_LIGHT")?1:0));
        for(int i=0;i<HUNTERS;i++){
            reply(peer,"DOTS|POWER|"+i+"|"+(equipment[i].powered("DOTS_PROJECTOR")?1:0));
            reply(peer,"LASER|POWER|"+i+"|"+(equipment[i].powered("LASER_GRID")?1:0));
        }
    }
    private void sendRecorderState(int seat){
        if(seats[seat]!=null)reply(seats[seat],"RECORDER|STATE|"+recorders[seat].status(tick));
    }
    private void stopRecording(int seat){
        var clip=recorders[seat].stop(tick);
        equipment[seat].setPower("SOUND_RECORDER",false);
        notifyHunters(casefile.recordDevice(tick,seat,world.body(seat).room(),"SOUND_RECORDER",
            LanEvidenceJournal.Finding.OBSERVED,"Recorded "+clip.duration()/10.0+"s / "+
                clip.samples().size()+" sound events"));
        sendRecorderState(seat);
    }
    private void sendCounterAmmo(Peer peer){
        reply(peer,"COUNTERAMMO|"+counters.charges(peer.slot,HunterCounters.Kind.CROSS)+"|"
            +counters.charges(peer.slot,HunterCounters.Kind.WARD)+"|"
            +counters.charges(peer.slot,HunterCounters.Kind.SALT));
    }
    private void broadcastCounters(){
        notifyHunters("COUNTER|RESET");
        for(HunterCounters.Marker marker:counters.snapshot(tick))notifyHunters(marker.frame());
        // Public visible barriers only: no hunter bodies, inventory, or private notes.
        if(seats[GHOST_SEAT]!=null)for(String frame:SafeAreaBarrier.wardFrames(map,tick))reply(seats[GHOST_SEAT],frame);
    }
    /** Every successful room transition uses an actual door or produces a wall-phase trace. */
    private void onGhostTravel(int from,int to){
        if(from==to)return;
        ghostPose.markTravel(tick);
        Peer human=seats[GHOST_SEAT];
        if(human!=null&&human.ghostWorldMode)sendGhostListening(human,true);
        GhostTraits.Profile trait=GhostTraits.of(ghostType);
        if(trait.passage()==GhostTraits.Passage.DOORS && map.openDoorBetweenRooms(from,to))
            broadcastWorld();
        if(trait.leavesUv()){counters.leaveUv(from,tick);counters.leaveUv(to,tick);}
        String detail=trait.canPhase()?"WALL PASSAGE":"DOOR ACTIVITY";
        for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&(hunterRooms[i]==from||hunterRooms[i]==to))
            reply(seats[i],"FIELD|"+detail);
    }
    /** Never send investigator notes to a human or AI ghost seat. */
    private void sendCaseFile(Peer peer){
        if(peer.slot==GHOST_SEAT)throw new IllegalArgumentException("ghost cannot read casefile");
        reply(peer,"CASEFILE|RESET");
        for(String note:casefile.snapshot())reply(peer,note);
        reply(peer,"NOTES|RESET");
        for(String note:fieldNotes.snapshot())reply(peer,note);
    }
    private void notifyHunters(String event){for(int i=0;i<HUNTERS;i++)if(seats[i]!=null)reply(seats[i],event);}
    private void broadcastProgress(){for(int i=0;i<HUNTERS;i++)if(seats[i]!=null)reply(seats[i],mission.privateState(i));}
    private boolean[] strikeVictims(){
        boolean[] connected=new boolean[HUNTERS],spatial=new boolean[HUNTERS];
        for(int i=0;i<HUNTERS;i++)if(mission.alive(i)){
            if(seats[i]!=null){connected[i]=true;spatial[i]=seats[i].worldMode;}
            else if(reserved[i]!=null){connected[i]=true;spatial[i]=reserved[i].worldMode;}
        }
        return LanSpatialCombat.victims(map,world,ghostPose.pose(),hunterRooms,connected,spatial);
    }
    /** Hunter-only positional acoustic projection; never a ghost pose or private team feed. */
    private void broadcastGhostSound(LanSound.Cue cue){
        broadcastGhostSound(cue,ghostPose.pose());
    }
    /** Sound and audio recording must originate from the physical acting Twin. */
    private void broadcastGhostSound(LanSound.Cue cue,LanGhostSpatial.Pose pose){
        sensorSound(pose.room(),pose.x(),pose.y(),pose.z(),Math.max(1,cue.baseGain/10));
        for(int i=0;i<HUNTERS;i++){
            if((seats[i]==null||!seats[i].worldMode)
                    &&(reserved[i]==null||!reserved[i].worldMode))continue;
            LanSound.CueEvent sound=LanSound.project(map,world.body(i),pose.room(),pose.x(),pose.y(),pose.z(),cue,tick);
            sound=LanSound.weatherMask(sound,weather.state(),
                map.outside(world.body(i).room())||map.outside(pose.room()));
            if(sound!=null){
                if(seats[i]!=null)reply(seats[i],sound.frame());
                recorders[i].capture(sound,Math.hypot(pose.x()-world.body(i).x(),
                    pose.z()-world.body(i).z()));
            }
        }
    }
    /** Multi-stage authored sound uses the existing world-space acoustic projector. */
    private void emitHauntBeat(HauntTrack track,int index){
        var score=GhostHauntingChoreography.forEvent(track.event().entry().id());
        if(score==null)return;
        var beat=score.beats().get(index);
        var pose=track.source();
        sensorSound(pose.room(),pose.x(),pose.y(),pose.z(),Math.max(1,beat.cue().baseGain/10));
        for(int i=0;i<HUNTERS;i++){
            if((seats[i]==null||!seats[i].worldMode)
                    &&(reserved[i]==null||!reserved[i].worldMode))continue;
            var listener=world.body(i);
            var sound=LanSound.project(map,listener,pose.room(),pose.x(),pose.y(),
                pose.z(),beat.cue(),tick);
            sound=LanSound.weatherMask(sound,weather.state(),
                map.outside(listener.room())||map.outside(pose.room()));
            if(sound==null)continue;
            int volume=Math.max(1,sound.volume()*beat.gainPercent()/100);
            if(seats[i]!=null)reply(seats[i],new GhostHauntingChoreography.SoundFrame(
                track.event().entry().id(),index,sound.pan(),volume,tick).frame());
            recorders[i].capture(new LanSound.CueEvent(sound.cue(),sound.pan(),volume,tick),
                Math.hypot(pose.x()-listener.x(),pose.z()-listener.z()));
        }
    }
    private void advanceHauntTracks(){
        for(var it=hauntTracks.iterator();it.hasNext();){
            HauntTrack track=it.next();
            if(tick>=track.event().untilTick()){it.remove();continue;}
            int index=GhostHauntingChoreography.dueIndex(track.event(),tick);
            if(index>0)emitHauntBeat(track,index);
        }
    }
    private void distributeEffect(GhostDomain.Resolution result){
        // All live matches maintain six fixed hunter sockets, even in a three-hunter lobby.
        // The effect mask must match hunterRooms; a three-element mask stops the host tick.
        boolean[] all=new boolean[HUNTERS];java.util.Arrays.fill(all,true);
        distributeEffect(result,result.action()==GhostDomain.Action.STRIKE?strikeVictims():all);
    }
    private void distributeEffect(GhostDomain.Resolution result,boolean[] affected){
        if(!result.applied())return;
        boolean[] wasAlive=new boolean[HUNTERS];
        int[] beforeHealth=new int[HUNTERS];
        for(int i=0;i<HUNTERS;i++){
            wasAlive[i]=(seats[i]!=null||reserved[i]!=null)&&mission.alive(i);
            beforeHealth[i]=mission.health(i);
        }
        boolean[] unprotected=affected.clone();
        for(int i=0;i<HUNTERS;i++){
            var body=world.body(i);
            boolean physical=seats[i]!=null&&seats[i].worldMode||reserved[i]!=null&&reserved[i].worldMode;
            if(physical&&SafeAreaBarrier.protectedAt(map,body.x(),body.y(),body.z()))unprotected[i]=false;
        }
        mission.applyGhostEffect(result.room(),hunterRooms,result,unprotected);
        // Count ONLY actual health removed by an authorized resolved ghost effect.
        for(int i=0;i<HUNTERS;i++)if(wasAlive[i]&&beforeHealth[i]>mission.health(i)){
            int damage=beforeHealth[i]-mission.health(i);
            notifyHunters("HUNTER|HIT|"+i+"|"+tick);
            devCombatEvents.addLast(new DevAdminSnapshot.CombatEvent(tick,"H"+(i+1),
                result.action().name(),damage,!mission.alive(i)));
            if(devCombatEvents.size()>256)devCombatEvents.removeFirst();
        }
        if(result.fear()>0||result.harm()>0)
            for(int i=0;i<HUNTERS;i++)if(wasAlive[i]&&affected[i]&&hunterRooms[i]==result.room()&&seats[i]!=null)
                {
                    reply(seats[i],"EFFECT|"+result.action()+"|"+result.fear()+"|"+result.harm());
                    if(result.harm()>0)reply(seats[i],
                        new LanSound.CueEvent(LanSound.Cue.IMPACT,0,92,tick).frame());
                }
        // Announce only actual living-to-downed transitions to the hunter team.
        // Human ghosts never receive health, incapacitation or team-state telemetry.
        for(int i=0;i<HUNTERS;i++)if(wasAlive[i]&&!mission.alive(i))
            notifyHunters("HUNTER|DOWN|"+i);
    }
    /** Laser-space contact follows position, never a permission or evidence check. */
    private void illuminateDots(){
        if(!mission.allowsEvidence(HardEvidenceQuota.Family.DOTS)||!GhostEvidenceProfile.dotsVisible(ghostType))return;
        for(LanDotsProjectors.Passage light:dots.illuminate(ghostPose.pose(),tick))
            for(int i=0;i<HUNTERS;i++){
                if(!equipment[light.placement().seat()].powered("DOTS_PROJECTOR")
                    ||DotsRayField.ghostHits(map,light.placement(),ghostPose.pose(),tick).isEmpty())continue;
                Peer hunter=seats[i];
                if(hunter==null||!hunter.worldMode)continue;
                sendPattern(hunter,ghostPose.pose(),light.frame());
            }
    }
    private void illuminateLasers(){
        if(tick%2!=0)return;
        for(var station:activeFieldDetectors("LASER_GRID")){
            var pose=ghostPose.pose();
            var contact=laserContact(station);if(contact==null)continue;
            for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&seats[i].worldMode){
                sendPattern(seats[i],pose,contact.frame());
            }
        }
    }
    private void sendPattern(Peer hunter,LanGhostSpatial.Pose pose,String frame){
        if(!mission.alive(hunter.slot))return;
        var feed=watchedCamera(hunter);
        if(feed!=null){
            if(LanCameraSight.seesPattern(map,feed,pose))
                reply(hunter,hunter.witnessOptics?frame+"|"+feed.owner():frame);
            return;
        }
        var body=world.body(hunter.slot);
        if(LanCameraSight.seesPatternInField(map,hunter.slot,body,world.crouched(hunter.slot),hunter.lensPitch,pose)){
            reply(hunter,frame);
            lastLocalPattern[hunter.slot]=new OpticalContact(pose,tick);
        }
    }
    private StructuredLightVolume.Contact laserContact(VanSensorStations.Station station){
        var pose=ghostPose.pose();
        var sample=AdditionalEvidence.measure("LASER_GRID",ghostType,mission.hardEvidenceQuota(),tick,lastEvidenceEventTick,lastEvidenceEventPower,lastEvidenceEventAction,
            station.room()==pose.room()&&station.room()==lastEvidenceEventRoom,Math.hypot(station.x()-pose.x(),station.z()-pose.z()),EquipmentTiers.stage("LASER_GRID",station.tier()));
        if(!sample.detected())return null;
        var contact=new StructuredLightVolume.Contact(station.id(),pose.room(),pose.x(),pose.y(),pose.z(),tick);
        return StructuredLightVolume.beams(map,station).stream().anyMatch(b->StructuredLightVolume.intersection(b,contact)!=null)?contact:null;
    }
    private boolean reachableGhostFixture(HauntedFixtures.State fixture){
        var pose=ghostPose.pose();
        return frenzy.phase()==GhostFrenzy.Phase.CALM&&fixture.room()==pose.room()
            &&Math.hypot(fixture.x()-pose.x(),fixture.z()-pose.z())<=8
            &&map.clearLineOfSight(pose.x(),pose.y()+1.3,pose.z(),
                fixture.x(),fixture.y()+.1,fixture.z());
    }
    private int aiFixture(){
        for(var fixture:map.fixtures().states())
            if(!fixture.active()&&reachableGhostFixture(fixture))return fixture.id();
        return -1;
    }
    /** The attachment pulls an overdue ghost home one ordinary paid DRIFT at a time. */
    private void returnGhostHome(){
        int next=ghost.homewardStep();
        if(next<0)return;
        int from=ghost.room();
        var result=ghost.dispatch(new GhostDomain.Command(GhostDomain.Action.DRIFT,next,
            ++hostGhostActionSequence,GhostDomain.Source.AI));
        if(!result.applied())return;
        ghostPose.syncRoom(next);
        onGhostTravel(from,next);
        resolveGhostAction(result);
        broadcastApparitions();
        Peer player=seats[GHOST_SEAT];
        if(player!=null&&player.ghostWorldMode){
            reply(player,"FIELD|THE ATTACHMENT DRAWS YOU HOME");
            reply(player,ghostPose.frame(tick));
            sendGhostPrompt();
        }
    }
    /** AI and human origins both enter this exact damage/telegraph pipeline. */
    private void resolveGhostAction(GhostDomain.Resolution result){
        resolveGhostAction(result,-1);
    }
    private void resolveGhostAction(GhostDomain.Resolution result,int requestedDevice){
        resolveGhostAction(result,requestedDevice,null);
    }
    private void resolveGhostAction(GhostDomain.Resolution result,int requestedDevice,
                                    LanGhostSpatial.Pose soundOrigin){
        if(!result.applied())return;
        if(result.action()==GhostDomain.Action.SIGNATURE)ai.resetSignature(tick);
        map.fixtures().witness(result,tick,requestedDevice);
        map.clutter().haunt(ghostType,result,clutterObservers(),tick);
        int eventPower=switch(result.action()){
            case WHISPER->3;case DISTURB->8;case MANIFEST->9;
            case STRIKE,SIGNATURE->10;case DRIFT->0;
        };
        if(result.action()==GhostDomain.Action.WHISPER
                ||result.action()==GhostDomain.Action.SIGNATURE){
            lastVocalEventTick=tick;
            lastVocalEventRoom=result.room();
        }
        if(eventPower>0){
            var origin=soundOrigin==null?ghostPose.pose():soundOrigin;
            surfaceDeposits.record(tick,result,origin,eventPower);
            if(GhostTraits.of(ghostType).sight()==GhostTraits.Sight.ORBS&&mission.allowsEvidence(HardEvidenceQuota.Family.ORBS))
                cameraOrb=new LanCameraSight.Orb(origin,tick);
            if(mission.allowsEvidence(HardEvidenceQuota.Family.WRITING)&&writingBook.witness(20261018L,tick,result,ghostType))
                notifyHunters(writingBook.writingFrame());
            lastEvidenceEventTick=tick;
            lastEvidenceEventRoom=result.room();
            lastEvidenceEventPower=eventPower;
            lastEvidenceEventAction=result.action();
        }
        GhostHauntingFolio.Occurrence haunt=hauntingFolio.choose(
            result.action(),ghostType,result.room(),tick);
        if(GhostElectrical.apply(map,lights,result,haunt,tick))
            notifyAllPeers("LIGHTS|"+lights.snapshot()+"|0");
        if(haunt!=null)for(int i=0;i<HUNTERS;i++){
            Peer hunter=seats[i];
            if(hunter==null||!hunter.worldMode)continue;
            boolean local=hunterRooms[i]==haunt.room();
            var feed=watchedCamera(hunter);
            boolean watching=feed!=null&&feed.room()==haunt.room();
            if(local||watching)reply(hunter,haunt.frame());
        }
        if(result.action()==GhostDomain.Action.MANIFEST)animation.manifested(tick);
        if(result.action()==GhostDomain.Action.SIGNATURE)animation.signature(tick);
        RoomLighting.Interference disruption=switch(result.action()){
            case WHISPER->RoomLighting.Interference.MINOR;
            case DISTURB->RoomLighting.Interference.MODERATE;
            case MANIFEST->RoomLighting.Interference.MODERATE;
            case STRIKE->RoomLighting.Interference.DANGEROUS;
            case SIGNATURE->RoomLighting.Interference.SIGNATURE;
            default->null;
        };
        if(disruption!=null && result.room()<HouseMap.INDOOR_ROOMS){
            lights.pulse(result.room(),disruption,tick);
            int expires=tick+switch(disruption){
                case MINOR->22;case MODERATE->42;case DANGEROUS->70;case SIGNATURE->100;};
            notifyHunters("LIGHTFX|"+result.room()+"|"+disruption+"|"+tick+"|"+expires);
        }
        // No ghost-identity clue text is pushed to hunters. Accepted actions
        // still produce their real manifestations, sound, lights and equipment evidence.
        var score=haunt==null?null:GhostHauntingChoreography.forEvent(haunt.entry().id());
        if(score!=null){
            var track=new HauntTrack(haunt,soundOrigin==null?ghostPose.pose():soundOrigin);
            hauntTracks.addLast(track);
            while(hauntTracks.size()>16)hauntTracks.removeFirst();
            emitHauntBeat(track,0);
        }else if(haunt!=null){
            if(soundOrigin==null)broadcastGhostSound(haunt.entry().cue());
            else broadcastGhostSound(haunt.entry().cue(),soundOrigin);
        }
        // These are explicitly sound-only variants of *real* accepted haunts:
        // no fabricated evidence packets, no fake footsteps, no guessed ghost coordinates.
        if((result.action()==GhostDomain.Action.DISTURB
                ||result.action()==GhostDomain.Action.MANIFEST
                ||result.action()==GhostDomain.Action.SIGNATURE)
                &&score==null
                &&tick-lastHorrorStingTick>=115
                &&(result.action()==GhostDomain.Action.SIGNATURE
                    ||Math.floorMod(tick*11+result.room()*7+ghostType.ordinal(),4)==0)){
            lastHorrorStingTick=tick;
            LanSound.Cue[] stings={LanSound.Cue.HORROR_STING_A,
                LanSound.Cue.HORROR_STING_B,LanSound.Cue.HORROR_STING_C};
            int pick=Math.floorMod(tick+result.room()*17+ghostType.ordinal()*29,stings.length);
            broadcastGhostSound(stings[pick]);
        }
        if(result.action()!=GhostDomain.Action.STRIKE){distributeEffect(result);return;}
        // An ordinary telegraphed strike is not a Frenzy and never seals the exits.
        boolean[] acquired=strikeVictims(),immediate=new boolean[HUNTERS];
        int target=-1;
        for(int i=0;i<HUNTERS;i++)if(acquired[i]){
            if((seats[i]!=null&&seats[i].worldMode)
                    ||(reserved[i]!=null&&reserved[i].worldMode))target=i;
            else immediate[i]=true; // Preserve room-only clients' existing hit semantics.
        }
        if(LanSpatialCombat.any(immediate))distributeEffect(result,immediate);
        if(target>=0){
            pendingStrike=LanTelegraphedStrike.begin(tick,target,result);
            animation.windup(tick);
            for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&hunterRooms[i]==result.room())
                reply(seats[i],"THREAT|START|"+LanTelegraphedStrike.WINDUP_TICKS+"|"+target);
        }
    }
    /** Small private action menu, never copied to the hunter journal. */
    private void sendGhostPrompt(){
        Peer player=seats[GHOST_SEAT];
        if(player!=null&&running&&player.ghostWorldMode){
            reply(player,GhostAbilityBar.inspect(ghost,frenzy).packet());
            if(frenzy.phase()!=GhostFrenzy.Phase.CALM)
                reply(player,"GPROMPT|"+tick+"|"+actionCadence.dueTick()+"|"+ghost.room());
            else reply(player,actionCadence.prompt(ghost.observe()));
        }
    }
    /**
     * A human ghost cannot veto every encounter by remaining idle. At a missed
     * deadline apply an ordinary real, legal spectral action from its actual pose.
     * Wards/cooldowns/energy still win; if nothing is legal, retry on future ticks.
     */
    private void enforceGhostDeadline(){
        if(frenzy.phase()!=GhostFrenzy.Phase.CALM||!actionCadence.due(tick))return;
        GhostDomain.Observation state=ghost.observe();
        boolean due=ai.signatureAvailable(tick);
        boolean save=seats[GHOST_SEAT]==null&&due&&ghost.energy()<ghost.cost(GhostDomain.Action.SIGNATURE);
        GhostDomain.Action action=actionCadence.fallback(state,LanSpatialCombat.any(strikeVictims()),due,save);
        if(action==null)return;
        int before=ghost.room();
        GhostDomain.Resolution result=ghost.dispatch(new GhostDomain.Command(
            action,state.room(),++hostGhostActionSequence,GhostDomain.Source.AI));
        if(!result.applied())return;
        actionCadence.completed(tick,result);
        ghostPose.syncRoom(ghost.room());
        onGhostTravel(before,ghost.room());
        resolveGhostAction(result);
        broadcastApparitions();
        Peer player=seats[GHOST_SEAT];
        if(player!=null&&player.ghostWorldMode){
            reply(player,"GFORCED|"+action+"|"+result.room()+"|"+tick);
            sendGhostPrompt();
        }
    }
    private void resolvePendingStrike(){
        LanTelegraphedStrike.Pending pending=pendingStrike;
        if(pending==null||!pending.due(tick))return;
        pendingStrike=null;
        animation.impact(tick);
        boolean[] connected=new boolean[HUNTERS],spatial=new boolean[HUNTERS];
        for(int i=0;i<HUNTERS;i++)if(mission.alive(i)){
            if(seats[i]!=null){connected[i]=true;spatial[i]=seats[i].worldMode;}
            else if(reserved[i]!=null){connected[i]=true;spatial[i]=reserved[i].worldMode;}
        }
        int near=0;
        for(int i=0;i<HUNTERS;i++)if(connected[i]&&hunterRooms[i]==pending.room())near++;
        boolean soloAllowed=!GhostTraits.of(ghostType).huntsSolitary()||near==1;
        boolean hit=soloAllowed&&pending.hits(map,world,ghostPose.pose(),hunterRooms,connected,spatial)
            &&!counters.wardsAt(world.body(pending.targetSeat()).x(),
                               world.body(pending.targetSeat()).z(),tick);
        if(hit){
            boolean[] one=new boolean[HUNTERS];one[pending.targetSeat()]=true;
            distributeEffect(pending.effect(),one);
        }
        for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&hunterRooms[i]==pending.room())
            reply(seats[i],"THREAT|"+(hit?"HIT":"EVADED")+"|"+pending.targetSeat());
    }
    private boolean anyHunterInSite(){
        for(int i=0;i<HUNTERS;i++)
            if((seats[i]!=null||reserved[i]!=null)&&mission.alive(i)
                    &&hunterRooms[i]<HouseMap.EXTRACTION_ROOM)return true;
        return false;
    }
    private int averageSanity(){
        int sum=0,count=0;
        for(int i=0;i<HUNTERS;i++)
            if((seats[i]!=null||reserved[i]!=null)&&mission.alive(i)){
                sum+=100-mission.stress(i);count++;
            }
        return count==0?100:sum/count;
    }
    private String frenzyFrame(){
        return "FRENZY|"+frenzy.phase()+"|"+frenzy.remaining(tick)+"|"+frenzy.cause();
    }
    private void onFrenzyTransition(){
        world.setExitSealed(frenzy.sealed());
        notifyAllPeers(frenzyFrame());
        if(frenzy.warning())broadcastGhostSound(LanSound.Cue.TENSION_BUILD);
        if(frenzy.raging()){
            ghost.reveal(30);
            broadcastGhostSound(LanSound.Cue.MANIFEST);
            broadcastApparitions();
        }
        if(frenzy.phase()==GhostFrenzy.Phase.RECOVERY){
            if(anyHunterInSite())taskDone(ContractRewards.Task.SURVIVE_FRENZY);
            notifyHunters("FIELD|GHOST FRENZY ENDED - EXITS UNSEALED");
        }
    }
    private boolean startFrenzy(GhostFrenzy.Cause cause){
        if(!frenzy.begin(tick,ghost,anyHunterInSite(),cause))return false;
        lastHumanFrenzyAttackTick=tick;
        if(pendingStrike!=null){
            notifyHunters("THREAT|EVADED|"+pendingStrike.targetSeat());
            pendingStrike=null;
        }
        onFrenzyTransition();
        return true;
    }
    /** The AI hunts only host-visible targets, never a leaked client coordinate feed. */
    private LanGhostPursuit.Impulse frenzyChaseImpulse(){
        LanGhostSpatial.Pose pos=ghostPose.pose();
        int closest=-1;double best=Double.POSITIVE_INFINITY;
        for(int i=0;i<HUNTERS;i++){
            if((seats[i]==null&&reserved[i]==null)||!mission.alive(i)||world.hidden(i)
                    ||hunterRooms[i]!=pos.room())continue;
            LanWorld.Body body=world.body(i);
            if(SafeAreaBarrier.protectedAt(map,body.x(),body.y(),body.z())
                    ||counters.wardsAt(body.x(),body.y(),body.z(),tick))continue;
            double d=Math.hypot(body.x()-pos.x(),body.z()-pos.z());
            if(d<best&&d<12&&map.clearLineOfSight(pos.x(),pos.y()+1.3,pos.z(),body.x(),body.y()+1.3,body.z())){
                best=d;closest=i;
            }
        }
        if(closest<0)return null;
        LanWorld.Body seen=world.body(closest);
        double dx=seen.x()-pos.x(),dz=seen.z()-pos.z();
        if(Math.hypot(dx,dz)<.30)return null;
        return new LanGhostPursuit.Impulse((int)Math.round(
            Math.max(-100,Math.min(100,dx*100))),
            (int)Math.round(Math.max(-100,Math.min(100,dz*100))));
    }
    /** Host-authorized contact requires an actual spatial body, sight and reach. */
    /** Selects one host-observed 3D target; hiding, wards and walls win.
     * The client only submits the attack enum, never victim coordinates/seat. */
    private int frenzyTarget(GhostFrenzy.Attack attack){
        LanGhostSpatial.Pose pose=ghostPose.pose();
        int bestSeat=-1;double best=Double.POSITIVE_INFINITY;
        double range=attack==GhostFrenzy.Attack.CLAW?LanSpatialCombat.STRIKE_RANGE:5.0;
        for(int i=0;i<HUNTERS;i++){
            if((seats[i]==null&&reserved[i]==null)||!mission.alive(i)||world.hidden(i)
                    ||hunterRooms[i]!=pose.room())continue;
            boolean spatial=seats[i]!=null?seats[i].worldMode:reserved[i].worldMode;
            if(!spatial)continue;
            LanWorld.Body body=world.body(i);
            if(counters.wardsAt(body.x(),body.y(),body.z(),tick)||SafeAreaBarrier.protectedAt(map,body.x(),body.y(),body.z()))continue;
            double distance=Math.hypot(body.x()-pose.x(),body.z()-pose.z());
            if(distance>range||distance>=best)continue;
            boolean reachable=attack==GhostFrenzy.Attack.CLAW
                ?LanSpatialCombat.canStrike(map,world,pose,i)
                :map.clearLineOfSight(pose.x(),pose.y()+1.3,pose.z(),body.x(),body.y()+1.3,body.z());
            if(!reachable)continue;
            best=distance;bestSeat=i;
        }
        return bestSeat;
    }
    /** Species-specific attacks spend energy only after a host-confirmed target. */
    private boolean performFrenzyAttack(GhostFrenzy.Attack attack){
        if(!frenzy.available(attack,tick,ghost))return false;
        int seat=frenzyTarget(attack);
        if(seat<0)return false;
        GhostDomain.Resolution effect=frenzy.attack(attack,tick,seat,ghost.room(),ghost);
        if(effect==null)return false;
        if(attack==GhostFrenzy.Attack.DREAD)map.clutter().sanityScatter(effect.room(),tick);
        boolean[] one=new boolean[HUNTERS];one[seat]=true;
        distributeEffect(effect,one);
        broadcastGhostSound(attack==GhostFrenzy.Attack.CLAW
            ?LanSound.Cue.STRIKE:LanSound.Cue.WHISPER);
        if(seats[seat]!=null)reply(seats[seat],"FIELD|"+
            (attack==GhostFrenzy.Attack.CLAW
                ?"FRENZY: VIOLENT IMPACT - EVADE":"FRENZY: SUPERNATURAL DREAD - FIND SHELTER"));
        return true;
    }
    private void applyFrenzyContacts(){
        if(!frenzy.raging())return;
        // The AI is bound by exactly the same reach, price and attack cooldowns
        // as the human ghost. Connected ghost players must choose their attacks.
        if(seats[GHOST_SEAT]==null){
            if(!performFrenzyAttack(GhostFrenzy.Attack.CLAW))
                performFrenzyAttack(GhostFrenzy.Attack.DREAD);
        }else if(tick-lastHumanFrenzyAttackTick>=45){
            // A human ghost cannot start a Frenzy and then freeze the encounter.
            // Real host reach, sight, wards, cooldown and energy still apply.
            boolean forced=performFrenzyAttack(GhostFrenzy.Attack.CLAW)
                ||performFrenzyAttack(GhostFrenzy.Attack.DREAD);
            if(forced){
                lastHumanFrenzyAttackTick=tick;
                if(seats[GHOST_SEAT].ghostWorldMode)
                    reply(seats[GHOST_SEAT],"FIELD|FRENZY INSTINCT FORCED AN ATTACK");
            }
        }
        if(!anyHunterInSite()&&frenzy.repel(tick))onFrenzyTransition();
    }
    /** Reward tasks arise only from host-validated gameplay events. */
    private void taskDone(ContractRewards.Task task){
        if(rewards.completed().contains(task))return;
        rewards.mark(task);
        notifyHunters("TASK|DONE|"+task);
    }
    private void finishIfComplete(){
        if(mission.outcome()==LanCase.Outcome.ACTIVE||!running)return;
        running=false;
        world.setExitSealed(false);
        notifyAllPeers("RESULT|"+mission.outcome());
        boolean won=mission.outcome()==LanCase.Outcome.CLEANSED
                ||mission.outcome()==LanCase.Outcome.BANISHED
                ||mission.outcome()==LanCase.Outcome.ABSOLVED;
        boolean correct=mission.correctlyIdentified()||!mission.identificationRequired()&&won;
        // A reported print may earn settlement credit. Nothing at the shutter or in the casebook grades it live.
        if(!reportedPrints.isEmpty())rewards.mark(ContractRewards.Task.PHOTO_EVENT);
        ContractRewards.Settlement payout=rewards.settle(mission.outcome(),correct,
            contract.evidenceLevel(),weather.state().challenge());
        if(campaignProfile!=null){
            pendingCampaignSettlement=payout;
            try{retryCampaignSettlement();notifyHunters("FIELD|CAMPAIGN RESULT SAVED TO HOST");}
            catch(IOException failure){notifyHunters("FIELD|CAMPAIGN SAVE FAILED - HOST MUST RETRY BEFORE LEAVING");}
            broadcastProgress();return;
        }
        for(int i=0;i<HUNTERS;i++)if(seats[i]!=null){
            supplies[i].reward(payout.credits());
            reply(seats[i],payout.packet());
            reply(seats[i],supplies[i].frame());
        }
        broadcastProgress();
    }
    private static String safeReason(String s){return s==null?"invalid command":s.replaceAll("[^A-Za-z0-9 ._-]","").substring(0,Math.min(85,s.replaceAll("[^A-Za-z0-9 ._-]","").length()));}
    private void publishLocationSoundToHunters(int room,double x,double y,double z,LanSound.Cue source){
        for(int seat=0;seat<HUNTERS;seat++){
            Peer listener=seats[seat];
            if(listener==null||!listener.worldMode||!mission.alive(seat))continue;
            var cue=LanSound.project(map,world.body(seat),room,x,y,z,source,tick);
            if(cue!=null)reply(listener,cue.frame());
        }
    }

    private void tickSafely(){if(closed)return;
        long queuedAt=hostLockTelemetry.enabled()?System.nanoTime():0;
        synchronized(mutex){
            long enteredAt=queuedAt==0?0:System.nanoTime();
            try{
        if(!running){
            if(everStarted){houseEncounter.cancel();pinesRegister.cancel();}
            return;
        }
        long tickTime=aiDiagnostics.begin();
        try{tick++;
            mission.advanceClassClock(tick);
            advanceHauntTracks();
            if(weather.advance(tick)){
                mission.updateEvidenceWeather(weather.state().weather(),weather.state().intensity());
                notifyAllPeers(weather.state().packet());
            }
            expireDisconnectedSeats();
            if(!running)return;
            if(world.advanceMotion(tick)){
                for(int i=0;i<HUNTERS;i++)hunterRooms[i]=world.body(i).room();
                broadcastWorld();
            }
            world.advanceStamina(tick);
            var coverSearch=ghostPose.pose();world.revealOutdoorNear(coverSearch.x(),coverSearch.y(),coverSearch.z());
            var fixtureSounds=map.fixtures().advance(tick);broadcastFixtures();
            for(var sound:fixtureSounds){
                var f=sound.source();sensorSound(f.room(),f.x(),f.y(),f.z(),Math.max(1,sound.cue().baseGain/10));for(int seat=0;seat<HUNTERS;seat++)if(seats[seat]!=null&&seats[seat].worldMode){
                    var cue=LanSound.project(map,world.body(seat),f.room(),f.x(),f.y(),f.z(),sound.cue(),tick);if(cue!=null)reply(seats[seat],"DEVICE_SOUND|"+f.id()+"|"+cue.pan()+"|"+cue.volume()+"|"+tick);
                }
                Peer spirit=seats[GHOST_SEAT];if(spirit!=null&&spirit.ghostWorldMode){var pose=ghostPose.pose();var cue=LanSound.project(map,new LanWorld.Body(pose.x(),pose.y(),pose.z(),0,pose.room()),f.room(),f.x(),f.y(),f.z(),sound.cue(),tick);if(cue!=null)reply(spirit,"DEVICE_SOUND|"+f.id()+"|"+cue.pan()+"|"+cue.volume()+"|"+tick);}
            }
            broadcastFixtures();
            for(var hit:map.clutter().advance(clutterObservers())){
                var body=world.body(hit.seat());boolean[] affected=new boolean[HUNTERS];affected[hit.seat()]=true;
                distributeEffect(new GhostDomain.Resolution(true,"physical clutter impact",GhostDomain.Action.DISTURB,body.room(),ghost.energy(),1,hit.damage(),ghost.manifested()),affected);
            }
            for(var noise:map.clutter().drainNoises()){
                int room=map.roomAt(noise.x(),noise.y(),noise.z());if(room<0)continue;
                sensorSound(room,noise.x(),noise.y(),noise.z(),9);
                for(int seat=0;seat<HUNTERS;seat++)if(seats[seat]!=null&&seats[seat].worldMode){
                    var cue=LanSound.project(map,world.body(seat),room,noise.x(),noise.y(),noise.z(),LanSound.Cue.IMPACT,tick);
                    if(cue!=null)reply(seats[seat],cue.frame());
                }
            }
            var encounterObservers=clutterObservers().stream().filter(o->seats[o.seat()]!=null&&seats[o.seat()].worldMode).toList();
            var locationSound=houseEncounter.advance(tick,encounterObservers);
            if(locationSound!=null){
                publishLocationSoundToHunters(locationSound.room(),locationSound.x(),locationSound.y(),locationSound.z(),locationSound.cue());
                Peer spirit=seats[GHOST_SEAT];if(spirit!=null&&spirit.ghostWorldMode){var p=ghostPose.pose();
                    var cue=LanSound.project(map,new LanWorld.Body(p.x(),p.y(),p.z(),0,p.room()),locationSound.room(),locationSound.x(),locationSound.y(),locationSound.z(),locationSound.cue(),tick);
                    if(cue!=null)reply(spirit,cue.frame());
                }
            }
            var registerSound=pinesRegister.advance(tick,encounterObservers);
            if(registerSound!=null)
                publishLocationSoundToHunters(registerSound.room(),registerSound.x(),registerSound.y(),registerSound.z(),registerSound.cue());
            broadcastClutter();
            ghostPose.advanceStamina(tick);
            if(frenzy.advance(tick)){
                onFrenzyTransition();
            }
            if(frenzy.active()&&tick%10==0)notifyAllPeers(frenzyFrame());
            int occupants=livingHuntersIn(ghost.room());
            // Occupancy can fuel spectral energy, but does not grant supernatural
            // target knowledge. Quiet/hiding hunters cannot be inferred from a
            // legal-action menu merely because they share the ghost's room.
            int heardRoom=lastGhostSoundRoom==ghost.room()
                    &&tick-lastGhostSoundTick<12?ghost.room():-1;
            ghost.advance(tick,heardRoom,occupants);
            if(twinCompanion!=null){
                twinCompanion.advance(tick,ghostPose.pose());
                if(twinCompanion.moved()&&ghost.manifested()&&tick%10==0){
                    var companion=twinCompanion.pose();
                    sensorSound(companion.room(),companion.x(),companion.y(),companion.z(),3);
                }
            }
            sampleMotionDetectors();
            if(frenzy.raging()){
                ghost.reveal(12);
                if(tick%10==0&&ghost.room()<HouseMap.INDOOR_ROOMS){
                    // Pulses are the genuine shared room-lighting system, not a HUD-only flag.
                    lights.pulse(ghost.room(),RoomLighting.Interference.DANGEROUS,tick);
                    notifyHunters("LIGHTFX|"+ghost.room()+"|DANGEROUS|"+tick+"|"+(tick+22));
                }
            }
            if(frenzy.phase()==GhostFrenzy.Phase.CALM
                    &&(seats[GHOST_SEAT]!=null||!ai.signatureAvailable(tick)
                        ||GhostTraits.of(ghostType).huntsSolitary()&&occupants>1)
                    &&frenzy.consider(
                    tick,ghost,anyHunterInSite(),averageSanity()))onFrenzyTransition();
            if(tick%12==0)monitor.sample(tick,ghost.energy());
            // Cumulative room psychology is deliberately slower than active ghost attacks.
            // A flashlight/firelight offsets darkness without pretending the room circuit is on.
            int[] present=new int[HouseMap.ROOM_COUNT];
            for(int i=0;i<HUNTERS;i++)
                if((seats[i]!=null||reserved[i]!=null)&&mission.alive(i)
                        &&hunterRooms[i]>=0&&hunterRooms[i]<HouseMap.ROOM_COUNT)
                    present[hunterRooms[i]]++;
            for(int i=0;i<HUNTERS;i++){
                if((seats[i]==null&&reserved[i]==null)||!mission.alive(i)){
                    ambientSanity.reset(i);continue;
                }
                int room=hunterRooms[i];
                boolean indoor=room>=0&&room<HouseMap.INDOOR_ROOMS;
                boolean hasLight=indoor&&(lights.brightness(room,tick)>.32
                    ||equipment[i].powered("FLASHLIGHT")
                        &&portableLights.at(i,"FLASHLIGHT")==null
                    ||equipment[i].powered("FIRELIGHT")
                        &&portableLights.at(i,"FIRELIGHT")==null
                    ||portableLights.illuminates(room));
                int amount=ambientSanity.advance(i,indoor,present[room],hasLight,
                    room==ghost.room(),GhostTraits.of(ghostType).charge());
                if(amount>0)mission.drainSanity(i,amount);
            }
            int drain=GhostTraits.passiveFear(ghostType,tick,occupants);
            if(drain>0)for(int i=0;i<HUNTERS;i++)if((seats[i]!=null||reserved[i]!=null)&&hunterRooms[i]==ghost.room()
                    &&mission.drainSanity(i,drain)&&seats[i]!=null)reply(seats[i],"FEED|SANITY DRAIN");
            HunterCounters.Impact impact=counters.advance(map,ghostType,ghost,ghostPose.pose(),tick);
            if(impact.saltTrack()){
                ghostPose.slowFor(tick,28);
                for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&hunterRooms[i]==ghost.room())
                    reply(seats[i],"FIELD|SALT TRACKS AND SLOWED ENTITY");
                broadcastApparitions();
            }
            if(impact.repelled()){
                if(pendingStrike!=null){
                    int target=pendingStrike.targetSeat();pendingStrike=null;animation.impact(tick);
                    notifyHunters("THREAT|EVADED|"+target);
                }
                if(frenzy.repel(tick))onFrenzyTransition();
                notifyHunters("FIELD|CROSS REPELLED THE ENTITY");
                broadcastApparitions();
            }
            if(!frenzy.active())returnGhostHome();
            if(seats[GHOST_SEAT]==null){
                long perceptionStart=aiDiagnostics.begin();
                GhostDomain.Observation seen=ghost.observe();
                aiDiagnostics.end(org.beckenburg.editor.ai.NpcAiTelemetry.Metric.PERCEPTION,perceptionStart);
                LanGhostPursuit.Impulse impulse=frenzy.raging()?frenzyChaseImpulse():null;
                if(impulse==null){
                    long approachStart=aiDiagnostics.begin();
                    try{
                        var pose=ghostPose.pose();
                        impulse=ai.approach(seen,pose);
                        if(impulse==null&&ai.memory(tick)==null&&ai.search(tick)==null)
                            impulse=ai.patrol(seen,pose);
                    }
                    finally{aiDiagnostics.end(org.beckenburg.editor.ai.NpcAiTelemetry.Metric.APPROACH,approachStart);}
                }
                if(impulse!=null){try{
                    boolean burst=frenzy.raging()||ai.memory(tick)!=null;
                    int staminaBefore=ghostPose.stamina();
                    ghostPose.step(impulse.dx(),impulse.dz(),tick,burst);
                    animation.moved(tick,ghostPose.stamina()<staminaBefore);
                    broadcastApparitions();
                    if(ghost.manifested()&&tick%5==0)broadcastGhostSound(LanSound.Cue.FOOTFALL);}
                    catch(IllegalArgumentException blocked){ /* Same physical rejection as a human ghost. */ }}
                long decisionStart=aiDiagnostics.begin();
                GhostDomain.Command choice;
                try{choice=ai.decide(seen,LanSpatialCombat.any(strikeVictims()));}
                finally{aiDiagnostics.end(org.beckenburg.editor.ai.NpcAiTelemetry.Metric.DECISION,decisionStart);}
                if(frenzy.phase()!=GhostFrenzy.Phase.CALM && choice!=null
                        &&choice.action()!=GhostDomain.Action.DRIFT)choice=null;
                if(choice!=null){
                // AI and human strikes use the same host-owned spatial reach gate.
                if(choice.action()!=GhostDomain.Action.STRIKE||LanSpatialCombat.any(strikeVictims())){
                    // The incoming AI sequence belongs to its controller only. The host's
                    // single monotonic domain sequence survives human/AI controller swaps.
                    GhostDomain.Command authorized=new GhostDomain.Command(choice.action(),
                            choice.targetRoom(),++hostGhostActionSequence,GhostDomain.Source.AI);
                    GhostDomain.Resolution result=ghost.dispatch(authorized);
                    if(result.applied()){
                        int from=ghostPose.pose().room();
                        ghostPose.syncRoom(ghost.room());
                        onGhostTravel(from,ghost.room());
                        actionCadence.completed(tick,result);
                        int fixture=result.action()==GhostDomain.Action.DISTURB?aiFixture():-1;
                        resolveGhostAction(result,fixture);broadcastApparitions();
                    }
                }
            }}
            // Member B keeps playing as an AI even when member A is human.
            // GhostDomain remains the ONE supernatural energy/action authority.
            if(twinCompanion!=null&&frenzy.phase()==GhostFrenzy.Phase.CALM){
                GhostDomain.Action secondary=twinCompanion.chooseActivity(ghost.observe(),tick);
                if(secondary!=null){
                    // The sister's haunting originates where she is standing,
                    // not the player's room. Still ONE domain, cost, cooldown and
                    // rite; no second STRIKE or duplicate hit.
                    var companion=twinCompanion.pose();
                    boolean heard=false;
                    for(int seat=0;seat<HUNTERS;seat++)
                        if((seats[seat]!=null||reserved[seat]!=null)
                                &&mission.alive(seat)&&hunterRooms[seat]==companion.room()){
                            heard=true;break;
                        }
                    var result=ghost.dispatchCompanionMinor(new GhostDomain.Command(
                        secondary,companion.room(),++hostGhostActionSequence,
                        GhostDomain.Source.AI),heard);
                    if(result.applied()){
                        actionCadence.completed(tick,result);
                        resolveGhostAction(result,-1,companion);
                        Peer twinPlayer=seats[GHOST_SEAT];
                        if(twinPlayer!=null)reply(twinPlayer,
                            "GCOMPANION_ACTION|"+secondary+"|"+tick);
                    }
                }
            }
            // Runs even with a connected human ghost; without a human it is the
            // safety floor beneath AI's normal behavior scheduler.
            enforceGhostDeadline();
            resolvePendingStrike();
            applyFrenzyContacts();
            LanCase.RitualAdvance ritual=mission.advance(hunterRooms);
            if(ritual==LanCase.RitualAdvance.CLEANSED)
                for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&seats[i].worldMode)
                    reply(seats[i],new LanSound.CueEvent(LanSound.Cue.RITUAL_END,0,85,tick).frame());
            if(ritual==LanCase.RitualAdvance.PAUSED
                    ||ritual==LanCase.RitualAdvance.RESUMED
                    ||ritual==LanCase.RitualAdvance.BROKEN||ritual==LanCase.RitualAdvance.DISPROVED){
                notifyHunters("RITUAL|"+ritual);
                broadcastProgress();
            }
            if(animation.animating(tick)||pendingStrike!=null)broadcastApparitions();
            illuminateDots();
            illuminateLasers();
            if(GhostTraits.of(ghostType).leavesUv()&&mission.allowsEvidence(HardEvidenceQuota.Family.UV))
                uvEvidence.leave(map,ghostPose.pose(),tick);
            for(int seat=0;seat<HUNTERS;seat++){
                for(String drained:equipment[seat].advancePower(tick)){
                    if(drained.equals("DOTS_PROJECTOR"))notifyHunters("DOTS|POWER|"+seat+"|0");
                    if(drained.equals("LASER_GRID"))notifyHunters("LASER|POWER|"+seat+"|0");
                    if(seats[seat]!=null)
                        reply(seats[seat],"GEARPOWER|"+drained+"|0|0");
                    if(drained.equals("FLASHLIGHT")||drained.equals("HEAD_GEAR")
                            ||drained.equals("FIRELIGHT")||drained.equals("UV_LIGHT"))
                        notifyHunters("GEARFX|"+seat+"|"+drained+"|0");
                    if(drained.equals("VIDEO_CAMERA"))
                        notifyHunters("CAMERA|POWER|"+seat+"|0");
                    LanPortableLights.Light dark=portableLights.powered(seat,drained,false);
                    if(dark!=null)notifyHunters(dark.frame());
                    if(drained.equals("SOUND_RECORDER")&&recorders[seat].recording())
                        stopRecording(seat);
                }
                if(recorders[seat].due(tick))stopRecording(seat);
                if(tick%10==0&&recorders[seat].recording())sendRecorderState(seat);
                if(tick%3==0&&seats[seat]!=null){
                    Peer viewer=seats[seat];
                    var visible=uvEvidence.visible(map,world.body(seat),
                        equipment[seat].owned("UV_LIGHT"),tick,
                        equipment[seat].powered("UV_LIGHT"),world.crouched(seat));
                    // UV marks are genuine host evidence and fade at their
                    // authored born tick. Repeating an identical 96-mark list
                    // every 300ms wastes TCP bandwidth and UI work. TCP FIFO
                    // preserves the complete reset+list transaction.
                    if(viewer.uvVisibilityFeed.changed(visible)){
                        reply(viewer,"UVTRACE|RESET");
                        for(var mark:visible)reply(viewer,mark.frame());
                    }
                }
            }
            // Powered device gauges receive real host charge updates once per second.
            if(tick%10==0)for(int seat=0;seat<HUNTERS;seat++)if(seats[seat]!=null)
                for(String id:FieldEquipment.workingTools())
                    if(equipment[seat].powered(id))
                        reply(seats[seat],"GEARPOWER|"+id+"|"+
                            equipment[seat].batterySecondsLeft(id)+"|1");
            if(tick%2==0){
                broadcastCounters();
                for(int i=0;i<HUNTERS;i++)if(seats[i]!=null&&seats[i].worldMode)
                    reply(seats[i],world.staminaFrame(i,tick));
                if(seats[GHOST_SEAT]!=null&&seats[GHOST_SEAT].ghostWorldMode)
                    reply(seats[GHOST_SEAT],ghostPose.staminaFrame(tick));
            }
            if(tick%10==0)broadcastSensorReadings();
            // Host tick (100ms) updates make short +/- tolerance changes
            // responsive without trusting any client clock or camera keys.
            if(seats[GHOST_SEAT]!=null&&seats[GHOST_SEAT].ghostWorldMode)
                sendGhostListening(seats[GHOST_SEAT],true);
            if(tick%5==0){broadcastState();broadcastApparitions();broadcastProgress();broadcastWorld();
                if(seats[GHOST_SEAT]!=null&&seats[GHOST_SEAT].ghostWorldMode){
                    reply(seats[GHOST_SEAT],ghostPose.frame(tick));
                    if(twinCompanion!=null)
                        reply(seats[GHOST_SEAT],twinCompanion.playerFrame(ghostType.ancient(),tick));
                    sendGhostPrompt();
                }}
            maintainPeerHealth();
            finishIfComplete();
        }catch(RuntimeException ex){running=false;notifyAllPeers("INFO|host simulation stopped");System.err.println("LAN tick failure: "+ex.getMessage());}
        finally{aiDiagnostics.end(org.beckenburg.editor.ai.NpcAiTelemetry.Metric.HOST_TICK,tickTime);}
            }finally{
                if(enteredAt!=0){
                    hostLockTelemetry.record(LanHostLockTelemetry.Section.HOST_TICK,
                        enteredAt-queuedAt,System.nanoTime()-enteredAt);
                    if(tick>0&&tick%100==0&&tick!=lastLockLogTick){
                        lastLockLogTick=tick;
                        System.err.println(hostLockTelemetry.localReport());
                    }
                }
            }
        }
    }
    /** 5-second heartbeat and 20-second stale-link cutoff; never trust player clocks.
     * A dead TCP peer enters the normal bounded seat-recovery flow when serve() exits.
     */
    private void maintainPeerHealth(){
        for(Peer peer:seats)if(peer!=null){
            if(tick-peer.lastPongTick>200){
                peer.outbound.stop();
            }else if(tick%50==0){
                peer.expectedPongTick=tick;
                peer.pingSentNanos=System.nanoTime();
                reply(peer,"PING|"+tick);
            }
        }
    }
    private int livingHuntersIn(int room){
        int count=0;
        for(int i=0;i<HUNTERS;i++)
            if((seats[i]!=null||reserved[i]!=null)&&mission.alive(i)&&world.body(i).room()==room)count++;
        return count;
    }

    private LanVideoCameras.Camera heldCamera(Peer hunter){
        int seat=hunter.slot;
        String tool=equipment[seat].active();
        if(!mission.alive(seat)||map.clutter().held(seat)>=0||!ToolBeltHud.cameraView(tool))return null;
        if(tool.equals("VIDEO_CAMERA")&&(cameras.at(seat)!=null
                ||equipment[seat].batterySecondsLeft(tool)<=0))return null;
        var body=world.body(seat);
        if(body.room()<0||body.room()>=HouseMap.ROOM_COUNT)return null;
        return new LanVideoCameras.Camera(seat,body.room(),body.x(),body.y(),body.z(),
            body.heading(),equipment[seat].owned(tool));
    }

    /** Send room/count only when that individual body was actually observed. */
    private String observed(Peer viewer,String frame,LanGhostSpatial.Pose pose,int occupants,boolean seen){
        return seen&&viewer.witnessOptics?frame+"|"+pose.room()+"|"+occupants:frame;
    }

    private boolean cameraFigure(Peer holder,LanVideoCameras.Camera camera,LanGhostSpatial.Pose pose,
            String member,int occupants,boolean signature,boolean print){
        if(!ghost.manifested()||!GhostTraits.figureAllowed(ghostType,true,occupants))return false;
        if(holder!=null)
            return LanCameraSight.seesHeld(map,camera,pose,true,ghostType,member,signature,
                world.crouched(holder.slot),holder.lensPitch,print);
        return LanCameraSight.sees(map,camera,pose,true,ghostType,member,signature);
    }

    private void projectCamera(Peer viewer,boolean held,LanVideoCameras.Camera camera,boolean powered,
            String member,LanGhostSpatial.Pose pose,int occupants,boolean signature){
        boolean seen=powered&&cameraFigure(held?viewer:null,camera,pose,member,occupants,signature,false);
        if(member.equals("b")){
            int feed=held?HUNTERS:camera.owner();
            boolean known=viewer.twinOnCamera[feed];
            viewer.twinOnCamera[feed]=seen;
            if(!seen&&!known)return;
        }
        String frame=LanCameraSight.frame(held?"LENSGHOST":"CAMGHOST",camera,member,pose,seen,ghostType,tick,signature);
        reply(viewer,observed(viewer,frame,pose,occupants,seen));
    }

    private boolean exposeFigure(Peer hunter,LanVideoCameras.Camera lens,String member,
            LanGhostSpatial.Pose pose,boolean signature){
        if(hunter.witnessOptics&&!watchingHeldLens(hunter))return false;
        int count=livingHuntersIn(pose.room());
        if(!cameraFigure(hunter,lens,pose,member,count,signature,true))return false;
        String frame=LanCameraSight.frame("SHUTTERGHOST",lens,member,pose,true,ghostType,tick,signature);
        if(hunter.witnessOptics)reply(hunter,observed(hunter,frame,pose,count,true));
        return true;
    }

    private boolean poweredCamera(int owner){
        return cameras.at(owner)!=null&&equipment[owner].powered("VIDEO_CAMERA")
            &&equipment[owner].batterySecondsLeft("VIDEO_CAMERA")>0;
    }
    private boolean watchingHeldLens(Peer viewer){
        return viewer.witnessOptics&&viewer.cameraWatch==-2&&heldCamera(viewer)!=null;
    }
    private LanVideoCameras.Camera watchedCamera(Peer viewer){
        if(viewer==null||viewer.slot>=HUNTERS||!viewer.worldMode||!mission.alive(viewer.slot)
                ||!insideVan(viewer.slot))return null;
        if(viewer.witnessOptics)
            return viewer.cameraWatch>=0&&poweredCamera(viewer.cameraWatch)?cameras.at(viewer.cameraWatch):null;
        // Original v2 clients have no watch command. Project only the default feed
        // while their physical character faces the camera wall screen.
        var b=world.body(viewer.slot);
        if(!LanCameraSight.screenInView(map,b.x(),b.y()+HunterPosture.eye(world.crouched(viewer.slot)),
                b.z(),Math.toRadians(b.heading()),viewer.lensPitch))return null;
        for(var camera:cameras.all())if(poweredCamera(camera.owner()))return camera;
        return null;
    }

    private void broadcastApparitions(){
        var primary=ghostPose.pose();
        var secondary=twinCompanion==null?null:twinCompanion.pose();
        int count=livingHuntersIn(primary.room());
        int secondCount=secondary==null?0:livingHuntersIn(secondary.room());
        boolean signature=ghost.manifested()&&animation.signatureVisible(tick);
        for(int i=0;i<HUNTERS;i++){
            Peer hunter=seats[i];
            if(hunter==null||!hunter.worldMode)continue;
            boolean alive=mission.alive(i);
            String sight=LanApparition.frame(map,world.body(i),true,primary,
                alive&&ghost.manifested()&&GhostTraits.figureAllowed(ghostType,false,count),tick);
            boolean visible=sight.startsWith("APPARITION|VISIBLE|");
            if(visible)
                reply(hunter,signature?"FORM|FIGURE|"+(ghostType.ancient()?"GREEN":"BASE")+"|"+ghostType.name()
                    :"FORM|FIGURE");
            reply(hunter,observed(hunter,sight,primary,count,visible));
            if(visible)reply(hunter,animation.project(true,pendingStrike!=null,primary.heading(),tick).frame());
            if(secondary!=null){
                boolean secondVisible=LanApparition.frame(map,world.body(i),true,secondary,
                    alive&&ghost.manifested()&&GhostTraits.figureAllowed(ghostType,false,secondCount),tick)
                    .startsWith("APPARITION|VISIBLE|");
                var echo=new TwinGhostPair.Member("b",secondary);
                if(secondVisible||hunter.twinInSight)
                    reply(hunter,observed(hunter,TwinGhostPair.wire(echo,tick,secondVisible,
                        signature&&ghostType.ancient()),secondary,secondCount,secondVisible));
                hunter.twinInSight=secondVisible;
            }

            var held=watchingHeldLens(hunter)?heldCamera(hunter):null;
            if(held!=null){
                projectCamera(hunter,true,held,true,"a",primary,count,signature);
                if(secondary!=null)projectCamera(hunter,true,held,true,"b",secondary,secondCount,signature);
            }
            if(tick%VanDisplayCadence.CAMERA_SIGHT_TICKS!=0)continue;
            var camera=watchedCamera(hunter);
            if(camera!=null){
                if(cameraOrb!=null){
                    String orb=cameraOrb.sample(map,camera,true,tick);
                    if(orb!=null)reply(hunter,orb);
                }
                projectCamera(hunter,false,camera,true,"a",primary,count,signature);
                if(secondary!=null)projectCamera(hunter,false,camera,true,"b",secondary,secondCount,signature);
            }
        }
    }

    /** Visible body positions go only to hunter peers; no omniscient team feed for ghosts. */
    private String ritualSitesFrame(){
        return "SITES|"+RitualSites.site(map,GhostIdentity.Rite.BANISHMENT).room()+"|"
            +RitualSites.site(map,GhostIdentity.Rite.CLEANSING).room()+"|"
            +RitualSites.site(map,GhostIdentity.Rite.ABSOLUTION).room();
    }
    private java.util.List<LooseClutter.Observer> clutterObservers(){
        var result=new java.util.ArrayList<LooseClutter.Observer>();
        for(int i=0;i<HUNTERS;i++)if((seats[i]!=null||reserved[i]!=null)&&mission.alive(i)){
            var b=world.body(i);result.add(new LooseClutter.Observer(i,b.x(),b.y(),b.z(),Math.toRadians(b.heading()),0,!world.hidden(i),HunterPosture.eye(world.crouched(i))));
        }return result;
    }
    private final Map<Peer,String> clutterSent=new WeakHashMap<>();
    private final Map<Peer,String> fixturesSent=new WeakHashMap<>();
    private void broadcastFixtures(){
        var frames=map.fixtures().frames();String key=String.join(";",frames);
        for(Peer p:seats)if(p!=null&&(p.worldMode||p.ghostWorldMode)&&!key.equals(fixturesSent.get(p))){for(String frame:frames)reply(p,frame);fixturesSent.put(p,key);}
    }
    private void broadcastClutter(){
        String hunter=map.clutter().snapshot(false),spectral=map.clutter().snapshot(true);
        for(Peer p:seats)if(p!=null&&(p.worldMode||p.ghostWorldMode)){
            String frame=p.ghostWorldMode?spectral:hunter;
            if(!frame.equals(clutterSent.get(p))){
                for(String row:frame.substring(8).split(";"))if(!row.isEmpty())reply(p,"CLUTTER|"+row);
                clutterSent.put(p,frame);
            }
        }
    }
    private final Map<Peer,String> rackSent=new WeakHashMap<>();
    private void broadcastRack(){
        boolean[] present=new boolean[HUNTERS];for(int i=0;i<HUNTERS;i++)present[i]=seats[i]!=null||reserved[i]!=null;
        var stock=VanRackStock.aggregate(equipment,supplies,counters,present,droppedGear.worldKeys());String key=stock.toString();
        for(int i=0;i<HUNTERS;i++){Peer peer=seats[i];if(peer!=null&&peer.worldMode&&!key.equals(rackSent.get(peer))){
            for(String frame:VanRackStock.frames(stock,tick))reply(peer,frame);rackSent.put(peer,key);
        }}
    }
    /** Live remote station values are sent only to hunters, including those in the van.
     * A stationary sensor samples its own room without using a dead owner's gear slot.
     */
    private java.util.List<VanSensorStations.Station> activeFieldDetectors(String tool){
        return vanSensors.all().stream().filter(s->s.tool().equals(tool)
            &&equipment[s.owner()].powered(tool)
            &&equipment[s.owner()].batterySecondsLeft(tool)>0).toList();
    }
    private void emitSensorAlerts(java.util.List<FieldSensorDetection.Pulse> events){
        for(var event:events)notifyHunters(event.frame());
    }
    private void sensorSound(int room,double x,double y,double z,int volume){
        if(room<0||room>=HouseMap.INDOOR_ROOMS)return;
        int loudness=RoomAcousticPresets.microphoneLevel(
            map.level(),room,Math.max(1,Math.min(10,volume)));
        emitSensorAlerts(fieldDetectors.sound(room,x,y,z,loudness,
            tick,map,activeFieldDetectors("SOUND_SENSOR")));
    }
    private void sampleMotionDetectors(){
        var stations=activeFieldDetectors("MOTION_SENSOR");
        if(stations.isEmpty())return;
        LanGhostSpatial.Pose pose=ghostPose.pose();
        if(pose.room()>=0&&pose.room()<HouseMap.INDOOR_ROOMS)
            emitSensorAlerts(fieldDetectors.movement("G",pose.room(),pose.x(),pose.y(),pose.z(),
                tick,map,stations));
        if(ghostType.baseType()==GhostIdentity.Type.TWINS){
            var second=new TwinGhostPair.Member("b",twinCompanion.pose()).pose();
            if(second.room()>=0&&second.room()<HouseMap.INDOOR_ROOMS
                    &&Math.hypot(second.x()-pose.x(),second.z()-pose.z())>.2)
                emitSensorAlerts(fieldDetectors.movement("G2",second.room(),
                    second.x(),second.y(),second.z(),tick,map,stations));
        }
        for(int seat=0;seat<HUNTERS;seat++)
            if((seats[seat]!=null||reserved[seat]!=null)&&mission.alive(seat)){
                LanWorld.Body body=world.body(seat);
                if(body.room()>=0&&body.room()<HouseMap.INDOOR_ROOMS)
                    emitSensorAlerts(fieldDetectors.movement("H"+seat,body.room(),
                        body.x(),body.y(),body.z(),tick,map,stations));
            }
    }
    private void broadcastSensorReadings(){
        mission.setEvidenceHeating(lights.supplied());
        for(VanSensorStations.Station station:vanSensors.all()){
            String reading;
            if(equipment[station.owner()].batterySecondsLeft(station.tool())<=0
                    ||!equipment[station.owner()].powered(station.tool())){
                reading="OFFLINE / battery empty or switched off";
            }else if(station.tool().equals("LASER_GRID")){
                reading=laserContact(station)!=null?"Grid displacement / visible beam spiral":"Laser beams aligned / no displacement";
            }else if(station.tool().equals("MOTION_SENSOR")
                    ||station.tool().equals("SOUND_SENSOR")){
                FieldSensorDetection.Pulse pulse=fieldDetectors.recent(station.id(),tick,18);
                reading=pulse==null
                    ?station.tool().equals("SOUND_SENSOR")
                        ?"Ambient "+RoomAcousticPresets.noiseFloor(map.level(),
                            station.room(),lights.supplied())+"/10 / monitoring"
                        :"No movement / monitoring"
                    :pulse.kind()+" "+pulse.strength()+"/10 / activity detected";
            }else{
                int age=tick-lastEvidenceEventTick;
                int power=age>=0&&age<=40
                    ?Math.max(0,lastEvidenceEventPower-age/7):0;
                double distance=Math.hypot(station.x()-ghostPose.pose().x(),
                    station.z()-ghostPose.pose().z());
                var pose=ghostPose.pose();
                boolean inRange=distance<=EquipmentTiers.stage(
                    station.tool(),station.tier()).reachCm()/100.0
                    &&SensorCoverage.sameFloor(map,station,pose.room(),pose.x(),pose.y(),pose.z());
                LanCase.Report report=mission.stationMeasured(
                    station.tool().equals("EMF_ARRAY")?LanCase.Tool.EMF:LanCase.Tool.THERMOMETER,
                    station.room(),ghost.room(),tick,
                    inRange?lastEvidenceEventRoom:-1,inRange?power:0);
                reading=report.accepted()
                    ?report.message().substring(report.message().indexOf(" - ")+3)
                    :"No environmental sample";
            }
            String packet="SENSOR|READ|"+station.id()+"|"+tick+"|"+
                reading.replace("Â°","deg ");
            latestSensorReadings.put(station.id(),packet);
            notifyHunters(packet);
        }
    }
    private void sendHunterVisuals(Peer destination){
        if(destination.slot==GHOST_SEAT)return;
        for(int i=0;i<HUNTERS;i++){
            String appearance=seats[i]!=null?seats[i].hunterVisual:
                    reserved[i]!=null?reserved[i].hunterVisual:null;
            if(appearance!=null)reply(destination,"VISUAL|"+i+"|"+appearance);
        }
    }
    private void broadcastWorld(){
        broadcastRack();
        broadcastFixtures();
        broadcastClutter();
        String doors="DOORS|"+map.doorSnapshot();
        notifyAllPeers(doors);
        notifyAllPeers("WINDOWS|"+map.windowSnapshot());
        notifyHunters("VANDOOR|"+(map.van().cargoDoorClosed()?1:0));
        // A disconnected hunter remains physically present and vulnerable for the
        // entire reservation window, not invisible until the UI reconnects.
        for(int i=0;i<HUNTERS;i++)if(seats[i]!=null||reserved[i]!=null){
            notifyHunters(world.bodyFrame(i,tick));notifyHunters(world.postureFrame(i,tick));
            if(!mission.alive(i))notifyHunters("HUNTER|DOWN|"+i);
            if(seats[i]!=null)reply(seats[i],"HIDING|"+(world.hidden(i)?1:0));
        }
    }
    private void broadcastState(){
        GhostDomain.Observation o=ghost.observe();
        StringBuilder team=new StringBuilder("TEAMMAP");
        for(int i=0;i<HUNTERS;i++)team.append('|')
            .append(seats[i]==null&&reserved[i]==null?-1:hunterRooms[i]);
        notifyHunters(team.toString());
        for(int i=0;i<seats.length;i++){
            Peer peer=seats[i];if(peer==null)continue;
            boolean isGhost=i==GHOST_SEAT;
            int myRoom=isGhost?o.room():hunterRooms[i];
            boolean visibleToEye=!isGhost&&mission.alive(i)&&o.manifested()&&myRoom==o.room()
                &&GhostTraits.figureAllowed(ghostType,false,livingHuntersIn(o.room()))
                &&(!peer.worldMode||LanApparition.frame(map,world.body(i),true,ghostPose.pose(),true,tick)
                    .startsWith("APPARITION|VISIBLE|"));
            int visible=visibleToEye?o.room():-1;
            reply(peer,"STATE|"+tick+"|"+myRoom+"|"+visible+"|"+(isGhost?o.energy():-1)+"|"+(isGhost?o.legalActions().toString().replace(" ",""):("role:"+peer.slot))+"|"+(isGhost&&ghostPose.listening(tick)&&tick-lastGhostSoundTick<12?1:0));
        }
    }
    private void broadcastLobby(){
        int hunters=0,ready=0;for(int i=0;i<seats.length;i++)if(seats[i]!=null){if(i<HUNTERS)hunters++;if(seats[i].ready)ready++;}
        notifyAllPeers("LOBBY|"+hunters+"|"+(seats[GHOST_SEAT]==null?"AI":"HUMAN")+"|"+ready+"|"+(running?"RUNNING":"WAITING"));
        // Everyone may see a cosmetic selection. It does not encode the actual ghost species.
        notifyAllPeers(ghostLobbyLook==null?"LOBBYAVATAR|NONE":ghostLobbyLook.frame());
    }
    private void notifyAllPeers(String event){for(Peer peer:seats)if(peer!=null)reply(peer,event);}
    private static void reply(Peer peer,String event){peer.outbound.offer(event);}
    @Override public void close(){
        if(!closed&&aiDiagnostics.enabled())
            System.err.println("BECKENBURG LOCAL HOST AI PROFILE (aggregate timings in nanoseconds)\n"+
                aiDiagnosticsCsv());
        for(var bot:campaignBots)bot.close();campaignBots.clear();closed=true;if(voice!=null)voice.close();try{listener.close();}catch(IOException ignored){}
        for(Socket s:transports)try{s.close();}catch(IOException ignored){}
        synchronized(mutex){houseEncounter.cancel();pinesRegister.cancel();for(Peer peer:seats)if(peer!=null){try{peer.socket.close();}catch(IOException ignored){}}}
        clock.shutdownNow();workers.shutdownNow();
    }
    private static final class Reservation {
        final String signer;
        final String name,token,previousToken,hunterVisual;
        final long expiresNanos,lastActionSequence,lastPoseSequence;
        final boolean worldMode;
        Reservation(Peer p,long expires){
            signer=p.signer;
            name=p.name;token=p.resumeToken;previousToken=p.previousResumeToken;
            hunterVisual=p.hunterVisual;
            expiresNanos=expires;
            lastActionSequence=p.lastGhostActionSequence;
            lastPoseSequence=p.lastGhostPoseSequence;
            worldMode=p.worldMode;
        }
    }
    private static final class Peer{
        String signer;
        final Socket socket;final Reader input;final Writer output;final int slot;final String name;
        final LanOutboundQueue outbound;
        final String resumeToken=newResumeToken();
        String previousResumeToken; // erased after client confirms durable replacement
        String hunterVisual="observer"; // no gameplay authority, never sent to ghost
        long unconfirmedResumeDeadlineNanos; // no unlimited grace via failed reconnect loop
        boolean ready,worldMode,ghostWorldMode,intentionalLeave,realtimeInputMode;
        final GhostListeningFeed hearingFeed=new GhostListeningFeed();
        final UvVisibleSnapshotFeed uvVisibilityFeed=new UvVisibleSnapshotFeed();

        boolean twinInSight,witnessOptics,sensorElevation;
        final boolean[] twinOnCamera=new boolean[HUNTERS+1];
        int cameraWatch=-1;
        double lensPitch;
        long lastGhostPoseSequence=-1,lastGhostActionSequence=-1;
        long pingSentNanos;
        int expectedPongTick=-1,lastPongTick;
        int lastMonitorTick=-100000,lastChatTick=-100000,lastEmoteTick=-100000,lastLightTick=-100000;
        long lastLobbyChatNanos;
        Peer(Socket s,Reader in,Writer out,int slot,String name){
            socket=s;input=in;output=out;this.slot=slot;this.name=name;
            outbound=new LanOutboundQueue(out,()->{
                try{s.close();}catch(IOException ignored){}
            });
        }
    }
}
