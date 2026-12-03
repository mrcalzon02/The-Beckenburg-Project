package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;

/** Actual swept-body navigation through the measured upper gallery connections.
 * These independent diagnostics retain the verified continuous ground/plant case.
 */
final class PrisonUpperGalleryReview {
    public static void main(String[] args)throws Exception{
        var map=new HouseMap(HouseMap.Site.PRISON);
        if(map.nativeInvestigation()==null)throw new AssertionError("Fresh Prison dispatch is not native");
        var report=new ArrayList<String>();
        report.add("named_revision\t"+map.level().revision());
        report.add("collision_sha256\t"+map.nativeInvestigation().physics().sha256());
        try{
            NativeSchoolInteriorReview.auditSolo(SiteCatalog.Location.PRISON,map.level());
            pass(report,"normal_solo","Normal solo launcher selected exact native Prison and supported van spawn");
            gallery(map,18,15,7,"west",report);
            gallery(map,50,53,10,"east",report);
        }finally{Files.write(Path.of(args[0]),report);}
    }
    private static void gallery(HouseMap map,double flight,double gallery,int owner,String name,List<String> report){
        double sign=Math.signum(gallery-flight);
        // L047/L063 measured mission starts and receiving landings,
        // L046/L062 retained upper bridge points in authored layout.
        var path=List.of(new Vec(flight,0,47.1),new Vec(flight,3.4,53.44),
            new Vec(flight,3.4,54),new Vec(flight+1.5*sign,3.4,56),
            new Vec(flight+2*sign,3.4,56),new Vec(flight+2.5*sign,3.4,56),
            new Vec(gallery,3.4,55.5),new Vec(gallery,3.4,41));
        var reverse=new ArrayList<Vec>(path);Collections.reverse(reverse);
        for(double height:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}){
            var end=NativeSchoolInteriorReview.walk(map,path,height,name+" stair and upper bridge");
            if(map.roomAt(end.x(),end.y(),end.z())!=owner||Math.abs(end.y()-3.4)>.05)
                throw new AssertionError("Upper gallery ownership "+end);
            var returned=NativeSchoolInteriorReview.walk(map,reverse,height,name+" return");
            if(Math.abs(returned.y())>.05)throw new AssertionError("Upper gallery failed return "+returned);
        }
        pass(report,name+"_upper_gallery","Measured stair and upper gallery route, both directions and both body heights");
    }
    private static void pass(List<String> report,String key,String value){
        String line=key+"\tPASS "+value;report.add(line);System.out.println(line);
    }
}
