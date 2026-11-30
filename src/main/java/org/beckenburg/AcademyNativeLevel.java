package org.beckenburg;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Socket;

/** Named St. Alban Academy investigation on the measured threshold source. */
final class AcademyNativeLevel {
    static final String REVIEW_PROPERTY = "beckenburg.review.academyNative";
    private static final String LECTURE_PROPERTY = "beckenburg.review.academyLectureFurnishings";
    private static final String DINING_PROPERTY = "beckenburg.review.academyDiningFurnishings";
    static final String RESIDENTIAL_PROPERTY = "beckenburg.review.academyResidentialFurnishings";
    static final String FINISH_PROPERTY = "beckenburg.review.academySiteFinishes";
    private static final String BINDING = "academy-measured-scene";
    private static final String PACKET = "/org/beckenburg/sites/academy/";
    private static final Dock DOCK = new Dock(32, 0, 74, -Math.PI / 2);

    private AcademyNativeLevel() {}

    static boolean reviewEnabled() {
        return Boolean.getBoolean(REVIEW_PROPERTY) || Boolean.getBoolean(LECTURE_PROPERTY)
            || Boolean.getBoolean(DINING_PROPERTY) || Boolean.getBoolean(RESIDENTIAL_PROPERTY)
            || Boolean.getBoolean(FINISH_PROPERTY);
    }

    static LevelDefinition definition() {
        return selected().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition definition) {
        var binding = definition.socket("native_scene", 13);
        if (binding == null || !binding.id().equals(BINDING)) return null;
        var source = selected();
        if (!source.level().equals(definition))
            throw new IllegalArgumentException("St. Alban native geometry requires its measured scene definition");
        return source.scene();
    }

    private static final class Packaged {
        static final PackagedInvestigationLevel.Source SOURCE = load("");
    }

    private static final class Lecture {
        static final PackagedInvestigationLevel.Source SOURCE = load("lecture/");
    }

    private static final class Dining {
        static final PackagedInvestigationLevel.Source SOURCE = load("dining/");
    }

    private static final class Residential {
        static final PackagedInvestigationLevel.Source SOURCE = load("residential/");
    }

    private static final class SiteFinish {
        static final PackagedInvestigationLevel.Source SOURCE = load("site-finishes/");
    }

    private static PackagedInvestigationLevel.Source selected() {
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinish.SOURCE;
        if (Boolean.getBoolean(RESIDENTIAL_PROPERTY)) return Residential.SOURCE;
        if (Boolean.getBoolean(DINING_PROPERTY)) return Dining.SOURCE;
        return Boolean.getBoolean(LECTURE_PROPERTY) ? Lecture.SOURCE : Packaged.SOURCE;
    }

    private static PackagedInvestigationLevel.Source load(String directory) {
        var source = PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile(
            "academy", "St. Alban Academy", "surveyed-thresholds", DOCK,
            "academy-", "stone", "masonry", null, null), directory);
        var sealed = sealedIds();
        var raw = source.scene();
        var spaces = raw.spaces().stream().map(space -> sealed.contains(space.id())
            ? new NativeInvestigationScene.Space(space.id(), space.owner(), space.x0(), space.z0(),
                space.x1(), space.z1(), space.floor(), space.height(), space.outside(), false)
            : space).toList();
        if (spaces.size() != 61 || spaces.stream().filter(NativeInvestigationScene.Space::accessible).count() != 38)
            throw new IllegalStateException("Academy's 38 measured search spaces and 23 context volumes are required");
        var revisionSource = raw.revision() + "|academy-context-v1|" + sealed.stream().sorted().toList();
        var revision = hash(revisionSource.getBytes(StandardCharsets.UTF_8));
        var scene = new NativeInvestigationScene(raw.physics(), raw.model(), spaces, raw.doors(), revision);

        var level = source.level();
        var rooms = new ArrayList<>(level.rooms());
        var cargo = level.room(HouseMap.EXTRACTION_ROOM);
        rooms.set(cargo.id(), new Room(cargo.id(), cargo.name(), DOCK.x() + VanStaging.FRONT,
            DOCK.z() - VanStaging.INTERIOR_HALF_WIDTH, DOCK.x() + VanStaging.REAR,
            DOCK.z() + VanStaging.INTERIOR_HALF_WIDTH, cargo.y(), cargo.height(),
            cargo.finish(), cargo.acoustic(), cargo.spawn()));
        var sockets = new ArrayList<>(level.sockets());
        sockets.add(new Socket(BINDING, "native_scene", 13, DOCK.x(), DOCK.y(), DOCK.z(), DOCK.yaw(), revision));
        var measured = new LevelDefinition(level.id(), revision, level.title(), rooms, level.portals(), level.stairs(),
            level.voids(), level.props(), sockets, level.colliders(), DOCK, "academy", level.water(), level.sounds());
        return new PackagedInvestigationLevel.Source(measured, scene);
    }

    private static Set<String> sealedIds() {
        try (var manifest = AcademyNativeLevel.class.getResourceAsStream(PACKET + "source-hashes.tsv");
             var layout = AcademyNativeLevel.class.getResourceAsStream(PACKET + "runtime-input.tsv")) {
            if (manifest == null || layout == null) throw new IOException("Academy packet is missing");
            byte[] bytes = layout.readNBytes(2_000_001);
            String revision = hash(bytes);
            if (bytes.length > 2_000_000 || WharfNativeLevel.rows(manifest).stream().noneMatch(row ->
                    row.length == 2 && row[0].equals("runtime-input.tsv") && row[1].equals(revision)))
                throw new IOException("Academy context is outside the measured schedule");
            var sealed = new HashSet<String>();
            for (var row : WharfNativeLevel.rows(new ByteArrayInputStream(bytes))) {
                if (!row[0].equals("SPACE")) continue;
                if (row.length != 11 || !(row[10].equals("open") || row[10].equals("sealed")))
                    throw new IOException("Academy space has no measured access class");
                if (row[10].equals("sealed")) sealed.add(row[1]);
            }
            return Set.copyOf(sealed);
        } catch (IOException error) {
            throw new IllegalStateException("Cannot load Academy context boundaries", error);
        }
    }

    private static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
