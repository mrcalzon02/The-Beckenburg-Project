package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

final class ParishMusicArchiveReview {
    private static final HouseMap.Site SITE=HouseMap.Site.CHURCH;
    private static final String PROPERTY=ParishNativeLevel.MUSIC_ARCHIVE_PROPERTY;
    private static final String PRIOR="12966e3e8f1f75d941eb0da6cffb5a49b27d3fad7d3be4d68e78333fbd2397b6-0174b45490207b1a";
    private static final String FIT="b334b7383204d24e097ab9d12d33153aeecd81c8a197a7cf232463bf5fbc60ac-83e48f50d0b9c1e9";
    private static final double[] POSTURES={HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT};
    private record Shot(String name,Vec stance,Vec focus) {}

    public static void main(String[] args) throws Exception {
        require(args.length==2,"ParishMusicArchiveReview <output> <signed-packet>");
        var output=Files.createDirectories(Path.of(args[0]));
        var packet=Path.of(args[1]);
        for(var name:List.of("parish-music-archive.glb","parish-music-archive.hcs2","runtime-input.tsv","source-hashes.tsv")) {
            var entry=ParishNativeLevel.class.getResource("/org/beckenburg/sites/church/music-archive/"+name);
            require(entry!=null&&entry.getProtocol().equals("jar"),"Missing exact music archive resource "+name);
            try(var bytes=entry.openStream()){
                require(Arrays.equals(bytes.readAllBytes(),Files.readAllBytes(packet.resolve(name))),"Wrong package member "+name);
            }
        }
        System.clearProperty(PROPERTY);
        System.clearProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY);
        var ordinary=new HouseMap(SITE);
        require(ordinary.nativeSite()&&ordinary.valid()&&ordinary.level().revision().equals(FIT),
                "Ordinary Parish missed the signed music archive");
        System.setProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY,"true");
        var prior=new HouseMap(SITE);
        require(prior.level().revision().equals(PRIOR),"Wrong signed devotional source");
        System.setProperty(PROPERTY,"true");
        var fitted=new HouseMap(SITE);
        require(fitted.nativeSite() && fitted.valid() && RitualSites.valid(fitted)
            && fitted.level().revision().equals(FIT)
            && HouseMap.forNetworkRevision(SITE,fitted.level().revision()).nativeInvestigation()==fitted.nativeInvestigation(),
            "No package-selected revision-bound Parish archive");
        require(prior.level().rooms().equals(fitted.level().rooms())
            && prior.level().portals().equals(fitted.level().portals())
            && prior.level().dock().equals(fitted.level().dock()) && prior.level().water().equals(fitted.level().water())
            && prior.level().sounds().equals(fitted.level().sounds())
            && prior.level().sockets().stream().filter(s->!s.type().equals("native_scene")).toList()
                .equals(fitted.level().sockets().stream().filter(s->!s.type().equals("native_scene")).toList())
            && prior.nativeInvestigation().spaces().equals(fitted.nativeInvestigation().spaces())
            && prior.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                .equals(fitted.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
            "Archive changed an existing schedule, vault or gameplay service");
        require(fitted.nativeInvestigation().physics().componentCount()
                ==prior.nativeInvestigation().physics().componentCount()+5,"Expected five fitted music archive components");
        var stairs=route(packet.resolve("runtime-input.tsv"),"L33",prior.nativeInvestigation().physics());
        for(var map:List.of(prior,fitted)){
            reviewUpper(map,stairs);
            confessional(map);
        }
        inspectWorkingFaces(prior,fitted);
        for(var shot:List.of(
            new Shot("music-archive-from-entry",new Vec(29.92,3,28.16),new Vec(32.67,3.72,27.10)),
            new Shot("music-archive-working-score",new Vec(31.41,3,27.90),new Vec(32.03,3.70,26.88)),
            new Shot("music-archive-cabinet",new Vec(32.52,3,29.00),new Vec(33.50,4.22,28.85)))) {
            capture(prior,shot,output.resolve(shot.name()+"-before.png"));
            capture(fitted,shot,output.resolve(shot.name()+"-fitted.png"));
        }
        System.clearProperty(PROPERTY);
        require(HouseMap.forNetworkRevision(SITE,PRIOR).nativeInvestigation()==prior.nativeInvestigation(),
                "Previous devotional named revision changed");
        System.clearProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY);
        require(new HouseMap(SITE).nativeInvestigation()==fitted.nativeInvestigation(),
                "Ordinary Parish disagrees with the named music archive geometry");
        System.out.println("PARISH "+prior.level().revision()+" -> "+fitted.level().revision()
                +" physics "+fitted.nativeInvestigation().physics().sha256());
    }

    private static List<Vec> route(Path input,String name,AuthoredSitePhysics physics) throws Exception {
        var result=new ArrayList<Vec>();
        for(String row:Files.readAllLines(input)){
            String[] field=row.split("\t");
            if(!field[0].equals("POINT")||!field[4].equals(name))continue;
            double x=Double.parseDouble(field[1]),datum=Double.parseDouble(field[2]),z=Double.parseDouble(field[3]);
            var support=physics.support(x,z,datum,.24);
            require(support!=null,"Missing signed choir stair landing");
            result.add(new Vec(x,support.y(),z));
        }
        require(result.size()==6,"Expected original complete choir stair approach");
        return result;
    }

    private static void reviewUpper(HouseMap map,List<Vec> stairs){
        for(int id:new int[]{1501,1504,1505,1506}){
            var spec=map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec)
                .filter(d->d.portal().id()==id).findFirst().orElseThrow();
            var p=spec.portal();
            require(!map.doorOpen(id),"Inherited service door did not start closed");
            var from=new Vec(p.x()-.55,p.y()+1.2,p.z());
            var to=new Vec(p.x()+.55,p.y()+1.2,p.z());
            require(!map.clearLineOfSight(from.x(),from.y(),from.z(),to.x(),to.y(),to.z()),"Inherited closed door lost physical trim or leaf");
            map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
            require(map.doorOpen(id),"Native hinged service door did not open");
            both(map,List.of(new Vec(p.x()-.60,3,p.z()),new Vec(p.x()+.60,3,p.z())),"door "+id);
        }
        both(map,stairs,"signed choir stair");
        var hall=List.of(new Vec(19.5,3,33.1),new Vec(22.5,3,33.1),new Vec(25.45,3,32.7),
                new Vec(27.5,3,32.7),new Vec(27.8,3,28),new Vec(30.65,3,28));
        both(map,hall,"choir to archive");
        both(map,List.of(new Vec(30.65,3,28),new Vec(31.27,3,27.59),new Vec(32.1,3,27.59)),"score work stance");
        both(map,List.of(new Vec(30.65,3,28),new Vec(31.27,3,28.67),new Vec(32.61,3,28.90)),"folio storage stance");
        both(map,List.of(new Vec(27.8,3,28),new Vec(27.75,3,32),new Vec(29.65,3,32),new Vec(31.3,3,32)),
                "position in organ service room");
        System.out.println("PASS original choir stair, four working interior doors, archive and organ-service paths, and two working positions in both postures");
    }

    private static void confessional(HouseMap map){
        var pocket=map.level().socket("hide",3);
        require(LevelClosets.confessional(pocket),"Original devotional confessional absent");
        var inside=LevelClosets.world(pocket,0,0,0);
        var aisle=LevelClosets.world(pocket,0,0,.75);
        both(map,List.of(new Vec(16,0,22),new Vec(15.05,0,20),new Vec(14,0,20),new Vec(13.2,0,20),
                new Vec(12.55,0,20),new Vec(12.55,0,19.10),inside),"inherited L09 and confessional tuck");
        for(double x:new double[]{11.05,11.65,12.10}){
            require(!map.nativeInvestigation().physics().clearSight(new Vec(x,1.62,20.22),
                    new Vec(inside.x(),inside.y()+HunterPosture.STANDING_EYE,inside.z())),"Confessional ceased obstructing eye line");
        }
        var session=new InvestigationSession(map,InvestigationSession.Role.CLERIC,42);
        map.configureHiding(100);
        require(!session.toggleHide(aisle.x(),aisle.y(),aisle.z())&&session.toggleHide(inside.x(),inside.y(),inside.z())
                &&session.hidden()&&session.toggleHide(inside.x(),inside.y(),inside.z())&&!session.hidden(),
                "Inherited confessional hiding/reveal changed");
        System.out.println("PASS inherited confessional entry and exit, three occlusion controls, aisle rejection and actual hide/reveal");
    }

    private static void inspectWorkingFaces(HouseMap prior,HouseMap fitted){
        var physics=fitted.nativeInvestigation().physics();
        require(prior.traversable(33.55,3,28.85)&&!fitted.traversable(33.55,3,28.85),"Cabinet body is absent");
        hit(physics,new Vec(31.96,4.0,26.88),new Vec(31.96,3.705,26.88),"open working score");
        hit(physics,new Vec(32.65,4.0,26.96),new Vec(32.65,3.705,26.96),"spare bound folio");
        hit(physics,new Vec(32.61,4.643,28.85),new Vec(33.60,4.643,28.85),"folio cabinet");
        for(var foot:List.of(new Vec(31.50,3,26.71),new Vec(32.65,3,27.08),new Vec(32.12,3,28.14),
                             new Vec(33.54,3,28.42),new Vec(33.54,3,29.27))){
            var slab=physics.support(foot.x(),foot.z(),3,.003);
            require(slab!=null&&Math.abs(slab.y()-3)<.0001,"Missing score room floor bearing "+foot);
        }
        System.out.println("PASS native desk and storage bearings, cabinet working-side contact, and both fitted books on original indexed desk");
    }

    private static void hit(AuthoredSitePhysics physics,Vec from,Vec to,String name){
        var hit=physics.firstOpticalHit(from,to);
        require(hit!=null&&hit.component().contains(name),"No actual optical contact "+name+" "+hit);
    }

    private static void both(HouseMap map,List<Vec> route,String name){
        var reverse=new ArrayList<>(route);
        Collections.reverse(reverse);
        for(double height:POSTURES){
            walk(map,route,height,name);
            walk(map,reverse,height,name+" return");
        }
    }

    private static void walk(HouseMap map,List<Vec> route,double height,String name){
        Vec at=route.get(0);
        require(map.traversable(at.x(),at.y(),at.z(),height),"Unsupported route start "+name+" "+at);
        for(var to:route.subList(1,route.size())){
            var from=at;
            int steps=Math.max(1,(int)Math.ceil(Math.hypot(to.x()-from.x(),to.z()-from.z())/.12));
            for(int i=1;i<=steps;i++){
                double t=i/(double)steps;
                var candidate=map.resolveMove(at,from.x()+(to.x()-from.x())*t,from.z()+(to.z()-from.z())*t,height);
                require(candidate!=null&&Math.hypot(candidate.x()-(from.x()+(to.x()-from.x())*t),
                    candidate.z()-(from.z()+(to.z()-from.z())*t))<.08,"Blocked route "+name+" at "+at+" towards "+to);
                require(map.roomAt(candidate.x(),candidate.y(),candidate.z())>=0,"Lost owner "+name);
                at=candidate;
            }
            require(Math.abs(at.y()-to.y())<.05,"Wrong support height "+name+" at "+at);
        }
    }

    private static void capture(HouseMap map,Shot shot,Path output) throws Exception {
        var p=shot.stance();
        var at=shot.focus();
        require(map.roomAt(p.x(),3,p.z())==9&&map.traversable(p.x(),3,p.z()),"No real standing camera "+shot);
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=p.x();renderer.z=p.z();renderer.eyeHeight=3+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(at.x()-p.x(),at.z()-p.z());
        renderer.pitch=Math.atan2(at.y()-renderer.eyeHeight,Math.hypot(at.x()-p.x(),at.z()-p.z()));
        renderer.lamp=true;renderer.setLampHardware(EquipmentTiers.Tier.III,false);renderer.environmentLight=1.3;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",output.toFile()),"No PNG encoder");
    }

    private static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
}
