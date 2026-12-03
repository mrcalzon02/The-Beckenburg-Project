package org.beckenburg;

import java.util.*;
import org.beckenburg.LevelDefinition.*;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Authored metre-based mission geometry and authoritative physical queries. */
public final class HouseMap {
    public static final int COLS=3,ROWS=5,INDOOR_ROOMS=12,ROOM_COUNT=15;
    public static final int WIDTH=128,HEIGHT=128,GRAND_WIDTH=128,GRAND_HEIGHT=128,EXTRACTION_ROOM=14;
    public enum Site { HOUSE,FARMHOUSE,SCHOOL,MANSION,PRISON,ASYLUM,ACADEMY,COLLEGE,CHURCH,HOLLOW_CREEK,USER,SEACLIFF,BLACKPINE,LOOKOUT,MINE,WHARF,CEMETERY,MORTUARY,NORTHWATCH,BLACKWATER,MONASTERY,RED_MESA,MOURNING_MARSH,GREYWATER,GALLOWS,MORROW,ELARA,PINES,CINDER }
    private final Site site;
    private volatile List<SafeAreaBarrier.Volume> temporarySafeAreas=List.of();
    public List<SafeAreaBarrier.Volume> temporarySafeAreas(){return temporarySafeAreas;}
    public void setTemporarySafeAreas(List<SafeAreaBarrier.Volume> areas){temporarySafeAreas=List.copyOf(areas);}
    private final LevelDefinition level;
    private final boolean hasDeckSlabs;
    private final SiteTerrain terrain;
    private final AuthoredSitePhysics nativeSite;
    private final NativeInvestigationScene nativeInvestigation;
    private final NativePropCollision nativePropCollision;
    NativeInvestigationScene nativeInvestigation(){return nativeInvestigation;}
    boolean hasNativePropOverlay(){return nativePropCollision!=null;}
    // Immutable authored plan; door snapshots and sensor readings stay live.
    private volatile SitePlanLayout sitePlan;
    SitePlanLayout sitePlan(){
        var current=sitePlan;
        if(current==null)synchronized(this){
            if(sitePlan==null)sitePlan=SitePlanLayout.from(this);
            current=sitePlan;
        }
        return current;
    }
    private final List<List<Portal>> wallPortals;
    /** Immutable owner-only portal index for repeated cold architectural
     * shadow rays. Unlike wallPortals, this must not inherit child-room
     * apertures: the shadow algorithm historically checks direct owners only. */
    private final List<List<Portal>> lightPortals;
    private final AuthoredSitePhysics worldSurface,parcelBoundary;
    private final boolean editorTerrainWalking;
    private final HouseRebuildEnvelope.Geometry envelope,services;
    HouseRebuildEnvelope.Geometry services(){return services;}
    HouseRebuildEnvelope.Geometry envelope(){return envelope;}
    AuthoredSitePhysics worldSurface(){return worldSurface;}
    public boolean nativeSite(){return nativeSite!=null;}
    AuthoredSitePhysics siteMapPhysics(){return nativeSite;}
    /** Electrical source capability follows authored controls, independent of terrain format. */
    public boolean hasGenerator(){return level.sockets().stream().anyMatch(s->s.type().equals("generator"));}
    public SiteTerrain terrain(){return terrain;}
    double minimumSupportY(){
        double lowest=van.floorY();
        for(var room:level.rooms())lowest=Math.min(lowest,room.y());
        if(nativeSite!=null)lowest=Math.min(lowest,nativeSite.minimumSupportY());
        if(editorTerrainWalking)lowest=Math.min(lowest,worldSurface.minimumSupportY());
        if(envelope!=null)lowest=Math.min(lowest,envelope.physics().minimumSupportY());
        if(terrain!=null)lowest=Math.min(lowest,terrain.minimumHeight());
        return lowest;
    }
    private LooseClutter clutter;
    private HauntedFixtures fixtures;
    public synchronized HauntedFixtures fixtures(){if(fixtures==null)fixtures=new HauntedFixtures(this);return fixtures;}
    public synchronized LooseClutter clutter(){if(clutter==null)clutter=new LooseClutter(this);return clutter;}
    private final List<Guard> guards;
    private int hidingDensity=70;
    private List<Collider> closetColliders=List.of();
    public int hidingDensity(){return hidingDensity;}
    public void configureHiding(int density){
        if(density<0||density>100)throw new IllegalArgumentException("hiding density");
        hidingDensity=density;closetColliders=LevelClosets.colliders(level,density);
    }
    private final Set<Integer> openDoors=new HashSet<>(),openWindows=new HashSet<>();
    /** Door poses are visual only: authoritative collision, sound and LAN snapshots
     * continue to use openDoors. No geometry/lightmap is rebuilt for each step. */
    static final long DOOR_SWING_NANOS=450_000_000L;
    private record DoorMotion(double from,double target,long startedAt){}
    private final Map<Integer,DoorMotion> doorMotions=new HashMap<>();
    /** Continuous 0=closed, 1=open door pose; smoothstep at a constant 450ms.
     * The clock overload is package-private for deterministic regression tests. */
    public double doorOpenFraction(int id){return doorOpenFraction(id,System.nanoTime());}
    double doorOpenFraction(int id,long now){
        DoorMotion motion=doorMotions.get(id);
        if(motion==null)return doorOpen(id)?1.0:0.0;
        long elapsed=Math.max(0L,now-motion.startedAt());
        if(elapsed>=DOOR_SWING_NANOS){
            doorMotions.remove(id);
            return motion.target();
        }
        double t=elapsed/(double)DOOR_SWING_NANOS;
        double eased=t*t*(3-2*t);
        return motion.from()+(motion.target()-motion.from())*eased;
    }
    /** An in-flight pose is transient; completed poses alone enter retained VBO caches. */
    public boolean doorMoving(int id){
        doorOpenFraction(id);
        return doorMotions.containsKey(id);
    }
    private boolean setDoorTarget(int id,boolean open,long now){
        if(doorOpen(id)==open)return false; // unchanged host snapshots never restart motion
        double from=doorOpenFraction(id,now);
        if(open)openDoors.add(id);else openDoors.remove(id);
        double target=open?1.0:0.0;
        if(Math.abs(from-target)<1e-6)doorMotions.remove(id);
        else doorMotions.put(id,new DoorMotion(from,target,now));
        return true;
    }
    private final VanStaging van;
    private final HorizontalBounds horizontalBounds;
    public HouseMap(){this(Site.HOUSE);}
    public HouseMap(Site site){
        this(site,LevelPlans.build(site));
    }
    HouseMap(Site site,LevelDefinition definition){
        this(site,definition,WorldTerrainSurface.of(definition));
    }
    HouseMap(Site site,LevelDefinition definition,AuthoredSitePhysics worldSurface){
        this(site,definition,worldSurface,switch(site){
            case ASYLUM -> AsylumNativeLevel.sceneFor(definition);
            case FARMHOUSE -> FarmhouseNativeLevel.sceneFor(definition);
            case MANSION -> MansionNativeLevel.sceneFor(definition);
            case CHURCH -> ParishNativeLevel.sceneFor(definition);
            case ACADEMY -> AcademyNativeLevel.sceneFor(definition);
            case PRISON -> PrisonNativeLevel.sceneFor(definition);
            case SCHOOL -> SchoolNativeLevel.sceneFor(definition);
            case SEACLIFF -> SeacliffNativeLevel.sceneFor(definition);
            case LOOKOUT -> LookoutNativeLevel.sceneFor(definition);
            case MINE -> MineNativeLevel.sceneFor(definition);
            case WHARF -> WharfNativeLevel.sceneFor(definition);
            case CEMETERY,MORTUARY -> CemeteryNativeLevel.sceneFor(site==Site.MORTUARY,definition);
            case NORTHWATCH -> NorthwatchNativeLevel.sceneFor(definition);
            case BLACKWATER -> BlackwaterNativeLevel.sceneFor(definition);
            case MONASTERY -> MonasteryNativeLevel.sceneFor(definition);
            case RED_MESA -> RedMesaNativeLevel.sceneFor(definition);
            case MOURNING_MARSH -> MourningMarshNativeLevel.sceneFor(definition);
            case CINDER -> CinderNativeLevel.sceneFor(definition);
            case PINES -> PinesNativeLevel.sceneFor(definition);
            case ELARA -> ElaraNativeLevel.sceneFor(definition);
            case MORROW -> MorrowNativeLevel.sceneFor(definition);
            case GALLOWS -> GallowsNativeLevel.sceneFor(definition);
            case GREYWATER -> GreywaterNativeLevel.sceneFor(definition);
            default -> CollegeNativeLevel.sceneFor(site,definition);
        });
    }
    static HouseMap forNetworkRevision(Site site,String revision){
        var map=new HouseMap(site);
        if(!map.level().revision().equals(revision))throw new IllegalArgumentException("incompatible level revision");
        return map;
    }
    HouseMap(Site site,LevelDefinition definition,AuthoredSitePhysics worldSurface,NativeInvestigationScene nativeInvestigation){
        this.site=Objects.requireNonNull(site);level=Objects.requireNonNull(definition);guards=level.guards();
        // Socket membership is immutable for this map. Most levels have no structural slabs.
        hasDeckSlabs=level.sockets().stream().anyMatch(socket->socket.type().equals("deck_slab"));
        wallPortals=level.rooms().stream().map(r->level.wallPortals(r.id())).toList();
        var ownerPortals=new ArrayList<List<Portal>>(level.rooms().size());
        for(int i=0;i<level.rooms().size();i++)ownerPortals.add(new ArrayList<>());
        // Preserve the source portal iteration order for visibility parity,
        // including portals whose endpoints coincide.
        for(Portal p:level.portals()){
            ownerPortals.get(p.a()).add(p);
            if(p.b()!=p.a())ownerPortals.get(p.b()).add(p);
        }
        lightPortals=ownerPortals.stream().map(List::copyOf).toList();
        this.worldSurface=worldSurface;
        editorTerrainWalking=worldSurface!=null&&WorldTerrainSurface.walking(level);
        envelope=HouseRebuildEnvelope.geometry(level);
        var authoredBoundary=HouseParcelBoundary.geometry(level);
        parcelBoundary=authoredBoundary==null?null:authoredBoundary.physics();
        services=HouseServiceNetwork.geometry(level);
        terrain=SiteTerrain.of(level);
        if(nativeInvestigation!=null)for(var door:nativeInvestigation.doors())
            if(!level.portals().contains(door.spec().portal()))
                throw new IllegalArgumentException("Native leaf is missing its shared portal: "+door.spec().frameId());
        this.nativeInvestigation=nativeInvestigation;
        nativeSite=nativeInvestigation!=null?nativeInvestigation.physics():HollowCreekLevel.is(level)?HollowCreekLevel.physics(level):null;
        // Morrow's checked source binding admits additive props over its fixed native scene.
        nativePropCollision=site==Site.MORROW&&nativeInvestigation!=null&&!level.props().isEmpty()
            ?new NativePropCollision(level.colliders()):null;
        Dock d=level.dock();van=new VanStaging(new VanStaging.Placement(d.x(),d.y(),d.z(),d.yaw()));
        horizontalBounds=horizontalBounds(level,nativeInvestigation);
        // Fixture anchors must be fixed before door state or difficulty can change.
        // Author access against every potential cupboard, then restore the default.
        configureHiding(100);fixtures=new HauntedFixtures(this);configureHiding(70);
    }
    private boolean nativeDoorBodyBlocked(Vec feet,double height,double radius,NativeInvestigationDoor excluded){
        if(nativeInvestigation!=null)for(var door:nativeInvestigation.doors())
            if(door!=excluded&&door.pose(doorOpen(door.spec().portal().id())).physics().bodyBlocked(feet,height,radius))return true;
        return false;
    }

