package org.beckenburg;

import java.util.ArrayList;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Room;
import org.beckenburg.LevelDefinition.Socket;

/** Review-gated Hollowmere construction. Legacy saved farms retain their authored base. */
final class FarmhouseNativeLevel {
    static final String REVIEW_PROPERTY = "beckenburg.review.farmhouseNative";
    private static final String DOMESTIC_PROPERTY = "beckenburg.review.farmhouseDomesticFurnishings";
    static final String SERVICE_PROPERTY = "beckenburg.review.farmhouseServiceFurnishings";
    static final String FINISH_PROPERTY = "beckenburg.review.farmhouseSiteFinishes";
    private static final String BINDING = "farmhouse-measured-scene";
    private static final Dock DOCK = new Dock(26, 0, 44, -Math.PI / 2);

    private FarmhouseNativeLevel() {}

    static boolean reviewEnabled() {
        return Boolean.getBoolean(REVIEW_PROPERTY) || Boolean.getBoolean(DOMESTIC_PROPERTY)
            || Boolean.getBoolean(SERVICE_PROPERTY) || Boolean.getBoolean(FINISH_PROPERTY);
    }

    static LevelDefinition definition() {
        return selected().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition definition) {
        var binding = definition.socket("native_scene", 13);
        if (binding == null || !binding.id().equals(BINDING)) return null;
        var packaged = selected();
        if (!packaged.level().equals(definition))
            throw new IllegalArgumentException("Hollowmere native geometry requires its measured scene definition");
        return packaged.scene();
    }

    private static final class Packaged {
        static final PackagedInvestigationLevel.Source SOURCE = load("");
    }

    private static final class Domestic {
        static final PackagedInvestigationLevel.Source SOURCE = load("domestic/");
    }

    private static final class Service {
        static final PackagedInvestigationLevel.Source SOURCE = load("service-furnishings/");
    }

    private static final class SiteFinish {
        static final PackagedInvestigationLevel.Source SOURCE = load("site-finishes/");
    }

    private static PackagedInvestigationLevel.Source selected() {
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinish.SOURCE;
        if (Boolean.getBoolean(SERVICE_PROPERTY)) return Service.SOURCE;
        return Boolean.getBoolean(DOMESTIC_PROPERTY) ? Domestic.SOURCE : Packaged.SOURCE;
    }

    private static PackagedInvestigationLevel.Source load(String directory) {
        var source = PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile(
            "farmhouse", "Hollowmere Farm", "measured-architecture", DOCK,
            "hollowmere-", "wood", "timber", null, null), directory);
        var level = source.level();
        var rooms = new ArrayList<>(level.rooms());
        var cargo = level.room(HouseMap.EXTRACTION_ROOM);
        rooms.set(cargo.id(), new Room(cargo.id(), cargo.name(), DOCK.x() + VanStaging.FRONT,
            DOCK.z() - VanStaging.INTERIOR_HALF_WIDTH, DOCK.x() + VanStaging.REAR,
            DOCK.z() + VanStaging.INTERIOR_HALF_WIDTH, cargo.y(), cargo.height(),
            cargo.finish(), cargo.acoustic(), cargo.spawn()));
        var sockets = new ArrayList<>(level.sockets());
        sockets.add(new Socket(BINDING, "native_scene", 13, DOCK.x(), DOCK.y(), DOCK.z(),
            DOCK.yaw(), source.scene().revision()));
        var measured = new LevelDefinition(level.id(), source.scene().revision(), level.title(), rooms,
            level.portals(), level.stairs(), level.voids(), level.props(), sockets, level.colliders(), DOCK,
            "farm", level.water(), level.sounds());
        return new PackagedInvestigationLevel.Source(measured, source.scene());
    }
}
