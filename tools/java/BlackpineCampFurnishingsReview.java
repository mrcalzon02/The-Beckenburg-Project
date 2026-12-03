package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Prop;
import org.beckenburg.LevelDefinition.Vec;

final class BlackpineCampFurnishingsReview {
    private static final HouseMap.Site SITE=HouseMap.Site.BLACKPINE;
    private record Shot(String label,int room,double x,double z,double tx,double ty,double tz) {}

    public static void main(String[] args) throws Exception {
        require(args.length==2,"BlackpineCampFurnishingsReview <output> <signed-offcut.glb>");
        var output=Files.createDirectories(Path.of(args[0]));
        var model="/org/beckenburg/models/"+BlackpineCampFurnishings.OFFCUTS+".glb";
        var modelResource=BlackpineCampFurnishings.class.getResource(model);
        require(modelResource!=null && modelResource.getProtocol().equals("jar"),"Signed ordinary Blackpine model is missing");
        try(var input=modelResource.openStream()) {
            require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(Path.of(args[1]))),"Packaged timber source changed");
        }
        System.clearProperty(BlackpineCampFurnishings.REVIEW_PROPERTY);
        var before=new HouseMap(SITE);
        System.setProperty(BlackpineCampFurnishings.REVIEW_PROPERTY,"true");
        var fit=new HouseMap(SITE);
        require(!fit.level().revision().equals(before.level().revision()) &&
            HouseMap.forNetworkRevision(SITE,fit.level().revision()).level().equals(fit.level()),"Named furnished revision must dispatch to network clients");
        System.clearProperty(BlackpineCampFurnishings.REVIEW_PROPERTY);
        require(HouseMap.forNetworkRevision(SITE,before.level().revision()).level().equals(before.level()),"Prior Blackpine revision changed");
        var prior=before.level(); var current=fit.level();
        require(fit.valid() && RitualSites.valid(fit) && prior.rooms().equals(current.rooms())
            && prior.portals().equals(current.portals()) && prior.voids().equals(current.voids())
            && prior.stairs().equals(current.stairs()) && prior.dock().equals(current.dock())
            && prior.water().equals(current.water()) && prior.sounds().equals(current.sounds()),"Architectural authority changed");
        require(prior.sockets().stream().filter(s->!s.style().equals("SERVICE")).toList()
            .equals(current.sockets().stream().filter(s->!s.style().equals("SERVICE")).toList()),"Other story/electrical/ritual sockets changed");
        for(String seat:List.of(BlackpineCampFurnishings.CHAIR,BlackpineCampFurnishings.BENCH)) frontOfSeat(seat);
        int deskCount=0;
        for(int room:BlackpineCampFurnishings.DESKS) {
            var old=prop(before,room,BlackpineCampFurnishings.CHAIR);
            var chair=prop(fit,room,BlackpineCampFurnishings.CHAIR);
            var table=prop(fit,room,BlackpineCampFurnishings.TABLE);
            require(faces(old,table)<-.75 && faces(chair,table)>.75,"Incorrect actual seat front in room "+room);
            require(close(prior.floorY(room),chair.y()),"Chair lost floor support in room "+room);
            // Use either side of the seat. The front enters the real tabletop footprint.
            aisle(fit,room,chair.x(),chair.z(),.61,.60);
            deskCount++;
        }
        var hall=current.props().stream().filter(p->p.room()==2 && p.mesh().equals(BlackpineCampFurnishings.TABLE)).toList();
        var benches=current.props().stream().filter(p->p.room()==2 && p.mesh().equals(BlackpineCampFurnishings.BENCH)).toList();
        require(hall.size()==2 && benches.size()==4,"Incomplete crew meal seating");
        for(var bench:benches) {
            var table=nearest(hall,bench);
            require(faces(bench,table)>.95 && close(bench.y(),current.floorY(2)),"Crew seating faces away or floats");
            require(Math.abs(table.z()-bench.z())-.55-.34>.035,"Bench intersects table");
            aisle(fit,2,bench.x(),bench.z(),1.20,0);
        }
        auditRiteAndRoutes(before,fit);
        var crate=prop(fit,8,"wooden_crate_1");
        var oldService=prop(before,8,"level_trace_records");
        var service=prop(fit,8,"level_trace_records");
        var bench=prop(fit,8,"level_work_repair_bench");
        require(close(oldService.y()-top(crate,oldService.x(),oldService.z()),.970),"Initial service support gap changed");
        require(close(service.y()-top(bench,service.x(),service.z()),.001),"Incorrect measured repair bench bearing");
        support(bench,service);
        for(var thing:current.props().stream().filter(p->p.room()==2&&Set.of("plate_mp_1","level_loose_mug_worn","level_loose_tin_worn").contains(p.mesh())).toList())
            support(nearest(hall,thing),thing);
        var counter=prop(fit,3,"level_kitchen_counter");
        var oldPlate=prop(before,3,"plate_mp_1");
        var plate=prop(fit,3,"plate_mp_1");
        double oldPlateGap=oldPlate.y()-top(counter,oldPlate.x(),oldPlate.z());
        System.out.println("Measured plate-centre gap over old sink support "+oldPlateGap+" m");
        require(oldPlateGap>.025,"Old plate no longer overlaps sink bowl");
        support(prop(fit,3,BlackpineCampFurnishings.TABLE),plate);
        actualServiceFocus(fit,service);
        auditRainBarrels(before,fit);
        auditOffcuts(before,fit,BlackpineCampFurnishings.OFFCUTS);
        for(var shot:List.of(
            new Shot("mess-seating",2,17.40,43.65,20.55,.86,42.90),
            new Shot("mess-near",2,17.31,38.95,19.73,.89,37.73),
            new Shot("mill-office",1,43.82,41.35,42.04,.92,39.88),
            new Shot("foreman-cabin",6,27.98,14.52,26.13,.86,13.72),
            new Shot("kitchen-prep",3,17.25,32.20,15.64,.88,31.62),
            new Shot("repair-service",8,47.30,48.2,47.00,.91,46.88),
            new Shot("timber-offcuts",10,58.86,24.38,60.73,.15,25.15),
            new Shot("mess-rainwater-exterior",12,23.30,47.75,21.36,1.08,46.40))) {
            capture(before,shot,output.resolve(shot.label()+"-before.png"));
            capture(fit,shot,output.resolve(shot.label()+"-fitted.png"));
        }
        System.out.println("PASS "+deskCount+" measured desk fronts, four meal benches, supported exact tabletop and workbench contacts");
        System.out.println("BLACKPINE CAMP PROOF "+before.level().revision()+" -> "+fit.level().revision());
    }

    private static void frontOfSeat(String model) {
        double highBack=Double.NEGATIVE_INFINITY,nose=Double.NEGATIVE_INFINITY;
        for(var t:GlbProps.model(model).triangles())for(var v:List.of(t.a(),t.b(),t.c())) {
            if(v.y()>.70)highBack=Math.max(highBack,v.z());
            if(v.y()>.4 && v.y()<.51)nose=Math.max(nose,v.z());
        }
        require(highBack<-.16 && nose>.23,model+" source mesh axes shifted "+highBack+", "+nose);
    }

    private static double faces(Prop seat,Prop table) {
        double dx=table.x()-seat.x(),dz=table.z()-seat.z();
        return (-Math.sin(seat.yaw())*dx+Math.cos(seat.yaw())*dz)/Math.hypot(dx,dz);
    }

    private static void aisle(HouseMap map,int room,double x,double z,double offset,double dz) {
        double y=map.floorY(room);
        for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
            boolean left=map.traversable(x-offset,y,z+dz,h),right=map.traversable(x+offset,y,z+dz,h);
            require(left||right,"No approach in room "+room+" at "+x+", "+z);
        }
    }

    private static void auditRiteAndRoutes(HouseMap before,HouseMap fitted) {
        var old=RitualSites.site(before,GhostIdentity.Rite.ABSOLUTION);
        int samples=0;
        for(double dx=-1.95;dx<2;dx+=.15)for(double dz=-1.95;dz<2;dz+=.15) {
            if(Math.hypot(dx,dz)>1.95)continue;
            for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                require(before.traversable(old.x()+dx,old.y(),old.z()+dz,h)==fitted.traversable(old.x()+dx,old.y(),old.z()+dz,h),
                    "Furnishing disturbed defended rite at "+dx+", "+dz);
                samples++;
            }
        }
        var doors=fitted.level().portalsFrom(2).stream().filter(p->p.door()).map(p->p.id()).collect(java.util.stream.Collectors.toSet());
        for(int id:doors) {
            before.toggleDoor(id,System.nanoTime()-1_000_000_000L);
            fitted.toggleDoor(id,System.nanoTime()-1_000_000_000L);
        }
        for(double z=36.16;z<45.85;z+=.12)for(double x:new double[]{17.83,18.0,18.17})
            for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                require(before.traversable(x,old.y(),z,h) && fitted.traversable(x,old.y(),z,h),"Lost mess throughway at "+x+", "+z);
                samples++;
            }
        System.out.println("PASS "+samples+" defended rite and common throughway posture controls");
    }

    private static Prop nearest(List<Prop> props,Prop target) {
        return props.stream().min(java.util.Comparator.comparingDouble(p->Math.hypot(p.x()-target.x(),p.z()-target.z()))).orElseThrow();
    }

    private static Prop prop(HouseMap map,int room,String mesh) {
        return map.level().props().stream().filter(p->p.room()==room&&p.mesh().equals(mesh)).findFirst().orElseThrow();
    }

    private static void support(Prop furniture,Prop supported) {
        var raw=SceneRenderer.castleBounds(supported.mesh());
        double c=Math.cos(supported.yaw()),s=Math.sin(supported.yaw());
        for(double x:new double[]{raw[0]-raw[3]*.28,raw[0]+raw[3]*.28})
            for(double z:new double[]{raw[2]-raw[5]*.28,raw[2]+raw[5]*.28}) {
            double y=top(furniture,supported.x()+x*c-z*s,supported.z()+x*s+z*c);
            require(Math.abs(supported.y()-y)<.012,"Unsupported "+supported.mesh()+" on "+furniture.mesh()+" at "+x+", "+z+" height="+y);
        }
    }

    private static double top(Prop prop,double x,double z) {
        double c=Math.cos(prop.yaw()),s=Math.sin(prop.yaw()),dx=x-prop.x(),dz=z-prop.z();
        double lx=(dx*c+dz*s)/prop.scale(),lz=(-dx*s+dz*c)/prop.scale();
        double high=Double.NEGATIVE_INFINITY;
        for(var t:GlbProps.model(prop.mesh()).triangles()) {
            var a=t.a();var b=t.b();var d=t.c();
            double det=(b.x()-a.x())*(d.z()-a.z())-(b.z()-a.z())*(d.x()-a.x());
            if(Math.abs(det)<1e-12)continue;
            double u=((lx-a.x())*(d.z()-a.z())-(lz-a.z())*(d.x()-a.x()))/det;
            double v=((b.x()-a.x())*(lz-a.z())-(b.z()-a.z())*(lx-a.x()))/det;
            if(u>=-1e-6 && v>=-1e-6 && u+v<=1.000001) high=Math.max(high,a.y()+u*(b.y()-a.y())+v*(d.y()-a.y()));
        }
        return prop.y()+high*prop.scale();
    }

    private static void actualServiceFocus(HouseMap map,Prop service) {
        int success=0;
        for(double x=46.35;x<47.75;x+=.1)for(double z=47.5;z<=48.7;z+=.1)for(boolean crouch:new boolean[]{false,true}) {
            double y=map.floorY(8),eye=HunterPosture.eye(crouch);
            if(!map.traversable(x,y,z,crouch?HunterPosture.CROUCH_HEIGHT:HunterPosture.STANDING_HEIGHT))continue;
            double dx=service.x()-x,dz=service.z()-z;
            double pitch=Math.atan2(service.y()+.035-y-eye,Math.hypot(dx,dz));
            var observer=new LooseClutter.Observer(0,x,y,z,Math.atan2(dx,dz),pitch,true,eye);
            var hit=InteractionFocus.pick(map,observer,List.of());
            if(hit!=null && hit.id().equals("STORY_SERVICE"))success++;
        }
        require(success>4,"No reliable aim/reach to exact SERVICE story target");
        System.out.println("PASS SERVICE story mesh selected from "+success+" valid standing/crouched probes");
    }

    private static void auditRainBarrels(HouseMap before,HouseMap after) {
        var original=before.level().props().stream().filter(p->p.mesh().equals("level_camp_rainbarrel")).toList();
        var moved=after.level().props().stream().filter(p->p.mesh().equals("level_camp_rainbarrel")).toList();
        require(original.size()==3 && moved.size()==3,"Unexpected rainwater asset count");
        for(int i=0;i<moved.size();i++) {
            var stock=original.get(i); var barrel=moved.get(i);
            var interior=before.level().rooms().stream().filter(r->!r.outside() && r.contains(stock.x(),stock.y(),stock.z())).findFirst().orElseThrow();
            require(barrel.z()-.38>interior.z1()+LevelDefinition.WALL_HALF_THICKNESS-.001,"Rain barrel still pierces " +interior.name());
            for(double dx:new double[]{-.23,0,.23}) for(double dz:new double[]{-.23,0,.23})
                require(Math.abs(after.terrain().height(barrel.x()+dx,barrel.z()+dz)-barrel.y())<.045,"Rain barrel off exterior footing");
            for(double offset:new double[]{-.24,0,.24}) {
                double x=barrel.x()+offset,z=barrel.z()+.80,y=after.terrain().height(x,z);
                require(after.traversable(x,y,z) && after.traversable(x,y,z,HunterPosture.CROUCH_HEIGHT),"No tap-side approach");
            }
        }
        System.out.println("PASS three rain barrels clear the wall shell and retain supported exterior tap approaches");
    }

    private static void auditOffcuts(HouseMap before,HouseMap after,String model) {
        var prop=prop(after,10,model);
        var shape=GlbProps.model(prop.mesh()).triangles();
        var bounds=SceneRenderer.castleBounds(prop.mesh());
        require(shape.size()==84 && close(bounds[1],0) && close(bounds[4],.24)
            && close(prop.y(),after.floorY(10)),"Offcut model missing or not supported");
        require(shape.stream().map(t->GlbProps.materialName(t.material())).distinct().count()==2,"Missing timber side and cut-end finish");
        int samples=0;
        for(double x=56.16;x<61.84;x+=.105)for(double z:new double[]{22.78,23,23.22})
            for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                require(before.traversable(x,prop.y(),z,h)==after.traversable(x,prop.y(),z,h),"Timber stock obstructs its throughway");
                samples++;
            }
        System.out.println("PASS grounded Blackpine offcut model, both material regions and "+samples+" clear stockroom route controls");
    }

    private static void capture(HouseMap map,Shot shot,Path output) throws Exception {
        double y=shot.room()==12?map.terrain().height(shot.x(),shot.z()):map.floorY(shot.room());
        require(map.traversable(shot.x(),y,shot.z()),"Camera is obstructed "+shot);
        var render=new SceneRenderer();
        render.setRenderSize(840,560);
        render.setPsxPreset(PsxPipeline.Preset.OFF);
        render.x=shot.x();render.z=shot.z();render.eyeHeight=y+HunterPosture.STANDING_EYE;
        render.yaw=Math.atan2(shot.tx()-shot.x(),shot.tz()-shot.z());
        render.pitch=Math.atan2(y+shot.ty()-render.eyeHeight,Math.hypot(shot.tx()-shot.x(),shot.tz()-shot.z()));
        render.lamp=true;
        render.setLampHardware(EquipmentTiers.Tier.III,false);
        render.environmentLight=1.3;
        render.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(render.image(),"png",output.toFile()),"No PNG output");
    }

    private static boolean close(double a,double b) {return Math.abs(a-b)<.002;}
    private static void require(boolean condition,String message) {if(!condition)throw new AssertionError(message);}
}
