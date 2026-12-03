package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Checks fitted Greywater operators, exposed working faces and retained circulation. */
public final class GreywaterProcessingReview {
    private static final HouseMap.Site SITE = HouseMap.Site.GREYWATER;
    private static final String FLAG = "beckenburg.review.greywaterProcessingFurnishings";

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private static void compareCapture(HouseMap map, Path path, Vec from, Vec target) throws Exception {
        check(map.traversable(from.x(),from.y(),from.z()), "Unsupported Greywater camera " + from);
        var renderer = new SceneRenderer();
        renderer.setRenderSize(768,480);
        renderer.x = from.x();
        renderer.z = from.z();
        renderer.eyeHeight = from.y() + HunterPosture.STANDING_EYE;
        renderer.yaw = Math.atan2(target.x()-from.x(), target.z()-from.z());
        renderer.pitch = Math.atan2(target.y()-renderer.eyeHeight, Math.hypot(target.x()-from.x(),target.z()-from.z()));
        renderer.environmentLight = 1.35;
        renderer.roomLights = new RoomLighting();
        renderer.lamp = true;
        renderer.drawNetwork(map,List.of(),-1,2.5);
        check(ImageIO.write(renderer.image(),"png",path.toFile()), "Greywater PNG writer unavailable");
    }

    public static void main(String[] args) throws Exception {
        var out = Files.createDirectories(Path.of(args[1]));
        System.clearProperty(FLAG);
        System.setProperty(GreywaterNativeLevel.BASELINE_PROPERTY,"true");
        var original = new HouseMap(SITE);
        System.clearProperty(GreywaterNativeLevel.BASELINE_PROPERTY);
        System.setProperty(FLAG,"true");
        var fitted = new HouseMap(SITE);
        var scene = fitted.nativeInvestigation();
        check(fitted.valid() && RitualSites.valid(fitted) && !original.level().revision().equals(fitted.level().revision())
            && original.level().rooms().equals(fitted.level().rooms()) && original.level().sockets().equals(fitted.level().sockets())
            && original.level().portals().equals(fitted.level().portals())
            && HouseMap.forNetworkRevision(SITE,fitted.level().revision()).nativeInvestigation()==scene,
            "Greywater did not mount the named fitting or retain its signed room authority");
        int doors = 0;
        for (var map : List.of(original,fitted)) {
            for (var door : map.nativeInvestigation().doors()) {
                var spec = door.spec();
                check(NativeSchoolInteriorReview.sweep(map.nativeInvestigation().physics(),spec), "Blocked leaf " + spec.frameId());
                NativeSchoolInteriorReview.audit(map,spec,false);
                map.toggleDoor(spec.portal().id(),System.nanoTime()-2_000_000_000L);
                NativeSchoolInteriorReview.audit(map,spec,true);
                doors++;
            }
        }
        int routes = 0;
        for (var line : Files.readAllLines(Path.of(args[0]))) {
            var fields = line.split("\t");
            var path = new ArrayList<Vec>();
            for (int i=1;i<fields.length;i++) {
                var point = fields[i].split(",");
                path.add(new Vec(Double.parseDouble(point[0]),Double.parseDouble(point[1]),Double.parseDouble(point[2])));
            }
            var reverse = new ArrayList<>(path);
            Collections.reverse(reverse);
            for (double height : new double[]{HunterPosture.STANDING_HEIGHT,HunterPosture.CROUCH_HEIGHT}) {
                NativeSchoolInteriorReview.walk(fitted,path,height,fields[0]);
                NativeSchoolInteriorReview.walk(fitted,reverse,height,fields[0]);
            }
            routes++;
        }
        var refuge = LevelClosets.world(fitted.level().socket("hide",1),0,0,-.20);
        check(SafeAreaBarrier.protectedAt(fitted,refuge.x(),refuge.y(),refuge.z()), "Cold store refuge lost");
        var fronts = new double[][]{{39.20,32.58,39.20,.92,31.657501,0,1}, {40.72,42.40,41.735001,.92,42.40,-1,0},
            {40.30,45.80,41.627499,1.50,45.80,-1,0}, {43.05,48.20,44.095001,.28,48.20,-1,0},
            {57.20,30.65,57.20,.54,29.557501,0,1}};
        for (var face : fronts) {
            var stance = new Vec(face[0],0,face[1]);
            for (boolean crouched : new boolean[]{false,true}) {
                check(HunterPosture.fits(fitted,stance,crouched)
                    && fitted.clearLineOfSight(stance.x(),HunterPosture.eye(crouched),stance.z(),
                        face[2]+.018*face[5],face[3],face[4]+.018*face[6]), "Greywater working face blocked at " + stance);
            }
        }
        for (int id : new int[]{4,1}) {
            var plate = fitted.level().socket("switch",id);
            var stance = id == 4 ? new Vec(46.55,0,31.1) : new Vec(62.65,0,33.5);
            for (boolean crouched : new boolean[]{false,true}) {
                check(HunterPosture.fits(fitted,stance,crouched)
                    && fitted.clearLineOfSight(stance.x(),HunterPosture.eye(crouched),stance.z(),plate.x()-.025,plate.y(),plate.z()),
                    "Greywater switch obstructed by a new station");
            }
        }
        for (var map : List.of(original,fitted)) {
            String state = map == original ? "before" : "fitted";
            compareCapture(map,out.resolve("processing-"+state+".png"),new Vec(38.6,0,48.9),new Vec(42.35,.85,43.3));
            compareCapture(map,out.resolve("cold-store-"+state+".png"),new Vec(56,0,34.10),new Vec(57.8,.65,29.2));
            compareCapture(map,out.resolve("rinse-bench-"+state+".png"),new Vec(40.8,0,34.6),new Vec(39.2,.85,31.2));
        }
        check(doors==32 && routes==18,"Incomplete fitted room coverage");
        System.out.println("PASS " + fitted.level().revision() + " 16 doors in each source, 18 routes, 5 real working faces, 2 switches and cold refuge");
    }
}