    private boolean nativeDoorSightClear(Vec from,Vec to,int selectedPortal){
        if(nativeInvestigation!=null)for(var door:nativeInvestigation.doors()){
            int id=door.spec().portal().id();
            if(id!=selectedPortal&&!door.pose(doorOpen(id)).physics().clearSight(from,to))return false;
        }
        return true;
    }

    public Site site(){return site;}
    public LevelDefinition level(){return level;}
    /** No per-ray filtering or stream allocation; topology belongs to this map instance. */
    List<Portal> lightPortals(int room){return lightPortals.get(room);}
    public boolean authoredArchitecture(){return true;}
    public VanStaging van(){return van;}
    public boolean sheltered(double x,double eyeY,double z){
        if(nativeSite!=null){
            var from=new Vec(x,eyeY+.03,z);
            var to=new Vec(x,eyeY+10,z);
            return !nativeSite.clearSight(from,to)||!nativeDoorSightClear(from,to,-1)
                ||!van.clearSight(x,eyeY+.03,z,x,eyeY+10,z);
        }
        int room=roomAt(x,eyeY-1.3,z);return room>=0&&!outside(room);
    }
    private static final int POSITION_EDGE_MARGIN=3;
    record HorizontalBounds(int minX,int maxX,int minZ,int maxZ){}
    private static HorizontalBounds horizontalBounds(LevelDefinition level,NativeInvestigationScene scene){
        double minX=Double.POSITIVE_INFINITY,minZ=Double.POSITIVE_INFINITY;
        double maxX=Double.NEGATIVE_INFINITY,maxZ=Double.NEGATIVE_INFINITY;
        for(var room:level.rooms()){
            minX=Math.min(minX,room.x0());maxX=Math.max(maxX,room.x1());
            minZ=Math.min(minZ,room.z0());maxZ=Math.max(maxZ,room.z1());
        }
        if(scene!=null)for(var space:scene.spaces()){
            if(!space.accessible())continue;
            minX=Math.min(minX,space.x0());maxX=Math.max(maxX,space.x1());
            minZ=Math.min(minZ,space.z0());maxZ=Math.max(maxZ,space.z1());
        }
        return new HorizontalBounds((int)Math.floor(minX),(int)Math.ceil(maxX),
                                    (int)Math.floor(minZ),(int)Math.ceil(maxZ));
    }
    int networkMinX(){return Math.min(0,horizontalBounds.minX()-POSITION_EDGE_MARGIN);}
    int networkMinZ(){return Math.min(0,horizontalBounds.minZ()-POSITION_EDGE_MARGIN);}
    public int width(){return horizontalBounds.maxX()+POSITION_EDGE_MARGIN;}
    public int height(){return horizontalBounds.maxZ()+POSITION_EDGE_MARGIN;}
    public int cellWidth(){return 8;}
    public int cellHeight(){return 6;}
    public double ceilingHeight(){return level.room(0).height();}
    public int roomCount(){return ROOM_COUNT;}
    public int interiorRoomCount(){return INDOOR_ROOMS;}
    public boolean outside(int room){return room>=0&&room<15&&level.room(room).outside();}
    public double floorY(int room){checkRoom(room);return level.floorY(room);}
    public Vec spawn(int room){checkRoom(room);return level.room(room).spawn();}
    public double centerX(int room){return spawn(room).x();}
    public double centerZ(int room){return spawn(room).z();}
    public String roomName(int room){return room<0||room>=15?"OUTSIDE":level.room(room).name();}
    public String roomName(double x,double z){return roomName(roomAt(x,z));}
    /** Stable architectural child-room identity at a real world-space point.
     * These rooms are backed by native four-wall/door/ceiling construction and
     * retain their parent's fifteen-zone network and ghost-evidence owner. */
    public String architecturalRoomAt(double x,double y,double z){
        if(!finite(x,y,z))return null;
        if(nativeInvestigation!=null){
            var space=nativeInvestigation.spaceAt(x,y,z);
            return space==null||space.outside()?null:space.id();
        }
        for(var socket:level.sockets())if(socket.type().equals(MissionArchitecturalRoom.ROOF_TYPE)
            &&socket.id().startsWith(MissionArchitecturalRoom.ROOF_STEM)){
            String[] shape=socket.style().split(":",-1);
            if(shape.length!=5)throw new IllegalStateException("Invalid native architectural roof socket");
            double width=Double.parseDouble(shape[0]),depth=Double.parseDouble(shape[1]),
                floor=Double.parseDouble(shape[4]);
            if(y>=floor-.04&&y<socket.y()&&
                Math.abs(x-socket.x())<width/2-MissionArchitecturalRoom.WALL_THICKNESS*.5&&
                Math.abs(z-socket.z())<depth/2-MissionArchitecturalRoom.WALL_THICKNESS*.5)
                return socket.id().substring(MissionArchitecturalRoom.ROOF_STEM.length());
        }
        return null;
    }
    /**
     * Additional sound attenuation across authored physical child-room
     * thresholds, even when both points retain the SAME gameplay-zone ID.
     * Read only source-backed wall sockets and live native door state; never
     * invent room-graph edges or transmit a new multiplayer room number.
     */
    public int architecturalSoundLoss(double sourceX,double sourceY,double sourceZ,
                                      double listenerX,double listenerY,double listenerZ){
        if(!finite(sourceX,sourceY,sourceZ,listenerX,listenerY,listenerZ))
            throw new IllegalArgumentException("Sound endpoints must be finite");
        String from=architecturalRoomAt(sourceX,sourceY,sourceZ);
        String to=architecturalRoomAt(listenerX,listenerY,listenerZ);
        if(Objects.equals(from,to))return 0;
        if(nativeInvestigation!=null)return clearLineOfSight(
            sourceX,sourceY+1.1,sourceZ,listenerX,listenerY+1.1,listenerZ)?1:3;
        return (from==null?0:architecturalThresholdLoss(from))
            +(to==null?0:architecturalThresholdLoss(to));
    }
    private int architecturalThresholdLoss(String id){
        String prefix=MissionStructuralWall.NODE_PREFIX+MissionArchitecturalRoom.WALL_STEM+id+"-";
        int doorId=-1;
        for(var socket:level.sockets()){
            if(!socket.type().equals(MissionStructuralWall.SOCKET_TYPE))continue;
            boolean member=socket.id().equals(prefix+"N")||socket.id().equals(prefix+"E")||
                socket.id().equals(prefix+"S")||socket.id().equals(prefix+"W");
            if(!member)continue;
            String[] packet=socket.style().split(":",-1);
            if(packet.length==8){
                if(doorId>=0)throw new IllegalStateException("Child room has multiple physical doors");
                doorId=Integer.parseInt(packet[7]);
            }
        }
        if(doorId<0)throw new IllegalStateException("Child room lost its native acoustic doorway");
        boolean portalFound=false;
        for(var p:level.portals())if(p.id()==doorId&&p.door()){
            portalFound=true;break;
        }
        if(!portalFound)throw new IllegalStateException("Child-room acoustic portal is not in the game");
        // The real leaf, collision and replicated door snapshot own this state.
        return doorOpen(doorId)?1:3;
    }
    public int roomAt(double x,double y,double z){
        if(!finite(x,y,z))return -1;
        if(nativeSite!=null){var local=van.local(x,z);if(Math.abs(local.x())<VanStaging.INTERIOR_HALF_WIDTH&&local.z()>=VanStaging.FRONT&&local.z()<VanStaging.REAR&&y>=van.floorY()-.22&&y<van.placement().y()+VanStaging.ROOF_Y)return 14;var support=nativeSite.support(x,z,y,4);return support==null?-1:nativeOwner(x,y,z);}
        for(Stair s:level.stairs())if(s.contains(x,z,0)&&Math.abs(y-s.yAt(x,z))<.25)
            return s.t(x,z)<.5?s.a():s.b();
        Room owner=null;
        for(Room r:level.rooms())if(r.contains(x,y,z)&&(owner==null||r.y()>owner.y()+.01||Math.abs(r.y()-owner.y())<.01&&(r.x1()-r.x0())*(r.z1()-r.z0())<(owner.x1()-owner.x0())*(owner.z1()-owner.z0())))owner=r;
        if(owner!=null)return owner.id();
        for(Portal p:level.portals())if(!p.kind().equals("stair")&&Math.abs(y-p.y())<.25&&inPortal(p,x,z,0))return p.a();
        return -1;
    }
    /** Legacy ground-plane adapter; authoritative callers must supply feet Y. */
    public int roomAt(double x,double z){
        var cargo=van.local(x,z);if(Math.abs(cargo.x())<VanStaging.INTERIOR_HALF_WIDTH&&cargo.z()>=VanStaging.FRONT&&cargo.z()<VanStaging.REAR)return 14;
        if(nativeSite!=null){var support=nativeSite.support(x,z,0,4);return support==null?-1:nativeOwner(x,support.y(),z);}
        if(terrain!=null||editorTerrainWalking){int graded=roomAt(x,groundHeight(x,z,12),z);if(graded>=0)return graded;}
        int room=roomAt(x,0,z);if(room>=0)return room;
        for(Room r:level.rooms())if(r.contains(x,r.y(),z))return r.id();return -1;
    }
    int nativeOwner(double x,double y,double z){
        return nativeInvestigation==null?HollowCreekLevel.owner(x,z):nativeInvestigation.ownerAt(x,y,z);
    }
    private static void checkRoom(int room){if(room<0||room>=15)throw new IllegalArgumentException("invalid room");}
    private static boolean finite(double... values){for(double v:values)if(!Double.isFinite(v))return false;return true;}
    private boolean inPortal(Portal p,double x,double z,double radius){
        if(p.a()==p.b())return p.alongX()?Math.abs(x-p.x())<=p.width()/2-radius&&Math.abs(z-p.z())<=.20:Math.abs(z-p.z())<=p.width()/2-radius&&Math.abs(x-p.x())<=.20;
        Room a=level.room(p.a()),b=level.room(p.b());
        if(p.alongX())return Math.abs(x-p.x())<=p.width()/2-radius
            &&z>=Math.min(a.z1(),b.z1())-.20&&z<=Math.max(a.z0(),b.z0())+.20;
        return Math.abs(z-p.z())<=p.width()/2-radius
            &&x>=Math.min(a.x1(),b.x1())-.20&&x<=Math.max(a.x0(),b.x0())+.20;
    }
    public boolean doorOpen(int id){return openDoors.contains(id);}
    public boolean doorOpen(int x,int z){return level.portals().stream().anyMatch(p->(int)p.x()==x&&(int)p.z()==z&&doorOpen(p.id()));}
    public String doorSnapshot(){return openDoors.stream().sorted().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));}
    public void applyDoorSnapshot(String encoded){
        if(encoded==null||encoded.length()>4096)throw new IllegalArgumentException("invalid doors");
        Set<Integer> ids=new HashSet<>();
        if(!encoded.isEmpty())for(String token:encoded.split(",",-1)){
            if(!token.matches("[0-9]{1,6}"))throw new IllegalArgumentException("invalid door id");
            int id=Integer.parseInt(token);
            if(level.portals().stream().noneMatch(p->p.id()==id&&p.door())||!ids.add(id))throw new IllegalArgumentException("invalid door id");
        }
        long now=System.nanoTime();
        for(int id:new HashSet<>(openDoors))if(!ids.contains(id))setDoorTarget(id,false,now);
        for(int id:ids)setDoorTarget(id,true,now);
    }
    public boolean windowOpen(int id){return openWindows.contains(id);}
    public String windowSnapshot(){return openWindows.stream().sorted().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));}
    public void applyWindowSnapshot(String encoded){
        if(encoded==null||encoded.length()>4096)throw new IllegalArgumentException("invalid windows");
        Set<Integer> next=new HashSet<>();
        if(!encoded.isEmpty())for(String token:encoded.split(",",-1)){
            if(!token.matches("[0-9]{1,6}"))throw new IllegalArgumentException("invalid window id");
            int id=Integer.parseInt(token);
            if(level.portals().stream().noneMatch(p->p.id()==id&&p.kind().equals("window"))||!next.add(id))throw new IllegalArgumentException("invalid window id");
        }
        openWindows.clear();openWindows.addAll(next);
    }
    public Portal nearestWindow(double x,double y,double z){
        if(!finite(x,y,z))return null;Portal best=null;double distance=1.85;
        for(Portal p:level.portals())if(p.kind().equals("window")&&Math.abs(p.y()-y)<.65){
            double d=Math.hypot(x-p.x(),z-p.z());if(d<distance){best=p;distance=d;}
        }
        return best;
    }
    /** Exact portal selected by the centre ray; no second nearest-object search. */
    public void toggleDoor(int id){toggleDoor(id,System.nanoTime());}
    void toggleDoor(int id,long now){
        if(level.portals().stream().noneMatch(p->p.id()==id&&p.door()))throw new IllegalArgumentException("invalid door");
        setDoorTarget(id,!doorOpen(id),now);
    }
    public void toggleWindow(int id){
        if(level.portals().stream().noneMatch(p->p.id()==id&&p.kind().equals("window")))throw new IllegalArgumentException("invalid window");
        if(!openWindows.add(id))openWindows.remove(id);
    }
    public boolean toggleNearestWindow(double x,double y,double z){
        Portal p=nearestWindow(x,y,z);if(p==null)return false;
        if(!openWindows.add(p.id()))openWindows.remove(p.id());return true;
    }
    Portal nearestDoor(double x,double y,double z){
        Portal best=null;double distance=1.65;
        for(Portal p:level.portals())if(p.door()&&Math.abs(p.y()-y)<.65){
            double d=Math.hypot(x-p.x(),z-p.z());if(d<distance){best=p;distance=d;}
        }
        return best;
    }
    public boolean toggleNearestDoor(double x,double y,double z){
        Portal best=nearestDoor(x,y,z);
        if(best==null)return false;toggleDoor(best.id());return true;
    }
    public boolean toggleNearestDoor(double x,double z){int r=roomAt(x,z);return r>=0&&toggleNearestDoor(x,floorY(r),z);}
    public boolean openDoorBetweenRooms(int from,int to){
        boolean changed=false;long now=System.nanoTime();
        for(Portal p:level.portals())if(p.joins(from,to)&&p.door())changed|=setDoorTarget(p.id(),true,now);
        return changed;
    }
    public List<Integer> adjacentRooms(int room){checkRoom(room);return level.portalsFrom(room).stream().filter(p->!p.kind().equals("window")).map(p->p.a()==room?p.b():p.a()).filter(next->next!=room).distinct().toList();}
    public List<Integer> ghostExits(int room){return room==14?List.of():adjacentRooms(room).stream()
        .filter(r->r!=14&&SafeAreaBarrier.ghostSpawn(this,r)!=null).toList();}
    public int[] doorBetweenRooms(int a,int b){for(Portal p:level.portals())if(p.joins(a,b)&&p.door())return new int[]{(int)p.x(),(int)p.z()};return null;}
    public boolean doorwayAlongX(int x,int z){return level.portals().stream().anyMatch(p->(int)p.x()==x&&(int)p.z()==z&&!p.alongX());}
    public VanStaging.Position hidingSpot(int room,int density){
        if(density<0||density>100)throw new IllegalArgumentException("hiding density");
        if(!LevelClosets.available(level,room,density))return null;
        Socket s=level.socket("hide",room);return s==null?null:new VanStaging.Position(s.x(),s.z());
    }
    private static boolean onTop(Collider c,double x,double z,double radius){
        double dx=x-c.x(),dz=z-c.z(),cs=Math.cos(c.yaw()),sn=Math.sin(c.yaw());
        return Math.abs(dx*cs+dz*sn)<=c.halfX()-radius&&Math.abs(-dx*sn+dz*cs)<=c.halfZ()-radius;
    }
    private boolean colliderSupport(double x,double y,double z){
        for(Collider c:level.colliders())if(Math.abs(y-c.y()-c.height())<.02&&onTop(c,x,z,-.22))return true;
        return false;
    }
    private boolean supported(double x,double y,double z,double radius){
        if(colliderSupport(x,y,z))return true;
        Double vanY=van.supportHeight(x,z);if(vanY!=null)return Math.abs(y-vanY)<.10;
        for(Stair s:level.stairs())if(s.contains(x,z,radius)&&Math.abs(y-s.yAt(x,z))<.24)return true;
        for(Room r:level.rooms())if(Math.abs(y-surface(r,x,z))<.08&&x>=r.x0()&&x<=r.x1()&&z>=r.z0()&&z<=r.z1()&&!level.floorVoid(x,r.y(),z))return true;
        for(Portal p:level.portals())if(!p.kind().equals("stair")&&!p.kind().equals("window")&&Math.abs(y-p.y())<.06&&inPortal(p,x,z,radius))return true;
        return false;
    }
    private static boolean boxHit(double x,double y,double z,double radius,double bx,double by,double bz,double hx,double hz,double height,double yaw){
        return boxHit(x,y,z,radius,bx,by,bz,hx,hz,height,yaw,HunterPosture.STANDING_HEIGHT);
    }
    private static boolean boxHit(double x,double y,double z,double radius,double bx,double by,double bz,double hx,double hz,double height,double yaw,double bodyHeight){
        if(y+bodyHeight<=by+.02||y>=by+height-.02)return false;
        double dx=x-bx,dz=z-bz,c=Math.cos(yaw),s=Math.sin(yaw);
        return Math.abs(dx*c+dz*s)<hx+radius&&Math.abs(-dx*s+dz*c)<hz+radius;
    }
    private boolean wallOpening(Room room,boolean edgeAlongX,double normal,double tangent,double y,double radius,boolean ray,int selectedPortal,double bodyHeight){
        for(Portal p:wallPortals.get(room.id())){
            if(p.kind().equals("stair"))continue;
            if(p.alongX()!=edgeAlongX)continue;
            double plane=edgeAlongX?p.z():p.x(),mid=edgeAlongX?p.x():p.z();
            if(Math.abs(plane-normal)>.55||Math.abs(tangent-mid)>p.width()/2-radius)continue;
            if(p.kind().equals("window")){
                if(ray&&y>p.y()+1.0&&y<p.y()+2.35)return true;
            }else if(y>=p.y()-.10&&y+(ray?0:bodyHeight)<=p.y()+2.45
                    &&(!p.door()||doorOpen(p.id())||p.id()==selectedPortal))return true;
        }
        for(Stair stair:level.stairs())if((stair.a()==room.id()||stair.b()==room.id())
                &&stair.contains(edgeAlongX?tangent:normal,edgeAlongX?normal:tangent,radius)
                &&y>=stair.yAt(edgeAlongX?tangent:normal,edgeAlongX?normal:tangent)-.12
                    -(radius+LevelDefinition.WALL_HALF_THICKNESS)*Math.abs(stair.y1()-stair.y0())/Math.hypot(stair.x1()-stair.x0(),stair.z1()-stair.z0())
                &&y<=stair.yAt(edgeAlongX?tangent:normal,edgeAlongX?normal:tangent)+2.4)return true;
        return false;
    }
    /** Every indoor perimeter remains solid even when exterior support overlaps it. */
    private boolean wallBlocked(double x,double y,double z,double radius,boolean ray){return wallBlocked(x,y,z,radius,ray,-1);}
    private boolean wallBlocked(double x,double y,double z,double radius,boolean ray,int selectedPortal){return wallBlocked(x,y,z,radius,ray,selectedPortal,HunterPosture.STANDING_HEIGHT);}
    private boolean wallBlocked(double x,double y,double z,double radius,boolean ray,int selectedPortal,double bodyHeight){
        for(Room r:level.rooms()){
            if(r.outside()||y+(ray?0:bodyHeight)<=r.y()+.03||y>=r.y()+r.height())continue;
            if(r.name().toLowerCase().contains("loft")&&y>=r.y()+1.0)continue;
            if(x>=r.x0()-radius&&x<=r.x1()+radius){
                if(Math.abs(z-r.z0())<radius+LevelDefinition.WALL_HALF_THICKNESS+.005&&!wallOpening(r,true,r.z0(),x,y,radius,ray,selectedPortal,bodyHeight))return true;
                if(Math.abs(z-r.z1())<radius+LevelDefinition.WALL_HALF_THICKNESS+.005&&!wallOpening(r,true,r.z1(),x,y,radius,ray,selectedPortal,bodyHeight))return true;
            }
            if(z>=r.z0()-radius&&z<=r.z1()+radius){
                if(Math.abs(x-r.x0())<radius+LevelDefinition.WALL_HALF_THICKNESS+.005&&!wallOpening(r,false,r.x0(),z,y,radius,ray,selectedPortal,bodyHeight))return true;
                if(Math.abs(x-r.x1())<radius+LevelDefinition.WALL_HALF_THICKNESS+.005&&!wallOpening(r,false,r.x1(),z,y,radius,ray,selectedPortal,bodyHeight))return true;
            }
        }
        return false;
    }
    public boolean traversable(double x,double y,double z){return traversable(x,y,z,HunterPosture.STANDING_HEIGHT);}
    public boolean traversable(double x,double y,double z,double bodyHeight){
        return capsuleClear(x,y,z,bodyHeight,true);
    }
    /** Collision volume without requiring grounded feet, for swept jump physics. */
    public boolean airborneClear(double x,double y,double z,double bodyHeight){
        return capsuleClear(x,y,z,bodyHeight,false);
    }
    private boolean capsuleClear(double x,double y,double z,double bodyHeight,boolean grounded){
        return capsuleClear(x,y,z,bodyHeight,grounded,null);
    }
    private boolean capsuleClear(double x,double y,double z,double bodyHeight,boolean grounded,NativeInvestigationDoor excluded){
        // A fitted physical perimeter can extend beyond the nominal gameplay rooms.
        boolean physicalPerimeter=nativeInvestigation!=null &&
            (site==Site.MONASTERY || level.socket("native_perimeter",13)!=null);
        double minX=nativeInvestigation==null?0:Math.min(0,horizontalBounds.minX());
        double minZ=nativeInvestigation==null?0:Math.min(0,horizontalBounds.minZ());
        if(!grounded&&!physicalPerimeter
            &&(x<minX+.22||z<minZ+.22||x>width()-.22||z>height()-.22))return false;
        if(!finite(x,y,z,bodyHeight)||bodyHeight<.9||bodyHeight>2.0)return false;double radius=.22;
        if(worldSurface!=null&&worldSurface.bodyBlocked(new Vec(x,y,z),bodyHeight,radius))return false;
        if(envelope!=null&&envelope.physics().bodyBlocked(new Vec(x,y,z),bodyHeight,radius))return false;
        if(services!=null&&services.physics().bodyBlocked(new Vec(x,y,z),bodyHeight,radius))return false;
        if(parcelBoundary!=null&&parcelBoundary.bodyBlocked(new Vec(x,y,z),bodyHeight,radius))return false;
        if(nativeSite!=null){
            if(nativePropCollision!=null&&nativePropCollision.blocksBody(x,y,z,bodyHeight,radius))return false;
            if(nativeDoorBodyBlocked(new Vec(x,y,z),bodyHeight,radius,excluded))return false;
            Double sy=van.supportHeight(x,z);boolean blocked=van.collides(x,z,radius)&&y+bodyHeight>van.placement().y()&&y<van.placement().y()+VanStaging.ROOF_Y;
            if(sy!=null)return (!grounded||Math.abs(y-sy)<.08)&&!blocked&&!nativeSite.bodyBlocked(new Vec(x,y,z),bodyHeight,radius);
            if(WorldWater.module(level.water()).bodies().stream().anyMatch(w->y<w.y()-.01&&w.wet(x,z)))return false;
            return !blocked&&(grounded?nativeSite.traversable(new Vec(x,y,z),bodyHeight):!nativeSite.bodyBlocked(new Vec(x,y,z),bodyHeight,radius));}
        if((grounded&&!supported(x,y,z,radius))||wallBlocked(x,y,z,radius,false,-1,bodyHeight))return false;
        if(DeckSlabs.blocksBody(level,x,y,z,bodyHeight,radius))return false;
        if(grounded&&!colliderSupport(x,y,z))for(double[] d:new double[][]{{-radius,0},{radius,0},{0,-radius},{0,radius}})
            if(!supported(x+d[0],y,z+d[1],0)&&!(terrain!=null&&terrain.playable(x+d[0],z+d[1])&&!terrain.indoors(x+d[0],z+d[1])&&Math.abs(y-terrain.height(x+d[0],z+d[1]))<.20))return false;
        for(Portal p:level.portals())if(p.door()&&!doorOpen(p.id())&&boxHit(x,y,z,radius,p.x(),p.y(),p.z(),p.alongX()?p.width()/2:.10,p.alongX()?.10:p.width()/2,2.4,0,bodyHeight))return false;
        for(Collider p:level.colliders())if(boxHit(x,y,z,radius,p.x(),p.y(),p.z(),p.halfX(),p.halfZ(),p.height(),p.yaw(),bodyHeight)&&!DeckSlabs.landingContact(level,p,x,y,z))return false;
        for(Collider p:closetColliders)if(boxHit(x,y,z,radius,p.x(),p.y(),p.z(),p.halfX(),p.halfZ(),p.height(),p.yaw(),bodyHeight))return false;
        for(Guard g:guards)if(boxHit(x,y,z,radius,(g.x0()+g.x1())/2,g.y(),(g.z0()+g.z1())/2,
            Math.max(.035,Math.abs(g.x1()-g.x0())/2),Math.max(.035,Math.abs(g.z1()-g.z0())/2),1.0,0,bodyHeight))return false;
        if(Math.abs(y-level.dock().y())<1.5&&(van.collides(x,z,radius)||VanArrivalStreet.collision(van,x,z,radius)))return false;
        // A higher deck is a solid ceiling unless its authored stair opening removes it.
        for(Room r:level.rooms())if(r.y()>y+.12&&r.y()<y+bodyHeight+.04&&x>r.x0()-radius&&x<r.x1()+radius&&z>r.z0()-radius&&z<r.z1()+radius&&!level.floorVoid(x,r.y(),z))return false;
        for(Room r:level.rooms())if(!r.outside()&&x>r.x0()&&x<r.x1()&&z>r.z0()&&z<r.z1()&&y>=r.y()-.05&&r.y()+r.height()>y+.12&&y+bodyHeight>r.y()+r.height()-.03&&!level.floorVoid(x,r.y()+r.height(),z))return false;
        return true;
    }
    public boolean traversable(double x,double z){if(nativeSite!=null){double y=groundHeight(x,z,roomAt(x,z));return traversable(x,y,z);}Double deck=van.supportHeight(x,z);int r=roomAt(x,z);return r>=0&&traversable(x,deck==null?surface(level.room(r),x,z):deck,z);}
    private double surface(Room r,double x,double z){
        if(envelope!=null&&r.outside()&&r.id()!=14){var s=envelope.physics().support(x,z,r.y(),1);if(s!=null)return s.y();}
        if(editorTerrainWalking&&r.outside()&&r.id()!=14){var s=worldSurface.support(x,z,r.y(),1);return s==null?Double.NaN:s.y();}
        return terrain!=null&&r.outside()&&r.id()!=14?terrain.height(x,z):r.y();
    }
    /** Physical support for entities: preserve a room's lower storey underneath an overlapping loft. */
    public double groundHeight(double x,double z,int roomHint){
        if(nativeSite!=null){
            Double deck=van.supportHeight(x,z);
            if(deck!=null)return deck;
            double datum=roomHint>=0&&roomHint<ROOM_COUNT?level.floorY(roomHint):0;
            // Native support picks the highest triangle in its band. Start at
            // the room datum so an overlapping upper floor cannot steal it.
            var support=nativeSite.support(x,z,datum,.251);
            if(support==null)support=nativeSite.support(x,z,datum,4);
            return support==null?Double.NaN:support.y();
        }
        // Stair surfaces must win over the nominal room floor even on ordinary
        // (non-terrain) maps. The former early return flattened every stair
        // query to its room's ground plane, including cellar approaches.
        Double vanY=van.supportHeight(x,z);if(vanY!=null)return vanY;
        for(var stair:level.stairs())if((stair.a()==roomHint||stair.b()==roomHint)&&stair.contains(x,z,0))return stair.yAt(x,z);
        if(roomHint>=0&&roomHint<12){var r=level.room(roomHint);if(x>=r.x0()&&x<=r.x1()&&z>=r.z0()&&z<=r.z1()){
            for(var s:level.stairs())if((s.a()==roomHint||s.b()==roomHint)&&s.contains(x,z,0))return s.yAt(x,z);
            return r.y();
        }}
        Room lowest=null;for(var r:level.rooms())if(!r.outside()&&x>=r.x0()&&x<=r.x1()&&z>=r.z0()&&z<=r.z1()&&(lowest==null||r.y()<lowest.y()))lowest=r;
        if(lowest!=null)return lowest.y();
        if(envelope!=null){var s=envelope.physics().support(x,z,0,1);if(s!=null)return s.y();}
        if(editorTerrainWalking){var s=worldSurface.support(x,z,0,1);return s==null?Double.NaN:s.y();}
        return terrain!=null?terrain.height(x,z):roomHint>=0&&roomHint<15?level.room(roomHint).y():0;
    }
    /** Position-relative support shared by movement and ground recovery. A
     * nominal stair above valid feet must not become a recovery teleport. */
    Double supportNear(double x,double z,double previousY){
        Double vanY=van.supportHeight(x,z);if(vanY!=null)return Math.abs(vanY-previousY)<.251?vanY:null;
        if(nativeSite!=null){var s=nativeSite.support(x,z,previousY,.251);return s==null?null:s.y();}
        Double best=null;double delta=.251;
        for(Stair s:level.stairs())if(s.contains(x,z,.22)){double sy=s.yAt(x,z),d=Math.abs(sy-previousY);if(d<delta){best=sy;delta=d;}}
        // A ramp owns its deck opening; prefer it over the overlapping lower room.
        if(best!=null)return best;
        // The rebuilt House also has genuine authored *shallow* ramps at both
        // sides of the raised front porch. Their HCS2 top triangles are actual
        // walking support, not decorative mesh or a collision exemption.
        // Resolve them before the overlapping flat indoor room floor: choosing
        // floor y=0 beneath the 4cm vestibule slope makes its next collision
        // step fail and strands every hire just inside the entrance at z19.8.
        // Limit support to the same 25cm contiguous physical step budget.
        if(envelope!=null){
            var deck=envelope.physics().support(x,z,previousY,delta);
            if(deck!=null)return deck.y();
        }
        for(Room r:level.rooms())if(x>=r.x0()&&x<=r.x1()&&z>=r.z0()&&z<=r.z1()&&!level.floorVoid(x,r.y(),z)){double sy=surface(r,x,z),d=Math.abs(sy-previousY);if(d<delta){best=sy;delta=d;}}
        for(Portal p:level.portals())if(!p.kind().equals("stair")&&!p.kind().equals("window")&&inPortal(p,x,z,.22)){double d=Math.abs(p.y()-previousY);if(d<delta){best=p.y();delta=d;}}
        for(Collider c:level.colliders()){
            double top=c.y()+c.height(),d=Math.abs(top-previousY);
            if(d<delta&&onTop(c,x,z,-.22)){best=top;delta=d;}
        }
        return best;
    }
    double jumpLanding(double x,double z,double fromY,double toY){
        Double floor=supportNear(x,z,(fromY+toY)/2);
        return floor!=null&&floor<=fromY+.0001&&floor>=toY-.0001
            &&traversable(x,floor,z,HunterPosture.CROUCH_HEIGHT)?floor:Double.NaN;
    }
    DefaultPlayerMotion.Collision playerJumpCollision(){
        return new DefaultPlayerMotion.Collision(){
            public boolean clear(double x,double y,double z,double height){return airborneClear(x,y,z,height);}
            public double landing(double x,double z,double from,double to){return jumpLanding(x,z,from,to);}
            public boolean allowLateralDescent(double x,double y,double z,double height){
                return receptionHandleBlocksDescent(x,y,z,height);
            }
        };
    }
    private boolean receptionHandleBlocksDescent(double x,double y,double z,double height){
        if(site!=Site.PINES||nativeInvestigation==null||height!=HunterPosture.CROUCH_HEIGHT
            ||roomAt(x,y,z)!=13||doorOpen(1401))return false;
        var feet=new Vec(x,y,z);
        for(var door:nativeInvestigation.doors()){
            if(door.spec().portal().id()==1401&&door.closedHandleOnlyBlocks(feet,height,.22)){
                // Excluding the leaf here identifies the obstruction. Motion still sweeps the full leaf.
                return PinesNativeLevel.isTownRoad(nativeInvestigation)&&capsuleClear(x,y,z,height,false,door);
            }
        }
        return false;
    }
    /** Swept horizontal input; elevation comes solely from contiguous authored support. */
    public Vec resolveMove(Vec from,double x,double z){return resolveMove(from,x,z,HunterPosture.STANDING_HEIGHT);}
    public Vec resolveMove(Vec from,double x,double z,double bodyHeight){
        if(from==null||!finite(from.x(),from.y(),from.z(),x,z))return null;
        double distance=Math.hypot(x-from.x(),z-from.z());if(distance>2)return null;
        int steps=Math.max(1,(int)Math.ceil(distance/.055));Vec at=from;
        for(int i=1;i<=steps;i++){
            double nx=from.x()+(x-from.x())*i/steps,nz=from.z()+(z-from.z())*i/steps;
            Double y=supportNear(nx,nz,at.y());if(y==null||!traversable(nx,y,nz,bodyHeight))return null;at=new Vec(nx,y,nz);
        }
        return at;
    }
    /** Small-body sweep, including its radius, ceiling and furnishing contact. */
    public boolean clearObjectPath(double ax,double ay,double az,double bx,double by,double bz,double radius,double half){
        if(!finite(ax,ay,az,bx,by,bz,radius,half)||radius<0||radius>.3||half<0||half>.4)return false;
        if(worldSurface!=null||envelope!=null||services!=null||parcelBoundary!=null){
            for(double[] d:new double[][]{{0,0,0},{radius,0,0},{-radius,0,0},{0,half,0},{0,-half,0},{0,0,radius},{0,0,-radius}}){
                var from=new Vec(ax+d[0],ay+d[1],az+d[2]);
                var to=new Vec(bx+d[0],by+d[1],bz+d[2]);
                if(worldSurface!=null&&!worldSurface.clearSight(from,to)
                    ||envelope!=null&&!envelope.physics().clearSight(from,to)
                    ||services!=null&&!services.physics().clearSight(from,to)
                    ||parcelBoundary!=null&&!parcelBoundary.clearSight(from,to))return false;
            }
        }
        if(nativeSite!=null){
            if(nativePropCollision!=null&&nativePropCollision.blocksPath(ax,ay,az,bx,by,bz,radius,half))return false;
            for(double[] d:new double[][]{{0,0,0},{radius,0,0},{-radius,0,0},{0,half,0},{0,-half,0},{0,0,radius},{0,0,-radius}}){
                var from=new Vec(ax+d[0],ay+d[1],az+d[2]);
                var to=new Vec(bx+d[0],by+d[1],bz+d[2]);
                if(!nativeSite.clearEquipmentSegment(from,to)||!nativeDoorSightClear(from,to,-1))return false;
            }
            return true;
        }
        int steps=Math.max(1,(int)Math.ceil(Math.sqrt((bx-ax)*(bx-ax)+(by-ay)*(by-ay)+(bz-az)*(bz-az))/.025));
        for(int n=1;n<=steps;n++){
            double t=n/(double)steps,x=ax+(bx-ax)*t,y=ay+(by-ay)*t,z=az+(bz-az)*t;
            if(wallBlocked(x,y+half*.5,z,radius,true))return false;
            boolean volume=false;for(Room r:level.rooms())if(r.contains(x,y,z)){volume=true;break;}
            if(!volume)for(Portal p:level.portals())if(y>=p.y()&&y<p.y()+2.4&&inPortal(p,x,z,radius))volume=true;
            if(!volume)return false;
            for(Room r:level.rooms())if(!r.outside()&&x>r.x0()&&x<r.x1()&&z>r.z0()&&z<r.z1()){
                double ceiling=r.y()+r.height();if(ay<ceiling&&y+half>ceiling&&!level.floorVoid(x,ceiling,z))return false;
            }
            for(Collider c:level.colliders())if(y+half>c.y()+.003&&y-half<c.y()+c.height()-.003
                    &&boxHit(x,y-1,z,radius,c.x(),c.y(),c.z(),c.halfX(),c.halfZ(),c.height(),c.yaw()))return false;
            for(Collider c:closetColliders)if(y+half>c.y()&&y-half<c.y()+c.height()
                    &&boxHit(x,y-1,z,radius,c.x(),c.y(),c.z(),c.halfX(),c.halfZ(),c.height(),c.yaw()))return false;
            for(Guard g:guards)if(y+half>g.y()&&y-half<g.y()+1&&boxHit(x,y-1,z,radius,(g.x0()+g.x1())/2,g.y(),(g.z0()+g.z1())/2,Math.max(.035,Math.abs(g.x1()-g.x0())/2),Math.max(.035,Math.abs(g.z1()-g.z0())/2),1,0))return false;
        }return true;
    }
    public boolean clearLineOfSight(double ax,double ay,double az,double bx,double by,double bz){return clearInteractionSight(ax,ay,az,bx,by,bz,-1);}
    /** A door face can be reached through its own conservative collision thickness.
     * All other doors, walls, storeys and furnishing still occlude the interaction ray. */
    public boolean clearInteractionSight(double ax,double ay,double az,double bx,double by,double bz,int selectedPortal){
        if(!finite(ax,ay,az,bx,by,bz))return false;
        if(worldSurface!=null&&!worldSurface.clearSight(new Vec(ax,ay,az),new Vec(bx,by,bz)))return false;
        if(envelope!=null&&!envelope.physics().clearSight(new Vec(ax,ay,az),new Vec(bx,by,bz)))return false;
        if(services!=null&&!services.physics().clearSight(new Vec(ax,ay,az),new Vec(bx,by,bz)))return false;
        if(parcelBoundary!=null&&!parcelBoundary.clearSight(new Vec(ax,ay,az),new Vec(bx,by,bz)))return false;
        if(nativeSite!=null){
            if(nativePropCollision!=null&&nativePropCollision.blocksPath(ax,ay,az,bx,by,bz,0,0))return false;
            var from=new Vec(ax,ay,az);
            var to=new Vec(bx,by,bz);
            return nativeSite.clearSight(from,to)&&nativeDoorSightClear(from,to,selectedPortal)
                &&van.clearSight(ax,ay,az,bx,by,bz);
        }
        double distance=Math.sqrt((bx-ax)*(bx-ax)+(by-ay)*(by-ay)+(bz-az)*(bz-az));if(distance>40)return false;if(distance<.01)return true;
        int steps=(int)Math.ceil(distance/.075);
        for(int i=1;i<steps;i++){
            double t=i/(double)steps,x=ax+(bx-ax)*t,y=ay+(by-ay)*t,z=az+(bz-az)*t;
            boolean inside=false;
            for(Room r:level.rooms())if(r.contains(x,y,z)){inside=true;break;}
            for(Portal p:level.portals())if(!p.kind().equals("stair")&&y>=p.y()&&y<p.y()+2.4&&inPortal(p,x,z,0)){inside=true;if(p.door()&&!doorOpen(p.id())&&p.id()!=selectedPortal)return false;}
            // The House room outline indexes gameplay. Its authored exterior
            // remains visible through actual fence gaps above the saved ground.
            if((!inside&&!parcelExteriorSight(x,y,z))||wallBlocked(x,y,z,.015,true,selectedPortal)
                ||(hasDeckSlabs&&DeckSlabs.blocksRay(level,x,y,z)))return false;
            for(Room r:level.rooms()){
                if(x<r.x0()||x>r.x1()||z<r.z0()||z>r.z1())continue;
                if((Math.abs(y-surface(r,x,z))<.06||terrain!=null&&r.outside()&&r.id()!=14&&y<terrain.height(x,z))
                    &&!level.floorVoid(x,r.y(),z))return false;
            }
            for(Collider p:level.colliders())if(y>p.y()&&y<p.y()+p.height()&&boxHit(x,y-1,z,0,p.x(),p.y(),p.z(),p.halfX(),p.halfZ(),p.height(),p.yaw()))return false;
            for(Collider p:closetColliders)if(y>p.y()&&y<p.y()+p.height()&&boxHit(x,y-1,z,0,p.x(),p.y(),p.z(),p.halfX(),p.halfZ(),p.height(),p.yaw()))return false;
        }
        return true;
    }
    private boolean parcelExteriorSight(double x,double y,double z){
        if(parcelBoundary==null||worldSurface==null)return false;
        var ground=worldSurface.support(x,z,level.dock().y(),2);
        return ground!=null&&y>ground.y()+.06;
    }
    public boolean clearLineOfSight(double ax,double az,double bx,double bz){int a=roomAt(ax,az),b=roomAt(bx,bz);return a>=0&&b>=0&&clearLineOfSight(ax,floorY(a)+1.3,az,bx,floorY(b)+1.3,bz);}
    /** Legacy map-overlay sampling; production rendering reads level surfaces directly. */
    public char tile(int x,int z){
        for(Portal p:level.portals())if(p.door()&&(int)p.x()==x&&(int)p.z()==z)return 'D';
        int room=roomAt(x+.5,0,z+.5);return room<0?'#':outside(room)?'o':'.';
    }
    public boolean solid(int x,int z){char t=tile(x,z);return t=='#'||t=='D'&&!doorOpen(x,z);}
    public boolean valid(){
        Set<Integer> seen=new HashSet<>();ArrayDeque<Integer> queue=new ArrayDeque<>();queue.add(14);
        while(!queue.isEmpty()){int r=queue.remove();if(seen.add(r))queue.addAll(adjacentRooms(r));}
        if(seen.size()!=15)return false;
        for(Room r:level.rooms())if(!traversable(r.spawn().x(),r.spawn().y(),r.spawn().z()))return false;
        return true;
    }
}
