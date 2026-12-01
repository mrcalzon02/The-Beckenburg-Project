package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Checks that the two authored reject tins render, have support, and can be handled over TCP. */
final class GreywaterRefuseGameplayReview {
    private static final String PREFIX="GREYWATER_SEAMER_REJECT_TIN_";
    private static final HouseMap.Site CANNERY=HouseMap.Site.GREYWATER;

    public static void main(String[] args)throws Exception{
        boolean ordinary=args.length==2&&args[1].equals("--default");
        if(args.length!=1&&!ordinary)throw new IllegalArgumentException("GreywaterRefuseGameplayReview <output> [--default]");
        var output=Files.createDirectories(Path.of(args[0]));
        if(ordinary){
            require(System.getProperties().stringPropertyNames().stream().noneMatch(key->key.startsWith("beckenburg.review.greywater")),
                "Default dispatch must start without a Greywater review property");
        }else{
            System.clearProperty(GreywaterNativeLevel.REFUSE_PROPERTY);
            System.setProperty(GreywaterNativeLevel.EQUIPMENT_PROPERTY,"true");
            require(new HouseMap(CANNERY).clutter().states().isEmpty(),"The parent already contains reject tins");
            System.setProperty(GreywaterNativeLevel.REFUSE_PROPERTY,"true");
        }
        var model=GlbProps.model(LooseClutter.Kind.FISH_TIN.mesh());
        require(!model.triangles().isEmpty(),"The reject tin mesh is unavailable");
        var actions=new ArrayList<>(List.of("check\tresult"));
        GreywaterInvestigationReview.run(output.resolve("live-route.tsv"),(host,map,scout,lights,feet)->{
            require(map.clutter().states().size()==2,"Expected the two exact authored loose tins");
            var authority=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            var world=(LanWorld)NativeSchoolInteriorReview.field(host,"world");
            feet=NorthwatchDoorRuntime.walk(scout,feet,new Vec(38.5,0,44.0));
            for(String suffix:List.of("A","B"))feet=handleTin(authority,world,scout,feet,PREFIX+suffix,actions);
        });
        var reset=new HouseMap(CANNERY).clutter();
        require(reset.authoredItem(PREFIX+"A").holder()==-1&&reset.authoredItem(PREFIX+"B").holder()==-1,
            "The next case did not reset the table");
        actions.add("reset\tPASS Both exact authored tins return to the table in the next case");
        Files.write(output.resolve("clutter-actions.tsv"),actions);
        System.out.println("PASS two native reject tins, real focus, TCP pickup, rotation and release, and next-case reset");
    }

    private static Vec handleTin(HouseMap map,LanWorld world,Peer scout,Vec feet,String key,List<String> actions)throws Exception{
        var tin=map.clutter().authoredItem(key);
        require(tin!=null&&tin.kind()==LooseClutter.Kind.FISH_TIN&&tin.holder()==-1,"Missing authored tin "+key);
        var bearing=map.nativeInvestigation().physics().support(tin.x(),tin.z(),tin.y()-.045,.006);
        require(bearing!=null&&Math.abs(tin.y()-.045-bearing.y())<.004,"Reject tin does not bear on the table "+key);
        feet=NorthwatchDoorRuntime.walk(scout,feet,new Vec(40.3,0,tin.z()));
        // Use a newly acknowledged pose before aiming at the small tin mesh.
        int marker=210+tin.id();
        scout.client.turn(marker);
        String arrival=scout.awaitMatching(row->row.startsWith("BODY|0|")
            &&Integer.parseInt(LanProtocol.parts(row).get(5))==marker,"body after reaching "+key,5000);
        feet=NativeSchoolInteriorReview.body(arrival);
        var actual=world.body(0);
        require(Math.hypot(actual.x()-feet.x(),actual.z()-feet.z())<.002,"Hunter pose differs from its wire snapshot");
        var resting=map.clutter().authoredItem(key);
        require(Math.hypot(resting.x()-tin.x(),resting.z()-tin.z())<.002&&Math.abs(resting.y()-tin.y())<.004
            &&Math.abs(resting.roll())<.01,"Resting tin drifted: "+resting+" took "+tin);
        feet=new Vec(actual.x(),actual.y(),actual.z());
        double yaw=Math.atan2(tin.x()-feet.x(),tin.z()-feet.z());
        double pitch=Math.atan2(tin.y()-feet.y()-HunterPosture.STANDING_EYE,
            Math.hypot(tin.x()-feet.x(),tin.z()-feet.z()));
        var observer=new LooseClutter.Observer(0,feet.x(),feet.y(),feet.z(),yaw,pitch,!world.hidden(0),
            HunterPosture.eye(world.crouched(0)));
        var target=InteractionFocus.pick(map,observer,List.of());
        require(target!=null&&target.kind()==InteractionFocus.Kind.CLUTTER
            &&target.id().equals(Integer.toString(tin.id())),"Player could not focus the rendered tin "+key+" "+target);
        scout.client.turn(Math.floorMod((int)Math.round(Math.toDegrees(yaw)),360));
        scout.client.interact(target,yaw,pitch);
        scout.awaitExact("ACCEPT|INTERACT|"+target.name());
        String taken=awaitTin(scout,tin.id(),0,false);
        Thread.sleep(145);
        scout.client.clutter("ROTATE",tin.id(),pitch);
        scout.await("ACCEPT|OBJECT");
        String rotated=awaitTin(scout,tin.id(),0,true);
        require(!taken.split(",")[5].equals(rotated.split(",")[5]),"Rotation did not change the replicated tin "+key);
        Thread.sleep(145);
        scout.client.clutter("DROP",tin.id(),pitch);
        scout.await("ACCEPT|OBJECT");
        awaitTin(scout,tin.id(),-1,false);
        actions.add(key+"\tPASS Table support, rendered focus and replicated pickup, rotation and drop");
        System.out.println("PASS "+key+" table support, visible focus and replicated pickup/rotation/drop");
        return feet;
    }

    private static String awaitTin(Peer scout,int id,int holder,boolean rotated)throws Exception{
        return scout.awaitMatching(row->{
            if(!row.startsWith("CLUTTER|"+id+",FISH_TIN,"))return false;
            var fields=row.split(",");
            return fields.length==8&&Integer.parseInt(fields[7])==holder
                &&(!rotated||Math.abs(Integer.parseInt(fields[6]))>=150);
        },"replicated reject tin "+id,5000);
    }

    private static void require(boolean condition,String reason){
        if(!condition)throw new AssertionError(reason);
    }
}
