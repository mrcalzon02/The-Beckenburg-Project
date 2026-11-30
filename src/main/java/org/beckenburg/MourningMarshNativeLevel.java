package org.beckenburg;

/** Packaged native review of Mourning Marsh. */
final class MourningMarshNativeLevel {
    static final String REVIEW_PROPERTY = "beckenburg.review.mourningMarshNative";
    private static final String FURNISHING_PROPERTY = "beckenburg.review.mourningMarshRoomFurnishings";

    private MourningMarshNativeLevel() {}

    private static final class Packaged {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-11", "marsh-review", "marsh", "wetland");
    }

    private static final class Furnished {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load(
            "wld-11", "marsh-review", "marsh", "wetland", "/org/beckenburg/sites/wld-11/rooms/");
    }

    private static SurveyedNativeLevel.Source selected() {
        return Boolean.getBoolean(FURNISHING_PROPERTY) ? Furnished.SOURCE : Packaged.SOURCE;
    }

    static LevelDefinition definition() {
        return selected().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        return selected().sceneFor(level);
    }
}
