package org.beckenburg;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.font.LineBreakMeasurer;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.io.IOException;
import java.text.AttributedString;
import java.util.*;
import java.util.List;

/** Networked hunter viewport. Render state is projected from host packets, never trusted as authority. */
public final class LanWorldPanel extends JPanel implements KeyListener, FocusListener {
    private final LanClient client;
    private final int seat;
    private HouseMap map=new HouseMap();
    private final RoomLighting lights=new RoomLighting();
    private final SceneRenderer renderer=new SceneRenderer();
    private final DebugPerformanceHud perfHud=new DebugPerformanceHud();
    private LevelOpeningCinematic opening;
    private final SceneRenderer videoRenderer=new SceneRenderer();
    private final SceneRenderer photoRenderer=new SceneRenderer();
    private final java.util.Map<Integer,LanVideoCameras.Camera> videoCameras=new HashMap<>();
    private final java.util.Map<Integer,Boolean> videoPowered=new HashMap<>();
    private final java.util.Map<String,Integer> batterySeconds=new HashMap<>();
    private final Map<Integer,SceneRenderer.RemoteBody> peers=new HashMap<>();
    // Accessed only by onEvent on the Swing event thread. Both sprite atlases
    // are immutable class resources shared by every view in this process.
    private static boolean peerSpritesRequested;

    private final Map<Integer,String> hunterVisuals=new HashMap<>();
    private CharacterVisuals.Hunter myClass=CharacterVisuals.Hunter.OBSERVER;
    private final Map<Integer,String> hunterNames=new HashMap<>();
    private final java.util.ArrayDeque<LanChat.Entry> chatHistory=new java.util.ArrayDeque<>();
    private final JTextField chatInput=hbnet.NetworkPanel.masked("",30);
    private LanChat.Channel chatChannel=LanChat.Channel.LOCAL;
    private LanChat.Channel heldVoice;
    private int chatVisibleUntil;
    private final javax.swing.Timer timer;
    private final javax.swing.Timer renderTimer;
    private final LanRealtimeInput realtimeInput;
    private final CrouchCamera crouchCamera=new CrouchCamera();
    private long lastVisualFrame=System.nanoTime();
    private final LanVisualMotion visualMotion=new LanVisualMotion();
    private String lastDoorState,lastWindowState;
    private final Set<Integer> keys=new HashSet<>();
    private String feedback="Awaiting host world snapshot";
    private int lastTurn=-1,lastPitch=Integer.MIN_VALUE,tick,visibleGhost=-1,health=100,sanity=100,evidence;
    private int crosses=2,throwWards=2,saltPouches=3;
    private int partySize=3,partyDifficulty=3,fieldCredits=400;
    private int sprintRemaining=40,sprintMax=40;
    private boolean sprinting;
    private final int[] medicine=new int[6];
    private VanTelemetry.Display meters;
    private final java.util.ArrayDeque<Integer> activityHistory=new java.util.ArrayDeque<>();
    private boolean vanDisplay,concealed,crouched;
    private final Map<Integer,Boolean> hunterPostures=new HashMap<>();
    private final Set<Integer> downedHunters=new HashSet<>();
    private final Map<Integer,Double> hunterPain=new HashMap<>();
    private double eyeOffset(){return crouchCamera.eye();}
    private int vanMapScroll;
    private final Map<Integer,VanSensorStations.Station> sensorNodes=new HashMap<>();
    private final Map<Integer,VanSiteMapScreen.Reading> sensorReadings=new HashMap<>();
    private final Map<Integer,FieldSensorDetection.Pulse> sensorAlerts=new HashMap<>();
    private int selectedCameraOwner=-1,cameraAttention=-1;
    private final ArrayDeque<Integer> pendingWatchReplies=new ArrayDeque<>();
    private boolean watchAccepted;
    private int lastVanPoll=-100000,lastMapTextureTick=-100000,lastCameraRenderTick=-100000;
    private int capturedCameraOwner=-1;
    private java.awt.image.BufferedImage capturedCameraImage;
    private final List<SceneRenderer.WorldMark> counterMarks=new ArrayList<>();
    private SceneRenderer.Apparition apparition;
    private final Map<String,SceneRenderer.Apparition> pairedGhostBodies=new HashMap<>();
    private final Map<String,Integer> pairedGhostTicks=new HashMap<>();
    private final Map<Integer,Map<String,SceneRenderer.Apparition>> cameraGhostBodies=new HashMap<>();
    private record CameraOrb(LevelDefinition.Vec center,int tick){}
    private final Map<Integer,CameraOrb> cameraOrbs=new HashMap<>();
    private final Map<String,SceneRenderer.Apparition> lensBodies=new HashMap<>();
    private final Map<String,SceneRenderer.Apparition> shutterBodies=new HashMap<>();
    private double shutterClock;
    private final Map<String,Integer> cameraGhostTicks=new HashMap<>();
    private boolean orbForm,greenGhostForm;
    private String ghostAppearance=GhostManifestationVisual.UNREVEALED;
    private final java.util.ArrayDeque<GhostHauntingFolio.Occurrence> hauntings=
        new java.util.ArrayDeque<>();
    private int apparitionWarningTick=-1;
    private int lastMotionTick=-1;
    private int threatUntilTick=-1;
    private GhostFrenzy.Phase frenzyPhase=GhostFrenzy.Phase.CALM;
    private int frenzyTicks;
    private int threatTarget=-1;
    private String threatOutcome="";
    private int threatOutcomeUntilTick=-1;
    private final MouseLook mouseLook;
    private final LanAudio audio=new LanAudio();
    private final LevelSoundscape buildingAudio=new LevelSoundscape(map);
    private final RecorderAudio recorderAudio=new RecorderAudio();
    private final AtmosphereAudio atmosphere=new AtmosphereAudio(AtmosphereAudio.Scene.FIELD);
    private MissionWeather.State currentWeather;
    private HardEvidenceQuota.Level hardEvidenceLevel=HardEvidenceQuota.Level.EASY;
    private String dailyBrief="";
    private final java.util.EnumSet<ContractRewards.Task> dailyTasks=java.util.EnumSet.noneOf(ContractRewards.Task.class);
    private final java.util.EnumSet<ContractRewards.Task> completedTasks=
        java.util.EnumSet.noneOf(ContractRewards.Task.class);
    private ContractRewards.Settlement settlement;
    private boolean ritualMusic,huntMusic;
    private String soundCaption="";
    private int soundUntilTick=-1;
    private LanCase.Tool selected=LanCase.Tool.EMF; // compatibility with legacy tests
    private final String[] equippedGear={"EMF_READER","THERMOMETER","SPIRIT_BOX","UV_LIGHT"};
    private final java.util.Map<String,EquipmentTiers.Tier> equipmentTier=new java.util.HashMap<>();
    private final java.util.Map<String,String> deviceReading=new java.util.HashMap<>();
    private int activeGearSlot;
    private int heldUseUntilTick;
    private final ToolBeltHud.Grip toolGrip=new ToolBeltHud.Grip();
    private boolean toolPlacement,placementPending;
    private String placementPendingTool;
    private void clearPlacementSelection(){
        toolPlacement=false;placementPending=false;placementPendingTool=null;
        placementRotation=0;toolGrip.release();
    }
    private int placementRotation,lastRepeatTick=-100000;
    private boolean nightVision,flashlightOn,firelightOn;
    private boolean uvLightOn;
    private final java.util.List<UvEvidenceMarks.Mark> uvSurfaceMarks=new java.util.ArrayList<>();
    private int igniterFlashUntil;
    private java.awt.image.BufferedImage pendingPhoto;
    private java.awt.image.BufferedImage lastPhoto;
    private java.nio.file.Path lastPhotoPath;
    private int lastPhotoUntil;
    private int photoExposure;
    private java.awt.image.BufferedImage liveCameraView;
    private int lastCameraPreviewTick=-100000;
    private String caseResult="";
    private final List<LanEvidenceJournal.Entry> casefile=new ArrayList<>();
    private final java.util.EnumMap<LanCase.Tool,String> lastMeasurement=
        new java.util.EnumMap<>(LanCase.Tool.class);
    private int casefileScroll;
    private boolean casefileOpen,helpVisible,interactionHeld,ledgerTabHeld;
    private String interfaceOpen="";private int mapFloor,fieldMapFloor;
    private final SiteMapViewport vanMapViewport=new SiteMapViewport(),fieldMapViewport=new SiteMapViewport();
    private java.awt.Point mapDrag;
    private final SiteCaseFiles.Reader assignmentReader=new SiteCaseFiles.Reader(),storyReader=new SiteCaseFiles.Reader();
    private final FieldJournal fieldNotes=new FieldJournal();
    private int journalPage,guideCursor,guideGhostIndex;
    private GhostIdentity.Type selectedGuess=GhostIdentity.Type.SPIRIT;

    private static void preparePeerSprites() {
        if(peerSpritesRequested)return;
        peerSpritesRequested=true;
        var worker=new Thread(()->HunterSpriteAnimation.frame("observer",0,HunterSpriteAnimation.Pose.IDLE),
                "beckenburg-peer-sprites");
        worker.setDaemon(true);
        worker.start();
    }

