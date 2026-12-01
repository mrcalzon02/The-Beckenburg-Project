package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;

import dev.mrcalzon.water.WaterDocument;
import org.beckenburg.LevelDefinition.Vec;

/** Compares the exact previous package with the authored or packaged sorting station. */
final class WharfSorterFitReview {
    private static final HouseMap.Site SITE = HouseMap.Site.WHARF;
    private static final double[] EYES = { HunterPosture.STANDING_EYE, HunterPosture.CROUCH_EYE };
    private static final double[] HEIGHTS = { HunterPosture.STANDING_HEIGHT, HunterPosture.CROUCH_HEIGHT };
    private static final Vec CRATE_FACE = new Vec(38.05, 0, 16.47);

    private record Pose(String name, Vec feet, Vec aim, double eye) {}

    private static WharfNativeLevel.Source load(Path path, String stem) throws Exception {
        try (var layout = Files.newInputStream(path.resolve("room-layout.tsv"));
             var doors = Files.newInputStream(path.resolve("door-schedule.tsv"));
             var model = Files.newInputStream(path.resolve(stem+".glb"));
             var collision = Files.newInputStream(path.resolve(stem+".hcs2"));
             var water = Files.newInputStream(path.resolve("tide.water"))) {
            var rows = WharfNativeLevel.rows(layout);
            return WharfNativeLevel.read(rows, WharfNativeLevel.rows(doors), model, rows.get(0)[1],
                collision, rows.get(0)[2], WaterDocument.read(water));
        }
    }

