package org.beckenburg;

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import dev.mrcalzon.lighting.LightingModule;
import dev.mrcalzon.lighting.LightingFrameProfiler;

/** True perspective-triangle software rasterizer, depth tested at a period-appropriate 320x200. */
public final class SceneRenderer {
    public static final int W=320,H=200;
    private static final double NEAR=.065;
    private final boolean morrowFloorNormal=MorrowFloorNormal.enabled();
    private final boolean siteFinishNormals=SiteNormalMap.enabled();
    private final boolean worldResidentEnabled=!Boolean.getBoolean("beckenburg.world.resident.disabled");
    private LightingModule.Settings lightingSettings=LightingModule.current();
    private final LightingFrameProfiler lightingProfiler=new LightingFrameProfiler(120);
    private final boolean lightingPerfLog=Boolean.getBoolean("beckenburg.lighting.profile");
    private long lastLightingPerfLog;
    public LightingFrameProfiler.Snapshot lightingPerformance(){return lightingProfiler.snapshot();}
    private void recordLightingFrame(long total,long build,long raster,long psx,long effects,
                                     long triangles,boolean gpu){
        var light=lastFrameDiagnostics.lighting();
        lightingProfiler.record(total,build,raster,psx,effects,triangles,
            light.shadowRays()+light.normalRays(),light.invalidatedCells(),
            gpu&&!lastGpuReadbackFresh);
        if(lightingPerfLog){
            long now=System.nanoTime();
            if(now-lastLightingPerfLog>=5_000_000_000L){
                lastLightingPerfLog=now;
                var p=lightingProfiler.snapshot();
                if(p.samples()>=10)BeckenburgDiagnostics.record(
                    "LIGHTING PERF frame_ms_p50="+p.frameP50Ms()
                    +" p95="+p.frameP95Ms()+" p99="+p.frameP99Ms()
                    +" scene_p95="+p.sceneP95Ms()+" raster_p95="+p.rasterP95Ms()
                    +" psx_post_p95="+p.psxPostP95Ms()
                    +" effects_post_p95="+p.effectsPostP95Ms()
                    +" post_total_p95="+p.postTotalP95Ms()
                    +" peak_triangles="+p.peakTriangles()
                    +" peak_shadow_rays="+p.peakShadowRays()
                    +" peak_invalidated_cells="+p.peakInvalidatedCells()
                    +" gpu_readback_misses="+p.gpuReadbackMisses()
                    +" resident_world_bytes="+residentWorldBytes
                    +" house_shell_bytes="+shellResidentBytes
                    +" stable_gpu_cache_bytes="+stableGpuBytes
                    +" transient_budget_fallbacks="+residentWorldBudgetFallbacks);
            }
        }
    }
    private boolean changedOnlyLighting(){
        return lightingSettings.changedOnlyVertices()
            &&!Boolean.getBoolean("beckenburg.lighting.changedOnly.disabled");
    }
    private boolean lightDependenciesEnabled(){
        return changedOnlyLighting()&&lightingSettings.dependencyReuse()
            &&!Boolean.getBoolean("beckenburg.lighting.factorDependencies.disabled");
    }
    // Still photographs need an exact synchronous lens frame, not an earlier
    // asynchronous GPU readback. Normal gameplay continues using the GPU.
    private boolean photographicSoftwareRaster;
    void photographicSoftwareRaster(){photographicSoftwareRaster=true;}
    /** Only the exact capture call uses the synchronous in-game software rasterizer.
     * Restore GPU availability even if rendering throws, so the human editor and
     * normal game keep their own GPU frame pipeline. Never return stale readback.
     */
    void renderExactFrame(Runnable rendering){
        Objects.requireNonNull(rendering);
        boolean previouslyPhotographic=photographicSoftwareRaster;
        photographicSoftwareRaster=true;
        try{rendering.run();}
        finally{photographicSoftwareRaster=previouslyPhotographic;}
    }
    private boolean gpuAvailable(){return !photographicSoftwareRaster&&GpuWorldRenderer.active()!=null;}
    private int renderWidth=W,renderHeight=H;
    private double nativeFocal=153; // fixed vertical lens; widescreen adds peripheral geometry
    private double focal=nativeFocal;
    public void setFieldOfView(double degrees){
        if(!Double.isFinite(degrees)||degrees<35||degrees>135)
            throw new IllegalArgumentException("unsupported optical field of view");
        nativeFocal=(W*.5)/Math.tan(Math.toRadians(degrees/2));
        focal=nativeFocal*renderHeight/H;
    }
    public double fieldOfView(){return Math.toDegrees(2*Math.atan((W*.5)/nativeFocal));}
    public int width(){return renderWidth;}
    public int height(){return renderHeight;}
    /** Real render-target resizing, with bounded CPU/memory cost. */
    public void setRenderSize(int width,int height){
        long pixelLimit=GpuWorldRenderer.active()!=null&&GpuWorldRenderer.active().ready()
            ?2073600L:1500000L;
        if(width<160||height<120||width>1920||height>1080||(long)width*height>pixelLimit)
            throw new IllegalArgumentException("software render size out of range");
        if(width==renderWidth&&height==renderHeight)return;
        renderWidth=width;renderHeight=height;
        frame=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        pixels=((DataBufferInt)frame.getRaster().getDataBuffer()).getData();
        depths=new double[width*height];
        // A resized or disabled effects pipeline must not pin the previous
        // full-resolution scratch buffer (up to 8 MiB at 1080p).
        graphicsEffectsScratch=null;
        focal=nativeFocal*height/H;
    }
    private static final int[] BAYER={0,8,2,10,12,4,14,6,3,11,1,9,15,7,13,5};
    private record Point(double x,double y,double z) { }
    private record Vertex(Point p,double u,double v,double r,double g,double b) { Vertex(Point p,double u,double v){this(p,u,v,-1,-1,-1);} }
    private record Face(Point a,Point b,Point c,int color,int material,double au,double av,double bu,double bv,double cu,double cv,int room,Point na,Point nb,Point nc) {
        Face(Point a,Point b,Point c,int color,int material,double au,double av,double bu,double bv,double cu,double cv){this(a,b,c,color,material,au,av,bu,bv,cu,cv,-1,null,null,null);}
        Face(Point a,Point b,Point c,int color,int material,double au,double av,double bu,double bv,double cu,double cv,int room){this(a,b,c,color,material,au,av,bu,bv,cu,cv,room,null,null,null);}
        Face owned(int id){return new Face(a,b,c,color,material,au,av,bu,bv,cu,cv,id,na,nb,nc);}
    }
    private BufferedImage frame = new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
    private int[] pixels=((DataBufferInt)frame.getRaster().getDataBuffer()).getData();
    /** Allocated once per active framebuffer resolution when AA or chromatic
     * sampling needs an unmodified source. Never cloned on each game frame. */
    private int[] graphicsEffectsScratch;
    private void applyGraphicsEffects(double clock){
        var options=GraphicsOptions.current();
        if(options.antialias()!=GraphicsOptions.Antialias.OFF||options.chromatic()){
            if(graphicsEffectsScratch==null||graphicsEffectsScratch.length!=pixels.length)
                graphicsEffectsScratch=new int[pixels.length];
        }
        GraphicsEffects.apply(pixels,renderWidth,renderHeight,options,clock,graphicsEffectsScratch);
    }
    private double[] depths=new double[W*H];
    private PsxPipeline.Preset psxPreset=PsxPipeline.selected();
    public PsxPipeline.Preset psxPreset(){return psxPreset;}
    public void setPsxPreset(PsxPipeline.Preset preset){
        psxPreset=java.util.Objects.requireNonNull(preset,"PSX preset");
    }
    /** The architectural plan is authored in world metres, independent of the tile renderer. */
    public double x=20.5,z=27.5,yaw=-Math.PI/2,pitch=-.09;
    /** Actual current eye elevation in world space; supports real stair ascent. */
    public double eyeHeight=1.62;
    /** Physical support for solo evidence when the camera eases between postures. */
    public double playerFeetElevation=Double.NaN;
    public boolean lamp=true;
    public double lampReach=7.5,lampIntensity=.72;
    public double lampWidth=.44;
    public boolean uvLamp;
    public EquipmentTiers.Tier uvTier=EquipmentTiers.Tier.I;
    public List<UvEvidenceMarks.Mark> uvMarks=List.of();
    public int uvTick;
    private static int UV_RESIDUE=-3;
    public boolean flameLamp;
    /** Cosmetic effects follow received authority, never determine paranormal evidence. */
    public GhostIdentity.Rite activeRite;
    LevelDefinition.Vec cameraOrb;
    private List<Apparition> additionalGhostBodies=List.of();
    private List<GhostHauntingFolio.Occurrence> hauntings=List.of();
    public void setHauntings(List<GhostHauntingFolio.Occurrence> events){
        hauntings=List.copyOf(events);
    }
    /** Already per-viewer-authorized bodies only; no client-side ghost guessing. */
    public void setAdditionalGhostBodies(List<Apparition> visible){
        additionalGhostBodies=List.copyOf(visible);
    }
    public int strikeUntilTick=-1;
    /** Real tier optics controls actual in-world illumination, not a HUD indicator. */
    public void setLampHardware(EquipmentTiers.Tier tier,boolean flameOnly){
        if(tier==null)throw new IllegalArgumentException("flashlight tier required");
        flameLamp=flameOnly;
        var hardware=HandheldLighting.flashlight(tier);
        lampReach=flameOnly?3.5:hardware.reach();
        lampIntensity=flameOnly?.30:hardware.intensity();
        lampWidth=hardware.width();
    }
    public double lampBeam(double depth,double aim){return lamp&&depth>0?lampIntensity*Math.max(0,1-depth/lampReach)*(flameLamp?1:Math.max(0,1-aim/lampWidth)):0;}
    /** Solo environment presets; default multipliers retain legacy LAN lighting. */
    public double environmentLight=1.0,fogDensity=1.0;
    private final LevelAtmosphere levelAtmosphere=new LevelAtmosphere();
    private LevelAtmosphere.Frame atmosphereFrame=new LevelAtmosphere.Frame(0,0,0,6,24);
    public LevelAtmosphere.Frame atmosphereFrame(){return atmosphereFrame;}
    private void finishWorldAtmosphere(){
        atmosphereFrame=levelAtmosphere.inspect(depths,renderWidth,renderHeight,
            focal,Math.max(1,fogDensity)*weatherFogScale,
            LevelAtmosphere.fogColour(weatherFx.sky()));
    }
    private EvidenceSignals.Weather weatherKind=EvidenceSignals.Weather.CLEAR;
    private int weatherIntensity=1;
    private final dev.mrcalzon.weather.WeatherModule weatherFx=
        new dev.mrcalzon.weather.WeatherModule(0x4245434b454e4255L);
    private boolean weatherInitialized;
    private MissionWeather.State lastWeatherState;
    private int weatherRevision=-1;
    public dev.mrcalzon.weather.WeatherModule weatherModule(){return weatherFx;}
    private double lastWeatherClock=Double.NaN,weatherLightScale=1.0,weatherFogScale=1.0;
    {
        weatherFx.setTimeOfDay(.86);
        weatherFx.pauseClock(true);
        weatherFx.weather().setMaxFlash(.12);
    }
    public void setWeather(MissionWeather.State state){
        if(state==null)throw new IllegalArgumentException("weather state");
        lastWeatherState=state;
        if(weatherInitialized&&weatherRevision==state.revision()
                &&weatherKind==state.weather()&&weatherIntensity==state.intensity())return;
        weatherKind=state.weather();weatherIntensity=state.intensity();
        weatherRevision=state.revision();
        double baseC=switch(state.season()){
            case WINTER -> -6;case SPRING -> 7;case SUMMER -> 19;case AUTUMN -> 8;
        };
        weatherFx.setTemperature(state.moduleType().snow>0?Math.min(-4,baseC):baseC);
        weatherFx.setWeather(state.moduleType(),weatherInitialized?6.0+state.intensity()*2.0:0);
        double wind=switch(state.weather()){
            case CLEAR,FOG,DENSE_FOG,MIASMA,HEATWAVE->.7+state.intensity()*.35;
            case OVERCAST,DRIZZLE,RAIN,SNOW,ASHFALL->2.0+state.intensity()*1.4;
            case HEAVY_RAIN,THUNDERSTORM,SLEET,HAIL->4.5+state.intensity()*2.2;
            case BLIZZARD,DUST_STORM,WIND->8.0+state.intensity()*3.0;
        };
        weatherFx.weather().setWind(wind,1.8);
        weatherInitialized=true;
    }
    public boolean environmentPowerOn=true;
    /** Authoritative book-deployment signal; all investigator views share its room. */
    public int placedWritingBookRoom=-1;
    public double writingBookX,writingBookY,writingBookZ;
    public boolean writingBookHasPosition;
    public EquipmentTiers.Tier writingBookTier=EquipmentTiers.Tier.I;
    public GhostWriting.Style writingBookStyle;
    public final java.util.Map<Integer,VanTripods.Stand> tripods=new java.util.HashMap<>();
    public final java.util.Map<String,LanPortableLights.Light> portablePositions=new java.util.HashMap<>();
    public final java.util.Map<Long,LanDroppedGear.Drop> droppedGear=new java.util.HashMap<>();
    // Local-only placement is handed over by InvestigationSession, not guessed
    // by the renderer. Network sessions use the separate host marks instead.
    private InvestigationSession.PlacedSalt soloPlacedSalt;
    public final java.util.Map<Integer,LanVideoCameras.Camera> videoCameras=
        new java.util.HashMap<>();
    public final java.util.Map<Integer,VanSensorStations.Station> sensorPositions=
        new java.util.HashMap<>();
    public final java.util.Map<Integer,LanDotsProjectors.Placement> dotsPositions=
        new java.util.HashMap<>();
    public record IncenseSmoke(int room,double x,double z,int untilTick){
        public IncenseSmoke{
            if(room<0||room>=HouseMap.ROOM_COUNT||!Double.isFinite(x)
                    ||!Double.isFinite(z)||untilTick<0)
                throw new IllegalArgumentException("invalid burning item");
        }
    }
    public final java.util.List<IncenseSmoke> incense=new java.util.ArrayList<>();
    public int dotsPassRoom=-1,dotsPassUntil=-1;
    public final java.util.Map<Integer,StructuredLightVolume.Contact> laserContacts=new java.util.HashMap<>();
    public final java.util.Map<Integer,Boolean> dotsPowered=new java.util.HashMap<>();
    public final java.util.Map<Integer,Boolean> laserPowered=new java.util.HashMap<>();
    private static final int OPTICAL_SIGNAL=-4;
    public double dotsPassX,dotsPassY,dotsPassZ;
    public RoomLighting roomLights;
    public int roomLightTick;
    public int hidingDensity=70;
    /** Empty until an authoritative loadout/profile explicitly supplies owned gear.
     * Never implicitly manufacture free tools as map scenery.
     */
    public java.util.Set<EquipmentLoadout.Item> rackStock=java.util.Set.of();
    /** Host-issued inventory only: do not spawn unpurchased instruments. */
    public java.util.Map<String,EquipmentTiers.Tier> rackToolTiers=java.util.Map.of();
    public java.util.List<VanRackStock.Entry> rackInventory;
    /** Copy real scene state to the dedicated camera lens renderer, never the player's pixels.
     * Host-authorized ghost visibility remains exactly what this hunter can see. */
    void copyPhotographicWorld(SceneRenderer source,EquipmentTiers.Tier tier){
        if(!photographicSoftwareRaster)throw new IllegalStateException("photo renderer must be synchronous");
        Objects.requireNonNull(source);
        Objects.requireNonNull(tier);
        setPsxPreset(source.psxPreset);
        setFieldOfView(EquipmentOptics.forTier(tier).videoFieldOfView());
        x=source.x;z=source.z;yaw=source.yaw;pitch=source.pitch;
        // Camera raised to the viewfinder: lens forward of the hunter's eye,
        // not the world frame or HUD cached at a different pose/tick.
        x+=Math.sin(yaw)*.12;z+=Math.cos(yaw)*.12;
        eyeHeight=source.eyeHeight-.04;
        playerFeetElevation=source.playerFeetElevation;
        setHunterReactions(source.downedHunters,source.hunterPain);
        lamp=source.lamp;lampReach=source.lampReach;
        lampIntensity=source.lampIntensity;lampWidth=source.lampWidth;
        flameLamp=source.flameLamp;
        uvLamp=source.uvLamp;uvTier=source.uvTier;
        uvMarks=source.uvMarks;uvTick=source.uvTick;
        activeRite=source.activeRite;strikeUntilTick=source.strikeUntilTick;
        additionalGhostBodies=source.additionalGhostBodies;
        hauntings=source.hauntings;
        environmentLight=source.environmentLight;fogDensity=source.fogDensity;
        environmentPowerOn=source.environmentPowerOn;
        if(source.lastWeatherState!=null)setWeather(source.lastWeatherState);
        placedWritingBookRoom=source.placedWritingBookRoom;
        writingBookX=source.writingBookX;writingBookY=source.writingBookY;
        writingBookZ=source.writingBookZ;
        writingBookHasPosition=source.writingBookHasPosition;
        writingBookTier=source.writingBookTier;writingBookStyle=source.writingBookStyle;
        soloPlacedSalt=source.soloPlacedSalt;
        roomLights=source.roomLights;roomLightTick=source.roomLightTick;
        hidingDensity=source.hidingDensity;
        rackStock=source.rackStock;rackToolTiers=source.rackToolTiers;
        rackInventory=source.rackInventory;
        tripods.clear();tripods.putAll(source.tripods);
        portablePositions.clear();portablePositions.putAll(source.portablePositions);
        droppedGear.clear();droppedGear.putAll(source.droppedGear);
        videoCameras.clear();videoCameras.putAll(source.videoCameras);
        sensorPositions.clear();sensorPositions.putAll(source.sensorPositions);
        dotsPositions.clear();dotsPositions.putAll(source.dotsPositions);
        incense.clear();incense.addAll(source.incense);
        dotsPassRoom=source.dotsPassRoom;dotsPassUntil=source.dotsPassUntil;
        dotsPassX=source.dotsPassX;dotsPassY=source.dotsPassY;dotsPassZ=source.dotsPassZ;
        laserContacts.clear();laserContacts.putAll(source.laserContacts);
        dotsPowered.clear();dotsPowered.putAll(source.dotsPowered);
        laserPowered.clear();laserPowered.putAll(source.laserPowered);
    }
    public BufferedImage image(){return frame;}
    public int[] pixels(){return pixels;}
    public double[] depths(){return depths;}
    private static int shade(int c,double k){return (Math.min(255,(int)(((c>>16)&255)*k))<<16) |
        (Math.min(255,(int)(((c>>8)&255)*k))<<8) | Math.min(255,(int)((c&255)*k));}
    private static void quad(List<Face> out,Point a,Point b,Point c,Point d,int col) {
        out.add(new Face(a,b,c,col,-1,0,0,0,0,0,0));
        out.add(new Face(a,c,d,col,-1,0,0,0,0,0,0));
    }
    private static void texturedQuad(List<Face> out,Point a,Point b,Point c,Point d,
            int material,double au,double av,double bu,double bv,
            double cu,double cv,double du,double dv,int tint) {
        out.add(new Face(a,b,c,tint,material,au,av,bu,bv,cu,cv));
        out.add(new Face(a,c,d,tint,material,au,av,cu,cv,du,dv));
    }
    private static void texturedBox(List<Face> out,double x,double y,double z,
            double sx,double sy,double sz,int material) {
        Point a=new Point(x,y,z),b=new Point(x+sx,y,z),c=new Point(x+sx,y+sy,z),d=new Point(x,y+sy,z);
        Point e=new Point(x,y,z+sz),f=new Point(x+sx,y,z+sz),g=new Point(x+sx,y+sy,z+sz),h=new Point(x,y+sy,z+sz);
        texturedQuad(out,a,b,c,d,material,0,0,sx,0,sx,sy,0,sy,0xffffff);
        texturedQuad(out,f,e,h,g,material,0,0,sx,0,sx,sy,0,sy,0xd4d4d4);
        texturedQuad(out,e,a,d,h,material,0,0,sz,0,sz,sy,0,sy,0xd0d0d0);
        texturedQuad(out,b,f,g,c,material,0,0,sz,0,sz,sy,0,sy,0xffffff);
        texturedQuad(out,d,c,g,h,material,0,0,sx,0,sx,sz,0,sz,0xffffff);
        texturedQuad(out,e,f,b,a,material,0,0,sx,0,sx,sz,0,sz,0xbebebe);
    }
    private static void box(List<Face> out,double x,double y,double z,double sx,double sy,double sz,int col){
        Point a=new Point(x,y,z),b=new Point(x+sx,y,z),c=new Point(x+sx,y+sy,z),d=new Point(x,y+sy,z);
        Point e=new Point(x,y,z+sz),f=new Point(x+sx,y,z+sz),g=new Point(x+sx,y+sy,z+sz),h=new Point(x,y+sy,z+sz);
        quad(out,a,b,c,d,shade(col,.72));quad(out,f,e,h,g,shade(col,.87));
        quad(out,e,a,d,h,shade(col,.8));quad(out,b,f,g,c,shade(col,.92));
        quad(out,d,c,g,h,shade(col,1.12));quad(out,e,f,b,a,shade(col,.5));
    }

    // Meshes supplied by the owner: true indexed 3D geometry with embedded
    // albedo PNGs. No primitive substitution or image-card stand-ins.
    private final boolean dynamicGeometryEnabled=!Boolean.getBoolean("beckenburg.dynamic.geometry.cache.disabled");
    private static final long DYNAMIC_GEOMETRY_LIMIT=120_000;
    private record DynamicGeometryKey(boolean fixture,int id){}
    private record FixtureMeshPose(String mesh,double x,double y,double z,double scale,double yaw){}
    private record DynamicGeometryEntry(Object pose,List<Face> faces,long frame){}
    private final java.util.Map<DynamicGeometryKey,DynamicGeometryEntry> dynamicGeometry=new java.util.HashMap<>();
    private Object dynamicGeometryMap;
    private long dynamicGeometryFrame,dynamicGeometryTriangles,dynamicGeometryBuilds,dynamicGeometryHits;
    public record DynamicGeometryStats(long builds,long hits,long triangles,long limit,int entries){}
    public DynamicGeometryStats dynamicGeometryStats(){
        return new DynamicGeometryStats(dynamicGeometryBuilds,dynamicGeometryHits,
            dynamicGeometryTriangles,DYNAMIC_GEOMETRY_LIMIT,dynamicGeometry.size());
    }
    private void beginDynamicGeometry(Object map){
        if(dynamicGeometryMap!=map){dynamicGeometry.clear();dynamicGeometryTriangles=0;dynamicGeometryMap=map;}
        dynamicGeometryFrame++;
    }
    // Preserve the House diagnostic entrypoint while Castle shares the same cache.
    private void beginDynamicGeometry(HouseMap map){beginDynamicGeometry((Object)map);}
    private List<Face> dynamicGeometry(DynamicGeometryKey key,Object pose,
            java.util.function.Supplier<List<Face>> build){
        var old=dynamicGeometry.get(key);
        if(old!=null&&old.pose.equals(pose)){
            dynamicGeometryHits++;
            dynamicGeometry.put(key,new DynamicGeometryEntry(pose,old.faces,dynamicGeometryFrame));
            return old.faces;
        }
        if(old!=null){dynamicGeometry.remove(key);dynamicGeometryTriangles-=old.faces.size();}
        var faces=build.get();dynamicGeometryBuilds++;
        // Keep the admitted working set: bypass excess objects instead of
        // evicting every warm object when an edited map exceeds the budget.
        if(dynamicGeometryEnabled&&dynamicGeometryTriangles+faces.size()<=DYNAMIC_GEOMETRY_LIMIT){
            faces=List.copyOf(faces);
            dynamicGeometry.put(key,new DynamicGeometryEntry(pose,faces,dynamicGeometryFrame));
            dynamicGeometryTriangles+=faces.size();
        }
        return faces;
    }
    private void finishDynamicGeometry(){
        var entries=dynamicGeometry.values().iterator();
        while(entries.hasNext()){
            var entry=entries.next();
            if(entry.frame!=dynamicGeometryFrame){dynamicGeometryTriangles-=entry.faces.size();entries.remove();}
        }
    }
    private void looseClutter(List<Face> out,HouseMap map){
        for(var item:map.clutter().states()){
            if(item.holder()==-2)continue;
            out.addAll(dynamicGeometry(new DynamicGeometryKey(false,item.id()),item,
                ()->buildClutterGeometry(item)));
        }
    }
    private static List<Face> buildClutterGeometry(LooseClutter.State item){
            var out=new ArrayList<Face>();
            double cy=Math.cos(item.yaw()),sy=Math.sin(item.yaw()),cr=Math.cos(item.roll()),sr=Math.sin(item.roll());
            for(var t:GlbProps.model(item.kind().mesh()).triangles()){
                var vertices=new GlbProps.Vertex[]{t.a(),t.b(),t.c()};Point[] points=new Point[3];
                for(int i=0;i<3;i++){var v=vertices[i];double vx=v.x(),vy=v.y()-item.kind().half;
                    double rx=vx*cr-vy*sr,ry=vx*sr+vy*cr;
                    points[i]=new Point(item.x()+rx*cy-v.z()*sy,item.y()+ry,item.z()+rx*sy+v.z()*cy);}
                out.add(new Face(points[0],points[1],points[2],0xffffff,t.material(),t.a().u(),t.a().v(),t.b().u(),t.b().v(),t.c().u(),t.c().v()));
            }
        return out;
    }
    private static Point fixturePoint(HauntedFixtures.State f,double x,double y,double z){return new Point(f.x()+f.scale()*(x*Math.cos(f.yaw())-z*Math.sin(f.yaw())),f.y()+y*f.scale(),f.z()+f.scale()*(x*Math.sin(f.yaw())+z*Math.cos(f.yaw())));}
    private void eventFixtures(List<Face> out,HouseMap map){
        for(var f:map.fixtures().states()){
            String mesh=f.kind().mesh();
            boolean embedded=map.fixtures().embedded(f.id());
            if(f.kind()==HauntedFixtures.Kind.TELEVISION)GlbProps.updateTelevision(GlbProps.televisionMaterial(f.x(),f.y(),f.z()),f.active()&&(roomLights==null||roomLights.supplied()),roomLightTick);
            if(!embedded&&mesh!=null&&f.kind()!=HauntedFixtures.Kind.LIGHT_SWITCH){
                double yaw=f.yaw()+(f.active()&&f.kind()==HauntedFixtures.Kind.ALARM_CLOCK?Math.sin(roomLightTick*2)*.018:0);
                var pose=new FixtureMeshPose(mesh,f.x(),f.y(),f.z(),f.scale(),yaw);
                out.addAll(dynamicGeometry(new DynamicGeometryKey(true,f.id()),pose,()->{
                    var faces=new ArrayList<Face>();imported(faces,mesh,f.x(),f.y(),f.z(),f.scale(),yaw);return faces;
                }));
            }
            if(!embedded&&f.active()&&(f.kind()==HauntedFixtures.Kind.FIRE_ALARM||f.kind()==HauntedFixtures.Kind.RADIO||f.kind()==HauntedFixtures.Kind.BOOM_BOX)){
                double y=f.kind()==HauntedFixtures.Kind.FIRE_ALARM?.27:f.kind()==HauntedFixtures.Kind.RADIO?.164:.197;
                int color=f.kind()==HauntedFixtures.Kind.FIRE_ALARM&&roomLightTick%8<4?0xffefd0:0xc29f4c;
                quad(out,fixturePoint(f,-.038,y-.010,.088),fixturePoint(f,.038,y-.010,.088),fixturePoint(f,.038,y+.010,.088),fixturePoint(f,-.038,y+.010,.088),color);
            }
            if(f.water()>0){
                double rx=f.kind()==HauntedFixtures.Kind.SINK_KITCHEN?.32:.175,rz=f.kind()==HauntedFixtures.Kind.SINK_KITCHEN?.145:.13;
                double y=f.kind()==HauntedFixtures.Kind.SINK_KITCHEN?-.181+.130*f.water()/1000.0:-.152+.105*f.water()/1000.0;Point center=fixturePoint(f,0,y,0);
                for(int n=0;n<24;n++){double a=n*Math.PI/12,b=(n+1)*Math.PI/12;
                    Point p=fixturePoint(f,Math.cos(a)*rx,y,Math.sin(a)*rz),q=fixturePoint(f,Math.cos(b)*rx,y,Math.sin(b)*rz);
                    out.add(new Face(center,q,p,n%3==0?0x55757b:0x45656b,-1,0,0,0,0,0,0,f.room()));}
                if(f.active()){
                    double spout=f.kind()==HauntedFixtures.Kind.SINK_KITCHEN?-.04:-.03;
                    Point top=fixturePoint(f,0,.20,spout),bottom=fixturePoint(f,0,y,spout);
                    box(out,top.x-.004,bottom.y,top.z-.004,.008,top.y-bottom.y,.008,0x72969d);
                }
            }
        }
    }
    private static void imported(List<Face> out,String id,
            double x,double y,double z,double scale,double yaw){
        imported(out,id,x,y,z,scale,scale,scale,yaw);
    }
    /** Source triangles with independent axis scales for medieval wall modules. */
    private static void imported(List<Face> out,String id,
            double x,double y,double z,double sx,double sy,double sz,double yaw){
        imported(out,id,GlbProps.model(id),x,y,z,sx,sy,sz,yaw);
    }
    /** Identical production geometry transform for dev-only not-yet-approved source GLBs. */
    private static void imported(List<Face> out,String id,GlbProps.Model model,
            double x,double y,double z,double sx,double sy,double sz,double yaw){
        var variation=FoliageVariation.profile(id,x,z);
        final double cos=Math.cos(yaw+variation.rotation()),sin=Math.sin(yaw+variation.rotation());
        boolean importedNormals=ImportedAssetLibrary.approved(id);
        double height=FoliageVariation.foliage(id)?model.triangles().stream().flatMap(t->java.util.stream.Stream.of(t.a(),t.b(),t.c())).mapToDouble(GlbProps.Vertex::y).max().orElse(1)*sy:1;
        for(GlbProps.Triangle t:model.triangles()){
            GlbProps.Vertex[] vv={t.a(),t.b(),t.c()};
            Point[] pp=new Point[3];
            for(int i=0;i<3;i++){
                GlbProps.Vertex v=vv[i];
                var p=variation.point(sx*v.x(),sy*v.y(),sz*v.z(),height);
                pp[i]=new Point(x+p.x()*cos-p.z()*sin,
                    y+p.y(),z+p.x()*sin+p.z()*cos);
            }
            int material=FoliageVariation.foliage(id)&&FoliageVariation.leafMaterial(GlbProps.materialName(t.material()))?GlbProps.foliageMaterial(t.material(),variation.seed()):t.material();
            out.add(new Face(pp[0],pp[1],pp[2],0xffffff,id.equals("tv_mp_1")&&GlbProps.materialName(t.material()).equals("crt_screen_mp_1")?GlbProps.televisionMaterial(x,y,z):material,
                vv[0].u(),vv[0].v(),vv[1].u(),vv[1].v(),
                vv[2].u(),vv[2].v(),-1,importedNormals?importedNormal(vv[0],sx,sy,sz,cos,sin):null,importedNormals?importedNormal(vv[1],sx,sy,sz,cos,sin):null,importedNormals?importedNormal(vv[2],sx,sy,sz,cos,sin):null));
        }
    }
    /** Authored model directions use the same world inverse-transpose as actual position placement. */
    private static Point importedNormal(GlbProps.Vertex v,double sx,double sy,double sz,double cos,double sin){
        if(sx==0||sy==0||sz==0)return null;double x=v.nx()/sx,y=v.ny()/sy,z=v.nz()/sz,length=Math.hypot(Math.hypot(x,y),z);
        if(length==0||!Double.isFinite(length))return null;x/=length;y/=length;z/=length;return new Point(x*cos-z*sin,y,x*sin+z*cos);
    }
    /** Align castle prop footprints to authored sockets and rest their measured
     * lowest vertex on the supporting surface. GLB source origins are arbitrary. */
    private static final java.util.concurrent.ConcurrentHashMap<String,double[]> CASTLE_BOUNDS=
        new java.util.concurrent.ConcurrentHashMap<>();
    static double[] castleBounds(String id){
        return CASTLE_BOUNDS.computeIfAbsent(id,key->{
            double loX=Double.POSITIVE_INFINITY,hiX=Double.NEGATIVE_INFINITY;
            double loY=Double.POSITIVE_INFINITY,hiY=Double.NEGATIVE_INFINITY;
            double loZ=Double.POSITIVE_INFINITY,hiZ=Double.NEGATIVE_INFINITY;
            for(GlbProps.Triangle t:GlbProps.model(key).triangles())
                for(GlbProps.Vertex v:new GlbProps.Vertex[]{t.a(),t.b(),t.c()}){
                    loX=Math.min(loX,v.x());hiX=Math.max(hiX,v.x());
                    loY=Math.min(loY,v.y());hiY=Math.max(hiY,v.y());
                    loZ=Math.min(loZ,v.z());hiZ=Math.max(hiZ,v.z());
                }
            return new double[]{(loX+hiX)*.5,loY,(loZ+hiZ)*.5,
                hiX-loX,hiY-loY,hiZ-loZ};
        });
    }
    /** Keep diverse authored equipment models inside their individual rack bays.
     * Actual GLB geometry determines the scale; every item remains readable and
     * none may extend beyond the shelf clearance. Calculated only when visible. */
    static double castleExhibitScale(String mesh,double preferred){
        double[] box=castleBounds(mesh);
        double horizontal=Math.max(box[3],box[5]);
        if(horizontal<=0||box[4]<=0)throw new IllegalStateException("Invalid showroom mesh "+mesh);
        return Math.min(preferred,Math.min(.42/horizontal,.48/box[4]));
    }
    private static void castleProp(List<Face> out,String id,double x,double surfaceY,
                                   double z,double scale,double yaw){
        double[] origin=castleBounds(id);
        double cos=Math.cos(yaw),sin=Math.sin(yaw);
        for(GlbProps.Triangle t:GlbProps.model(id).triangles()){
            GlbProps.Vertex[] v={t.a(),t.b(),t.c()};
            Point[] points=new Point[3];
            for(int n=0;n<3;n++){
                double dx=(v[n].x()-origin[0])*scale,dz=(v[n].z()-origin[2])*scale;
                points[n]=new Point(x+dx*cos-dz*sin,
                    surfaceY+(v[n].y()-origin[1])*scale,z+dx*sin+dz*cos);
            }
            out.add(new Face(points[0],points[1],points[2],0xffffff,t.material(),
                v[0].u(),v[0].v(),v[1].u(),v[1].v(),v[2].u(),v[2].v()));
        }
    }
    /** Approved physical deployed D.O.T.S. model selected from the real tier catalog. */
    static String dotsDeployedMesh(EquipmentTiers.Tier tier){
        return EquipmentModelCatalog.variant("DOTS_PROJECTOR",tier,"deployed");
    }

    /** Original mesh triangles retain source UVs and material indices. Their
     * source pivots are NOT assumed to be at the wall/ceiling attachment point.
     * Anchoring to measured source bounds prevents half-embedded floating GLBs.
     */
    private static void mountedLamp(List<Face> out,CastleHubDecor.Light fixture,boolean on){
        String mesh=on?fixture.on():fixture.off();
        GlbProps.Model model=GlbProps.model(mesh);
        // Keep the exact same local pivot when the fixture changes power state.
        // The fitted wall yaw comes from the masonry tangent, not saved drift.
        double[] anchor=castleBounds(fixture.off());
        double ox=anchor[0],oz=anchor[2];
        double oy=fixture.mount()==CastleHubDecor.Mount.CEILING
            ?anchor[1]+anchor[4]:anchor[1]+anchor[4]*.5;
        double s=fixture.scale();
        var wallPose=CastleWallLampMount.resolve(fixture,CastleLevelEdits.current().walls());
        double cy=Math.cos(wallPose.yaw()),sy=Math.sin(wallPose.yaw());
        // The real masonry is 42 cm thick. A 20 cm offset from its centreline
        // still lies *inside* the stone, so never centre the imported sconce
        // on that saved coordinate. Fit its furthest-back triangles instead.
        // Source switch GLBs contain their OWN plate and lever. Sconce steel
        // backing strips are not a universal wall fixture: adding one here
        // produced the reported giant horizontal, stretched switch backplate.
        if(fixture.mount()==CastleHubDecor.Mount.WALL&&wallPose.supported()
                &&!mesh.equals("light_switch_1")){
            var plate=CastleWallLampMount.plate(fixture,wallPose);
            // Reuse the original sconce's weathered steel atlas region, not a flat color
            // or the fluorescent strip. Both power states retain the same metal finish.
            int metal=GlbProps.model(fixture.off()).triangles().get(0).material();
            lampPlate(out,plate,metal);
        }
        for(GlbProps.Triangle t:model.triangles()){
            GlbProps.Vertex[] vv={t.a(),t.b(),t.c()};
            Point[] pp=new Point[3];
            for(int i=0;i<3;i++){
                GlbProps.Vertex v=vv[i];
                double xx=(v.x()-ox)*s,zz=(v.z()-oz)*s;
                pp[i]=new Point(wallPose.x()+xx*cy-zz*sy,
                    fixture.y()+(v.y()-oy)*s,
                    wallPose.z()+xx*sy+zz*cy);
            }
            out.add(new Face(pp[0],pp[1],pp[2],0xffffff,t.material(),
                vv[0].u(),vv[0].v(),vv[1].u(),vv[1].v(),
                vv[2].u(),vv[2].v()));
        }
    }
    private static void lampPlate(List<Face> out,CastleWallLampMount.Plate p,int metal){
        double x=p.x(),y=p.y(),z=p.z(),sx=p.width(),sy=p.height(),sz=p.depth();
        Point a=new Point(x,y,z),b=new Point(x+sx,y,z),c=new Point(x+sx,y+sy,z),d=new Point(x,y+sy,z);
        Point e=new Point(x,y,z+sz),f=new Point(x+sx,y,z+sz),g=new Point(x+sx,y+sy,z+sz),h=new Point(x,y+sy,z+sz);
        for(Point[] side:new Point[][]{{a,b,c,d},{f,e,h,g},{e,a,d,h},{b,f,g,c},{d,c,g,h},{e,f,b,a}})
            texturedQuad(out,side[0],side[1],side[2],side[3],metal,.08,.60,.92,.60,.92,.95,.08,.95,0xffffff);
    }
    /** All investigation locations use placed, licensed scenery GLBs with
     * matching host-side collision. No purchasable tools occur in map furnishings.
     */
    private static void furniture(List<Face> out,int room,HouseMap map){
        double cx=map.centerX(room),cz=map.centerZ(room);
        for(InvestigationSites.Prop prop:InvestigationSites.props(map.site(),room))
            imported(out,prop.mesh(),cx+prop.dx(),prop.y(),cz+prop.dz(),
                prop.scale(),prop.yaw());
    }
    /** Standard van shell and service fixtures. Reused unchanged on every location. */
    private static void vanBox(List<Face> faces,VanStaging van,
            double lx,double y,double lz,double sx,double sy,double sz,int material){
        vanBox(faces,van,lx,y,lz,sx,sy,sz,material,true);
    }
    private static void vanBox(List<Face> faces,VanStaging van,
            double lx,double y,double lz,double sx,double sy,double sz,int material,boolean bottom){
        // Translate all eight corners, preserving van yaw (including ninety-degree sites).
        VanStaging.Position a=van.world(lx,lz),b=van.world(lx+sx,lz),
            c=van.world(lx+sx,lz+sz),d=van.world(lx,lz+sz);
        Point p0=new Point(a.x(),y,a.z()),p1=new Point(b.x(),y,b.z()),
            p2=new Point(c.x(),y,c.z()),p3=new Point(d.x(),y,d.z());
        Point p4=new Point(a.x(),y+sy,a.z()),p5=new Point(b.x(),y+sy,b.z()),
            p6=new Point(c.x(),y+sy,c.z()),p7=new Point(d.x(),y+sy,d.z());
        texturedQuad(faces,p0,p1,p5,p4,material,0,0,sx,0,sx,sy,0,sy,0xffffff);
        texturedQuad(faces,p3,p0,p4,p7,material,0,0,sz,0,sz,sy,0,sy,0xd4d4d4);
        texturedQuad(faces,p1,p2,p6,p5,material,0,0,sz,0,sz,sy,0,sy,0xf1f1f1);
        texturedQuad(faces,p2,p3,p7,p6,material,0,0,sx,0,sx,sy,0,sy,0xdadada);
        texturedQuad(faces,p4,p5,p6,p7,material,0,0,sx,0,sx,sz,0,sz,0xffffff);
        if(bottom)texturedQuad(faces,p3,p2,p1,p0,material,0,0,sx,0,sx,sz,0,sz,0xbebebe);
    }
    /** Two independent cargo leaves pivot around the outer rear jambs.
     * Host collision remains authoritative in VanStaging: shut leaves seal
     * the doorway and opened leaves swing beyond the rear cargo entrance.
     */
    private static void cargoDoorLeaf(List<Face> faces,VanStaging van,boolean left){
        int material=GlbProps.model("ggbot_car08_van_shell").triangles().get(0).material();
        var triangles=VanBodyGeometry.door(left);
        for(var triangle:triangles){
            Point[] outer=new Point[3],inner=new Point[3];
            for(int i=0;i<3;i++){
                var p=VanBodyGeometry.doorPoint(triangle[i],left,van.cargoDoorClosed(),-.015);
                var q=VanBodyGeometry.doorPoint(triangle[i],left,van.cargoDoorClosed(),.025);
                var a=van.world(p[0],p[2]);var b=van.world(q[0],q[2]);
                outer[i]=new Point(a.x(),p[1],a.z());inner[i]=new Point(b.x(),q[1],b.z());
            }
            faces.add(new Face(outer[0],outer[1],outer[2],0xffffff,material,
                triangle[0].u(),triangle[0].v(),triangle[1].u(),triangle[1].v(),triangle[2].u(),triangle[2].v()));
            faces.add(new Face(inner[2],inner[1],inner[0],0xffffff,MaterialAtlas.IRON,0,0,1,0,1,1));
        }
        // Join only the perimeter edges; no internal diagonal seam or floating handle.
        var first=triangles.get(0);var last=triangles.get(2);
        var boundary=left?new VanBodyGeometry.Corner[]{first[0],first[1],last[1],first[2],triangles.get(1)[1]}
            :new VanBodyGeometry.Corner[]{first[0],first[2],last[2],first[1],triangles.get(1)[2]};
        for(int i=0;i<boundary.length;i++){
            Point[] p=new Point[4];var a=boundary[i];var b=boundary[(i+1)%boundary.length];
            int n=0;for(var v:new VanBodyGeometry.Corner[]{a,b,b,a}){
                var q=VanBodyGeometry.doorPoint(v,left,van.cargoDoorClosed(),n<2?-.015:.025);
                var world=van.world(q[0],q[2]);p[n++]=new Point(world.x(),q[1],world.z());
            }
            texturedQuad(faces,p[0],p[1],p[2],p[3],MaterialAtlas.IRON,0,0,1,0,1,.04,0,.04,0xffffff);
        }
        double hinge=left?-VanStaging.HALF_WIDTH:VanStaging.HALF_WIDTH;
        for(double y:new double[]{.78,1.55,2.30})
            vanBox(faces,van,hinge-.022,y,VanStaging.FRONT-.045,.044,.12,.09,MaterialAtlas.IRON);
    }

    /** Fit the shipped textured GGBot van mesh onto the one authoritative
     * playable cargo/cab dimensions. The GLB's original UVs and normals stay
     * untouched. Only the instance-space scale/length are adjusted.
     * Imported car08 includes internal seats/floor: these must not be painted
     * over the existing usable investigation cargo room.
     */
    static double[] vanExteriorLocal(double x,double y,double z){
        double span=VanStaging.REAR+VanStaging.CAB_LENGTH-VanStaging.FRONT;
        return new double[]{x*VanStaging.HALF_WIDTH/VanBodyGeometry.SOURCE_HALF_WIDTH,
            y*VanStaging.ROOF_Y/2.32,
            VanStaging.FRONT+(z-VanBodyGeometry.SOURCE_REAR)*span/(2.04-VanBodyGeometry.SOURCE_REAR)};
    }
    /** The original GLB has a sealed rear cap and passenger interior. Keep the
     * textured *external* metal, cab, windows and volumetric tyres, but cut the
     * rear loading opening and keep the preexisting operational cargo cabin.
     * This is a render-only face selection, never a source asset modification.
     */
    static boolean vanExteriorTriangle(GlbProps.Triangle face){
        var a=face.a();var b=face.b();var c=face.c();
        double maxZ=Math.max(a.z(),Math.max(b.z(),c.z()));
        double minZ=Math.min(a.z(),Math.min(b.z(),c.z()));
        // The rear cargo doors are the game's existing working paired leaves.
        if(maxZ < -1.93)return false;
        // Cab geometry is allowed to remain whole; it is not a walkable room.
        if(minZ>=.90)return true;
        // Do not place the donor vehicle's internal seats/dashboard inside
        // the player's tool rack, monitors or six-person walking aisle.
        boolean exteriorLeft=a.x() < -1.52&&b.x() < -1.52&&c.x() < -1.52;
        boolean exteriorRight=a.x() > 1.52&&b.x() > 1.52&&c.x() > 1.52;
        boolean outsideRoof=a.y()>2.16&&b.y()>2.16&&c.y()>2.16;
        boolean solidTyre=Math.abs(a.x())>1.17&&Math.abs(b.x())>1.17&&
            Math.abs(c.x())>1.17&&a.y()<.87&&b.y()<.87&&c.y()<.87&&
            Math.signum(a.x())==Math.signum(b.x())&&
            Math.signum(b.x())==Math.signum(c.x());
        return exteriorLeft||exteriorRight||outsideRoof||solidTyre;
    }
    /** The model, not box-built panels or flat triangle-fan wheels, is the
     * exterior. This exact helper is used at every investigation site. */
    private static void vanImportedExterior(List<Face> faces,VanStaging van){
        GlbProps.Model source=GlbProps.model("ggbot_car08_van_shell");
        double yaw=van.placement().yaw(),cos=Math.cos(yaw),sin=Math.sin(yaw);
        for(GlbProps.Triangle triangle:source.triangles()){
            if(!vanExteriorTriangle(triangle))continue;
            var vertices=new GlbProps.Vertex[]{triangle.a(),triangle.b(),triangle.c()};
            Point[] pp=new Point[3];
            for(int i=0;i<3;i++){
                double[] local=vanExteriorLocal(vertices[i].x(),vertices[i].y(),vertices[i].z());
                var world=van.world(local[0],local[2]);
                pp[i]=new Point(world.x(),local[1],world.z());
            }
            faces.add(new Face(pp[0],pp[1],pp[2],0xffffff,triangle.material(),
                vertices[0].u(),vertices[0].v(),vertices[1].u(),vertices[1].v(),
                vertices[2].u(),vertices[2].v()));
        }
    }
    /** A real sloped roof section in the van's local coordinate system.
     * The inner roof loses 10% of its horizontal span as it rises from the
     * shoulder line; the outer sheet-metal shell sits beyond that surface.
     */
    private static void vanSlope(List<Face> out,VanStaging van,
                                 double xBottom,double yBottom,
                                 double xTop,double yTop,
                                 double zFront,double zRear,int material){
        var a=van.world(xBottom,zFront);var b=van.world(xBottom,zRear);
        var cc=van.world(xTop,zRear);var d=van.world(xTop,zFront);
        double len=zRear-zFront;
        texturedQuad(out,new Point(a.x(),yBottom,a.z()),
            new Point(b.x(),yBottom,b.z()),
            new Point(cc.x(),yTop,cc.z()),
            new Point(d.x(),yTop,d.z()),material,
            0,0,len,0,len,yTop-yBottom,0,yTop-yBottom,0xffffff);
    }
    /** Finish the measured gap between exterior sheet metal and cargo liner
     * at the actual donor rear opening, so no liner edge hangs behind it. */
    private static void vanRearFrame(List<Face> out,VanStaging van){
        double w=VanStaging.HALF_WIDTH,iw=VanStaging.INTERIOR_HALF_WIDTH;
        double h=VanStaging.ROOF_Y,shoulder=VanStaging.ROOF_SHOULDER_Y,ir=VanStaging.INTERIOR_ROOF_HALF_WIDTH;
        double outerShoulder=VanBodyGeometry.SOURCE_SHOULDER_Y*h/2.32;
        double crown=VanBodyGeometry.SOURCE_CROWN_X*w/VanBodyGeometry.SOURCE_HALF_WIDTH;
        double[][] outer={{-w,VanStaging.FLOOR_Y},{-w,outerShoulder},{-crown,h},{crown,h},{w,outerShoulder},{w,VanStaging.FLOOR_Y}};
        double[][] inner={{-iw,VanStaging.FLOOR_Y},{-iw,shoulder},{-ir,h-.095},{ir,h-.095},{iw,shoulder},{iw,VanStaging.FLOOR_Y}};
        for(int i=0;i<5;i++){
            Point[] p=new Point[4];int n=0;
            for(var q:new double[][]{outer[i],outer[i+1],inner[i+1],inner[i]}){
                var world=van.world(q[0],VanStaging.FRONT+.028);p[n++]=new Point(world.x(),q[1],world.z());
            }
            texturedQuad(out,p[0],p[1],p[2],p[3],MaterialAtlas.IRON,0,0,1,0,1,.15,0,.15,0xffffff);
        }
        vanBox(out,van,-w,VanStaging.FLOOR_Y-.07,VanStaging.FRONT,w*2,.07,.06,MaterialAtlas.IRON);
    }
    /** One complete reusable VAN, shared by solo and network world renderers.
     * Architectural shell, floor, supports and socket data are all local to
     * this module. No Car08 wheel/grille triangles remain inside the cargo.
     */
    private VanStaging cachedVan;
    private boolean cachedVanDoors;
    private java.util.Set<EquipmentLoadout.Item> cachedVanStock=java.util.Set.of();
    private java.util.Map<String,EquipmentTiers.Tier> cachedVanTiers=java.util.Map.of();
    private List<Face> cachedVanFaces=List.of();
    private java.util.List<VanRackStock.Entry> cachedVanInventory;
    private void vanModel(List<Face> faces,VanStaging van,
                          java.util.Set<EquipmentLoadout.Item> stock){
        vanModel(faces,van,stock,null);
    }
    private void vanModel(List<Face> faces,VanStaging van,
                          java.util.Set<EquipmentLoadout.Item> stock,HouseMap map){
        // The 42-position geometry is expensive to decode and transform.
        // Reuse the actual built mesh until the authoritative cargo doors,
        // purchased stock or upgraded LAN equipment changes.
        if(cachedVan==van&&cachedVanDoors==van.cargoDoorClosed()&&
                cachedVanStock.equals(stock)&&cachedVanTiers.equals(rackToolTiers)&&java.util.Objects.equals(cachedVanInventory,rackInventory)){
            appendRetainedWorld(faces,cachedVanFaces,"van",map);
            return;
        }
        List<Face> constructed=new ArrayList<>();
        buildVanModel(constructed,van,stock,map);
        double baseY=van.placement().y();
        if(baseY!=0)constructed.replaceAll(f->new Face(new Point(f.a.x,f.a.y+baseY,f.a.z),new Point(f.b.x,f.b.y+baseY,f.b.z),new Point(f.c.x,f.c.y+baseY,f.c.z),f.color,f.material,f.au,f.av,f.bu,f.bv,f.cu,f.cv,f.room));
        cachedVan=van;
        cachedVanDoors=van.cargoDoorClosed();
        cachedVanStock=java.util.Set.copyOf(stock);
        cachedVanTiers=java.util.Map.copyOf(rackToolTiers);
        cachedVanInventory=rackInventory==null?null:java.util.List.copyOf(rackInventory);
        cachedVanFaces=List.copyOf(constructed);
        appendRetainedWorld(faces,cachedVanFaces,"van",map);
    }
    /** Two procedural metal LCD chassis sizes: real geometry and separate
     * UV-mapped emissive faces. These stay in the resident van mesh; refreshing
     * data changes texture revisions, not the GPU scene or triangle topology. */
    private static Point vanScreenPoint(VanStaging van,VanInteriorLayout.Fixture fixture,
                                       double x,double y,double z){
        double angle=fixture.yaw(),c=Math.cos(angle),s=Math.sin(angle);
        var p=van.world(fixture.localX()+fixture.scale()*(x*c-z*s),
                        fixture.localZ()+fixture.scale()*(x*s+z*c));
        return new Point(p.x(),fixture.y()+fixture.scale()*y,p.z());
    }
    private static void vanScreenQuad(List<Face> faces,VanStaging van,
             VanInteriorLayout.Fixture fixture,double x0,double y0,double x1,
             double y1,double depth,int colour){
        quad(faces,vanScreenPoint(van,fixture,x0,y0,depth),
            vanScreenPoint(van,fixture,x1,y0,depth),
            vanScreenPoint(van,fixture,x1,y1,depth),
            vanScreenPoint(van,fixture,x0,y1,depth),colour);
    }
    private static void vanFlatDisplay(List<Face> faces,VanStaging van,
                                       VanInteriorLayout.Fixture fixture){
        var bounds=VanInteriorLayout.bounds(fixture.mesh());
        double w=bounds.x1(),h=bounds.y1(),z=.018,bezel=.024;
        // Case, inset recessed glass, independent metal bezel and rear panel.
        vanScreenQuad(faces,van,fixture,-w,0,w,h,-.042,0x222b32);
        vanScreenQuad(faces,van,fixture,-w,0,w,bezel,z,0x414b50);
        vanScreenQuad(faces,van,fixture,-w,h-bezel,w,h,z,0x414b50);
        vanScreenQuad(faces,van,fixture,-w,bezel,-w+bezel,h-bezel,z,0x414b50);
        vanScreenQuad(faces,van,fixture,w-bezel,bezel,w,h-bezel,z,0x414b50);
        // Sides of the real monitor housing (no invisible intersecting box).
        for(double xx:new double[]{-w,w})
            quad(faces,vanScreenPoint(van,fixture,xx,0,-.042),
                vanScreenPoint(van,fixture,xx,h,-.042),
                vanScreenPoint(van,fixture,xx,h,z),
                vanScreenPoint(van,fixture,xx,0,z),0x29343a);
        for(double yy:new double[]{0,h})
            quad(faces,vanScreenPoint(van,fixture,-w,yy,-.042),
                vanScreenPoint(van,fixture,w,yy,-.042),
                vanScreenPoint(van,fixture,w,yy,z),
                vanScreenPoint(van,fixture,-w,yy,z),0x29343a);
        int material=VanLiveScreens.material(VanLiveScreens.forPurpose(fixture.purpose()));
        Point tl=vanScreenPoint(van,fixture,-w+bezel, h-bezel,z+.001);
        Point tr=vanScreenPoint(van,fixture, w-bezel, h-bezel,z+.001);
        Point br=vanScreenPoint(van,fixture, w-bezel, bezel,z+.001);
        Point bl=vanScreenPoint(van,fixture,-w+bezel, bezel,z+.001);
        // Screen texture is sampled with proper Y-up UVs by GlbProps.
        faces.add(new Face(tl,tr,br,0xffffff,material,0,1,1,1,1,0));
        faces.add(new Face(tl,br,bl,0xffffff,material,0,1,1,0,0,0));
        // Anchored bracket is visually present behind the real wall screen.
        vanScreenQuad(faces,van,fixture,-.075,h*.43,.075,h*.60,-.044,0x687079);
    }
    private void buildVanModel(List<Face> faces,VanStaging van,
                               java.util.Set<EquipmentLoadout.Item> stock,HouseMap map){
        double w=VanStaging.HALF_WIDTH,f=VanStaging.FRONT,r=VanStaging.REAR;
        double floor=VanStaging.FLOOR_Y,h=VanStaging.ROOF_Y,iw=VanStaging.INTERIOR_HALF_WIDTH;
        double ir=VanStaging.INTERIOR_ROOF_HALF_WIDTH,shoulder=VanStaging.ROOF_SHOULDER_Y;
        // Raised van deck and a supported fold-out loading ramp share the movement surface.
        // The deck stops at each wheel housing's inner wall. A full-width
        // slab here would slice visibly through the exterior wheel barrels.
        double wellFront=VanInteriorLayout.WHEEL_WELL_FRONT,wellRear=VanInteriorLayout.WHEEL_WELL_REAR;
        double wellInner=VanInteriorLayout.WHEEL_WELL_INNER_X;
        vanBox(faces,van,-w,floor-.13,f,w*2,.13,wellFront-f,MaterialAtlas.IRON);
        vanBox(faces,van,-wellInner,floor-.13,wellFront,wellInner*2,.13,wellRear-wellFront,MaterialAtlas.IRON);
        vanBox(faces,van,-w,floor-.13,wellRear,w*2,.13,r-wellRear,MaterialAtlas.IRON);
        vanBox(faces,van,-.50,floor+.001,f+.08,1,.012,r-f-.20,MaterialAtlas.IRON);
        for(double z=f+.3;z<r-.2;z+=.35)vanBox(faces,van,-.49,floor+.014,z,.98,.006,.018,MaterialAtlas.IRON);
        var ra=van.world(-VanStaging.RAMP_HALF_WIDTH,f-VanStaging.RAMP_LENGTH);
        var rb=van.world(VanStaging.RAMP_HALF_WIDTH,f-VanStaging.RAMP_LENGTH);
        VanStaging.Position rc=van.world(VanStaging.RAMP_HALF_WIDTH,f),rd=van.world(-VanStaging.RAMP_HALF_WIDTH,f);
        texturedQuad(faces,new Point(ra.x(),0,ra.z()),new Point(rd.x(),floor,rd.z()),new Point(rc.x(),floor,rc.z()),new Point(rb.x(),0,rb.z()),MaterialAtlas.IRON,0,0,0,1.5,1.32,1.5,1.32,0,0xffffff);
        for(int n=1;n<10;n++){double z=f-VanStaging.RAMP_LENGTH+n*VanStaging.RAMP_LENGTH/10;
            vanBox(faces,van,-.65,floor*n/10+.006,z,1.30,.012,.025,MaterialAtlas.IRON);}
        // Production exterior is the actual supplied GLB, not procedural
        // cardboard walls/cab or zero-thickness triangle-fan tyres.
        vanImportedExterior(faces,van);
        // Preserve only the useful existing cargo liner, deck, ramp, support,
        // bulkhead, operational fixtures and accessible six-hunter interior.
        vanBox(faces,van,-iw,floor,f,.025,shoulder-floor,r-f-.08,MaterialAtlas.AGED_WOOD);
        vanBox(faces,van,iw-.025,floor,f,.025,shoulder-floor,r-f-.08,MaterialAtlas.AGED_WOOD);
        vanSlope(faces,van,-iw+.025,shoulder,-ir,h-.095,f,r-.08,MaterialAtlas.CEILING);
        vanSlope(faces,van,iw-.025,shoulder,ir,h-.095,f,r-.08,MaterialAtlas.CEILING);
        vanBox(faces,van,-ir,h-.095,f,ir*2,.025,r-f-.08,MaterialAtlas.CEILING);
        vanRearFrame(faces,van);
        // Driver's cab remains partitioned: the actual model cab is nonwalkable.
        vanBox(faces,van,-iw,floor,r-.08,iw*2,h-floor,.08,MaterialAtlas.IRON);
        for(double x:new double[]{-VanInteriorLayout.WHEEL_WELL_OUTER_X,VanInteriorLayout.WHEEL_WELL_INNER_X})
            vanBox(faces,van,x,floor,VanInteriorLayout.WHEEL_WELL_FRONT,
                VanInteriorLayout.WHEEL_WELL_OUTER_X-VanInteriorLayout.WHEEL_WELL_INNER_X,
                VanInteriorLayout.WHEEL_WELL_TOP-floor,
                VanInteriorLayout.WHEEL_WELL_REAR-VanInteriorLayout.WHEEL_WELL_FRONT,MaterialAtlas.IRON,false);
        for(double z=f+.35;z<r-.15;z+=.65){
            for(double x:new double[]{-iw+.025,iw-.055})vanBox(faces,van,x,floor+.03,z,.03,shoulder-floor-.05,.035,MaterialAtlas.IRON);
            vanBox(faces,van,-ir,h-.13,z,ir*2,.025,.035,MaterialAtlas.IRON);
        }
        vanBox(faces,van,-iw+.03,floor+.05,-1.91,.035,1.93,3.45,MaterialAtlas.IRON);
        for(int row=0;row<6;row++)for(var bay:VanInteriorLayout.shelfBays(row))
            vanBox(faces,van,bay.back(),bay.y()-.025,bay.z0(),-.51-bay.back(),.025,bay.z1()-bay.z0(),MaterialAtlas.AGED_WOOD);
        for(double z:new double[]{-1.2,-.2,.8})
            vanBox(faces,van,.85,floor+1.36,z-.10,.04,.14,.20,MaterialAtlas.IRON);
        for(var light:VanInteriorLayout.CEILING_LIGHTS){var pos=van.world(0,light.z());imported(faces,"level_utility_light",pos.x(),light.mountY(),pos.z(),light.scale(),van.placement().yaw());}
        for(VanInteriorLayout.Fixture fixture:VanInteriorLayout.FIXTURES){
            if(!VanInteriorLayout.insideShell(fixture))throw new IllegalStateException("VAN furniture outside cabin: "+fixture.purpose());
            var p=van.world(fixture.localX(),fixture.localZ());
            if(fixture.mesh().equals("beckenburg_flat_monitor")
                    ||fixture.mesh().equals("beckenburg_wide_monitor")){
                vanFlatDisplay(faces,van,fixture);
            }else if(fixture.mesh().equals("monitoring_screen_mp_1")){
                double angle=van.placement().yaw()+fixture.yaw();
                for(var t:GlbProps.model(fixture.mesh()).triangles()){
                    Point[] pp=new Point[3];var vv=new GlbProps.Vertex[]{t.a(),t.b(),t.c()};
                    for(int i=0;i<3;i++){var v=VanInteriorLayout.vertex(fixture.mesh(),vv[i]);pp[i]=new Point(p.x()+fixture.scale()*(v.x()*Math.cos(angle)-v.z()*Math.sin(angle)),fixture.y()+v.y()*fixture.scale(),p.z()+fixture.scale()*(v.x()*Math.sin(angle)+v.z()*Math.cos(angle)));}
                    boolean screen=t.material()==VanInteriorLayout.screenMaterial();
                    int material=screen&&fixture.purpose().equals("main command monitor")
                        ?GlbProps.VAN_MAP_MATERIAL:t.material();
                    faces.add(new Face(pp[0],pp[1],pp[2],0xffffff,material,t.a().u(),screen?1-t.a().v():t.a().v(),t.b().u(),screen?1-t.b().v():t.b().v(),t.c().u(),screen?1-t.c().v():t.c().v()));
                }
            }else if(map!=null&&fixture.mesh().equals("blender_clipboards_fixed")){
                double angle=van.placement().yaw()+fixture.yaw();
                for(var t:GlbProps.model(fixture.mesh()).triangles()){
                    var vv=new GlbProps.Vertex[]{t.a(),t.b(),t.c()};Point[] pp=new Point[3];double[] uv=new double[6];
                    boolean paper=GlbProps.materialName(t.material()).contains("Unwritten assignment paper")&&java.util.Arrays.stream(vv).allMatch(v->v.z()>.0077);
                    for(int i=0;i<3;i++){var v=vv[i];pp[i]=new Point(p.x()+fixture.scale()*(v.x()*Math.cos(angle)-v.z()*Math.sin(angle)),fixture.y()+v.y()*fixture.scale(),p.z()+fixture.scale()*(v.x()*Math.sin(angle)+v.z()*Math.cos(angle)));uv[i*2]=paper?.02+.96*(v.x()+.1025)/.205:v.u();uv[i*2+1]=paper?.02+.96*(v.y()-.0225)/.277:v.v();}
                    faces.add(new Face(pp[0],pp[1],pp[2],0xffffff,paper?SiteCaseFiles.material(map):t.material(),uv[0],uv[1],uv[2],uv[3],uv[4],uv[5]));
                }
            }else imported(faces,fixture.mesh(),p.x(),fixture.y(),p.z(),fixture.scale(),van.placement().yaw()+fixture.yaw());
        }
        vanBox(faces,van,.40,floor+.742,1.47,.07,.035,.11,MaterialAtlas.IRON);
        for(double z:new double[]{-1.48,-.10,1.16})vanBox(faces,van,-.10,h-.13,z,.20,.035,.30,MaterialAtlas.WINDOW);
        var button=van.doorButton();imported(faces,"button_12",button.x(),floor+1.2,button.z(),.30,van.placement().yaw()+Math.PI/2);
        java.util.List<VanRackStock.Entry> inventory=rackInventory;
        if(inventory==null){
            inventory=new ArrayList<>();
            if(!rackToolTiers.isEmpty())for(var entry:new java.util.TreeMap<>(rackToolTiers).entrySet())inventory.add(new VanRackStock.Entry(entry.getKey(),entry.getValue(),1));
            else for(var item:stock){String id=switch(item){case EMF->"EMF_READER";case THERMOMETER->"THERMOMETER";case SPIRIT_BOX->"SPIRIT_BOX";case UV_LAMP->"UV_LIGHT";case PHOTO_CAMERA->"PHOTO_CAMERA";case SALT->"SALT";};inventory.add(new VanRackStock.Entry(id,EquipmentTiers.Tier.I,1));}
        }
        for(var item:VanRackStock.place(inventory)){
            for(var triangle:GlbProps.model(item.entry().model()).triangles()){
                var vv=new GlbProps.Vertex[]{triangle.a(),triangle.b(),triangle.c()};Point[] pp=new Point[3];
                for(int n=0;n<3;n++){var v=item.vertex(vv[n]);var position=van.world(v.x(),v.z());pp[n]=new Point(position.x(),v.y(),position.z());}
                faces.add(new Face(pp[0],pp[1],pp[2],0xffffff,triangle.material(),triangle.a().u(),triangle.a().v(),triangle.b().u(),triangle.b().v(),triangle.c().u(),triangle.c().v()));
            }
        }
        cargoDoorLeaf(faces,van,true);cargoDoorLeaf(faces,van,false);
    }

    /** Actual masonry, pitched roof and recessed window details from curated
     * Kenney meshes. Each home is a single measured architectural parcel.
     */
    private static void streetResidence(List<Face> out,VanStaging van,
                                        VanStreetHouses.House home){
        double start=home.buildingStartX(),end=home.buildingEndX();
        double z0=home.frontageStartZ(),z1=home.frontageEndZ();
        double height=home.wallHeight();
        vanBox(out,van,start,.04,z0,end-start,height,home.frontage(),home.masonry());
        double centreX=(start+end)*.5;
        vanSlope(out,van,start-.12,height,centreX,height+home.roofRise(),
            z0-.18,z1+.18,home.roof());
        vanSlope(out,van,end+.12,height,centreX,height+home.roofRise(),
            z0-.18,z1+.18,home.roof());
        // Physical eaves face the road, while the corner uprights hide wall
        // joints. Windows and doors are mounted a little in front of masonry.
        double face=home.streetFace(),direction=-home.side();
        for(double zz:new double[]{home.frontageZ()-1.25,
                                    home.frontageZ()+1.25}){
            var window=van.world(face+direction*.14,zz);
            imported(out,"kenney_medieval_wall_pane_wood_window",
                window.x(),1.30,window.z(),.73,
                van.placement().yaw()+home.side()*Math.PI/2);
            var upstairs=van.world(face+direction*.14,zz);
            imported(out,"kenney_medieval_wall_pane_wood_window",
                upstairs.x(),height-1.15,upstairs.z(),.62,
                van.placement().yaw()+home.side()*Math.PI/2);
        }
        var door=van.world(face+direction*.17,home.frontageZ());
        imported(out,"door_1_loose",door.x(),.05,door.z(),1.08,
            van.placement().yaw()+home.side()*Math.PI/2);
        for(double zz:new double[]{z0+.24,z1-.24}){
            vanBox(out,van,home.side()>0?start:start+.03,.05,zz,
                .13,height-.08,.13,MaterialAtlas.AGED_WOOD);
        }
        var light=van.world(face+direction*.23,home.frontageZ()+.7);
        imported(out,"kenney_detail_light_single",light.x(),2.42,light.z(),
            .54,van.placement().yaw()+home.side()*Math.PI/2);
    }
    private static void streetTerminus(List<Face> out,VanStaging van){
        var terminal=VanStreetHouses.TERMINUS;
        double start=-terminal.width()*.5,z=terminal.centreZ();
        vanBox(out,van,start,.04,z-terminal.depth()*.5,terminal.width(),
            terminal.height(),terminal.depth(),MaterialAtlas.STONE);
        double half=terminal.width()*.5;
        // Paired gables raise a credible skyline at the closed street end.
        vanSlope(out,van,-half-.15,terminal.height(),0,terminal.height()+1.35,
            z-terminal.depth()*.5-.2,z+terminal.depth()*.5+.2,MaterialAtlas.AGED_WOOD);
        vanSlope(out,van,half+.15,terminal.height(),0,terminal.height()+1.35,
            z-terminal.depth()*.5-.2,z+terminal.depth()*.5+.2,MaterialAtlas.AGED_WOOD);
        for(double xx:new double[]{-3.65,-1.25,1.25,3.65}){
            var point=van.world(xx,z+terminal.depth()*.5+.14);
            imported(out,"kenney_medieval_wall_pane_wood_window",point.x(),
                2.25,point.z(),.77,van.placement().yaw());
            imported(out,"kenney_medieval_wall_pane_wood_window",point.x(),
                4.10,point.z(),.77,van.placement().yaw());
        }
        var doorway=van.world(0,z+terminal.depth()*.5+.17);
        imported(out,"door_1_loose",doorway.x(),0,doorway.z(),1.08,
            van.placement().yaw());
    }
    /** Actual measured outdoor street built from original Kenney diffuse
     * materials rather than the mixed-height prefabs. Those prefabs include
     * wide white concrete endcaps and a single asphalt centre panel, and when
     * stretched they produced the awful bright-dark striped checkerboard.
     */
    private VanStaging cachedRoadSite;
    private List<Face> cachedRoadFaces=List.of();
    private static void roadSurface(List<Face> out,VanStaging van,
                                    VanArrivalStreet.RoadTile tile,
                                    int sourceMaterial){
        double halfX=tile.scaleX()*.5,halfZ=tile.scaleZ()*.5;
        double xa=tile.x()-halfX,xb=tile.x()+halfX;
        double za=tile.z()-halfZ,zb=tile.z()+halfZ;
        boolean sidewalk=VanArrivalStreet.sidewalk(tile);
        double height=sidewalk?.119:.049;
        VanStaging.Position a=van.world(xa,za),b=van.world(xb,za),
            cc=van.world(xb,zb),d=van.world(xa,zb);
        // Continuity in UV space is defined by physical metres, not every
        // prefab's independent UV origin. Both source albedos repeat at the
        // same density across adjacent faces.
        double u0=xa*.48,v0=za*.48,u1=xb*.48,v1=zb*.48;
        texturedQuad(out,new Point(a.x(),height,a.z()),
            new Point(b.x(),height,b.z()),
            new Point(cc.x(),height,cc.z()),
            new Point(d.x(),height,d.z()),sourceMaterial,
            u0,v0,u1,v0,u1,v1,u0,v1,sidewalk?0xd8d2cb:0xe0e0e0);
    }
    private void roadsideModels(List<Face> out,HouseMap map){
        VanStaging van=map.van();
        if(cachedRoadSite==van){
            appendRetainedWorld(out,cachedRoadFaces,"arrival-road",map);
            return;
        }
        List<Face> road=new ArrayList<>();
        arrivalRoadGeometry(road,van);
        arrivalSurroundings(road,van,LevelEnclosure.setting(map.level().id()),VanStreetHouses.homes(map.level()));
        cachedRoadSite=van;
        cachedRoadFaces=List.copyOf(road);
        appendRetainedWorld(out,cachedRoadFaces,"arrival-road",map);
    }

    private static void arrivalSurroundings(List<Face> road,VanStaging van,LevelEnclosure.Setting setting){
        arrivalSurroundings(road,van,setting,VanStreetHouses.HOMES);
    }
    private static void arrivalSurroundings(List<Face> road,VanStaging van,LevelEnclosure.Setting setting,List<VanStreetHouses.House> homes){
        if(setting==LevelEnclosure.Setting.SUBURBAN){
            for(var home:homes)streetResidence(road,van,home);
            streetTerminus(road,van);
        }else if(setting==LevelEnclosure.Setting.URBAN){
            for(var home:homes)urbanStreetBlock(road,van,home);
            streetTerminus(road,van);
        }else{
            // The blocked playable road continues visually into the woods/mountains.
            int asphalt=VanArrivalStreet.surfaceMaterial(false);
            roadSurface(road,van,new VanArrivalStreet.RoadTile("kenney_road_asphalt_straight",0,(VanArrivalTile.distantRoadEnd()+VanArrivalStreet.ROAD_END)/2,8.4,VanArrivalStreet.ROAD_END-VanArrivalTile.distantRoadEnd()),asphalt);
        }
    }
    /** Exportable independent module: road, kerbs, walkway, paint and parked traffic. */
    private static void arrivalRoadGeometry(List<Face> road,VanStaging van){
        int asphalt=VanArrivalStreet.surfaceMaterial(false),
            pavement=VanArrivalStreet.surfaceMaterial(true);
        if(asphalt==pavement)
            throw new IllegalStateException("Mixed Kenney road surface materials not separated");
        for(VanArrivalStreet.RoadTile tile:VanArrivalStreet.tiles())
            roadSurface(road,van,tile,
                VanArrivalStreet.sidewalk(tile)?pavement:asphalt);

        // True upstanding kerbs separate the road from pedestrian pavement.
        // Strip top and outward vertical faces stay entirely beside the
        // carriageway, instead of being stretched across the road.
        for(int side:new int[]{-1,1}){
            double curb=side<0?-VanArrivalStreet.ROAD_HALF_WIDTH-.13:
                VanArrivalStreet.ROAD_HALF_WIDTH+.02;
            vanBox(road,van,curb,.049,VanArrivalStreet.ROAD_END,
                .11,.071,VanArrivalStreet.ROAD_START-VanArrivalStreet.ROAD_END,
                MaterialAtlas.CONCRETE);
            // Faint road-edge white line, parallel with travel direction.
            double edge=side<0?-VanArrivalStreet.ROAD_HALF_WIDTH+.20:
                VanArrivalStreet.ROAD_HALF_WIDTH-.27;
            vanBox(road,van,edge,.052,VanArrivalStreet.ROAD_END+.20,
                .07,.006,VanArrivalStreet.ROAD_START-VanArrivalStreet.ROAD_END-.4,
                MaterialAtlas.CERAMIC);
        }
        // Real sidewalk slab joints, every two metres. They do not cross
        // asphalt, and can be checked independently of road texture seams.
        for(int step=1;step<8;step++){
            double zz=VanArrivalStreet.ROAD_START-step*2.0;
            for(int side:new int[]{-1,1}){
                double left=side<0?-VanArrivalStreet.ROAD_HALF_WIDTH-2.05:
                    VanArrivalStreet.ROAD_HALF_WIDTH+.13;
                vanBox(road,van,left,.120,zz-.023,1.96,.004,.046,
                    MaterialAtlas.CONCRETE);
            }
        }
        // Narrow road paint is recessed to asphalt scale. Dashed centre
        // markings recur at realistic intervals; no huge cream slabs.
        for(double centre=VanArrivalStreet.ROAD_START-1.8;
                centre>VanArrivalStreet.ROAD_END+1;centre-=4.0)
            vanBox(road,van,-.052,.051,centre-.80,.104,.007,1.60,
                MaterialAtlas.CERAMIC);
        vanBox(road,van,-1.15,.048,VanArrivalStreet.ROAD_START,
            2.30,.025,VanStaging.FRONT-VanArrivalStreet.ROAD_START,
            MaterialAtlas.CONCRETE);

        // Original GGBot parked cars, all clear of the rear-door walking path.
        for(VanArrivalStreet.RoadObject vehicle:VanArrivalStreet.parkedVehicles()){
            VanStaging.Position p=van.world(vehicle.x(),vehicle.z());
            // The licensed PSX bodies have nonzero source pivots. Place their
            // actual bottom on the roadway, retaining embedded 128px atlases.
            castleProp(road,vehicle.mesh(),p.x(),.065,p.z(),vehicle.scale(),
                van.placement().yaw()+vehicle.yaw());
        }
    }
    private static void urbanStreetBlock(List<Face> out,VanStaging van,VanStreetHouses.House home){
        double x0=home.buildingStartX(),z0=home.frontageStartZ(),h=8.6;
        vanBox(out,van,x0,0,z0,home.depth(),h,home.frontage(),MaterialAtlas.STONE);
        vanBox(out,van,x0-.08,h,z0-.08,home.depth()+.16,.22,home.frontage()+.16,MaterialAtlas.CONCRETE);
        for(double floor:new double[]{1.3,3.8,6.3})for(double zz:new double[]{home.frontageZ()-1.25,home.frontageZ()+1.25}){
            var p=van.world(home.streetFace()-home.side()*.14,zz);imported(out,"kenney_medieval_wall_pane_wood_window",p.x(),floor,p.z(),.78,van.placement().yaw()+home.side()*Math.PI/2);
        }
        var p=van.world(home.streetFace()-home.side()*.16,home.frontageZ());imported(out,"door_1_loose",p.x(),0,p.z(),1.05,van.placement().yaw()+home.side()*Math.PI/2);
    }
    private final java.util.Map<String,List<Face>> enclosureFaces=new java.util.HashMap<>();
    private List<Face> enclosureScenery(LevelDefinition level){
        List<Face> faces=new ArrayList<>();
        double x0=level.room(13).x0()-45,x1=level.room(13).x1()+60,z0=level.room(12).z0()-50,z1=level.room(13).z1()+50;
        int ground=LevelEnclosure.setting(level.id())==LevelEnclosure.Setting.URBAN?LevelMaterials.CONCRETE:MaterialAtlas.FOLIAGE;
        var terrain=SiteTerrain.of(level);
        var worldSurface=WorldTerrainSurface.of(level);
        boolean houseLandscape=level.id().equals("briar-rebuild")&&WorldTerrainSurface.walking(level);
        if(houseLandscape)ground=HouseRebuildLandscape.material();
        if(worldSurface!=null){
            for(int i=0;i<worldSurface.triangleCount();i++){
                var t=worldSurface.triangle(i);var a=t.a();var b=t.b();var c=t.c();
                faces.add(new Face(new Point(a.x(),a.y(),a.z()),new Point(b.x(),b.y(),b.z()),
                    new Point(c.x(),c.y(),c.z()),0x9a9e89,ground,
                    houseLandscape?HouseRebuildLandscape.u(a.x()):a.x()*.25,houseLandscape?HouseRebuildLandscape.v(a.z()):a.z()*.25,
                    houseLandscape?HouseRebuildLandscape.u(b.x()):b.x()*.25,houseLandscape?HouseRebuildLandscape.v(b.z()):b.z()*.25,
                    houseLandscape?HouseRebuildLandscape.u(c.x()):c.x()*.25,houseLandscape?HouseRebuildLandscape.v(c.z()):c.z()*.25));
            }
        }else if(level.id().equals("blackpine")){
            ground=GlbProps.model("level_woodland_floor").triangles().get(0).material();
        if(terrain==null)texturedQuad(faces,new Point(x0,-.08,z0),new Point(x1,-.08,z0),new Point(x1,-.08,z1),new Point(x0,-.08,z1),ground,0,0,(x1-x0)*.3,0,(x1-x0)*.3,(z1-z0)*.3,0,(z1-z0)*.3,0x9a9e89);
        else terrainBackdrop(faces,terrain,x0,z0,x1,z1,ground);
        }else{
        texturedQuad(faces,new Point(x0,-.65,z0),new Point(x1,-.65,z0),new Point(x1,-.65,z1),new Point(x0,-.65,z1),ground,0,0,(x1-x0)*.3,0,(x1-x0)*.3,(z1-z0)*.3,0,(z1-z0)*.3,0x9a9e89);
        }
        var primaryBoundary=HouseParcelBoundary.geometry(level);
        if(primaryBoundary!=null)
            imported(faces,HouseParcelBoundary.MODEL,primaryBoundary.model(),0,0,0,1,1,1,0);
        for(var socket:level.sockets()){
            if(primaryBoundary!=null&&HouseParcelBoundary.primaryPanel(socket))continue;
            if((socket.type().equals("enclosure")||socket.type().equals("parcel_fence"))){
                String[] parts=socket.style().split(":");double length=Double.parseDouble(parts[1]);int count=(int)Math.ceil(length/2);double width=length/count,angle=-socket.yaw();
                for(int i=0;i<count;i++){
                    double offset=-length/2+width*(i+.5);var segment=new ArrayList<Face>();
                    imported(segment,"level_enclosure_"+parts[0]+"_worn",socket.x()+offset*Math.cos(angle),socket.y(),socket.z()+offset*Math.sin(angle),width/2,1,1,angle);
                    if(terrain==null||socket.room()<12)faces.addAll(segment);
                    else for(var f:segment)faces.add(new Face(terrainMount(f.a,terrain,socket.y()),terrainMount(f.b,terrain,socket.y()),terrainMount(f.c,terrain,socket.y()),f.color,f.material,f.au,f.av,f.bu,f.bv,f.cu,f.cv));
                }
            }
        }
        if(level.id().startsWith("enclosure-"))flattenInstances(faces,new SceneryInstances(level,0));
        if(LevelEnclosure.setting(level.id())==LevelEnclosure.Setting.MOUNTAIN)mountains(faces,(level.room(12).x0()+level.room(12).x1())/2,(level.room(12).z0()+level.room(13).z1())/2);
        // City service yards are backed by taller, closely spaced masonry blocks.
        if(LevelEnclosure.setting(level.id())==LevelEnclosure.Setting.URBAN){
            for(double xx=level.room(12).x0()-15;xx<level.room(12).x1()+15;xx+=8){
                double zz=level.room(12).z0()-8;double h=8+((int)Math.abs(xx)%3)*1.8;
                texturedBox(faces,xx,0,zz,7,h,5,LevelMaterials.STONE);
                for(double y=1.2;y<h-1;y+=2.3)for(double dx:new double[]{1.1,3.3,5.5})imported(faces,"kenney_medieval_wall_pane_wood_window",xx+dx,y,zz+5.14,.7,0);
                texturedBox(faces,xx-.06,h,zz-.06,7.12,.18,5.12,LevelMaterials.CONCRETE);
            }
        }
        return List.copyOf(faces);
    }

    private static void mountains(List<Face> faces,double cx,double cz){
        for(var ridge:CastleSurroundings.mountains(cx,cz)){
            Point left=new Point(ridge.x0(),-6,ridge.z0()),right=new Point(ridge.x1(),-6,ridge.z1()),peakBase=new Point(ridge.peakX(),-6,ridge.peakZ()),peak=new Point(ridge.peakX(),ridge.height(),ridge.peakZ()),lt=new Point(ridge.x0(),ridge.heightLeft(),ridge.z0()),rt=new Point(ridge.x1(),ridge.heightRight(),ridge.z1());
            texturedQuad(faces,left,lt,peak,peakBase,LevelMaterials.ROCK,0,0,0,7,8,14,8,0,0x83918e);texturedQuad(faces,peakBase,peak,rt,right,LevelMaterials.ROCK,8,0,8,14,16,7,16,0,0x748488);
        }
    }
    private List<Face> castleEnvironment;
    private List<Face> castleExportGeometry=List.of();
    static final double EXTERIOR_GROUND_Y=-.65;
    static final double CASTLE_FOUNDATION_Y=-.32;
    private static void castleTerrain(List<Face> out,double west,double north,double east,double south){
        double step=CastleSurroundings.TERRAIN_STEP;
        for(double x=Math.floor(west/step)*step;x<east;x+=step)for(double z=Math.floor(north/step)*step;z<south;z+=step){
            if(!CastleSurroundings.landscapeContains(x+step*.5,z+step*.5)
                ||CastleWorldTerrain.replaces(x+step*.5,z+step*.5))continue;
            texturedQuad(out,new Point(x,CastleSurroundings.groundHeight(x,z),z),
                new Point(x+step,CastleSurroundings.groundHeight(x+step,z),z),
                new Point(x+step,CastleSurroundings.groundHeight(x+step,z+step),z+step),
                new Point(x,CastleSurroundings.groundHeight(x,z+step),z+step),MaterialAtlas.FOLIAGE,
                x*.25,z*.25,(x+step)*.25,z*.25,(x+step)*.25,(z+step)*.25,x*.25,(z+step)*.25,0x6e7866);
            for(int side=0;side<4;side++){
                double nx=x+step*.5+(side==0?-step:side==1?step:0),nz=z+step*.5+(side==2?-step:side==3?step:0);
                if(CastleSurroundings.landscapeContains(nx,nz))continue;
                double ax=side<2?(side==0?x:x+step):x,bx=side<2?ax:x+step;
                double az=side<2?z:(side==2?z:z+step),bz=side<2?z+step:az;
                texturedQuad(out,new Point(ax,CastleSurroundings.groundHeight(ax,az),az),new Point(bx,CastleSurroundings.groundHeight(bx,bz),bz),
                    new Point(bx,-6,bz),new Point(ax,-6,az),LevelMaterials.ROCK,0,0,step,0,step,6,0,6,0xffffff);
            }
        }
    }
    private List<Face> castleSurroundings(){
        if(castleEnvironment!=null)return castleEnvironment;List<Face> out=new ArrayList<>();
        // Terrain ends at the castle foundation; it is never drawn under a room.
        // More than 0.6m vertical separation also prevents far-plane depth quantization
        // from producing flashing earth through pavement or interior floors.
        castleTerrain(out,-180,-160,220,220);
        var world=CastleWorldTerrain.surface();
        for(int i=0;i<world.triangleCount();i++){
            var t=world.triangle(i);var a=t.a();var b=t.b();var c=t.c();
            out.add(new Face(new Point(a.x(),a.y(),a.z()),new Point(b.x(),b.y(),b.z()),
                new Point(c.x(),c.y(),c.z()),0x6e7866,MaterialAtlas.FOLIAGE,
                a.x()*.25,a.z()*.25,b.x()*.25,b.z()*.25,c.x()*.25,c.z()*.25));
        }
        for(var tree:CastleSurroundings.trees())castleProp(out,"level_tree_conifer_worn",tree.x(),CastleSurroundings.groundHeight(tree.x(),tree.z()),tree.z(),tree.scale(),tree.x()*.2);
        mountains(out,22,17);var points=CastleSurroundings.road();int asphalt=VanArrivalStreet.surfaceMaterial(false);double uv=0;
        for(int i=0;i<points.size()-1;i++){
            var a=points.get(i);var b=points.get(i+1);double dx=b.x()-a.x(),dz=b.z()-a.z(),length=Math.hypot(dx,dz),ox=dz/length*2.6,oz=-dx/length*2.6;
            Point al=new Point(a.x()-ox,-.055,a.z()-oz),ar=new Point(a.x()+ox,-.055,a.z()+oz),br=new Point(b.x()+ox,-.055,b.z()+oz),bl=new Point(b.x()-ox,-.055,b.z()-oz);
            texturedQuad(out,al,ar,br,bl,asphalt,0,uv,2.6,uv,2.6,uv+length*.48,0,uv+length*.48,0x96958a);
            for(var edge:List.of(new Point[]{al,bl},new Point[]{ar,br},new Point[]{al,ar},new Point[]{bl,br}))
                texturedQuad(out,edge[0],edge[1],new Point(edge[1].x,-.65,edge[1].z),new Point(edge[0].x,-.65,edge[0].z),MaterialAtlas.STONE,0,0,length,0,length,.6,0,.6,0xffffff);
            uv+=length*.48;
        }
        // The courtyard and investigations draw the *same fully fitted van*
        // through the reusable VanStaging module, with the original imported
        // textured exterior. Parked passenger cars remain separate GLB props.
        vanModel(out,CastleSurroundings.courtyardVan(),java.util.Set.of(),null);
        for(var parked:CastleSurroundings.parkedVehicles()){
            if(parked.mesh().equals("ggbot_car08_van_shell"))continue;
            castleProp(out,parked.mesh(),parked.x(),
                parked.z()<34?0:CastleSurroundings.groundHeight(parked.x(),parked.z()),
                parked.z(),parked.scale(),parked.yaw());
        }
        castleEnvironment=List.copyOf(out);return castleEnvironment;
    }

    /** Three visually distinct small PS-era rite installations at fixed room sockets. */
    private static void ritualInstallation(List<Face> out,RitualSites.Site site,
                                            double clock,boolean energized){
        double x=site.x(),y=site.y()+.012,z=site.z();
        int color=energized?0xc3b99b:0x786c57;
        // Faded, physically laid floor markings identify a rite socket without
        // inventing furniture or blocking the room's circulation route.
        for(int k=0;k<20;k++){
            double a=k*Math.PI/10,b=(k+1)*Math.PI/10,r=.72;
            quad(out,new Point(x+Math.cos(a)*r,y,z+Math.sin(a)*r),new Point(x+Math.cos(b)*r,y,z+Math.sin(b)*r),
                new Point(x+Math.cos(b)*(r-.018),y,z+Math.sin(b)*(r-.018)),new Point(x+Math.cos(a)*(r-.018),y,z+Math.sin(a)*(r-.018)),color);
        }
        int strokes=site.rite().ordinal()+3;
        for(int k=0;k<strokes;k++){
            double a=k*Math.PI*2/strokes;
            quad(out,new Point(x+Math.cos(a)*.36,y,z+Math.sin(a)*.36),new Point(x+Math.cos(a+.05)*.36,y,z+Math.sin(a+.05)*.36),
                new Point(x+Math.cos(a+.05)*.61,y,z+Math.sin(a+.05)*.61),new Point(x+Math.cos(a)*.61,y,z+Math.sin(a)*.61),color);
        }
    }

    /** Exterior glazing stays collision-solid. The window's thickness and
     * sash are actual PSX geometry, not imported investigative equipment.
     */
    private static void architecturalWindow(List<Face> out,int xx,int zz,
            int side,double ceiling){
        final double sill=1.02,head=Math.min(2.24,ceiling-.45);
        int masonry=0x82766d,sash=0x514339;
        if(side<=1){
            double wallX=side==0?xx-.055:xx+.99;
            box(out,wallX,0,zz,.06,sill,1.0,masonry);
            box(out,wallX,head,zz,.06,ceiling-head,1.0,masonry);
            box(out,wallX,sill,zz,.06,head-sill,.10,sash);
            box(out,wallX,sill,zz+.90,.06,head-sill,.10,sash);
            box(out,wallX,sill,zz+.10,.06,head-sill,.80,0x42647a);
            box(out,wallX+.008,sill+.57,zz+.10,.045,.055,.80,sash);
            box(out,wallX+.008,sill,zz+.47,.045,head-sill,.055,sash);
        }else{
            double wallZ=side==2?zz-.055:zz+.99;
            box(out,xx,0,wallZ,1.0,sill,.06,masonry);
            box(out,xx,head,wallZ,1.0,ceiling-head,.06,masonry);
            box(out,xx,sill,wallZ,.10,head-sill,.06,sash);
            box(out,xx+.90,sill,wallZ,.10,head-sill,.06,sash);
            box(out,xx+.10,sill,wallZ,.80,head-sill,.06,0x42647a);
            box(out,xx+.10,sill+.57,wallZ,.80,.055,.05,sash);
            box(out,xx+.47,sill,wallZ,.055,head-sill,.05,sash);
        }
    }
    /** Overhead masonry and timberwork: actual pitched roof planes create
     * recognisable gables and wings, not a fake outline on the HUD.
     */
    private static void pitchedRoof(List<Face> out,double x0,double x1,
            double z0,double z1,double wallTop,double ridgeRise,int material){
        double middle=(x0+x1)/2.0,edge=wallTop+.12,ridge=edge+ridgeRise;
        texturedQuad(out,new Point(x0,edge,z0),new Point(middle,ridge,z0),
            new Point(middle,ridge,z1),new Point(x0,edge,z1),
            material,0,0,x1-x0,0,x1-x0,z1-z0,0,z1-z0,0x9b9794);
        texturedQuad(out,new Point(middle,ridge,z0),new Point(x1,edge,z0),
            new Point(x1,edge,z1),new Point(middle,ridge,z1),
            material,0,0,x1-x0,0,x1-x0,z1-z0,0,z1-z0,0x8c8583);
        // Closed triangular gable faces preserve a substantial exterior silhouette.
        Point a=new Point(x0,edge,z0),b=new Point(middle,ridge,z0),c=new Point(x1,edge,z0);
        out.add(new Face(a,b,c,0x544b49,material,0,0,1,0,2,0));
        a=new Point(x1,edge,z1);b=new Point(middle,ridge,z1);c=new Point(x0,edge,z1);
        out.add(new Face(a,b,c,0x544b49,material,0,0,1,0,2,0));
    }
    private void siteRoof(List<Face> out,HouseMap map){
        if(!map.authoredArchitecture())return;
        double y=map.ceilingHeight();
        if(map.site()==HouseMap.Site.HOUSE){
            // Asymmetric Victorian slate gables follow the real three-part
            // footprint. Roof planes are high enough not to block the ground
            // camera, and remain strictly environmental architecture.
            if(Math.hypot(x-11,z-38)<43)
                pitchedRoof(out,3,18,11,69,y,2.35,MaterialAtlas.STONE);
            if(Math.hypot(x-37,z-38)<43)
                pitchedRoof(out,29,45,11,69,y,2.45,MaterialAtlas.STONE);
            if(Math.hypot(x-23,z-38)<43)
                pitchedRoof(out,18,29,11,66,y,2.95,MaterialAtlas.AGED_WOOD);
            if(Math.hypot(x-23,z-69)<14)
                pitchedRoof(out,19,28,65,72,y-.35,1.55,MaterialAtlas.STONE);
        }else if(map.site()==HouseMap.Site.FARMHOUSE){
            if(Math.hypot(x-11,z-31)<46)
                pitchedRoof(out,2,20,2,57,y,2.1,MaterialAtlas.AGED_WOOD);
            if(Math.hypot(x-43,z-31)<46)
                pitchedRoof(out,34,54,2,57,y,2.1,MaterialAtlas.AGED_WOOD);
            if(Math.hypot(x-27,z-30)<46)
                pitchedRoof(out,20,34,2,60,y,2.7,MaterialAtlas.STONE);
        }else if(map.site()==HouseMap.Site.SCHOOL){
            if(Math.hypot(x-14,z-38)<51)
                pitchedRoof(out,2,27,3,69,y,2.4,MaterialAtlas.STONE);
            if(Math.hypot(x-55,z-38)<51)
                pitchedRoof(out,42,68,3,69,y,2.4,MaterialAtlas.STONE);
            if(Math.hypot(x-34,z-35)<52)
                pitchedRoof(out,27,43,1,70,y,3.6,MaterialAtlas.STONE);
        }
    }
    private List<Face> scene(HouseMap map,int ghostRoom,boolean ghostVisible,int wardRoom,int hunterRoom,
            double clock,List<RemoteBody> others,Apparition apparition,List<WorldMark> marks) {
        List<Face> out=new ArrayList<>(2000);
        stableGpuFaces.clear();
        shellGpuFaces.clear();
        residentSceneryFaces.clear();visibleResidentScenery.clear();
        residentOmittedFaces=0;
        // Only House-authored immutable source faces enter the GPU light cache.
        // Deployed tools, switches, portals, apparitions and event effects remain live.
        levelArchitecture(out,map);
        beginDynamicGeometry(map);
        looseClutter(out,map);
        eventFixtures(out,map);
        finishDynamicGeometry();
        for(RitualSites.Site site:RitualSites.all(map))
            if(Math.hypot(site.x()-x,site.z()-z)<14)
                ritualInstallation(out,site,clock,activeRite==site.rite());
        if(apparition!=null&&strikeUntilTick>=roomLightTick
                &&Math.hypot(apparition.x()-x,apparition.z()-z)<14){
            // Telegraph only at a host-disclosed apparition; do not expose invisible ghost positions.
            double age=Math.max(0,Math.min(1,
                1-(strikeUntilTick-roomLightTick)/(double)LanTelegraphedStrike.WINDUP_TICKS));
            for(int k=0;k<12;k++){
                double a=k*Math.PI/6+clock*3.8;
                double r=.40+.45*age;
                box(out,apparition.x()+Math.cos(a)*r-.032,
                    .14+.22*(1+Math.sin(clock*9+k)),
                    apparition.z()+Math.sin(a)*r-.032,
                    .065,.11,.065,k%2==0?0xea5e69:0xffb782);
            }
        }
        if(Math.hypot(map.van().placement().x()-x,map.van().placement().z()-z)<14)
            vanModel(out,map.van(),rackStock,map);
        // Road and traffic props are exterior-only. Nearby rooms never instantiate
        // a second duplicate set of these global world objects.
        if(!map.nativeSite()&&Math.hypot(x-map.van().placement().x(),z-map.van().placement().z())<20)
            roadsideModels(out,map);
        // Portable lights exist only when host-owned inventory was physically
        // deployed; lit housings and stationary illumination follow their position.
        for(LanPortableLights.Light light:portablePositions.values())
            if(Math.hypot(light.x()-x,light.z()-z)<13.5)
                imported(out,light.mesh(),light.x(),light.y()+.035,light.z(),1.0,0);
        // Replicated dropped instruments use their actual approved 3D source mesh.
        for(var drop:droppedGear.values())if(Math.hypot(drop.x()-x,drop.z()-z)<13.5){
            String mesh=EquipmentModelCatalog.model(drop.tool(),drop.tier());
            imported(out,mesh,drop.x(),drop.y()-castleBounds(mesh)[1]+.012,drop.z(),1.0,0);
        }
        // Tripods are real placed supports, never decor dropped by the map loader.
        for(VanTripods.Stand stand:tripods.values())
            if(Math.hypot(stand.x()-x,stand.z()-z)<13.5)
                imported(out,stand.mesh(),stand.x(),stand.y(),stand.z(),1.0,0);
        // Video cameras are actual mounted viewports; their footage is rendered
        // from this replicated camera location in the hunter's van monitor.
        for(LanVideoCameras.Camera camera:videoCameras.values())
            if(Math.hypot(camera.x()-x,camera.z()-z)<13.5)
                imported(out,"exploration_photo_camera",
                    camera.x(),camera.y()+.14,camera.z(),1.05,
                    Math.toRadians(camera.heading()));
        // An ignited incense bundle stays physically present for its burn duration.
        // These wisps are light/smoke only and never fabricate spectral evidence.
        incense.removeIf(b->b.untilTick()<roomLightTick);
        for(IncenseSmoke burn:incense){
            if(Math.hypot(burn.x()-x,burn.z()-z)>13.5)continue;
            double floor=map.groundHeight(burn.x(),burn.z(),burn.room());
            imported(out,EquipmentModelCatalog.variant("INCENSE",
                EquipmentTiers.Tier.I,"burning"),burn.x(),floor+.045,
                burn.z(),.7,0);
            double phase=clock*1.7+burn.x();
            // Last embers dissipate instead of cutting a full column off instantly.
            int density=Math.max(1,Math.min(8,(burn.untilTick()-roomLightTick+1)/2));
            for(int i=0;i<density;i++){
                double rise=.2+i*.22;
                double sway=Math.sin(phase+i*.8)*(.04+rise*.07);
                double px=burn.x()+sway,pz=burn.z()+Math.cos(phase+i*.45)*.07;
                double spread=.05+i*.009;
                box(out,px-spread*.5,floor+rise,pz-spread*.5,spread,.04+i*.004,spread,
                    i%2==0?0x6e8888:0x8f9d96);
            }
        }
        // Physical array models appear only for host-authorized placed nodes.
        for(VanSensorStations.Station node:sensorPositions.values()){
            if(Math.hypot(node.x()-x,node.z()-z)>13.5)continue;
            double floor=node.floor(map);
            if(!Double.isFinite(floor))continue; // legacy ambiguous placement, no invented mesh position
            imported(out,node.model(),node.x(),floor+.04,node.z(),1.0,0);
        }
        // This device exists ONLY after an owner physically deploys it.
        // Projected light is a physical effect, not an evidence qualification check.
        for(LanDotsProjectors.Placement placement:dotsPositions.values()){
            if(Math.hypot(placement.x()-x,placement.z()-z)>13.5)continue;
            String mesh=dotsDeployedMesh(placement.tier());
            // Rest the actual approved deployed GLB on the measured floor.
            // The old "vape_mp_1" placeholder was not projector hardware.
            double floor=map.groundHeight(placement.x(),placement.z(),placement.room());
            imported(out,mesh,placement.x(),floor-castleBounds(mesh)[1]+.015,
                placement.z(),1.0,-Math.toRadians(placement.heading()));
        }
        for(var station:sensorPositions.values())if(station.tool().equals("LASER_GRID")&&laserPowered.getOrDefault(station.owner(),true)){
            var contact=laserContacts.get(station.id());if(contact!=null&&(roomLightTick<contact.tick()||roomLightTick-contact.tick()>3))contact=null;
            for(var beam:StructuredLightVolume.beams(map,station))for(var segment:StructuredLightVolume.distort(beam,contact,clock*6))opticalSegment(out,segment,station.room());
        }
        if(placedWritingBookRoom>=0&&placedWritingBookRoom<HouseMap.INDOOR_ROOMS){
            double bx=writingBookHasPosition?writingBookX:map.centerX(placedWritingBookRoom)-.5;
            double bz=writingBookHasPosition?writingBookZ:map.centerZ(placedWritingBookRoom)-.35;
            double by=writingBookHasPosition?writingBookY:map.groundHeight(bx,bz,placedWritingBookRoom);
            if(Math.hypot(bx-x,bz-z)<14)
                imported(out,EquipmentModelCatalog.variant("GHOST_WRITING_BOOK",writingBookHasPosition?writingBookTier:EquipmentTiers.Tier.I,writingBookStyle==null?"open":"open_"+writingBookStyle.name().toLowerCase(java.util.Locale.ROOT)),bx,by,bz,1.0,0);
        }
        // Character bodies are rendered as directional alpha-masked sprites after geometry.
        if(wardRoom>=0){
            int r=wardRoom;double wx=map.centerX(r),wz=map.centerZ(r);
            // Visible prepared circle is constrained to the anchor room; it is not a magic menu flag.
            quad(out,new Point(wx-.8,.035,wz-.8),new Point(wx+.8,.035,wz-.8),new Point(wx+.8,.035,wz-.65),new Point(wx-.8,.035,wz-.65),0x9b85b8);
            quad(out,new Point(wx-.8,.035,wz+.65),new Point(wx+.8,.035,wz+.65),new Point(wx+.8,.035,wz+.8),new Point(wx-.8,.035,wz+.8),0x9b85b8);
        }
        if(soloPlacedSalt!=null&&Math.hypot(soloPlacedSalt.x()-x,soloPlacedSalt.z()-z)<14){
            var salt=soloPlacedSalt;
            imported(out,EquipmentModelCatalog.variant("SALT",
                EquipmentTiers.Tier.I,"deployed"),salt.x(),salt.y(),salt.z(),
                1.0,salt.headingRadians());
        }
        for(WorldMark mark:marks) {
            double mx=mark.x(),mz=mark.z(),yy=mark.height();
            if(Math.hypot(mx-x,mz-z)>14)continue;
            switch(mark.kind()){
                case CROSS -> {
                    // Laid cross: original source geometry, not a hard-coded cruciform box.
                    imported(out,"cross_mp_2",mx,yy,mz,1.7,0);
                }
                case WARD -> {
                    // Ground seal remains visible even when the projectile has landed.
                    var area=SafeAreaBarrier.settledWard(map,mark);
                    if(area!=null){double base=area.y()+.038;
                        box(out,mx-.75,base,mz-.75,1.50,.06,.095,0x7fc6bf);
                        box(out,mx-.75,base,mz+.655,1.50,.06,.095,0x7fc6bf);
                        box(out,mx-.75,base,mz-.65,.095,.06,1.30,0x7fc6bf);
                        box(out,mx+.655,base,mz-.65,.095,.06,1.30,0x7fc6bf);
                    }else box(out,mx-.09,yy,mz-.09,.18,.20,.18,0x9bede0);
                }
                case SALT -> {
                    // A purchased and actually deployed salt pouch receives its
                    // approved ground-state mesh at the host's real floor height.
                    imported(out,EquipmentModelCatalog.variant("SALT",
                        EquipmentTiers.Tier.I,"deployed"),mx,yy,mz,1.0,0);
                }
            }
        }
        return out;
    }
    /** Immutable contiguous authored shell ranges, preserving original ordering. */
    private record ShellChunk(int room,int start,int end,double minX,double minY,double minZ,
        double maxX,double maxY,double maxZ){}
    private static final int SHELL_CHUNK_SIZE=256;
    private HouseMap shellSourceMap;
    private String shellSourceRevision="";
    /** CPU-owned loading preparation statistics; never a second scene cache. */
    record StaticPreparation(String revision,boolean shellReused,
            boolean sceneryReused,int shellChunks,int shellFaces,
            int sceneryInstances,long elapsedNs){}
    /** Stage 2: prepare existing immutable shell/material/AABB and instance
     * indexes before the first gameplay frame. The cinematic never owns a
     * duplicate of these faces. GPU uploads remain on the backend owner thread.
     * Door positions are intentionally absent from the revision key: a door
     * moving must not rebuild an entire level's immutable geometry. */
    StaticPreparation prepareStaticScene(HouseMap map){
        Objects.requireNonNull(map,"map");
        long started=System.nanoTime();
        String revision=map.level().revision()+":"+map.hidingDensity();
        boolean sameShell=map==shellSourceMap&&revision.equals(shellSourceRevision);
        boolean sameScenery=map==scenerySourceMap&&map.level().revision().equals(sceneryRevision)
            &&map.hidingDensity()==sceneryHidingDensity;
        // Native sites have a separate terrain owner and cache lifecycle.
        // Do not report stale House geometry from an earlier renderer scene
        // as though it had been prebaked for a native level.
        if(map.nativeSite())return new StaticPreparation(revision,false,false,
            0,0,0,System.nanoTime()-started);
        staticShellChunks(map);
        int count=scenery(map).instances().size();
        return new StaticPreparation(revision,sameShell,sameScenery,
            preparedShellChunks.size(),preparedShellFaces.size(),
            count,System.nanoTime()-started);
    }
    private List<Face> preparedShellFaces=List.of();
    private List<ShellChunk> preparedShellChunks=List.of();
    // Material IDs belong to authored immutable chunks; preparing them once
    // eliminates a LinkedHashSet scan/boxing every visible GPU frame.
    private List<int[]> preparedShellMaterials=List.of();
    // Prepared during level loading: no per-toggle source scans to find
    // material faces across the same static shell chunk.
    private List<java.util.Map<Integer,List<Face>>> preparedShellMaterialFaces=List.of();
    private boolean shellChunkCulling=true;
    /** Functional reference only; no player-facing option is introduced. */
    public void setShellChunkCulling(boolean enabled){shellChunkCulling=enabled;}
    public record ShellChunkStats(int totalChunks,int rejectedChunks,
        int candidateFaces,int rejectedFaces,int totalFaces,int distinctRooms){}
    private ShellChunkStats shellChunkStats=new ShellChunkStats(0,0,0,0,0,0);
    private int shellPreparedRoomCount;
    public ShellChunkStats shellChunkStats(){return shellChunkStats;}
    private boolean exportFullLevel;

    private static void own(List<Face> out,List<Face> faces,int room){for(Face f:faces)out.add(f.owned(room));}
    private boolean instancedScenery=true;
    private SceneryInstances sceneryInstances;
    private String sceneryRevision;
    private int sceneryHidingDensity;
    private HouseMap scenerySourceMap;
    private List<Face> expandedScenery;
    private static final long PREPARED_SCENERY_TRIANGLE_LIMIT=120_000;
    /** Transitional immutable prepared faces, bounded separately from GPU VBOs.
     * Reuse a working-set for at least two frames before permitting eviction:
     * otherwise a scene larger than this budget can cause 100% LRU thrash. */
    private static final class PreparedFaces {
        final List<Face> faces;
        long lastSeenFrame;
        PreparedFaces(List<Face> faces,long frame){this.faces=faces;lastSeenFrame=frame;}
    }
    private final java.util.LinkedHashMap<SceneryInstances.Instance,PreparedFaces>
        preparedScenery=new java.util.LinkedHashMap<>(128,.75f,true);
    private long preparedSceneryFrame,preparedSceneryTriangles,preparedSceneryBuilds,
        preparedSceneryHits,preparedSceneryEvictions;
    public record PreparedSceneryStats(long builtInstances,long reusedInstances,
        long evictedInstances,int cachedInstances,long cachedTriangles,long triangleLimit){}
    public PreparedSceneryStats preparedSceneryStats(){
        return new PreparedSceneryStats(preparedSceneryBuilds,preparedSceneryHits,
            preparedSceneryEvictions,preparedScenery.size(),
            preparedSceneryTriangles,PREPARED_SCENERY_TRIANGLE_LIMIT);
    }
    private Point[] instancePoints=new Point[0];
    public record InstanceStats(int instances,int visible,int culled,int templates,long expandedTriangles,long sharedTriangles,long submittedTriangles){}
    private static final InstanceStats NO_SCENERY_STATS=new InstanceStats(0,0,0,0,0,0,0);
    private InstanceStats instanceStats=NO_SCENERY_STATS;
    public InstanceStats instanceStats(){return instanceStats;}
    /** Reference path for visual/performance comparison; UI and authoritative world state are unaffected. */
    public void setInstancedScenery(boolean enabled){instancedScenery=enabled;if(enabled)expandedScenery=null;}
    private SceneryInstances scenery(HouseMap map){
        String revision=map.level().revision();
        int hidingDensity=map.hidingDensity();
        if(map!=scenerySourceMap||!revision.equals(sceneryRevision)||hidingDensity!=sceneryHidingDensity){
            for(var chunk:residentScenery.values())releaseWorldChunk(chunk);
            residentScenery.clear();
            for(var auxiliary:auxiliaryWorld.values())for(var chunk:auxiliary.chunks())releaseWorldChunk(chunk);
            auxiliaryWorld.clear();authoredFixtureGeometry.clear();
            sceneryInstances=new SceneryInstances(map.level(),hidingDensity);
            scenerySourceMap=map;sceneryRevision=revision;sceneryHidingDensity=hidingDensity;expandedScenery=null;
            preparedScenery.clear();preparedSceneryTriangles=0;
        }
        return sceneryInstances;
    }
    private static Point[] transformed(SceneryInstances.Instance instance,Point[] scratch){
        int count=instance.template.vertexCount();if(scratch.length<count)scratch=new Point[count];
        for(int i=0;i<count;i++){var p=instance.point(i);scratch[i]=new Point(p.x(),p.y(),p.z());}return scratch;
    }
    private static Face instanceFace(SceneryInstances.Instance instance,int triangle,Point[] points){
        var mesh=instance.template;int a=mesh.index(triangle*3),b=mesh.index(triangle*3+1),c=mesh.index(triangle*3+2);
        var av=mesh.vertex(a);var bv=mesh.vertex(b);var cv=mesh.vertex(c);
        return new Face(points[a],points[b],points[c],0xffffff,instance.material(triangle),av.u(),av.v(),bv.u(),bv.v(),cv.u(),cv.v(),instance.room);
    }
    private static void flattenInstances(List<Face> out,SceneryInstances scene){
        Point[] scratch=new Point[0];for(var instance:scene.instances()){
            scratch=transformed(instance,scratch);
            for(int i=0;i<instance.template.triangleCount();i++)out.add(instanceFace(instance,i,scratch));
        }
    }
    /** Immutable world-space scenery faces are prepared once per visible
     * instance and retained across frame/camera movement until scene revision.
     * Bounded LRU avoids expanding an entire outdoor map indefinitely.
     * GPU per-material vertex batches still use the legacy bridge for now. */
    private List<Face> preparedSceneryFaces(SceneryInstances.Instance instance){
        var cached=preparedScenery.get(instance);
        if(cached!=null){
            cached.lastSeenFrame=preparedSceneryFrame;
            preparedSceneryHits++;
            return cached.faces;
        }
        int count=instance.template.triangleCount();
        var vertices=transformed(instance,new Point[0]);
        var faces=new ArrayList<Face>(count);
        for(int i=0;i<count;i++)faces.add(instanceFace(instance,i,vertices));
        preparedSceneryBuilds++;
        if(count==0||count>PREPARED_SCENERY_TRIANGLE_LIMIT)return faces;
        while(preparedSceneryTriangles+count>PREPARED_SCENERY_TRIANGLE_LIMIT
                &&!preparedScenery.isEmpty()){
            // Never evict faces used in this or the preceding frame: when
            // the authored scene exceeds the budget, skip admission instead
            // of evicting the entire warm working-set every frame.
            var iterator=preparedScenery.entrySet().iterator();
            boolean evicted=false;
            while(iterator.hasNext()){
                var entry=iterator.next();
                if(entry.getValue().lastSeenFrame>=preparedSceneryFrame-1)continue;
                preparedSceneryTriangles-=entry.getValue().faces.size();
                iterator.remove();preparedSceneryEvictions++;evicted=true;
                break;
            }
            if(!evicted)return faces;
        }
        var retained=List.copyOf(faces);
        preparedScenery.put(instance,new PreparedFaces(retained,preparedSceneryFrame));
        preparedSceneryTriangles+=count;
        return retained;
    }
    /** Shared map meshes join the current GPU batch or its CPU fallback once.
     * Never draw CPU instances over an asynchronous OpenGL framebuffer. */
    private void appendSceneryInstances(List<Face> out,HouseMap map){
        var scene=scenery(map);int visible=0;long triangles=0;
        if(exportFullLevel){flattenInstances(out,scene);return;}
        if(!instancedScenery){
            if(expandedScenery==null){var all=new ArrayList<Face>();flattenInstances(all,scene);expandedScenery=List.copyOf(all);}
            out.addAll(expandedScenery);return;
        }
        preparedSceneryFrame++;
        double hx=renderWidth*.5/focal+.025,hy=renderHeight*.5/focal+.025;
        // Portable-light state cannot change while this scene is assembled.
        // Compute it once instead of allocating/scanning for every visible
        // instance in the outdoor and Castle-adjacent maps.
        boolean portableLightActive=hasActivePortableLight();
        for(var instance:scene.instances()){
            if(!instance.visible(x,eyeHeight,z,yaw,pitch,hx,hy,NEAR))continue;
            visible++;
            boolean resident=worldResidentEnabled&&gpuAvailable()&&!uvLamp
                &&!instance.mesh.equals("tv_mp_1")
                &&!portableLightActive;
            var chunk=resident?residentScenery.get(instance):null;
            List<Face> immutable=chunk==null?preparedSceneryFaces(instance):chunk.faces;
            if(resident){
                if(chunk==null){chunk=worldChunk(immutable);residentScenery.put(instance,chunk);}
                visibleResidentScenery.add(chunk);
                if(dotsPositions.isEmpty())residentOmittedFaces+=immutable.size();
                else residentSceneryFaces.addAll(immutable);
            }
            if(!resident||!dotsPositions.isEmpty())out.addAll(immutable);
            if(!resident)stableGpuFaces.addAll(immutable);
            triangles+=instance.template.triangleCount();
        }
        instanceStats=new InstanceStats(scene.instances().size(),visible,scene.instances().size()-visible,scene.templates().size(),scene.expandedTriangles(),scene.sharedTriangles(),triangles);
    }
    /** Dynamic portable illumination requires the existing transient path.
     * Keep the decision allocation-free because it is consulted by each
     * renderer phase on every frame. */
    private boolean hasActivePortableLight(){
        for(var light:portablePositions.values())if(light.on())return true;
        return false;
    }
    private static boolean nearPlane(double a,double b){return Math.abs(a-b)<.12;}
    private static void levelWallPatch(List<Face> out,LevelDefinition.Room r,boolean alongX,double plane,
            double from,double to,double bottom,double top,int material){
        if(to-from<.005||top-bottom<.005)return;
        // Each height band owns its surface. Timber never overlays a plaster face.
        if(LevelMaterials.panelled(r)){
            levelWallPatchPlain(out,alongX,plane,from,to,Math.max(bottom,r.y()),Math.min(top,r.y()+.15),LevelMaterials.WOOD);
            levelWallPatchPlain(out,alongX,plane,from,to,Math.max(bottom,r.y()+.15),Math.min(top,r.y()+.88),LevelMaterials.WOOD);
            levelWallPatchPlain(out,alongX,plane,from,to,Math.max(bottom,r.y()+.88),Math.min(top,r.y()+.925),LevelMaterials.WOOD);
            levelWallPatchPlain(out,alongX,plane,from,to,Math.max(bottom,r.y()+.925),top,material);
        }else if(BlackpineRoomFinishes.isWall(material)){
            double u0=BlackpineRoomFinishes.wallU(r,alongX,plane,from),u1=BlackpineRoomFinishes.wallU(r,alongX,plane,to);
            double v0=1-(bottom-r.y())/r.height(),v1=1-(top-r.y())/r.height();
            texturedQuad(out,new Point(alongX?from:plane,bottom,alongX?plane:from),
                new Point(alongX?to:plane,bottom,alongX?plane:to),new Point(alongX?to:plane,top,alongX?plane:to),
                new Point(alongX?from:plane,top,alongX?plane:from),material,u0,v0,u1,v0,u1,v1,u0,v1,0xffffff);
        }else levelWallPatchPlain(out,alongX,plane,from,to,bottom,top,material);
        if(bottom<=r.y()+.01){
            double length=to-from,xx=alongX?from:plane-.025,zz=alongX?plane-.025:from;
            texturedBox(out,xx,r.y()+.02,zz,alongX?length:.05,.13,alongX?.05:length,LevelMaterials.WOOD);
            if(LevelMaterials.panelled(r)){
                texturedBox(out,xx,r.y()+.88,zz,alongX?length:.06,.045,alongX?.06:length,LevelMaterials.WOOD);
                for(double t=from+.15;t<to-.10;t+=.62){
                    double x=alongX?t:plane-.03,z=alongX?plane-.03:t;
                    texturedBox(out,x,r.y()+.16,z,alongX?.035:.06,.70,alongX?.06:.035,LevelMaterials.WOOD);
                }
            }
        }
        if(top>=r.y()+r.height()-.05){double len=to-from;
            texturedBox(out,alongX?from:plane-.045,top-.12,alongX?plane-.045:from,
                alongX?len:.09,.09,alongX?.09:len,LevelMaterials.WOOD);
        }
    }
    private static void levelWallPatchPlain(List<Face> out,boolean ax,double plane,double a,double b,double y0,double y1,int mat){
        if(y1<=y0)return;
        texturedQuad(out,new Point(ax?a:plane,y0,ax?plane:a),new Point(ax?b:plane,y0,ax?plane:b),
            new Point(ax?b:plane,y1,ax?plane:b),new Point(ax?a:plane,y1,ax?plane:a),mat,
            a/2,0,b/2,0,b/2,(y1-y0),a/2,(y1-y0),0xffffff);
    }
    private static void levelWall(List<Face> out,LevelDefinition level,LevelDefinition.Room r,boolean alongX,double plane,double from,double to){
        // An open hayloft is a deck inside the barn volume, not another set
        // of coplanar enclosing walls painted over the barn's existing walls.
        if(r.name().toLowerCase().contains("loft")){
            var parent=level.rooms().stream().filter(p->!p.outside()&&p.id()!=r.id()&&p.y()<r.y()
                &&p.y()+p.height()>=r.y()+r.height()-.05&&p.x0()<=r.x0()&&p.x1()>=r.x1()&&p.z0()<=r.z0()&&p.z1()>=r.z1()).findFirst().orElse(null);
            if(parent!=null){
                boolean perimeter=alongX?(nearPlane(plane,parent.z0())||nearPlane(plane,parent.z1())):(nearPlane(plane,parent.x0())||nearPlane(plane,parent.x1()));
                if(!perimeter){
                    // A loft edge is a railing, except across the *real* stair
                    // aperture. A continuous handrail here seals the staircase.
                    var cuts=new java.util.TreeSet<Double>();
                    cuts.add(from);cuts.add(to);
                    for(var hole:level.voids())if(Math.abs(hole.y()-r.y())<.05
                            &&(alongX?(plane>hole.z0()&&plane<hole.z1())
                                :(plane>hole.x0()&&plane<hole.x1()))){
                        double low=alongX?hole.x0():hole.z0(),high=alongX?hole.x1():hole.z1();
                        if(low>from+.001&&low<to-.001)cuts.add(low);
                        if(high>from+.001&&high<to-.001)cuts.add(high);
                    }
                    Double start=null;
                    for(double end:cuts){
                        if(start!=null&&end-start>.03){
                            double middle=(start+end)/2;
                            if(!level.floorVoid(alongX?middle:plane,r.y(),alongX?plane:middle))
                                levelRail(out,alongX?start:plane,r.y(),alongX?plane:start,
                                    alongX?end:plane,r.y(),alongX?plane:end);
                        }
                        start=end;
                    }
                }
                return;
            }
        }
        var openings=level.wallPortals(r.id()).stream().filter(p->!p.kind().equals("stair")&&p.alongX()==alongX
            &&p.y()>=r.y()-.01&&p.y()<r.y()+r.height()
            &&nearPlane(alongX?p.z():p.x(),plane)).sorted(java.util.Comparator.comparingDouble(p->alongX?p.x():p.z())).toList();
        double direction=nearPlane(plane,alongX?r.z0():r.x0())?1:-1;
        double facePlane=plane+direction*LevelDefinition.WALL_HALF_THICKNESS;
        if(openings.stream().anyMatch(p->!nearPlane(p.y(),r.y()))){
            levelTallWall(out,r,alongX,plane,facePlane,from,to,openings);
            return;
        }
        double at=from;int mat=BlackpineRoomFinishes.wall(level,r);
        for(var p:openings){
            double mid=alongX?p.x():p.z(),lo=Math.max(from,mid-p.width()/2),hi=Math.min(to,mid+p.width()/2);
            if(hi<=from||lo>=to)continue;
            levelWallPatch(out,r,alongX,facePlane,at,lo,r.y(),r.y()+r.height()-.04,mat);
            boolean window=p.kind().equals("window");double sill=window?r.y()+1.0:r.y();double head=window?r.y()+2.35:r.y()+2.32;
            if(window)levelWallPatch(out,r,alongX,facePlane,lo,hi,r.y(),sill,mat);
            levelWallPatch(out,r,alongX,facePlane,lo,hi,head,r.y()+r.height()-.04,mat);
            if(p.a()==r.id()){
            double xx=alongX?lo-.055:plane-.11,zz=alongX?plane-.11:lo-.055;
            texturedBox(out,xx,sill,zz,alongX?.07:.22,head-sill,alongX?.22:.07,LevelMaterials.WOOD);
            texturedBox(out,alongX?hi-.015:plane-.11,sill,alongX?plane-.11:hi-.015,
                alongX?.07:.22,head-sill,alongX?.22:.07,LevelMaterials.WOOD);
            texturedBox(out,xx,head-.045,zz,alongX?hi-lo+.11:.22,.09,alongX?.22:hi-lo+.11,LevelMaterials.WOOD);
            if(window)texturedBox(out,xx,sill-.045,zz,alongX?hi-lo+.11:.22,.07,alongX?.22:hi-lo+.11,LevelMaterials.WOOD);
            }
            at=Math.max(at,hi);
        }
        levelWallPatch(out,r,alongX,facePlane,at,to,r.y(),r.y()+r.height()-.04,mat);
    }
    /** Partition both height and length so an upper opening never removes a
     * lower wall band or fills another opening sharing the same horizontal bay. */
    private static void levelTallWall(List<Face> out,LevelDefinition.Room r,
            boolean alongX,double plane,double facePlane,double from,double to,List<LevelDefinition.Portal> openings){
        var xs=new java.util.TreeSet<Double>();var ys=new java.util.TreeSet<Double>();
        double top=r.y()+r.height()-.04;xs.add(from);xs.add(to);ys.add(r.y());ys.add(top);
        var cuts=new ArrayList<double[]>();
        for(var p:openings){
            double mid=alongX?p.x():p.z(),lo=Math.max(from,mid-p.width()/2),hi=Math.min(to,mid+p.width()/2);
            double sill=Math.max(r.y(),p.y()+(p.kind().equals("window")?1:0));
            double head=Math.min(top,p.y()+(p.kind().equals("window")?2.35:2.32));
            if(hi<=lo||head<=sill)continue;
            xs.add(lo);xs.add(hi);ys.add(sill);ys.add(head);cuts.add(new double[]{lo,hi,sill,head});
            // A contained loft suppresses its duplicate walls. Its enclosing
            // volume therefore owns the frame for that portal as well.
            if(p.a()==r.id()||(p.a()!=r.id()&&p.b()!=r.id())){
                double xx=alongX?lo-.055:plane-.11,zz=alongX?plane-.11:lo-.055;
                texturedBox(out,xx,sill,zz,alongX?.07:.22,head-sill,alongX?.22:.07,LevelMaterials.WOOD);
                texturedBox(out,alongX?hi-.015:plane-.11,sill,alongX?plane-.11:hi-.015,
                    alongX?.07:.22,head-sill,alongX?.22:.07,LevelMaterials.WOOD);
                texturedBox(out,xx,head-.045,zz,alongX?hi-lo+.11:.22,.09,alongX?.22:hi-lo+.11,LevelMaterials.WOOD);
                if(p.kind().equals("window"))texturedBox(out,xx,sill-.045,zz,alongX?hi-lo+.11:.22,.07,alongX?.22:hi-lo+.11,LevelMaterials.WOOD);
            }
        }
        var xx=new ArrayList<>(xs);var yy=new ArrayList<>(ys);
        for(int x=0;x<xx.size()-1;x++)for(int y=0;y<yy.size()-1;y++){
            double a=xx.get(x),b=xx.get(x+1),lo=yy.get(y),hi=yy.get(y+1),mx=(a+b)/2,my=(lo+hi)/2;
            if(cuts.stream().anyMatch(c->mx>c[0]&&mx<c[1]&&my>c[2]&&my<c[3]))continue;
            levelWallPatch(out,r,alongX,facePlane,a,b,lo,hi,LevelMaterials.wall(r));
        }
    }
    private static void levelRail(List<Face> out,double x0,double y0,double z0,double x1,double y1,double z1){
        double length=Math.hypot(x1-x0,z1-z0);int count=Math.max(1,(int)Math.ceil(length/.24));
        for(int i=0;i<=count;i++){
            double t=i/(double)count,xx=x0+(x1-x0)*t,zz=z0+(z1-z0)*t,yy=y0+(y1-y0)*t;
            texturedBox(out,xx-.022,yy,zz-.022,.044,.92,.044,LevelMaterials.WOOD);
        }
        double dx=x1-x0,dz=z1-z0,ex=-dz/length*.045,ez=dx/length*.045;
        quad(out,new Point(x0+ex,y0+.96,z0+ez),new Point(x1+ex,y1+.96,z1+ez),new Point(x1-ex,y1+.96,z1-ez),new Point(x0-ex,y0+.96,z0-ez),0x96764e);
        quad(out,new Point(x0+ex,y0+.90,z0+ez),new Point(x1+ex,y1+.90,z1+ez),new Point(x1+ex,y1+.96,z1+ez),new Point(x0+ex,y0+.96,z0+ez),0x685035);
    }
    private static void levelDeck(List<Face> out,LevelDefinition level,LevelDefinition.Room r,boolean ceiling){
        if(!ceiling&&r.outside()&&r.id()!=14&&WorldTerrainSurface.walking(level))return;
        var terrain=SiteTerrain.of(level);
        if(!ceiling&&terrain!=null&&r.outside()&&r.id()!=14){terrainDeck(out,terrain,r);return;}
        double deck=ceiling?r.y()+r.height():r.y(),surface=ceiling?deck-.04:deck;
        java.util.TreeSet<Double> xs=new java.util.TreeSet<>(),zs=new java.util.TreeSet<>();
        xs.add(r.x0());xs.add(r.x1());zs.add(r.z0());zs.add(r.z1());
        for(double x=Math.ceil(r.x0()/2)*2;x<r.x1();x+=2)xs.add(x);
        for(double z=Math.ceil(r.z0()/2)*2;z<r.z1();z+=2)zs.add(z);
        for(var v:level.voids())if(Math.abs(v.y()-deck)<.05){
            if(v.x0()>r.x0()&&v.x0()<r.x1())xs.add(v.x0());if(v.x1()>r.x0()&&v.x1()<r.x1())xs.add(v.x1());
            if(v.z0()>r.z0()&&v.z0()<r.z1())zs.add(v.z0());if(v.z1()>r.z0()&&v.z1()<r.z1())zs.add(v.z1());
        }
        if(r.outside())for(var indoor:level.rooms())if(indoor.id()!=r.id()&&Math.abs(indoor.y()-deck)<.05&&(!indoor.outside()
                ||(indoor.x1()-indoor.x0())*(indoor.z1()-indoor.z0())<(r.x1()-r.x0())*(r.z1()-r.z0()))){
            if(indoor.x0()>r.x0()&&indoor.x0()<r.x1())xs.add(indoor.x0());if(indoor.x1()>r.x0()&&indoor.x1()<r.x1())xs.add(indoor.x1());
            if(indoor.z0()>r.z0()&&indoor.z0()<r.z1())zs.add(indoor.z0());if(indoor.z1()>r.z0()&&indoor.z1()<r.z1())zs.add(indoor.z1());
        }
        int roomFinish=ceiling?-1:BlackpineRoomFinishes.floor(level,r);
        var floorPatches=level.sockets().stream().filter(p->p.room()==r.id()&&(p.type().equals("floor_finish")||p.type().equals("floor_cutout"))).toList();
        if(!ceiling)for(var patch:floorPatches){String[] shape=patch.style().split(":");double w=Double.parseDouble(shape[0])/2,d=Double.parseDouble(shape[1])/2;
            for(double edge:new double[]{patch.x()-w,patch.x()+w})if(edge>r.x0()&&edge<r.x1())xs.add(edge);
            for(double edge:new double[]{patch.z()-d,patch.z()+d})if(edge>r.z0()&&edge<r.z1())zs.add(edge);
        }
        var xx=new ArrayList<>(xs);var zz=new ArrayList<>(zs);
        for(int i=0;i<xx.size()-1;i++)for(int j=0;j<zz.size()-1;j++){
            double x0=xx.get(i),x1=xx.get(i+1),z0=zz.get(j),z1=zz.get(j+1),mx=(x0+x1)/2,mz=(z0+z1)/2;
            if(level.floorVoid(mx,deck,mz))continue;
            if(r.outside()&&level.rooms().stream().anyMatch(in->in.id()!=r.id()&&Math.abs(in.y()-deck)<.05&&mx>in.x0()&&mx<in.x1()&&mz>in.z0()&&mz<in.z1()
                &&(!in.outside()||(in.x1()-in.x0())*(in.z1()-in.z0())<(r.x1()-r.x0())*(r.z1()-r.z0()))))continue;
            if(ceiling&&level.rooms().stream().anyMatch(in->!in.outside()&&in.id()!=r.id()&&Math.abs(in.y()+in.height()-deck)<.05
                &&in.x0()<=r.x0()&&in.x1()>=r.x1()&&in.z0()<=r.z0()&&in.z1()>=r.z1()
                &&((in.x1()-in.x0())*(in.z1()-in.z0())>(r.x1()-r.x0())*(r.z1()-r.z0())+.01||in.id()<r.id())))continue;
            int mat=ceiling?LevelMaterials.CEILING:LevelMaterials.floor(r);
            if(!ceiling&&level.id().equals("blackpine")&&r.outside()&&r.id()!=14)mat=GlbProps.model("level_woodland_floor").triangles().get(0).material();
            boolean cut=false;if(!ceiling)for(var patch:floorPatches){String[] shape=patch.style().split(":");if(Math.abs(mx-patch.x())<Double.parseDouble(shape[0])/2&&Math.abs(mz-patch.z())<Double.parseDouble(shape[1])/2){if(patch.type().equals("floor_cutout"))cut=true;else mat=LevelMaterials.TILE;}}
            if(cut)continue;
            if(ceiling)texturedQuad(out,new Point(x0,surface,z0),new Point(x1,surface,z0),new Point(x1,surface,z1),new Point(x0,surface,z1),mat,x0/4,z0/4,x1/4,z0/4,x1/4,z1/4,x0/4,z1/4,0xffffff);
            else if(roomFinish>=0 && mat==LevelMaterials.floor(r)){
                double width=r.x1()-r.x0(),length=r.z1()-r.z0();
                double u0=(x0-r.x0())/width,u1=(x1-r.x0())/width,v0=(z0-r.z0())/length,v1=(z1-r.z0())/length;
                texturedQuad(out,new Point(x0,surface,z1),new Point(x1,surface,z1),new Point(x1,surface,z0),new Point(x0,surface,z0),
                    roomFinish,u0,v1,u1,v1,u1,v0,u0,v0,0xffffff);
            }else texturedQuad(out,new Point(x0,surface,z1),new Point(x1,surface,z1),new Point(x1,surface,z0),new Point(x0,surface,z0),mat,x0/4,z1/4,x1/4,z1/4,x1/4,z0/4,x0/4,z0/4,0xffffff);
        }
        if(!ceiling)for(var cell:DeckSlabs.cells(level,r)){
            double x0=cell.x0(),x1=cell.x1(),z0=cell.z0(),z1=cell.z1(),bottom=cell.bottom(),top=cell.top();
            int mat=LevelMaterials.floor(r);
            // Separate downward-facing soffit; never reuse the upstairs top face.
            texturedQuad(out,new Point(x0,bottom,z0),new Point(x1,bottom,z0),new Point(x1,bottom,z1),new Point(x0,bottom,z1),mat,x0/4,z0/4,x1/4,z0/4,x1/4,z1/4,x0/4,z1/4,0xffffff);
            // Only exposed perimeter/aperture edges, with no internal tile seams.
            if(!DeckSlabs.solid(level,r,x0-.001,(z0+z1)/2))texturedBoxSide(out,x0,bottom,z0,x0,top,z1,mat);
            if(!DeckSlabs.solid(level,r,x1+.001,(z0+z1)/2))texturedBoxSide(out,x1,bottom,z0,x1,top,z1,mat);
            if(!DeckSlabs.solid(level,r,(x0+x1)/2,z0-.001))texturedBoxSide(out,x0,bottom,z0,x1,top,z0,mat);
            if(!DeckSlabs.solid(level,r,(x0+x1)/2,z1+.001))texturedBoxSide(out,x0,bottom,z1,x1,top,z1,mat);
        }
    }
    private static void texturedBoxSide(List<Face> out,double x0,double bottom,double z0,double x1,double top,double z1,int material){
        double width=Math.hypot(x1-x0,z1-z0)/4;
        texturedQuad(out,new Point(x0,bottom,z0),new Point(x1,bottom,z1),new Point(x1,top,z1),new Point(x0,top,z0),material,0,bottom/4,width,bottom/4,width,top/4,0,top/4,0xffffff);
    }
    private static void terrainDeck(List<Face> out,SiteTerrain terrain,LevelDefinition.Room room){
        int material=terrain.material();
        for(int iz=0;iz<terrain.nz-1;iz++)for(int ix=0;ix<terrain.nx-1;ix++){
            double x=terrain.x0+ix*SiteTerrain.STEP,z=terrain.z0+iz*SiteTerrain.STEP,xb=x+SiteTerrain.STEP,zb=z+SiteTerrain.STEP,mx=(x+xb)/2,mz=(z+zb)/2;
            if(mx<room.x0()||mx>room.x1()||mz<room.z0()||mz>room.z1()||terrain.indoors(mx,mz))continue;
            texturedQuad(out,new Point(x,terrain.vertexHeight(ix,iz),z),new Point(xb,terrain.vertexHeight(ix+1,iz),z),new Point(xb,terrain.vertexHeight(ix+1,iz+1),zb),new Point(x,terrain.vertexHeight(ix,iz+1),zb),material,terrain.u(x),terrain.v(z),terrain.u(xb),terrain.v(z),terrain.u(xb),terrain.v(zb),terrain.u(x),terrain.v(zb),0xffffff);
        }
    }
    private static Point terrainMount(Point p,SiteTerrain terrain,double oldBase){return new Point(p.x,p.y-oldBase+terrain.height(p.x,p.z),p.z);}
    private static void terrainBackdrop(List<Face> out,SiteTerrain terrain,double x0,double z0,double x1,double z1,int material){
        var xs=new java.util.TreeSet<Double>();var zs=new java.util.TreeSet<Double>();
        xs.add(x1);xs.add(terrain.x0);xs.add(terrain.x1);zs.add(z1);zs.add(terrain.z0);zs.add(terrain.z1);
        for(double x=x0;x<x1;x+=4)xs.add(x);for(double z=z0;z<z1;z+=4)zs.add(z);
        var xx=new ArrayList<>(xs);var zz=new ArrayList<>(zs);
        for(int i=0;i<xx.size()-1;i++)for(int j=0;j<zz.size()-1;j++){
            double a=xx.get(i),b=xx.get(i+1),c=zz.get(j),d=zz.get(j+1);if(terrain.contains((a+b)/2,(c+d)/2))continue;
            texturedQuad(out,new Point(a,terrain.height(a,c),c),new Point(b,terrain.height(b,c),c),new Point(b,terrain.height(b,d),d),new Point(a,terrain.height(a,d),d),material,a*.3,c*.3,b*.3,c*.3,b*.3,d*.3,a*.3,d*.3,0x9a9e89);
        }
    }
    private static List<Face> buildLevelShell(HouseMap map){
        if(map.nativeSite())return List.of();
        LevelDefinition level=map.level();List<Face> out=new ArrayList<>();
        for(var r:level.rooms()){
            List<Face> part=new ArrayList<>();
            levelDeck(part,level,r,false);
            if(!r.outside())levelDeck(part,level,r,true);
            if(!r.outside()){
                levelWall(part,level,r,true,r.z0(),r.x0(),r.x1());
                levelWall(part,level,r,true,r.z1(),r.x0(),r.x1());
                levelWall(part,level,r,false,r.x0(),r.z0(),r.z1());
                levelWall(part,level,r,false,r.x1(),r.z0(),r.z1());
            }
            own(out,part,r.id());
        }
        for(var s:level.stairs()){
            List<Face> part=new ArrayList<>();double dx=(s.x1()-s.x0())/s.steps(),dz=(s.z1()-s.z0())/s.steps(),rise=(s.y1()-s.y0())/s.steps();
            for(int i=0;i<s.steps();i++){
                double xx=s.x0()+dx*i,zz=s.z0()+dz*i,yy=s.y0()+rise*(i+1);
                double x0=Math.min(xx,xx+dx)-(Math.abs(dz)>.001?s.width()/2:0),z0=Math.min(zz,zz+dz)-(Math.abs(dx)>.001?s.width()/2:0);
                double x1=x0+(Math.abs(dx)>.001?Math.abs(dx):s.width()),z1=z0+(Math.abs(dz)>.001?Math.abs(dz):s.width());
                if(i==s.steps()-1)for(var hole:level.voids())if(Math.abs(hole.y()-s.y1())<.02&&hole.contains((x0+x1)/2,(z0+z1)/2)){
                    x0=Math.max(x0,hole.x0());x1=Math.min(x1,hole.x1());z0=Math.max(z0,hole.z0());z1=Math.min(z1,hole.z1());
                }
                if(x1>x0&&z1>z0)texturedBox(part,x0,yy-rise,z0,x1-x0,rise,z1-z0,LevelMaterials.WOOD);
            }
            double length=Math.hypot(s.x1()-s.x0(),s.z1()-s.z0()),ox=-(s.z1()-s.z0())/length*s.width()/2,oz=(s.x1()-s.x0())/length*s.width()/2;
            levelRail(part,s.x0()+ox,s.y0(),s.z0()+oz,s.x1()+ox,s.y1(),s.z1()+oz);
            levelRail(part,s.x0()-ox,s.y0(),s.z0()-oz,s.x1()-ox,s.y1(),s.z1()-oz);
            own(out,part,s.a());
        }
        for(var guard:level.guards()){
            List<Face> part=new ArrayList<>();
            levelRail(part,guard.x0(),guard.y(),guard.z0(),guard.x1(),guard.y(),guard.z1());
            int owner=map.roomAt((guard.x0()+guard.x1())/2,guard.y(),(guard.z0()+guard.z1())/2);
            own(out,part,owner<0?4:owner);
        }
        // This skin contains the original House's measured facade/porch.
        // A revised House definition must not inherit that unrelated envelope
        // merely because it uses the same gameplay site slot.
        if(map.envelope()!=null){
            for(var part:map.envelope().parts())for(var f:part.triangles())if(f.visible()){
                var a=f.a();var b=f.b();var c=f.c();
                out.add(new Face(new Point(a.p().x(),a.p().y(),a.p().z()),new Point(b.p().x(),b.p().y(),b.p().z()),new Point(c.p().x(),c.p().y(),c.p().z()),0xffffff,f.material(),a.u(),a.v(),b.u(),b.v(),c.u(),c.v(),13));
            }
        }else if(map.site()==HouseMap.Site.HOUSE&&level.id().equals("house"))houseExterior(out,level);
        else {
        // Roofs follow the actual upper footprint; pitched planes meet at a ridge.
        for(var r:level.rooms())if(!r.outside()&&r.y()>=0&&level.rooms().stream().noneMatch(up->!up.outside()&&up.y()>r.y()
                &&up.y()+up.height()>r.y()+r.height()+.05&&up.x0()<r.x1()&&up.x1()>r.x0()&&up.z0()<r.z1()&&up.z1()>r.z0())
                &&level.rooms().stream().noneMatch(parent->!parent.outside()&&parent.id()!=r.id()&&parent.y()<r.y()
                    &&parent.y()+parent.height()>=r.y()+r.height()-.05&&parent.x0()<=r.x0()&&parent.x1()>=r.x1()&&parent.z0()<=r.z0()&&parent.z1()>=r.z1())){
            double yy=r.y()+r.height(),mid=(r.x0()+r.x1())/2,peak=yy+Math.min(2,(r.x1()-r.x0())*.30);
            // Eaves end at a taller adjoining volume, never through its interior wall.
            double x0=r.x0()-(roofNeighbour(level,r,false,r.x0(),yy)?0:.28),x1=r.x1()+(roofNeighbour(level,r,false,r.x1(),yy)?0:.28);
            double z0=r.z0()-(roofNeighbour(level,r,true,r.z0(),yy)?0:.3),z1=r.z1()+(roofNeighbour(level,r,true,r.z1(),yy)?0:.3);
            List<Face> roof=new ArrayList<>();
            texturedQuad(roof,new Point(x0,yy,z0),new Point(mid,peak,z0),new Point(mid,peak,z1),new Point(x0,yy,z1),LevelMaterials.WOOD,0,0,1,0,1,3,0,3,0x9b9990);
            texturedQuad(roof,new Point(mid,peak,z0),new Point(x1,yy,z0),new Point(x1,yy,z1),new Point(mid,peak,z1),LevelMaterials.WOOD,0,0,1,0,1,3,0,3,0x797e86);
            quad(roof,new Point(r.x0(),yy,r.z0()),new Point(mid,peak,r.z0()),new Point(r.x1(),yy,r.z0()),new Point(r.x1(),yy,r.z0()),0x67645c);
            quad(roof,new Point(r.x1(),yy,r.z1()),new Point(mid,peak,r.z1()),new Point(r.x0(),yy,r.z1()),new Point(r.x0(),yy,r.z1()),0x67645c);
            own(out,roof,r.id());
        }
        }
        return List.copyOf(out);
    }
    private static boolean roofNeighbour(LevelDefinition level,LevelDefinition.Room r,boolean alongX,double plane,double y){
        return level.rooms().stream().anyMatch(n->!n.outside()&&n.id()!=r.id()&&n.y()<y+.01&&n.y()+n.height()>y+.05
            &&(alongX?((nearPlane(n.z0(),plane)||nearPlane(n.z1(),plane))&&n.x0()<r.x1()&&n.x1()>r.x0()):
                ((nearPlane(n.x0(),plane)||nearPlane(n.x1(),plane))&&n.z0()<r.z1()&&n.z1()>r.z0())));
    }
    /** Conservative CPU visibility gate, before room classification and lighting.
     * Rejects only triangles wholly outside one frustum plane. It does NOT
     * incorrectly classify hidden ghost evidence from network data.
     * Hardware depth and eventual GPU occlusion remain independent concerns. */
    // A camera pose usually tests thousands of authored faces/chunks. Reuse
    // trigonometry and projection bounds until yaw, pitch, FOV or size change.
    // No triangle reduction, altered culling plane or stale-frame selection.
    private int frustumWidth=-1,frustumHeight=-1;
    private double frustumFocal=Double.NaN,frustumHx,frustumHy;
    private void prepareFrustum(){
        updateViewBasis();
        if(frustumWidth!=renderWidth||frustumHeight!=renderHeight||frustumFocal!=focal){
            frustumWidth=renderWidth;frustumHeight=renderHeight;frustumFocal=focal;
            frustumHx=renderWidth*.5/focal;
            frustumHy=renderHeight*.5/focal;
        }
    }
    private int faceClipCode(Point p,double hx,double hy){
        double dx=p.x-x,dz=p.z-z,dy=p.y-eyeHeight;
        double xx=-dx*viewCosYaw+dz*viewSinYaw,forward=dx*viewSinYaw+dz*viewCosYaw;
        double yy=dy*viewCosPitch-forward*viewSinPitch;
        double depth=dy*viewSinPitch+forward*viewCosPitch;
        return (depth<NEAR?1:0)|(xx>depth*hx?2:0)|
            (xx< -depth*hx?4:0)|(yy>depth*hy?8:0)|(yy< -depth*hy?16:0);
    }
    private boolean faceInFrustum(Face f){
        prepareFrustum();
        double hx=frustumHx+.035,hy=frustumHy+.035;
        int common=faceClipCode(f.a,hx,hy);
        if(common==0)return true;
        common&=faceClipCode(f.b,hx,hy);
        return common==0||(common&faceClipCode(f.c,hx,hy))==0;
    }
    /**
     * C3 DIAGNOSTIC ONLY. Feed the real authored House shell, door leaves,
     * stairs, floor voids and window rails through a separate depth owner
     * reference. Do not change the production draw path or enable portal
     * rejection based on a sampled CPU result.
     */
    HousePortalDepthReference.Result auditHousePortalDepth(HouseMap map) {
        if(map.site()!=HouseMap.Site.HOUSE)
            throw new IllegalArgumentException("House-only C3 depth reference");
        var geometry=new ArrayList<Face>();
        boolean previous=shellChunkCulling;
        try {
            shellChunkCulling=false; // full authored no-portal-cull baseline
            levelArchitecture(geometry,map);
        } finally {
            shellChunkCulling=previous;
        }
        var triangles=new ArrayList<HousePortalDepthReference.Triangle>();
        for(Face face:geometry) {
            if(!faceInFrustum(face))continue;
            var polygon=clip(new Vertex(camera(face.a),face.au,face.av),
                new Vertex(camera(face.b),face.bu,face.bv),
                new Vertex(camera(face.c),face.cu,face.cv));
            for(int i=1;i+1<polygon.size();i++)
                triangles.add(new HousePortalDepthReference.Triangle(
                    depthReferenceVertex(polygon.get(0)),
                    depthReferenceVertex(polygon.get(i)),
                    depthReferenceVertex(polygon.get(i+1)),
                    face.room,face.material));
        }
        int cameraRoom=map.roomAt(x,eyeHeight-.85,z);
        return HousePortalDepthReference.audit(map,cameraRoom,
            renderWidth,renderHeight,focal,triangles);
    }
    private static HousePortalDepthReference.Vertex depthReferenceVertex(Vertex v) {
        return new HousePortalDepthReference.Vertex(
            v.p.x,v.p.y,v.p.z,v.u,v.v);
    }

    /** Coarse world-space object culling before decoding/importing large GLBs.
     * Radius is generous for rotatable meshes and near-plane crossings. */
    boolean objectInView(double centerX,double centerZ,double radius,double distance){
        if(exportFullLevel)return true;
        double dx=centerX-x,dz=centerZ-z;
        double range=Math.hypot(dx,dz);
        if(range>distance+radius)return false;
        prepareFrustum();
        double forward=dx*viewSinYaw+dz*viewCosYaw;
        double side=-dx*viewCosYaw+dz*viewSinYaw;
        double hfov=frustumHx;
        return forward+radius>=0
            &&Math.abs(side)<Math.max(0,forward)*hfov+radius*2.0;
    }

    private static final class GpuFloats {
        float[] values=new float[192];
        int count;
        final List<WorldVertexLight> lights=new ArrayList<>();
        private void position(Point point,double u,double v){
            if(count+8>values.length)values=Arrays.copyOf(values,values.length*2);
            values[count++]=(float)point.x;values[count++]=(float)point.y;
            values[count++]=(float)point.z;values[count++]=(float)u;
            values[count++]=(float)v;
        }
        void vertex(Vertex v,int tint){
            position(v.p,v.u,v.v);
            values[count++]=(float)(Math.max(.03,v.r)*((tint>>16)&255)/255.0);
            values[count++]=(float)(Math.max(.03,v.g)*((tint>>8)&255)/255.0);
            values[count++]=(float)(Math.max(.03,v.b)*(tint&255)/255.0);
        }
        void vertex(Point point,double u,double v,FixtureLighting.VertexProbe probe,int tint){
            int offset=count;
            position(point,u,v);
            probe.writeTinted(values,offset,tint);
            count+=3;
        }
        void append(float[] prepared){
            if(prepared.length==0)return;
            int needed=count+prepared.length;
            if(needed>values.length){
                int grown=values.length;
                while(grown<needed)grown=Math.max(grown*2,needed);
                values=Arrays.copyOf(values,grown);
            }
            System.arraycopy(prepared,0,values,count,prepared.length);
            count=needed;
        }
        float[] complete(){return Arrays.copyOf(values,count);}
    }
    private record WorldVertexLight(FixtureLighting.VertexProbe probe,int tint,int offset){
        void apply(float[] target){
            probe.writeTinted(target,offset,tint);
        }
        float[] applyIfChanged(float[] original,float[] target){
            return probe.copyTintedIfChanged(original,target,offset,tint);
        }
    }
    private boolean preparingWorldProbes;
    private void appendGpuVertex(GpuFloats dst,Point p,double u,double v,int material,int room,Point normal,int tint){
        if(preparingWorldProbes){
            var probe=fixtureLighting.prepareVertex(room,material,p.x,p.y,p.z,
                normal==null?0:normal.x,normal==null?0:normal.y,normal==null?0:normal.z,normal!=null);
            dst.vertex(p,u,v,probe,tint);
            // Constant ambient probes never depend on source factors. Retain
            // only live receivers, with their actual material-buffer offsets.
            if(!changedOnlyLighting()||!probe.constant())
                dst.lights.add(new WorldVertexLight(probe,tint,dst.count-8));
        }else dst.vertex(gpuLitVertex(p,u,v,material,room,normal),tint);
    }

    private static final long GPU_STABLE_CACHE_BUDGET=72L*1024*1024;
    private record StableGpuEntry(int room,int lod,long lightVersion,float[] vertices){}
    private final java.util.Set<Face> stableGpuFaces=
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private final java.util.Set<Face> shellGpuFaces=
        java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private record ShellGpuKey(int chunk,int material){}
    private record ResidentShell(int lod,long lightVersion,long id,long revision,
            float[] vertices){}
    /** A resident VBO revision describes its exact eight-float vertex payload,
     * not the number of lighting invalidation passes. Compare raw bits so
     * signed zero and even unusual float payloads never mask a real change. */
    static boolean sameResidentVertices(float[] previous,float[] candidate){
        if(previous==candidate)return true;
        if(previous.length!=candidate.length)return false;
        for(int i=0;i<previous.length;i++)
            if(Float.floatToRawIntBits(previous[i])!=Float.floatToRawIntBits(candidate[i]))
                return false;
        return true;
    }
    private final java.util.Map<ShellGpuKey,ResidentShell> residentShell=new java.util.HashMap<>();
    // A chunk can contain several materials in disjoint parts of a room.
    // Their immutable receiver bounds are cached independently: a door
    // shadow touching plaster must not retessellate distant timber merely
    // because both materials share one 256-face shell chunk.
    private final java.util.Map<ShellGpuKey,ShellChunk> residentShellMaterialBounds=new java.util.HashMap<>();
    // Same camera-independent stationary rays as retained scenery, but now
    // owned per House shell material. Door A->B->A restores only the exact
    // receiver-side rays for that material and no other portal combination.
    private final java.util.Map<ShellGpuKey,FixtureLighting.StationaryShadows>
        residentShellShadows=new java.util.HashMap<>();
    /** A lighting generation only changes when factors or occlusion actually
     * change; a camera movement does NOT. Cache each chunk/material's spatial
     * regionVersion until that generation changes, but keep the original
     * exact cell lookup on revisions to preserve door-local correctness. */
    private record ShellRegionStamp(long generation,long regionVersion){}
    private final java.util.Map<ShellGpuKey,ShellRegionStamp> shellRegionStamps=new java.util.HashMap<>();
    private FixtureLighting shellRegionLighting;
    private long shellRegionChecks,shellRegionReuses;
    public record ShellRegionStats(long spatialChecks,long generationReuses,int cachedRegions){}
    public ShellRegionStats shellRegionStats(){
        return new ShellRegionStats(shellRegionChecks,shellRegionReuses,shellRegionStamps.size());
    }
    private long cachedShellRegionVersion(ShellGpuKey key,ShellChunk bounds){
        if(shellRegionLighting!=fixtureLighting){
            // A new map has a different real light-field, even if its numeric
            // generation accidentally equals that of an old map.
            shellRegionLighting=fixtureLighting;
            shellRegionStamps.clear();
        }
        long generation=fixtureLighting.frameRevision();
        var current=shellRegionStamps.get(key);
        if(current!=null&&current.generation()==generation){
            shellRegionReuses++;
            return current.regionVersion();
        }
        shellRegionChecks++;
        long revision=fixtureLighting.regionVersion(
            bounds.minX-.09,bounds.minY-.09,bounds.minZ-.09,
            bounds.maxX+.09,bounds.maxY+.09,bounds.maxZ+.09);
        shellRegionStamps.put(key,new ShellRegionStamp(generation,revision));
        return revision;
    }
    private long shellResidentBuilds,shellResidentHits,shellResidentBytes;
    public record ShellResidentStats(long builds,long hits,long bytes,int batches){}
    public ShellResidentStats shellResidentStats(){
        return new ShellResidentStats(shellResidentBuilds,shellResidentHits,
            shellResidentBytes,residentShell.size());
    }
    private final java.util.IdentityHashMap<Face,StableGpuEntry[]> stableGpuCache=
        new java.util.IdentityHashMap<>();
    private final java.util.ArrayDeque<Face> stableGpuCacheOrder=new java.util.ArrayDeque<>();
    private HouseMap stableGpuMap;
    private String stableGpuRevision;
    private long stableGpuBytes,stableGpuHits,stableGpuBuilds,stableGpuEvictions;
    public record StableGpuCacheStats(long hits,long builds,long evictions,
            long bytes,int faces){}
    public StableGpuCacheStats stableGpuCacheStats(){
        return new StableGpuCacheStats(stableGpuHits,stableGpuBuilds,
            stableGpuEvictions,stableGpuBytes,stableGpuCache.size());
    }
    private void resetStableGpuCache(HouseMap map){
        String revision=map.level().revision()+":"+map.hidingDensity();
        if(stableGpuMap==map&&revision.equals(stableGpuRevision))return;
        releaseStableGpuCache();
        stableGpuMap=map;
        stableGpuRevision=revision;
    }
    private void releaseStableGpuCache(){
        stableGpuMap=null;stableGpuRevision=null;
        stableGpuCache.clear();
        stableGpuCacheOrder.clear();
        stableGpuBytes=0;
        residentShell.clear();
        residentShellMaterialBounds.clear();
        for(var shadows:residentShellShadows.values())shadows.release();
        residentShellShadows.clear();
        shellRegionStamps.clear();
        shellRegionLighting=null;
        shellResidentBytes=0;
    }
    /** Keep camera-space rasterization on OpenGL while retaining the stationary
     * House vertex colours across camera motion. Lighting revisions are local
     * and include occluder changes; no camera position is embedded in the VBO.
     * Limited to authored static faces, never moving/evidence faces. */
    private void appendStableGpuFace(Face face,int room,
            java.util.Map<Integer,GpuFloats> batches){
        int lod=lightingSubdivisionLimit(Math.max(0,Math.min(camera(face.a).z,
            Math.min(camera(face.b).z,camera(face.c).z))));
        double minX=Math.min(face.a.x,Math.min(face.b.x,face.c.x))-.09;
        double minY=Math.min(face.a.y,Math.min(face.b.y,face.c.y))-.09;
        double minZ=Math.min(face.a.z,Math.min(face.b.z,face.c.z))-.09;
        double maxX=Math.max(face.a.x,Math.max(face.b.x,face.c.x))+.09;
        double maxY=Math.max(face.a.y,Math.max(face.b.y,face.c.y))+.09;
        double maxZ=Math.max(face.a.z,Math.max(face.b.z,face.c.z))+.09;
        long version=fixtureLighting.regionVersion(minX,minY,minZ,maxX,maxY,maxZ);
        StableGpuEntry[] entries=stableGpuCache.get(face);
        StableGpuEntry entry=entries==null?null:entries[lod];
        if(entry!=null&&entry.room()==room&&entry.lightVersion()==version){
            stableGpuHits++;
            batches.computeIfAbsent(face.material,ignored->new GpuFloats())
                .append(entry.vertices());
            return;
        }
        // Build a fixed receiver-side light probe, not a camera-biased probe:
        // moving the camera changes only the GL transform and distance LOD.
        boolean original=preparingStableGpuFace;
        int priorLod=preparingStableGpuLod;
        preparingStableGpuFace=true;
        preparingStableGpuLod=lod;
        GpuFloats prepared=new GpuFloats();
        try {
            var temporary=new java.util.LinkedHashMap<Integer,GpuFloats>();
            appendGpuFace(face,room,0,temporary);
            GpuFloats actual=temporary.get(face.material);
            if(actual!=null)prepared=actual;
        } finally {
            preparingStableGpuFace=original;
            preparingStableGpuLod=priorLod;
        }
        float[] vertices=prepared.complete();
        batches.computeIfAbsent(face.material,ignored->new GpuFloats())
            .append(vertices);
        if(entries==null){
            entries=new StableGpuEntry[4];
            stableGpuCache.put(face,entries);
            stableGpuCacheOrder.addLast(face);
        }
        if(entry!=null)stableGpuBytes-=entry.vertices().length*Float.BYTES;
        entries[lod]=new StableGpuEntry(room,lod,version,vertices);
        stableGpuBytes+=(long)vertices.length*Float.BYTES;
        stableGpuBuilds++;
        while(stableGpuBytes>GPU_STABLE_CACHE_BUDGET*lightingSettings.cacheBudgetPercent()/100L
                &&!stableGpuCacheOrder.isEmpty()){
            Face oldest=stableGpuCacheOrder.removeFirst();
            StableGpuEntry[] expired=stableGpuCache.remove(oldest);
            if(expired==null)continue;
            for(StableGpuEntry saved:expired)if(saved!=null)
                stableGpuBytes-=(long)saved.vertices().length*Float.BYTES;
            stableGpuEvictions++;
        }
    }
    /** Conservative AABB of only this material's actual authored receivers.
     * A chunk's full bounds may include unrelated materials on both sides of
     * a door. This is only a tighter invalidation region, never a visibility
     * shortcut: actual light rays and the full vertex payload remain unchanged. */
    private ShellChunk shellMaterialBounds(ShellChunk chunk,int material){
        double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX;
        double maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
        for(int i=chunk.start;i<chunk.end;i++){
            Face face=preparedShellFaces.get(i);
            if(face.material!=material)continue;
            for(Point point:new Point[]{face.a,face.b,face.c}){
                minX=Math.min(minX,point.x);maxX=Math.max(maxX,point.x);
                minY=Math.min(minY,point.y);maxY=Math.max(maxY,point.y);
                minZ=Math.min(minZ,point.z);maxZ=Math.max(maxZ,point.z);
            }
        }
        if(!Double.isFinite(minX))throw new IllegalStateException(
            "Missing shell material "+material+" in chunk "+chunk.start);
        return new ShellChunk(chunk.room,chunk.start,chunk.end,
            minX,minY,minZ,maxX,maxY,maxZ);
    }
    /** World-space, revisioned immutable House shell VBOs.
     * Each contiguous spatial/room chunk is a separate resource, and
     * OpenGL retains its VBO across camera transforms. Supplying the cached
     * float[] is intentional: the backend can recreate a lost context or
     * recover after another scene ID without relying on stale draw-only IDs.
     * In the normal case matching resource revision skips BOTH upload and
     * the legacy full-array equality scan. Dynamic objects remain transient. */
    private void appendResidentShell(java.util.List<GpuWorldRenderer.Surface> surfaces){
        for(int chunkIndex=0;chunkIndex<preparedShellChunks.size();chunkIndex++){
            ShellChunk chunk=preparedShellChunks.get(chunkIndex);
            if(shellChunkCulling&&!shellChunkInFrustum(chunk))continue;
            // Retained geometry keeps the full close-range probe topology.
            // Walking across a distance threshold must not retessellate walls.
            int lod=chunk.room>=0&&chunk.room<12?3:0;
            int[] materials=preparedShellMaterials.get(chunkIndex);
            var stale=new java.util.HashSet<Integer>();
            var versions=new java.util.HashMap<Integer,Long>();
            for(int material:materials){
                ShellGpuKey key=new ShellGpuKey(chunkIndex,material);
                ShellChunk region=residentShellMaterialBounds.computeIfAbsent(
                    key,ignored->shellMaterialBounds(chunk,material));
                long version=cachedShellRegionVersion(key,region);
                versions.put(material,version);
                ResidentShell prev=residentShell.get(key);
                if(prev==null||prev.lod()!=lod||prev.lightVersion()!=version)
                    stale.add(material);
            }
            if(!stale.isEmpty()){
                // Only materials with changed receiver cells need fresh rays,
                // tessellation and a possible VBO revision. Unchanged batches
                // keep their exact ID, revision, vertex payload and GPU residency.
                var batches=new java.util.LinkedHashMap<Integer,GpuFloats>();
                boolean previousMode=preparingStableGpuFace;
                int previousLod=preparingStableGpuLod;
                preparingStableGpuFace=true;preparingStableGpuLod=lod;
                try{
                    for(int material:materials){
                        if(!stale.contains(material))continue;
                        ShellGpuKey key=new ShellGpuKey(chunkIndex,material);
                        ShellChunk bound=residentShellMaterialBounds.get(key);
                        var shadows=residentShellShadows.computeIfAbsent(key,
                            ignored->fixtureLighting.newStationaryShadows());
                        long visibilityRevision=fixtureLighting.regionOccluderVersion(
                            bound.minX-.09,bound.minY-.09,bound.minZ-.09,
                            bound.maxX+.09,bound.maxY+.09,bound.maxZ+.09);
                        var prior=fixtureLighting.useStationaryShadows(shadows,visibilityRevision);
                        try{
                            for(Face face:preparedShellMaterialFaces.get(chunkIndex).get(material))
                                appendGpuFace(face,chunk.room,0,batches);
                        }finally{
                            fixtureLighting.restoreStationaryShadows(prior);
                        }
                    }
                }finally{
                    preparingStableGpuFace=previousMode;
                    preparingStableGpuLod=previousLod;
                }
                for(var built:batches.entrySet()){
                    ShellGpuKey key=new ShellGpuKey(chunkIndex,built.getKey());
                    ResidentShell old=residentShell.get(key);
                    float[] vertices=built.getValue().complete();
                    long version=versions.get(built.getKey());
                    if(old!=null&&sameResidentVertices(old.vertices(),vertices)){
                        // Conservative invalidation did not change the material.
                        residentShell.put(key,new ResidentShell(lod,version,
                            old.id(),old.revision(),old.vertices()));
                        shellResidentHits++;
                        continue;
                    }
                    if(old!=null)shellResidentBytes-=(long)old.vertices().length*Float.BYTES;
                    ResidentShell replacement=new ResidentShell(lod,version,
                        old==null?GpuWorldRenderer.nextId():old.id(),
                        old==null?1:old.revision()+1,vertices);
                    residentShell.put(key,replacement);
                    shellResidentBytes+=(long)vertices.length*Float.BYTES;
                    shellResidentBuilds++;
                }
                shellResidentHits+=materials.length-stale.size();
            }else shellResidentHits+=materials.length;
            lastGpuFrustumFaces+=chunk.end-chunk.start;
            for(int material:materials){
                ResidentShell prepared=residentShell.get(new ShellGpuKey(chunkIndex,material));
                if(prepared==null)throw new IllegalStateException(
                    "Missing immutable shell GPU batch "+chunkIndex+"/"+material);
                lastGpuSubmittedTriangles+=prepared.vertices().length/24;
                surfaces.add(new GpuWorldRenderer.Surface(material,
                    prepared.vertices(),prepared.id(),prepared.revision(),
                    prepared.vertices().length/8));
            }
        }
    }
    private boolean preparingStableGpuFace;
    private int preparingStableGpuLod;
    /**
     * Every authored scene uses the same GPU path: castle, campaign, solo, LAN,
     * co-op and the network observer. The GPU receives only camera-visible
     * world faces, not forbidden ghost identities or hidden network state.
     * Existing CPU sprite and game HUD drawing uses GPU-derived depth.
     */
    /** Subdivide only nearby architecture for per-vertex light probes.
     * GPU still performs all perspective rasterization, texture interpolation
     * and depth testing. This preserves wall shadows and close flashlight
     * falloff without the old CPU per-pixel triangle scan. */
    private void appendGpuFace(Face face,int room,int depth,
            java.util.Map<Integer,GpuFloats> batches){
        if(depth<(preparingStableGpuFace?preparingStableGpuLod:
            lightingSubdivisionLimit(Math.max(0,Math.min(camera(face.a).z,Math.min(camera(face.b).z,camera(face.c).z)))))
            &&needsFixtureProbes(face,room)){
            Point ab=mid(face.a,face.b),bc=mid(face.b,face.c),ca=mid(face.c,face.a);
            Point nab=midNormal(face.na,face.nb),nbc=midNormal(face.nb,face.nc),nca=midNormal(face.nc,face.na);
            double abu=(face.au+face.bu)/2,abv=(face.av+face.bv)/2;
            double bcu=(face.bu+face.cu)/2,bcv=(face.bv+face.cv)/2;
            double cau=(face.cu+face.au)/2,cav=(face.cv+face.av)/2;
            appendGpuFace(new Face(face.a,ab,ca,face.color,face.material,
                face.au,face.av,abu,abv,cau,cav,face.room,face.na,nab,nca),room,depth+1,batches);
            appendGpuFace(new Face(ab,face.b,bc,face.color,face.material,
                abu,abv,face.bu,face.bv,bcu,bcv,face.room,nab,face.nb,nbc),room,depth+1,batches);
            appendGpuFace(new Face(ca,bc,face.c,face.color,face.material,
                cau,cav,bcu,bcv,face.cu,face.cv,face.room,nca,nbc,face.nc),room,depth+1,batches);
            appendGpuFace(new Face(ab,bc,ca,face.color,face.material,
                abu,abv,bcu,bcv,cau,cav,face.room,nab,nbc,nca),room,depth+1,batches);
            return;
        }
        var dst=batches.computeIfAbsent(face.material,key->new GpuFloats());
        appendGpuVertex(dst,face.a,face.au,face.av,face.material,room,face.na,face.color);
        appendGpuVertex(dst,face.b,face.bu,face.bv,face.material,room,face.nb,face.color);
        appendGpuVertex(dst,face.c,face.cu,face.cv,face.material,room,face.nc,face.color);
    }
    private Vertex gpuLitVertex(Point p,double u,double v,int material,int room,Point normal){
        Vertex result;
        if(preparingStableGpuFace){
            // Authored room-side occlusion already handles shared walls. Sampling
            // exactly at the fixed world receiver makes the result reusable
            // across camera movement without inheriting view-direction bias.
            var rgb=fixtureLighting.sample(room,p.x,p.y,p.z);
            var glow=fixtureLighting.emission(material,p.x,p.y,p.z);
            result=new Vertex(p,u,v,Math.max(rgb.r(),glow.r()),
                Math.max(rgb.g(),glow.g()),Math.max(rgb.b(),glow.b()));
        }else result=litVertex(p,u,v,material,room,true);
        result=normalLight(result,p,room,normal);
        // Static fixture/emissive and occlusion-approved local lights retain
        // their CPU probes. The handheld camera lamp is now evaluated for
        // every visible fragment by OpenGL, rather than baked per vertex.
        // Camera-origin light cannot illuminate walls hidden behind the
        // depth-tested foreground, and this removes per-vertex cone updates.
        return new Vertex(p,u,v,result.r,result.g,result.b);
    }
    /** Timings are CPU-side costs, not GPU execution timestamps. */
    public record FrameDiagnostics(long totalNs,long sceneBuildNs,long geometryNs,long effectsNs,
        int faces,int frustumFaces,int sceneryTotal,int sceneryVisible,
        long submittedTriangles,boolean gpu,boolean gpuReadbackFresh,
        boolean gpuReadbackAvailable,int room,int width,int height,
        FixtureLighting.FrameStats lighting,long depthRejectedFaces) {}
    private volatile FrameDiagnostics lastFrameDiagnostics;
    public FrameDiagnostics frameDiagnostics(){return lastFrameDiagnostics;}
    /** CPU stages after geometry; not GPU hardware timestamp queries. */
    public record PostEffectsDiagnostics(long charactersNs,long environmentNs,
            long sanctuaryNs,long psxNs,long graphicsNs,long hauntingNs) {
        public PostEffectsDiagnostics {
            if(charactersNs<0||environmentNs<0||sanctuaryNs<0
                    ||psxNs<0||graphicsNs<0||hauntingNs<0)
                throw new IllegalArgumentException("negative post-render timing");
        }
    }
    private volatile PostEffectsDiagnostics postEffectsDiagnostics=
        new PostEffectsDiagnostics(0,0,0,0,0,0);
    public PostEffectsDiagnostics postEffectsDiagnostics(){return postEffectsDiagnostics;}
    // Exact GPU framebuffer selected for this composited frame, not the
    // submitted or merely latest driver frame. Zero means no GL result.
    private long consumedGpuFrameId;
    public long consumedGpuFrameId(){return consumedGpuFrameId;}
    private long depthRejectedFaces;
    private int lastGpuFrustumFaces;
    private long lastGpuSubmittedTriangles;
    private boolean lastGpuReadbackFresh,lastGpuReadbackAvailable;
    private long gpuSceneId=GpuWorldRenderer.nextId();
    private long lastSubmittedGpuFrame;
    private GpuWorldRenderer.Result pinnedGpuFrame;
    /** Same scene and dimensions only: retain the last complete GPU image while
     * the next async readback is pending, never reveal an empty sky frame. */
    private GpuWorldRenderer.Result lastUsableGpuFrame;
    /** The GL readback can be one or more frames behind Swing camera input.
     * Composite character sprites against THAT readback's camera and resident
     * poses, never the new camera against a stale color/depth buffer. */
    record GpuCompositeFrame(double x,double eyeHeight,double z,double yaw,double pitch,
            java.util.Map<CastleRelations.Resident,CastleResidentAnimation.Body> residents){}
    private final java.util.LinkedHashMap<Long,GpuCompositeFrame> gpuCompositeFrames=
        new java.util.LinkedHashMap<>(){
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<Long,GpuCompositeFrame> entry){
                return size()>12;
            }
        };
    private GpuCompositeFrame presentedGpuFrame;
    static GpuCompositeFrame gpuCompositeForReadback(
            java.util.Map<Long,GpuCompositeFrame> frames,GpuWorldRenderer.Result readback,
            long sceneId,int width,int height){
        return GpuWorldRenderer.belongsTo(readback,sceneId,width,height)
            ?frames.get(readback.frameId()):null;
    }
    private Point presentedCamera(Point p,GpuCompositeFrame view){
        if(view==null)return camera(p);
        double dx=p.x-view.x(),dy=p.y-view.eyeHeight(),dz=p.z-view.z();
        double cy=Math.cos(view.yaw()),sy=Math.sin(view.yaw());
        double cp=Math.cos(view.pitch()),sp=Math.sin(view.pitch());
        double forward=dx*sy+dz*cy;
        return new Point(-dx*cy+dz*sy,dy*cp-forward*sp,dy*sp+forward*cp);
    }
    public void pinCompletedGpuFrame(GpuWorldRenderer.Result result){if(!GpuWorldRenderer.belongsTo(result,gpuSceneId,renderWidth,renderHeight))throw new IllegalArgumentException("GPU result belongs to a different preview scene");pinnedGpuFrame=result;}
    /** GPU acceptance must verify the NEW scene was rendered, not merely a
     * previous resident framebuffer with coincidentally identical dimensions. */
    public long submittedGpuFrameId(){return lastSubmittedGpuFrame;}
    /** Loader worker only. Wait until the GL context owner has processed this
     * exact scene's latest submitted frame; never block gameplay or the EDT.
     * A readback acknowledgement means its resident VBO/texture uploads have
     * actually run, not merely that Swing enqueued a surface description. */
    boolean awaitSubmittedGpuPrewarm(long timeoutNs,java.util.function.BooleanSupplier cancelled){
        GpuWorldRenderer backend=GpuWorldRenderer.active();
        return backend!=null&&backend.ready()
            &&GpuWorldRenderer.awaitPreparedFrame(backend,gpuSceneId,
                lastSubmittedGpuFrame,timeoutNs,cancelled);
    }
    private boolean drawGpuFaces(List<Face> faces,HouseMap map){
        if(photographicSoftwareRaster){consumedGpuFrameId=0;return false;}
        GpuWorldRenderer backend=GpuWorldRenderer.active();
        if(backend==null){consumedGpuFrameId=0;return false;}
        if(!backend.ready())throw new IllegalStateException(
            "OpenGL renderer stopped before the game frame");
        var batches=new java.util.LinkedHashMap<Integer,GpuFloats>();
        boolean canRetainWorld=map!=null&&!uvLamp
            &&!hasActivePortableLight();
        boolean canReuseStatic=canRetainWorld&&!map.nativeSite();
        if(canReuseStatic)resetStableGpuCache(map);
        lastGpuFrustumFaces=0;
        for(Face f:faces){
            if(canRetainWorld&&residentSceneryFaces.contains(f)||canReuseStatic&&shellGpuFaces.contains(f))continue;
            if(!faceInFrustum(f))continue;
            lastGpuFrustumFaces++;
            int room=f.room>=0?f.room:map==null?
                (((f.a.x+f.b.x+f.c.x)/3<CastleWorldBounds.MIN_X||(f.a.x+f.b.x+f.c.x)/3>CastleHubMap.WIDTH
                    ||(f.a.z+f.b.z+f.c.z)/3<0||(f.a.z+f.b.z+f.c.z)/3>CastleHubMap.HEIGHT)?13:0):
                map.roomAt((f.a.x+f.b.x+f.c.x)/3,
                    (f.a.y+f.b.y+f.c.y)/3,(f.a.z+f.b.z+f.c.z)/3);
            if(canReuseStatic&&shellGpuFaces.contains(f)){
                // The entire authored chunk is drawn once via a real resident
                // OpenGL resource below, never duplicated in transient batches.
                continue;
            }
            if(canReuseStatic&&stableGpuFaces.contains(f))
                appendStableGpuFace(f,room,batches);
            else appendGpuFace(f,room,0,batches);
        }
        var surfaces=new java.util.ArrayList<GpuWorldRenderer.Surface>(batches.size());
        lastGpuSubmittedTriangles=0;
        for(var entry:batches.entrySet()){
            float[] vertices=entry.getValue().complete();
            lastGpuSubmittedTriangles+=vertices.length/24;
            surfaces.add(new GpuWorldRenderer.Surface(entry.getKey(),vertices));
        }
        if(canReuseStatic)appendResidentShell(surfaces);
        if(canRetainWorld)for(var chunk:visibleResidentScenery)appendResidentWorldChunk(chunk,surfaces);
        if(waterCastle!=null&&castleResidentEnabled){
            for(var chunk:castleStaticChunks)appendResidentWorldChunk(chunk,surfaces);
            for(var chunk:castleActiveAssemblies)appendResidentWorldChunk(chunk,surfaces);
        }
        long submitted=GpuWorldRenderer.nextId();
        if(activeWater!=null&&!activeWater.bodies().isEmpty())waterViews.put(submitted,waterView(waterClock));
        consumedWaterView=null;
        lastSubmittedGpuFrame=submitted;
        var crew=new java.util.EnumMap<CastleRelations.Resident,CastleResidentAnimation.Body>(
            CastleRelations.Resident.class);
        if(waterCastle!=null&&castleCharactersVisible&&eyeHeight<2.0)
            for(var resident:CastleRelations.Resident.values())
                crew.put(resident,waterCastle.residents().body(resident));
        gpuCompositeFrames.put(submitted,new GpuCompositeFrame(x,eyeHeight,z,yaw,pitch,
            java.util.Map.copyOf(crew)));
        backend.submit(new GpuWorldRenderer.Frame(gpuSceneId,submitted,
            renderWidth,renderHeight,(float)focal,
            (float)psxPreset.snap,(float)psxPreset.affine,surfaces,
            true,(float)this.x,(float)eyeHeight,(float)this.z,
            (float)yaw,(float)pitch,
            lamp,(float)lampIntensity,(float)lampReach,
            (float)lampWidth,flameLamp,LevelAtmosphere.policy()));
        GpuWorldRenderer.Result available=pinnedGpuFrame==null?backend.latest():pinnedGpuFrame;pinnedGpuFrame=null;
        if(GpuWorldRenderer.belongsTo(available,gpuSceneId,renderWidth,renderHeight))
            lastUsableGpuFrame=available;
        else if(GpuWorldRenderer.belongsTo(lastUsableGpuFrame,gpuSceneId,renderWidth,renderHeight))
            available=lastUsableGpuFrame;
        lastGpuReadbackAvailable=GpuWorldRenderer.belongsTo(available,gpuSceneId,renderWidth,renderHeight);
        consumedGpuFrameId=lastGpuReadbackAvailable?available.frameId():0;
        lastGpuReadbackFresh=lastGpuReadbackAvailable&&available.frameId()==submitted;
        presentedGpuFrame=gpuCompositeForReadback(gpuCompositeFrames,available,
            gpuSceneId,renderWidth,renderHeight);
        if(lastGpuReadbackAvailable){
            consumedWaterView=waterViews.get(available.frameId());
            int[] image=available.argb();
            float[] zbuffer=available.depth();
            for(int i=0;i<pixels.length;i++){
                if((image[i]>>>24)>127){
                    pixels[i]=image[i]&0xffffff;
                    depths[i]=zbuffer[i];
                }
            }
        }
        return true;
    }

    /** Preserve authored source order and vertex/UV identity; build once
     * per map/revision, not each camera frame. Chunks own contiguous ranges. */
    private List<ShellChunk> staticShellChunks(HouseMap map){
        String revision=map.level().revision()+":"+map.hidingDensity();
        if(map==shellSourceMap&&revision.equals(shellSourceRevision))
            return preparedShellChunks;
        shellSourceMap=map;shellSourceRevision=revision;
        preparedShellFaces=buildLevelShell(map);
        var chunks=new ArrayList<ShellChunk>();
        var materialLists=new ArrayList<int[]>();
        var materialFaceGroups=new ArrayList<java.util.Map<Integer,List<Face>>>();
        var roomIds=new java.util.HashSet<Integer>();
        for(int from=0;from<preparedShellFaces.size();){
            int room=preparedShellFaces.get(from).room;
            roomIds.add(room);
            int end=Math.min(from+SHELL_CHUNK_SIZE,preparedShellFaces.size());
            // Preserve authored face ordering while preventing one chunk AABB
            // from spanning an exterior room and a distant indoor floor.
            for(int i=from+1;i<end;i++)if(preparedShellFaces.get(i).room!=room){
                end=i;break;
            }
            double minX=Double.POSITIVE_INFINITY,minY=minX,minZ=minX;
            double maxX=Double.NEGATIVE_INFINITY,maxY=maxX,maxZ=maxX;
            var materialIds=new java.util.LinkedHashSet<Integer>();
            var grouped=new java.util.LinkedHashMap<Integer,java.util.ArrayList<Face>>();
            for(int i=from;i<end;i++){
                var face=preparedShellFaces.get(i);
                materialIds.add(face.material);
                grouped.computeIfAbsent(face.material,ignored->new java.util.ArrayList<>()).add(face);
                for(Point point:new Point[]{face.a,face.b,face.c}){
                    minX=Math.min(minX,point.x);maxX=Math.max(maxX,point.x);
                    minY=Math.min(minY,point.y);maxY=Math.max(maxY,point.y);
                    minZ=Math.min(minZ,point.z);maxZ=Math.max(maxZ,point.z);
                }
            }
            chunks.add(new ShellChunk(room,from,end,minX,minY,minZ,maxX,maxY,maxZ));
            materialLists.add(materialIds.stream().mapToInt(Integer::intValue).toArray());
            var immutableGroups=new java.util.LinkedHashMap<Integer,List<Face>>();
            for(var entry:grouped.entrySet())
                immutableGroups.put(entry.getKey(),List.copyOf(entry.getValue()));
            materialFaceGroups.add(java.util.Collections.unmodifiableMap(immutableGroups));
            from=end;
        }
        shellPreparedRoomCount=roomIds.size();
        preparedShellChunks=List.copyOf(chunks);
        preparedShellMaterials=List.copyOf(materialLists);
        preparedShellMaterialFaces=List.copyOf(materialFaceGroups);
        return preparedShellChunks;
    }
    /** Convex-box rejection: only a shared outside plane for every corner
     * can reject a whole chunk. Extra margin avoids false negatives. */
    private boolean shellChunkInFrustum(ShellChunk chunk){
        prepareFrustum();
        double cy=viewCosYaw,sy=viewSinYaw,cp=viewCosPitch,sp=viewSinPitch;
        double hx=frustumHx+.055,hy=frustumHy+.055;
        int common=31;
        for(int bits=0;bits<8;bits++){
            double px=(bits&1)==0?chunk.minX:chunk.maxX;
            double py=(bits&2)==0?chunk.minY:chunk.maxY;
            double pz=(bits&4)==0?chunk.minZ:chunk.maxZ;
            double dx=px-x,dz=pz-z,dy=py-eyeHeight;
            double xx=-dx*cy+dz*sy,forward=dx*sy+dz*cy;
            double yy=dy*cp-forward*sp,depth=dy*sp+forward*cp;
            int code=(depth<NEAR-.015?1:0)|(xx>depth*hx+.015?2:0)
                    |(xx< -depth*hx-.015?4:0)
                    |(yy>depth*hy+.015?8:0)|(yy< -depth*hy-.015?16:0);
            common&=code;
            if(common==0)return true;
        }
        return false;
    }

    private void levelArchitecture(List<Face> out,HouseMap map){
        if(map.nativeSite()){
            boolean props=map.hasNativePropOverlay();
            // Resolve the overlay cache before appending native resident chunks.
            if(props)scenery(map);
            nativeArchitecture(out,map);
            if(props)appendSceneryInstances(out,map);
            return;
        }
        // Scene/source revision invalidation must precede *all* new resident
        // submissions. Previously we appended the map's services first and
        // then scenery(map) cleared auxiliaryWorld mid-frame: the first frame
        // submitted already-released VBO IDs, and the next rebuilt 13 House
        // resources even though the map/camera had not changed.
        scenery(map);
        generatorControls(out,map);
        if(map.services()!=null){
            var geometry=authoredFixtureGeometry.computeIfAbsent(map.services(),key->{
                var faces=new ArrayList<Face>();
                for(var part:map.services().parts())for(var f:part.triangles()){
                    var a=f.a();var b=f.b();var c=f.c();int room=map.roomAt((a.p().x()+b.p().x()+c.p().x())/3,(a.p().y()+b.p().y()+c.p().y())/3,(a.p().z()+b.p().z()+c.p().z())/3);
                    faces.add(new Face(new Point(a.p().x(),a.p().y(),a.p().z()),new Point(b.p().x(),b.p().y(),b.p().z()),new Point(c.p().x(),c.p().y(),c.p().z()),0xffffff,f.material(),a.u(),a.v(),b.u(),b.v(),c.u(),c.v(),room<0?13:room));
                }return List.copyOf(faces);
            });
            appendRetainedWorld(out,geometry,map.services(),map);
        }
        var enclosure=enclosureFaces.computeIfAbsent(map.level().revision(),
            key->{var owned=new ArrayList<Face>();for(var face:enclosureScenery(map.level()))owned.add(face.owned(13));return List.copyOf(owned);});
        appendRetainedWorld(out,enclosure,"enclosure",map);
        if(exportFullLevel){roadsideModels(out,map);vanModel(out,map.van(),java.util.Set.of(),map);}
        int rejected=0,skippedFaces=0,candidateFaces=0;
        boolean omitResidentShell=!exportFullLevel&&gpuAvailable()
            &&!uvLamp&&dotsPositions.isEmpty()&&!hasActivePortableLight();
        for(ShellChunk chunk:staticShellChunks(map)){
            if(!exportFullLevel&&shellChunkCulling&&!shellChunkInFrustum(chunk)){
                rejected++;skippedFaces+=chunk.end-chunk.start;continue;
            }
            candidateFaces+=chunk.end-chunk.start;
            if(omitResidentShell){
                residentOmittedFaces+=chunk.end-chunk.start;continue;
            }
            for(int i=chunk.start;i<chunk.end;i++){
                Face face=preparedShellFaces.get(i);
                if(exportFullLevel||faceInFrustum(face)){
                    out.add(face);
                    stableGpuFaces.add(face);
                    shellGpuFaces.add(face);
                }
            }
        }
        shellChunkStats=new ShellChunkStats(preparedShellChunks.size(),rejected,
            candidateFaces,skippedFaces,preparedShellFaces.size(),shellPreparedRoomCount);
        appendSceneryInstances(out,map);
        for(var s:map.level().sockets())if(LevelClosets.cupboard(s)
            &&objectInView(s.x(),s.z(),3,26)
            &&LevelClosets.available(map.level(),s.room(),map.hidingDensity())){
            var closet=authoredFixtureGeometry.computeIfAbsent(s,k->{
                var local=new ArrayList<Face>();imported(local,"level_hiding_cupboard_worn",s.x(),s.y(),s.z(),1,s.yaw());
                var owned=new ArrayList<Face>();own(owned,local,s.room());return List.copyOf(owned);
            });
            appendRetainedWorld(out,closet,s,map);
        }
        for(var p:map.level().portals()){
            if(!objectInView(p.x(),p.z(),Math.max(2,p.width()),24))continue;
            // State and collision are authoritative immediately. Only the displayed
            // door leaf eases through the swing, with no per-frame global scene reset.
            double opening=p.door()?map.doorOpenFraction(p.id()):0;
            boolean moving=p.door()&&map.doorMoving(p.id());
            int pose=moving?Math.max(0,Math.min(16,(int)Math.round(opening*16))):0;
            if(moving)opening=pose/16.0;
            double doorHeight=p.door()?MissionStructuralWall.doorLeafHeight(map.level(),p):2.28;
            Object key=moving?new DoorPoseGeometryKey(p,pose):
                new PortalGeometryKey(p,map.doorOpen(p.id()),map.windowOpen(p.id()));
            // Changes to the wall lintel can change door mesh height without
            // changing the portal position. Include that height in its cache key.
            if(doorHeight!=2.28)key=List.of(key,doorHeight);
            List<Face> geometry=authoredFixtureGeometry.get(key);
            if(geometry==null){
                List<Face> part=new ArrayList<>();
                if(p.door()){
                    double angle=p.alongX()?0:Math.PI/2;
                    double hx=p.x()+(p.alongX()?p.width()/2:0),hz=p.z()+(p.alongX()?0:p.width()/2);
                    double leaf=p.width()>1.5?p.width()/2:p.width();
                    double swing=opening*Math.PI/2;
                    imported(part,"door_1_loose",hx,p.y(),hz,leaf,doorHeight/2.1,1,angle+swing);
                    if(p.width()>1.5)imported(part,"door_1_loose",p.x()-(p.alongX()?p.width()/2:0),p.y(),p.z()-(p.alongX()?0:p.width()/2),leaf,doorHeight/2.1,1,angle+Math.PI-swing);
                    if(p.kind().equals("gate"))for(double t=-p.width()/2;t<=p.width()/2;t+=.15)
                        box(part,p.x()+(p.alongX()?t:0)-.015,p.y(),p.z()+(p.alongX()?0:t)-.015,.03,2.3,.03,0x77797a);
                }else if(p.kind().equals("window")){
                    double a=p.width()/2,dx=p.alongX()?a:0,dz=p.alongX()?0:a;
                    double angle=map.windowOpen(p.id())?.95:0,c=Math.cos(angle),sn=Math.sin(angle);
                    double x0=p.x()-dx,z0=p.z()-dz,x1=x0+(2*dx*c-2*dz*sn),z1=z0+(2*dx*sn+2*dz*c);
                    levelRailWindow(part,x0,z0,x1,z1,p.y()+1.02,p.y()+2.33);
                }
                var owned=new ArrayList<Face>();own(owned,part,p.a());geometry=List.copyOf(owned);
                // Cache the 17 quantized animation poses on CPU; only settled
                // poses become resident VBOs, preserving the GPU memory bound.
                authoredFixtureGeometry.put(key,geometry);
            }
            if(moving)out.addAll(geometry);
            else appendRetainedWorld(out,geometry,key,map);
        }
        for(var s:map.level().sockets()){
            // Native structural partitions are authored world geometry, not
            // small near-camera interactive fittings; retain them at long view.
            if(!objectInView(s.x(),s.z(),4,
                (s.type().equals(MissionStructuralWall.SOCKET_TYPE)||
                    s.type().equals(MissionArchitecturalRoom.ROOF_TYPE))?64:20))continue;
            var key=new SocketGeometryKey(s,environmentPowerOn);
            var geometry=authoredFixtureGeometry.computeIfAbsent(key,k->{
            List<Face> part=new ArrayList<>();
            if(s.type().equals(MissionStructuralWall.SOCKET_TYPE)){
                // These boxes match MissionStructuralWall.bodies() exactly,
                // including the empty lower doorway and the solid upper lintel.
                String[] shape=s.style().split(":",-1);
                if(shape.length!=4&&shape.length!=7&&shape.length!=8)
                    throw new IllegalArgumentException("Invalid native structural wall packet");
                double length=Double.parseDouble(shape[0]),thickness=Double.parseDouble(shape[1]),
                    height=Double.parseDouble(shape[2]);
                int material=Integer.parseInt(shape[3]);
                if(length<.75||length>4.0||thickness<.12||thickness>.5||
                    height<1.8||height>4.5||!MissionStructuralWall.MATERIALS.contains(material))
                    throw new IllegalArgumentException("Unsupported native structural wall geometry");
                var local=new ArrayList<Face>();
                if(shape.length==4){
                    texturedBox(local,-length/2,0,-thickness/2,length,height,thickness,material);
                }else{
                    double offset=Double.parseDouble(shape[4]),
                        width=Double.parseDouble(shape[5]),clearHeight=Double.parseDouble(shape[6]);
                    // Refuse malformed wall packets before emitting any
                    // visual-only cut or divergent body geometry.
                    new MissionStructuralWall(s.id().substring(MissionStructuralWall.NODE_PREFIX.length()),
                        s.room(),0,0,length,0,s.y(),height,thickness,material,
                        offset,width,clearHeight,
                        shape.length==8?Integer.parseInt(shape[7]):-1);
                    double leftEnd=offset-width/2,rightStart=offset+width/2;
                    texturedBox(local,-length/2,0,-thickness/2,leftEnd+length/2,
                        height,thickness,material);
                    texturedBox(local,rightStart,0,-thickness/2,length/2-rightStart,
                        height,thickness,material);
                    texturedBox(local,leftEnd,clearHeight,-thickness/2,width,
                        height-clearHeight,thickness,material);
                }
                for(Face face:local)
                    part.add(new Face(mountPoint(face.a,s),mountPoint(face.b,s),
                        mountPoint(face.c,s),face.color,face.material,
                        face.au,face.av,face.bu,face.bv,face.cu,face.cv));
            }
            if(s.type().equals(MissionArchitecturalRoom.ROOF_TYPE)){
                // Native child-room ceiling: the actual same six closed faces
                // and dimensions consumed by its game collision collider.
                String[] roof=s.style().split(":",-1);
                if(roof.length!=5)
                    throw new IllegalArgumentException("Invalid authored child-room ceiling");
                double width=Double.parseDouble(roof[0]),depth=Double.parseDouble(roof[1]),
                    thickness=Double.parseDouble(roof[2]),floor=Double.parseDouble(roof[4]);
                int material=Integer.parseInt(roof[3]);
                if(width<2||width>3.8||depth<2||depth>3.8||
                    Math.abs(thickness-MissionArchitecturalRoom.ROOF_DEPTH)>1e-8||
                    !Double.isFinite(floor)||!MissionStructuralWall.MATERIALS.contains(material))
                    throw new IllegalArgumentException("Unsupported physical child-room ceiling");
                var roofFaces=new ArrayList<Face>();
                texturedBox(roofFaces,-width/2,0,-depth/2,width,thickness,depth,material);
                for(Face f:roofFaces)
                    part.add(new Face(mountPoint(f.a,s),mountPoint(f.b,s),
                        mountPoint(f.c,s),f.color,f.material,
                        f.au,f.av,f.bu,f.bv,f.cu,f.cv));
            }
            if(s.type().equals("device")&&s.style().equals("LIGHT_SWITCH"))imported(part,"light_switch_1",s.x(),s.y(),s.z(),1,s.yaw());
            if(s.type().equals("switch"))imported(part,"light_switch_1",s.x(),s.y(),s.z(),1,-s.yaw());
            if(s.type().equals("light")&&!s.style().equals(FixtureLighting.CANDLE_GROUP_STYLE)){
                String mesh=s.style().equals("bare-bulb")?"level_light_bare_bulb_worn":s.style().equals("candle-chandelier")?"level_light_candle_chandelier_worn":s.style().contains("utility")||s.style().contains("industrial")?"level_utility_light":s.style().contains("sconce")||s.style().contains("porch")?"level_wall_sconce":"level_domestic_light";
                imported(part,mesh,s.x(),s.y(),s.z(),1,-s.yaw());
            }
            if(s.type().equals("place_label"))imported(part,s.style().startsWith("MENS")?"level_sign_mens_worn":"level_sign_womens_worn",s.x(),s.y()-.18,s.z(),.54,-s.yaw());
            if(s.type().equals("partition")){
                String[] shape=s.style().split(":");double w=Double.parseDouble(shape[0]),h=Double.parseDouble(shape[1]);List<Face> local=new ArrayList<>();
                // Two disjoint heights: no coplanar tile/plaster overlays.
                double lower=Math.min(1.25,h);texturedBox(local,-w/2,0,-.06,w,lower,.12,LevelMaterials.WALL_TILE);
                if(h>lower)texturedBox(local,-w/2,lower,-.06,w,h-lower,.12,LevelMaterials.PLASTER);
                for(Face f:local)part.add(new Face(mountPoint(f.a,s),mountPoint(f.b,s),mountPoint(f.c,s),f.color,f.material,f.au,f.av,f.bu,f.bv,f.cu,f.cv));
            }
            if(s.type().equals("breaker")){
                List<Face> local=new ArrayList<>();
                box(local,-.24,-.38,0,.48,.76,.12,0x63676a);
                box(local,-.19,-.32,.121,.38,.63,.025,0x353b40);
                for(int i=0;i<6;i++)box(local,-.12+(i%2)*.15,-.22+(i/2)*.16,.15,.075,.065,.04,environmentPowerOn?0x9fba9b:0xa87369);
                for(Face f:local)part.add(new Face(mountPoint(f.a,s),mountPoint(f.b,s),mountPoint(f.c,s),f.color,f.material,f.au,f.av,f.bu,f.bv,f.cu,f.cv));
            }
            var owned=new ArrayList<Face>();own(owned,part,s.room());return List.copyOf(owned);
            });
            appendRetainedWorld(out,geometry,key,map);
        }
    }
    private final java.util.Map<HollowCreekScene.Instance,List<Face>> nativeCache=new java.util.LinkedHashMap<>(64,.75f,true){protected boolean removeEldestEntry(java.util.Map.Entry<HollowCreekScene.Instance,List<Face>> e){return size()>96;}};
    private List<Face> nativeBed;
    private void nativeWaterBed(List<Face> out,HouseMap map){
        if(nativeBed==null){
            java.awt.image.BufferedImage image;try(var in=HollowCreekWater.class.getResourceAsStream("/org/beckenburg/sites/hollow-creek-water-bed.png")){image=javax.imageio.ImageIO.read(in);}catch(java.io.IOException e){throw new IllegalStateException(e);}
            int material=GlbProps.surfaceMaterial("Hollow Creek authored submerged shore grit",image);var faces=new ArrayList<Face>();
            for(var t:HollowCreekWater.bed().triangles()){var a=t.a();var b=t.b();var c=t.c();faces.add(new Face(new Point(a.x(),a.y(),a.z()),new Point(b.x(),b.y(),b.z()),new Point(c.x(),c.y(),c.z()),0x9caaa1,material,a.x()/2,a.z()/2,b.x()/2,b.z()/2,c.x()/2,c.z()/2,HollowCreekLevel.owner((a.x()+b.x()+c.x())/3,(a.z()+b.z()+c.z())/3)));}nativeBed=List.copyOf(faces);
        }
        appendRetainedWorld(out,nativeBed,"native-water-bed",map);
    }
    private void generatorControls(List<Face> out,HouseMap map){
        for(var socket:map.level().sockets())if(socket.type().equals("generator")){List<Face> control=new ArrayList<>();imported(control,"button_12",socket.x(),socket.y(),socket.z(),.30,socket.yaw());own(out,control,socket.room());}
    }
    private List<Face> nativeInvestigationFaces=List.of();
    private void nativeArchitecture(List<Face> out,HouseMap map){
        if(map.nativeInvestigation()!=null){
            if(nativeInvestigationFaces.isEmpty()){
                var faces=new ArrayList<Face>();
                for(var triangle:map.nativeInvestigation().model().triangles()){
                    var a=triangle.a();var b=triangle.b();var c=triangle.c();
                    int room=map.nativeOwner((a.x()+b.x()+c.x())/3,(a.y()+b.y()+c.y())/3,(a.z()+b.z()+c.z())/3);
                    faces.add(new Face(new Point(a.x(),a.y(),a.z()),new Point(b.x(),b.y(),b.z()),new Point(c.x(),c.y(),c.z()),
                        0xffffff,triangle.material(),a.u(),a.v(),b.u(),b.v(),c.u(),c.v(),room,normal(a),normal(b),normal(c)));
                }
                nativeInvestigationFaces=List.copyOf(faces);
            }
            appendRetainedWorld(out,nativeInvestigationFaces,map.nativeInvestigation(),map);
            for(var door:map.nativeInvestigation().doors()){
                var portal=door.spec().portal();
                boolean open=map.doorOpen(portal.id());
                double slide=open?door.slideTravel():0;
                double x=portal.x()+(portal.alongX()?slide:0);
                double z=portal.z()+(portal.alongX()?0:slide);
                if(!objectInView(x,z,Math.max(2,portal.width()),24))continue;
                var key=new NativeDoorGeometryKey(map.nativeInvestigation().revision(),portal.id(),open);
                var geometry=authoredFixtureGeometry.computeIfAbsent(key,k->{
                    var part=new ArrayList<Face>();
                    imported(part,door.sliding()?"native-sliding-panel":NativeInvestigationDoor.ASSET,
                        door.pose(open).model(),0,0,0,1,1,1,0);
                    var owned=new ArrayList<Face>();
                    own(owned,part,portal.a());
                    return List.copyOf(owned);
                });
                appendRetainedWorld(out,geometry,key,map);
            }
            generatorControls(out,map);
            return;
        }
        nativeWaterBed(out,map);
        generatorControls(out,map);
        for(var instance:HollowCreekScene.instances(map.level())){
            if(!objectInView(instance.x(),instance.z(),instance.radius(),100))continue;
            var retained=auxiliaryWorld.get(instance);
            List<Face> faces=instance.billboard()?null:retained!=null?retained.source():nativeCache.get(instance);
            if(faces==null){var model=HollowCreekScene.model(instance);faces=new ArrayList<>(model.triangles().size());
                for(var t:model.triangles()){var a=instance.transform(t.a(),x,z);var b=instance.transform(t.b(),x,z);var c=instance.transform(t.c(),x,z);int owner=HollowCreekLevel.owner((a.x()+b.x()+c.x())/3,(a.z()+b.z()+c.z())/3);
                    boolean boat=instance.id().equals("level_hc_native_361_0");
                    faces.add(new Face(new Point(a.x(),a.y(),a.z()),new Point(b.x(),b.y(),b.z()),new Point(c.x(),c.y(),c.z()),0xffffff,t.material(),t.a().u(),t.a().v(),t.b().u(),t.b().v(),t.c().u(),t.c().v(),owner,boat?new Point(t.a().nx(),t.a().ny(),t.a().nz()):null,boat?new Point(t.b().nx(),t.b().ny(),t.b().nz()):null,boat?new Point(t.c().nx(),t.c().ny(),t.c().nz()):null));}
                if(!instance.billboard())nativeCache.put(instance,faces);
            }
            if(!instance.billboard())appendRetainedWorld(out,faces,instance,map);
            else for(var face:faces)if(exportFullLevel||faceInFrustum(face))out.add(face);
        }
    }
    private static Point normal(GlbProps.Vertex vertex){
        return vertex.nx()==0&&vertex.ny()==0&&vertex.nz()==0?null:new Point(vertex.nx(),vertex.ny(),vertex.nz());
    }
    private record WaterView(dev.mrcalzon.water.WaterModule.Camera camera,double clock,boolean lamp,double reach,double intensity,double width,boolean flame,dev.mrcalzon.water.WaterModule module){}
    private WaterView waterView(double clock){return new WaterView(new dev.mrcalzon.water.WaterModule.Camera(x,eyeHeight,z,yaw,pitch,focal,renderWidth,renderHeight),clock,lamp,lampReach,lampIntensity,lampWidth,flameLamp,activeWater);}
    private final java.util.Map<Long,WaterView> waterViews=new java.util.LinkedHashMap<>(){protected boolean removeEldestEntry(java.util.Map.Entry<Long,WaterView> e){return size()>32;}};
    private WaterView consumedWaterView;private double waterClock;
    public dev.mrcalzon.water.WaterModule.Statistics waterStatistics;
    private dev.mrcalzon.water.WaterModule waterOverride,activeWater;
    private CastleHubMap waterCastle;
    public void setWaterPreview(dev.mrcalzon.water.WaterModule module){waterOverride=module;}
    public void clearWaterPreview(){waterOverride=null;}
    private void sceneWater(HouseMap map,boolean gpu,double clock){
        waterStatistics=null;
        var view=gpu?consumedWaterView:waterView(clock);
        if(view==null||view.module()==null||view.module().bodies().isEmpty())return;
        waterStatistics=view.module().composite(view.camera(),pixels,depths,view.clock(),(rgb,wx,wy,wz)->{
            double qx=Math.rint(wx*2)/2,qz=Math.rint(wz*2)/2;var light=fixtureLighting.sample(map==null?(waterCastle!=null&&waterCastle.outside(qx,qz)?13:0):map.nativeSite()?map.nativeOwner(qx,wy,qz):map.roomAt(qx,wy,qz),qx,wy+.03,qz);var c=view.camera();double dx=wx-c.x(),dy=wy-c.y(),dz=wz-c.z(),forward=dx*Math.sin(c.yaw())+dz*Math.cos(c.yaw()),pz=dy*Math.sin(c.pitch())+forward*Math.cos(c.pitch()),px=-dx*Math.cos(c.yaw())+dz*Math.sin(c.yaw()),py=dy*Math.cos(c.pitch())-forward*Math.sin(c.pitch());double beam=view.lamp()&&pz>NEAR?view.intensity()*Math.max(0,1-pz/view.reach())*(view.flame()?1:Math.max(0,1-Math.hypot(px,py)/pz/view.width())):0;
            int result=0;double[] energy={light.r(),light.g(),light.b()};int i=0;
            for(int shift:new int[]{16,8,0})result|=(int)Math.min(255,((rgb>>shift)&255)*(energy[i++]+beam)*environmentLight*weatherLightScale)<<shift;return LevelAtmosphere.shadeSquared(result,dx*dx+dy*dy+dz*dz);
        });
    }
    private static Point mountPoint(Point p,LevelDefinition.Socket s){
        double c=Math.cos(-s.yaw()),sn=Math.sin(-s.yaw());
        return new Point(s.x()+p.x*c-p.z*sn,s.y()+p.y,s.z()+p.x*sn+p.z*c);
    }
    private static void houseExterior(List<Face> out,LevelDefinition level){
        List<Face> skin=new ArrayList<>();
        // Individual overlapping weatherboards on the outer wall, with holes
        // cut from the same doors/windows used by collision and interaction.
        for(boolean alongX:new boolean[]{true,false})for(double plane:alongX?new double[]{10,24}:new double[]{12,24}){
            double from=alongX?12:10,to=24,offset=(plane==(alongX?10:12)?-.045:.045);
            for(double y=0;y<6-.01;y+=.18){
                double bottom=y,top=Math.min(6,y+.18),at=from;
                var cuts=level.portals().stream().filter(p->!p.kind().equals("stair")&&p.alongX()==alongX
                    &&nearPlane(alongX?p.z():p.x(),plane)&&p.y()<top&&p.y()+2.35>bottom
                    &&(!p.kind().equals("window")||p.y()+1<top)).sorted(java.util.Comparator.comparingDouble(p->alongX?p.x():p.z())).toList();
                for(var p:cuts){double mid=alongX?p.x():p.z(),lo=mid-p.width()/2,hi=mid+p.width()/2;
                    levelWallPatchPlain(skin,alongX,plane+offset,at,lo,y,top,LevelMaterials.CLADDING);at=Math.max(at,hi);}
                levelWallPatchPlain(skin,alongX,plane+offset,at,to,y,top,LevelMaterials.CLADDING);
                // Thin lap edge is visible geometry, avoiding painted fake board joints.
                double length=to-from;
                // Edges respect the aperture spans as well.
                at=from;
                for(var p:cuts){double mid=alongX?p.x():p.z();clapEdge(skin,alongX,plane+offset,at,mid-p.width()/2,y);at=mid+p.width()/2;}
                clapEdge(skin,alongX,plane+offset,at,to,y);
            }
        }
        for(double xx:new double[]{11.96,23.96})for(double zz:new double[]{9.96,23.96})
            texturedBox(skin,xx,0,zz,.09,6,.09,LevelMaterials.CLADDING);
        for(double zz:new double[]{9.92,23.99})texturedBox(skin,11.92,-.18,zz,12.16,.30,.09,LevelMaterials.STONE);
        for(double xx:new double[]{11.92,24.00})texturedBox(skin,xx,-.18,9.92,.08,.30,14.16,LevelMaterials.STONE);
        // One roof with a continuous ridge rather than one gable per room.
        double eave=6.05,peak=8.25,mid=18;
        texturedQuad(skin,new Point(11.65,eave,9.65),new Point(mid,peak,9.65),new Point(mid,peak,24.4),new Point(11.65,eave,24.4),LevelMaterials.STONE,0,0,2,0,2,5,0,5,0x555b65);
        texturedQuad(skin,new Point(mid,peak,9.65),new Point(24.35,eave,9.65),new Point(24.35,eave,24.4),new Point(mid,peak,24.4),LevelMaterials.STONE,0,0,2,0,2,5,0,5,0x6b6b6b);
        for(double zz:new double[]{9.98,24.02}){
            texturedQuad(skin,new Point(12,6,zz),new Point(18,peak,zz),new Point(24,6,zz),new Point(24,6,zz),LevelMaterials.CLADDING,0,0,1,1,2,0,2,0,0xffffff);
            texturedBox(skin,11.7,5.9,zz-.08,12.6,.15,.16,LevelMaterials.WOOD);
        }
        texturedBox(skin,13.4,6.5,13.7,.72,2.05,.72,LevelMaterials.STONE);
        texturedBox(skin,13.32,8.5,13.62,.88,.13,.88,LevelMaterials.STONE);
        // Covered porch: deck, real corner posts, beam and shallow roof.
        texturedBox(skin,18.0,-.10,24.03,6,.12,2.8,LevelMaterials.FLOOR);
        for(double xx:new double[]{18.25,23.75}){
            texturedBox(skin,xx-.08,0,26.55,.16,2.60,.16,LevelMaterials.WOOD);
            texturedBox(skin,xx-.13,0,26.50,.26,.16,.26,LevelMaterials.CLADDING);
            texturedBox(skin,xx-.13,2.44,26.50,.26,.16,.26,LevelMaterials.CLADDING);
        }
        texturedBox(skin,18.1,2.55,26.48,5.8,.18,.27,LevelMaterials.WOOD);
        texturedQuad(skin,new Point(17.9,2.70,26.95),new Point(24.1,2.70,26.95),new Point(24.1,3.15,23.98),new Point(17.9,3.15,23.98),LevelMaterials.STONE,0,0,2,0,2,1,0,1,0x7c7770);
        // Rear patio, walk, low boundary fencing, and gate opening align with navigation.
        texturedBox(skin,13.4,-.04,6.6,3.2,.06,3.3,LevelMaterials.STONE);
        texturedBox(skin,20.35,-.015,26.8,1.3,.035,3.2,LevelMaterials.STONE);
        own(out,skin,13);
    }
    private static void clapEdge(List<Face> out,boolean ax,double plane,double from,double to,double y){
        if(to<=from)return;
        texturedBox(out,ax?from:plane-.008,y,ax?plane-.008:from,ax?to-from:.016,.009,ax?.016:to-from,LevelMaterials.WOOD);
    }
    private static void levelRailWindow(List<Face> out,double x0,double z0,double x1,double z1,double y0,double y1){
        for(double t:new double[]{0,.5,1}){double xx=x0+(x1-x0)*t,zz=z0+(z1-z0)*t;box(out,xx-.018,y0,zz-.018,.036,y1-y0,.036,0x8b806a);}
        for(double y:new double[]{y0,(y0+y1)/2,y1})quad(out,new Point(x0,y-.018,z0),new Point(x1,y-.018,z1),new Point(x1,y+.018,z1),new Point(x0,y+.018,z0),0x8b806a);
    }

    private double cachedViewYaw=Double.NaN,cachedViewPitch=Double.NaN,viewCosYaw,viewSinYaw,viewCosPitch,viewSinPitch;
    private void updateViewBasis(){
        if(cachedViewYaw!=yaw||cachedViewPitch!=pitch){
            cachedViewYaw=yaw;cachedViewPitch=pitch;
            viewCosYaw=Math.cos(yaw);viewSinYaw=Math.sin(yaw);
            viewCosPitch=Math.cos(pitch);viewSinPitch=Math.sin(pitch);
        }
    }
    public double[] editorProjection(double x,double y,double z){var p=camera(new Point(x,y,z));return p.z<.065?null:new double[]{renderWidth*.5+p.x/p.z*focal,renderHeight*.5-p.y/p.z*focal};}
    private Point camera(Point p){
        updateViewBasis();
        double dx=p.x-x,dy=p.y-eyeHeight,dz=p.z-z;
        double cy=viewCosYaw,sy=viewSinYaw,xc=-dx*cy+dz*sy,zc=dx*sy+dz*cy;
        double cp=viewCosPitch,sp=viewSinPitch;
        return new Point(xc,dy*cp-zc*sp,dy*sp+zc*cp);
    }
    private static List<Vertex> clip(Vertex a,Vertex b,Vertex c){
        List<Vertex> in=List.of(a,b,c),out=new ArrayList<>(4);
        for(int i=0;i<3;i++){
            Vertex first=in.get(i),next=in.get((i+1)%3);
            boolean front=first.p.z>=NEAR,following=next.p.z>=NEAR;
            if(front)out.add(first);
            if(front!=following){
                double t=(NEAR-first.p.z)/(next.p.z-first.p.z);
                Point v=new Point(first.p.x+(next.p.x-first.p.x)*t,
                    first.p.y+(next.p.y-first.p.y)*t,NEAR);
                out.add(new Vertex(v,first.u+(next.u-first.u)*t,
                    first.v+(next.v-first.v)*t,first.r+(next.r-first.r)*t,first.g+(next.g-first.g)*t,first.b+(next.b-first.b)*t));
            }
        }
        return out;
    }
    /** Physical counter objects share room geometry and participate in the same depth buffer. */
    public record WorldMark(double x,double z,double height,HunterCounters.Kind kind) {
        public WorldMark {
            if(!Double.isFinite(x)||!Double.isFinite(z)||!Double.isFinite(height)||kind==null)
                throw new IllegalArgumentException("invalid counter mark");
        }
    }
    /** First-person network rendering with low-poly teammate models and host-managed doors. */
    private final HunterSpriteAnimation.Tracker hunterAnimation=new HunterSpriteAnimation.Tracker();
    private java.util.Set<Integer> downedHunters=java.util.Set.of();
    private java.util.Map<Integer,Double> hunterPain=java.util.Map.of();
    public void setHunterReactions(java.util.Set<Integer> downed,java.util.Map<Integer,Double> pain){
        if(downed.stream().anyMatch(i->i<0||i>=6)||pain.entrySet().stream().anyMatch(e->e.getKey()<0||e.getKey()>=6||!Double.isFinite(e.getValue())))
            throw new IllegalArgumentException("Invalid hunter reactions");
        downedHunters=java.util.Set.copyOf(downed);hunterPain=java.util.Map.copyOf(pain);
    }
    boolean hunterPainVisible(int slot,double clock){
        double hit=hunterPain.getOrDefault(slot,Double.NEGATIVE_INFINITY);
        return !downedHunters.contains(slot)&&clock>=hit&&clock-hit<HunterReactionSprites.PAIN_SECONDS;
    }

    private HouseMap hunterAnimationMap;
    HunterSpriteAnimation.Pose hunterPose(int slot){return hunterAnimation.current(slot);}
    void forgetHunter(int slot){hunterAnimation.forget(slot);}
    public record RemoteBody(double x,double y,double z,int slot,int heading,String appearance,boolean crouched) {
        public RemoteBody(double x,double y,double z,int slot,int heading,String appearance){this(x,y,z,slot,heading,appearance,false);}
        public RemoteBody(double x,double y,double z,int slot,int heading){this(x,y,z,slot,heading,"observer");}
        public RemoteBody(double x,double z,int slot,int heading){this(x,0,z,slot,heading,"observer");}
        public RemoteBody(double x,double z,int slot){this(x,z,slot,0);}
        public RemoteBody {
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||slot<0||slot>=6||heading<0||heading>=360
                    ||!CharacterVisuals.isHunter(appearance))
                throw new IllegalArgumentException("invalid remote body");
        }
    }
    /** Screen position above a visible investigator. No ghost or text type is accepted. */
    public record Nameplate(int x,int y){ }
    public Nameplate teammateNameplate(HouseMap map,RemoteBody teammate){
        if(map==null||teammate==null||downedHunters.contains(teammate.slot()))return null;
        double distance=Math.hypot(teammate.x()-x,teammate.z()-z);
        if(distance<1.35||distance>14.0)return null;
        // Closed doors and solid walls suppress labels even before the raster check.
        if(!map.clearLineOfSight(x,eyeHeight,z,teammate.x(),teammate.y()+(teammate.crouched()?.78:1.35),teammate.z()))return null;
        Point torso=camera(new Point(teammate.x(),teammate.y()+(teammate.crouched()?.78:1.35),teammate.z()));
        Point head=camera(new Point(teammate.x(),teammate.y()+(teammate.crouched()?1.2:1.95),teammate.z()));
        if(torso.z<NEAR||torso.z>14.0||head.z<NEAR)return null;
        double cx=renderWidth*.5+torso.x/torso.z*focal;
        double cy=renderHeight*.5-torso.y/torso.z*focal;
        double labelX=renderWidth*.5+head.x/head.z*focal;
        double labelY=renderHeight*.5-head.y/head.z*focal-5;
        if(!Double.isFinite(cx)||!Double.isFinite(cy)||
            !Double.isFinite(labelX)||!Double.isFinite(labelY))return null;
        int px=(int)Math.round(cx),py=(int)Math.round(cy);
        if(px<3||px>=renderWidth-3||py<3||py>=renderHeight-3||
            labelX<8||labelX>=renderWidth-8||labelY<4||labelY>=renderHeight-5)return null;
        // The teammate must occupy at least one nearby torso Z pixel. Nearby
        // foreground geometry or another sprite covering them hides the label.
        boolean depthVisible=false;
        for(int dy=-2;dy<=2&&!depthVisible;dy++)
            for(int dx=-2;dx<=2&&!depthVisible;dx++){
                double d=depths[(py+dy)*renderWidth+px+dx];
                if(d>=torso.z-.45&&d<=torso.z+.55)depthVisible=true;
            }
        return depthVisible?new Nameplate((int)Math.round(labelX),(int)Math.round(labelY)):null;
    }
    public record Apparition(double x,double y,double z,LanGhostAnimation.Phase phase,int heading,int progress,boolean orb,boolean greenTint,String appearance) {
        public Apparition(double x,double z,LanGhostAnimation.Phase phase,int heading,int progress,boolean orb,boolean greenTint,String appearance){this(x,0,z,phase,heading,progress,orb,greenTint,appearance);}
        public Apparition(double x,double z,LanGhostAnimation.Phase phase,int heading,int progress,boolean orb,boolean greenTint){
            this(x,z,phase,heading,progress,orb,greenTint,"banshee");
        }
        public Apparition(double x,double z){this(x,z,LanGhostAnimation.Phase.LURK,0,0,false,false,"banshee");}
        public Apparition(double x,double z,LanGhostAnimation.Phase phase,int heading,int progress){
            this(x,z,phase,heading,progress,false,false);
        }
        public Apparition(double x,double z,LanGhostAnimation.Phase phase,int heading,int progress,boolean orb){
            this(x,z,phase,heading,progress,orb,false);
        }
        public Apparition {
            if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||phase==null||heading<0||heading>=360
                    ||progress<0||progress>100||appearance==null
                    ||!appearance.matches("[a-z_]{3,32}"))
                throw new IllegalArgumentException("invalid apparition");
        }
    }
    private static void architecturalWall(List<Face> out,CastleHubArchitecturalPlan.Wall wall){
        if(wall.hasDoor())return;
        double half=CastleDoorSlots.MASONRY_THICKNESS*.5;
        double x=wall.horizontal()?wall.x0():wall.x0()-half;
        double z=wall.horizontal()?wall.z0()-half:wall.z0();
        double sx=wall.horizontal()?wall.x1()-wall.x0():CastleDoorSlots.MASONRY_THICKNESS;
        double sz=wall.horizontal()?CastleDoorSlots.MASONRY_THICKNESS:wall.z1()-wall.z0();
        double top=wall.top();
        // The ground wall cap and the upstairs floor used to occupy the same Y plane.
        // Keep all vertical faces (including true collision-sized masonry) but replace
        // the cap with only its uncovered portions. Moving the floor up or drawing a
        // decal would hide the symptom without fixing the overlapping triangles.
        var boxFaces=new ArrayList<Face>(12);
        texturedBox(boxFaces,x,wall.bottom(),z,sx,top-wall.bottom(),sz,wall.material());
        for(var face:boxFaces){
            boolean upward=Math.abs(face.a.y-top)<1e-8
                &&Math.abs(face.b.y-top)<1e-8&&Math.abs(face.c.y-top)<1e-8;
            if(!upward)out.add(face);
        }
        for(var patch:CastleWallCaps.exposed(x,z,x+sx,z+sz,top,CastleRooms.structuralDecks()))
            texturedQuad(out,new Point(patch.x0(),top,patch.z0()),
                new Point(patch.x1(),top,patch.z0()),new Point(patch.x1(),top,patch.z1()),
                new Point(patch.x0(),top,patch.z1()),wall.material(),
                patch.x0()-x,patch.z0()-z,patch.x1()-x,patch.z0()-z,
                patch.x1()-x,patch.z1()-z,patch.x0()-x,patch.z1()-z,0xffffff);
    }
    private static void castleDoorLeaf(List<Face> out,CastleDoorSlots.Slot slot,
                                        CastleDoorSlots.Type type,boolean open){
        if(type==CastleDoorSlots.Type.EMPTY)return;
        double half=CastleDoorSlots.MASONRY_THICKNESS*.38;
        if(type==CastleDoorSlots.Type.WOOD){
            for(var leaf:CastleTimberDoors.leaves(slot,open)){
                var local=new ArrayList<Face>();
                texturedBox(local,0,0,-.04,leaf.width(),leaf.height(),.08,MaterialAtlas.AGED_WOOD);
                for(double band:new double[]{.30,leaf.height()-.38})
                    texturedBox(local,.03,band,-.055,leaf.width()-.06,.085,.11,MaterialAtlas.IRON);
                for(double side:new double[]{-.075,.055})
                    texturedBox(local,leaf.width()-.20,leaf.height()*.48,side,.055,.18,.02,MaterialAtlas.IRON);
                for(var f:local){var av=leaf.point(f.a.x,f.a.y,f.a.z);var bv=leaf.point(f.b.x,f.b.y,f.b.z);var cv=leaf.point(f.c.x,f.c.y,f.c.z);out.add(new Face(new Point(av[0],av[1],av[2]),new Point(bv[0],bv[1],bv[2]),new Point(cv[0],cv[1],cv[2]),f.color,f.material,f.au,f.av,f.bu,f.bv,f.cu,f.cv,f.room));}
            }
            return;
        }
        // One custom iron portcullis assembly inside the 4.6m castle aperture.
        // When opened it rises intact into the gatehouse, clearing the passage.
        double base=slot.bottom()+(open?slot.clearHeight()+.08:.04);
        for(double d=.17;d<slot.width()-.08;d+=.38){
            if(slot.horizontal())box(out,slot.x0()+d,base,slot.z0()-.075,
                .085,slot.clearHeight()-.1,.15,0x383f45);
            else box(out,slot.x0()-.075,base,slot.z0()+d,
                .15,slot.clearHeight()-.1,.085,0x383f45);
        }
        for(double height:new double[]{.5,1.45,2.45}){
            if(slot.horizontal())box(out,slot.x0()+.06,base+height,slot.z0()-.105,
                slot.width()-.12,.11,.21,0x66594d);
            else box(out,slot.x0()-.105,base+height,slot.z0()+.06,
                .21,.11,slot.width()-.12,0x66594d);
        }
    }
    /** Architectural crenellations built as real masonry triangles. */
    private void castleRamparts(List<Face> out){
        double y=CastleHubArchitecturalPlan.GROUND_CEILING;
        for(int xx=2;xx<43;xx+=2){

            box(out,xx,y,33.80,1.10,.78,.32,0x8c7c6a);
            if(xx<28)box(out,xx,y,.84,1.10,.78,.32,0x8c7c6a);
        }
        for(int zz=2;zz<34;zz+=2){

            box(out,.84,y,zz,.32,.78,1.10,0x8c7c6a);
            if(zz>=4)box(out,42.84,y,zz,.32,.78,1.10,0x8c7c6a);
        }
    }
    private void castleShell(List<Face> out,CastleHubMap map){
        var walls=CastleLevelEdits.current().walls();
        for(var wall:walls){
            if(wall.hasDoor()){
                // Stone reveals span the depth between distinct inside and outside faces.
                // Solid lintels are ordinary thick wall surfaces, not fake closed arches.
                // Authoritative portal marker and its actual header drive
                // both geometry and collision: no duplicated guessed sizes.
                for(var beam:CastlePortalTrim.beams(wall,walls))
                    box(out,beam.x(),beam.y(),beam.z(),
                        beam.width(),beam.height(),beam.depth(),beam.colour());
            }else architecturalWall(out,wall);
        }
        for(var frame:CastleDoorSlots.windowFrames())
            texturedBox(out,frame.x(),frame.y(),frame.z(),frame.width(),frame.height(),frame.depth(),MaterialAtlas.AGED_WOOD);
        castleSlabs(out,map);
        // Closed stone stair mass: the riser is on each tread's SOUTH edge.
        for(var step:CastleHubArchitecturalPlan.upperStairSolids())
            texturedBox(out,step.x0(),0,step.z0(),step.x1()-step.x0(),step.top(),step.z1()-step.z0(),MaterialAtlas.STONE);
        for(double side:new double[]{16,19})for(int step=0;step<10;step++){
            double za=32-step,zb=za-1,ha=step*.34+.1,hb=(step+1)*.34+.1;
            for(double xx:new double[]{side-.05,side+.05})
                texturedQuad(out,new Point(xx,ha,za),new Point(xx,hb,zb),
                    new Point(xx,hb+1.02,zb),new Point(xx,ha+1.02,za),MaterialAtlas.AGED_WOOD,
                    0,0,1,0,1,1,0,1,0xffffff);
            texturedQuad(out,new Point(side-.05,ha+1.02,za),new Point(side-.05,hb+1.02,zb),
                new Point(side+.05,hb+1.02,zb),new Point(side+.05,ha+1.02,za),MaterialAtlas.AGED_WOOD,
                0,0,1,0,1,1,0,1,0xffffff);
        }
        for(var edge:CastleRooms.guards()){
            double w=edge.x1()-edge.x0(),d=edge.z1()-edge.z0(),y=edge.top();
            texturedBox(out,edge.x0()-.05,y,edge.z0()-.05,w+.10,.28,d+.10,MaterialAtlas.STONE);
            texturedBox(out,edge.x0()-.05,y+.96,edge.z0()-.05,w+.10,.10,d+.10,MaterialAtlas.AGED_WOOD);
            int posts=Math.max(1,(int)Math.ceil(Math.max(w,d)));
            for(int i=0;i<=posts;i++)texturedBox(out,edge.x0()+w*i/posts-.05,y+.28,
                edge.z0()+d*i/posts-.05,.10,.68,.10,MaterialAtlas.AGED_WOOD);
        }
    }
    private static void castleShelfLabel(List<Face> out,CastleWarehouse.Exhibit exhibit){
        var tile=CastleShelfLabels.tile(exhibit);var rack=CastleWarehouse.racks().get(exhibit.rack());
        double cx=(exhibit.column()-1)*.66,y=exhibit.y()-.01-CastleShelfLabels.HEIGHT;
        var left=rack.world(cx-CastleShelfLabels.WIDTH/2,.326);
        var right=rack.world(cx+CastleShelfLabels.WIDTH/2,.326);
        texturedQuad(out,new Point(left[0],y,left[1]),new Point(right[0],y,right[1]),
            new Point(right[0],y+CastleShelfLabels.HEIGHT,right[1]),new Point(left[0],y+CastleShelfLabels.HEIGHT,left[1]),tile.material(),
            tile.u0(),tile.v0(),tile.u1(),tile.v0(),tile.u1(),tile.v1(),tile.u0(),tile.v1(),0xffffff);
    }
    private static void castleSlabs(List<Face> out,CastleHubMap map){
        var cells=CastleRooms.slabCells(CastleRooms.structuralDecks());
        for(var c:cells){
            double x0=c.x0(),x1=c.x1(),z0=c.z0(),z1=c.z1(),y=c.top(),bottom=CastleRooms.slabBottom((x0+x1)/2,(z0+z1)/2,y);
            int mat=c.material();
            double mx=(x0+x1)*.5,mz=(z0+z1)*.5;
            if(y==0){
                mat=map.floorMaterial(mx,mz);
                var zone=CastleRooms.at(mx,0,mz);
                // Only the default open-air ground is flagged as courtyard;
                // editor-painted alternative surfaces keep their own material.
                if(zone!=null&&zone.outside()&&mat==MaterialAtlas.STONE
                        &&(zone.id().equals("court")||zone.id().equals("gate")))
                    mat=CastleCourtyardPaving.material();
            }
            double tile=mat>=GlbProps.TEXTURE_BASE?4:1;
            texturedQuad(out,new Point(x0,y,z0),new Point(x1,y,z0),new Point(x1,y,z1),new Point(x0,y,z1),mat,
                x0/tile,z0/tile,x1/tile,z0/tile,x1/tile,z1/tile,x0/tile,z1/tile,0xffffff);
            texturedQuad(out,new Point(x0,bottom,z1),new Point(x1,bottom,z1),new Point(x1,bottom,z0),new Point(x0,bottom,z0),MaterialAtlas.CEILING,
                x0,z1,x1,z1,x1,z0,x0,z0,0xffffff);
        }
        for(var e:CastleRooms.edges(cells))texturedQuad(out,new Point(e.x0(),e.top(),e.z0()),new Point(e.x1(),e.top(),e.z1()),
            new Point(e.x1(),e.top()==0&&!CastleCellar.openingRim((e.x0()+e.x1())/2,(e.z0()+e.z1())/2)?EXTERIOR_GROUND_Y:CastleRooms.slabBottom((e.x0()+e.x1())/2,(e.z0()+e.z1())/2,e.top()),e.z1()),new Point(e.x0(),e.top()==0&&!CastleCellar.openingRim((e.x0()+e.x1())/2,(e.z0()+e.z1())/2)?EXTERIOR_GROUND_Y:CastleRooms.slabBottom((e.x0()+e.x1())/2,(e.z0()+e.z1())/2,e.top()),e.z0()),MaterialAtlas.STONE,
            0,1,Math.hypot(e.x1()-e.x0(),e.z1()-e.z0()),1,Math.hypot(e.x1()-e.x0(),e.z1()-e.z0()),0,0,0,0xffffff);
    }
    private static void castleRoof(List<Face> out,CastleHubArchitecturalPlan.Roof roof){
        double x0=roof.west(),x1=roof.east(),z0=roof.north(),z1=roof.south(),mid=(x0+x1)*.5;
        double y=roof.eave(),peak=y+roof.rise();int mat=roof.material();
        for(int side=0;side<2;side++){
            double a=side==0?x0:mid,b=side==0?mid:x1,ya=side==0?y:peak,yb=side==0?peak:y;
            texturedQuad(out,new Point(a,ya,z0),new Point(b,yb,z0),new Point(b,yb,z1),new Point(a,ya,z1),mat,0,0,b-a,0,b-a,z1-z0,0,z1-z0,0xffffff);
            texturedQuad(out,new Point(a,ya-.18,z1),new Point(b,yb-.18,z1),new Point(b,yb-.18,z0),new Point(a,ya-.18,z0),MaterialAtlas.AGED_WOOD,0,0,b-a,0,b-a,z1-z0,0,z1-z0,0xffffff);
        }
        for(double z:new double[]{z0,z1})out.add(new Face(new Point(x0,y-.18,z),new Point(mid,peak,z),new Point(x1,y-.18,z),0xffffff,mat,0,0,1,1,2,0));
        for(double edge:new double[]{x0,x1})texturedBox(out,edge-.025,y-.18,z0,.05,.18,z1-z0,mat);
    }
    public void drawCastle(CastleHubMap map,double clock){drawCastle(map,clock,true);}
    private final boolean castleResidentEnabled=worldResidentEnabled&&!Boolean.getBoolean("beckenburg.castle.resident.disabled");
    // Exact in-game visual acceptance compares the same world depth with and
    // without resident sprites; gameplay defaults to actors visible.
    boolean castleCharactersVisible=true;
    private CastleHubMap castleGeometryMap,castleLightingMap;
    private long castleGeometryRevision=-1,castleTopologyBuilds;
    private List<Face> castleStaticGeometry=List.of();
    private List<ResidentWorldChunk> castleStaticChunks=List.of();
    private final List<ResidentWorldChunk> castleActiveAssemblies=new ArrayList<>();
    private record CastleDoorKey(String id,CastleDoorSlots.Type type,boolean open){}
    private record CastleLampKey(CastleHubDecor.Light fixture,boolean on){}
    private final java.util.Map<Object,ResidentWorldChunk> castleAssemblies=new java.util.HashMap<>();
    private static final long RESIDENT_WORLD_LIMIT=128L*1024*1024;
    private long residentWorldBytes,residentWorldBuilds,residentWorldHits;
    private long residentWorldBudgetFallbacks;
    private final java.util.Map<SceneryInstances.Instance,ResidentWorldChunk> residentScenery=new java.util.IdentityHashMap<>();
    private record AuxiliaryWorld(List<Face> source,List<ResidentWorldChunk> chunks){}
    private final java.util.Map<Object,AuxiliaryWorld> auxiliaryWorld=new java.util.HashMap<>();
    private final java.util.Map<Object,List<Face>> authoredFixtureGeometry=new java.util.HashMap<>();
    private record PortalGeometryKey(LevelDefinition.Portal portal,boolean door,boolean window){}
    /** Cache a bounded set of authored door poses, not a GLB import each frame. */
    private record DoorPoseGeometryKey(LevelDefinition.Portal portal,int step){}
    private record NativeDoorGeometryKey(String sceneRevision,int portal,boolean open){}
    private record SocketGeometryKey(LevelDefinition.Socket socket,boolean powered){}
    private final List<ResidentWorldChunk> visibleResidentScenery=new ArrayList<>();
    private final java.util.Set<Face> residentSceneryFaces=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private int residentOmittedFaces;
    private Object residentSceneOwner;
    private String residentSceneRevision;
    private void activateResidentScene(Object owner){
        // Settings are an immutable local snapshot, never host authority.
        // Recreate lighting and its dependent geometry once per APPLY, not on
        // every frame or whenever a door/light switch changes.
        var selected=LightingModule.current();
        if(selected!=lightingSettings){
            lightingSettings=selected;
            houseLightingMap=null;houseLighting=null;
            castleLightingMap=null;castleLighting=null;fixtureLighting=null;
            stableGpuMap=null;stableGpuRevision=null;
            residentSceneOwner=null;
        }
        String revision=owner instanceof HouseMap map
            ?map.level().revision()+":"+map.hidingDensity():null;
        if(residentSceneOwner==owner&&Objects.equals(residentSceneRevision,revision))return;
        if(residentSceneOwner==owner){
            // An editor or hiding-density revision must not reuse lighting
            // probes or OpenGL readbacks from the previous authored topology.
            // Ordinary door/light changes do NOT change this revision.
            houseLightingMap=null;houseLighting=null;
            stableGpuMap=null;stableGpuRevision=null;
        }
        for(var chunk:residentScenery.values())releaseWorldChunk(chunk);
        residentScenery.clear();
        for(var auxiliary:auxiliaryWorld.values())for(var chunk:auxiliary.chunks())releaseWorldChunk(chunk);
        auxiliaryWorld.clear();authoredFixtureGeometry.clear();nativeCache.clear();
        nativeInvestigationFaces=List.of();
        dynamicGeometry.clear();dynamicGeometryTriangles=0;dynamicGeometryMap=null;
        stableGpuFaces.clear();shellGpuFaces.clear();residentSceneryFaces.clear();visibleResidentScenery.clear();
        for(var chunk:castleStaticChunks)releaseWorldChunk(chunk);
        for(var chunk:castleAssemblies.values())releaseWorldChunk(chunk);
        // Native editor scene changes must release inactive CPU geometry as well
        // as GPU buffers. Keeping Castle faces while building a furnished House
        // retains both complete worlds at the small editor heap budget.
        if(castleGeometryMap!=owner){
            castleGeometryMap=null;castleGeometryRevision=-1;
            castleStaticGeometry=List.of();castleStaticChunks=List.of();
            castleAssemblies.clear();castleActiveAssemblies.clear();castleExportGeometry=List.of();castleEnvironment=null;
            castleLightingMap=null;castleLighting=null;
        }
        // Preserve a newly prepared destination; drop only the previous source.
        if(shellSourceMap!=owner){
            shellSourceMap=null;shellSourceRevision="";preparedShellFaces=List.of();preparedShellChunks=List.of();
            preparedShellMaterials=List.of();preparedShellMaterialFaces=List.of();
        }
        if(scenerySourceMap!=owner){
            scenerySourceMap=null;sceneryRevision=null;sceneryInstances=null;expandedScenery=null;
            instanceStats=NO_SCENERY_STATS;
            preparedScenery.clear();preparedSceneryTriangles=0;
        }
        if(stableGpuMap!=null&&stableGpuMap!=owner)releaseStableGpuCache();
        if(owner instanceof CastleHubMap){
            cachedVan=null;cachedVanFaces=List.of();cachedRoadSite=null;cachedRoadFaces=List.of();enclosureFaces.clear();nativeBed=null;
            houseLightingMap=null;houseLighting=null;
        }
        residentSceneOwner=owner;residentSceneRevision=revision;
        gpuSceneId=GpuWorldRenderer.nextId();pinnedGpuFrame=null;
        consumedGpuFrameId=0;
        lastUsableGpuFrame=null;presentedGpuFrame=null;gpuCompositeFrames.clear();
    }
    private void releaseWorldChunk(ResidentWorldChunk chunk){
        for(var batch:chunk.batches.values())residentWorldBytes-=(long)batch.vertices().length*Float.BYTES;
        chunk.batches.clear();chunk.lights.clear();chunk.dependencies.clear();chunk.checkedFrame=-1;
        chunk.occluderVersion=-1;chunk.lightVersion=-1;chunk.lod=-1;
        if(chunk.shadows!=null){chunk.shadows.release();chunk.shadows=null;}
    }
    private void appendRetainedWorld(List<Face> out,List<Face> source,Object key,HouseMap map){
        // Non-rendering socket passes must not replace the real geometry
        // owned by the same authored socket (for example a hiding cupboard).
        if(source.isEmpty())return;
        if(!worldResidentEnabled||map==null||exportFullLevel||!gpuAvailable()||uvLamp
            ||hasActivePortableLight()){out.addAll(source);return;}
        var previous=auxiliaryWorld.get(key);
        if(previous==null||previous.source()!=source){
            if(previous!=null){
                for(var chunk:previous.chunks())releaseWorldChunk(chunk);
                gpuSceneId=GpuWorldRenderer.nextId();pinnedGpuFrame=null;
            }
            var owned=new ArrayList<Face>(source.size());
            for(var f:source){
                int room=f.room>=0?f.room:map.roomAt((f.a.x+f.b.x+f.c.x)/3,
                    (f.a.y+f.b.y+f.c.y)/3,(f.a.z+f.b.z+f.c.z)/3);
                owned.add(f.owned(room));
            }
            previous=new AuxiliaryWorld(source,partitionWorld(owned));auxiliaryWorld.put(key,previous);
        }
        visibleResidentScenery.addAll(previous.chunks());
        if(dotsPositions.isEmpty())residentOmittedFaces+=source.size();
        else{out.addAll(source);residentSceneryFaces.addAll(source);}
    }
    private static final class ResidentWorldChunk {
        final List<Face> faces;
        final ShellChunk bounds;
        final boolean indoor;
        final java.util.Map<Integer,ResidentShell> batches=new java.util.LinkedHashMap<>();
        final java.util.Map<Integer,List<WorldVertexLight>> lights=new java.util.HashMap<>();
        final java.util.Map<Integer,FixtureLighting.ProbeDependencies> dependencies=new java.util.HashMap<>();
        long checkedFrame=-1,lightVersion=-1;
        long occluderVersion=-1;
        FixtureLighting.StationaryShadows shadows;
        int lod=-1;
        ResidentWorldChunk(List<Face> faces,ShellChunk bounds){
            this.faces=faces;this.bounds=bounds;this.indoor=faces.stream().anyMatch(f->f.room<12);
        }
    }
    public record WorldResidentStats(long topologyBuilds,long builds,long hits,long bytes,int chunks){}
    public WorldResidentStats worldResidentStats(){return new WorldResidentStats(castleTopologyBuilds,
        residentWorldBuilds,residentWorldHits,residentWorldBytes,castleStaticChunks.size()+castleAssemblies.size());}
    /** Diagnostics only: identify the actual source of resident resource IDs.
     * Never called from gameplay or the draw loop. No geometry is copied. */
    java.util.Map<Long,String> diagnosticResidentOwners(){
        var owners=new java.util.HashMap<Long,String>();
        for(var e:residentShell.entrySet())
            owners.put(e.getValue().id(),"shell "+e.getKey());
        for(var e:residentScenery.entrySet())
            for(var batch:e.getValue().batches.entrySet())
                owners.put(batch.getValue().id(),"scenery "+e.getKey().mesh+" material "+batch.getKey());
        for(var e:auxiliaryWorld.entrySet()){
            var key=e.getKey();
            // The native scene record contains the full mesh. Identify it by its bound revision.
            String owner=key instanceof NativeInvestigationScene scene?"native scene "+scene.revision():String.valueOf(key);
            for(var chunk:e.getValue().chunks())
                for(var batch:chunk.batches.entrySet())
                    owners.put(batch.getValue().id(),"aux "+owner+" material "+batch.getKey());
        }
        for(var chunk:castleStaticChunks)
            for(var batch:chunk.batches.entrySet())
                owners.put(batch.getValue().id(),"castle-static material "+batch.getKey());
        for(var entry:castleAssemblies.entrySet())
            for(var batch:entry.getValue().batches.entrySet())
                owners.put(batch.getValue().id(),"castle "+entry.getKey()+" material "+batch.getKey());
        return java.util.Map.copyOf(owners);
    }
    private static ResidentWorldChunk worldChunk(List<Face> source){
        double x0=Double.POSITIVE_INFINITY,y0=x0,z0=x0,x1=-x0,y1=-x0,z1=-x0;
        for(var face:source)for(var p:List.of(face.a,face.b,face.c)){
            x0=Math.min(x0,p.x);y0=Math.min(y0,p.y);z0=Math.min(z0,p.z);
            x1=Math.max(x1,p.x);y1=Math.max(y1,p.y);z1=Math.max(z1,p.z);
        }
        return new ResidentWorldChunk(List.copyOf(source),new ShellChunk(0,0,source.size(),x0,y0,z0,x1,y1,z1));
    }
    private static List<ResidentWorldChunk> partitionCastle(List<Face> source){
        var owned=new ArrayList<Face>(source.size());
        for(var face:source){
            double x=(face.a.x+face.b.x+face.c.x)/3,z=(face.a.z+face.b.z+face.c.z)/3;
            owned.add(face.owned(x<CastleWorldBounds.MIN_X||x>CastleHubMap.WIDTH||z<0||z>CastleHubMap.HEIGHT?13:0));
        }
        return partitionWorld(owned);
    }
    private static List<ResidentWorldChunk> partitionWorld(List<Face> source){
        record Cell(int x,int y,int z){}
        var cells=new java.util.LinkedHashMap<Cell,List<Face>>();
        for(var face:source){
            double x=(face.a.x+face.b.x+face.c.x)/3,y=(face.a.y+face.b.y+face.c.y)/3,z=(face.a.z+face.b.z+face.c.z)/3;
            var cell=new Cell((int)Math.floor(x/8),(int)Math.floor(y/4),(int)Math.floor(z/8));
            cells.computeIfAbsent(cell,k->new ArrayList<>()).add(face);
        }
        var result=new ArrayList<ResidentWorldChunk>();for(var faces:cells.values())result.add(worldChunk(faces));
        return List.copyOf(result);
    }
    /** Camera-independent lighting and explicit resource revisions. Full arrays
     * remain available for context/scene recovery; matching revisions avoid
     * both repacking and uploads. Rejection is conservative AABB frustum only. */
    private void appendResidentWorldChunk(ResidentWorldChunk chunk,List<GpuWorldRenderer.Surface> surfaces){
        if(chunk.faces.isEmpty()||!shellChunkInFrustum(chunk.bounds))return;
        var b=chunk.bounds;
        // Full near-field lighting detail is prepared once per source chunk;
        // GPU residency makes per-camera lighting tessellation unnecessary.
        boolean nativeLighting=lightingMap!=null&&lightingMap.nativeInvestigation()!=null
            &&fixtureLighting.nativeLoadNear(b.minX,b.minY,b.minZ,b.maxX,b.maxY,b.maxZ);
        int lod=nativeLighting||(lightingMap==null||!lightingMap.nativeSite())&&chunk.indoor?3:0;
        long version=chunk.lightVersion;
        long localOccluder=chunk.occluderVersion;
        // This check is O(1) for an unchanged frame. Spatial revision
        // scans are only needed when a light, door or window advances the
        // lighting generation; ordinary camera movement must not rescan
        // every 3D receiver cell in every visible resident chunk.
        long lightingRevision=fixtureLighting.frameRevision();
        if(chunk.checkedFrame!=lightingRevision){
            version=fixtureLighting.regionVersion(
                b.minX-.09,b.minY-.09,b.minZ-.09,b.maxX+.09,b.maxY+.09,b.maxZ+.09);
            localOccluder=fixtureLighting.regionOccluderVersion(
                b.minX-.09,b.minY-.09,b.minZ-.09,b.maxX+.09,b.maxY+.09,b.maxZ+.09);
            chunk.checkedFrame=lightingRevision;
        }
        boolean topology=chunk.batches.isEmpty()||chunk.lod!=lod||chunk.occluderVersion!=localOccluder;
        if(!topology&&chunk.lightVersion!=version){
            // Re-evaluate source intensities in retained receiver probes. No
            // geometry, visibility, UV or tessellation work is repeated.
            for(var material:new ArrayList<>(chunk.batches.keySet())){
                var old=chunk.batches.get(material);
                var dependencies=chunk.dependencies.get(material);
                if(lightDependenciesEnabled()&&dependencies!=null&&dependencies.matchesCurrent()){
                    residentWorldHits++;continue;
                }
                float[] vertices=changedOnlyLighting()?old.vertices():old.vertices().clone();
                var lights=chunk.lights.get(material);
                for(int i=0;i<lights.size();i++){
                    if(changedOnlyLighting())vertices=lights.get(i).applyIfChanged(old.vertices(),vertices);
                    else lights.get(i).apply(vertices);
                }
                boolean changed=vertices!=old.vertices();
                chunk.batches.put(material,new ResidentShell(lod,version,old.id(),old.revision()+(changed?1:0),vertices));
                if(dependencies!=null)dependencies.capture();
                if(changed)residentWorldBuilds++;else residentWorldHits++;
            }
            chunk.lightVersion=version;
        }else if(topology){
            var batches=new java.util.LinkedHashMap<Integer,GpuFloats>();
            boolean prior=preparingStableGpuFace;int previousLod=preparingStableGpuLod;
            preparingStableGpuFace=true;preparingStableGpuLod=lod;preparingWorldProbes=true;
            if(chunk.shadows==null)chunk.shadows=fixtureLighting.newStationaryShadows();
            var previousShadows=fixtureLighting.useStationaryShadows(chunk.shadows,localOccluder);
            try{for(var face:chunk.faces){
                int room=face.room>=0?face.room:0;
                appendGpuFace(face,room,0,batches);
            }}finally{fixtureLighting.restoreStationaryShadows(previousShadows);preparingStableGpuFace=prior;preparingStableGpuLod=previousLod;preparingWorldProbes=false;}
            long before=0,after=0;
            for(var old:chunk.batches.values())before+=(long)old.vertices().length*Float.BYTES;
            for(var built:batches.entrySet())after+=(long)built.getValue().count*Float.BYTES;
            if(residentWorldBytes-before+after>RESIDENT_WORLD_LIMIT*lightingSettings.cacheBudgetPercent()/100L){
                residentWorldBudgetFallbacks++;
                // A bounded fallback retains correct geometry and lighting.
                for(var built:batches.entrySet()){
                    float[] vertices=built.getValue().complete();
                    surfaces.add(new GpuWorldRenderer.Surface(built.getKey(),vertices));
                    lastGpuSubmittedTriangles+=vertices.length/24;
                }
                chunk.checkedFrame=-1;lastGpuFrustumFaces+=chunk.faces.size();return;
            }
            for(var built:batches.entrySet()){
                var old=chunk.batches.get(built.getKey());float[] vertices=built.getValue().complete();
                if(old!=null&&sameResidentVertices(old.vertices(),vertices)){
                    // Visibility was conservatively re-probed, but identical
                    // final vertices do not warrant a driver VBO upload.
                    chunk.batches.put(built.getKey(),new ResidentShell(lod,version,
                        old.id(),old.revision(),old.vertices()));
                    residentWorldHits++;
                }else{
                    chunk.batches.put(built.getKey(),new ResidentShell(lod,version,
                        old==null?GpuWorldRenderer.nextId():old.id(),old==null?1:old.revision()+1,vertices));
                    residentWorldBuilds++;
                }
                chunk.lights.put(built.getKey(),List.copyOf(built.getValue().lights));
                if(lightDependenciesEnabled())chunk.dependencies.put(built.getKey(),fixtureLighting.dependencies(
                    built.getValue().lights.stream().map(WorldVertexLight::probe).toList()));
            }
            chunk.lod=lod;chunk.lightVersion=version;chunk.occluderVersion=localOccluder;residentWorldBytes+=after-before;
        }else residentWorldHits+=chunk.batches.size();
        for(var batch:chunk.batches.entrySet()){
            var mesh=batch.getValue();lastGpuSubmittedTriangles+=mesh.vertices().length/24;
            surfaces.add(new GpuWorldRenderer.Surface(batch.getKey(),mesh.vertices(),mesh.id(),mesh.revision()));
        }
        lastGpuFrustumFaces+=chunk.faces.size();
    }
    private List<Face> buildCastleStatic(CastleHubMap map){
        var edits=CastleLevelEdits.current();
        List<Face> castle=new ArrayList<>();castle.addAll(castleSurroundings());
        // Authoritative room/slab surfaces cover fractional wall shoulders and thresholds.
        // The real continuous, authored stonework and second floor replace
        // per-cell fortress blocks. Doors have full-width jambs and lintels.
        castleShell(castle,map);
        castleRamparts(castle);
        for(var trim:CastleHubArchitecturalPlan.trims())if(trim.mesh().contains("tower"))
            imported(castle,trim.mesh(),trim.x(),trim.y(),trim.z(),trim.sx(),trim.sy(),trim.sz(),trim.yaw());
        for(var roof:CastleLevelEdits.current().roofs())castleRoof(castle,roof);
        // Read actual imported bounds and actual masonry faces. A switch is a
        // small surface plate, never a rescaled wall sconce or free-floating
        // prop; orient each toward its supporting authored wall.
        for(var sw:CastleHubDecor.SWITCHES)if(CastleHubDecor.switchAvailable(sw)){
            var fitted=CastleSwitchMount.fit(sw,edits.walls());
            if(fitted!=null)mountedLamp(castle,fitted,true);
        }
        for(var piece:CastleServiceFixtures.all())
            castleProp(castle,piece.mesh(),piece.x(),piece.y(),piece.z(),piece.scale(),piece.yaw());
        for(var accent:CastleArchive.ACCENTS)
            castleProp(castle,accent.mesh(),accent.x(),accent.y(),accent.z(),accent.scale(),accent.yaw());
        for(var rack:CastleWarehouse.racks())
            castleProp(castle,CastleWarehouse.SHELF,rack.x(),0,rack.z(),rack.scale(),rack.yaw());
        castleProp(castle,"tv_table_1_4",CastleWarehouse.COUNTER_X,0,CastleWarehouse.COUNTER_Z,1,0);
        for(var exhibit:CastleWarehouse.exhibits()){
            castleProp(castle,exhibit.mesh(),exhibit.x(),exhibit.y(),exhibit.z(),exhibit.scale(),exhibit.yaw());
            castleShelfLabel(castle,exhibit);
        }
        for(var resident:CastleArchive.furnishings())
                castleProp(castle,resident.mesh(),resident.x(),0,resident.z(),resident.scale(),resident.yaw());
        // Purchased source-backed fixtures occupy authored locations and match hub collision.
        for(CastleLevelEdits.Prop item:edits.props())
                castleProp(castle,item.mesh(),item.x(),item.y(),item.z(),
                    item.scale(),item.yaw());
        for(CastleHubDecor.Accent a:CastleHubDecor.placedAccents(edits))
                castleProp(castle,a.mesh(),a.x(),a.y(),a.z(),a.scale(),a.yaw());
        // Only CastleHubArchitecturalPlan owns masonry portal geometry.
        // A second hand-built entrance frame at Z=11.20 previously
        // overlapped the actual authored arch at Z=11.50.
        return List.copyOf(castle);
    }
    /**
     * Explicit opt-in, source-checkout-only prototype overlay for automated
     * Castle screenshot QA. It never writes CastleLevelEdits, the approved GLB
     * registry, collision/nav data or the game's persistent save files.
     */
    public record CastlePrototypeReviewInstance(String mesh,double x,double y,
                                                  double z,double yaw) {
        public CastlePrototypeReviewInstance {
            if(mesh==null||!mesh.startsWith("level_blockout_")
                ||mesh.startsWith("level_blockout_layout_")
                ||!mesh.matches("[a-z0-9_-]{1,90}")
                ||!Double.isFinite(x+y+z+yaw))
                throw new IllegalArgumentException("Invalid Castle review-only model");
        }
    }
    private List<Face> castlePrototypeReviewFaces=List.of();
    public void setCastlePrototypeReview(List<CastlePrototypeReviewInstance> studies)
            throws java.io.IOException {
        Objects.requireNonNull(studies);
        if(studies.size()>20)throw new IllegalArgumentException("Too many review models");
        var faces=new ArrayList<Face>();
        for(var study:studies){
            var source=DevAssetReviewCatalog.sourceModel(study.mesh());
            imported(faces,study.mesh(),source,study.x(),study.y(),study.z(),
                1,1,1,study.yaw());
        }
        // Swap only on full success; no partial or sticky asset frames.
        castlePrototypeReviewFaces=List.copyOf(faces);
    }
    public void clearCastlePrototypeReview(){castlePrototypeReviewFaces=List.of();}

    public void drawCastle(CastleHubMap map,double clock,boolean lightsOn){
        long frameBegin=System.nanoTime();
        activateResidentScene(map);
        environmentLight=1;lightingMap=null;waterCastle=map;waterClock=clock;
        activeWater=waterOverride==null?WorldWater.module(map.water()):waterOverride;
        var edits=CastleLevelEdits.current();
        if(castleLighting==null||castleLightingMap!=map||castleEditRevision!=edits.revision()){
            castleLighting=new FixtureLighting(map);castleLightingMap=map;
            castleEditRevision=edits.revision();
        }
        fixtureLighting=castleLighting;castleLighting.castleFrame(lightsOn,(int)(clock*10));
        paintSky(clock);Arrays.fill(depths,Double.POSITIVE_INFINITY);
        try(var atmosphere=LevelAtmosphere.enter(renderWidth,renderHeight,focal,Math.max(1,fogDensity)*weatherFogScale,LevelAtmosphere.fogColour(weatherFx.sky()))){
        if(castleGeometryMap!=map||castleGeometryRevision!=edits.revision()){
            for(var chunk:castleStaticChunks)releaseWorldChunk(chunk);
            for(var chunk:castleAssemblies.values())releaseWorldChunk(chunk);
            // Release the previous topology before allocating its replacement.
            // The unchanged surroundings keep their own reusable source cache.
            castleStaticGeometry=List.of();castleStaticChunks=List.of();
            castleAssemblies.clear();castleActiveAssemblies.clear();castleExportGeometry=List.of();
            castleGeometryMap=map;castleGeometryRevision=edits.revision();
            castleStaticGeometry=buildCastleStatic(map);castleStaticChunks=partitionCastle(castleStaticGeometry);
            castleAssemblies.clear();castleTopologyBuilds++;
            // A new topology generation owns fresh handles and rejects old readbacks.
            gpuSceneId=GpuWorldRenderer.nextId();pinnedGpuFrame=null;
            presentedGpuFrame=null;gpuCompositeFrames.clear();
        }
        castleActiveAssemblies.clear();
        for(var slot:CastleDoorSlots.all()){
            if(!CastleDoorSlots.available(slot))continue;
            var type=edits.doorType(slot.id());boolean open=map.doorOpen(slot.id());
            var key=new CastleDoorKey(slot.id(),type,open);
            castleActiveAssemblies.add(castleAssemblies.computeIfAbsent(key,k->{
                var faces=new ArrayList<Face>();castleDoorLeaf(faces,slot,type,open);
                return worldChunk(faces);
            }));
        }
        for(var lamp:edits.lamps()){
            boolean on=lightsOn&&map.lightOn(lamp.x(),lamp.y(),lamp.z());
            var fixture=lamp.fixture();var key=new CastleLampKey(fixture,on);
            castleActiveAssemblies.add(castleAssemblies.computeIfAbsent(key,k->{
                var faces=new ArrayList<Face>();mountedLamp(faces,fixture,on);return worldChunk(faces);
            }));
        }
        var dynamic=new ArrayList<Face>();
        beginDynamicGeometry(map);
        for(var item:map.clutter().states())if(item.holder()!=-2)
            dynamic.addAll(dynamicGeometry(new DynamicGeometryKey(false,item.id()),item,()->buildClutterGeometry(item)));
        finishDynamicGeometry();
        if(editorSelection!=null)box(dynamic,editorSelection[0]-.04,editorSelection[1]+.02,
            editorSelection[2]-.04,.08,1.4,.08,0xffcb54);
        // Never pulled into the normal world chunk cache or editor snapshots.
        // Source-only studies exist only while an explicit QA caller requests them.
        if(!castlePrototypeReviewFaces.isEmpty())dynamic.addAll(castlePrototypeReviewFaces);
        List<Face> castle;
        if(exportFullLevel||!gpuAvailable()||!castleResidentEnabled){
            castle=new ArrayList<>(castleStaticGeometry);
            for(var assembly:castleActiveAssemblies)castle.addAll(assembly.faces);
            castle.addAll(dynamic);
        }else castle=dynamic;
        if(exportFullLevel)castleExportGeometry=List.copyOf(castle);
        // A frame ID must snapshot the same NPC pose as its Castle camera.
        // The actual timer controls update; rasterization never advances time.
        if(eyeHeight<2.0&&castleCharactersVisible)
            map.residents().update(map,clock,x,z);
        long geometryReady=System.nanoTime();
        boolean gpuFrame=drawGpuFaces(castle,null);
        if(!gpuFrame)for(Face face:castle){
            double mx=(face.a.x+face.b.x+face.c.x)/3,mz=(face.a.z+face.b.z+face.c.z)/3;
            int room=mx<CastleWorldBounds.MIN_X||mx>CastleHubMap.WIDTH||mz<0||mz>CastleHubMap.HEIGHT||map.outside(mx,mz)?13:0;
            drawLitFace(face,room,0);
        }
        sceneWater(null,gpuFrame,clock);long geometryRendered=System.nanoTime();
        // GPU output is asynchronous. A current-camera NPC over a previous
        // camera's walls/depth makes the character skid during a quick look
        // left/right. Use the exact readback frame's camera AND NPC snapshot.
        // If no matching snapshot survives, do not render a false-position
        // character over stale geometry. Software mode uses the live camera.
        GpuCompositeFrame shown=gpuFrame?presentedGpuFrame:null;
        double viewX=shown==null?x:shown.x();
        double viewEye=shown==null?eyeHeight:shown.eyeHeight();
        double viewZ=shown==null?z:shown.z();
        double viewYaw=shown==null?yaw:shown.yaw();
        double viewPitch=shown==null?pitch:shown.pitch();
        boolean compatible=!gpuFrame||shown!=null;
        if(compatible){
            double playerFloor=CastleHubArchitecturalPlan.elevation(
                viewX,viewZ,viewEye-1.62);
            if(viewEye-playerFloor>=.9&&viewEye-playerFloor<=1.8)
                EntityFootShadow.draw(pixels,depths,viewX,viewZ,viewYaw,viewPitch,
                    viewX,viewZ,playerFloor-(viewEye-1.62),
                    .38,145,renderWidth,renderHeight,focal);
            if(viewEye<2.0&&castleCharactersVisible){
                for(var resident:CastleRelations.Resident.values()){
                    var body=shown==null?map.residents().body(resident)
                        :shown.residents().get(resident);
                    if(body==null)continue;
                    DirectionalSprites.drawResident(pixels,depths,
                        viewX,viewZ,viewYaw,viewPitch,resident,body,
                        GroundedSpriteFeet.relativeElevation(0,viewEye),
                        lightsOn&&map.lightOn(body.x(),1.0,body.z()),
                        renderWidth,renderHeight,focal);
                }
            }
        }
        long charactersDone=System.nanoTime();
        renderWeatherMeshes();
        long environmentDone=System.nanoTime();
        safeAreaPixels=SafeAreaHaze.draw(pixels,depths,renderWidth,renderHeight,focal,x,eyeHeight,z,yaw,pitch,clock,
            List.of(SafeAreaBarrier.castle()),sanctuaryRays);
        finishWorldAtmosphere();
        long sanctuaryDone=System.nanoTime();
        long psxStart=System.nanoTime();
        PsxPipeline.finishFrame(pixels,renderWidth,renderHeight,psxPreset);
        long psxDone=System.nanoTime();
        applyGraphicsEffects(clock);
        long effectsDone=System.nanoTime();
        long finished=effectsDone;
        // Castle and investigation captures must report the same CPU stages.
        // No ghost overlay is painted here; never leak a prior House timing.
        postEffectsDiagnostics=new PostEffectsDiagnostics(
            charactersDone-geometryRendered,
            environmentDone-charactersDone,
            sanctuaryDone-environmentDone,
            psxDone-psxStart,
            effectsDone-psxDone,
            0);
        int count=castleStaticGeometry.size()+dynamic.size();
        for(var assembly:castleActiveAssemblies)count+=assembly.faces.size();
        lastFrameDiagnostics=new FrameDiagnostics(finished-frameBegin,geometryReady-frameBegin,
            geometryRendered-geometryReady,finished-geometryRendered,count,lastGpuFrustumFaces,0,0,
            lastGpuSubmittedTriangles,gpuFrame,lastGpuReadbackFresh,lastGpuReadbackAvailable,0,
            renderWidth,renderHeight,fixtureLighting.frameStats(),0);
        recordLightingFrame(finished-frameBegin,geometryReady-frameBegin,
            geometryRendered-geometryReady,psxDone-psxStart,effectsDone-psxDone,
            lastGpuSubmittedTriangles,gpuFrame);
        }
    }
    /** World-space head position for the resident actually being looked at.
     * Screen labels depend on visible sprite depth, not on workstation targeting.
     */
    public Nameplate castleResidentNameplate(CastleRelations.Resident resident){
        if(resident==null||eyeHeight>2.0)return null;
        var shown=lastGpuReadbackAvailable?presentedGpuFrame:null;
        var body=shown!=null?shown.residents().get(resident)
            :waterCastle==null?new CastleResidentAnimation.Body(resident.x,resident.z,0,HunterSpriteAnimation.Pose.IDLE)
            :waterCastle.residents().body(resident);
        if(body==null)return null;
        double height=body.pose()==HunterSpriteAnimation.Pose.CROUCH?HunterPosture.CROUCH_HEIGHT/HunterPosture.STANDING_HEIGHT:1;
        double viewX=shown==null?x:shown.x(),viewZ=shown==null?z:shown.z();
        double distance=Math.hypot(body.x()-viewX,body.z()-viewZ);
        if(distance<.55||distance>3.2)return null;
        Point torso=presentedCamera(new Point(body.x(),1.25*height,body.z()),shown);
        Point head=presentedCamera(new Point(body.x(),2.02*height,body.z()),shown);
        if(torso.z<NEAR||head.z<NEAR)return null;
        int px=(int)Math.round(renderWidth*.5+torso.x/torso.z*focal);
        int py=(int)Math.round(renderHeight*.5-torso.y/torso.z*focal);
        int lx=(int)Math.round(renderWidth*.5+head.x/head.z*focal);
        int ly=(int)Math.round(renderHeight*.5-head.y/head.z*focal-5);
        if(px<3||px>=renderWidth-3||py<3||py>=renderHeight-3
            ||lx<8||lx>=renderWidth-8||ly<4||ly>=renderHeight-5)return null;
        boolean visible=false;
        for(int dy=-2;dy<=2&&!visible;dy++)
            for(int dx=-2;dx<=2&&!visible;dx++){
                double d=depths[(py+dy)*renderWidth+px+dx];
                if(d>=torso.z-.45&&d<=torso.z+.55)visible=true;
            }
        return visible?new Nameplate(lx,ly):null;
    }
    /** Keep the legacy room-mode signature for old render regression tests. */
    public void drawNetwork(HouseMap map,List<RemoteBody> others,int visibleGhostRoom,double clock){
        render(map,visibleGhostRoom,visibleGhostRoom>=0,-1,-1,clock,others);
    }
    /** Render a 3D LAN apparition at its actual server-disclosed pose, never a guessed room center. */
    public void drawNetwork(HouseMap map,List<RemoteBody> others,Apparition apparition,double clock){
        soloPlacedSalt=null;
        render(map,-1,apparition!=null,-1,-1,clock,others,apparition);
    }
    public void drawNetwork(HouseMap map,List<RemoteBody> others,Apparition apparition,double clock,
            List<WorldMark> markers){
        soloPlacedSalt=null;
        render(map,-1,apparition!=null,-1,-1,clock,others,apparition,markers);
    }
    public void draw(HouseMap map,InvestigationSession session,double clock){
        draw(map,session,clock,List.of());
    }
    public void draw(HouseMap map,InvestigationSession session,double clock,
            List<RemoteBody> allies){
        double feet=Double.isFinite(playerFeetElevation)?playerFeetElevation:eyeHeight-HunterPosture.eye(session.crouched());
        drawInvestigation(map,session,clock,allies,false,map.roomAt(x,feet,z));
    }
    void drawInvestigation(HouseMap map,InvestigationSession session,double clock,List<RemoteBody> allies,
            boolean camera,int viewerRoom){
        Objects.requireNonNull(allies);
        int room=session.ghostRoom();
        boolean visible=session.figureAllowed(room,viewerRoom,camera,allies);
        GhostIdentity.Type type=session.ghostVisualType();
        boolean twins=type.baseType()==GhostIdentity.Type.TWINS;
        boolean signatureReveal=session.ghostSignatureVisible();
        Apparition figure=visible?new Apparition(
                map.centerX(room),map.groundHeight(map.centerX(room),map.centerZ(room),room),map.centerZ(room),
                signatureReveal?LanGhostAnimation.Phase.SIGNATURE:LanGhostAnimation.Phase.LURK,
                0,0,false,signatureReveal&&type.ancient(),
                twins?(type.ancient()?"ancient_twins_a":"twins_a"):CharacterVisuals.ghost(type)):null;
        setAdditionalGhostBodies(List.of());
        if(session.ghostManifesting()&&twins){
            var primary=new LanGhostSpatial.Pose(room,map.centerX(room),
                map.groundHeight(map.centerX(room),map.centerZ(room),room),map.centerZ(room),0);
            var secondary=TwinGhostPair.position(map,primary,(int)Math.floor(clock*10)).get(1).pose();
            if(session.figureAllowed(secondary.room(),viewerRoom,camera,allies))
                setAdditionalGhostBodies(List.of(new Apparition(
                secondary.x(),secondary.y(),secondary.z(),
                signatureReveal?LanGhostAnimation.Phase.SIGNATURE:LanGhostAnimation.Phase.LURK,
                secondary.heading(),0,false,signatureReveal&&type.ancient(),
                type.ancient()?"ancient_twins_b":"twins_b")));
        }
        // Solo shares the same event visualization contract as the LAN client.
        soloPlacedSalt=session.placedSalt();
        setHauntings(session.hauntings());
        uvLamp=session.uvPowered();uvTier=EquipmentTiers.Tier.I;uvTick=session.ticks();
        uvMarks=session.uvVisible(x,Double.isFinite(playerFeetElevation)?playerFeetElevation:
            eyeHeight-HunterPosture.eye(session.crouched()),z,yaw);
        render(map,room,visible,
            session.wardPrepared()?session.anchorRoom():-1,-1,clock,allies,figure,session.counterMarks());
    }
    /** Training spectator compatibility with original fixed dummy viewport. */
    public void drawPractice(HouseMap map,int visibleHunterRoom,double clock){
        render(map,-1,false,-1,visibleHunterRoom,clock,List.of());
    }
    /** Real embodied AI Hunter is a depth-occluded directional character,
     * never the old immobile practice dummy. Only sensed bodies are supplied.
     */
    public void drawPractice(HouseMap map,List<RemoteBody> visibleHunters,double clock){
        render(map,-1,false,-1,-1,clock,visibleHunters);
    }
    /** Counter projectiles use the same world depth-buffer as human-gameplay gear. */
    public void drawPractice(HouseMap map,List<RemoteBody> visibleHunters,
            List<WorldMark> counters,double clock){
        render(map,-1,false,-1,-1,clock,visibleHunters,null,counters);
    }
    private void render(HouseMap map,int ghostRoom,boolean visibleGhost,int wardRoom,int hunterRoom,double clock,List<RemoteBody> others){
        render(map,ghostRoom,visibleGhost,wardRoom,hunterRoom,clock,others,null);
    }
    private void render(HouseMap map,int ghostRoom,boolean visibleGhost,int wardRoom,int hunterRoom,double clock,List<RemoteBody> others,Apparition apparition){
        render(map,ghostRoom,visibleGhost,wardRoom,hunterRoom,clock,others,apparition,List.of());
    }
    private boolean spiritualWarVanSanctuary,spiritualWarSanctuaryConfigured;
    public void setSpiritualWarVanSanctuary(boolean active) {
        spiritualWarSanctuaryConfigured=true;spiritualWarVanSanctuary=active;
    }
    /** Consume the authoritative arena clock, never a local countdown guess. */
    public void syncSpiritualWarSanctuary(SpiritualWar.Match match) {
        setSpiritualWarVanSanctuary(java.util.Objects.requireNonNull(match).vanProtected()
            && match.result() == SpiritualWar.Result.ACTIVE);
    }
    public boolean spiritualWarVanSanctuaryVisible(){return spiritualWarVanSanctuary;}
    private final SafeAreaHaze.RayCache sanctuaryRays=new SafeAreaHaze.RayCache();
    private int safeAreaPixels;
    int safeAreaPixels(){return safeAreaPixels;}
    private void renderSafeAreas(HouseMap map,List<WorldMark> markers,double clock){
        var areas=new java.util.LinkedHashSet<SafeAreaBarrier.Volume>();
        if(!spiritualWarSanctuaryConfigured||spiritualWarVanSanctuary)areas.add(SafeAreaBarrier.van(map.van()));
        areas.addAll(map.temporarySafeAreas());areas.addAll(SafeAreaBarrier.visibleWards(map,markers));
        safeAreaPixels=SafeAreaHaze.draw(pixels,depths,renderWidth,renderHeight,focal,x,eyeHeight,z,yaw,pitch,clock,List.copyOf(areas),sanctuaryRays);
        safeAreaPixels+=SafeAreaHaze.drawHiding(pixels,depths,renderWidth,renderHeight,focal,x,eyeHeight,z,yaw,pitch,clock,map);
    }
    private void render(HouseMap map,int ghostRoom,boolean visibleGhost,int wardRoom,int hunterRoom,
            double clock,List<RemoteBody> others,Apparition apparition,List<WorldMark> markers){
        long frameBegin=System.nanoTime();
        depthRejectedFaces=0;
        activateResidentScene(map);
        waterCastle=null;activeWater=waterOverride==null?WorldWater.module(map.level().water()):waterOverride;
        paintSky(map,clock);
        try(var atmosphere=LevelAtmosphere.enter(renderWidth,renderHeight,focal,Math.max(1,fogDensity)*weatherFogScale,LevelAtmosphere.fogColour(weatherFx.sky()))){
        Arrays.fill(depths,Double.POSITIVE_INFINITY);
        if(houseLightingMap!=map){houseLightingMap=map;houseLighting=new FixtureLighting(map);}
        lightingMap=map;fixtureLighting=houseLighting;fixtureLighting.frame(roomLights,roomLightTick);
        long geometryStart=System.nanoTime();
        List<Face> geometry=scene(map,ghostRoom,visibleGhost,wardRoom,hunterRoom,
            clock,others,apparition,markers);
        appendDotsProjection(geometry);
        appendUvResidue(geometry,map);
        long geometryReady=System.nanoTime();
        int visibleFaces=0;waterClock=clock;
        boolean gpuFrame=drawGpuFaces(geometry,map);
        if(gpuFrame){
            // Count actual frustum-submitted geometry, not every built face.
            visibleFaces=lastGpuFrustumFaces;
        }else{
            for(Face face:geometry){
                if(!faceInFrustum(face))continue;
                visibleFaces++;
                int room=face.room>=0?face.room:map.roomAt((face.a.x+face.b.x+face.c.x)/3,(face.a.y+face.b.y+face.c.y)/3,(face.a.z+face.b.z+face.c.z)/3);
                drawLitFace(face,room,0);
            }
        }
        sceneWater(map,gpuFrame,clock);
        long geometryRendered=System.nanoTime();
        if(geometryRendered-geometryStart>200_000_000L)
            BeckenburgDeveloperTrace.renderSlow(
                geometry.size()+residentOmittedFaces,visibleFaces,renderWidth,renderHeight,
                geometryReady-geometryStart,geometryRendered-geometryReady);
        renderCharacterSprites(map,ghostRoom,visibleGhost,hunterRoom,clock,others,apparition);
        long charactersDone=System.nanoTime();
        renderWeatherMeshes();
        long environmentDone=System.nanoTime();
        renderSafeAreas(map,markers,clock);
        finishWorldAtmosphere();
        long sanctuaryDone=System.nanoTime();
        long psxStart=System.nanoTime();
        PsxPipeline.finishFrame(pixels,renderWidth,renderHeight,psxPreset);
        long psxDone=System.nanoTime();
        applyGraphicsEffects(clock);
        long effectsDone=System.nanoTime();
        int localRoom=map.roomAt(x,eyeHeight-.85,z);
        GhostHauntingFolio.paint(pixels,renderWidth,renderHeight,hauntings,
            localRoom,(int)Math.floor(clock*10));
        long finished=System.nanoTime();
        postEffectsDiagnostics=new PostEffectsDiagnostics(
            charactersDone-geometryRendered,
            environmentDone-charactersDone,
            sanctuaryDone-environmentDone,
            psxDone-psxStart,
            effectsDone-psxDone,
            finished-effectsDone);
        lastFrameDiagnostics=new FrameDiagnostics(finished-frameBegin,
            geometryReady-geometryStart,geometryRendered-geometryReady,
            finished-geometryRendered,geometry.size()+residentOmittedFaces,visibleFaces,
            instanceStats.instances(),instanceStats.visible(),
            gpuFrame?lastGpuSubmittedTriangles:visibleFaces,
            gpuFrame,gpuFrame&&lastGpuReadbackFresh,
            gpuFrame&&lastGpuReadbackAvailable,
            localRoom,renderWidth,renderHeight,fixtureLighting.frameStats(),
            depthRejectedFaces);
        recordLightingFrame(finished-frameBegin,geometryReady-geometryStart,
            geometryRendered-geometryReady,psxDone-psxStart,effectsDone-psxDone,
            gpuFrame?lastGpuSubmittedTriangles:visibleFaces,gpuFrame);
        }
    }
    /** Screen-distance lighting tessellation budget: 64 children at most,
     * rather than 256 for every large surface regardless of viewing distance.
     * Real geometry, collision and shadow occlusion are never discarded. */
    static int lightingSubdivisionLimit(double nearDepth){
        if(!Double.isFinite(nearDepth)||nearDepth>17)return 0;
        if(nearDepth>9)return 1;
        if(nearDepth>3)return 2;
        return 3;
    }
    private boolean needsFixtureProbes(Face face,int room){
        if(Math.max(edge2(face.a,face.b),Math.max(edge2(face.b,face.c),edge2(face.c,face.a)))<=2.6)
            return false;
        if(lightingMap==null||!lightingMap.nativeSite())return room>=0&&room<HouseMap.INDOOR_ROOMS;
        if(lightingMap.nativeInvestigation()==null)return false;
        // Use the same subdivisions in a blackout. Only the light changes.
        // Limit probes to surfaces inside a real lamp's reach.
        var a=face.a;var b=face.b;var c=face.c;
        return fixtureLighting.nativeLoadNear(
            Math.min(a.x,Math.min(b.x,c.x)),Math.min(a.y,Math.min(b.y,c.y)),Math.min(a.z,Math.min(b.z,c.z)),
            Math.max(a.x,Math.max(b.x,c.x)),Math.max(a.y,Math.max(b.y,c.y)),Math.max(a.z,Math.max(b.z,c.z)));
    }
    private static Point mid(Point a,Point b){return new Point((a.x+b.x)/2,(a.y+b.y)/2,(a.z+b.z)/2);}
    private static Point midNormal(Point a,Point b){
        if(a==null||b==null)return null;
        double x=a.x+b.x,y=a.y+b.y,z=a.z+b.z,length=Math.sqrt(x*x+y*y+z*z);
        return length<1e-8?a:new Point(x/length,y/length,z/length);
    }
    private static double edge2(Point a,Point b){return (a.x-b.x)*(a.x-b.x)+(a.y-b.y)*(a.y-b.y)+(a.z-b.z)*(a.z-b.z);}
    /**
     * CPU fallback only: exact conservative screen-bounds rejection against
     * ALREADY DRAWN depth. If even the triangle's NEAREST point is behind
     * every pixel in its snapped raster bounding box, none of its pixels
     * could win the depth test. No occlusion guess, no portal assumptions,
     * no GPU stale readback, no visual or evidence state leak.
     *
     * Bound the query to small projected triangles: scanning a whole wall
     * would be slower than simply drawing it. Near-plane crossings are
     * deliberately left to the existing clipper.
     */
    private boolean depthEarlyReject=true;
    /** A reference route for visual parity and performance regression tests. */
    void setDepthEarlyReject(boolean enabled){depthEarlyReject=enabled;}
    private boolean fullyDepthOccluded(Point a,Point b,Point c){
        // GPU frames may be asynchronous: never compare current geometry to
        // the previous completed GPU color/depth readback.
        if(!depthEarlyReject||gpuAvailable())return false;
        double near=Math.min(a.z,Math.min(b.z,c.z));
        if(near<=NEAR || !Double.isFinite(near))return false;
        double ax=PsxPipeline.snap(renderWidth*.5+a.x/a.z*focal,psxPreset);
        double bx=PsxPipeline.snap(renderWidth*.5+b.x/b.z*focal,psxPreset);
        double cx=PsxPipeline.snap(renderWidth*.5+c.x/c.z*focal,psxPreset);
        double ay=PsxPipeline.snap(renderHeight*.5-a.y/a.z*focal,psxPreset);
        double by=PsxPipeline.snap(renderHeight*.5-b.y/b.z*focal,psxPreset);
        double cy=PsxPipeline.snap(renderHeight*.5-c.y/c.z*focal,psxPreset);
        if(!Double.isFinite(ax+bx+cx+ay+by+cy))return false;
        int x0=Math.max(0,(int)Math.floor(Math.min(ax,Math.min(bx,cx))));
        int x1=Math.min(renderWidth-1,(int)Math.ceil(Math.max(ax,Math.max(bx,cx))));
        int y0=Math.max(0,(int)Math.floor(Math.min(ay,Math.min(by,cy))));
        int y1=Math.min(renderHeight-1,(int)Math.ceil(Math.max(ay,Math.max(by,cy))));
        if(x0>x1||y0>y1)return true;
        // Retain exact source shading on large surfaces.
        if((long)(x1-x0+1)*(y1-y0+1)>144)return false;
        double nearest=near-1e-5;
        for(int py=y0;py<=y1;py++)
            for(int px=x0;px<=x1;px++)
                if(depths[py*renderWidth+px]>=nearest)return false;
        return true;
    }
    /** Large walls need real intermediate light samples so narrow beams cannot become room-wide tints. */
    private void drawLitFace(Face f,int room,int depth){
        Point ca0=camera(f.a),cb0=camera(f.b),cc0=camera(f.c);double hx=renderWidth*.5/focal+.025,hy=renderHeight*.5/focal+.025;
        if(ca0.z<NEAR&&cb0.z<NEAR&&cc0.z<NEAR||ca0.x>ca0.z*hx&&cb0.x>cb0.z*hx&&cc0.x>cc0.z*hx||ca0.x< -ca0.z*hx&&cb0.x< -cb0.z*hx&&cc0.x< -cc0.z*hx||ca0.y>ca0.z*hy&&cb0.y>cb0.z*hy&&cc0.y>cc0.z*hy||ca0.y< -ca0.z*hy&&cb0.y< -cb0.z*hy&&cc0.y< -cc0.z*hy)return;
        // Software depth is authoritative for this *current* frame only.
        // Do not attempt this early-depth test in async GPU submission.
        if(fullyDepthOccluded(ca0,cb0,cc0)){
            depthRejectedFaces++;
            return;
        }

        if(depth<lightingSubdivisionLimit(Math.max(0,Math.min(ca0.z,Math.min(cb0.z,cc0.z))))
            &&needsFixtureProbes(f,room)){
            for(var child:subdivideLitFace(f))drawLitFace(child,room,depth+1);return;
        }
        Vertex a=normalLight(litVertex(f.a,f.au,f.av,f.material,room,false,ca0),f.a,room,f.na);
        Vertex b=normalLight(litVertex(f.b,f.bu,f.bv,f.material,room,false,cb0),f.b,room,f.nb);
        Vertex c=normalLight(litVertex(f.c,f.cu,f.cv,f.material,room,false,cc0),f.c,room,f.nc);
        var weather=weatherCoating(f,room);
        double wet=weather==null?0:weather.wet();
        double snow=weather==null?0:Math.min(1,weather.snowMetres()/.06);
        if(ca0.z>=NEAR&&cb0.z>=NEAR&&cc0.z>=NEAR){
            triangle(a,b,c,f.color,f.material,1,wet,snow);
            return;
        }
        var pts=clip(a,b,c);
        for(int i=1;i<pts.size()-1;i++)
            triangle(pts.get(0),pts.get(i),pts.get(i+1),f.color,f.material,1,wet,snow);
    }
    private Vertex normalLight(Vertex result,Point world,int room,Point normal){
        if(normal==null)return result;var n=fixtureLighting.sampleNormal(room,world.x,world.y,world.z,normal.x,normal.y,normal.z);var base=fixtureLighting.sample(room,world.x,world.y,world.z);
        return new Vertex(result.p,result.u,result.v,Math.max(0,result.r+n.r()-base.r()),Math.max(0,result.g+n.g()-base.g()),Math.max(0,result.b+n.b()-base.b()));
    }
    private static List<Face> subdivideLitFace(Face f){
        Point ab=mid(f.a,f.b),bc=mid(f.b,f.c),ca=mid(f.c,f.a),nab=midNormal(f.na,f.nb),nbc=midNormal(f.nb,f.nc),nca=midNormal(f.nc,f.na);
        double abu=(f.au+f.bu)/2,abv=(f.av+f.bv)/2,bcu=(f.bu+f.cu)/2,bcv=(f.bv+f.cv)/2,cau=(f.cu+f.au)/2,cav=(f.cv+f.av)/2;
        return List.of(new Face(f.a,ab,ca,f.color,f.material,f.au,f.av,abu,abv,cau,cav,f.room,f.na,nab,nca),new Face(ab,f.b,bc,f.color,f.material,abu,abv,f.bu,f.bv,bcu,bcv,f.room,nab,f.nb,nbc),new Face(ca,bc,f.c,f.color,f.material,cau,cav,bcu,bcv,f.cu,f.cv,f.room,nca,nbc,f.nc),new Face(ab,bc,ca,f.color,f.material,abu,abv,bcu,bcv,cau,cav,f.room,nab,nbc,nca));
    }
    /** Register only exposed walkable ground or outward roof faces. Real room
     * topology, not ghost location, determines if a surface sees the sky. */
    private dev.mrcalzon.weather.WeatherSurfaceGrid.Sample weatherCoating(Face f,int room){
        if(lightingMap==null||room<0)return null;
        double avgY=(f.a.y()+f.b.y()+f.c.y())/3;
        double minY=Math.min(f.a.y(),Math.min(f.b.y(),f.c.y())),
            maxY=Math.max(f.a.y(),Math.max(f.b.y(),f.c.y()));
        double ax=f.b.x()-f.a.x(),az=f.b.z()-f.a.z(),
            bx=f.c.x()-f.a.x(),bz=f.c.z()-f.a.z();
        double normalY=Math.abs(ax*bz-az*bx);
        double area=Math.sqrt(normalY*normalY+
            Math.pow((f.b.y()-f.a.y())*bz-az*(f.c.y()-f.a.y()),2)+
            Math.pow(ax*(f.c.y()-f.a.y())-(f.b.y()-f.a.y())*bx,2));
        if(area<.00001||normalY/area<.60)return null;
        boolean outside=lightingMap.outside(room);
        boolean roof=!outside&&avgY>lightingMap.floorY(room)+2.4;
        if(!outside&&!roof)return null;
        if(outside&&maxY-minY>.5&&!roof)return null;
        double mx=(f.a.x()+f.b.x()+f.c.x())/3,
            mz=(f.a.z()+f.b.z()+f.c.z())/3;
        int sx=(int)Math.floor(mx/3),sz=(int)Math.floor(mz/3);
        int id=Math.floorMod(31*(31*(room+1)+sx)+sz,2147483646);
        var grid=weatherFx.surfaces();
        if(grid.surface(id)==null){
            var material=f.material==LevelMaterials.WOOD
                ?dev.mrcalzon.weather.WeatherSurfaceGrid.Material.WOOD
                :dev.mrcalzon.weather.WeatherSurfaceGrid.Material.STONE;
            grid.register(id,material,1);
        }
        return grid.shade(id,0x808080);
    }
    private HouseMap lightingMap,houseLightingMap;private FixtureLighting fixtureLighting,castleLighting,houseLighting;
    private long castleEditRevision=-1;
    private boolean editorNavigation;
    private double[] editorSelection;
    /** Authoring overlays render only inside the standalone development editor. */
    public void setEditorNavigation(boolean enabled){editorNavigation=enabled;}
    public void setEditorSelection(double x,double y,double z){editorSelection=new double[]{x,y,z};}
    public void clearEditorSelection(){editorSelection=null;}
    private Vertex litVertex(Point p,double u,double v,int material,int room){
        return litVertex(p,u,v,material,room,false);
    }
    private Vertex litVertex(Point p,double u,double v,int material,int room,
                             boolean gpuWorldSpace){
        return litVertex(p,u,v,material,room,gpuWorldSpace,
            gpuWorldSpace&&!uvLamp?null:camera(p));
    }
    private Vertex litVertex(Point p,double u,double v,int material,int room,
                             boolean gpuWorldSpace,Point viewPoint){
        // Sample on the visible side of opaque surfaces. Sampling exactly
        // on a zero-thickness wall/ceiling made a lamp on the OTHER side
        // illuminate this face because the wall hit occurred at the ray end.
        // This bias is shared by castle and investigation scene rendering.
        double vx=x-p.x,vy=eyeHeight-p.y,vz=z-p.z;
        double viewDistance=Math.sqrt(vx*vx+vy*vy+vz*vz);
        double shift=viewDistance<.0001?0:Math.min(.075,viewDistance*.30)/viewDistance;
        double litX=p.x+vx*shift,litY=p.y+vy*shift,litZ=p.z+vz*shift;
        var rgb=fixtureLighting.sampleDistanceLod(room,litX,litY,litZ,viewDistance);
        var glow=fixtureLighting.emission(material,p.x,p.y,p.z);
        double r=Math.max(rgb.r(),glow.r()),g=Math.max(rgb.g(),glow.g()),b=Math.max(rgb.b(),glow.b());
        if(material==OPTICAL_SIGNAL){r=1.2;g=1.2;b=1.2;}
        if(uvLamp){
            double strength=viewPoint.z>NEAR?HandheldLighting.sample(HandheldLighting.uv(uvTier),
                viewPoint.z,Math.hypot(viewPoint.x,viewPoint.y)/viewPoint.z):0;
            if(strength>0&&lightingMap.clearLineOfSight(x,eyeHeight,z,litX,litY,litZ)){
                r+=strength*.42;g+=strength*.055;b+=strength*2.4;
                if(material==UV_RESIDUE){r=Math.max(r,.65);g=Math.max(g,1.5);b=Math.max(b,.85);}
            }
        }
        for(var source:portablePositions.values())if(lightingMap!=null&&source.on()){
            double dx=p.x-source.x(),dy=p.y-(source.y()+.2),dz=p.z-source.z(),radius=source.tool().equals("FIRELIGHT")?4.8:3.2,d=Math.sqrt(dx*dx+dy*dy+dz*dz);
            if(d<radius&&lightingMap.clearLineOfSight(source.x(),source.y()+.25,source.z(),p.x,p.y+.04,p.z)){double add=(1-d/radius)*.65;r+=add;g+=add*(source.tool().equals("FIRELIGHT")?.65:1);b+=add*(source.tool().equals("FIRELIGHT")?.28:1);}
        }
        // World-space shader owns camera transforms. Avoid the otherwise
        // discarded CPU world-to-view conversion on every GPU vertex.
        return new Vertex(gpuWorldSpace?p:viewPoint,u,v,r,g,b);
    }
    private record DotsReceivers(List<Face> faces,DotsRayField.Mesh mesh){}
    private final java.util.Map<Integer,DotsReceivers> dotsReceivers=new java.util.HashMap<>();
    private static LevelDefinition.Vec dotsVec(Point p){return new LevelDefinition.Vec(p.x,p.y,p.z);}
    private void appendDotsProjection(List<Face> out){
        if(dotsPositions.isEmpty())return;
        // Freeze the receiving geometry before adding any optical marks.
        var receivers=List.copyOf(out);
        for(var placement:dotsPositions.values()){
            if(!dotsPowered.getOrDefault(placement.seat(),true)||Math.hypot(placement.x()-x,placement.z()-z)>13.5)continue;
            double reach=EquipmentTiers.stage("DOTS_PROJECTOR",placement.tier()).reachCm()/100.0;
            var selected=new ArrayList<Face>();
            for(var f:receivers){
                if(f.material==OPTICAL_SIGNAL)continue;
                if(Math.min(f.a.x,Math.min(f.b.x,f.c.x))>placement.x()+reach||Math.max(f.a.x,Math.max(f.b.x,f.c.x))<placement.x()-reach
                    ||Math.min(f.a.y,Math.min(f.b.y,f.c.y))>placement.y()+reach||Math.max(f.a.y,Math.max(f.b.y,f.c.y))<placement.y()-reach
                    ||Math.min(f.a.z,Math.min(f.b.z,f.c.z))>placement.z()+reach||Math.max(f.a.z,Math.max(f.b.z,f.c.z))<placement.z()-reach)continue;
                selected.add(f);
            }
            var cache=dotsReceivers.get(placement.seat());
            if(cache==null||!cache.faces.equals(selected)){
                var triangles=new ArrayList<DotsRayField.Triangle>();
                for(var f:selected)triangles.add(new DotsRayField.Triangle(dotsVec(f.a),dotsVec(f.b),dotsVec(f.c),f.material,f.au,f.av,f.bu,f.bv,f.cu,f.cv));
                cache=new DotsReceivers(List.copyOf(selected),new DotsRayField.Mesh(triangles));dotsReceivers.put(placement.seat(),cache);
            }
            var ghost=dotsPassRoom==placement.room()&&dotsPassUntil>=roomLightTick
                ?new LanGhostSpatial.Pose(dotsPassRoom,dotsPassX,dotsPassY,dotsPassZ,0):null;
            for(var ray:DotsRayField.rays(placement,roomLightTick)){
                var projection=DotsRayField.project(ray,cache.mesh,ghost);
                if(projection==null)continue;var hit=projection.hit();
                var p=hit.position();var n=hit.normal();double size=.025;
                var mark=new ArrayList<Face>();box(mark,p.x()+n.x()*.012-size/2,p.y()+n.y()*.012-size/2,p.z()+n.z()*.012-size/2,size,size,size,0x98edbb);
                for(var f:mark)out.add(new Face(f.a,f.b,f.c,f.color,OPTICAL_SIGNAL,f.au,f.av,f.bu,f.bv,f.cu,f.cv,placement.room()));
            }
        }
        dotsReceivers.keySet().retainAll(dotsPositions.keySet());
    }
    private void appendUvResidue(List<Face> out,HouseMap map){
        if(!uvLamp)return;
        if(UV_RESIDUE<0)UV_RESIDUE=GlbProps.surfaceMaterial("UV residue outer-face splat",UvSurfaceDecal.texture());
        for(var m:uvMarks){
            if(!UvEvidenceMarks.detectable(m,uvTier,uvTick))continue;
            var at=camera(new Point(m.x(),m.y(),m.z()));
            if(at.z<=NEAR||HandheldLighting.sample(HandheldLighting.uv(uvTier),at.z,Math.hypot(at.x,at.y)/at.z)<=.015
                ||!map.clearLineOfSight(x,eyeHeight,z,m.x(),m.y()+.06,m.z()))continue;
            var vertices=UvSurfaceDecal.cube(m).stream().map(v->new Point(v.x(),v.y(),v.z())).toList();
            // Closed cube: five untextured backing/edge faces, one textured outer face.
            for(int[] f:new int[][]{{0,3,2,1},{0,1,5,4},{1,2,6,5},{2,3,7,6},{3,0,4,7}}){
                var part=new ArrayList<Face>();quad(part,vertices.get(f[0]),vertices.get(f[1]),vertices.get(f[2]),vertices.get(f[3]),0x122019);own(out,part,m.room());
            }
            var part=new ArrayList<Face>();texturedQuad(part,vertices.get(4),vertices.get(5),vertices.get(6),vertices.get(7),UV_RESIDUE,0,0,1,0,1,1,0,1,0xffffff);own(out,part,m.room());
        }
    }
    private static void opticalSegment(List<Face> out,StructuredLightVolume.Beam segment,int room){
        var a=segment.a();var b=segment.b();double dx=b.x()-a.x(),dz=b.z()-a.z(),len=Math.hypot(dx,dz);if(len<.001)return;
        double ox=-dz/len*.003,oz=dx/len*.003;
        var part=new ArrayList<Face>();quad(part,new Point(a.x()+ox,a.y(),a.z()+oz),new Point(b.x()+ox,b.y(),b.z()+oz),new Point(b.x()-ox,b.y(),b.z()-oz),new Point(a.x()-ox,a.y(),a.z()-oz),0xff3b44);
        quad(part,new Point(a.x(),a.y()-.003,a.z()),new Point(b.x(),b.y()-.003,b.z()),new Point(b.x(),b.y()+.003,b.z()),new Point(a.x(),a.y()+.003,a.z()),0xff3b44);
        for(var f:part)out.add(new Face(f.a,f.b,f.c,f.color,OPTICAL_SIGNAL,f.au,f.av,f.bu,f.bv,f.cu,f.cv,room));
    }
    /** Paint the world-fixed night panorama behind all world geometry, even indoors.
     * Real window apertures and depth-tested castle stonework occlude the background.
     * The sky never writes depth, and has no copyright-dependent source images.
     */
    void paintSky(double clock){paintSky(null,clock);}
    private void paintSky(HouseMap map,double clock){
        double delta=Double.isNaN(lastWeatherClock)?.05:Math.max(0,Math.min(1,clock-lastWeatherClock));
        lastWeatherClock=clock;
        int room=map==null?-1:map.roomAt(x,eyeHeight-.85,z);
        boolean outdoors=map==null||map.nativeSite()?! (map!=null&&map.sheltered(x,eyeHeight,z)):room>=0&&map.outside(room);
        weatherFx.advance(delta,new dev.mrcalzon.weather.WeatherView(
            x,eyeHeight,z,yaw,outdoors?1:0));
        var wx=weatherFx.weather().state();
        weatherLightScale=Math.max(.50,1-(1-wx.visibility())*.24)+wx.flash()*2.2;
        weatherFogScale=1+(1-wx.visibility())*3.1;

        java.awt.Graphics2D g=frame.createGraphics();
        try{
            g.setComposite(java.awt.AlphaComposite.Src);
            g.setColor(new java.awt.Color(18,24,32));
            g.fillRect(0,0,renderWidth,renderHeight);
            weatherFx.renderSky(g,renderWidth,renderHeight,pitch,focal);
        }finally{g.dispose();}

        LevelAtmosphere.skyboxHaze(pixels,renderWidth,renderHeight,focal,pitch,
            LevelAtmosphere.fogColour(weatherFx.sky()));
        // Weather particles must be in front of hills but behind opaque walls.
        java.awt.Graphics2D precipitation=frame.createGraphics();
        try{precipitation.setComposite(java.awt.AlphaComposite.SrcOver);
            weatherFx.renderOverlay(precipitation,renderWidth,renderHeight);
        }finally{precipitation.dispose();}
    }
    void developPhotographicFigures(HouseMap map,Apparition primary,Apparition secondary,double clock){
        if(!photographicSoftwareRaster)throw new IllegalStateException("camera lens frame required");
        setAdditionalGhostBodies(secondary==null?List.of():List.of(secondary));
        renderGhostSprites(map,-1,primary!=null,clock,primary);
    }
    private void renderGhostSprites(HouseMap map,int ghostRoom,boolean visibleGhost,double clock,Apparition apparition){
        var soloGhost=visibleGhost&&apparition==null?SafeAreaBarrier.ghostSpawn(map,ghostRoom):null;
        if(visibleGhost&&(apparition!=null||soloGhost!=null)){
            double gx=apparition==null?soloGhost.x():apparition.x();
            double gz=apparition==null?soloGhost.z():apparition.z();
            LanGhostAnimation.Phase phase=apparition==null?LanGhostAnimation.Phase.LURK:apparition.phase();
            int progress=apparition==null?0:apparition.progress();
            double stature=phase==LanGhostAnimation.Phase.MATERIALIZE
                    ?.45+.55*Math.min(1,progress/(double)LanGhostAnimation.MATERIALIZE_TICKS)
                    :phase==LanGhostAnimation.Phase.RECOVER?.84:1.0;
            double lift=phase==LanGhostAnimation.Phase.WINDUP?.13*Math.min(1,progress/8.0):0;
            int alpha=phase==LanGhostAnimation.Phase.MATERIALIZE
                    ?Math.max(45,(int)(255*progress/(double)LanGhostAnimation.MATERIALIZE_TICKS))
                    :phase==LanGhostAnimation.Phase.RECOVER?205:255;
            EntityFootShadow.draw(pixels,depths,x,z,yaw,pitch,gx,gz,
                (apparition==null?map.groundHeight(gx,gz,ghostRoom):apparition.y())-(eyeHeight-1.62),
                .42,145*alpha/255,renderWidth,renderHeight,focal);
            if(apparition!=null&&apparition.orb()){
                renderSpiritOrb(gx,gz,(apparition==null?map.groundHeight(gx,gz,ghostRoom):apparition.y())+.98+.18*Math.sin(clock*4),clock,apparition.greenTint());
            }else{
                String appearance=GhostManifestationVisual.appearance(
                    apparition==null?"banshee":apparition.appearance(),phase);
                CharacterVisuals.Shape shape=CharacterVisuals.shape(appearance);
                DirectionalSprites.draw(pixels,depths,x,z,yaw,pitch,gx,gz,
                    apparition==null?0:apparition.heading(),
                    appearance,shape.height()*stature,shape.width(),
                    (apparition==null?map.groundHeight(gx,gz,ghostRoom):apparition.y())-(eyeHeight-1.62)+.09*Math.sin(clock*3)+lift,alpha,lamp,renderWidth,renderHeight,focal,
                    apparition!=null&&apparition.greenTint()
                        &&GhostManifestationVisual.revealsIdentity(phase),phase,
                    Math.floorMod((int)Math.floor(clock*10),4));
            }
        }
        if(cameraOrb!=null)renderSpiritOrb(cameraOrb.x(),cameraOrb.z(),cameraOrb.y(),clock,false);
        // Separate Twin member B is positioned and disclosed by the host.
        // It does not create a second GhostDomain or a second damage source.
        for(Apparition companion:additionalGhostBodies){
            EntityFootShadow.draw(pixels,depths,x,z,yaw,pitch,companion.x(),companion.z(),
                companion.y()-(eyeHeight-1.62),.42,145,renderWidth,renderHeight,focal);

            if(companion.orb()){
                renderSpiritOrb(companion.x(),companion.z(),companion.y()+.98,clock,companion.greenTint());
            }else{
                String appearance=GhostManifestationVisual.appearance(
                    companion.appearance(),companion.phase());
                CharacterVisuals.Shape shape=CharacterVisuals.shape(appearance);
                DirectionalSprites.draw(pixels,depths,x,z,yaw,pitch,companion.x(),companion.z(),
                    companion.heading(),appearance,shape.height(),shape.width(),
                    companion.y()-(eyeHeight-1.62),255,lamp,renderWidth,renderHeight,focal,
                    companion.greenTint()
                        &&GhostManifestationVisual.revealsIdentity(companion.phase()),
                    companion.phase(),0);
            }
        }
        if(apparition!=null&&CharacterVisuals.isTwinActor(apparition.appearance())
                &&!additionalGhostBodies.isEmpty()){
            for(Apparition companion:additionalGhostBodies)
                if(CharacterVisuals.isTwinActor(companion.appearance()))
                    renderPairedTether(apparition,companion,clock);
        }
    }
    /** Billboards share the world Z-buffer, so room walls correctly hide hunter and ghost bodies.
     * Visibility, headings and phase remain projected from the host's simulation.
     */
    private void renderCharacterSprites(HouseMap map,int ghostRoom,boolean visibleGhost,
            int hunterRoom,double clock,List<RemoteBody> others,Apparition apparition){
        if(hunterAnimationMap!=map){hunterAnimation.reset();hunterAnimationMap=map;}
        double playerFloor=map.groundHeight(x,z,map.roomAt(x,eyeHeight-1,z));
        if(eyeHeight-playerFloor>=.9&&eyeHeight-playerFloor<=1.8)
            EntityFootShadow.draw(pixels,depths,x,z,yaw,pitch,x,z,playerFloor-(eyeHeight-1.62),
                .38,145,renderWidth,renderHeight,focal);

        renderGhostSprites(map,ghostRoom,visibleGhost,clock,apparition);
        if(hunterRoom>=0){
            DirectionalSprites.draw(pixels,depths,x,z,yaw,pitch,
                map.centerX(hunterRoom)-1.25,map.centerZ(hunterRoom)+2.0,
                0,"observer",1.75,1.04,map.groundHeight(map.centerX(hunterRoom)-1.25,map.centerZ(hunterRoom)+2,hunterRoom)-(eyeHeight-1.62),255,lamp,renderWidth,renderHeight,focal);
        }
        for(RemoteBody person:others){
            if(downedHunters.contains(person.slot())){
                double ground=map.groundHeight(person.x(),person.z(),map.roomAt(person.x(),person.y(),person.z()));
                HunterReactionSprites.drawBody(pixels,depths,x,z,yaw,pitch,person,
                    GroundedSpriteFeet.relativeElevation(ground,eyeHeight),lamp,renderWidth,renderHeight,focal);
                continue;
            }
            var pose=hunterAnimation.sample(person,clock);
            double distance=Math.hypot(person.x()-x,person.z()-z);
            if(distance>14||distance<1.35)continue;
            DirectionalSprites.drawHunter(pixels,depths,x,z,yaw,pitch,person,pose,
                person.y()-(eyeHeight-1.62),lamp,renderWidth,renderHeight,focal,hunterPainVisible(person.slot(),clock));
        }
    }
    /** Render the actual v1 glTF meshes with perspective UVs and alpha. The
     * existing opaque world and sprites occlude precipitation and lightning. */
    private void renderWeatherMeshes(){
        weatherFx.emitMeshes(instance->{
            if(instance.opacity()<=.001
                    ||Math.hypot(instance.x()-x,instance.z()-z)>130)return;
            double sin=Math.sin(instance.yaw()),cos=Math.cos(instance.yaw());
            for(var t:WeatherAssetLibrary.mesh(instance.meshId()).triangles()){
                GlbProps.Vertex[] v={t.a(),t.b(),t.c()};
                Vertex[] projected=new Vertex[3];
                for(int i=0;i<3;i++){
                    var p=v[i];double scale=instance.scale();
                    Point at=new Point(instance.x()+scale*(p.x()*cos-p.z()*sin),
                        instance.y()+scale*p.y(),
                        instance.z()+scale*(p.x()*sin+p.z()*cos));
                    projected[i]=new Vertex(camera(at),p.u(),p.v());
                }
                List<Vertex> polygon=clip(projected[0],projected[1],projected[2]);
                for(int i=1;i+1<polygon.size();i++)
                    weatherTriangle(polygon.get(0),polygon.get(i),polygon.get(i+1),
                        t.material(),instance.opacity());
            }
        });
    }
    private void weatherTriangle(Vertex va,Vertex vb,Vertex vc,int material,double opacity){
        Point a=va.p(),b=vb.p(),c=vc.p();
        double x0=renderWidth*.5+a.x()/a.z()*focal,y0=renderHeight*.5-a.y()/a.z()*focal;
        double x1=renderWidth*.5+b.x()/b.z()*focal,y1=renderHeight*.5-b.y()/b.z()*focal;
        double x2=renderWidth*.5+c.x()/c.z()*focal,y2=renderHeight*.5-c.y()/c.z()*focal;
        double denom=(y1-y2)*(x0-x2)+(x2-x1)*(y0-y2);
        if(Math.abs(denom)<1e-8)return;
        int lowX=Math.max(0,(int)Math.floor(Math.min(x0,Math.min(x1,x2))));
        int highX=Math.min(renderWidth-1,(int)Math.ceil(Math.max(x0,Math.max(x1,x2))));
        int lowY=Math.max(0,(int)Math.floor(Math.min(y0,Math.min(y1,y2))));
        int highY=Math.min(renderHeight-1,(int)Math.ceil(Math.max(y0,Math.max(y1,y2))));
        for(int py=lowY;py<=highY;py++)for(int px=lowX;px<=highX;px++){
            double u=((y1-y2)*(px+.5-x2)+(x2-x1)*(py+.5-y2))/denom;
            double v=((y2-y0)*(px+.5-x2)+(x0-x2)*(py+.5-y2))/denom,w=1-u-v;
            if(u<0||v<0||w<0)continue;
            double inv=u/a.z()+v/b.z()+w/c.z();
            if(inv<=0)continue;
            int at=py*renderWidth+px;
            if(1/inv>=depths[at])continue;
            double tu=(u*va.u()/a.z()+v*vb.u()/b.z()+w*vc.u()/c.z())/inv;
            double tv=(u*va.v()/a.z()+v*vb.v()/b.z()+w*vc.v()/c.z())/inv;
            int alpha=(int)(GlbProps.sampleAlpha(material,tu,tv)*opacity);
            if(alpha<=3)continue;
            int color=GlbProps.sample(material,tu,tv),old=pixels[at];
            int red=(((color>>16)&255)*alpha+((old>>16)&255)*(255-alpha))/255;
            int green=(((color>>8)&255)*alpha+((old>>8)&255)*(255-alpha))/255;
            int blue=((color&255)*alpha+(old&255)*(255-alpha))/255;
            pixels[at]=(red<<16)|(green<<8)|blue;
        }
    }
    /** Linked Twin effect connects only two already visible physical actors. */
    private void renderPairedTether(Apparition a,Apparition b,double clock){
        for(int i=0;i<=24;i++){
            double t=i/24.0;
            double lift=.68+.13*Math.sin(t*Math.PI)+.035*Math.sin(clock*4+t*13);
            Point projected=camera(new Point(
                a.x()*(1-t)+b.x()*t,
                a.y()*(1-t)+b.y()*t+lift,
                a.z()*(1-t)+b.z()*t));
            if(projected.z<NEAR||projected.z>16)continue;
            int sx=(int)Math.round(renderWidth*.5+projected.x/projected.z*focal);
            int sy=(int)Math.round(renderHeight*.5-projected.y/projected.z*focal);
            if(sx<0||sy<0||sx>=renderWidth||sy>=renderHeight)continue;
            int at=sy*renderWidth+sx;
            if(projected.z<=depths[at]+.015){
                pixels[at]=(i%3==0?0xbca0fb:0x8468cc);
                depths[at]=Math.min(depths[at],projected.z);
            }
        }
    }
    /** A real luminous orb in perspective, occluded by walls and the existing Z-buffer. */
    private void renderSpiritOrb(double gx,double gz,double bob,double clock,boolean greenTint){
        Point p=camera(new Point(gx,bob,gz));
        if(p.z<NEAR||p.z>17)return;
        int cx=(int)Math.round(renderWidth*.5+p.x/p.z*focal),cy=(int)Math.round(renderHeight*.5-p.y/p.z*focal);
        int radius=Math.min(29,Math.max(2,(int)Math.round(focal*.19/p.z)));
        for(int sy=Math.max(0,cy-radius);sy<=Math.min(renderHeight-1,cy+radius);sy++)
            for(int sx=Math.max(0,cx-radius);sx<=Math.min(renderWidth-1,cx+radius);sx++){
                double distance=Math.hypot(sx-cx,sy-cy)/(double)radius;
                if(distance>1)continue;
                int at=sy*renderWidth+sx;
                if(p.z>=depths[at])continue;
                double glow=(1-distance*distance)*(.85+.15*Math.sin(clock*7));
                int red=(int)(greenTint?18+44*glow:65+90*glow),
                    green=(int)(greenTint?110+144*glow:85+160*glow),
                    blue=(int)(greenTint?24+44*glow:115+140*glow);
                pixels[at]=(Math.min(255,red)<<16)|(Math.min(255,green)<<8)|Math.min(255,blue);
                depths[at]=p.z;
            }
    }
    private void triangle(Vertex va,Vertex vb,Vertex vc,int tint,int material){
        triangle(va,vb,vc,tint,material,1);
    }
    private void triangle(Vertex va,Vertex vb,Vertex vc,int tint,int material,double roomLevel){
        triangle(va,vb,vc,tint,material,roomLevel,0,0);
    }
    private record SiteNormalBasis(Point tangent,Point bitangent,Point normal) {
        private static SiteNormalBasis from(Vertex a,Vertex b,Vertex c){
            double ex=b.p.x-a.p.x,ey=b.p.y-a.p.y,ez=b.p.z-a.p.z;
            double fx=c.p.x-a.p.x,fy=c.p.y-a.p.y,fz=c.p.z-a.p.z;
            double du1=b.u-a.u,dv1=b.v-a.v,du2=c.u-a.u,dv2=c.v-a.v;
            double determinant=du1*dv2-du2*dv1;
            if(Math.abs(determinant)<1e-12)return null;
            double sign=Math.copySign(1,determinant);
            Point tangent=unit((ex*dv2-fx*dv1)*sign,(ey*dv2-fy*dv1)*sign,(ez*dv2-fz*dv1)*sign);
            if(tangent==null)return null;
            double bx=(fx*du1-ex*du2)*sign,by=(fy*du1-ey*du2)*sign,bz=(fz*du1-ez*du2)*sign;
            double parallel=dot(tangent,bx,by,bz);
            Point bitangent=unit(bx-tangent.x*parallel,by-tangent.y*parallel,bz-tangent.z*parallel);
            Point normal=unit(ey*fz-ez*fy,ez*fx-ex*fz,ex*fy-ey*fx);
            return bitangent==null||normal==null?null:new SiteNormalBasis(tangent,bitangent,normal);
        }

        private static Point unit(double x,double y,double z){
            double length=Math.sqrt(x*x+y*y+z*z);
            return length<1e-12?null:new Point(x/length,y/length,z/length);
        }

        private static double dot(Point point,double x,double y,double z){
            return point.x*x+point.y*y+point.z*z;
        }

        private double lampFactor(int rgb,SiteNormalMap map,double lightX,double lightY){
            double nx=(((rgb>>>16)&255)-128)*map.xyWeight();
            double ny=(((rgb>>>8)&255)-128)*map.xyWeight();
            double nz=((rgb&255)-128)*map.zWeight();
            double localLength=Math.sqrt(nx*nx+ny*ny+nz*nz);
            if(localLength==0)return 1;
            double flat=Math.abs(dot(normal,lightX,lightY,-1));
            double mapped=nx*dot(tangent,lightX,lightY,-1)+ny*dot(bitangent,lightX,lightY,-1)+nz*flat;
            double lightLength=Math.sqrt(1+lightX*lightX+lightY*lightY);
            return 1+(Math.max(0,mapped/localLength)-flat)/lightLength;
        }
    }
    private void triangle(Vertex va,Vertex vb,Vertex vc,int tint,int material,
            double roomLevel,double wet,double snow){
        Point a=va.p,b=vb.p,c=vc.p;
        int color=tint;
        // Information screens should not inherit PSX vertex jitter or affine UV skew.
        boolean readableSurface=material>=GlbProps.TEXTURE_BASE&&GlbProps.isVanDisplayMaterial(material);
        boolean bakedFloor=RuntimeTextureMipPolicy.bakedFloor(material);
        boolean normalFloor=morrowFloorNormal&&RuntimeTextureMipPolicy.morrowFloor(material);
        double x0=renderWidth*.5+a.x/a.z*focal,y0=renderHeight*.5-a.y/a.z*focal;
        double x1=renderWidth*.5+b.x/b.z*focal,y1=renderHeight*.5-b.y/b.z*focal;
        double x2=renderWidth*.5+c.x/c.z*focal,y2=renderHeight*.5-c.y/c.z*focal;
        if(!readableSurface){
            x0=PsxPipeline.snap(x0,psxPreset);y0=PsxPipeline.snap(y0,psxPreset);
            x1=PsxPipeline.snap(x1,psxPreset);y1=PsxPipeline.snap(y1,psxPreset);
            x2=PsxPipeline.snap(x2,psxPreset);y2=PsxPipeline.snap(y2,psxPreset);
        }
        double denom=(y1-y2)*(x0-x2)+(x2-x1)*(y0-y2);
        if(Math.abs(denom)<1e-8)return;
        // Decode material transparency once per face, not for every pixel.
        // Ordinary opaque meshes retain their original fast depth-tested path.
        boolean imported=material>=GlbProps.TEXTURE_BASE;
        var sampler=imported?GlbProps.staticSampler(material):null;
        boolean registeredUv=readableSurface||bakedFloor||sampler!=null&&sampler.authoredSiteFinish;
        boolean gltfBlend=sampler!=null?sampler.blended:imported&&GlbProps.gltfBlended(material);
        double gltfCutoff=sampler!=null?sampler.maskCutoff:imported?GlbProps.gltfMaskCutoff(material):-1;
        int lowX=Math.max(0,(int)Math.floor(Math.min(x0,Math.min(x1,x2))));
        int highX=Math.min(renderWidth-1,(int)Math.ceil(Math.max(x0,Math.max(x1,x2))));
        int lowY=Math.max(0,(int)Math.floor(Math.min(y0,Math.min(y1,y2))));
        int highY=Math.min(renderHeight-1,(int)Math.ceil(Math.max(y0,Math.max(y1,y2))));
        var normalMap=siteFinishNormals&&lamp&&!normalFloor&&sampler!=null&&lowX<=highX&&lowY<=highY
            ?sampler.normalMap:null;
        var normalBasis=normalMap==null?null:SiteNormalBasis.from(va,vb,vc);
        var normalPixels=normalBasis==null?null:normalMap.pixels();
        for(int py=lowY;py<=highY;py++)for(int px=lowX;px<=highX;px++){
            double xx=px+.5,yy=py+.5;
            double u=((y1-y2)*(xx-x2)+(x2-x1)*(yy-y2))/denom;
            double v=((y2-y0)*(xx-x2)+(x0-x2)*(yy-y2))/denom,w=1-u-v;
            if(u<0||v<0||w<0)continue;
            double inv=u/a.z+v/b.z+w/c.z,d=1/inv;int k=py*renderWidth+px;
            if(d>=depths[k])continue;
            int sampledAlpha=255;
            double uu=0,vv=0;
            if(material>=0) {
                // Perspective-correct material lookup. Screen-space UV interpolation
                // distorts strongly at PS-era FOV and is unsuitable for room walls.
                double perspU=(u*va.u/a.z + v*vb.u/b.z + w*vc.u/c.z)/inv;
                double perspV=(u*va.v/a.z + v*vb.v/b.z + w*vc.v/c.z)/inv;
                uu=registeredUv?perspU:PsxPipeline.uv(
                    perspU,u*va.u+v*vb.u+w*vc.u,psxPreset);
                vv=registeredUv?perspV:PsxPipeline.uv(
                    perspV,u*va.v+v*vb.v+w*vc.v,psxPreset);
                if(material==UV_RESIDUE&&GlbProps.sampleAlpha(material,uu,vv)<.5)continue;
                int texel;
                if(gltfBlend||gltfCutoff>=0){
                    // Preserve source glTF BLEND/MASK rather than painting
                    // original transparent tree crowns as black quads.
                    int rgba=sampler!=null?sampler.argb(uu,vv):GlbProps.sampleRgba(material,uu,vv);
                    sampledAlpha=rgba>>>24;
                    if(gltfBlend&&sampledAlpha<=1)continue;
                    if(gltfCutoff>=0&&sampledAlpha<gltfCutoff*255)continue;
                    texel=rgba&0xffffff;
                }else if(sampler!=null)texel=sampler.argb(uu,vv)&0xffffff;
                else texel=material>=GlbProps.TEXTURE_BASE
                    ?GlbProps.sample(material,uu,vv)
                    :material>=LevelMaterials.BASE?LevelMaterials.sample(material,uu,vv):MaterialAtlas.sample(material,uu,vv);
                if(reviewFrame!=null)reviewFrame.record(k,reviewFace,GlbProps.reviewTexel(material,uu,vv));
                int tr=(texel>>16)&255,tg=(texel>>8)&255,tb=texel&255;
                color=((tr*((tint>>16)&255)/255)<<16) |
                    ((tg*((tint>>8)&255)/255)<<8) |
                     (tb*(tint&255)/255);
            }
            if(reviewFrame!=null && material<0)reviewFrame.record(k,reviewFace,-1);
            // A partial BLEND pixel overlays the already depth-tested world
            // but must not occlude opaque ground or distant trees. MASK
            // pixels above glTF cutoff remain fully depth-writing geometry.
            if(!gltfBlend||sampledAlpha==255)depths[k]=d;
            if(wet>0||snow>0){
                // Preserve the original scene texture. Wetness darkens it; snow
                // whitens only exposed horizontal surfaces, not room walls.
                double dark=1-.38*wet;
                int red=(int)Math.min(255,((color>>16)&255)*dark*(1-snow)+224*snow);
                int green=(int)Math.min(255,((color>>8)&255)*dark*(1-snow)+232*snow);
                int blue=(int)Math.min(255,(color&255)*(dark+.02*wet)*(1-snow)+237*snow);
                color=(red<<16)|(green<<8)|blue;
            }
            // Flashlight is a bounded near-field additive beam; turning room lights off
            // genuinely darkens distant geometry instead of only tinting a HUD icon.
            // Flashlight illuminates a forward-facing cone; flames instead spill locally.
            double beam=0;
            if(lamp&&d<lampReach){
                double aim=flameLamp?0:Math.hypot((px+.5-renderWidth*.5)/focal,
                    (py+.5-renderHeight*.5)/focal);
                beam=lampBeam(d,aim);
                if(normalFloor&&beam>0)beam*=MorrowFloorNormal.lampFactor(uu,vv,x,eyeHeight,z);
                if(normalPixels!=null&&beam>0)beam*=normalBasis.lampFactor(normalPixels.sampleRgb(uu,vv),normalMap,
                    (renderWidth*.5-xx)/focal,(yy-renderHeight*.5)/focal);
            }
            double light=(.075+.98*roomLevel+beam)*environmentLight*weatherLightScale*Math.max(.22,1-d/26.0);
            double lr=light,lg=light,lb=light;
            if(va.r>=0){lr=((u*va.r/a.z+v*vb.r/b.z+w*vc.r/c.z)/inv+beam)*environmentLight*weatherLightScale;lg=((u*va.g/a.z+v*vb.g/b.z+w*vc.g/c.z)/inv+beam)*environmentLight*weatherLightScale;lb=((u*va.b/a.z+v*vb.b/b.z+w*vc.b/c.z)/inv+beam)*environmentLight*weatherLightScale;}
            double lightingDither=psxPreset==PsxPipeline.Preset.OFF?0:
                (BAYER[(px&3)+((py&3)<<2)]-7.5)/140.0;
            light=Math.max(.1,Math.min(1.45,light+lightingDither));
            int red=(int)(((color>>16)&255)*Math.max(.025,Math.min(1.6,lr+lightingDither))),green=(int)(((color>>8)&255)*Math.max(.025,Math.min(1.6,lg+lightingDither))),blue=(int)((color&255)*Math.max(.025,Math.min(1.6,lb+lightingDither)));
            if(LevelAtmosphere.active()){
                int fogged=LevelAtmosphere.shadePixel((Math.min(255,red)<<16)|(Math.min(255,green)<<8)|Math.min(255,blue),d,px,py);
                red=(fogged>>>16)&255;green=(fogged>>>8)&255;blue=fogged&255;
            }
            red=Math.min(255,red);green=Math.min(255,green);blue=Math.min(255,blue);
            if(gltfBlend&&sampledAlpha<255){
                int background=pixels[k],ia=255-sampledAlpha;
                red=(red*sampledAlpha+((background>>16)&255)*ia+127)/255;
                green=(green*sampledAlpha+((background>>8)&255)*ia+127)/255;
                blue=(blue*sampledAlpha+(background&255)*ia+127)/255;
            }
            pixels[k]=(red<<16)|(green<<8)|blue;
        }
    }

    /** Material window uses the production import, clip, depth and textured triangle pipeline. */
    private MaterialReviewFrame reviewFrame;
    private long reviewFace;
    void drawNativeMaterialReview(GlbProps.Model model,double rotation){
        drawNativeMaterialReview(model,rotation,List.of(),null);
    }
    void drawNativeMaterialReview(GlbProps.Model model,double rotation,List<Long> ids,MaterialReviewFrame frame){
        for(int yy=0;yy<renderHeight;yy++)for(int xx=0;xx<renderWidth;xx++)pixels[yy*renderWidth+xx]=((xx/16+yy/16)&1)==0?0x41474f:0x343a42;
        Arrays.fill(depths,Double.POSITIVE_INFINITY);environmentLight=1;weatherLightScale=1;fogDensity=0;
        x=0;z=-3.3;eyeHeight=1.1;yaw=0;pitch=0;lamp=false;
        var bounds=devAssetBounds(model);double scale=2/Math.max(.0001,Math.max(bounds[3],Math.max(bounds[4],bounds[5])));double cx=bounds[0]*scale,cz=bounds[2]*scale;
        var faces=new ArrayList<Face>();imported(faces,"native_material_review",model,-cx*Math.cos(rotation)+cz*Math.sin(rotation),.1-bounds[1]*scale,-cx*Math.sin(rotation)-cz*Math.cos(rotation),scale,scale,scale,rotation);
        reviewFrame=frame;
        try{
            for(int i=0;i<faces.size();i++){
                var f=faces.get(i);if(!faceInFrustum(f))continue;
                if(frame!=null)reviewFace=ids.get(i);
                var clipped=clip(new Vertex(camera(f.a),f.au,f.av),new Vertex(camera(f.b),f.bu,f.bv),new Vertex(camera(f.c),f.cu,f.cv));
                for(int k=1;k+1<clipped.size();k++)triangle(clipped.get(0),clipped.get(k),clipped.get(k+1),f.color,f.material,1);
            }
        }finally{reviewFrame=null;}
    }
    /**
     * Separate DEV ASSET ROOM scene, deliberately not a HouseMap.Site or player
     * lobby. Uses the *production* GLB->Face importer, perspective UV sampler,
     * z-buffer, and directional character renderer. No proxy cubes for assets;
     * solid plinths/floor are only staging furniture. A bad mesh remains
     * reported as bad rather than being substituted with a fake asset.
     *
     * Six real items per bay, unlimited sequential bays from the live registry.
     */
    public void drawDevAssetRoom(List<DevAssetReviewCatalog.Entry> bay,double clock,double rotation){
        drawDevAssetRoom(bay,clock,rotation,List.of());
    }
    /** Opt-in actual 3D terrain topology diagnostic inside the original asset room. */
    public void drawDevAssetRoom(List<DevAssetReviewCatalog.Entry> bay,double clock,double rotation,
                                 List<DevTerrainTopologyLab.Triangle> topologyPatch){
        drawDevAssetRoom(bay,clock,rotation,topologyPatch,List.of());
    }
    /** Real geometry and approved prop models in the SAME DEV room renderer. */
    public void drawDevAssetRoom(List<DevAssetReviewCatalog.Entry> bay,double clock,double rotation,
                                 List<DevTerrainTopologyLab.Triangle> topologyPatch,
                                 List<DevInfrastructureShowcase.Prop> samples){
        Objects.requireNonNull(samples);
        Objects.requireNonNull(bay);
        Objects.requireNonNull(topologyPatch);
        if(bay.size()>6)throw new IllegalArgumentException("At most six physical exhibits per bay");
        paintSky(clock);
        Arrays.fill(depths,Double.POSITIVE_INFINITY);
        // Intentionally neutral 3D review studio: no midnight sky, no fog,
        // no stylized color correction to conceal UV or material damage.
        environmentLight=1.33;
        weatherLightScale=1;
        fogDensity=0;
        List<Face> stage=new ArrayList<>();
        box(stage,-11,-.37,-11,22,.34,31,0xa7aab0); // grounded grey floor
        box(stage,-11,-.03,19.5,22,7.2,.28,0xd3d2d0); // neutral back wall
        box(stage,-11,-.03,-11,.28,7.2,30.5,0xbebfbe); // left wall
        box(stage,10.72,-.03,-11,.28,7.2,30.5,0xbebfbe); // right wall
        box(stage,-11,7,-11,22,.18,30.5,0xe5e3dd); // ceiling
        for(int j=0;j<6;j++){
            double px=devAssetX(j),pz=devAssetZ(j);
            box(stage,px-1.18,-.03,pz-1.14,2.36,.23,2.28,j%2==0?0xb9bcc2:0xaeb4be);
            box(stage,px-1.22,-.05,pz-1.18,2.44,.055,2.36,0xb2a68e);
        }
        if(!topologyPatch.isEmpty()){
            // Physically rendered, opt-in source-topology QA patch in unused side aisle.
            // Asset plinths, original model meshes and default capture path stay untouched.
            if(samples.isEmpty()){
                final double px=DevTerrainTopologyLab.PATCH_X,pz=DevTerrainTopologyLab.PATCH_Z;
                box(stage,px-.06,-.025,pz-.06,4.12,.05,.055,0xc0a36e);
                box(stage,px-.06,-.025,pz+3.005,4.12,.05,.055,0xc0a36e);
                box(stage,px-.06,-.025,pz-.06,.055,.05,3.12,0xc0a36e);
                box(stage,px+4.005,-.025,pz-.06,.055,.05,3.12,0xc0a36e);
            }
            for(var tri:topologyPatch)
                stage.add(new Face(new Point(tri.a().x(),tri.a().y(),tri.a().z()),
                    new Point(tri.b().x(),tri.b().y(),tri.b().z()),
                    new Point(tri.c().x(),tri.c().y(),tri.c().z()),
                    tri.color(),-1,0,0,0,0,0,0));
        }
        for(var prop:samples){
            // No modeled proxy boxes. Import the actual existing reviewed GLB
            // through the same production model -> Face -> UV renderer pathway.
            GlbProps.Model actual;
            try{
                // The DEV room may inspect packaged source-only GLBs without
                // granting them gameplay approval or replacing them with boxes.
                actual=GlbProps.availableModels().contains(prop.modelId())
                    ?GlbProps.model(prop.modelId())
                    :DevAssetReviewCatalog.sourceModel(prop.modelId());
            }catch(IOException sourceFailure){
                throw new IllegalStateException(
                    "Missing infrastructure sample GLB "+prop.modelId(),sourceFailure);
            }
            double[] bounds=devAssetBounds(actual);
            if(!Double.isFinite(bounds[4])||bounds[4]<=.0001)
                throw new IllegalStateException("Invalid infrastructure GLB bounds "+prop.modelId());
            double scale=prop.height()/bounds[4];
            // devAssetBounds already returns X/Z midpoints, not minima.
            // Correct origin is essential: don't sink trees/boulders sideways.
            double centerX=bounds[0];
            double centerZ=bounds[2];
            imported(stage,prop.modelId(),actual,
                prop.x()-centerX*scale,
                prop.y()-bounds[1]*scale,
                prop.z()-centerZ*scale,
                scale,scale,scale,prop.yaw());
        }
        for(int j=0;j<bay.size();j++){
            var entry=bay.get(j);
            if(entry.sprite())continue;
            double px=devAssetX(j),pz=devAssetZ(j);
            try{
                GlbProps.Model source=devReviewModel(entry);
                double[] bounds=devAssetBounds(source);
                double span=Math.max(bounds[3],Math.max(bounds[4],bounds[5]));
                if(!Double.isFinite(span)||span<=0)throw new IllegalStateException("Invalid source dimensions");
                double scale=Math.min(22,Math.min(2.0/Math.max(.0001,Math.max(bounds[3],bounds[5])),
                    2.15/Math.max(.0001,bounds[4])));
                double angle=rotation;
                double cx=bounds[0]*scale,cz=bounds[2]*scale;
                double x=px-(cx*Math.cos(angle)-cz*Math.sin(angle));
                double z=pz-(cx*Math.sin(angle)+cz*Math.cos(angle));
                imported(stage,entry.id(),source,x,.2-bounds[1]*scale,z,scale,scale,scale,angle);
            }catch(RuntimeException badMesh){
                // The missing/broken mesh is not visually replaced. Only an
                // explicit red error pedestal is drawn for diagnostic visibility.
                box(stage,px-.5,.25,pz-.5,1,.12,1,0x90202b);
            }
        }
        for(Face f:stage){
            if(!faceInFrustum(f))continue;
            var clipped=clip(new Vertex(camera(f.a),f.au,f.av),
                new Vertex(camera(f.b),f.bu,f.bv),
                new Vertex(camera(f.c),f.cu,f.cv));
            for(int k=1;k+1<clipped.size();k++)
                triangle(clipped.get(0),clipped.get(k),clipped.get(k+1),f.color,f.material,1.12);
        }
        // Use packaged authored sprite cutouts, including real alpha/feet,
        // NOT a generated 3D stand-in for player models or ghosts.
        for(int j=0;j<bay.size();j++){
            var entry=bay.get(j);
            if(!entry.sprite())continue;
            double px=devAssetX(j),pz=devAssetZ(j);
            try{
                DirectionalSprites.draw(pixels,depths,x,z,yaw,pitch,px,pz,
                    Math.floorMod(180+(int)Math.round(Math.toDegrees(rotation)),360),
                    entry.id(),1.82,1.00,.21,255,true,
                    renderWidth,renderHeight,focal);
            }catch(RuntimeException badArt){
                // Diagnostic catalog will explicitly show MISSING; keep
                // the exhibit empty rather than pretending to have its art.
            }
        }
        PsxPipeline.finishFrame(pixels,renderWidth,renderHeight,psxPreset);
        applyGraphicsEffects(clock);
    }
    /**
     * Reusable, physically stacked DEV gallery for a 72-entry review wing.
     * The original six-stand drawDevAssetRoom remains available to old screenshots,
     * topology probes and narrow reproducible single-model captures.
     *
     * Draw all three real floor decks, all four bay boundaries per floor and
     * every inspection stand. Decode only meshes on the camera's current floor
     * within the near-bay envelope; moving Q/E through the lift void or using
     * floor buttons reveals the next floor without a gameplay scene transition.
     */
    public void drawDevAssetGallery(List<DevAssetReviewCatalog.Entry> wing,
                                    double clock,double rotation){
        Objects.requireNonNull(wing,"gallery wing");
        if(wing.size()>DevAssetGalleryLayout.SLOTS_PER_WING)
            throw new IllegalArgumentException("Gallery wing exceeds 72 exhibits");
        paintSky(clock);
        Arrays.fill(depths,Double.POSITIVE_INFINITY);
        environmentLight=1.33;
        weatherLightScale=1;
        fogDensity=0;
        List<Face> stage=new ArrayList<>();
        final double height=DevAssetGalleryLayout.FLOOR_HEIGHT_M;
        final double back=71.0;
        // The three solid decks actually occupy different world-space Y levels.
        // A 3x4 metre side lift void is open through both upper floors, so the
        // existing free-flight camera can move between floors. Entry buttons
        // additionally provide direct, reliable floor navigation.
        for(int floor=0;floor<DevAssetGalleryLayout.FLOORS;floor++){
            double fy=DevAssetGalleryLayout.floorY(floor);
            int slab=floor%2==0?0xa7aab0:0x9da3aa;
            if(floor==0){
                box(stage,-11,fy-.37,-11,22,.34,82,slab);
            }else{
                box(stage,-11,fy-.37,-11,18.5,.34,82,slab);
                box(stage,10.5,fy-.37,-11,.5,.34,82,slab);
                box(stage,7.5,fy-.37,-11,3,.34,9,slab);
                box(stage,7.5,fy-.37,2,3,.34,back-2,slab);
            }
            for(int bay=0;bay<DevAssetGalleryLayout.BAYS_PER_FLOOR;bay++){
                for(int j=0;j<DevAssetGalleryLayout.SLOTS_PER_BAY;j++){
                    double px=DevAssetGalleryLayout.standX(j);
                    double pz=DevAssetGalleryLayout.standZ(bay,j);
                    box(stage,px-1.18,fy-.03,pz-1.14,2.36,.23,2.28,
                        j%2==0?0xb9bcc2:0xaeb4be);
                    box(stage,px-1.22,fy-.05,pz-1.18,2.44,.055,2.36,
                        0xb2a68e);
                }
                // Visible bay divisions without blocking walking routes.
                if(bay>0)
                    box(stage,-9.6,fy-.016,bay*DevAssetGalleryLayout.BAY_DEPTH_M-.06,
                        17.0,.035,.12,0x9e8b65);
            }
            // Coloured stair/lift landing cues are real static inspection
            // surfaces only: no collision, fake lift animation, or save format.
            box(stage,7.4,fy-.01,-2.04,3.25,.055,.09,0xbbaa80);
            box(stage,7.4,fy-.01,2.02,3.25,.055,.09,0xbbaa80);
            box(stage,7.42,fy-.01,-2.0,.09,.055,4,0xbbaa80);
            if(floor>0){
                for(double zMarker:new double[]{-1.97,1.97}){
                    box(stage,7.43,fy+.44,zMarker,.10,.88,.07,0x657480);
                }
            }
            // Distinctly readable physical level bands at the walls.
            box(stage,-10.98,fy+.36,-10.85,.065,.11,81.6,
                floor==0?0x8ba6bd:floor==1?0x9bb391:0xc5a78a);
        }
        // Single enclosing hall, three storeys tall. Bay geometry has no
        // per-page fake replacement wall and remains viewable by free flight.
        box(stage,-11,-.37,-11,.28,height*DevAssetGalleryLayout.FLOORS+.32,82,0xbebfbe);
        box(stage,10.72,-.37,-11,.28,height*DevAssetGalleryLayout.FLOORS+.32,82,0xbebfbe);
        box(stage,-11,-.37,70.72,22,height*DevAssetGalleryLayout.FLOORS+.32,.28,0xd3d2d0);
        box(stage,-11,height*DevAssetGalleryLayout.FLOORS-.03,-11,
            22,.18,82,0xe5e3dd);
        final int visibleFloor=DevAssetGalleryLayout.floorAtEye(eyeHeight);
        // Cull by floor and bay distance before decoding a potentially large
        // imported texture/model. All 72 contact locations remain physically
        // present, while no more than nearby models are submitted per frame.
        for(int i=0;i<wing.size();i++){
            var address=DevAssetGalleryLayout.address(i);
            if(address.floor()!=visibleFloor)continue;
            double px=DevAssetGalleryLayout.standX(address.slot());
            double pz=DevAssetGalleryLayout.standZ(address.bay(),address.slot());
            if(Math.abs(pz-z)>DevAssetGalleryLayout.MODEL_RADIUS_M)continue;
            var entry=wing.get(i);
            if(entry.sprite())continue;
            double fy=DevAssetGalleryLayout.floorY(address.floor());
            try{
                GlbProps.Model model=devReviewModel(entry);
                double[] bounds=devAssetBounds(model);
                double span=Math.max(bounds[3],Math.max(bounds[4],bounds[5]));
                if(!Double.isFinite(span)||span<=0)
                    throw new IllegalStateException("Invalid source dimensions");
                double scale=Math.min(22,Math.min(
                    2.0/Math.max(.0001,Math.max(bounds[3],bounds[5])),
                    2.15/Math.max(.0001,bounds[4])));
                double cx=bounds[0]*scale,cz=bounds[2]*scale;
                double mx=px-(cx*Math.cos(rotation)-cz*Math.sin(rotation));
                double mz=pz-(cx*Math.sin(rotation)+cz*Math.cos(rotation));
                imported(stage,entry.id(),model,mx,fy+.2-bounds[1]*scale,mz,
                    scale,scale,scale,rotation);
            }catch(RuntimeException badMesh){
                box(stage,px-.5,fy+.25,pz-.5,1,.12,1,0x90202b);
            }
        }
        for(Face f:stage){
            if(!faceInFrustum(f))continue;
            var clipped=clip(new Vertex(camera(f.a),f.au,f.av),
                new Vertex(camera(f.b),f.bu,f.bv),
                new Vertex(camera(f.c),f.cu,f.cv));
            for(int k=1;k+1<clipped.size();k++)
                triangle(clipped.get(0),clipped.get(k),clipped.get(k+1),
                    f.color,f.material,1.12);
        }
        for(int i=0;i<wing.size();i++){
            var address=DevAssetGalleryLayout.address(i);
            if(address.floor()!=visibleFloor)continue;
            double pz=DevAssetGalleryLayout.standZ(address.bay(),address.slot());
            if(Math.abs(pz-z)>DevAssetGalleryLayout.MODEL_RADIUS_M)continue;
            var entry=wing.get(i);
            if(!entry.sprite())continue;
            double px=DevAssetGalleryLayout.standX(address.slot());
            double ground=DevAssetGalleryLayout.floorY(address.floor());
            try{
                // DirectionalSprites uses a 1.62m camera origin internally;
                // compensate for the DEV camera's actual absolute eye height.
                double elevation=ground+.21-(eyeHeight-1.62);
                DirectionalSprites.draw(pixels,depths,x,z,yaw,pitch,px,pz,
                    Math.floorMod(180+(int)Math.round(Math.toDegrees(rotation)),360),
                    entry.id(),1.82,1.00,elevation,255,true,
                    renderWidth,renderHeight,focal);
            }catch(RuntimeException badArt){
                // Preserve the real missing-art warning rather than inventing a sprite.
            }
        }
        PsxPipeline.finishFrame(pixels,renderWidth,renderHeight,psxPreset);
        applyGraphicsEffects(clock);
    }

    private static GlbProps.Model devReviewModel(DevAssetReviewCatalog.Entry entry){
        try{
            return entry.kind()==DevAssetReviewCatalog.Kind.SOURCE_ONLY
                ?DevAssetReviewCatalog.sourceModel(entry.id())
                :GlbProps.model(entry.id());
        }catch(java.io.IOException unavailable){
            throw new IllegalStateException("Review source unavailable: "+entry.id(),unavailable);
        }
    }
    private static double[] devAssetBounds(GlbProps.Model model){
        double loX=Double.POSITIVE_INFINITY,loY=loX,loZ=loX;
        double hiX=Double.NEGATIVE_INFINITY,hiY=hiX,hiZ=hiX;
        for(var t:model.triangles())for(var v:new GlbProps.Vertex[]{t.a(),t.b(),t.c()}){
            loX=Math.min(loX,v.x());hiX=Math.max(hiX,v.x());
            loY=Math.min(loY,v.y());hiY=Math.max(hiY,v.y());
            loZ=Math.min(loZ,v.z());hiZ=Math.max(hiZ,v.z());
        }
        if(!Double.isFinite(loX))throw new IllegalArgumentException("Invalid review model bounds");
        return new double[]{(loX+hiX)*.5,loY,(loZ+hiZ)*.5,hiX-loX,hiY-loY,hiZ-loZ};
    }
    public static double devAssetX(int index){
        if(index<0||index>=6)throw new IllegalArgumentException("review exhibit index");
        return (index%3-1)*4.6;
    }
    public static double devAssetZ(int index){
        if(index<0||index>=6)throw new IllegalArgumentException("review exhibit index");
        return index/3==0?4.5:10.5;
    }

}
