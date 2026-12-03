package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Checks normal dispatch and keeps the earlier signed scenes available for exact replay. */
final class GreywaterDefaultReview {
    private static final HouseMap.Site SITE=HouseMap.Site.GREYWATER;
    private static final String REFUSE_COLLISION="481844bb4dddc8867c227a4f376ac4afa2d5474e104d7b5199b0abd1d4b801df";
    private record Profile(String name,String property){}
    private static final List<Profile> PROFILES=List.of(
        new Profile("baseline",GreywaterNativeLevel.BASELINE_PROPERTY),
        new Profile("processing",GreywaterNativeLevel.PROCESSING_PROPERTY),
        new Profile("site finishes",GreywaterNativeLevel.FINISH_PROPERTY),
        new Profile("production equipment",GreywaterNativeLevel.EQUIPMENT_PROPERTY),
        new Profile("refuse",GreywaterNativeLevel.REFUSE_PROPERTY));

    public static void main(String[] args)throws Exception{
        if(args.length!=2||!List.of("previous","candidate").contains(args[1]))
            throw new IllegalArgumentException("GreywaterDefaultReview <receipt> previous|candidate");
        require(System.getProperties().stringPropertyNames().stream().noneMatch(key->key.startsWith("beckenburg.review.greywater")),
            "No Greywater review overrides may be set at launch");
        var entry=MissionSites.byId("WLD-13");
        require(entry.playable()&&SiteCatalog.mapFor(entry.location())==SITE
            &&List.of(SiteCatalog.freePlayLocations()).contains(entry.location())
            &&List.of(SiteCatalog.lanLocations()).contains(SITE),"The ordinary pickers lost Greywater");
        var rows=new ArrayList<>(List.of("profile\trevision\tcollision_sha256\tfish_tins"));
        var ordinary=new HouseMap(SiteCatalog.mapFor(entry.location()));
        boolean candidate=args[1].equals("candidate");
        var previousRevision="";
        for(var profile:PROFILES){
            System.setProperty(profile.property(),"true");
            try{
                var map=new HouseMap(SITE);
                require(map.valid()&&RitualSites.valid(map)&&map.nativeInvestigation().doors().size()==16
                    &&HouseMap.forNetworkRevision(SITE,map.level().revision()).nativeInvestigation()==map.nativeInvestigation(),
                    "Greywater authority or matching network revision failed for "+profile.name());
                long tins=tins(map);
                boolean refuse=profile.property().equals(GreywaterNativeLevel.REFUSE_PROPERTY);
                require(tins==(refuse?2:0),"Unexpected loose objects for "+profile.name());
                rows.add(profile.name()+"\t"+map.level().revision()+"\t"+map.nativeInvestigation().physics().sha256()+"\t"+tins);
                if(profile.property().equals(GreywaterNativeLevel.BASELINE_PROPERTY)) previousRevision=map.level().revision();
                if(candidate&&refuse)require(map.nativeInvestigation()==ordinary.nativeInvestigation(),"Ordinary Greywater did not load the approved scene");
            }finally{
                System.clearProperty(profile.property());
            }
        }
        if(candidate){
            require(ordinary.nativeInvestigation().physics().sha256().equals(REFUSE_COLLISION)&&tins(ordinary)==2,
                "Unexpected ordinary Greywater source");
            try{
                HouseMap.forNetworkRevision(SITE,previousRevision);
                throw new AssertionError("New Greywater accepted an incompatible historical network revision");
            }catch(IllegalArgumentException mismatch){
                require("incompatible level revision".equals(mismatch.getMessage()),"Unexpected cause for the refused revision");
            }
        }else require(ordinary.level().revision().equals(previousRevision),"Historical archive did not default to its baseline");
        rows.add("default\t"+ordinary.level().revision()+"\t"+ordinary.nativeInvestigation().physics().sha256()+"\t"+tins(ordinary));
        Files.write(Path.of(args[0]),rows);
        System.out.println("PASS Greywater "+args[1]+" default "+ordinary.level().revision()+" and all five signed selections");
    }

    private static long tins(HouseMap map){
        return map.clutter().states().stream().filter(tin->tin.kind()==LooseClutter.Kind.FISH_TIN).count();
    }

    private static void require(boolean condition,String message){
        if(!condition)throw new AssertionError(message);
    }
}
