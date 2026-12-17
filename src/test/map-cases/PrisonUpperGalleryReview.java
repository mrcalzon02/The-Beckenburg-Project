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
            boolean geometryOnly=args.length==2&&args[1].equals("--geometry-only");
            if(!geometryOnly){
                NativeSchoolInteriorReview.auditSolo(SiteCatalog.Location.PRISON,map.level());
                pass(report,"normal_solo","Normal solo launcher selected exact native Prison and supported van spawn");
            }else report.add("normal_solo\tSKIPPED explicit sparse geometry-only run");
            verifyJoins(map,report);
            gallery(map,18,15,7,"west",report);
            gallery(map,50,53,10,"east",report);
        }finally{Files.write(Path.of(args[0]),report);}
    }
    private static void verifyJoins(HouseMap map,List<String> report)throws Exception{
        // Decode the same packaged collision a second time with its authored
        // stair identities, deliberately without the new precision joins.
        var stairs=new java.util.HashSet<String>();
        try(var input=PrisonUpperGalleryReview.class.getResourceAsStream("/org/beckenburg/sites/prison-mission.tsv");
            var reader=new java.io.BufferedReader(new java.io.InputStreamReader(input,java.nio.charset.StandardCharsets.UTF_8))){
            for(String line;(line=reader.readLine())!=null;)if(line.startsWith("TREAD\t"))
                stairs.add(line.substring("TREAD\t".length()));
        }
        var joined=map.nativeInvestigation().physics();
        AuthoredSitePhysics bare;
        try(var input=PrisonUpperGalleryReview.class.getResourceAsStream("/org/beckenburg/sites/prison-vehicle-sally.hcs2")){
            bare=AuthoredSitePhysics.read(input,joined.sha256(),List.of(),stairs);
        }
        if(!bare.sha256().equals(joined.sha256())||bare.triangleCount()!=joined.triangleCount())
            throw new AssertionError("Source collision bytes or triangle inventory changed");
        int repaired=0;
        for(double x:new double[]{17.1,18.9})for(double z:new double[]{47,55.5,56.5,57}){
            var before=bare.support(x,z,3.4,.006);
            var after=joined.support(x,z,3.4,.006);
            if(before!=null||after==null||Math.abs(after.y()-3.4)>.00001)
                throw new AssertionError("Missing exact seam negative/positive control "+x+","+z+" "+before+"/"+after);
            repaired++;
            for(double dx:new double[]{-.001,.001}){
                var a=bare.support(x+dx,z,3.4,.006);
                var b=joined.support(x+dx,z,3.4,.006);
                if(a==null||!a.equals(b))throw new AssertionError("Real adjacent floor changed");
            }
            for(double h:new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}){
                var at=new Vec(x,after.y(),z);
                if(bare.bodyBlocked(at,h,.22)!=joined.bodyBlocked(at,h,.22))
                    throw new AssertionError("Physical contact changed at the seam");
            }
            var a=new Vec(x-.4,4.3,z);var b=new Vec(x+.4,4.3,z);
            if(bare.clearSight(a,b)!=joined.clearSight(a,b))throw new AssertionError("Optical collision changed");
        }
        // The real 1.8 m stairwell opening has no upper walking support.
        for(double z:new double[]{49,50,51,52}){
            if(bare.support(18,z,3.4,.006)!=null||joined.support(18,z,3.4,.006)!=null)
                throw new AssertionError("Genuine stair aperture gained support at "+z);
        }
        try{
            bare.withFlatXJoins(List.of(new AuthoredSitePhysics.FlatXJoin(
                "165:Floor a-upper-stair.001","170:Floor a-upper-stair.006")));
            throw new AssertionError("Metre-scale void admitted as a quantization seam");
        }catch(java.io.IOException correct){}
        pass(report,"flat_join_precision",repaired+" exact formerly unsupported points; adjacent surfaces unchanged; genuine stair aperture and body/optical collision preserved");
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
            var returning=new ArrayList<>(reverse);returning.set(0,end);
            var returned=NativeSchoolInteriorReview.walk(map,returning,height,name+" return");
            if(Math.abs(returned.y())>.05)throw new AssertionError("Upper gallery failed return "+returned);
        }
        pass(report,name+"_upper_gallery","Measured stair and upper gallery route, both directions and both body heights");
    }
    private static void pass(List<String> report,String key,String value){
        String line=key+"\tPASS "+value;report.add(line);System.out.println(line);
    }
}
