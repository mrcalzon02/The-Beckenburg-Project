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

/** Measured St. Brigid Parish review. Ordinary dispatch and legacy saves keep their existing source. */
final class ParishNativeLevel {
    static final String REVIEW_PROPERTY = "beckenburg.review.parishNative";
    private static final String VESTRY_PROPERTY = "beckenburg.review.parishVestryFit";
    private static final String CHAPEL_PROPERTY = "beckenburg.review.parishChapelFit";
    private static final String NAVE_PROPERTY = "beckenburg.review.parishNaveFurnishings";
    private static final String ARCHITECTURE_PROPERTY = "beckenburg.review.parishArchitecture";
    private static final String DETAIL_PROPERTY = "beckenburg.review.parishDetail";
    static final String SERVICE_FURNISHINGS_PROPERTY = "beckenburg.review.parishServiceFurnishings";
    static final String FINISH_PROPERTY = "beckenburg.review.parishSiteFinishes";
    static final String DEVOTIONAL_PROPERTY = "beckenburg.review.parishDevotionalFurnishings";
    static final String MUSIC_ARCHIVE_PROPERTY = "beckenburg.review.parishMusicArchive";
    private static final String BINDING = "parish-measured-scene";
    private static final Dock DOCK = new Dock(22, 0, 51, -Math.PI / 2);
    private static final Set<String> VAULTS = Set.of("vault-west-a", "vault-west-b", "vault-east", "vault-north");

    private ParishNativeLevel() {}

    static boolean reviewEnabled() {
        return Boolean.getBoolean(REVIEW_PROPERTY) || Boolean.getBoolean(VESTRY_PROPERTY)
            || Boolean.getBoolean(CHAPEL_PROPERTY) || Boolean.getBoolean(NAVE_PROPERTY)
            || Boolean.getBoolean(ARCHITECTURE_PROPERTY) || Boolean.getBoolean(DETAIL_PROPERTY)
            || Boolean.getBoolean(SERVICE_FURNISHINGS_PROPERTY) || Boolean.getBoolean(FINISH_PROPERTY)
            || Boolean.getBoolean(DEVOTIONAL_PROPERTY) || Boolean.getBoolean(MUSIC_ARCHIVE_PROPERTY);
    }

    static LevelDefinition definition() {
        return selected().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition definition) {
        var binding = definition.socket("native_scene", 13);
        if (binding == null || !binding.id().equals(BINDING)) return null;
        var packaged = selected();
        if (!packaged.level().equals(definition))
            throw new IllegalArgumentException("St. Brigid native geometry requires its measured scene definition");
        return packaged.scene();
    }

    private static final class Packaged {
        static final PackagedInvestigationLevel.Source SOURCE = load("fitted-approaches", "", false);
    }

    private static final class Vestry {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-vestry-fit", "vestry/", false);
    }

    private static final class Chapel {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-chapel-fit", "chapel/", false);
    }

    private static final class Nave {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-nave-fit", "nave/", true);
    }

    private static final class Architecture {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-architecture", "architecture/", true);
    }

    private static final class Detail {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-detail", "detail/", true);
    }

    private static final class ServiceFurnishings {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-service-furnishings", "service-furnishings/", true);
    }

    private static final class SiteFinishes {
        static final PackagedInvestigationLevel.Source SOURCE = load("parish-site-finishes", "site-finishes/", true);
    }

    private static final class Devotional {
        static final PackagedInvestigationLevel.Source SOURCE =
            load("parish-devotional-furnishings", "devotional-furnishings/", true);
    }

    private static final class MusicArchive {
        static final PackagedInvestigationLevel.Source SOURCE =
            load("parish-music-archive", "music-archive/", true);
    }

    private static PackagedInvestigationLevel.Source selected() {
        if (Boolean.getBoolean(MUSIC_ARCHIVE_PROPERTY)) return MusicArchive.SOURCE;
        if (Boolean.getBoolean(DEVOTIONAL_PROPERTY)) return Devotional.SOURCE;
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinishes.SOURCE;
        if (Boolean.getBoolean(SERVICE_FURNISHINGS_PROPERTY)) return ServiceFurnishings.SOURCE;
        if (Boolean.getBoolean(DETAIL_PROPERTY)) return Detail.SOURCE;
        if (Boolean.getBoolean(ARCHITECTURE_PROPERTY)) return Architecture.SOURCE;
        if (Boolean.getBoolean(NAVE_PROPERTY)) return Nave.SOURCE;
        if (Boolean.getBoolean(CHAPEL_PROPERTY)) return Chapel.SOURCE;
        return Boolean.getBoolean(VESTRY_PROPERTY) ? Vestry.SOURCE : Packaged.SOURCE;
    }

    private static PackagedInvestigationLevel.Source load(String stem, String directory, boolean useLocalLayout) {
        var profile = new PackagedInvestigationLevel.Profile(
            "church", "St. Brigid Parish", stem, DOCK, "parish-", "stone", "masonry", null, null);
        var source = useLocalLayout ? PackagedInvestigationLevel.loadWithLocalLayout(profile, directory)
            : PackagedInvestigationLevel.load(profile, directory);
        var raw = source.scene();
        var spaces = raw.spaces().stream().map(space -> VAULTS.contains(space.id())
            ? new NativeInvestigationScene.Space(space.id(), space.owner(), space.x0(), space.z0(),
                space.x1(), space.z1(), space.floor(), space.height(), space.outside(), false)
            : space).toList();
        if (spaces.stream().filter(space -> !space.accessible()).count() != VAULTS.size())
            throw new IllegalStateException("St. Brigid native packet lost a sealed burial vault");
        var scene = new NativeInvestigationScene(raw.physics(), raw.model(), spaces, raw.doors(),
            sealedRevision(raw.revision()));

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
            "church", level.water(), level.sounds());
        return new PackagedInvestigationLevel.Source(measured, scene);
    }

    private static String sealedRevision(String revision) {
        try {
            var manifest = revision + "|parish-sealed-vaults-v1|" + VAULTS.stream().sorted().toList();
            var hash = MessageDigest.getInstance("SHA-256").digest(manifest.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
