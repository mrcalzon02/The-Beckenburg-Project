package org.beckenburg;

import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Collider;
import org.beckenburg.LevelDefinition.Prop;
import org.beckenburg.LevelDefinition.Vec;

/** Packaged scene of Morrow Point Lightstation. */
final class MorrowNativeLevel {
    private static final String ENTRY_PROPERTY = "beckenburg.review.morrowEntryFurnishings";
    private static final String KITCHEN_PROPERTY = "beckenburg.review.morrowKitchenFurnishings";
    static final List<String> PROP_MODELS = List.of("chair_mp_5", "wooden_crate_1", "wooden_crate_2");
    private MorrowNativeLevel() {}

    private static final class Packaged {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-14", "lightstation", "morrow", "coast");
    }

    private static final class Furnished {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-14", "lightstation-furnished-entry", "morrow", "coast", "/org/beckenburg/sites/wld-14/furnished/");
    }

    private static final class Kitchen {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-14", "lightstation-furnished-kitchen", "morrow", "coast", "/org/beckenburg/sites/wld-14/kitchen/");
    }

    static boolean reviewFurnishings() {
        return Boolean.getBoolean(ENTRY_PROPERTY) || Boolean.getBoolean(KITCHEN_PROPERTY);
    }

    private static SurveyedNativeLevel.Source fittedSource() {
        return Boolean.getBoolean(KITCHEN_PROPERTY) ? Kitchen.SOURCE : Furnished.SOURCE;
    }

    static LevelDefinition furnishedDefinition() {
        return fittedSource().level();
    }

    static LevelDefinition definition() {
        return Packaged.SOURCE.level();
    }

    static boolean is(LevelDefinition level) {
        return level.id().equals("wld-14");
    }

    static int ownerAt(double x, double y, double z) {
        return Packaged.SOURCE.scene().ownerAt(x, y, z);
    }

    static LevelDefinition withProps(List<Prop> props) {
        var base = definition();
        if (props.isEmpty()) return base;
        var bodies = new ArrayList<Collider>(props.size());
        for (var prop : props) {
            validateProp(prop);
            bodies.add(LevelPlans.propCollider(prop));
        }
        validateOverlap(props);
        return new LevelDefinition(base.id(), base.revision(), base.title(), base.rooms(), base.portals(),
            base.stairs(), base.voids(), props, base.sockets(), bodies, base.dock(), base.ambience(),
            base.water(), base.sounds());
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        if (definition().equals(level)) return Packaged.SOURCE.scene();
        if (level.props().isEmpty() && reviewFurnishings()) return fittedSource().sceneFor(level);
        if (!withProps(level.props()).equals(level))
            throw new IllegalArgumentException("Morrow Point requires its packaged scene and valid floor props");
        return Packaged.SOURCE.scene();
    }

    static void validateProp(Prop prop) {
        if (!PROP_MODELS.contains(prop.mesh()) || !"floor".equals(prop.support()))
            throw new IllegalArgumentException("Choose a Morrow Point floor prop from the asset palette");
        if (!Double.isFinite(prop.x() + prop.y() + prop.z() + prop.scale() + prop.yaw()
                + prop.halfX() + prop.halfZ() + prop.height()) || prop.scale() <= 0 || prop.scale() > 10)
            throw new IllegalArgumentException("Invalid Morrow Point prop transform");
        var bounds = SceneRenderer.castleBounds(prop.mesh());
        if (Math.abs(prop.halfX() - bounds[3] * prop.scale() / 2) > 1e-7
                || Math.abs(prop.halfZ() - bounds[5] * prop.scale() / 2) > 1e-7
                || Math.abs(prop.height() - bounds[4] * prop.scale()) > 1e-7)
            throw new IllegalArgumentException("Morrow Point collision follows the scaled model footprint");
        if (prop.room() < 0 || prop.room() >= 14 || ownerAt(prop.x(), prop.y(), prop.z()) != prop.room())
            throw new IllegalArgumentException("Place the prop in its measured lightstation room");

        var scene = Packaged.SOURCE.scene();
        double c = Math.cos(prop.yaw()), s = Math.sin(prop.yaw());
        int columns = Math.max(2, (int)Math.ceil(2 * prop.halfX() / .24));
        int rows = Math.max(2, (int)Math.ceil(2 * prop.halfZ() / .24));
        for (int i = 0; i <= columns; i++) for (int j = 0; j <= rows; j++) {
            double u = (2.0 * i / columns - 1) * prop.halfX();
            double v = (2.0 * j / rows - 1) * prop.halfZ();
            double x = prop.x() + c * u - s * v, z = prop.z() + s * u + c * v;
            var ground = scene.physics().support(x, z, prop.y(), .02);
            var foot = new Vec(x, prop.y() + .025, z);
            var top = new Vec(x, foot.y() + prop.height(), z);
            if (ground == null || scene.ownerAt(x, ground.y(), z) != prop.room()
                    || scene.physics().bodyBlocked(foot, Math.min(2.5, Math.max(.06, prop.height())), .03)
                    || !scene.physics().clearSight(foot, top))
                throw new IllegalArgumentException("The prop footprint must clear solid scenery on a supported floor");
        }
        for (var room : definition().rooms()) {
            var spawn = room.spawn();
            if (covers(prop, spawn.x(), spawn.y(), spawn.z(), .38))
                throw new IllegalArgumentException("Keep the " + room.name() + " spawn clear");
        }
        for (var portal : definition().portals())
            if (covers(prop, portal.x(), portal.y(), portal.z(), portal.width() / 2 + .35))
                throw new IllegalArgumentException("Keep the lightstation passage clear");
        for (var socket : definition().sockets())
            if (covers(prop, socket.x(), socket.y(), socket.z(), .40))
                throw new IllegalArgumentException("Keep the " + socket.id() + " socket clear");
    }

    static void validateOverlap(List<Prop> props) {
        for (int i = 0; i < props.size(); i++) validateOverlap(props.get(i), props, i, i);
    }

    static void validateOverlap(Prop prop, List<Prop> props, int replaced, int limit) {
        for (int i = 0; i < limit; i++) {
            var other = props.get(i);
            if (i != replaced && prop.y() < other.y() + other.height()
                    && other.y() < prop.y() + prop.height()
                    && overlapsAxes(prop, other) && overlapsAxes(other, prop))
                throw new IllegalArgumentException("Morrow Point floor props must have separate footprints");
        }
    }

    private static boolean overlapsAxes(Prop a, Prop b) {
        double dx = b.x() - a.x(), dz = b.z() - a.z();
        double c = Math.cos(a.yaw()), s = Math.sin(a.yaw());
        double dc = Math.abs(Math.cos(b.yaw() - a.yaw())), ds = Math.abs(Math.sin(b.yaw() - a.yaw()));
        return Math.abs(c * dx + s * dz) < a.halfX() + dc * b.halfX() + ds * b.halfZ()
            && Math.abs(c * dz - s * dx) < a.halfZ() + dc * b.halfZ() + ds * b.halfX();
    }

    private static boolean covers(Prop prop, double x, double y, double z, double clearance) {
        if (y < prop.y() - .24 || y > prop.y() + prop.height() + .24) return false;
        double c = Math.cos(prop.yaw()), s = Math.sin(prop.yaw());
        double dx = x - prop.x(), dz = z - prop.z();
        return Math.abs(c * dx + s * dz) < prop.halfX() + clearance
            && Math.abs(c * dz - s * dx) < prop.halfZ() + clearance;
    }
}
