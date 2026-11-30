package org.beckenburg;

/** Packaged native review of Greywater Cannery. */
final class GreywaterNativeLevel {
    static final String PROCESSING_PROPERTY = "beckenburg.review.greywaterProcessingFurnishings";
    static final String FINISH_PROPERTY = "beckenburg.review.greywaterSiteFinishes";
    static final String EQUIPMENT_PROPERTY = "beckenburg.review.greywaterProductionEquipment";
    static final String REFUSE_PROPERTY = "beckenburg.review.greywaterRefuse";
    private GreywaterNativeLevel() {}

    private static final class Packaged {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-13", "greywater-review", "greywater", "industrial");
    }

    private static final class Processing {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-13", "greywater-review", "greywater", "industrial", "/org/beckenburg/sites/wld-13/processing/");
    }

    private static final class SiteFinishes {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-13", "greywater-review", "greywater", "industrial", "/org/beckenburg/sites/wld-13/site-finishes/");
    }

    private static final class ProductionEquipment {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-13", "greywater-review", "greywater", "industrial", "/org/beckenburg/sites/wld-13/production-equipment/");
    }

    private static final class Refuse {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-13", "greywater-review", "greywater", "industrial", "/org/beckenburg/sites/wld-13/refuse/");
    }

    private static SurveyedNativeLevel.Source selected() {
        if (Boolean.getBoolean(REFUSE_PROPERTY)) return Refuse.SOURCE;
        if (Boolean.getBoolean(EQUIPMENT_PROPERTY)) return ProductionEquipment.SOURCE;
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinishes.SOURCE;
        return Boolean.getBoolean(PROCESSING_PROPERTY) ? Processing.SOURCE : Packaged.SOURCE;
    }

    static LevelDefinition definition() {
        return selected().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        return selected().sceneFor(level);
    }
}
