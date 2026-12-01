package org.beckenburg;

/** Packaged scene of Gallows Pass Railway. */
final class GallowsNativeLevel {
    static final String TRACK_STORES_PROPERTY = "beckenburg.review.gallowsTrackStores";
    static final String TRACK_STORES_DIRECTORY = "/org/beckenburg/sites/wld-12/track-stores/";

    static final String FINISH_PROPERTY = "beckenburg.review.gallowsSiteFinishes";
    static final String FINISH_DIRECTORY = "/org/beckenburg/sites/wld-12/site-finishes/";

    private GallowsNativeLevel() {}

    private static final class Packaged {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-12", "railway", "gallows", "industrial");
    }

    private static final class TrackStores {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-12", "railway-stores",
                "gallows", "industrial", TRACK_STORES_DIRECTORY);
    }

    private static final class SiteFinishes {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-12", "railway-site-finishes",
                "gallows", "industrial", FINISH_DIRECTORY);
    }

    private static SurveyedNativeLevel.Source source() {
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinishes.SOURCE;
        return Boolean.getBoolean(TRACK_STORES_PROPERTY) ? TrackStores.SOURCE : Packaged.SOURCE;
    }

    static LevelDefinition definition() {
        return source().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        return source().sceneFor(level);
    }
}