    private static WharfNativeLevel.Source original() throws Exception {
        String prefix = "/org/beckenburg/sites/wharf-";
        try (var layout = WharfSorterFitReview.class.getResourceAsStream(prefix+"room-layout.tsv");
             var doors = WharfSorterFitReview.class.getResourceAsStream(prefix+"door-schedule.tsv");
             var model = WharfSorterFitReview.class.getResourceAsStream(prefix+"case.glb");
             var collision = WharfSorterFitReview.class.getResourceAsStream(prefix+"case.hcs2");
             var water = WharfSorterFitReview.class.getResourceAsStream(prefix+"tide.water")) {
            var rows = WharfNativeLevel.rows(layout);
            return WharfNativeLevel.read(rows, WharfNativeLevel.rows(doors), model, rows.get(0)[1],
                collision, rows.get(0)[2], WaterDocument.read(water));
        }
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static double yaw(Vec at, Vec aim) {
        return Math.atan2(aim.x()-at.x(), aim.z()-at.z());
    }

    private static double pitch(Vec at, Vec aim, double eye) {
        return Math.atan2(aim.y()-at.y()-eye, Math.hypot(aim.x()-at.x(), aim.z()-at.z()));
    }

    private static WharfNativeLevel.Story crossing(WharfNativeLevel.Source source) {
        return source.stories().stream().filter(story -> story.document().equals("CROSSING_SHEET")).findFirst().orElseThrow();
    }

    private static boolean focused(HouseMap map, WharfNativeLevel.Story story, double eye) {
        var at = story.feet();
        var aim = story.aim();
        var observer = new LooseClutter.Observer(0, at.x(), at.y(), at.z(), yaw(at,aim), pitch(at,aim,eye), true, eye);
        var focus = InteractionFocus.pick(map, observer, List.of());
        return focus != null && focus.kind() == InteractionFocus.Kind.INTERFACE && focus.id().equals("STORY_CROSSING_SHEET");
    }

    private static AuthoredSitePhysics.OpticalHit sight(WharfNativeLevel.Source source, WharfNativeLevel.Story story, double eye) {
        var feet=story.feet();
        return source.scene().physics().firstOpticalHit(new Vec(feet.x(), feet.y()+eye, feet.z()), story.aim());
    }

    private static void doorAndPathChecks(HouseMap map, WharfNativeLevel.Source source) {
        var replica = new HouseMap(SITE, source.level(), null, source.scene());
        for (var frame : source.doors()) {
            require(NativeSchoolInteriorReview.sweep(source.scene().physics(),frame),"Unsupported door motion "+frame.frameId());
            NativeSchoolInteriorReview.audit(map, frame, false);
            map.toggleDoor(frame.portal().id(), System.nanoTime()-2_000_000_000L);
            replica.applyDoorSnapshot(map.doorSnapshot());
            NativeSchoolInteriorReview.audit(map, frame, true);
            NativeSchoolInteriorReview.audit(replica, frame, true);
        }
        for (var route : source.paths().entrySet()) {
            var points = new ArrayList<>(route.getValue());
            if (route.getKey().equals("L01")) {
                var lip = map.van().world(0,VanStaging.FRONT);
                points.add(0,new Vec(lip.x(),map.van().floorY(),lip.z()));
                points.add(0,map.level().room(14).spawn());
            }
            for (double height : HEIGHTS) {
                NativeSchoolInteriorReview.walk(map,points,height,route.getKey());
                Collections.reverse(points);
                NativeSchoolInteriorReview.walk(map,points,height,route.getKey()+" return");
                Collections.reverse(points);
            }
        }
    }

    private static void capture(HouseMap map, Path images) throws Exception {
        Files.createDirectories(images);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(880, 620);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.roomLights = new RoomLighting();
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        renderer.lamp = true;
        renderer.environmentLight = 1.35;
        for (var pose : List.of(
            new Pose("fish-house-arrival",new Vec(34.9,0,13.6),new Vec(38.9,.95,14.7),EYES[0]),
            new Pose("sorter-working-face",new Vec(37.0,0,12.93),new Vec(38.9,.86,14.49),EYES[0]),
            new Pose("crossing-sheet-crouched",new Vec(37.64,0,14.13),new Vec(38.58,.94,14.11),EYES[1]),
            new Pose("catch-crates",new Vec(37.99,0,16.04),new Vec(39.15,.32,16.49),EYES[0]))) {
            var feet = pose.feet();
            var aim = pose.aim();
            require(map.traversable(feet.x(),feet.y(),feet.z(),pose.eye()>1?HEIGHTS[0]:HEIGHTS[1]), "Camera in obstruction "+pose);
            renderer.x = feet.x();
            renderer.z = feet.z();
            renderer.eyeHeight = feet.y()+pose.eye();
            renderer.yaw = yaw(feet, aim);
            renderer.pitch = pitch(feet, aim, pose.eye());
            renderer.drawNetwork(map,List.of(),-1,2.5);
            ImageIO.write(renderer.image(),"png",images.resolve(pose.name()+".png").toFile());
        }
    }

    private static HouseMap packagedFit(HouseMap before, WharfNativeLevel.Source source) {
        String established=before.level().revision();
        var ordinary=new HouseMap(SITE);
        require(ordinary.level().equals(source.level()),"Ordinary Wharf missed the fitted revision");
        rejectsRevision(established);
        System.setProperty(WharfNativeLevel.REVIEW_PROPERTY,"true");
        var prior=new HouseMap(SITE);
        require(prior.level().equals(before.level())
            && prior.nativeInvestigation()==before.nativeInvestigation(), "Prior native review changed");
        var normal=HouseMap.forNetworkRevision(SITE,established);
        require(normal.nativeInvestigation()==before.nativeInvestigation(), "Legacy handshake changed");

        System.setProperty(WharfNativeLevel.SORTER_FIT_PROPERTY,"true");
        var fit=new HouseMap(SITE);
        require(fit.level().equals(source.level()) && fit.nativeInvestigation().revision().equals(source.scene().revision()),
            "Normal dispatch did not mount the fitted signed packet");
        var replica=HouseMap.forNetworkRevision(SITE,fit.level().revision());
        require(replica.nativeInvestigation()==fit.nativeInvestigation(), "Matching peers did not bind exact fitted revision");
        require(WharfNativeLevel.sceneFor(before.level())==before.nativeInvestigation(), "Existing map lost its authored scene after a toggle");
        rejectsRevision(established);

        System.clearProperty(WharfNativeLevel.SORTER_FIT_PROPERTY);
        rejectsRevision(fit.level().revision());
        require(WharfNativeLevel.sceneFor(fit.level())==fit.nativeInvestigation(), "Open fitted map fell back to older scene");
        require(new HouseMap(SITE).level().equals(before.level()), "Legacy network revision drifted");
        System.clearProperty(WharfNativeLevel.REVIEW_PROPERTY);
        require(new HouseMap(SITE).nativeInvestigation()==ordinary.nativeInvestigation(),
            "Fitted ordinary scene changed after review selection");
        return ordinary;
    }

    private static void rejectsRevision(String revision) {
        try {
            HouseMap.forNetworkRevision(SITE,revision);
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted incompatible Wharf revision "+revision);
    }

    public static void main(String[] args) throws Exception {
        System.clearProperty(WharfNativeLevel.SORTER_FIT_PROPERTY);
        System.clearProperty(WharfNativeLevel.REVIEW_PROPERTY);
        var base = original();
        var fit = load(Path.of(args[0]), "wharf-sorter-fit");
        System.setProperty(WharfNativeLevel.REVIEW_PROPERTY,"true");
        var before = new HouseMap(SITE);
        System.clearProperty(WharfNativeLevel.REVIEW_PROPERTY);
        require(before.level().equals(base.level()) && before.nativeInvestigation().revision().equals(base.scene().revision()),
            "Portable parent differs from advanced normal dispatch");
        boolean packaged = List.of(args).contains("--packaged");
        var after = packaged ? packagedFit(before,fit) : new HouseMap(SITE,fit.level(),null,fit.scene());
        require(before.valid() && after.valid() && RitualSites.valid(after), "Disconnected map or ritual");
        require(base.paths().equals(fit.paths()) && base.level().rooms().equals(fit.level().rooms())
            && base.doors().equals(fit.doors()) && base.openings().equals(fit.openings())
            && base.switchFeet().equals(fit.switchFeet()) && base.level().dock().equals(fit.level().dock())
            && base.level().water().revision().equals(fit.level().water().revision()), "Unexpected authority edit");
        var inherited = crossing(base);
        var candidate = crossing(fit);
        var oldBlocked = sight(base, inherited, EYES[1]);
        require(focused(before,inherited,EYES[0]) && !focused(before,inherited,EYES[1])
            && oldBlocked!=null && oldBlocked.component().contains("fish_sorting_bench"),
            "Original documented sorter obstruction did not reproduce "+oldBlocked);
        for (int index=0; index<HEIGHTS.length; index++) {
            NativeSchoolInteriorReview.walk(after,List.of(after.spawn(4),candidate.feet()),HEIGHTS[index],"crossing-sheet approach");
            NativeSchoolInteriorReview.walk(after,List.of(candidate.feet(),after.spawn(4)),HEIGHTS[index],"crossing-sheet return");
            NativeSchoolInteriorReview.walk(after,List.of(after.spawn(4),CRATE_FACE),HEIGHTS[index],"open fish crate approach");
            require(focused(after,candidate,EYES[index]),
                "New crossing sheet not focusable at eye "+EYES[index]+" physics "+sight(fit,candidate,EYES[index]));
        }
        var west = new Vec(37.5,.98,13.46);
        var east = new Vec(39.78,.98,13.46);
        var oldRim = base.scene().physics().firstOpticalHit(west,east);
        var newRim = fit.scene().physics().firstOpticalHit(west,east);
        require(oldRim!=null && oldRim.component().contains("fish_sorting_bench")
            && newRim!=null && newRim.component().contains("fish_sorting_bench")
            && newRim.fraction()-oldRim.fraction()>.28,"Fitted raised splash is not visibly behind the working edge");
        var wall = fit.scene().physics().firstOpticalHit(new Vec(39.70,.98,13.46),new Vec(40.2,.98,13.46));
        require(wall!=null && !wall.component().contains("fish_sorting_bench"),"Turned rim intersects east wall "+wall);
        double wallClearance = 39.70 + .5*wall.fraction() - 39.674984;
        require(wallClearance > .06,"Insufficient west face of wall clearance "+wallClearance);
        var crateLabel = fit.scene().physics().firstOpticalHit(new Vec(38.2,.35,16.94),new Vec(39,.35,16.94));
        require(crateLabel!=null && crateLabel.component().equals("Wharf crate lettered tag LINE"),"Label blocked or unmounted");
        require(!after.traversable(39.19,0,16.95,HunterPosture.STANDING_HEIGHT),"Crate is not physically present");
        doorAndPathChecks(after,fit);
        var output = Files.createDirectories(Path.of(args[1]));
        capture(before,output.resolve("before"));
        capture(after,output.resolve("fitted"));
        var result = "check\tresult\nbase_network_revision\t"+base.level().revision()
            +"\nfitted_network_revision\t"+fit.level().revision()
            +"\nold_crouch_crossing_sheet_first_hit\t"+oldBlocked.component()
            +"\nnew_standing_and_crouched_game_focus\tPASS"
            +"\nraised_splash_before_after_ray_fractions\t"+oldRim.fraction()+" / "+newRim.fraction()
            +"\nturned_bench_wall_clearance_m\t"+wallClearance
            +"\nretained_route_and_door_checks\t"+fit.paths().size()+" paths and "+fit.doors().size()+" doors"
            +"\npaired_software_gameplay_captures\t8\n"
            +(packaged?"packaged_default_legacy_named_bindings_and_mismatch_rejection\tPASS\n":"");
        Files.writeString(output.resolve("gameplay.tsv"),result);
        System.out.print(result);
    }
}
