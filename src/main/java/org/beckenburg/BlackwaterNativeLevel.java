package org.beckenburg;

import org.beckenburg.LevelDefinition.Dock;

/** Ordinary archive authority for the Blackwater review site. */
final class BlackwaterNativeLevel {
    static final String TITLE = "Blackwater Hydroelectric Dam";
    static final String REVIEW_PROPERTY = "beckenburg.review.blackwaterNative";
    static final String FURNISHINGS_PROPERTY = "beckenburg.review.blackwaterFurnishings";
    static final String FINISH_PROPERTY = "beckenburg.review.blackwaterSiteFinishes";
    static final String PROP_POLISH_PROPERTY = "beckenburg.review.blackwaterPropPolish";
    static final String SHIFT_REGISTER_PROPERTY = "beckenburg.review.blackwaterShiftRegister";

    private BlackwaterNativeLevel() {}

    private static final class Loaded {
        private static final PackagedInvestigationLevel.Source SOURCE = load("dam-with-ventilation", "");
    }

    private static final class Furnishings {
        private static final PackagedInvestigationLevel.Source SOURCE =
            load("blackwater-functional-furnishings", "functional-furnishings/");
    }

    private static final class SiteFinishes {
        private static final PackagedInvestigationLevel.Source SOURCE =
            load("blackwater-site-finishes", "site-finishes/");
    }

    private static final class PropPolish {
        private static final PackagedInvestigationLevel.Source SOURCE =
            load("blackwater-prop-polish", "prop-polish/");
    }

    private static final class ShiftRegister {
        private static final PackagedInvestigationLevel.Source SOURCE =
            load("blackwater-shift-register", "shift-register/");
    }

    static PackagedInvestigationLevel.Source packaged() {
        if (Boolean.getBoolean(SHIFT_REGISTER_PROPERTY)) return ShiftRegister.SOURCE;
        if (Boolean.getBoolean(PROP_POLISH_PROPERTY)) return PropPolish.SOURCE;
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinishes.SOURCE;
        return Boolean.getBoolean(FURNISHINGS_PROPERTY) ? Furnishings.SOURCE : Loaded.SOURCE;
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        var source = packaged();
        if (!source.level().equals(level)) {
            throw new IllegalArgumentException("Blackwater requires the exact authored revision");
        }
        return source.scene();
    }

    private static PackagedInvestigationLevel.Source load(String stem, String directory) {
        var source = PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile(
            "wld-09", TITLE, stem, new Dock(36, 0, 82, 0), "dam-",
            "metal", "concrete", "dam-closed-channel", "blackwater.water"), directory);
        var level = source.level();
        if (source.scene().doors().size() != 14 || HidingBudget.candidates(level).size() != 3
            || level.socket("generator", 10) == null || level.socket("breaker", 10) == null
            || level.water().placements().size() != 2) {
            throw new IllegalStateException("Incomplete Blackwater review source");
        }
        return source;
    }
}
