package org.beckenburg;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Set;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Socket;

/** Review-gated Blackthorn Manor measured scene and its stable gameplay owners. */
final class MansionNativeLevel {
    static final String REVIEW_PROPERTY = "beckenburg.review.mansionNative";
    private static final String SERVANTS_PROPERTY = "beckenburg.review.mansionServantsFurnishings";
    private static final String DINING_PROPERTY = "beckenburg.review.mansionDiningFurnishings";
    private static final String DRAWING_PROPERTY = "beckenburg.review.mansionDrawingFurnishings";
    static final String DOMESTIC_PROPERTY = "beckenburg.review.mansionDomesticFurnishings";
    static final String FINISH_PROPERTY = "beckenburg.review.mansionSiteFinishes";
    private static final String BINDING = "blackthorn-measured-scene";
    private static final Dock DOCK = new Dock(28, 0, 71, -Math.PI / 2);
    private static final Set<String> CONTEXT = Set.of("visitor-wc", "coats", "pantry", "cold-store", "refuse",
        "suite-bath", "guest-a-bath", "guest-b", "guest-b-entry", "guest-b-bath", "staff-bath");

    private MansionNativeLevel() {}

    static boolean reviewEnabled() {
        return Boolean.getBoolean(REVIEW_PROPERTY) || Boolean.getBoolean(SERVANTS_PROPERTY)
            || Boolean.getBoolean(DINING_PROPERTY) || Boolean.getBoolean(DRAWING_PROPERTY)
            || Boolean.getBoolean(DOMESTIC_PROPERTY) || Boolean.getBoolean(FINISH_PROPERTY);
    }

    static LevelDefinition definition() { return selected().level(); }

    static NativeInvestigationScene sceneFor(LevelDefinition definition) {
        var binding = definition.socket("native_scene", 13);
        if (binding == null || !binding.id().equals(BINDING)) return null;
        var packaged = selected();
        if (!packaged.level().equals(definition))
            throw new IllegalArgumentException("Blackthorn geometry requires its measured scene definition");
        return packaged.scene();
    }

    private static final class Packaged {
        static final PackagedInvestigationLevel.Source SOURCE = load("interior-stair-landings", "");
    }

    private static final class Furnished {
        static final PackagedInvestigationLevel.Source SOURCE = load("blackthorn-servants-furnishings", "servants/");
    }

    private static final class Dining {
        static final PackagedInvestigationLevel.Source SOURCE = load("blackthorn-servants-and-dining", "dining/");
    }

    private static final class Drawing {
        static final PackagedInvestigationLevel.Source SOURCE = load("blackthorn-servants-dining-and-drawing", "drawing/");
    }

    private static final class Domestic {
        static final PackagedInvestigationLevel.Source SOURCE = load("blackthorn-domestic-furnishings", "domestic/");
    }

    private static final class SiteFinish {
        static final PackagedInvestigationLevel.Source SOURCE = load("blackthorn-domestic-furnishings", "site-finishes/");
    }

    private static PackagedInvestigationLevel.Source selected() {
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinish.SOURCE;
        if (Boolean.getBoolean(DOMESTIC_PROPERTY)) return Domestic.SOURCE;
        if (Boolean.getBoolean(DRAWING_PROPERTY)) return Drawing.SOURCE;
        if (Boolean.getBoolean(DINING_PROPERTY)) return Dining.SOURCE;
        return Boolean.getBoolean(SERVANTS_PROPERTY) ? Furnished.SOURCE : Packaged.SOURCE;
    }

    private static PackagedInvestigationLevel.Source load(String stem, String directory) {
        var source = PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile(
            "mansion", "Blackthorn Manor", stem, DOCK, "blackthorn-", "stone", "masonry", null, null), directory);
        var raw = source.scene();
        // The measured context program reserves these spaces from mission objectives.
        // Physical seals still need their own render and collision checkpoint.
        var spaces = raw.spaces().stream().map(space -> CONTEXT.contains(space.id())
            ? new NativeInvestigationScene.Space(space.id(), space.owner(), space.x0(), space.z0(), space.x1(),
                space.z1(), space.floor(), space.height(), space.outside(), false) : space).toList();
        if (spaces.stream().filter(space -> !space.accessible()).count() != CONTEXT.size())
            throw new IllegalStateException("Blackthorn native packet lost a reserved context space");
        var scene = new NativeInvestigationScene(raw.physics(), raw.model(), spaces, raw.doors(), revision(raw.revision()));

        var level = source.level();
        var rooms = new ArrayList<>(level.rooms());
        var cargo = level.room(HouseMap.EXTRACTION_ROOM);
        rooms.set(cargo.id(), new Room(cargo.id(), cargo.name(), DOCK.x() + VanStaging.FRONT,
            DOCK.z() - VanStaging.INTERIOR_HALF_WIDTH, DOCK.x() + VanStaging.REAR,
            DOCK.z() + VanStaging.INTERIOR_HALF_WIDTH, cargo.y(), cargo.height(),
            cargo.finish(), cargo.acoustic(), cargo.spawn()));
        var sockets = new ArrayList<>(level.sockets());
        sockets.add(new Socket(BINDING, "native_scene", 13, DOCK.x(), DOCK.y(), DOCK.z(), DOCK.yaw(), scene.revision()));
        var measured = new LevelDefinition(level.id(), scene.revision(), level.title(), rooms,
            level.portals(), level.stairs(), level.voids(), level.props(), sockets, level.colliders(), DOCK,
            "mansion", level.water(), level.sounds());
        return new PackagedInvestigationLevel.Source(measured, scene);
    }

    private static String revision(String raw) {
        try {
            var manifest = raw + "|blackthorn-context-program-v1|" + CONTEXT.stream().sorted().toList();
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(manifest.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
