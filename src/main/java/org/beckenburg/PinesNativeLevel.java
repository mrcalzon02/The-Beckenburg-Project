package org.beckenburg;

/** Packaged scene of Eight Pines Motor Lodge. */
final class PinesNativeLevel {
    static final String LAUNDRY_PROPERTY = "beckenburg.review.eightPinesLaundry";
    static final String LAUNDRY_DIRECTORY = "/org/beckenburg/sites/wld-16/laundry/";

    private PinesNativeLevel() {}

    private static final class Packaged {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge", "pines", "domestic");
    }

    private static final class Laundry {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-laundry",
                "pines", "domestic", LAUNDRY_DIRECTORY);
    }

    private static SurveyedNativeLevel.Source source() {
        return Boolean.getBoolean(LAUNDRY_PROPERTY) ? Laundry.SOURCE : Packaged.SOURCE;
    }

    static LevelDefinition definition() {
        return source().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        return source().sceneFor(level);
    }
}
