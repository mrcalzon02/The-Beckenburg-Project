package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Vec;

/** Reopens the vault export and retained scene through the normal map query and renderer paths. */
public final class ParishVaultReview {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        boolean packaged = args.length == 4 && args[3].equals("--packaged");
        if (args.length != 3 && !packaged)
            throw new IllegalArgumentException("ParishVaultReview <nave packet> <candidate> <output> [--packaged]");
        var originalPacket = Path.of(args[0]);
        var candidate = Path.of(args[1]);
        var output = Files.createDirectories(Path.of(args[2]));
        System.clearProperty("beckenburg.review.parishArchitecture");
        System.setProperty("beckenburg.review.parishNaveFurnishings", "true");
        var original = new HouseMap(HouseMap.Site.CHURCH);
        var hashes = new HashMap<String, String>();
        for (var line : Files.readAllLines(candidate.resolve("source-hashes.tsv"))) {
            var row = line.split("\t");
            hashes.put(row[0], row[1]);
        }
        List<String[]> rows;
        try (var table = Files.newInputStream(candidate.resolve("runtime-input.tsv"))) {
            rows = WharfNativeLevel.rows(table);
        }
        var stairs = new HashSet<String>();
        double height = 0;
        for (var row : rows) {
            if (row[0].equals("STEP")) stairs.add(row[1]);
            if (row[0].equals("ROOM") && row[1].equals("nave")) height = Double.parseDouble(row[8]);
        }
        require(height == 8.36, "Expected measured nave height");
        var existing = original.nativeInvestigation();
        String stem = hashes.containsKey("parish-architecture.glb") ? "parish-architecture" : "parish-vault";
        HouseMap fitted;
        if (packaged) {
            require(stem.equals("parish-architecture"), "Architecture package identity is missing");
            System.clearProperty("beckenburg.review.parishNaveFurnishings");
            System.setProperty("beckenburg.review.parishArchitecture", "true");
            fitted = new HouseMap(HouseMap.Site.CHURCH);
            require(fitted.nativeInvestigation().physics().sha256().equals(hashes.get(stem+".hcs2"))
                && fitted.level().room(0).height() == height && fitted.level().portals().equals(original.level().portals())
                && HouseMap.forNetworkRevision(HouseMap.Site.CHURCH, fitted.level().revision()).level().equals(fitted.level()),
                "The installed package did not load the signed architecture layout");
        } else {
            fitted = mount(original, candidate, hashes, stairs, height, stem);
        }
        require(fitted.valid() && RitualSites.valid(fitted), "The vaulted nave broke mission validity");
        var before = existing.physics();
        var after = fitted.nativeInvestigation().physics();
        verifyVault(before, after);
        var report = new ArrayList<String>();
        ParishNaveFitReview.checkDoors(original);
        ParishNaveFitReview.checkDoors(fitted);
        ParishNaveFitReview.checkRoutes(originalPacket, original, fitted, rows, report);
        ParishNaveFitReview.checkSeats(originalPacket, after, output);
        for (var side : List.of("west", "east")) {
            double x = side.equals("west") ? 19.35 : 24.65;
            double approach = side.equals("west") ? x+1.10 : x-1.10;
            ParishNaveFitReview.bothWays(fitted, List.of(new Vec(22, 0, 9.2), new Vec(approach, 0, 9.2),
                new Vec(approach, 0, 8.25)), side + " candle stand work aisle");
        }
        for (var map : List.of(original, fitted)) {
            String label = map == original ? "before" : "fitted";
            ParishNaveFitReview.capture(map, new Vec(22, 0, 25.0), new Vec(22, 5.55, 14.9), output.resolve("nave-vault-"+label+".png"));
            ParishNaveFitReview.capture(map, new Vec(22, 0, 12.9), new Vec(22, 2.38, 7.25), output.resolve("chancel-candles-"+label+".png"));
        }
        System.out.println("PASS " + fitted.level().revision()
            + " vault crown, 80 paired physical probes, 40 retained places, four door groups and two candle approaches");
    }

    private static HouseMap mount(HouseMap original, Path candidate, HashMap<String, String> hashes, HashSet<String> stairs,
                                  double height, String stem) throws Exception {
        var existing = original.nativeInvestigation();
        var spaces = new ArrayList<>(existing.spaces());
        var site = spaces.get(0);
        require(site.id().equals("nave"), "unexpected nave space order");
        spaces.set(0, new NativeInvestigationScene.Space(site.id(), site.owner(), site.x0(), site.z0(), site.x1(),
            site.z1(), site.floor(), height, site.outside(), site.accessible()));
        var level = original.level();
        var rooms = new ArrayList<>(level.rooms());
        var nave = rooms.get(0);
        rooms.set(0, new Room(nave.id(), nave.name(), nave.x0(), nave.z0(), nave.x1(), nave.z1(), nave.y(),
            height, nave.finish(), nave.acoustic(), nave.spawn()));

        NativeInvestigationScene scene;
        try (var model = Files.newInputStream(candidate.resolve(stem+".glb"));
             var collision = Files.newInputStream(candidate.resolve(stem+".hcs2"))) {
            scene = NativeInvestigationScene.read(model, hashes.get(stem+".glb"), collision,
                hashes.get(stem+".hcs2"), stairs, spaces, existing.doors().stream().map(NativeInvestigationDoor::spec).toList());
        }
        return new HouseMap(HouseMap.Site.CHURCH, new LevelDefinition(level.id(), scene.revision(), level.title(), rooms,
            level.portals(), level.stairs(), level.voids(), level.props(), level.sockets(), level.colliders(), level.dock(),
            level.ambience(), level.water(), level.sounds()), null, scene);
    }

    private static void verifyVault(AuthoredSitePhysics before, AuthoredSitePhysics after) {
        var oldCrown = before.firstOpticalHit(new Vec(22, 2.8, 19), new Vec(22, 8.4, 19));
        var crown = after.firstOpticalHit(new Vec(22, 2.8, 19), new Vec(22, 8.4, 19));
        require(oldCrown != null && oldCrown.component().endsWith("Ceiling cap nave"), "Original flat cap was not mounted " + oldCrown);
        require(crown != null && crown.component().equals("Parish nave pointed barrel web"), "Vault ridge is missing");
        require(!before.clearSight(new Vec(22, 4.15, 12.41), new Vec(22, 4.15, 11.55))
            && after.clearSight(new Vec(22, 4.15, 12.41), new Vec(22, 4.15, 11.55))
            && !after.clearSight(new Vec(20.18, 4.15, 12.41), new Vec(20.18, 4.15, 11.55))
            && !after.clearSight(new Vec(22, 4.70, 12.41), new Vec(22, 4.70, 11.55)), "Pointed chancel opening profile is incorrect");
        for (double z : new double[]{12.8, 14.22, 18.73, 23.5, 25.43}) {
            double previous = 0;
            for (double x : new double[]{18.32, 18.73, 19.16, 19.8, 20.35, 21, 21.5, 22}) {
                var up = after.firstOpticalHit(new Vec(x, 3.01, z), new Vec(x, 8.41, z));
                var rhs = after.firstOpticalHit(new Vec(44-x, 3.01, z), new Vec(44-x, 8.41, z));
                require(up != null && rhs != null && up.component().equals("Parish nave pointed barrel web")
                    && rhs.component().equals(up.component()), "Open or off-axis vault web at " + x + ", " + z);
                double rise = 3.01 + (8.41-3.01)*up.fraction();
                require(rise > previous && Math.abs(up.fraction()-rhs.fraction())*(8.41-3.01) < .015,
                    "Vault rises asymmetrically at " + x + ", " + z);
                previous = rise;
                var exterior = before.firstOpticalHit(new Vec(x, 9.5, z), new Vec(x, 5.5, z));
                var retained = after.firstOpticalHit(new Vec(x, 9.5, z), new Vec(x, 5.5, z));
                require(exterior != null && exterior.equals(retained), "Outside roof or weather closure changed");
            }
            require(Math.abs(previous-8.18) < .01, "The vault has the wrong physical crown at " + z);
        }

    }
}
