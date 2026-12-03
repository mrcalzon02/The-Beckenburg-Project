package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

final class EightPinesEastVergeSurvey {
    private static final int OWNER=12;
    private static final double[] STATIONS={20.5,22.5,24.5,29.5,34,37,39,43,48.5,51,53.5};
    private record View(String name, double x,double z,double tx,double tz, boolean crouch) {}
    private static final List<View> VIEWS=List.of(new View("service-north",53,23.7,64,28,false),
            new View("service-center",52.8,37,64,37,false),new View("service-center-crouched",52.8,37,64,37,true),
            new View("service-south",53,50.5,64,46,false), new View("service-south-crouched",53,50.5,64,46,true),
            new View("service-loop",50.65,47.6,54.55,35.2,false), new View("center-lamp",52.8,37,55.5,37,false));

    public static void main(String[] args) throws Exception {
        var output=Files.createDirectories(Path.of(args[0]));
        var map=new HouseMap(HouseMap.Site.PINES);
        if(args.length==3) {
            var source=SurveyedNativeLevel.load("wld-16",args[1],"pines","domestic",args[2]);
            map=new HouseMap(HouseMap.Site.PINES,source.level(),null,source.scene());
        }
        var geometry=map.nativeInvestigation().physics();
        List<String> plane=new ArrayList<>(List.of("x\tz\ty\tgrade\towner\tstand\tcrouch"));
        for(double z=14;z<=60;z+=.5) for(double x=48;x<=66;x+=.25) {
            var support=geometry.support(x,z,0,2.5);
            if(support==null)continue;
            var feet=new Vec(x,support.y(),z);
            plane.add(String.format(Locale.ROOT,"%.2f\t%.2f\t%.5f\t%.4f\t%d\t%b\t%b",x,z,support.y(),support.grade(),
                    map.roomAt(x,support.y(),z),HunterPosture.fits(map,feet,false),HunterPosture.fits(map,feet,true)));
        }
        Files.write(output.resolve("support.tsv"),plane);
        List<String> rows=new ArrayList<>(List.of("start_z\tposture\tend_x\tend_y\towner\traw_body_at_reject\tnative_contact\toptical_contact"));
        for(double z:STATIONS) for(boolean crouch:new boolean[]{false,true}) {
            double h=HunterPosture.height(crouch);
            var at=new Vec(55,map.groundHeight(55,z,OWNER),z);
            if(!HunterPosture.fits(map,at,crouch))continue;
            var from=at;
            String direct="",near="";
            for(double x=55.10;x<=66.05;x+=.1) {
                var next=map.resolveMove(at,x,z,h);
                if(next==null) {
                    direct=String.join(",",geometry.diagnosticBodyBlockers(new Vec(x,at.y(),z),h,.22));
                    for(double extra=0;extra<=.3;extra+=.05){
                        var hit=geometry.diagnosticBodyBlockers(new Vec(x+extra,at.y(),z),h,.22);
                        if(!hit.isEmpty()) {near=String.join(",",hit);break;}
                    }
                    break;
                }
                at=next;
            }
            double eye=HunterPosture.eye(crouch)+from.y();
            var hit=geometry.firstOpticalHit(new Vec(from.x(),eye,z),new Vec(76,eye,z));
            rows.add(String.format(Locale.ROOT,"%.2f\t%b\t%.2f\t%.4f\t%d\t%s\t%s\t%s",z,crouch,at.x(),at.y(),
                    map.roomAt(at.x(),at.y(),z),direct,near,hit==null?"NONE":hit.component()+"@"+(55+21*hit.fraction())));
        }
        Files.write(output.resolve("east-sweeps.tsv"),rows);
        for(View view:VIEWS) capture(map,output,view);
        System.out.println(map.level().revision()+" "+geometry.sha256());
    }

    private static void capture(HouseMap map,Path directory,View view) throws Exception {
        var support=map.nativeInvestigation().physics().support(view.x,view.z,0,.25);
        if(support==null||!HunterPosture.fits(map,new Vec(view.x,support.y(),view.z),view.crouch))throw new AssertionError(view);
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=view.x;
        renderer.z=view.z;
        renderer.eyeHeight=support.y()+HunterPosture.eye(view.crouch);
        renderer.yaw=Math.atan2(view.tx-view.x,view.tz-view.z);
        renderer.pitch=Math.atan2(.78-renderer.eyeHeight,Math.hypot(view.tx-view.x,view.tz-view.z));
        renderer.lamp=view.name.equals("center-lamp");
        renderer.lampIntensity=.91;
        renderer.environmentLight=1.45;
        renderer.drawNetwork(map,List.of(),-1,0);
        if(!ImageIO.write(renderer.image(),"png",directory.resolve(view.name+".png").toFile()))throw new AssertionError(view);
    }
}
