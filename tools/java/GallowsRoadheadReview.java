package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.DefaultPlayerMotion;

/** Reads the Gallows roadhead directly from the selected packaged scene. */
final class GallowsRoadheadReview {
    private static final String REVISION="ec9db9368e0433ff5702ea68c026c76a5f1d0c51c2379dde6a3915f4adefd53a-38616998adde8fae";
    private static final String SOURCE_COLLISION="fb6b83fe7f1ca73f192f4926fe308243fdaa46224e6c43c159bfe98d42eaeb79";
    private static final String FITTED="449c31ca20f8cc641ef808b356144deeb2c21976607edf6b95187310fa837711-38616998adde8fae";
    private static final String FITTED_COLLISION="1e4b55c88bab48bb0fa07f1f6c57d4025ca44f1f58667325aa4fb18acc59b250";
    private static final String RAILWAY="a23b9550e9da1f9d9e60e9d97178e509849848fe1c185c8fbc2a20d5a779b832-38616998adde8fae";
    private static final String TRACK_STORES="a79733566b131b71553e9ad93c96c31910ad26e9a892cbf8cc490367152e20e7-38616998adde8fae";
    private static final HouseMap.Site SITE=HouseMap.Site.GALLOWS;
    private static final double GATE=99.65;

    public static void main(String[] args)throws Exception{
        if(args.length!=2)throw new IllegalArgumentException("GallowsRoadheadReview <output> <signed-packet>");
        var p=Files.createDirectories(Path.of(args[0]));
        var packet=Path.of(args[1]);
        for(var name:List.of("railway-arrival-closure.glb","railway-arrival-closure.hcs2",
                "runtime-input.tsv","door-schedule.tsv","source-hashes.tsv")){
            var entry=GallowsNativeLevel.class.getResource(GallowsNativeLevel.ROADHEAD_DIRECTORY+name);
            check(entry!=null&&entry.getProtocol().equals("jar"),"Missing packaged resource "+name);
            try(var content=entry.openStream()){
                check(Arrays.equals(content.readAllBytes(),Files.readAllBytes(packet.resolve(name))),"Wrong packaged resource "+name);
            }
        }
        for(var property:List.of(GallowsNativeLevel.ROADHEAD_PROPERTY,GallowsNativeLevel.BASELINE_PROPERTY,
                GallowsNativeLevel.TRACK_STORES_PROPERTY,GallowsNativeLevel.FINISH_PROPERTY))
            System.clearProperty(property);
        var ordinary=new HouseMap(SITE);
        check(ordinary.level().revision().equals(FITTED)&&ordinary.nativeInvestigation().physics().sha256().equals(FITTED_COLLISION),
            "Wrong ordinary Gallows");
        check(HouseMap.forNetworkRevision(SITE,FITTED).nativeInvestigation()==ordinary.nativeInvestigation(),
            "Correct ordinary network revision missed fitted roadhead");
        rejectRevision(REVISION);
        rejectRevision(RAILWAY);
        rejectRevision(TRACK_STORES);
        System.setProperty(GallowsNativeLevel.FINISH_PROPERTY,"true");
        var old=new HouseMap(SITE);
        check(HouseMap.forNetworkRevision(SITE,REVISION).nativeInvestigation()==old.nativeInvestigation(),
            "Explicit Site Finishes changed its matching LAN revision");
        rejectRevision(FITTED);
        System.clearProperty(GallowsNativeLevel.FINISH_PROPERTY);
        var s=old.nativeInvestigation();
        check(old.level().revision().equals(REVISION)&&s.physics().sha256().equals(SOURCE_COLLISION),
            "Expected exact explicit Gallows Site Finishes");
        for(var choice:List.of(List.of(GallowsNativeLevel.BASELINE_PROPERTY,RAILWAY),
                List.of(GallowsNativeLevel.TRACK_STORES_PROPERTY,TRACK_STORES),
                List.of(GallowsNativeLevel.FINISH_PROPERTY,REVISION))){
            System.setProperty(choice.get(0),"true");
            check(new HouseMap(SITE).level().revision().equals(choice.get(1)),"Earlier dispatch changed "+choice.get(0));
            System.clearProperty(choice.get(0));
        }
        System.setProperty(GallowsNativeLevel.ROADHEAD_PROPERTY,"true");
        var fitted=new HouseMap(SITE);
        var replacement=fitted.nativeInvestigation();
        check(fitted.level().revision().equals(FITTED)&&replacement.physics().sha256().equals(FITTED_COLLISION),
            "Wrong signed roadhead "+fitted.level().revision());
        check(HouseMap.forNetworkRevision(SITE,FITTED).nativeInvestigation()==replacement,"Correct network revision missed fitted roadhead");
        rejectRevision(REVISION);
        System.setProperty(GallowsNativeLevel.FINISH_PROPERTY,"true");
        System.setProperty(GallowsNativeLevel.BASELINE_PROPERTY,"true");
        System.setProperty(GallowsNativeLevel.TRACK_STORES_PROPERTY,"true");
        check(new HouseMap(SITE).nativeInvestigation()==replacement,"Named roadhead lost cumulative priority");
        for(var property:List.of(GallowsNativeLevel.ROADHEAD_PROPERTY,GallowsNativeLevel.BASELINE_PROPERTY,
                GallowsNativeLevel.TRACK_STORES_PROPERTY,GallowsNativeLevel.FINISH_PROPERTY))
            System.clearProperty(property);
        check(new HouseMap(SITE).nativeInvestigation()==replacement&&ordinary.nativeInvestigation()==replacement,
            "Ordinary and explicit roadhead scenes differ");
        check(fitted.level().rooms().equals(old.level().rooms())&&fitted.level().portals().equals(old.level().portals())
            &&fitted.level().sockets().equals(old.level().sockets())&&fitted.level().dock().equals(old.level().dock())
            &&fitted.level().water().equals(old.level().water())&&fitted.level().sounds().equals(old.level().sounds())
            &&fitted.width()==old.width()&&fitted.height()==old.height()
            &&fitted.level().socket("native_perimeter",13)==null,"Runtime authority or bounds changed");
        check(old.valid()&&fitted.valid()&&RitualSites.valid(old)&&RitualSites.valid(fitted),"Existing case no longer traversable");
        check(s.spaces().equals(replacement.spaces())
            &&s.doors().stream().map(NativeInvestigationDoor::spec).toList()
            .equals(replacement.doors().stream().map(NativeInvestigationDoor::spec).toList()),"Existing doors or spaces changed");
        check(GATE+.8<old.height()-.22,"Gate fell outside airborne world");
        var rows=new ArrayList<>(List.of("check\told\tfitted"));
        rows.add("collision\t"+s.physics().sha256()+"\t"+replacement.physics().sha256());
        rows.add("components\t"+s.physics().componentCount()+"\t"+replacement.physics().componentCount());
        rows.add("map_bounds\t"+old.width()+"/"+old.height()+"\t"+fitted.width()+"/"+fitted.height());
        rows.add("true_native_revision\t"+s.revision()+"\t"+replacement.revision());
        rows.add("packaged_dispatch_and_network\tPASS explicit track stores, baseline, site finishes and revision rejection\tPASS ordinary and named signed roadhead with precedence");
        int rays=0,openGaps=0,upperBars=0,sweeps=0,contacts=0;
        for(int i=0;i<=80;i++){
            double x=33+i*.075;
            Vec a=ground(old,x,98.84),b=ground(old,x,100.42);
            check(HunterPosture.fits(old,a,false)&&HunterPosture.fits(old,b,false)
                &&HunterPosture.fits(fitted,a,false)&&HunterPosture.fits(fitted,b,false),
                "Missing supported two-sided control x="+x);
            for(boolean crouched:new boolean[]{false,true}){
                double h=HunterPosture.height(crouched),eye=HunterPosture.eye(crouched);
                check(old.resolveMove(a,x,b.z(),h)!=null&&old.resolveMove(b,x,a.z(),h)!=null,"Prior supported crossing failed x="+x);
                check(fitted.resolveMove(a,x,b.z(),h)==null&&fitted.resolveMove(b,x,a.z(),h)==null,"Supported gate crossing x="+x);
                sweeps+=2;
                check(old.clearLineOfSight(x,a.y()+eye,a.z(),x,b.y()+eye,b.z()),"Prior control eye ray blocked at "+x);
                boolean opticallyOpen=fitted.clearLineOfSight(x,a.y()+eye,a.z(),x,b.y()+eye,b.z());
                if(crouched){
                    check(!opticallyOpen,"Crouched gate panel optical gap at "+x);
                    rays++;
                }else if(opticallyOpen)openGaps++;
                else upperBars++;
                for(double offset:new double[]{.03,.48,.73,1.02}){
                    var at=ground(old,x,GATE);
                    check(old.airborneClear(x,at.y()+offset,GATE,h)
                        &&!fitted.airborneClear(x,at.y()+offset,GATE,h),"Capsule gate contact absent "+x+"/"+offset);
                    contacts++;
                }
            }
        }
        rows.add("paired_two_way_supported_gate_sweeps\t"+sweeps+" cross\t"+sweeps+" blocked");
        check(openGaps>=38&&upperBars>=18,"Upper grille lacks genuine visible gaps or physical bars "+openGaps+"/"+upperBars);
        rows.add("paired_crouched_eye_rays\t"+rays+" open\t"+rays+" blocked");
        rows.add("paired_standing_grille_rays\t"+(openGaps+upperBars)+" open\t"+openGaps+" visible gaps and "+upperBars+" bars");
        rows.add("paired_low_and_jump_height_capsule_contacts\t"+contacts+" clear\t"+contacts+" blocked");
        for(boolean low:new boolean[]{false,true}){
            int[] baseline=flood(old,low),after=flood(fitted,low);
            check(baseline[1]>20&&after[1]==0,"Grounded return or end run failed "+Arrays.toString(baseline)+" to "+Arrays.toString(after));
            rows.add("supported_grid_"+(low?"crouched":"standing")+"\t"+Arrays.toString(baseline)+"\t"+Arrays.toString(after));
        }
        double priorJump=jump(old),fittedJump=jump(fitted);
        check(priorJump>GATE+.15&&fittedJump>98.99&&fittedJump<GATE-.16,"Wrong actual running jump "+priorJump+" to "+fittedJump);
        rows.add("running_jump_final_z\t"+priorJump+"\t"+fittedJump);
        double priorGhost=ghost(old),fittedGhost=ghost(fitted);
        check(priorGhost>99.5&&fittedGhost>97&&priorGhost-fittedGhost>.65,
            "Wrong authoritative spectral endpoint "+priorGhost+" to "+fittedGhost);
        rows.add("acceptable_spectral_final_z\t"+priorGhost+"\t"+fittedGhost);
        var van0=old.van().spawn(0);
        var van1=fitted.van().spawn(0);
        check(van0.equals(van1)&&new LanWorld(old).body(0).equals(new LanWorld(fitted).body(0)),"Canonical van boarding moved");
        rows.add("canonical_van_spawn\t"+van0+"\t"+van1);
        for(var map:List.of(old,fitted)){
            String mode=map==old?"before":"fitted";
            capture(map,new Vec(29.35,0,96.5),new Vec(35.5,1.22,100),p.resolve(mode+"-road-gate.png"));
            capture(map,new Vec(41.75,0,91.5),new Vec(37.15,.92,98.4),p.resolve(mode+"-van-road.png"));
            capture(map,new Vec(25.8,0,96.3),new Vec(22.7,1.05,98),p.resolve(mode+"-west-return.png"));
            capture(map,new Vec(38.36,0,98.83),new Vec(38.61,1.55,114),p.resolve(mode+"-grille-continuation.png"));
        }
        Files.write(p.resolve("runtime-boundary.tsv"),rows);
        rows.forEach(System.out::println);
    }
    private static void rejectRevision(String revision){
        try{
            HouseMap.forNetworkRevision(SITE,revision);
            throw new AssertionError("Inactive Gallows revision was accepted: "+revision);
        }catch(IllegalArgumentException expected){}
    }
    private static Vec ground(HouseMap map,double x,double z){
        var support=map.nativeInvestigation().physics().support(x,z,0,1.15);
        check(support!=null,"No authored support "+x+"/"+z);
        return new Vec(x,support.y(),z);
    }
    private static int[] flood(HouseMap map,boolean low){
        int width=137,length=49;
        double step=.25,x0=19,z0=95.25;
        var accepted=new Vec[width*length];
        var queue=new ArrayDeque<Integer>();
        int start=9*width+78;
        queue.add(start);
        accepted[start]=ground(map,x0+(start%width)*step,z0+(start/width)*step);
        check(HunterPosture.fits(map,accepted[start],low),"Unusable search start "+accepted[start]);
        int visited=0,beyond=0;
        double height=HunterPosture.height(low);
        while(!queue.isEmpty()){
            int index=queue.remove();
            int ix=index%width,iz=index/width;
            double x=x0+ix*step,z=z0+iz*step;
            Vec from=accepted[index];
            visited++;
            if(z>=103.75)beyond++;
            for(int dx=-1;dx<=1;dx++)for(int dz=-1;dz<=1;dz++){
                int nx=ix+dx,nz=iz+dz;
                if(nx<0||nx>=width||nz<0||nz>=length)continue;
                int next=nz*width+nx;
                if(accepted[next]!=null)continue;
                Vec moved=map.resolveMove(from,x+dx*step,z+dz*step,height);
                if(moved!=null){
                    accepted[next]=moved;
                    queue.add(next);
                }
            }
        }
        return new int[]{visited,beyond};
    }
    private static double jump(HouseMap map){
        double x=37.9,z=98.79;
        Vec feet=ground(map,x,z);
        var motion=new DefaultPlayerMotion();
        var coll=new DefaultPlayerMotion.Collision(){
            public boolean clear(double px,double py,double pz,double h){return map.airborneClear(px,py,pz,h);}
            public double landing(double px,double pz,double from,double to){return map.jumpLanding(px,pz,from,to);}
        };
        motion.jump(x,feet.y(),z,0,4.65,HunterPosture.CROUCH_HEIGHT,coll);
        for(int i=0;i<20&&motion.active();i++)motion.advance(.1,HunterPosture.CROUCH_HEIGHT,coll);
        check(!motion.active()&&map.traversable(motion.x(),motion.y(),motion.z()),"Jump did not land on real ground "+map.nativeInvestigation().physics().sha256()+" active="+motion.active()+" at="+motion.x()+"/"+motion.y()+"/"+motion.z()+" support="+map.groundHeight(motion.x(),motion.z(),13));
        return motion.z();
    }
    private static double ghost(HouseMap map){
        var g=new LanGhostSpatial(map,13);
        int tick=1;
        while(g.pose().x()<41.7&&tick<26)g.step(100,0,tick++);
        for(int i=tick;i<=80;i++){
            try{g.step(0,100,i);}
            catch(IllegalArgumentException blocked){
                check(blocked.getMessage().equals("spectral room boundary; use DRIFT"),blocked.toString());
                break;
            }
        }
        check(g.pose().room()==13,"Spectral owner changed");
        return g.pose().z();
    }
    private static void capture(HouseMap map,Vec assigned,Vec look,Path file)throws Exception{
        var feet=ground(map,assigned.x(),assigned.z());
        check(HunterPosture.fits(map,feet,false),"Capture stance intersects native geometry "+feet);
        var r=new SceneRenderer();
        r.setRenderSize(880,552);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.environmentLight=1.55;
        r.fogDensity=.24;
        r.lamp=false;
        r.weatherModule().setTimeOfDay(.52);
        r.x=feet.x();r.z=feet.z();r.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
        r.yaw=Math.atan2(look.x()-r.x,look.z()-r.z);
        r.pitch=Math.atan2(look.y()-r.eyeHeight,Math.hypot(look.x()-r.x,look.z()-r.z));
        r.renderExactFrame(()->r.drawNetwork(map,List.of(),-1,0));
        check(ImageIO.write(r.image(),"png",file.toFile()),"ImageIO encoder unavailable");
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
}
