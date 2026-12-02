package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import org.beckenburg.LevelDefinition.Prop;

/** Fresh named dispatch, explicit legacy compatibility, exact saved-scene isolation. */
public final class PrisonDefaultPromotionTest {
    private static final HouseMap.Site SITE=HouseMap.Site.PRISON;
    private static void check(boolean pass,String detail){if(!pass)throw new AssertionError(detail);}

    public static void main(String[] args)throws Exception{
        String originalHome=System.getProperty("user.home");
        String originalFlag=System.getProperty(PrisonNativeLevel.REVIEW_PROPERTY);
        Path home=Files.createTempDirectory("prison-default-");
        System.setProperty("user.home",home.toString());
        System.clearProperty(PrisonNativeLevel.REVIEW_PROPERTY);
        try{
            Path saved=LevelAuthoringSession.path(SITE);
            var nativeSource=PrisonNativeLevel.definition();
            var legacySource=LevelPlans.buildSource(SITE);
            var fresh=new HouseMap(SITE);
            check(fresh.level().equals(nativeSource)&&fresh.nativeInvestigation()!=null,
                "Fresh normal Prison dispatch must use the surveyed source");
            check(fresh.valid()&&RitualSites.valid(fresh),"Native Prison is not a valid investigation");
            check(SiteCatalog.playable(SITE)&&SiteCatalog.mapFor(SiteCatalog.Location.PRISON)==SITE,
                "Prison is missing from the ordinary dispatch catalog");
            check(fresh.nativeInvestigation().doors().size()==6&&fresh.level().portals().size()==16,
                "Fitted Prison doors or transit ownership lost");
            check(HidingBudget.candidates(fresh.level()).size()==3&&fresh.level().socket("breaker",11)!=null,
                "Prison refuges or breaker lost");
            check(fresh.level().sockets().stream().filter(s->s.type().equals("switch")).count()==12,
                "Prison room circuits lost");
            check(fresh.nativeInvestigation().doors().stream().filter(NativeInvestigationDoor::sliding).count()==2
                &&fresh.level().sockets().stream().filter(s->s.type().equals("gate_release")).count()==4,
                "Independent sliding gates and release handles lost");
            check(fresh.nativeInvestigation().physics().sha256().equals(
                "c0b786825f6d999ec7aaacd57777daf3883e9d63e209d61b1d5d61d6cab5840b"),
                "Prison collision authority differs from passed continuous case");
            check(fresh.sitePlan().floors().equals(java.util.List.of(-3.0,0.0,3.4)),
                "Native Prison floor pages not retained");
            for(var room:fresh.level().rooms()){
                var p=room.spawn();
                check(fresh.traversable(p.x(),p.y(),p.z())&&fresh.roomAt(p.x(),p.y(),p.z())==room.id(),
                    "Unsupported or misowned native Prison spawn "+room.id());
            }
            check(HouseMap.forNetworkRevision(SITE,nativeSource.revision()).level().equals(nativeSource),
                "Fresh LAN replica selected another map");
            check(!Files.exists(saved),"Fresh dispatch wrote a saved editor document");
            System.out.println("PASS fresh normal dispatch "+nativeSource.revision()+" collision="+
                fresh.nativeInvestigation().physics().sha256());

            System.setProperty(PrisonNativeLevel.REVIEW_PROPERTY,"false");
            var explicitLegacy=new HouseMap(SITE);
            check(explicitLegacy.nativeInvestigation()==null&&explicitLegacy.level().equals(legacySource),
                "Explicit legacy compatibility override lost");
            System.clearProperty(PrisonNativeLevel.REVIEW_PROPERTY);

            // The legacy editable scaffold remains independent. Merely opening it
            // does not pin the default; a deliberate save retains that source.
            var editor=new LevelAuthoringSession(SITE);
            check(editor.sourceLevel().equals(legacySource)&&!Files.exists(saved),
                "Legacy editor implicitly selected or saved a different architecture");
            if(editor.size()>0){
                var p=editor.prop(0);
                editor.put(0,new Prop(p.mesh(),p.room(),p.x(),p.y(),p.z(),p.scale(),
                    p.yaw()+.05,p.halfX(),p.halfZ(),p.height(),p.support()));
            }
            editor.save();
            var expected=editor.level();
            byte[] original=Files.readAllBytes(saved);
            var retained=new HouseMap(SITE);
            check(retained.nativeInvestigation()==null&&retained.level().equals(expected),
                "Saved legacy Prison geometry/edits were reinterpreted");
            check(new LevelAuthoringSession(SITE).level().equals(expected),
                "Legacy Prison save/reopen differs from gameplay");
            check(NativeMapReview.open(SITE).level().equals(nativeSource),
                "Explicit inspection could not select the native source alongside the legacy save");
            check(Arrays.equals(original,Files.readAllBytes(saved)),
                "Dispatch/inspection overwrote saved Prison bytes");
            try{
                HouseMap.forNetworkRevision(SITE,nativeSource.revision());
                throw new AssertionError("Mismatched native/legacy network revisions accepted");
            }catch(IllegalArgumentException correct){}
            check(HouseMap.forNetworkRevision(SITE,expected.revision()).level().equals(expected),
                "Matching legacy LAN replica did not load its saved source");
            UserLevelLibrary.create("RetainedPrison",SITE);
            var custom=new HouseMap(HouseMap.Site.USER);
            check(custom.nativeInvestigation()==null&&custom.level().rooms().equals(legacySource.rooms()),
                "Historical custom Prison template changed architecture");
            check(Arrays.equals(original,Files.readAllBytes(saved)),"Custom level altered built-in document");
            System.out.println("PASS explicit legacy override, historical editor save, native inspection, custom template, exact LAN revision isolation");
        }finally{
            System.setProperty("user.home",originalHome);
            if(originalFlag==null)System.clearProperty(PrisonNativeLevel.REVIEW_PROPERTY);
            else System.setProperty(PrisonNativeLevel.REVIEW_PROPERTY,originalFlag);
            try(var files=Files.walk(home)){
                for(Path path:files.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(path);
            }
        }
    }
}
