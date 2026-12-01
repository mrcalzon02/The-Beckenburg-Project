package org.beckenburg;

/** Packaged scene of Gallows Pass Railway. */
final class GallowsNativeLevel {
    static final String BASELINE_PROPERTY = "beckenburg.review.gallowsBaseline";
    static final String TRACK_STORES_PROPERTY = "beckenburg.review.gallowsTrackStores";
    static final String TRACK_STORES_DIRECTORY = "/org/beckenburg/sites/wld-12/track-stores/";

    static final String FINISH_PROPERTY = "beckenburg.review.gallowsSiteFinishes";
    static final String FINISH_DIRECTORY = "/org/beckenburg/sites/wld-12/site-finishes/";

    static final String ROADHEAD_PROPERTY = "beckenburg.review.gallowsRoadhead";
    static final String ROADHEAD_DIRECTORY = "/org/beckenburg/sites/wld-12/roadhead/";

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

    private static final class Roadhead {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-12", "railway-arrival-closure",
                "gallows", "industrial", ROADHEAD_DIRECTORY);
    }

    private static SurveyedNativeLevel.Source source() {
        if (Boolean.getBoolean(ROADHEAD_PROPERTY)) return Roadhead.SOURCE;
        if (Boolean.getBoolean(FINISH_PROPERTY)) return SiteFinishes.SOURCE;
        if (Boolean.getBoolean(TRACK_STORES_PROPERTY)) return TrackStores.SOURCE;
        return Boolean.getBoolean(BASELINE_PROPERTY) ? Packaged.SOURCE : SiteFinishes.SOURCE;
    }

    static LevelDefinition definition() {
        return source().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        return source().sceneFor(level);
    }
}