    public LanWorldPanel(LanClient client){
        this.client=Objects.requireNonNull(client);
        if(client.seat().equals("GHOST"))throw new IllegalArgumentException("hunter-only world view");
        seat=Integer.parseInt(client.seat().substring(1))-1;
        setFocusable(true);setFocusTraversalKeysEnabled(false);
        setBackground(Color.BLACK);setLayout(null);
        chatInput.setVisible(false);
        chatInput.setFocusTraversalKeysEnabled(false);
        chatInput.setFont(new Font(Font.MONOSPACED,Font.PLAIN,14));
        chatInput.setBackground(new Color(15,20,28));
        chatInput.setForeground(new Color(229,232,222));
        chatInput.setCaretColor(new Color(242,219,158));
        chatInput.addActionListener(e->submitChat());
        chatInput.addKeyListener(new KeyAdapter(){
            @Override public void keyPressed(KeyEvent e){
                if(e.getKeyCode()==KeyEvent.VK_E){if(interactionHeld)return;interactionHeld=true;}
                if(e.getKeyCode()==KeyEvent.VK_ESCAPE){closeChat();e.consume();}
                else if(e.getKeyCode()==KeyEvent.VK_TAB){
                    closeChat();toggleEvidenceLedger();e.consume();
                }
            }
        });
        add(chatInput);
        setPreferredSize(new Dimension(850,555));
        renderer.yaw=-Math.PI/2;renderer.pitch=-.08;
        renderer.roomLights=lights;
        renderer.lamp=false; // a real torch begins OFF until the player switches it on
        realtimeInput=new LanRealtimeInput(client,false,
            ex->{feedback="LAN movement disconnected: "+ex.getMessage();close();});
        mouseLook=new MouseLook(this,(dx,dy)->{
            MouseLook.rotate(renderer,dx,dy);refreshRealtimeInput();
        },
            this::gameplayInputEnabled);
        addKeyListener(this);addMouseListener(mouseLook);addMouseMotionListener(mouseLook);
        addMouseMotionListener(new MouseMotionAdapter(){
            @Override public void mouseMoved(MouseEvent e){perfHud.noteInput(e);}
            @Override public void mouseDragged(MouseEvent e){
                perfHud.noteInput(e);
                if(mapInterfaceOpen()&&!casefileOpen&&mapDrag!=null&&
                        (e.getModifiersEx()&MouseEvent.BUTTON1_DOWN_MASK)!=0){
                    var plot=currentMapPlot();
                    currentMapViewport().pan(plot,e.getX()-mapDrag.x,e.getY()-mapDrag.y);
                    map.sitePlan().fit(currentMapPage(),plot,currentMapViewport());
                    mapDrag=e.getPoint();e.consume();repaint();
                }
            }
        });
        addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent e){
                if(mapInterfaceOpen()&&!casefileOpen&&SwingUtilities.isLeftMouseButton(e)){
                    mapDrag=null;
                    var panel=interfaceOpen.equals("MAP")?VanSiteMapScreen.panelBounds(getWidth(),getHeight()):
                        SiteMapView.panelBounds(getWidth(),getHeight());
                    int zoom=SiteMapViewport.controlAt(panel,e.getX(),e.getY());
                    if(zoom!=SiteMapViewport.NO_CONTROL){
                        changeMapZoom(zoom,false,0,0);e.consume();repaint();return;
                    }
                    int target=interfaceOpen.equals("MAP")
                        ?VanSiteMapScreen.floorAt(getWidth(),getHeight(),map,mapFloor,e.getX(),e.getY())
                        :SiteMapView.floorAt(getWidth(),getHeight(),map,fieldMapFloor,e.getX(),e.getY(),
                            renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z);
                    if(target>=0){setMapPage(target);e.consume();repaint();return;}
                    if(currentMapPlot().contains(e.getPoint()))mapDrag=e.getPoint();
                    e.consume();return;
                }
                if(casefileOpen&&((journalPage==1&&handleJournalClick(e.getX(),e.getY(),
                        SwingUtilities.isRightMouseButton(e)))
                        ||(journalPage==2&&handleArchiveClick(e.getX(),e.getY())))){
                    e.consume();mouseLook.release();requestFocusInWindow();repaint();
                }
            }
            @Override public void mouseReleased(MouseEvent e){mapDrag=null;}
        });
        addMouseWheelListener(event->{
            if(mapInterfaceOpen()&&!casefileOpen){
                int steps=-event.getWheelRotation();
                if(steps!=0){
                    if(event.isControlDown())changeMapZoom(steps,true,event.getX(),event.getY());
                    else setMapPage(currentMapPage()+steps);
                }
                event.consume();repaint();return;
            }
            if(casefileOpen||!interfaceOpen.isEmpty()||helpVisible||opening!=null||chatInput.isVisible())return;
            if(map.clutter().held(seat)>=0){
                int id=map.clutter().held(seat);
                sendAction("turn object",()->client.clutter("ROTATE",id,renderer.pitch));
                event.consume();repaint();return;
            }
            if(toolPlacement){
                placementRotation=Math.floorMod(placementRotation+event.getWheelRotation()*15,360);
                event.consume();repaint();
            }
        });
        addMouseListener(new MouseAdapter(){
            @Override public void mousePressed(MouseEvent event){
                if(casefileOpen||!interfaceOpen.isEmpty()||helpVisible||opening!=null
                        ||chatInput.isVisible()||health<=0||!caseResult.isEmpty())return;
                if(SwingUtilities.isLeftMouseButton(event)&&map.clutter().held(seat)>=0){
                    int id=map.clutter().held(seat);
                    sendAction("throw object",()->client.clutter("THROW",id,renderer.pitch));return;
                }
                if(SwingUtilities.isLeftMouseButton(event)){
                    if(toolPlacement){placeCurrentTool();return;}
                    if(ToolBeltHud.stillCamera(equippedGear[activeGearSlot])){
                        if(ToolBeltHud.shutterAllowed(equippedGear[activeGearSlot],toolGrip.held()))
                            useMouseTool();
                        else feedback="PRESS F TO RAISE CAMERA FIRST";
                    }else{
                        toolGrip.hold();useMouseTool();
                    }
                    repaint();
                }else if(SwingUtilities.isRightMouseButton(event)
                        &&ToolBeltHud.switchable(equippedGear[activeGearSlot])){
                    sendAction("toggle tool power",client::useHeldEquipment);
                }
            }
            @Override public void mouseReleased(MouseEvent event){
                if(SwingUtilities.isLeftMouseButton(event)
                        &&!ToolBeltHud.stillCamera(equippedGear[activeGearSlot]))
                    toolGrip.release();
            }
        });
        addFocusListener(mouseLook);addFocusListener(this);
        // Equipment/ambient UI remains slow; locomotion runs independently at 50 Hz.
        timer=new javax.swing.Timer(110,e->updateHunter());
        renderTimer=new javax.swing.Timer(PresentationRate.initialDelayMillis(),e->drawVisibleWorld());
        renderTimer.setRepeats(false);
        timer.start();
    }
    @Override public void doLayout(){
        super.doLayout();
        chatInput.setBounds(14,Math.max(40,getHeight()-34),Math.min(420,Math.max(145,getWidth()-28)),26);
    }
    private void openChat(LanChat.Channel channel){
        if(health==0||!caseResult.isEmpty())return;
        chatChannel=channel;
        keys.clear();mouseLook.release();
        chatInput.setText("");
        chatInput.setVisible(true);
        chatInput.requestFocusInWindow();
        repaint();
    }
    private void closeChat(){
        chatInput.setVisible(false);
        chatInput.setText("");
        keys.clear();
        mouseLook.resume();
        repaint();
    }
    /** Tab opens the evidence ledger regardless of which in-game interface is up. */
    private void toggleEvidenceLedger(){
        releaseVoice();toolGrip.release();
        if(casefileOpen&&journalPage==1){
            casefileOpen=false;
            mouseLook.resume();
        }else{
            interfaceOpen="";
            casefileOpen=true;journalPage=1;helpVisible=false;
            keys.clear();mouseLook.release();
        }
        keys.clear();repaint();
    }
    private void submitChat(){
        String message=chatInput.getText();
        try{
            HunterEmote action=HunterEmote.fromCommand(message);
            if(action!=null)client.emote(action);
            else client.say(chatChannel,message);
            closeChat();
        }catch(IOException|IllegalArgumentException error){
            feedback="CHAT REJECTED: "+error.getMessage();
            chatInput.requestFocusInWindow();
        }
    }
    public void close(){
        releaseCameraAttention();
        if(opening!=null){opening.close();opening=null;}
        clearPlacementSelection();
        toolGrip.reset();releaseVoice();timer.stop();renderTimer.stop();realtimeInput.close();keys.clear();mouseLook.close();recorderAudio.close();audio.close();atmosphere.close();buildingAudio.close();
        perfHud.closeCapture();
        VanLiveScreens.suspendCamera();
        capturedCameraImage=null;
        pendingPhoto=null;
        liveCameraView=null;
    }
    private void beginVoice(LanChat.Channel channel){
        if(health<=0||!caseResult.isEmpty()||chatInput.isVisible())return;
        LanVoiceClientAudio voice=client.voice();
        if(voice==null){feedback="VOICE LINK NOT YET READY";return;}
        if(voice.muted()){feedback="VOICE MUTED — K > VOICE SETTINGS";return;}
        heldVoice=channel;
        voice.setPushToTalk(channel);
        feedback="MIC ON / "+channel+" — RELEASE V/C TO STOP";
    }
    private void releaseVoice(){
        heldVoice=null;
        LanVoiceClientAudio voice=client.voice();
        if(voice!=null)voice.setPushToTalk(null);
    }
    /** Publish neutral movement before any blocking modal dialog can stall the EDT. */
    private void suspendForDialog(){
        keys.clear();releaseVoice();toolGrip.release();mouseLook.release();
        visualMotion.suspend();
        refreshRealtimeInput();
    }
    private void voiceSettings(){
        LanVoiceClientAudio voice=client.voice();
        if(voice==null){feedback="VOICE LINK UNAVAILABLE";return;}
        suspendForDialog();
        JCheckBox mute=new JCheckBox("Mute microphone",voice.muted());
        var devices=LanVoiceClientAudio.microphones();
        JComboBox<String> input=new JComboBox<>();
        input.addItem("System default");
        int selectedDevice=0;
        for(int i=0;i<devices.size();i++){
            var device=devices.get(i);
            input.addItem(device.getName()+" / "+device.getDescription());
            if(device.equals(voice.selectedMicrophone()))selectedDevice=i+1;
        }
        input.setSelectedIndex(selectedDevice);
        JSlider volume=new JSlider(0,100,voice.playbackVolume());
        volume.setMajorTickSpacing(25);volume.setPaintTicks(true);
        JPanel panel=new JPanel(new GridLayout(0,1,4,4));
        panel.add(new JLabel("V local / C radio — hold to speak"));
        panel.add(mute);
        panel.add(new JLabel("Microphone"));
        panel.add(input);
        panel.add(new JLabel("Incoming voice volume"));panel.add(volume);
        int answer=GameDialogs.showConfirmDialog(this,panel,"VOICE / LOCAL LAN",
            GameDialogs.OK_CANCEL_OPTION,GameDialogs.PLAIN_MESSAGE);
        if(answer==GameDialogs.OK_OPTION){
            voice.setMuted(mute.isSelected());
            voice.selectMicrophone(input.getSelectedIndex()==0?null:
                devices.get(input.getSelectedIndex()-1));
            voice.setPlaybackVolume(volume.getValue());
        }
        requestFocusInWindow();
    }
    private NetworkEquipmentPanel rackCatalog;
    private boolean campaignInventory;
    public void setCampaignInventory(boolean campaign){campaignInventory=campaign;}
    public void onEvent(String frame){
        if(rackCatalog!=null)rackCatalog.receive(frame);
        if(!SwingUtilities.isEventDispatchThread())throw new IllegalStateException("network view must update on EDT");
        try{
            List<String> p=LanProtocol.parts(frame);
            if(p.size()>=3&&p.get(0).equals("ACCEPT")&&p.get(1).equals("WATCH")){
                int acknowledged=switch(p.get(2)){
                    case "NONE" -> -1;
                    case "LENS" -> -2;
                    case "CAMERA" -> LanProtocol.integer(p.get(3),0,5);
                    default -> throw new IllegalArgumentException("invalid watch acknowledgment");
                };
                // TCP delivers old feed frames before the reply to the new selection.
                if(Objects.equals(pendingWatchReplies.peekFirst(),acknowledged)){
                    pendingWatchReplies.removeFirst();
                    watchAccepted=pendingWatchReplies.isEmpty()&&cameraAttention==acknowledged;
                }
                return;
            }
            if((frame.equals("REJECT|camera offline")||frame.equals("REJECT|camera view unavailable")
                    ||frame.equals("REJECT|hunter camera view unavailable"))&&!pendingWatchReplies.isEmpty()){
                pendingWatchReplies.removeFirst();
                watchAccepted=false;
            }
            boolean remoteDots=p.size()==8&&p.get(0).equals("DOTS")&&p.get(1).equals("ILLUMINATE");
            boolean remoteLaser=p.size()==9&&p.get(0).equals("LASER")&&p.get(1).equals("HIT");
            if(remoteDots||remoteLaser){
                var feed=selectedVanCamera();
                if(feed==null||!watchingCamera(feed.owner())||feed.owner()!=LanProtocol.integer(p.get(p.size()-1),0,5))return;
                p=p.subList(0,p.size()-1);
            }
            if(p.size()==3&&p.get(0).equals("SITE")){
                var incoming=HouseMap.forNetworkRevision(HouseMap.Site.valueOf(p.get(1)),p.get(2));
                clearPlacementSelection();
                downedHunters.clear();hunterPain.clear();applyHunterReactions();
                map=incoming;mapFloor=Math.max(0,map.sitePlan().vanPage());fieldMapFloor=mapFloor;lights.setSourceRunning(true);
                vanMapViewport.reset();fieldMapViewport.reset();mapDrag=null;
                map.configureHiding(renderer.hidingDensity);
                crouched=false;crouchCamera.reset(false);lastVisualFrame=System.nanoTime();visualMotion.reset();
                lastDoorState=lastWindowState=null;
                renderer.eyeHeight=map.floorY(HouseMap.EXTRACTION_ROOM)+crouchCamera.eye();
                rackSnapshot.reset();
                buildingAudio.setMap(map);audio.clearFixtures();
                peers.clear();videoCameras.clear();renderer.videoCameras.clear();renderer.dotsPositions.clear();renderer.droppedGear.clear();apparition=null;
                pairedGhostBodies.clear();pairedGhostTicks.clear();
                cameraOrbs.clear();cameraGhostBodies.clear();cameraGhostTicks.clear();lensBodies.clear();shutterBodies.clear();hauntings.clear();
                ghostAppearance=GhostManifestationVisual.UNREVEALED;
                renderer.setAdditionalGhostBodies(List.of());
                videoRenderer.setAdditionalGhostBodies(List.of());
                renderer.x=map.van().placement().x();
                renderer.z=map.van().placement().z();
                if(opening!=null)opening.close();
                opening=new LevelOpeningCinematic(map,renderer,getWidth(),getHeight());
                // A new site's intro interrupts the previous movement epoch;
                // stop the 50 Hz input pump before the next 110 ms UI tick.
                visualMotion.suspend();
                refreshRealtimeInput();
                feedback="INVESTIGATION: "+map.site();
            }else if(p.get(0).equals("HAUNT")){
                GhostHauntingFolio.Occurrence event=GhostHauntingFolio.decode(frame);
                hauntings.addLast(event);
                while(hauntings.size()>8)hauntings.removeFirst();
            }else if(rackSnapshot.accept(p)){
                // Atomic host-owned remaining stock, shared by all hunter views.
            }else if(p.size()==5&&p.get(0).equals("DEVICE_SOUND")){
                var device=map.fixtures().state(LanProtocol.integer(p.get(1),1,100));var cue=new LanSound.CueEvent(device.kind().cue(),LanProtocol.integer(p.get(2),-100,100),LanProtocol.integer(p.get(3),0,100),LanProtocol.integer(p.get(4),0,99999999));audio.playFixture(device,cue);
                soundCaption=device.kind().name().replace('_',' ')+" / "+(cue.pan()< -25?"LEFT":cue.pan()>25?"RIGHT":"AHEAD");soundUntilTick=cue.tick()+8;
            }else if(p.size()==6&&p.get(0).equals("FIXTURE")){
                map.fixtures().accept(p);audio.fixtureState(map.fixtures().state(LanProtocol.integer(p.get(1),1,100)));
            }else if(p.size()==2&&p.get(0).equals("CLUTTER")){
                map.clutter().acceptOne(p.get(1));
            }else if(p.get(0).equals("CHAT")){
                LanChat.Entry line=LanChat.Entry.decode(frame);
                chatHistory.addLast(line);
                if(chatHistory.size()>28)chatHistory.removeFirst();
                chatVisibleUntil=tick+75;
            }else if(p.size()==4&&p.get(0).equals("EMOTE")){
                // Hunter-only local feedback; ghost gets just its sound ripple.
                int who=LanProtocol.integer(p.get(1),0,5);
                HunterEmote action=HunterEmote.valueOf(p.get(2));
                int at=LanProtocol.integer(p.get(3),0,99999999);
                chatHistory.addLast(new LanChat.Entry(LanChat.Channel.LOCAL,
                    who,at,"* "+action.verb()));
                if(chatHistory.size()>28)chatHistory.removeFirst();
                chatVisibleUntil=tick+75;
            }else if(p.size()==2&&p.get(0).equals("EVIDENCELEVEL")){
                hardEvidenceLevel=HardEvidenceQuota.Level.valueOf(p.get(1));
            }else if(p.size()==3&&p.get(0).equals("OBJECTIVES")){
                java.time.LocalDate.parse(p.get(1));
                dailyTasks.clear();StringBuilder text=new StringBuilder("DAILY: ");
                for(String raw:p.get(2).split(",")){
                    ContractRewards.Task task=ContractRewards.Task.valueOf(raw);dailyTasks.add(task);
                    if(text.length()>7)text.append(" / ");
                    text.append(task.label);
                }
                dailyBrief=text.toString();
            }else if(p.size()==3&&p.get(0).equals("TASK")&&p.get(1).equals("DONE")){
                ContractRewards.Task task=ContractRewards.Task.valueOf(p.get(2));
                completedTasks.add(task);
                feedback="OBJECTIVE DONE: "+task.label;
            }else if(p.get(0).equals("PAYOUT")){
                settlement=ContractRewards.Settlement.decode(frame);
                feedback=(settlement.victory()?"RITUAL VICTORY":"CASE UNRESOLVED")+
                    " / PAYMENT £"+settlement.credits()+" / XP "+settlement.xp();
            }else if(p.get(0).equals("WEATHER")){
                MissionWeather.State incoming=MissionWeather.State.parse(frame);
                if(currentWeather==null||incoming.revision()>=currentWeather.revision()){
                    currentWeather=incoming;
                    atmosphere.setWeather(incoming);
                    renderer.setWeather(incoming);
                    videoRenderer.setWeather(incoming);
                    feedback="WEATHER "+incoming.caption();
                }
            }else if(p.size()==3&&p.get(0).equals("PLAYERNAME")){
                int hunter=LanProtocol.integer(p.get(1),0,5);
                String nickname=LanProtocol.cleanName(p.get(2));
                if(hunter!=seat)hunterNames.put(hunter,nickname);
            }else if(p.size()==3&&p.get(0).equals("VISUAL")){
                int who=LanProtocol.integer(p.get(1),0,5);
                String look=CharacterVisuals.hunter(p.get(2));
                hunterVisuals.put(who,look);
                if(who==seat)myClass=CharacterVisuals.Hunter.valueOf(
                    look.toUpperCase(java.util.Locale.ROOT));
                SceneRenderer.RemoteBody existing=peers.get(who);
                if(existing!=null)peers.put(who,new SceneRenderer.RemoteBody(
                    existing.x(),existing.y(),existing.z(),existing.slot(),existing.heading(),look,existing.crouched()));
            }else if(p.size()==4&&p.get(0).equals("POSTURE")){
                int who=LanProtocol.integer(p.get(1),0,5);boolean low=LanProtocol.integer(p.get(2),0,1)==1;
                hunterPostures.put(who,low);
                if(who==seat){double feet=renderer.eyeHeight-eyeOffset();crouched=low;renderer.eyeHeight=feet+eyeOffset();}
                else{var prior=peers.get(who);if(prior!=null)peers.put(who,new SceneRenderer.RemoteBody(prior.x(),prior.y(),prior.z(),prior.slot(),prior.heading(),prior.appearance(),low));}
            }else if(p.size()==7&&p.get(0).equals("BODY")){
                int who=LanProtocol.integer(p.get(1),0,5);
                double x=LanProtocol.worldX(map,p.get(2));
                double y=LanProtocol.integer(p.get(3),-50000,50000)/1000.0;
                double z=LanProtocol.worldZ(map,p.get(4));
                int heading=LanProtocol.integer(p.get(5),0,359);
                tick=LanProtocol.integer(p.get(6),0,99999999);
                if(who==seat){
                    visualMotion.accept(new LanVisualMotion.Pose(x,y,z),System.nanoTime());
                    renderer.x=x;renderer.z=z;renderer.eyeHeight=y+eyeOffset();
                    feedback="HOST SYNC ACTIVE — movement and doors server controlled";
                }
                else {
                    if(peers.isEmpty())preparePeerSprites();
                    peers.put(who,new SceneRenderer.RemoteBody(x,y,z,who,heading,
                        hunterVisuals.getOrDefault(who,"observer"),hunterPostures.getOrDefault(who,false)));
                }
            }else if(p.size()==3&&p.get(0).equals("PEER")&&p.get(1).equals("LEFT")){
                int gone=LanProtocol.integer(p.get(2),0,5);
                downedHunters.remove(gone);hunterPain.remove(gone);applyHunterReactions();
                renderer.forgetHunter(gone);videoRenderer.forgetHunter(gone);photoRenderer.forgetHunter(gone);
                if(gone!=seat){peers.remove(gone);hunterNames.remove(gone);hunterVisuals.remove(gone);}
                feedback="INVESTIGATOR "+(gone+1)+" DISCONNECTED - CASE CONTINUES";
            }else if((p.size()==2||p.size()==3||p.size()==4)&&p.get(0).equals("FORM")){
                if(!p.get(1).equals("ORBS")&&!p.get(1).equals("FIGURE")
                        ||p.size()==3&&!p.get(2).equals("GREEN")
                        ||p.size()==4&&(!p.get(1).equals("FIGURE")
                            ||(!p.get(2).equals("GREEN")&&!p.get(2).equals("BASE"))))
                    throw new IllegalArgumentException("invalid ghost form");
                orbForm=p.get(1).equals("ORBS");
                greenGhostForm=p.size()==3||p.size()==4&&p.get(2).equals("GREEN");
                if(p.size()==4){
                    GhostIdentity.Type visual=GhostIdentity.Type.valueOf(p.get(3));
                    if(visual.ancient()!=greenGhostForm)
                        throw new IllegalArgumentException("inconsistent ghost form tint");
                    ghostAppearance=visual.name().toLowerCase(java.util.Locale.ROOT);
                    if(visual.baseType()==GhostIdentity.Type.TWINS)
                        ghostAppearance=(visual.ancient()?"ancient_":"")+"twins_a";
                }else ghostAppearance=GhostManifestationVisual.UNREVEALED;
            }else if(p.get(0).equals("TWIN")){
                // A paired-body packet is per-Hunter LOS-filtered by the host;
                // it never creates an additional GhostDomain or evidence clue.
                if(p.size()!=4&&p.size()!=9&&p.size()!=11)throw new IllegalArgumentException("Bad Twin pose packet");
                String member=p.get(1);
                if(!member.equals("b"))throw new IllegalArgumentException("Unknown paired actor");
                int eventTick=LanProtocol.integer(p.get(p.size()==4?3:7),0,99999999);
                if(eventTick>=pairedGhostTicks.getOrDefault(member,-1)){
                    pairedGhostTicks.put(member,eventTick);
                    if(p.size()==4){
                        if(!p.get(2).equals("HIDDEN"))throw new IllegalArgumentException("Bad Twin clear");
                        pairedGhostBodies.remove(member);
                    }else{
                        if(!p.get(2).equals("VISIBLE"))throw new IllegalArgumentException("Bad Twin visibility");
                        double tx=LanProtocol.worldX(map,p.get(3));
                        double ty=LanProtocol.integer(p.get(4),-50000,50000)/1000.0;
                        double tz=LanProtocol.worldZ(map,p.get(5));
                        int heading=LanProtocol.integer(p.get(6),0,359);
                        String tint=p.get(8);
                        if(!tint.equals("GREEN")&&!tint.equals("BASE"))
                            throw new IllegalArgumentException("Invalid Twin tint");
                        boolean signature=apparition!=null
                            &&GhostManifestationVisual.revealsIdentity(apparition.phase());
                        String image=signature&&CharacterVisuals.isTwinActor(ghostAppearance)
                            ?(ghostAppearance.startsWith("ancient_")?"ancient_twins_b":"twins_b")
                            :GhostManifestationVisual.UNREVEALED;
                        pairedGhostBodies.put(member,new SceneRenderer.Apparition(
                            tx,ty,tz,signature?LanGhostAnimation.Phase.SIGNATURE:LanGhostAnimation.Phase.LURK,
                            heading,0,false,signature&&tint.equals("GREEN"),image));
                    }
                }
            }else if(p.get(0).equals("APPARITION")){
                if(p.size()==3 && p.get(1).equals("HIDDEN")){
                    apparition=null;
                    lastMotionTick=-1;
                    ghostAppearance=GhostManifestationVisual.UNREVEALED;
                    orbForm=false;
                    greenGhostForm=false;
                }else if((p.size()==6||p.size()==8) && p.get(1).equals("VISIBLE")){
                    double gx=LanProtocol.worldX(map,p.get(2));
                    double gy=LanProtocol.integer(p.get(3),-50000,50000)/1000.0;
                    double gz=LanProtocol.worldZ(map,p.get(4));
                    int eventTick=LanProtocol.integer(p.get(5),0,99999999);
                    if(apparition==null)apparitionWarningTick=eventTick;
                    apparition=apparition==null?
                            new SceneRenderer.Apparition(gx,gy,gz,LanGhostAnimation.Phase.LURK,0,0,
                                    orbForm,greenGhostForm,ghostAppearance)
                            :new SceneRenderer.Apparition(gx,gy,gz,apparition.phase(),
                                apparition.heading(),apparition.progress(),orbForm,greenGhostForm,ghostAppearance);
                }else throw new IllegalArgumentException("malformed apparition");
            }else if(p.get(0).equals("MOTION")){
                LanGhostAnimation.Motion motion=LanGhostAnimation.decode(frame);
                if(apparition!=null && motion.tick()>=lastMotionTick){
                    apparition=new SceneRenderer.Apparition(apparition.x(),apparition.y(),apparition.z(),
                            motion.phase(),motion.heading(),motion.progress(),orbForm,greenGhostForm,ghostAppearance);
                    lastMotionTick=motion.tick();
                }
            }else if(p.size()==3&&p.get(0).equals("INTERACTED")&&p.get(1).equals("INTERFACE")){
                if(p.get(2).equals("COMPUTER")){casefileOpen=true;journalPage=0;}else {interfaceOpen=p.get(2);assignmentReader.reset();storyReader.reset();}
                keys.clear();mouseLook.release();visualMotion.suspend();refreshRealtimeInput();
                feedback="Opened "+p.get(2).toLowerCase(java.util.Locale.ROOT);
            }else if(p.size()==2&&p.get(0).equals("SOURCE")){
                lights.setSourceRunning(LanProtocol.integer(p.get(1),0,1)==1);map.fixtures().power(lights.supplied());feedback=lights.sourceRunning()?"Generator running":"Generator stopped";
            }else if(p.size()==3&&p.get(0).equals("LIGHTS")){
                lights.acceptSnapshot(p.get(1));
                lights.setBreaker(LanProtocol.integer(p.get(2),0,1)==1);
            }else if(p.size()==5&&p.get(0).equals("LIGHTFX")){
                lights.pulseUntil(LanProtocol.integer(p.get(1),0,HouseMap.INDOOR_ROOMS-1),
                    RoomLighting.Interference.valueOf(p.get(2)),
                    LanProtocol.integer(p.get(3),0,99999999),
                    LanProtocol.integer(p.get(4),0,99999999));
            }else if(p.size()==2&&p.get(0).equals("DOORS")){
                if(!p.get(1).equals(lastDoorState)){
                    map.applyDoorSnapshot(p.get(1));
                    lastDoorState=p.get(1);
                    visualMotion.invalidateCollision();
                }
            }else if(p.size()==7&&p.get(0).equals("STATE")){
                visibleGhost=LanProtocol.integer(p.get(3),-1,HouseMap.ROOM_COUNT-1);
            }else if(p.size()==8&&p.get(0).equals("PROGRESS")){
                health=LanProtocol.integer(p.get(1),0,200);
                evidence=LanProtocol.integer(p.get(4),0,3);
                sanity=100-LanProtocol.integer(p.get(2),0,100);
                if(health==0){
                    keys.clear();visualMotion.suspend();refreshRealtimeInput();
                    feedback="INCAPACITATED - YOU CAN OBSERVE BUT NOT ACT";
                }
            }else if(p.size()==4&&p.get(0).equals("HUNTER")&&p.get(1).equals("HIT")){
                int who=LanProtocol.integer(p.get(2),0,5);
                hunterPain.put(who,LanProtocol.integer(p.get(3),0,99999999)*.1);applyHunterReactions();
            }else if(p.size()==3&&p.get(0).equals("HUNTER")&&p.get(1).equals("DOWN")){
                int down=LanProtocol.integer(p.get(2),0,5);
                if(!downedHunters.add(down))return;
                hunterPain.remove(down);applyHunterReactions();
                if(down==seat){
                    // DOWN is host-confirmed; do not let a delayed PROGRESS
                    // snapshot keep movement enabled during incapacitation.
                    health=0;
                    keys.clear();visualMotion.suspend();refreshRealtimeInput();
                    feedback="INCAPACITATED - YOU CAN OBSERVE BUT NOT ACT";
                }else feedback="INVESTIGATOR "+(down+1)+" IS DOWN";
            }else if(p.get(0).equals("IDENTIFIED")&&p.size()==3){
                feedback="TEAM HYPOTHESIS: "+p.get(1)+" / "+p.get(2);
            }else if(p.get(0).equals("SITES")&&p.size()==4){
                feedback="Ritual sites: Banish="+map.roomName(LanProtocol.integer(p.get(1),0,14))+" / Cleanse="+map.roomName(LanProtocol.integer(p.get(2),0,14))+" / Absolve="+map.roomName(LanProtocol.integer(p.get(3),0,14));
            }else if(p.get(0).equals("COUNTER")){
                if(p.size()==2&&p.get(1).equals("RESET"))counterMarks.clear();
                else if(p.size()==7){
                    LanProtocol.integer(p.get(1),1,10000000);
                    HunterCounters.Kind kind=HunterCounters.Kind.valueOf(p.get(2));
                    double xx=LanProtocol.worldX(map,p.get(3));
                    double zz=LanProtocol.worldZ(map,p.get(4));
                    double yy=LanProtocol.integer(p.get(5),-50000,50000)/1000.0;
                    LanProtocol.integer(p.get(6),0,300);
                    counterMarks.add(new SceneRenderer.WorldMark(xx,zz,yy,kind));
                }else throw new IllegalArgumentException("bad counter snapshot");
            }else if(p.size()==2&&p.get(0).equals("HIDECONFIG")){
                renderer.hidingDensity=LanProtocol.integer(p.get(1),0,100);
                map.configureHiding(renderer.hidingDensity);
            }else if(p.size()==2&&p.get(0).equals("HIDING")){
                concealed=LanProtocol.integer(p.get(1),0,1)==1;
                feedback=concealed?"HIDDEN: do not move or you will become exposed":"LEFT HIDING PLACE";
            }else if(p.size()==3&&p.get(0).equals("PARTY")){
                partySize=LanProtocol.integer(p.get(1),1,6);
                partyDifficulty=LanProtocol.integer(p.get(2),1,30);
            }else if(p.get(0).equals("VANMETERS")){
                VanTelemetry.Display next=VanTelemetry.Display.decode(frame);
                if(meters==null||meters.tick()!=next.tick()){
                    activityHistory.addLast(next.activity());
                    if(activityHistory.size()>32)activityHistory.removeFirst();
                }
                meters=next;
                GlbProps.updateVanCrt(next);
            }else if(p.size()==8&&p.get(0).equals("SUPPLY")){
                fieldCredits=LanProtocol.integer(p.get(1),0,100000);
                for(int i=0;i<6;i++)medicine[i]=LanProtocol.integer(p.get(i+2),0,4);
            }else if(p.get(0).equals("GEARDROP")){
                if(p.size()==2&&p.get(1).equals("RESET"))renderer.droppedGear.clear();
                else if(p.size()==3&&p.get(1).equals("TAKE"))
                    renderer.droppedGear.remove((long)LanProtocol.integer(p.get(2),1,LanDroppedGear.MAX_ID));
                else if(p.size()==11&&p.get(1).equals("ITEM")){
                    var item=LanDroppedGear.Drop.decode(p);renderer.droppedGear.put(item.id(),item);
                }else throw new IllegalArgumentException("invalid physical gear packet");
            }else if(p.size()==7&&p.get(0).equals("GEARSTATE")){
                fieldCredits=LanProtocol.integer(p.get(1),0,100000);
                activeGearSlot=LanProtocol.integer(p.get(2),0,FieldEquipment.SLOTS-1);
                for(int i=0;i<FieldEquipment.SLOTS;i++){
                    String[] parts=p.get(i+3).split(":",-1);
                    if(parts.length!=2||(!FieldEquipment.functional(parts[0])
                            &&!FieldEquipment.EMPTY.equals(parts[0])))
                        throw new IllegalArgumentException("invalid owned equipment");
                    equippedGear[i]=parts[0];
                    if(FieldEquipment.EMPTY.equals(parts[0])){
                        if(!"NONE".equals(parts[1]))throw new IllegalArgumentException("invalid empty slot tier");
                    }else equipmentTier.put(parts[0],EquipmentTiers.Tier.valueOf(parts[1]));
                }
                selected=switch(equippedGear[activeGearSlot]){
                    case "THERMOMETER" -> LanCase.Tool.THERMOMETER;
                    case "SPIRIT_BOX" -> LanCase.Tool.SPIRIT_BOX;
                    default -> LanCase.Tool.EMF;
                };
                feedback=FieldEquipment.EMPTY.equals(equippedGear[activeGearSlot])
                    ?"EMPTY BELT SLOT - E TO PICK UP NEARBY GEAR"
                    :"EQUIPPED: "+equippedGear[activeGearSlot]+" / "+equipmentTier.get(equippedGear[activeGearSlot]);
            }else if(p.get(0).equals("GEAROWNED")){
                for(int i=1;i<p.size();i++){
                    String[] parts=p.get(i).split(":",-1);
                    if(parts.length!=2||!FieldEquipment.functional(parts[0]))
                        throw new IllegalArgumentException("invalid gear inventory");
                    equipmentTier.put(parts[0],EquipmentTiers.Tier.valueOf(parts[1]));
                }
            }else if(p.size()==4&&p.get(0).equals("COUNTERAMMO")){
                crosses=LanProtocol.integer(p.get(1),0,2);
                throwWards=LanProtocol.integer(p.get(2),0,2);
                saltPouches=LanProtocol.integer(p.get(3),0,3);
            }else if(p.get(0).equals("FIELD")||p.get(0).equals("FEED")){
                feedback=p.get(0).equals("FEED")?"SANITY DRAIN: an entity is feeding nearby":frame.substring(6);
            }else if(p.size()==2&&p.get(0).equals("NOTES")&&p.get(1).equals("RESET")){
                fieldNotes.clear();
            }else if(p.get(0).equals("NOTE")){
                fieldNotes.accept(FieldJournal.Note.decode(frame));
            }else if(p.get(0).equals("CASEFILE")){
                if(p.size()==2&&p.get(1).equals("RESET")){casefile.clear();casefileScroll=0;}
                else {
                    LanEvidenceJournal.Entry entry=LanEvidenceJournal.Entry.decode(frame);
                    casefile.add(entry);
                    if(casefileScroll>0)casefileScroll++;
                    if(casefile.size()>LanEvidenceJournal.CAPACITY)casefile.remove(0);
                    casefileScroll=Math.min(casefileScroll,Math.max(0,casefile.size()-1));
                }
            }else if(p.size()==3&&p.get(0).equals("RECORDER")&&p.get(1).equals("STATE")){
                deviceReading.put("SOUND_RECORDER",p.get(2));
            }else if(p.get(0).equals("RECAUDIO")){
                var clip=recorderAudio.accept(frame);
                if(clip!=null){
                    recorderAudio.play(clip,audio);
                    try{
                        var path=RecorderAudio.save(clip,java.nio.file.Path.of(
                            System.getProperty("user.home"),"Beckenburg","Recordings"));
                        feedback="PLAY / "+clip.samples().size()+" sounds / "+path.getFileName();
                    }catch(java.io.IOException error){feedback="Recording save error: "+error.getMessage();}
                }
            }else if(p.get(0).equals("HAUNTAUDIO")){
                var stage=GhostHauntingChoreography.decodeSound(frame);
                var beat=GhostHauntingChoreography.forEvent(stage.id()).beats().get(stage.beat());
                soundCaption=beat.cue().caption()+" / "+
                    (stage.pan()< -25?"LEFT":stage.pan()>25?"RIGHT":"AHEAD");
                soundUntilTick=stage.tick()+20;
                audio.playHaunting(stage);
            }else if(p.get(0).equals("SOUND")){
                LanSound.CueEvent cue=LanSound.decode(frame);
                // Caption is an independent non-audio clue for deaf players/no sound device.
                soundCaption=cue.cue().caption()+" / "+(cue.pan()< -25?"LEFT":cue.pan()>25?"RIGHT":"AHEAD");
                soundUntilTick=cue.tick()+20;
                audio.play(cue);
            }else if(p.get(0).equals("THREAT")){
                if(p.size()==4&&p.get(1).equals("START")){
                    int ticks=LanProtocol.integer(p.get(2),1,LanTelegraphedStrike.WINDUP_TICKS);
                    threatTarget=LanProtocol.integer(p.get(3),0,5);
                    threatUntilTick=tick+ticks;
                    renderer.strikeUntilTick=threatUntilTick;
                    threatOutcome="";
                    threatOutcomeUntilTick=-1;
                }else if(p.size()==3&&(p.get(1).equals("EVADED")||p.get(1).equals("HIT"))){
                    threatTarget=LanProtocol.integer(p.get(2),0,5);
                    threatUntilTick=-1;
                    renderer.strikeUntilTick=-1;
                    threatOutcome=p.get(1).equals("HIT")?"SPECTRAL STRIKE CONNECTED":"STRIKE EVADED — KEEP MOVING";
                    threatOutcomeUntilTick=tick+20;
                    feedback=threatOutcome;
                }else throw new IllegalArgumentException("invalid threat packet");
            }else if(p.size()==3&&p.get(0).equals("RITUAL")&&p.get(1).equals("STARTED")){
                renderer.activeRite=GhostIdentity.Rite.valueOf(p.get(2));
                ritualMusic=true;atmosphere.setRitual(true);feedback="RITUAL COMMENCED";
            }else if(p.size()==2&&p.get(0).equals("RITUAL")&&(p.get(1).equals("BROKEN")||p.get(1).equals("DISPROVED"))){
                renderer.activeRite=null;
                ritualMusic=false;atmosphere.setRitual(false);feedback=p.get(1).equals("DISPROVED")?"RITE FAILED - REASSESS THE TEAM HYPOTHESIS":"RITUAL INTERRUPTED";
            }else if(p.size()==4&&p.get(0).equals("FRENZY")){
                GhostFrenzy.Phase phase=GhostFrenzy.Phase.valueOf(p.get(1));
                frenzyTicks=LanProtocol.integer(p.get(2),0,10000);
                GhostFrenzy.Cause.valueOf(p.get(3));
                if(frenzyPhase!=phase){
                    feedback=switch(phase){
                        case WARNING->"GHOST FRENZY BUILDING - FIND SHELTER";
                        case RAGING->"GHOST FRENZY ACTIVE - BREAK SIGHT";
                        case RECOVERY->"FRENZY ENDED - EXITS OPEN";
                        case CALM->"THE LOCATION HAS SETTLED";
                    };
                }
                frenzyPhase=phase;
                huntMusic=phase==GhostFrenzy.Phase.WARNING||phase==GhostFrenzy.Phase.RAGING;
                atmosphere.setHunt(huntMusic);
            }else if(frame.startsWith("RESULT|")){
                ritualMusic=false;huntMusic=false;
                renderer.activeRite=null;renderer.strikeUntilTick=-1;
                atmosphere.setRitual(false);atmosphere.setHunt(false);
                caseResult=frame.substring(7);feedback="CASE CLOSED: "+caseResult;
                releaseCameraAttention();
                clearPlacementSelection();
                keys.clear();releaseVoice();toolGrip.release();mouseLook.release();
                visualMotion.suspend();refreshRealtimeInput();
            }else if(p.size()==6&&p.get(0).equals("CAMORB")){
                int owner=LanProtocol.integer(p.get(1),0,5);
                if(!watchingCamera(owner))return;
                var center=new LevelDefinition.Vec(LanProtocol.worldX(map,p.get(2)),
                    LanProtocol.integer(p.get(3),-50000,50000)/1000d,LanProtocol.worldZ(map,p.get(4)));
                int sample=LanProtocol.integer(p.get(5),0,99999999);
                var previous=cameraOrbs.get(owner);
                if(previous==null||sample>=previous.tick())cameraOrbs.put(owner,new CameraOrb(center,sample));
            }else if(p.get(0).equals("CAMGHOST")||p.get(0).equals("LENSGHOST")||p.get(0).equals("SHUTTERGHOST")){
                boolean mounted=p.get(0).equals("CAMGHOST"),shutter=p.get(0).equals("SHUTTERGHOST");
                if(p.size()!=5&&p.size()!=11&&p.size()!=13)throw new IllegalArgumentException("bad camera manifestation");
                int owner=LanProtocol.integer(p.get(1),0,5);
                String member=p.get(2);
                if(!member.equals("a")&&!member.equals("b"))throw new IllegalArgumentException("bad apparition member");
                if(!mounted&&owner!=seat)throw new IllegalArgumentException("wrong handheld camera");
                if(p.size()==13){
                    LanProtocol.integer(p.get(11),0,HouseMap.ROOM_COUNT-1);
                    LanProtocol.integer(p.get(12),0,VanTelemetry.HUNTERS);
                }
                if(mounted&&!watchingCamera(owner)||!mounted&&!shutter&&!watchingCamera(-2)
                        ||shutter&&pendingPhoto==null)return;
                int at=LanProtocol.integer(p.get(p.size()==5?4:10),0,99999999);
                String key=p.get(0)+":"+owner+":"+member;
                Map<String,SceneRenderer.Apparition> candidates=mounted
                    ?cameraGhostBodies.computeIfAbsent(owner,id->new HashMap<>()):shutter?shutterBodies:lensBodies;
                if(at>=cameraGhostTicks.getOrDefault(key,-1)){
                    cameraGhostTicks.put(key,at);
                    if(p.size()==5){
                        if(!p.get(3).equals("HIDDEN"))throw new IllegalArgumentException("bad camera hidden");
                        candidates.remove(member);
                    }else{
                        if(!p.get(3).equals("VISIBLE"))throw new IllegalArgumentException("bad camera visible");
                        double px=LanProtocol.worldX(map,p.get(4));
                        double py=LanProtocol.integer(p.get(5),-50000,50000)/1000.0;
                        double pz=LanProtocol.worldZ(map,p.get(6));
                        int heading=LanProtocol.integer(p.get(7),0,359);
                        boolean green=switch(p.get(8)){
                            case "GREEN"->true;
                            case "BASE"->false;
                            default->throw new IllegalArgumentException("bad camera apparition tint");
                        };
                        String imageId=p.get(9);
                        boolean signature=!imageId.equals(GhostManifestationVisual.UNREVEALED);
                        if(signature){
                            if(member.equals("b")&&!CharacterVisuals.isTwinActor(imageId))
                                throw new IllegalArgumentException("second camera body isn't a Twin");
                            if(member.equals("a")&&!CharacterVisuals.isTwinActor(imageId)){
                                var type=GhostIdentity.Type.valueOf(imageId.toUpperCase(java.util.Locale.ROOT));
                                if(type.ancient()!=green)throw new IllegalArgumentException("inconsistent camera ghost");
                            }else if(imageId.startsWith("ancient_")!=green)
                                throw new IllegalArgumentException("inconsistent Twin tint");
                        }else if(green)throw new IllegalArgumentException("generic apparition tinted");
                        candidates.put(member,
                            new SceneRenderer.Apparition(px,py,pz,
                                signature?LanGhostAnimation.Phase.SIGNATURE:LanGhostAnimation.Phase.LURK,
                                heading,0,false,green,imageId));
                    }
                }
            }else if(p.get(0).equals("CAMERA")){
                // A moved, powered-off or disconnected camera invalidates its
                // previous image immediately. Only an in-VAN viewer gets a
                // standby texture; field investigators never request a frame.
                capturedCameraOwner=-1;
                capturedCameraImage=null;
                lastCameraRenderTick=-100000;
                if(vanDisplay)VanLiveScreens.camera(null,"CAMERA SIGNAL CHANGED");
                if(p.size()==2&&p.get(1).equals("RESET")){
                    videoCameras.clear();
                    videoPowered.clear();
                    cameraOrbs.clear();cameraGhostBodies.clear();cameraGhostTicks.clear();
                    renderer.videoCameras.clear();
                }else if(p.size()==3&&p.get(1).equals("CLEAR")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    videoCameras.remove(owner);renderer.videoCameras.remove(owner);
                    videoPowered.remove(owner);cameraOrbs.remove(owner);cameraGhostBodies.remove(owner);
                }else if(p.size()==4&&p.get(1).equals("POWER")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    boolean enabled=LanProtocol.integer(p.get(3),0,1)==1;
                    videoPowered.put(owner,enabled);
                    if(!enabled){cameraGhostBodies.remove(owner);cameraOrbs.remove(owner);}
                }else if(p.size()==9&&p.get(1).equals("PLACE")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    int room=LanProtocol.integer(p.get(3),0,HouseMap.ROOM_COUNT-1);
                    double x=LanProtocol.worldX(map,p.get(4));
                    double y=LanProtocol.integer(p.get(5),-50000,50000)/1000.0;
                    double z=LanProtocol.worldZ(map,p.get(6));
                    int heading=LanProtocol.integer(p.get(7),0,359);
                    EquipmentTiers.Tier tier=EquipmentTiers.Tier.valueOf(p.get(8));
                    LanVideoCameras.Camera camera=
                        new LanVideoCameras.Camera(owner,room,x,y,z,heading,tier);
                    videoCameras.put(owner,camera);
                    videoPowered.put(owner,true);
                    renderer.videoCameras.put(owner,camera);
                }else throw new IllegalArgumentException("invalid video station");
            }else if(p.get(0).equals("DOTS")){
                if(p.size()==4&&p.get(1).equals("POWER")){
                    renderer.dotsPowered.put(LanProtocol.integer(p.get(2),0,5),LanProtocol.integer(p.get(3),0,1)==1);
                }else if(p.size()==2&&p.get(1).equals("RESET")){
                    renderer.dotsPositions.clear();
                    renderer.dotsPassRoom=-1;
                }else if(p.size()==3&&p.get(1).equals("CLEAR")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    renderer.dotsPositions.remove(owner);
                }else if((p.size()==8||p.size()==9)&&p.get(1).equals("PLACE")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    int room=LanProtocol.integer(p.get(3),0,HouseMap.INDOOR_ROOMS-1);
                    double x=LanProtocol.worldX(map,p.get(4));
                    double y=LanProtocol.integer(p.get(5),-50000,50000)/1000.0;
                    double z=LanProtocol.worldZ(map,p.get(6));
                    EquipmentTiers.Tier gear=EquipmentTiers.Tier.valueOf(p.get(7));
                    renderer.dotsPositions.put(owner,
                        new LanDotsProjectors.Placement(owner,room,x,y,z,gear,p.size()==9?LanProtocol.integer(p.get(8),-360,360):0));
                    feedback="D.O.T.S. PROJECTOR ACTIVE IN "+map.roomName(room);
                }else if((p.size()==6||p.size()==7)&&p.get(1).equals("ILLUMINATE")){
                    int room=LanProtocol.integer(p.get(2),0,HouseMap.INDOOR_ROOMS-1);
                    int eventTick=LanProtocol.integer(p.get(3),0,99999999);
                    double x=LanProtocol.worldX(map,p.get(4));
                    double z=LanProtocol.worldZ(map,p.get(5));
                    var observedThrough=remoteDots||!client.supportsWitnessOptics()&&cameraAttention>=0?videoRenderer:renderer;
                    observedThrough.dotsPassRoom=room;
                    observedThrough.dotsPassX=x;observedThrough.dotsPassZ=z;observedThrough.dotsPassY=p.size()==7?LanProtocol.integer(p.get(6),-50000,50000)/1000.0:map.groundHeight(x,z,room);
                    observedThrough.dotsPassUntil=eventTick+3; // optical persistence only
                }else throw new IllegalArgumentException("invalid D.O.T.S. state");
            }else if(p.get(0).equals("SENSOR")){
                if(p.size()==2&&p.get(1).equals("RESET")){
                    sensorNodes.clear();sensorReadings.clear();sensorAlerts.clear();
                    renderer.sensorPositions.clear();
                }else if((p.size()==9||p.size()==10)&&p.get(1).equals("PLACE")){
                    var node=VanSensorStations.Station.decode(map,p);
                    sensorNodes.put(node.id(),node);
                    renderer.sensorPositions.put(node.id(),node);
                }else if(p.size()==3&&p.get(1).equals("CLEAR")){
                    int nodeId=LanProtocol.integer(p.get(2),1,999999999);
                    sensorNodes.remove(nodeId);
                    renderer.sensorPositions.remove(nodeId);
                    sensorReadings.remove(nodeId);sensorAlerts.remove(nodeId);
                }else if(p.size()==6&&p.get(1).equals("ALERT")){
                    int nodeId=LanProtocol.integer(p.get(2),1,999999999);
                    int eventTick=LanProtocol.integer(p.get(3),0,99999999);
                    String kind=p.get(4);
                    int strength=LanProtocol.integer(p.get(5),1,10);
                    VanSensorStations.Station node=sensorNodes.get(nodeId);
                    if(node!=null
                            &&((node.tool().equals("MOTION_SENSOR")&&kind.equals("MOTION"))
                             ||(node.tool().equals("SOUND_SENSOR")&&kind.equals("SOUND")))){
                        sensorAlerts.put(nodeId,new FieldSensorDetection.Pulse(
                            nodeId,eventTick,kind,strength));
                        if(insideVan()){
                            audio.play(new LanSound.CueEvent(LanSound.Cue.SCANNER,0,56,eventTick));
                            soundCaption=kind+" DETECTED / "+map.roomName(node.room())
                                +" / SENSOR "+nodeId;
                            soundUntilTick=eventTick+20;
                        }
                    }
                }else if(p.size()==5&&p.get(1).equals("READ")){
                    int nodeId=LanProtocol.integer(p.get(2),1,999999999);
                    if(sensorNodes.containsKey(nodeId))
                        sensorReadings.put(nodeId,new VanSiteMapScreen.Reading(
                            LanProtocol.integer(p.get(3),0,99999999),p.get(4)));
                }else throw new IllegalArgumentException("invalid sensor station update");
            }else if(p.get(0).equals("TRIPOD")){
                if(p.size()==2&&p.get(1).equals("RESET")){
                    renderer.tripods.clear();
                }else if(p.size()==3&&p.get(1).equals("CLEAR")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    renderer.tripods.remove(owner);
                }else if(p.size()==8&&p.get(1).equals("PLACE")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    int room=LanProtocol.integer(p.get(3),0,HouseMap.INDOOR_ROOMS-1);
                    double px=LanProtocol.worldX(map,p.get(4));
                    double py=LanProtocol.integer(p.get(5),-50000,50000)/1000.0;
                    double pz=LanProtocol.worldZ(map,p.get(6));
                    EquipmentTiers.Tier tier=EquipmentTiers.Tier.valueOf(p.get(7));
                    renderer.tripods.put(owner,new VanTripods.Stand(
                        owner,room,px,py,pz,tier));
                }else throw new IllegalArgumentException("invalid tripod packet");
            }else if(p.get(0).equals("PORTABLE")){
                if(p.size()==2&&p.get(1).equals("RESET")){
                    renderer.portablePositions.clear();
                }else if(p.size()==4&&p.get(1).equals("CLEAR")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    String tool=p.get(3);
                    if(!tool.equals("FIRELIGHT")&&!tool.equals("FLASHLIGHT"))
                        throw new IllegalArgumentException("unknown portable tool");
                    renderer.portablePositions.remove(owner+":"+tool);
                }else if(p.size()==10&&p.get(1).equals("PLACE")){
                    int owner=LanProtocol.integer(p.get(2),0,5);
                    String tool=p.get(3);
                    int room=LanProtocol.integer(p.get(4),0,HouseMap.INDOOR_ROOMS-1);
                    double xx=LanProtocol.worldX(map,p.get(5));
                    double yy=LanProtocol.integer(p.get(6),-50000,50000)/1000.0;
                    double zz=LanProtocol.worldZ(map,p.get(7));
                    EquipmentTiers.Tier tier=EquipmentTiers.Tier.valueOf(p.get(8));
                    boolean on=LanProtocol.integer(p.get(9),0,1)==1;
                    renderer.portablePositions.put(owner+":"+tool,
                        new LanPortableLights.Light(owner,tool,room,xx,yy,zz,tier,on));
                }else throw new IllegalArgumentException("invalid portable light packet");
            }else if(p.size()==2&&p.get(0).equals("WINDOWS")){
                if(!p.get(1).equals(lastWindowState)){
                    map.applyWindowSnapshot(p.get(1));
                    lastWindowState=p.get(1);
                    visualMotion.invalidateCollision();
                }
            }else if(p.size()==2&&p.get(0).equals("VANDOOR")){
                boolean closed=LanProtocol.integer(p.get(1),0,1)==1;
                if(map.van().cargoDoorClosed()!=closed){
                    map.van().setCargoDoorClosed(closed);
                    visualMotion.invalidateCollision();
                }
                feedback=map.van().cargoDoorClosed()
                    ?"VAN CARGO DOOR CLOSED":"VAN CARGO DOOR OPEN";
            }else if(frame.startsWith("BOOK|")){
                if(p.size()==4&&p.get(1).equals("WRITTEN")){
                    int room=LanProtocol.integer(p.get(2),0,HouseMap.INDOOR_ROOMS-1);
                    if(room==renderer.placedWritingBookRoom)renderer.writingBookStyle=GhostWriting.Style.valueOf(p.get(3));
                }else if(p.size()==7&&p.get(1).equals("DEPLOYED")){
                    renderer.writingBookStyle=null;
                    renderer.placedWritingBookRoom=LanProtocol.integer(p.get(2),0,HouseMap.INDOOR_ROOMS-1);
                    renderer.writingBookX=LanProtocol.worldX(map,p.get(3));
                    renderer.writingBookY=LanProtocol.integer(p.get(4),-50000,50000)/1000.0;
                    renderer.writingBookZ=LanProtocol.worldZ(map,p.get(5));
                    renderer.writingBookTier=EquipmentTiers.Tier.valueOf(p.get(6));
                    renderer.writingBookHasPosition=true;
                }else if(p.size()==3&&p.get(1).equals("DEPLOYED")){
                    renderer.writingBookStyle=null;
                    renderer.placedWritingBookRoom=LanProtocol.integer(p.get(2),0,HouseMap.INDOOR_ROOMS-1);
                    renderer.writingBookHasPosition=false;
                }else if(p.size()==3&&p.get(1).equals("REMOVED")){
                    renderer.placedWritingBookRoom=-1;
                    renderer.writingBookStyle=null;
                    renderer.writingBookHasPosition=false;
                }
                feedback="WRITING BOOK: "+frame.substring(5);
            }else if(p.size()==4&&p.get(0).equals("STAMINA")){
                sprintRemaining=LanProtocol.integer(p.get(1),0,300);
                sprintMax=LanProtocol.integer(p.get(2),0,300);
                sprinting=LanProtocol.integer(p.get(3),0,1)==1;
                if(sprintRemaining>sprintMax)throw new IllegalArgumentException("invalid stamina");
            }else if(p.size()==4&&p.get(0).equals("GEARPOWER")){
                String device=p.get(1);
                if(FieldEquipment.functional(device)){
                    batterySeconds.put(device,LanProtocol.integer(p.get(2),0,100000));
                    // On/off status is replicated separately as real GEARFX.
                    LanProtocol.integer(p.get(3),0,1);
                }
            }else if(p.size()==4&&p.get(0).equals("LASER")&&p.get(1).equals("POWER")){
                renderer.laserPowered.put(LanProtocol.integer(p.get(2),0,5),LanProtocol.integer(p.get(3),0,1)==1);
            }else if(p.size()==8&&p.get(0).equals("LASER")&&p.get(1).equals("HIT")){
                var contact=new StructuredLightVolume.Contact(LanProtocol.integer(p.get(2),1,999999999),LanProtocol.integer(p.get(3),0,11),Double.parseDouble(p.get(4)),Double.parseDouble(p.get(5)),Double.parseDouble(p.get(6)),LanProtocol.integer(p.get(7),0,99999999));
                var observedThrough=remoteLaser||!client.supportsWitnessOptics()&&cameraAttention>=0?videoRenderer:renderer;
                observedThrough.laserContacts.put(contact.station(),contact);
            }else if(p.size()==2&&p.get(0).equals("UVTRACE")&&p.get(1).equals("RESET")){
                uvSurfaceMarks.clear();
            }else if((p.size()==7||p.size()==8)&&p.get(0).equals("UVTRACE")){
                if(uvSurfaceMarks.size()<UvEvidenceMarks.MAX_VISIBLE)uvSurfaceMarks.add(UvEvidenceMarks.Mark.decode(p));
            }else if(p.size()==4&&p.get(0).equals("GEARFX")){
                int owner=LanProtocol.integer(p.get(1),0,5);
                if(owner==seat){
                    boolean on=LanProtocol.integer(p.get(3),0,1)==1;
                    switch(p.get(2)){
                        case "FLASHLIGHT" -> flashlightOn=on;
                        case "HEAD_GEAR" -> nightVision=on;
                        case "FIRELIGHT" -> firelightOn=on;
                        case "UV_LIGHT" -> uvLightOn=on;
                        case "IGNITER" -> igniterFlashUntil=tick+5;
                        default -> throw new IllegalArgumentException("unknown physical effect");
                    }
                    renderer.lamp=flashlightOn||firelightOn;
                }
            }else if(p.size()==6&&p.get(0).equals("BURN")
                    &&p.get(1).equals("INCENSE")){
                int room=LanProtocol.integer(p.get(2),0,HouseMap.ROOM_COUNT-1);
                double x=LanProtocol.worldX(map,p.get(3));
                double z=LanProtocol.worldZ(map,p.get(4));
                int until=LanProtocol.integer(p.get(5),0,99999999);
                renderer.incense.add(new SceneRenderer.IncenseSmoke(room,x,z,until));
            }else if(p.size()==4&&p.get(0).equals("ACCEPT")
                    &&p.get(1).equals("GEARUSE")){
                if(!FieldEquipment.functional(p.get(2)))
                    throw new IllegalArgumentException("unknown gear result");
                deviceReading.put(p.get(2),p.get(3));
                if(p.get(2).equals("PHOTO_CAMERA")){
                    // Every authorized shutter press is saved, empty room or not.
                    try{
                        EquipmentTiers.Tier photoTier=equipmentTier.getOrDefault(
                            "PHOTO_CAMERA",EquipmentTiers.Tier.I);
                        if(pendingPhoto==null)
                            throw new IllegalStateException("no shutter-time camera lens frame");
                        lastPhoto=shutterBodies.isEmpty()?pendingPhoto:CameraSnapshot.developNetwork(
                            photoRenderer,map,shutterBodies.get("a"),shutterBodies.get("b"),shutterClock,photoTier);
                        lastPhotoPath=HunterPhotography.save(lastPhoto,
                            HunterPhotography.defaultFolder(),seat,++photoExposure);
                        lastPhotoUntil=tick+35;
                    }catch(java.io.IOException|IllegalStateException ex){
                        feedback="PHOTO SAVE ERROR: "+ex.getMessage();
                    }finally{pendingPhoto=null;}
                }
                if(p.get(2).equals("EMF_READER"))lastMeasurement.put(LanCase.Tool.EMF,p.get(3));
                if(p.get(2).equals("THERMOMETER"))lastMeasurement.put(LanCase.Tool.THERMOMETER,p.get(3));
                if(p.get(2).equals("SPIRIT_BOX"))lastMeasurement.put(LanCase.Tool.SPIRIT_BOX,p.get(3));
                // A placement preview may close only when the host has really
                // accepted the physical deployment/retrieval, never on click.
                if(placementPending&&p.get(2).equals(placementPendingTool)){
                    placementPending=false;placementPendingTool=null;
                    toolPlacement=false;toolGrip.release();
                }
                feedback=p.get(2)+" / "+p.get(3);
            }else if(p.size()==3&&p.get(0).equals("ACCEPT")
                    &&p.get(1).equals("GEARPLACE")){
                if(placementPending&&(placementPendingTool.equals("FLASHLIGHT")
                        ||placementPendingTool.equals("FIRELIGHT"))){
                    placementPending=false;placementPendingTool=null;
                    toolPlacement=false;toolGrip.release();
                }
                feedback=frame;
            }else if(frame.startsWith("ACCEPT|SCAN|")){
                String value=frame.substring(12);
                for(LanCase.Tool tool:LanCase.Tool.values())
                    if(value.contains(" "+tool.name()+" ")){
                        lastMeasurement.put(tool,value);break;
                    }
                feedback=frame;
            }else if(frame.startsWith("ACCEPT|")||frame.startsWith("REJECT|")||frame.startsWith("EVIDENCE|")||frame.startsWith("RITUAL|")) {
                if(frame.startsWith("REJECT|")&&pendingPhoto!=null)pendingPhoto=null;
                feedback=frame;
                // A rejected host action is local feedback, not a world sound:
                // no ghost stimulus, no false proof of a successful item use.
                if(p.get(0).equals("REJECT")){
                    // Preserve the location/rotation preview so the hunter can
                    // move into a valid room and retry without losing the tool.
                    placementPending=false;placementPendingTool=null;
                    GameSfx.play(LanSound.Cue.UI_REJECT);
                }
            }
        }catch(IllegalArgumentException ignored){feedback="Invalid world update rejected";}
        repaint();
    }
    public HouseMap worldMap(){return map;}
    public double cameraX(){return renderer.x;}
    public double cameraZ(){return renderer.z;}
    public int visiblePeers(){return peers.size();}
    public boolean seesApparition(){return apparition!=null;}
    public SceneRenderer.Apparition apparitionPose(){return apparition;}
    public String activeSoundCaption(){return tick<=soundUntilTick?soundCaption:"";}
    public int casefileSize(){return casefile.size();}
    public boolean casefileOpen(){return casefileOpen;}
    public GhostIdentity.Type selectedGuess(){return selectedGuess;}
    /** Public manual-reference lookup only; never consults the host's hidden type. */
    boolean journalAllows(GhostIdentity.Type type){
        return GhostFieldGuide.remainsPossible(type,fieldNotes);
    }
    private final VanRackStock.Receiver rackSnapshot=new VanRackStock.Receiver();
    private boolean insideVan(){
        var local=map.van().local(renderer.x,renderer.z);
        return map.roomAt(renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z)==HouseMap.EXTRACTION_ROOM
            &&Math.abs(local.x())<VanStaging.HALF_WIDTH-.2
            &&local.z()>=VanStaging.FRONT&&local.z()<VanStaging.REAR-.2;
    }
    private void showSupplyStore(){
        if(map.van().stationAt(renderer.x,renderer.z)!=VanStaging.Station.EQUIPMENT){
            feedback="PURCHASE MEDICINE AT THE EQUIPMENT RACK";return;
        }
        suspendForDialog();
        String[] options=new String[6];
        int i=0;
        for(FieldSupplies.Kind kind:FieldSupplies.Kind.values())
            for(FieldSupplies.Tier tier:FieldSupplies.Tier.values())
                options[i++]=kind+" / "+tier.name()+" / £"+tier.price+" / restore "+tier.restore(kind);
        Object choice=GameDialogs.showInputDialog(this,
            "CREDITS £"+fieldCredits+"    /    PURCHASE 1 FIELD ITEM",
            "VAN EQUIPMENT SUPPLIES",GameDialogs.PLAIN_MESSAGE,null,options,options[0]);
        if(choice!=null)for(int n=0;n<options.length;n++)if(options[n].equals(choice)){
            FieldSupplies.Kind kind=FieldSupplies.Kind.values()[n/3];
            FieldSupplies.Tier tier=FieldSupplies.Tier.values()[n%3];
            sendAction("buy "+kind,()->client.purchaseSupply(kind,tier));
            break;
        }
        mouseLook.resume();
    }
    /** One scrollable rack, clear source-derived product comparisons, direct controls. */
    private void showEquipmentRack(){
        if(map.van().stationAt(renderer.x,renderer.z)!=VanStaging.Station.EQUIPMENT){
            feedback="RETURN TO VAN EQUIPMENT RACK";return;
        }
        suspendForDialog();
        rackCatalog=new NetworkEquipmentPanel(choice->{
            if(choice.action()==EquipmentRackDialog.Action.UPGRADE)sendAction("buy "+choice.id(),()->client.buyEquipment(choice.id(),choice.next()));
            else sendAction("equip "+choice.id(),()->client.equipAt(choice.slot(),choice.id()));
        },(kind,tier)->sendAction("buy medicine",()->client.purchaseSupply(kind,tier)));
        rackCatalog.setCampaign(campaignInventory);
        StringBuilder supplies=new StringBuilder("SUPPLY|").append(fieldCredits);
        for(int count:medicine)supplies.append('|').append(count);rackCatalog.receive(supplies.toString());
        StringBuilder gear=new StringBuilder("GEARSTATE|").append(fieldCredits).append('|').append(activeGearSlot);
        for(String id:equippedGear)gear.append('|').append(id).append(':').append(equipmentTier.getOrDefault(id,EquipmentTiers.Tier.I));
        rackCatalog.receive(gear.toString());
        for(var entry:equipmentTier.entrySet())rackCatalog.receive("GEAROWNED|"+entry.getKey()+":"+entry.getValue().name());
        javax.swing.JPanel view=new javax.swing.JPanel(new java.awt.BorderLayout());
        view.add(rackCatalog,java.awt.BorderLayout.CENTER);
        javax.swing.JButton recharge=PsxHorrorUi.button("RECHARGE EQUIPMENT");
        recharge.addActionListener(e->sendAction("recharge equipment",client::serviceEquipment));
        view.add(recharge,java.awt.BorderLayout.SOUTH);
        try{GameDialogs.showMessageDialog(this,view,"EQUIPMENT LIBRARY",GameDialogs.PLAIN_MESSAGE);}
        finally{rackCatalog=null;}
        mouseLook.resume();
    }
    private void consumeMedicine(FieldSupplies.Kind kind){
        int offset=kind.ordinal()*3;
        for(int at=2;at>=0;at--)if(medicine[offset+at]>0){
            FieldSupplies.Tier tier=FieldSupplies.Tier.values()[at];
            sendAction("use "+kind,()->client.useSupply(kind,tier));return;
        }
        feedback="NO PURCHASED "+kind+" MEDICINE";
    }
    private LanVideoCameras.Camera selectedVanCamera(){
        var available=videoCameras.values().stream()
            .filter(c->videoPowered.getOrDefault(c.owner(),false))
            .sorted(java.util.Comparator.comparingInt(LanVideoCameras.Camera::owner)).toList();
        if(available.isEmpty())return null;
        return available.stream().filter(c->c.owner()==selectedCameraOwner)
            .findFirst().orElse(available.get(0));
    }
    private int desiredCameraAttention(){
        if(!isShowing()||!isFocusOwner()||health<=0||casefileOpen||helpVisible||chatInput.isVisible()
                ||opening!=null||!caseResult.isEmpty())return -1;
        String held=equippedGear[activeGearSlot];
        if(interfaceOpen.isEmpty()&&toolGrip.held()&&!toolPlacement&&map.clutter().held(seat)<0
                &&ToolBeltHud.cameraView(held)&&(!held.equals("VIDEO_CAMERA")||!videoCameras.containsKey(seat)))return -2;
        boolean display=vanDisplay&&(interfaceOpen.equals("MAP")||interfaceOpen.isEmpty()
            &&LanCameraSight.screenInView(map,renderer.x,renderer.eyeHeight,renderer.z,renderer.yaw,renderer.pitch));
        var station=display?selectedVanCamera():null;
        return station==null?-1:station.owner();
    }
    private boolean watchingCamera(int selected){
        return cameraAttention==selected&&(!client.supportsWitnessOptics()||watchAccepted);
    }

    void updateCameraAttention(int requested)throws IOException{
        if(cameraAttention==requested)return;
        cameraAttention=-1;watchAccepted=false;
        lensBodies.clear();cameraGhostBodies.clear();cameraOrbs.clear();
        liveCameraView=null;lastCameraPreviewTick=-100000;
        capturedCameraOwner=-1;capturedCameraImage=null;lastCameraRenderTick=-100000;
        videoRenderer.dotsPassRoom=-1;videoRenderer.dotsPassUntil=-1;
        videoRenderer.laserContacts.clear();
        if(vanDisplay)VanLiveScreens.suspendCamera();
        if(requested==-1&&!caseResult.isEmpty())return;
        if(requested==-2)client.watchHeldLens();else client.watchCamera(requested);
        if(client.supportsWitnessOptics())pendingWatchReplies.addLast(requested);
        cameraAttention=requested;
    }
    private void releaseCameraAttention(){
        try{updateCameraAttention(-1);}
        catch(IOException closed){ /* A disconnected view has already dropped its local images. */ }
    }

    private void cycleVanCamera(){
        var available=videoCameras.values().stream()
            .filter(c->videoPowered.getOrDefault(c.owner(),false))
            .sorted(java.util.Comparator.comparingInt(LanVideoCameras.Camera::owner)).toList();
        if(available.isEmpty()){
            selectedCameraOwner=-1;
            capturedCameraOwner=-1;
            capturedCameraImage=null;
            if(vanDisplay)VanLiveScreens.camera(null,"NO POWERED CAMERA");
            return;
        }
        int index=-1;
        for(int i=0;i<available.size();i++)
            if(available.get(i).owner()==selectedVanCamera().owner())index=i;
        selectedCameraOwner=available.get((index+1)%available.size()).owner();
        capturedCameraOwner=-1;
        capturedCameraImage=null;
        lastCameraRenderTick=-100000; // A manual channel switch can sample immediately.
        if(vanDisplay)VanLiveScreens.camera(null,"SWITCHING CAMERA");
    }
    void advanceCrouchCamera(double dt){
        double feet=renderer.eyeHeight-eyeOffset();
        renderer.eyeHeight=feet+crouchCamera.advance(crouched,dt);
    }
    private void applyHunterReactions(){
        renderer.setHunterReactions(downedHunters,hunterPain);
        videoRenderer.setHunterReactions(downedHunters,hunterPain);
        photoRenderer.setHunterReactions(downedHunters,hunterPain);
    }
    /** Shared by the live viewport and packaged host/client gameplay acceptance. */
    private int frameCount;
    void renderWorld(){
        hauntings.removeIf(e->tick>=e.untilTick());
        renderer.setHauntings(new ArrayList<>(hauntings));
        renderer.setAdditionalGhostBodies(new ArrayList<>(pairedGhostBodies.values()));
        renderer.drawNetwork(map,new ArrayList<>(peers.values()),apparition,tick*.1,List.copyOf(counterMarks));
        frameCount++;
    }
    private final EdtInputFramePacer inputFramePacer=new EdtInputFramePacer();
    private void drawVisibleWorld(){
        if(!isShowing()||opening!=null||!caseResult.isEmpty()){
            renderTimer.stop();inputFramePacer.reset();
            return;
        }
        // A costly renderer must not immediately monopolize the Swing thread
        // again while the player has keyboard or mouse events queued. Yield
        // only twice; keep a real frame and all gameplay clocks guaranteed.
        if(inputFramePacer.shouldYield(this)){
            renderTimer.setInitialDelay(1);
            renderTimer.restart();
            return;
        }
        long now=System.nanoTime();
        double dt=Math.min(.05,Math.max(0,(now-lastVisualFrame)/1e9));
        lastVisualFrame=now;
        if(!crouchCamera.settled(crouched))advanceCrouchCamera(dt);
        // The host continues to own the physical body and interactions at 10 Hz.
        // Only the drawn camera is predicted between accepted BODY packets; restore
        // the host pose immediately so targeting, room logic and sound remain authoritative.
        boolean enabled=gameplayInputEnabled();
        if(!enabled)visualMotion.suspend();
        int forward=(keys.contains(KeyEvent.VK_W)?1:0)-(keys.contains(KeyEvent.VK_S)?1:0);
        int strafe=(keys.contains(KeyEvent.VK_D)?1:0)-(keys.contains(KeyEvent.VK_A)?1:0);
        double dx=0,dz=0;
        if(enabled&&(forward!=0||strafe!=0)){
            dx=Math.sin(renderer.yaw)*forward-Math.cos(renderer.yaw)*strafe;
            dz=Math.cos(renderer.yaw)*forward+Math.sin(renderer.yaw)*strafe;
        }
        LanVisualMotion.Pose pose=visualMotion.sample(now,dt,dx,dz,
            (from,targetX,targetZ)->LanCameraCollision.resolve(
                map,from,targetX,targetZ,HunterPosture.height(crouched)));
        double hostX=renderer.x,hostZ=renderer.z,hostEye=renderer.eyeHeight;
        try{
            if(pose!=null){
                renderer.x=pose.x();renderer.z=pose.z();renderer.eyeHeight=pose.y()+eyeOffset();
            }
            renderWorld();
        }finally{
            renderer.x=hostX;renderer.z=hostZ;renderer.eyeHeight=hostEye;
        }
        long renderNs=System.nanoTime()-now;
        inputFramePacer.completed(renderNs);
        perfHud.sample(renderNs,renderer,map,peers.size(),"LAN HUNTER");
        repaint();
        // Schedule one EDT callback from this frame's start. Overrunning a frame
        // should not also cost the unused part of a second timer period.
        // Client presentation only. A 60Hz default no longer aliases the
        // unrelated 50Hz network sender; the EDT still draws one frame at a time.
        long elapsedNs=System.nanoTime()-now;
        renderTimer.setDelay(PresentationRate.initialDelayMillis());
        renderTimer.setInitialDelay(PresentationRate.nextDelayMillis(elapsedNs));
        renderTimer.restart();
    }
    private boolean mapInterfaceOpen(){return interfaceOpen.equals("MAP")||interfaceOpen.equals("FIELD_MAP");}
    private int currentMapPage(){return interfaceOpen.equals("MAP")?mapFloor:fieldMapFloor;}
    private SiteMapViewport currentMapViewport(){return interfaceOpen.equals("MAP")?vanMapViewport:fieldMapViewport;}
    private java.awt.Rectangle currentMapPlot(){
        return interfaceOpen.equals("MAP")?VanSiteMapScreen.plotBounds(getWidth(),getHeight(),true):
            SiteMapView.plotBounds(getWidth(),getHeight(),true);
    }
    private void changeMapZoom(int steps,boolean cursor,int x,int y){
        var view=currentMapViewport();var plot=currentMapPlot();
        if(steps==0)view.reset();
        else{
            if(!cursor||!plot.contains(x,y)){x=(int)plot.getCenterX();y=(int)plot.getCenterY();}
            view.zoomAt(plot,steps,x,y);
            map.sitePlan().fit(currentMapPage(),plot,view);
        }
        mapDrag=null;
    }
    private void setMapPage(int requested){
        int next=map.sitePlan().page(requested);
        if(next!=currentMapPage()){currentMapViewport().reset();mapDrag=null;}
        if(interfaceOpen.equals("MAP")){
            if(mapFloor!=next){mapFloor=next;vanMapScroll=0;lastMapTextureTick=-100000;}
        }else if(interfaceOpen.equals("FIELD_MAP"))fieldMapFloor=next;
    }
    private boolean gameplayInputEnabled(){
        return LanMovementGate.enabled(isShowing(),isDisplayable(),isFocusOwner(),
            visualMotion.authoritative()!=null,health>0,caseResult.isEmpty(),
            opening==null&&!chatInput.isVisible()&&!casefileOpen
                &&interfaceOpen.isEmpty()&&!helpVisible);
    }
    private void refreshRealtimeInput(){
        boolean enabled=gameplayInputEnabled();
        if(!enabled)visualMotion.suspend();
        int forward=(keys.contains(KeyEvent.VK_W)?1:0)-(keys.contains(KeyEvent.VK_S)?1:0);
        int strafe=(keys.contains(KeyEvent.VK_D)?1:0)-(keys.contains(KeyEvent.VK_A)?1:0);
        realtimeInput.publish(enabled,forward,strafe,renderer.yaw,renderer.pitch,
            !crouched&&keys.contains(GameControls.RUN));
    }
    private void updateHunter(){
        toolGrip.advance();
        if(toolGrip.held()&&!toolPlacement&&ToolBeltHud.repeatable(equippedGear[activeGearSlot])
                &&tick-lastRepeatTick>=repeatInterval())useMouseTool();
        if(opening!=null){
            if(opening.complete()||!caseResult.isEmpty()){
                opening.close();opening=null;
            }else{
                opening.update(getWidth(),getHeight());
                repaint();
                return; // do not steer the network Hunter during local cinematic
            }
        }
        atmosphere.setActive(isShowing());
        int outdoorRoom=map.roomAt(renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z);
        buildingAudio.setContext(outdoorRoom,lights.supplied());
        buildingAudio.listener(renderer.x,renderer.eyeHeight,renderer.z,renderer.yaw,lights.supplied());
        buildingAudio.setActive(isShowing()&&caseResult.isEmpty());
        atmosphere.setModule(renderer.weatherModule());
        atmosphere.setOutside(outdoorRoom>=0&&map.outside(outdoorRoom));
        if(!isDisplayable()||!caseResult.isEmpty()){repaint();return;}
        if(chatInput.isVisible()){
            keys.clear();
            releaseVoice();
        }
        boolean previouslyInVan=vanDisplay;
        vanDisplay=insideVan();
        if(vanDisplay&&!previouslyInVan){
            lastVanPoll=-100000;
            lastMapTextureTick=-100000;
            lastCameraRenderTick=-100000;
            capturedCameraOwner=-1;
            capturedCameraImage=null;
            VanLiveScreens.camera(null,"AWAITING CAMERA SAMPLE");
        }else if(!vanDisplay&&previouslyInVan){
            capturedCameraOwner=-1;
            capturedCameraImage=null;
            cameraOrbs.clear();cameraGhostBodies.clear();
            cameraGhostTicks.clear();
            VanLiveScreens.suspendCamera();
        }
        if(!vanDisplay){
            meters=null;
            if(interfaceOpen.equals("MAP")||interfaceOpen.equals("TEAM")
                    ||interfaceOpen.equals("ACTIVITY")||interfaceOpen.equals("SOUND"))
                interfaceOpen="";
        }
        if(VanDisplayCadence.due(vanDisplay,tick,lastVanPoll,
                VanDisplayCadence.TELEMETRY_TICKS)){
            try{client.vanMonitor();lastVanPoll=tick;}
            catch(IOException e){
                feedback="Van display disconnected: "+e.getMessage();vanDisplay=false;
                capturedCameraOwner=-1;
                capturedCameraImage=null;
                VanLiveScreens.suspendCamera();
            }
        }
        // The EDT publishes state; the independent pump sends movement even
        // while this panel's renderer is processing an expensive world frame.
        refreshRealtimeInput();
        try{updateCameraAttention(desiredCameraAttention());}
        catch(IOException e){feedback="LAN disconnected: "+e.getMessage();close();return;}
        GraphicsOptions.current().configure(renderer,getWidth(),getHeight(),true);
        renderer.roomLightTick=tick;
        renderer.uvLamp=uvLightOn;
        renderer.uvTier=equipmentTier.getOrDefault("UV_LIGHT",EquipmentTiers.Tier.I);
        renderer.uvMarks=java.util.List.copyOf(uvSurfaceMarks);renderer.uvTick=tick;
        boolean portableFlash=renderer.portablePositions.containsKey(seat+":FLASHLIGHT");
        boolean portableFire=renderer.portablePositions.containsKey(seat+":FIRELIGHT");
        renderer.lamp=(flashlightOn&&!portableFlash)||(firelightOn&&!portableFire);
        renderer.setLampHardware(
            equipmentTier.getOrDefault("FLASHLIGHT",EquipmentTiers.Tier.I),
            firelightOn&&!portableFire&&!flashlightOn);
        // The bulkhead's real CRT displays the live architectural map, not a
        // disconnected prop or a generic global activity meter.
        if(VanDisplayCadence.due(vanDisplay,tick,lastMapTextureTick,
                VanDisplayCadence.TELEMETRY_TICKS)){
            java.awt.image.BufferedImage mapImage=new java.awt.image.BufferedImage(
                768,512,java.awt.image.BufferedImage.TYPE_INT_RGB);
            Graphics2D monitor=mapImage.createGraphics();
            try{
                VanSiteMapScreen.draw(monitor,768,512,map,
                    new ArrayList<>(sensorNodes.values()),sensorReadings,sensorAlerts,
                    new ArrayList<>(videoCameras.values()),videoPowered,
                    mapFloor,vanMapScroll,tick);
            }finally{monitor.dispose();}
            GlbProps.updateVanMap(mapImage);
            // Every side display presents the same host-authorized values as
            // its expanded station UI, without any new ghost/evidence query.
            VanLiveScreens.team(meters);
            VanLiveScreens.activity(meters,new ArrayList<>(activityHistory));
            VanLiveScreens.sound(sensorReadings,new ArrayList<>(sensorNodes.values()),
                activeSoundCaption());
            VanLiveScreens.contract(map.level().title(),hardEvidenceLevel.name(),
                dailyTasks.stream().map(task->
                    (completedTasks.contains(task)?"[DONE] ":"[OPEN] ")+task.label).toList());
            if(selectedVanCamera()==null&&capturedCameraOwner!=-1){
                capturedCameraOwner=-1;
                capturedCameraImage=null;
                VanLiveScreens.camera(null,"NO POWERED CAMERA");
            }
            lastMapTextureTick=tick;
        }
        renderer.rackToolTiers=java.util.Map.of();
        renderer.rackInventory=rackSnapshot.stock();
        // Start only after this panel has prepared the actual world and HUD state.
        if(isShowing()&&!renderTimer.isRunning())renderTimer.start();
        // A camera carried in hand shows its own live, pose-correct rear LCD.
        // Only sample when a visible investigator has the device equipped;
        // bound the extra synchronous lens render to 2.5 samples per second.
        String cameraGear=equippedGear[activeGearSlot];
        if(pendingPhoto==null&&cameraAttention==-2&&isShowing()
                &&tick-lastCameraPreviewTick>=4){
            lastCameraPreviewTick=tick;
            try{
                liveCameraView=CameraSnapshot.previewNetwork(photoRenderer,renderer,map,
                    new ArrayList<>(peers.values()),client.supportsWitnessOptics()?lensBodies.get("a"):apparition,
                    client.supportsWitnessOptics()?lensBodies.get("b"):pairedGhostBodies.get("b"),tick*.1,
                    List.copyOf(counterMarks),
                    equipmentTier.getOrDefault(cameraGear,EquipmentTiers.Tier.I));
            }catch(RuntimeException error){
                liveCameraView=null;
                feedback="CAMERA LIVE VIEW FAILED: "+error.getMessage();
            }
        }else if(cameraAttention!=-2){
            liveCameraView=null;
            lastCameraPreviewTick=-100000;
        }
        // Van receiver renders the *same live world* from the physical camera's
        // position. No canned image, inferred spectral object or proof overlay.
        // The existing host-approved live camera renderer is reused, not
        // duplicated by the wall screen. One capture per two seconds maximum.
        LanVideoCameras.Camera camera=vanDisplay&&cameraAttention>=0?selectedVanCamera():null;
        if(camera!=null&&capturedCameraOwner!=-1
                &&capturedCameraOwner!=camera.owner()){
            capturedCameraOwner=-1;
            capturedCameraImage=null;
            lastCameraRenderTick=-100000;
            VanLiveScreens.camera(null,"SWITCHING CAMERA");
        }
        if(VanDisplayCadence.due(vanDisplay&&camera!=null&&isShowing(),tick,lastCameraRenderTick,
                VanDisplayCadence.CAMERA_TICKS)){
            lastCameraRenderTick=tick;
            videoRenderer.x=camera.x();videoRenderer.z=camera.z();videoRenderer.eyeHeight=camera.y()+1.62;
            videoRenderer.yaw=Math.toRadians(camera.heading());
            videoRenderer.pitch=-.035;
            videoRenderer.setFieldOfView(
                EquipmentOptics.forTier(camera.tier()).videoFieldOfView());
            videoRenderer.roomLights=lights;
            videoRenderer.roomLightTick=tick;
            videoRenderer.lamp=false;
            videoRenderer.placedWritingBookRoom=renderer.placedWritingBookRoom;
            videoRenderer.dotsPositions.clear();
            videoRenderer.dotsPositions.putAll(renderer.dotsPositions);
            videoRenderer.dotsPowered.clear();videoRenderer.dotsPowered.putAll(renderer.dotsPowered);
            videoRenderer.laserPowered.clear();videoRenderer.laserPowered.putAll(renderer.laserPowered);
            videoRenderer.tripods.clear();
            videoRenderer.tripods.putAll(renderer.tripods);
            videoRenderer.portablePositions.clear();
            videoRenderer.portablePositions.putAll(renderer.portablePositions);
            videoRenderer.droppedGear.clear();videoRenderer.droppedGear.putAll(renderer.droppedGear);
            videoRenderer.writingBookX=renderer.writingBookX;
            videoRenderer.writingBookY=renderer.writingBookY;
            videoRenderer.writingBookZ=renderer.writingBookZ;
            videoRenderer.writingBookHasPosition=renderer.writingBookHasPosition;
            videoRenderer.writingBookTier=renderer.writingBookTier;
            videoRenderer.writingBookStyle=renderer.writingBookStyle;
            videoRenderer.sensorPositions.clear();
            videoRenderer.sensorPositions.putAll(renderer.sensorPositions);
            videoRenderer.incense.clear();
            videoRenderer.incense.addAll(renderer.incense);
            videoRenderer.activeRite=renderer.activeRite;
            videoRenderer.strikeUntilTick=renderer.strikeUntilTick;
            videoRenderer.videoCameras.clear();
            videoRenderer.videoCameras.putAll(videoCameras);
            Map<String,SceneRenderer.Apparition> cameraBodies=
                cameraGhostBodies.getOrDefault(camera.owner(),Map.of());
            SceneRenderer.Apparition seenThroughCamera=cameraBodies.get("a");
            SceneRenderer.Apparition secondThroughCamera=cameraBodies.get("b");
            var orb=cameraOrbs.get(camera.owner());
            videoRenderer.cameraOrb=orb!=null&&tick-orb.tick()<=VanDisplayCadence.CAMERA_SIGHT_TICKS?orb.center():null;
            videoRenderer.setHauntings(new ArrayList<>(hauntings));
            videoRenderer.setAdditionalGhostBodies(secondThroughCamera==null
                ?List.of():List.of(secondThroughCamera));
            videoRenderer.drawNetwork(map,new ArrayList<>(peers.values()),
                seenThroughCamera,tick*.1,List.copyOf(counterMarks));
            // Use only this already authorized camera view. The video has the
            // host's camera-specific disclosed bodies, not the local hunter's.
            if(videoRenderer.frameDiagnostics()!=null
                    &&(!videoRenderer.frameDiagnostics().gpu()
                        ||videoRenderer.frameDiagnostics().gpuReadbackAvailable()))
            {
                // Expensive tier-III night vision post-processing is done ONCE
                // per captured frame, not on every Swing repaint.
                java.awt.image.BufferedImage frame=videoRenderer.image();
                capturedCameraImage=camera.tier()==EquipmentTiers.Tier.III
                    ?NightVisionFilter.apply(frame):frame;
                VanLiveScreens.camera(capturedCameraImage,
                    "CAM H"+(camera.owner()+1)+" / "+map.roomName(camera.room()));
                capturedCameraOwner=camera.owner();
            }
        }
    }
    @Override protected void paintComponent(Graphics original){
        super.paintComponent(original);Graphics2D g=(Graphics2D)original.create();
        try{
            int h=getHeight();
            if(opening!=null){
                opening.draw(g,getWidth(),h);
                drawAccessibilitySignals(g);
                perfHud.draw(g,getWidth(),h);
                return;
            }
            GraphicsOptions.current().draw(g,
                nightVision?NightVisionFilter.apply(renderer.image()):renderer.image(),getWidth(),h);
            if(vanDisplay&&cameraAttention>=0&&capturedCameraImage!=null&&!videoCameras.isEmpty()
                    &&!casefileOpen&&videoCameras.values().stream().anyMatch(c->
                        videoPowered.getOrDefault(c.owner(),false))
                    &&selectedVanCamera()!=null
                    &&capturedCameraOwner==selectedVanCamera().owner()){
                LanVideoCameras.Camera camera=selectedVanCamera();
                int vw=Math.min(EquipmentOptics.forTier(camera.tier()).monitorWidth(),
                    Math.max(100,getWidth()/3)),vh=Math.max(80,vw*3/5);
                int vx=getWidth()-vw-14,vy=83;
                g.setColor(new Color(7,14,17));
                g.fillRect(vx-3,vy-3,vw+6,vh+23);
                Object oldInterpolation=g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    camera.tier()==EquipmentTiers.Tier.III
                        ?RenderingHints.VALUE_INTERPOLATION_BILINEAR
                        :RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                g.drawImage(capturedCameraImage,vx,vy,vw,vh,null);
                if(oldInterpolation!=null)
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,oldInterpolation);
                g.setColor(new Color(190,229,208));
                g.setFont(new Font(Font.MONOSPACED,Font.BOLD,10));
                g.drawString("LIVE CAMERA H"+(camera.owner()+1)+" / ROOM "+
                    camera.room(),vx+5,vy+vh+14);
            }
            if(lastPhoto!=null&&tick<=lastPhotoUntil){
                int photoW=Math.min(180,getWidth()/4);
                int photoH=Math.max(85,photoW*lastPhoto.getHeight()/lastPhoto.getWidth());
                int px=getWidth()-photoW-13;
                g.setColor(Color.DARK_GRAY);
                g.fillRect(px-3,48,photoW+6,photoH+6);
                g.drawImage(lastPhoto,px,51,photoW,photoH,null);
            }
            if(firelightOn&&!renderer.portablePositions.containsKey(seat+":FIRELIGHT")){
                g.setColor(new Color(251,162,65,205));
                int bx=Math.max(60,getWidth()-110),by=h-112;
                g.fillOval(bx,by,18,35);
                g.setColor(new Color(255,225,136,225));g.fillOval(bx+5,by+9,8,19);
            }
            if(tick<=igniterFlashUntil){
                g.setColor(new Color(255,194,108));
                g.fillOval(getWidth()-95,h-91,13,21);
            }
            String held=equippedGear[activeGearSlot];
            String visual=held.equals("EMF_READER")?"EMF":held;
            boolean placedPortable=renderer.portablePositions.containsKey(seat+":"+held);
            int heldBelonging=map.clutter().held(seat);
            if(heldBelonging<0&&!placedPortable&&!FieldEquipment.EMPTY.equals(held))HeldToolView.draw(g,getWidth(),h,visual,tick,
                toolGrip.held(),renderer.lamp,deviceReading.get(held),
                equipmentTier.getOrDefault(held,EquipmentTiers.Tier.I),toolGrip.amount(),
                ToolBeltHud.cameraView(held)?liveCameraView:null);
            drawHunterNameplates(g,h);
            if(heldBelonging>=0){
                if(!casefileOpen&&interfaceOpen.isEmpty()&&!helpVisible&&!chatInput.isVisible())
                    drawBelongingDescription(g,getWidth(),h,map.clutter().authoredDescription(heldBelonging));
                g.setColor(new Color(224,218,197));
                g.drawString("R DROP / LMB THROW / WHEEL TURN",12,h-96);
            }
            SprintHud.draw(g,12,h-76,Math.min(248,getWidth()-24),
                "SPRINT",sprintRemaining,sprintMax,sprinting);

            int width=getWidth();
            int cardW=Math.min(width-24,615);
            g.setColor(new Color(10,17,25,225));g.fillRoundRect(12,10,cardW,69,9,9);
            g.setFont(new Font(Font.MONOSPACED,Font.BOLD,13));
            g.setColor(new Color(234,222,189));
            g.drawString("HUNTER "+(seat+1)+" / "+map.roomName(map.roomAt(renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z))+
                (currentWeather==null?"":" / "+currentWeather.weather()+" "+
                    currentWeather.intensity()),24,31);
            g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12));
            g.setColor(health<35?new Color(246,151,144):new Color(177,223,195));
            g.drawString((crouched?"CROUCHED  ":"")+"HP "+health+"   SANITY "+sanity+"   PARTY "+(peers.size()+1)+"/"+partySize+
                "   DIFFICULTY +"+partyDifficulty,24,49);
            g.setColor(new Color(216,201,165));
            g.drawString("CASE "+casefile.size()+" READINGS / "+hardEvidenceLevel.name()+
                " / GUESS "+selectedGuess,24,66);
            g.setColor(new Color(225,212,178));g.drawString("+",width/2,h/2);
            if(!casefileOpen&&interfaceOpen.isEmpty()&&!helpVisible){
                var nearby=aimedDroppedGear();
                if(nearby!=null){g.setColor(new Color(169,238,184));
                    g.drawString("E PICK UP "+nearby.tool().replace('_',' '),width/2+14,h/2-8);}
                else InteractionFocus.draw(g,width,h,focusTarget());
            }
            String[] belt=equippedGear;
            boolean power=held.equals("FLASHLIGHT")?flashlightOn:
                held.equals("UV_LIGHT")?uvLightOn:
                held.equals("FIRELIGHT")?firelightOn:
                held.equals("HEAD_GEAR")?nightVision:false;
            ToolBeltHud.draw(g,width,h,belt,activeGearSlot,deviceReading.get(held),
                toolGrip.held(),power,toolPlacement,placementRotation,toolGrip.amount(),equipmentTier);
            if(helpVisible){
                int hw=Math.min(width-36,510),hx=(width-hw)/2,hy=Math.max(90,(h-210)/2);
                g.setColor(new Color(13,19,27,245));g.fillRoundRect(hx,hy,hw,210,10,10);
                g.setColor(new Color(236,207,157));g.drawString("HUNTER CONTROLS  /  H CLOSE",hx+18,hy+29);
                g.setColor(new Color(218,225,221));
                String[] hints=GameControls.HINTS;
                int yy=hy+55;for(String hint:hints){g.drawString(hint,hx+18,yy);yy+=25;}
            }
            if(interfaceOpen.equals("MAP")){
                VanSiteMapScreen.draw(g,getWidth(),h,map,
                    new ArrayList<>(sensorNodes.values()),sensorReadings,sensorAlerts,
                    new ArrayList<>(videoCameras.values()),videoPowered,
                    mapFloor,vanMapScroll,tick,vanMapViewport);
                LanVideoCameras.Camera chosen=selectedVanCamera();
                if(vanDisplay&&chosen!=null&&capturedCameraImage!=null
                        &&capturedCameraOwner==chosen.owner()){
                    int vw=Math.min(234,Math.max(140,getWidth()/3));
                    int vh=Math.max(82,vw*3/5);
                    int vx=getWidth()-vw-32,vy=h-vh-90;
                    g.setColor(new Color(7,17,21));g.fillRect(vx-3,vy-3,vw+6,vh+22);
                    g.drawImage(capturedCameraImage,vx,vy,vw,vh,null);
                    g.setColor(new Color(223,230,204));
                    g.setFont(new Font(Font.MONOSPACED,Font.BOLD,11));
                    g.drawString("CAM "+(chosen.owner()+1)+" LIVE / C NEXT",vx+4,vy+vh+15);
                }
            }
            if(interfaceOpen.equals("FIELD_MAP"))
                SiteMapView.draw(g,getWidth(),h,map,fieldMapFloor,renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z,fieldMapViewport);
            if(interfaceOpen.startsWith("STORY_"))SiteStories.draw(g,getWidth(),h,map,interfaceOpen.substring(6),storyReader);
            if(interfaceOpen.equals("BRIEFING")){
                var status=new java.util.ArrayList<String>();
                for(var task:dailyTasks)status.add((completedTasks.contains(task)?"[DONE] ":"[OPEN] ")+task.label);
                assignmentReader.draw(g,getWidth(),h,map,status);
            }
            drawChat(g,h);
            if(vanDisplay&&(interfaceOpen.isEmpty()||interfaceOpen.equals("RELAY")))drawVanMeters(g,h);
            if(interfaceOpen.equals("TEAM")||interfaceOpen.equals("ACTIVITY")
                    ||interfaceOpen.equals("SOUND"))
                VanLiveScreens.drawExpanded(g,VanLiveScreens.Panel.valueOf(interfaceOpen),
                    getWidth(),h);
            if(casefileOpen && journalPage!=0)drawFieldJournal(g,h);
            if(casefileOpen && journalPage==0){
                int rows=Math.min(casefile.size(),Math.min(8,Math.max(1,(h-135)/37)));
                int caseWidth=Math.max(260,getWidth()-48),height=52+rows*37,top=83;
                g.setColor(new Color(10,14,23,232));g.fillRoundRect(20,top,caseWidth,height,10,10);
                g.setColor(new Color(190,172,131));g.drawRoundRect(20,top,caseWidth,height,10,10);
                g.setFont(new Font(Font.MONOSPACED,Font.BOLD,15));
                g.drawString("SHARED CASEFILE / "+casefile.size()+" READINGS / UP-DOWN SCROLL",33,top+23);
                g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));
                g.setColor(new Color(217,218,209));
                if(casefile.isEmpty())g.drawString("No readings. Select a tool, then press R to scan.",33,top+48);
                for(int i=0;i<rows;i++){
                    LanEvidenceJournal.Entry entry=casefile.get(casefile.size()-rows-casefileScroll+i);
                    String line=String.format("T%05d  H%d  %s  /  %s  /  %s",entry.tick(),
                            entry.seat()+1,map.roomName(entry.room()),entry.tool(),entry.finding());
                    int max=Math.max(12,(caseWidth-36)/8),y=top+48+i*37;
                    g.setColor(new Color(221,207,167));
                    g.drawString(line.length()>max?line.substring(0,max-3)+"...":line,33,y);
                    g.setColor(new Color(217,218,209));
                    String raw=entry.reading();
                    g.drawString(raw.length()>max?raw.substring(0,max-3)+"...":raw,33,y+16);
                }
            }
            drawAccessibilitySignals(g);
            perfHud.draw(g,getWidth(),getHeight());
        }finally{g.dispose();}
    }
    static void drawBelongingDescription(Graphics2D g,int viewWidth,int viewHeight,String description){
        int width=Math.min(448,viewWidth-24);
        if(description==null||description.isBlank()||width<100)return;
        Font font=new Font(Font.SANS_SERIF,Font.PLAIN,13);
        var text=new AttributedString(description);
        text.addAttribute(TextAttribute.FONT,font);
        var reader=new LineBreakMeasurer(text.getIterator(),g.getFontRenderContext());
        var lines=new ArrayList<TextLayout>();
        while(reader.getPosition()<description.length())lines.add(reader.nextLayout(width-20));
        int row=g.getFontMetrics(font).getHeight(),height=lines.size()*row+14;
        int top=Math.max(12,viewHeight-104-height);
        g.setColor(new Color(10,17,25,225));g.fillRoundRect(12,top,width,height,8,8);
        g.setColor(new Color(224,218,197));
        for(int i=0;i<lines.size();i++){
            var line=lines.get(i);
            line.draw(g,22,top+7+i*row+line.getAscent());
        }
    }
    /** These host-authored transient cues remain readable even when audio is
     * muted, a journal is open, or the skippable arrival is still displayed. */
    private void drawAccessibilitySignals(Graphics2D g){
        int top=87,width=Math.min(615,getWidth()-24);
        if(width<80)return;
        if(threatUntilTick>=tick){
            String target=threatTarget==seat?"YOU":"H"+(threatTarget+1);
            drawSignal(g,top,width,String.format(Locale.ROOT,"SPECTRAL STRIKE / %s / %.1fs — MOVE TO EVADE",
                target,(threatUntilTick-tick)/10.0),new Color(255,126,57));
            top+=32;
        }else if(!threatOutcome.isEmpty()&&tick<=threatOutcomeUntilTick){
            drawSignal(g,top,width,threatOutcome,threatOutcome.startsWith("STRIKE EVADED")
                ?new Color(177,233,193):new Color(255,126,57));top+=32;
        }
        String caption=activeSoundCaption();
        if(!caption.isEmpty())drawSignal(g,top,width,caption,new Color(207,184,244));
    }
    private static void drawSignal(Graphics2D g,int top,int width,String text,Color color){
        g.setColor(new Color(10,14,23,235));g.fillRoundRect(12,top,width,28,8,8);
        g.setFont(new Font(Font.MONOSPACED,Font.BOLD,13));g.setColor(color);
        var metrics=g.getFontMetrics();
        while(!text.isEmpty()&&metrics.stringWidth(text)>width-24)text=text.substring(0,text.length()-1);
        g.drawString(text,24,top+19);
    }
    /** Three compact chat rows by default; editing reveals six. No extra menu hierarchy. */
    private void drawChat(Graphics2D g,int viewHeight){
        if(chatHistory.isEmpty()&&!chatInput.isVisible())return;
        if(!chatInput.isVisible()&&tick>chatVisibleUntil)return;
        int rows=chatInput.isVisible()?6:3;
        int start=Math.max(0,chatHistory.size()-rows),index=0;
        int x=14,y=viewHeight-56-rows*20,w=Math.min(getWidth()-28,420);
        g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12));
        g.setColor(new Color(11,17,23,203));
        g.fillRoundRect(x,y-19,w,rows*20+24,7,7);
        g.setColor(new Color(203,214,218));
        g.drawString(chatInput.isVisible()?
            ("CHAT / "+chatChannel+"  / ENTER SEND  ESC CANCEL"):
            "ENTER  LOCAL TEXT    SHIFT+ENTER  RADIO TEXT",x+9,y-5);
        for(LanChat.Entry line:chatHistory){
            if(index++<start)continue;
            String author=line.seat()==seat?"YOU":
                hunterNames.getOrDefault(line.seat(),"H"+(line.seat()+1));
            String msg=(line.channel()==LanChat.Channel.RADIO?"[R] ":"[L] ")+
                author+": "+line.message();
            int max=Math.max(8,(w-20)/7);
            if(msg.length()>max)msg=msg.substring(0,max-3)+"...";
            g.setColor(line.channel()==LanChat.Channel.RADIO?
                new Color(155,216,207):new Color(222,211,183));
            g.drawString(hbnet.Privacy.message(msg),x+9,y+12+(index-start-1)*20);
        }
    }
    /** In-van board: actual individual sanity, deliberately approximate activity history. */
    /** Hunter-only 2D labels projected from real 3D sprite locations after depth rendering. */
    private void drawHunterNameplates(Graphics2D g,int viewHeight){
        g.setFont(new Font(Font.MONOSPACED,Font.BOLD,13));
        FontMetrics metrics=g.getFontMetrics();
        for(var entry:peers.entrySet()){
            String label=hbnet.Privacy.friend(entry.getKey(),hunterNames.get(entry.getKey()));
            if(label==null||label.isBlank())continue;
            SceneRenderer.Nameplate anchor=renderer.teammateNameplate(map,entry.getValue());
            if(anchor==null)continue;
            GraphicsOptions.Viewport area=GraphicsOptions.current().viewport(getWidth(),viewHeight);
            int px=area.x()+(int)Math.round(anchor.x()*area.width()/(double)renderer.width());
            int py=area.y()+(int)Math.round(anchor.y()*area.height()/(double)renderer.height());
            int width=metrics.stringWidth(label)+12;
            int left=Math.max(4,Math.min(getWidth()-width-4,px-width/2));
            if(py<metrics.getHeight()+4||py>viewHeight-6||width>=getWidth()-8)continue;
            int top=py-metrics.getAscent()-7;
            g.setColor(new Color(9,16,21,190));g.fillRoundRect(left,top,width,
                metrics.getHeight()+6,7,7);
            g.setColor(new Color(179,219,224));
            g.drawRoundRect(left,top,width,metrics.getHeight()+6,7,7);
            g.setColor(new Color(245,248,240));
            g.drawString(label,left+6,py);
        }
    }
    private void drawVanMeters(Graphics2D g,int h){
        int w=Math.min(212,Math.max(160,getWidth()/4)),left=getWidth()-w-12,top=85;
        int height=275;
        g.setColor(new Color(12,17,25,207));g.fillRoundRect(left,top,w,height,8,8);
        g.setColor(new Color(219,208,177));g.setFont(new Font(Font.MONOSPACED,Font.BOLD,12));
        g.drawString("VAN / TEAM METERS",left+10,top+19);
        g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,11));
        if(meters==null){g.drawString("Sampling...",left+10,top+39);return;}
        int[] sanity=meters.sanity();
        for(int i=0;i<6;i++){
            int y=top+42+i*22,value=sanity[i];
            g.setColor(new Color(209,219,223));
            g.drawString("H"+(i+1)+" "+(value<0?"--":value+"%"),left+10,y);
            g.setColor(new Color(45,54,60));g.fillRect(left+64,y-9,w-74,8);
            if(value>=0){
                g.setColor(value<35?new Color(209,113,115):new Color(126,199,168));
                g.fillRect(left+64,y-9,(w-74)*value/100,8);
            }
        }
        g.setColor(new Color(180,200,203));g.drawString("ACTIVITY ~"+meters.activity()+"/10",left+10,top+186);
        int x0=left+10,y0=top+205,plotWidth=w-20,plotHeight=42;
        g.setColor(new Color(35,46,58));g.fillRect(x0,y0,plotWidth,plotHeight);
        int size=activityHistory.size(),index=0,prevX=-1,prevY=-1;
        g.setColor(new Color(147,213,190));
        for(int val:activityHistory){
            int px=x0+(size<=1?0:index*plotWidth/(size-1));
            int py=y0+plotHeight-3-val*(plotHeight-7)/10;
            if(prevX>=0)g.drawLine(prevX,prevY,px,py);
            prevX=px;prevY=py;index++;
        }
        g.setColor(new Color(183,188,198));g.drawString("NOISY / NOT EXACT",left+10,top+264);
    }
    /** One compact casebook with instrument results, observations and type reference. */
    private static final int NOTE_LEFT=20, NOTE_TOP=82, NOTE_ROW_HEIGHT=22;
    private int noteWidth(){return Math.min(getWidth()-40,750);}
    private int noteFirst(){
        int count=GhostFieldGuide.activeClues().length;
        return Math.max(0,Math.min(Math.max(0,count-11),guideCursor-5));
    }
    /** Clicking never invokes the host identity validator, only submits a hunter note. */
    boolean handleJournalClick(int x,int y,boolean uncertain){
        if(!casefileOpen||journalPage!=1)return false;
        int width=noteWidth(),right=NOTE_LEFT+width-420;
        if(x>=NOTE_LEFT+10&&x<right-8&&y>=NOTE_TOP+60
                &&y<NOTE_TOP+60+11*NOTE_ROW_HEIGHT){
            int row=(y-(NOTE_TOP+60))/NOTE_ROW_HEIGHT,at=noteFirst()+row;
            GhostFieldGuide.Clue[] clues=GhostFieldGuide.activeClues();
            if(at>=clues.length)return true;
            guideCursor=at;
            GhostFieldGuide.Clue clue=clues[at];
            FieldJournal.Status current=fieldNotes.status(clue);
            FieldJournal.Status next=uncertain
                ?(current==FieldJournal.Status.UNSURE?FieldJournal.Status.UNKNOWN
                    :FieldJournal.Status.UNSURE)
                :(current==FieldJournal.Status.SEEN?FieldJournal.Status.UNKNOWN
                    :FieldJournal.Status.SEEN);
            sendAction("mark evidence",()->client.note(clue,next));
            return true;
        }
        int spacing=Math.max(132,(NOTE_LEFT+width-right-18)/3);
        if(x>=right&&x<right+spacing*3
                &&y>=NOTE_TOP+86&&y<NOTE_TOP+86+9*NOTE_ROW_HEIGHT){
            int column=(x-right)/spacing,row=(y-(NOTE_TOP+86))/NOTE_ROW_HEIGHT;
            int index=column*9+row;
            GhostIdentity.Type[] all=GhostIdentity.Type.values();
            if(index<all.length){
                selectedGuess=all[index];
                feedback="YOUR GHOST CHOICE: "+selectedGuess+" / P TO SUBMIT";
            }
            return true;
        }
        return false;
    }
    private void drawFieldJournal(Graphics2D g,int viewHeight){
        int left=NOTE_LEFT,top=NOTE_TOP,width=noteWidth();
        int height=Math.max(175,Math.min(viewHeight-100,390));
        g.setColor(new Color(15,18,26,244));g.fillRoundRect(left,top,width,height,7,7);
        g.setColor(new Color(218,200,158));g.drawRoundRect(left,top,width,height,7,7);
        g.setFont(new Font(Font.MONOSPACED,Font.BOLD,14));
        g.drawString(journalPage==1?"EVIDENCE / PLAYER NOTES":"GHOST ARCHIVE / TAB: LOG",
            left+13,top+24);
        if(journalPage==1){
            GhostFieldGuide.Clue[] clues=GhostFieldGuide.activeClues();
            int first=noteFirst();
            int right=left+width-420;
            g.setColor(new Color(207,195,172));
            g.setFont(new Font(Font.MONOSPACED,Font.BOLD,13));
            g.drawString("MANUAL CHECKLIST",left+12,top+43);
            for(int row=0;row<11&&first+row<clues.length;row++){
                int at=first+row,y=top+60+row*NOTE_ROW_HEIGHT+12;
                GhostFieldGuide.Clue clue=clues[at];
                FieldJournal.Status mark=fieldNotes.status(clue);
                boolean focused=guideCursor==at;
                g.setColor(focused?new Color(246,214,148):new Color(185,182,174));
                g.drawRect(left+15,y-10,12,12);
                if(mark==FieldJournal.Status.SEEN){
                    g.fillRect(left+18,y-7,7,7);
                }else if(mark==FieldJournal.Status.UNSURE)g.drawString("?",left+17,y+1);
                g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,12));
                String label=clue.label;
                int cap=Math.max(12,(right-left-62)/7);
                if(label.length()>cap)label=label.substring(0,cap-1)+"…";
                g.drawString(label,left+34,y);
            }
            g.setColor(new Color(211,191,144));
            g.drawLine(right-12,top+35,right-12,top+height-36);
            g.setFont(new Font(Font.MONOSPACED,Font.BOLD,13));
            g.drawString("GHOST TYPES",right,top+45);
            int remaining=GhostFieldGuide.shortlist(fieldNotes).size();
            g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,11));
            g.setColor(new Color(188,190,181));
            g.drawString(remaining+"/"+GhostIdentity.Type.values().length
                +" match YOUR notes",right,top+65);
            int spacing=Math.max(132,(left+width-right-18)/3);
            GhostIdentity.Type[] all=GhostIdentity.Type.values();
            for(int i=0;i<all.length;i++){
                GhostIdentity.Type type=all[i];
                boolean possible=GhostFieldGuide.remainsPossible(type,fieldNotes);
                int x=right+(i/9)*spacing,y=top+98+(i%9)*NOTE_ROW_HEIGHT;
                if(type==selectedGuess){
                    g.setColor(new Color(165,169,156,70));
                    g.fillRoundRect(x-3,y-14,spacing-8,19,4,4);
                }
                g.setFont(new Font(Font.MONOSPACED,type==selectedGuess?Font.BOLD:Font.PLAIN,12));
                g.setColor(!possible?new Color(103,105,112):
                           type==selectedGuess?new Color(244,211,139):
                           new Color(223,224,209));
                g.drawString(type.name().replace('_',' '),x,y);
                if(!possible){
                    int lineWidth=Math.min(spacing-15,g.getFontMetrics().stringWidth(type.name()));
                    g.drawLine(x,y-4,x+lineWidth,y-4);
                }
            }
            g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,11));
            g.setColor(new Color(183,190,201));
            g.drawString("CLICK / SPACE: tick   RIGHT CLICK: ?   UP/DOWN: scroll",
                left+13,top+height-14);
            g.drawString("Ghost names select a GUESS; nothing is verified",right,top+height-32);
        }else{
            GhostArchiveScreen.draw(g,left,top,width,height,guideGhostIndex);
        }
    }
    /** Archive navigation is local to the reference; no host deduction packet. */
    boolean handleArchiveClick(int x,int y){
        if(!casefileOpen||journalPage!=2)return false;
        int height=Math.max(175,Math.min(getHeight()-100,390));
        int direction=GhostArchiveScreen.pageDirection(
            x,y,NOTE_LEFT,NOTE_TOP,noteWidth(),height);
        if(direction==0)return false;
        guideGhostIndex=Math.floorMod(guideGhostIndex+direction,GhostIdentity.Type.values().length);
        return true;
    }
    @Override public void keyPressed(KeyEvent e){
        try{
        if(perfHud.captureHotkey(e,"lan-hunter")){
            feedback=perfHud.captureStatus();repaint();return;
        }
        perfHud.noteInput(e);
        if(DebugPerformanceHud.hotkey(e)){repaint();return;}
        if(e.getKeyCode()==KeyEvent.VK_TAB){
            if(ledgerTabHeld)return;
            ledgerTabHeld=true;
            if(opening!=null){opening.close();opening=null;}
            if(e.isShiftDown()&&casefileOpen){
                journalPage=(journalPage+1)%3;keys.clear();mouseLook.release();repaint();
            }else toggleEvidenceLedger();
            e.consume();return;
        }
        if(opening!=null){
            if(e.getKeyCode()==KeyEvent.VK_SPACE
                ||e.getKeyCode()==KeyEvent.VK_ENTER
                ||e.getKeyCode()==KeyEvent.VK_ESCAPE
                ||e.getKeyCode()==KeyEvent.VK_W
                ||e.getKeyCode()==KeyEvent.VK_A
                ||e.getKeyCode()==KeyEvent.VK_S
                ||e.getKeyCode()==KeyEvent.VK_D){
                opening.close();opening=null;
                keys.clear();mouseLook.resume();
                repaint();
                if(e.getKeyCode()!=KeyEvent.VK_W
                    &&e.getKeyCode()!=KeyEvent.VK_A
                    &&e.getKeyCode()!=KeyEvent.VK_S
                    &&e.getKeyCode()!=KeyEvent.VK_D)return;
            }else return;
        }
        if(chatInput.isVisible())return;
        if(!keys.add(e.getKeyCode()))return;
        if(e.getKeyCode()==KeyEvent.VK_M&&!casefileOpen&&!helpVisible&&health>0&&caseResult.isEmpty()
                &&(interfaceOpen.isEmpty()||mapInterfaceOpen())){
            if(mapInterfaceOpen()){interfaceOpen="";keys.clear();mouseLook.resume();}
            else{
                interfaceOpen=insideVan()?"MAP":"FIELD_MAP";
                currentMapViewport().reset();mapDrag=null;
                if(interfaceOpen.equals("FIELD_MAP"))
                    fieldMapFloor=map.sitePlan().hunterPage(map,renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z);
                vanMapScroll=0;keys.clear();releaseVoice();toolGrip.release();toolPlacement=false;mouseLook.release();
            }
            repaint();return;
        }
        if(!interfaceOpen.isEmpty()){
            if(interfaceOpen.equals("BRIEFING")||interfaceOpen.startsWith("STORY_")){
                if(e.getKeyCode()==KeyEvent.VK_ESCAPE||e.getKeyCode()==KeyEvent.VK_E){
                    interfaceOpen="";keys.clear();mouseLook.resume();
                }else (interfaceOpen.equals("BRIEFING")?assignmentReader:storyReader).key(e.getKeyCode());
                keys.clear();repaint();return;
            }
            if(interfaceOpen.equals("MAP")&&e.getKeyCode()==KeyEvent.VK_C){
                cycleVanCamera();repaint();return;
            }
            if(e.getKeyCode()==KeyEvent.VK_ESCAPE||e.getKeyCode()==KeyEvent.VK_E){
                interfaceOpen="";keys.clear();mouseLook.resume();
            }else if(mapInterfaceOpen()&&(e.getKeyCode()==KeyEvent.VK_EQUALS||e.getKeyCode()==KeyEvent.VK_ADD)){
                changeMapZoom(1,false,0,0);
            }else if(mapInterfaceOpen()&&(e.getKeyCode()==KeyEvent.VK_MINUS||e.getKeyCode()==KeyEvent.VK_SUBTRACT)){
                changeMapZoom(-1,false,0,0);
            }else if(mapInterfaceOpen()&&(e.getKeyCode()==KeyEvent.VK_0||e.getKeyCode()==KeyEvent.VK_NUMPAD0)){
                changeMapZoom(0,false,0,0);
            }else if(mapInterfaceOpen()&&e.getKeyCode()==KeyEvent.VK_HOME){
                setMapPage(interfaceOpen.equals("MAP")?map.sitePlan().vanPage():
                    map.sitePlan().hunterPage(map,renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z));
            }else if(mapInterfaceOpen()&&(e.getKeyCode()==KeyEvent.VK_PAGE_UP||e.getKeyCode()==KeyEvent.VK_RIGHT)){
                setMapPage(currentMapPage()+1);
            }else if(mapInterfaceOpen()&&(e.getKeyCode()==KeyEvent.VK_PAGE_DOWN||e.getKeyCode()==KeyEvent.VK_LEFT)){
                setMapPage(currentMapPage()-1);
            }else if(interfaceOpen.equals("MAP")&&e.getKeyCode()==KeyEvent.VK_UP)vanMapScroll=Math.max(0,vanMapScroll-1);
            else if(interfaceOpen.equals("MAP")&&e.getKeyCode()==KeyEvent.VK_DOWN)vanMapScroll++;
            repaint();return;
        }
        if(e.getKeyCode()==GameControls.HELP){
            helpVisible=!helpVisible;keys.clear();releaseVoice();toolGrip.release();
            if(helpVisible)mouseLook.release();else mouseLook.resume();
            repaint();return;
        }
        if(helpVisible){
            if(e.getKeyCode()==KeyEvent.VK_ESCAPE){helpVisible=false;keys.clear();mouseLook.resume();}
            repaint();return;
        }
        if(e.getKeyCode()==KeyEvent.VK_ESCAPE && casefileOpen){
            casefileOpen=false;keys.clear();mouseLook.resume();repaint();return;
        }
        if(e.getKeyCode()==KeyEvent.VK_J){
            casefileOpen=!casefileOpen;
            if(casefileOpen){journalPage=0;releaseVoice();toolGrip.release();mouseLook.release();keys.clear();}
            else{keys.clear();mouseLook.resume();}
            repaint();return;
        }
        if(casefileOpen&&journalPage==0){
            int rows=Math.min(casefile.size(),Math.min(8,Math.max(1,(Math.max(160,getHeight()-82)-135)/37)));
            if(e.getKeyCode()==KeyEvent.VK_UP){
                casefileScroll=Math.min(Math.max(0,casefile.size()-rows),casefileScroll+1);repaint();return;
            }
            if(e.getKeyCode()==KeyEvent.VK_DOWN){
                casefileScroll=Math.max(0,casefileScroll-1);repaint();return;
            }
        }
        if(casefileOpen&&journalPage==1){
            if(e.getKeyCode()==KeyEvent.VK_UP){guideCursor=(guideCursor+GhostFieldGuide.activeClues().length-1)%GhostFieldGuide.activeClues().length;repaint();return;}
            if(e.getKeyCode()==KeyEvent.VK_DOWN){guideCursor=(guideCursor+1)%GhostFieldGuide.activeClues().length;repaint();return;}
            if(e.getKeyCode()==KeyEvent.VK_SPACE){
                GhostFieldGuide.Clue clue=GhostFieldGuide.activeClues()[guideCursor];
                FieldJournal.Status next=fieldNotes.status(clue)==FieldJournal.Status.SEEN
                    ?FieldJournal.Status.UNKNOWN:FieldJournal.Status.SEEN;
                sendAction("note",()->client.note(clue,next));repaint();return;
            }
        }
        if(casefileOpen&&journalPage==2){
            if(e.getKeyCode()==KeyEvent.VK_LEFT){guideGhostIndex=Math.floorMod(guideGhostIndex-1,GhostIdentity.Type.values().length);repaint();return;}
            if(e.getKeyCode()==KeyEvent.VK_RIGHT){guideGhostIndex=(guideGhostIndex+1)%GhostIdentity.Type.values().length;repaint();return;}
        }
        if(casefileOpen)return; // An open journal never triggers world equipment or movement.
        if(e.getKeyCode()==KeyEvent.VK_V){
            beginVoice(LanChat.Channel.LOCAL);return;
        }
        if(e.getKeyCode()==KeyEvent.VK_C){
            beginVoice(LanChat.Channel.RADIO);return;
        }
        if(e.getKeyCode()==KeyEvent.VK_ENTER){
            releaseVoice();openChat(e.isShiftDown()?LanChat.Channel.RADIO:LanChat.Channel.LOCAL);return;
        }
        if(toolPlacement&&e.getKeyCode()==KeyEvent.VK_ESCAPE){
            toolPlacement=false;toolGrip.release();repaint();return;
        }
        if(e.getKeyCode()==GameControls.SWAP){
            int slot=(activeGearSlot+1)%4;
            clearPlacementSelection();activeGearSlot=slot;
            sendAction("select gear",()->client.selectGearSlot(slot));return;
        }
        switch(e.getKeyCode()){
            case GameControls.DROP -> {
                int id=map.clutter().held(seat);

                if(id>0){int chosen=id;sendAction("drop object",()->client.clutter("DROP",chosen,renderer.pitch));}
                else sendAction("drop equipment",client::dropHeldEquipment);
            }
            case KeyEvent.VK_ESCAPE -> {
                suspendForDialog();
                InGamePauseMenu.execute(this);
            }
            case KeyEvent.VK_E -> {
                if(!interfaceOpen.isEmpty()||helpVisible||opening!=null||chatInput.isVisible())return;
                var dropped=aimedDroppedGear();
                if(dropped!=null)sendAction("pick up gear",()->client.pickupDroppedEquipment(dropped.id()));
                else{var target=focusTarget();if(target!=null)sendAction("interaction",()->client.interact(target,renderer.yaw,renderer.pitch));}
            }
            case KeyEvent.VK_1 -> {
                clearPlacementSelection();activeGearSlot=0;
                selected=LanCase.Tool.EMF;
                sendAction("select gear",()->client.selectGearSlot(0));
            }
            case KeyEvent.VK_2 -> {
                clearPlacementSelection();activeGearSlot=1;
                selected=LanCase.Tool.THERMOMETER;
                sendAction("select gear",()->client.selectGearSlot(1));
            }
            case KeyEvent.VK_3 -> {
                clearPlacementSelection();activeGearSlot=2;
                selected=LanCase.Tool.SPIRIT_BOX;
                sendAction("select gear",()->client.selectGearSlot(2));
            }
            case KeyEvent.VK_4 -> {
                clearPlacementSelection();activeGearSlot=3;
                
                sendAction("select gear",()->client.selectGearSlot(3));
            }
            case GameControls.LIGHT -> sendAction("flashlight",client::toggleFlashlight);
            case GameControls.USE -> {
                if(ToolBeltHud.cameraView(equippedGear[activeGearSlot])){
                    if(toolGrip.held())toolGrip.release();else toolGrip.hold();
                    feedback=!toolGrip.held()?"CAMERA LOWERED":ToolBeltHud.stillCamera(equippedGear[activeGearSlot])
                        ?"CAMERA RAISED / LMB SHUTTER":"VIDEO VIEWFINDER RAISED / G TO PLACE";
                }else{
                    heldUseUntilTick=tick+4;
                    sendAction("use device",()->client.useHeldEquipment());
                }
            }
            case KeyEvent.VK_G -> {
                if(ToolBeltHud.placeable(equippedGear[activeGearSlot])&&!placementPending){
                    toolPlacement=!toolPlacement;toolGrip.release();placementRotation=0;
                }
            }
            case KeyEvent.VK_U -> sendAction("UV",client::scanUv);
            case GameControls.JUMP -> {if(health>0)sendAction("jump",client::jump);}
            case GameControls.CROUCH -> {if(health>0)sendAction("crouch",()->client.crouch(!crouched));}
            case KeyEvent.VK_L -> sendAction("hide",()->client.hide());
            // M opens the full-size van map before ordinary world hotkeys.
            case KeyEvent.VK_K -> showFieldActions();
            case KeyEvent.VK_5 -> sendAction("class "+HunterDiscipline.primary(myClass).label,
                ()->client.skill(HunterDiscipline.primary(myClass)));
            case KeyEvent.VK_6 -> sendAction("class "+HunterDiscipline.secondary(myClass).label,
                ()->client.skill(HunterDiscipline.secondary(myClass)));
            case KeyEvent.VK_LEFT -> renderer.yaw+=.09;
            case KeyEvent.VK_RIGHT -> renderer.yaw-=.09;
            case KeyEvent.VK_UP -> renderer.pitch=Math.min(1.05,renderer.pitch+.06);
            case KeyEvent.VK_DOWN -> renderer.pitch=Math.max(-1.05,renderer.pitch-.06);
            default -> {if(health>0)keys.add(e.getKeyCode());}
        }
        }finally{refreshRealtimeInput();}
    }
    void fieldAction(int action){
        switch(action){
            case 0 -> showEquipmentRack();
            case 1 -> showSupplyStore();
            case 2 -> voiceSettings();
            case 3 -> sendAction("deploy writing book",client::placeBook);
            case 4 -> sendAction("inspect writing book",client::readBook);
            case 5 -> sendAction("retrieve writing book",client::takeBook);
            case 6 -> sendAction("ward",client::ward);
            case 7 -> sendAction("cleansing",client::cleanse);
            case 8 -> sendAction("banishment",client::banish);
            case 9 -> sendAction("absolution",client::absolve);
            case 10 -> sendAction("cross",()->client.deploy(HunterCounters.Kind.CROSS));
            case 11 -> sendAction("throw ward",()->client.deploy(HunterCounters.Kind.WARD));
            case 12 -> sendAction("salt",()->client.deploy(HunterCounters.Kind.SALT));
            case 13 -> consumeMedicine(FieldSupplies.Kind.HEALTH);
            case 14 -> consumeMedicine(FieldSupplies.Kind.SANITY);
            case 15 -> selectedGuess=GhostIdentity.Type.values()[(selectedGuess.ordinal()+1)%GhostIdentity.Type.values().length];
            case 16 -> sendAction("identify",()->client.identify(selectedGuess));
            case 17 -> sendAction("play recording",client::playRecording);
            case 18 -> sendAction("extract",client::extract);
            default -> {}
        }
    }
    private void showFieldActions(){
        suspendForDialog();
        try{fieldAction(GameControls.choose(this,"Equipment rack","Supplies","Voice settings",
            "Place writing book","Inspect writing book","Retrieve writing book","Place ward",
            "Cleanse anchor","Banish","Absolve","Deploy cross","Throw ward","Deploy salt",
            "Health medicine","Sanity medicine","Next ghost guess: "+selectedGuess,
            "Submit ghost guess: "+selectedGuess,"Play recording","Extract at van"));}
        finally{keys.clear();mouseLook.resume();requestFocusInWindow();}
    }
    private int repeatInterval(){
        String held=equippedGear[activeGearSlot];
        if(!ToolBeltHud.repeatable(held))return Integer.MAX_VALUE;
        try{return Math.max(4,EquipmentTiers.stage(held,
            equipmentTier.getOrDefault(held,EquipmentTiers.Tier.I)).intervalTicks());}
        catch(IllegalArgumentException bad){return 10;}
    }
    private void useMouseTool(){
        String held=equippedGear[activeGearSlot];
        if(ToolBeltHud.placeable(held)||FieldEquipment.EMPTY.equals(held))return;
        if(lastRepeatTick==tick)return;
        lastRepeatTick=tick;
        if(ToolBeltHud.switchable(held)){
            if(held.equals("UV_LIGHT"))sendAction("UV inspection",client::scanUv);
            return; // powered light emits continuously, switch stays on RMB
        }
        if(held.equals("PHOTO_CAMERA")){
            if(!ToolBeltHud.shutterAllowed(held,toolGrip.held())){
                feedback="PRESS F TO RAISE CAMERA FIRST";return;
            }
            // Exactly one outstanding exposure: never match a subsequent frame
            // to an earlier host acknowledgement.
            if(pendingPhoto!=null){feedback="AWAITING CAMERA SHUTTER ACCEPTANCE";return;}
            try{
                updateCameraAttention(-2);
                shutterBodies.clear();
                shutterClock=tick*.1;
                pendingPhoto=CameraSnapshot.network(photoRenderer,renderer,map,
                    new ArrayList<>(peers.values()),client.supportsWitnessOptics()?null:apparition,shutterClock,
                    List.copyOf(counterMarks),
                    equipmentTier.getOrDefault("PHOTO_CAMERA",EquipmentTiers.Tier.I));
                client.turn(Math.floorMod((int)Math.round(Math.toDegrees(renderer.yaw)),360),
                    (int)Math.round(renderer.pitch*1000));
                client.useHeldEquipment();
                feedback="Awaiting host photograph acceptance";
            }catch(IOException|RuntimeException error){
                pendingPhoto=null;
                feedback="CAMERA CAPTURE FAILED: "+error.getMessage();
            }
            return;
        }
        sendAction("use device",client::useHeldEquipment);
    }
    private void placeCurrentTool(){
        if(placementPending||!ToolBeltHud.placeable(equippedGear[activeGearSlot]))return;
        String held=equippedGear[activeGearSlot];
        if(health<=0||!caseResult.isEmpty())return;
        try{
            if(held.equals("FLASHLIGHT")||held.equals("FIRELIGHT"))
                client.placeHeldEquipment();
            else client.useHeldEquipment(placementRotation);
            placementPending=true;placementPendingTool=held;
            feedback="AWAITING HOST PLACEMENT: "+held;
        }catch(IOException|IllegalArgumentException error){
            feedback="PLACEMENT NOT SENT: "+error.getMessage();
        }
        repaint();
    }
    private LanDroppedGear.Drop aimedDroppedGear(){
        return LanDroppedGear.aimed(renderer.droppedGear.values(),seat,map,
            renderer.x,renderer.eyeHeight,renderer.z,renderer.yaw);
    }
    private InteractionFocus.Target focusTarget(){
        return InteractionFocus.pick(map,new LooseClutter.Observer(seat,renderer.x,renderer.eyeHeight-eyeOffset(),renderer.z,renderer.yaw,renderer.pitch,health>0&&!concealed,eyeOffset()),rackSnapshot.stock());
    }
    @FunctionalInterface private interface NetworkAction {void run()throws IOException;}
    private void sendAction(String verb,NetworkAction action){
        if(!caseResult.isEmpty())return;
        if(health==0){feedback="INCAPACITATED - CANNOT "+verb.toUpperCase();return;}
        try{action.run();feedback="Awaiting host "+verb+" result";}
        catch(IOException ex){feedback="LAN "+verb+" failed: "+ex.getMessage();}
    }
    public LanCase.Tool selectedTool(){return selected;}
    public String caseFeedback(){return feedback;}
    @Override public void keyReleased(KeyEvent e){
        perfHud.captureKeyReleased(e);
        perfHud.noteInput(e);
            if(e.getKeyCode()==KeyEvent.VK_E)interactionHeld=false;
        if(e.getKeyCode()==KeyEvent.VK_TAB)ledgerTabHeld=false;
        keys.remove(e.getKeyCode());
        if(e.getKeyCode()==KeyEvent.VK_V&&heldVoice==LanChat.Channel.LOCAL)releaseVoice();
        if(e.getKeyCode()==KeyEvent.VK_C&&heldVoice==LanChat.Channel.RADIO)releaseVoice();
        refreshRealtimeInput();
    }
    @Override public void keyTyped(KeyEvent e){}
    @Override public void focusGained(FocusEvent e){}
    @Override public void focusLost(FocusEvent e){releaseCameraAttention();interactionHeld=false;ledgerTabHeld=false;toolGrip.release();toolPlacement=false;
        perfHud.captureFocusLost();
        keys.clear();releaseVoice();mouseLook.release();refreshRealtimeInput();
    }
}
