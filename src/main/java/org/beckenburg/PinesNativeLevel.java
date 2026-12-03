package org.beckenburg;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Packaged scene of Eight Pines Motor Lodge. */
final class PinesNativeLevel {
    static final String BASELINE_PROPERTY = "beckenburg.review.eightPinesBaseline";
    static final String LAUNDRY_PROPERTY = "beckenburg.review.eightPinesLaundry";
    static final String LAUNDRY_DIRECTORY = "/org/beckenburg/sites/wld-16/laundry/";
    static final String ROADHEAD_PROPERTY = "beckenburg.review.eightPinesRoadhead";
    static final String ROADHEAD_DIRECTORY = "/org/beckenburg/sites/wld-16/roadhead/";
    static final String EAST_VERGE_PROPERTY = "beckenburg.review.eightPinesEastVerge";
    static final String EAST_VERGE_DIRECTORY = "/org/beckenburg/sites/wld-16/east-verge/";
    static final String NORTH_RIDGE_PROPERTY = "beckenburg.review.eightPinesNorthRidge";
    static final String NORTH_RIDGE_DIRECTORY = "/org/beckenburg/sites/wld-16/north-ridge/";
    static final String CORNER_RETURNS_PROPERTY = "beckenburg.review.eightPinesCornerReturns";
    static final String CORNER_RETURNS_DIRECTORY = "/org/beckenburg/sites/wld-16/corner-returns/";
    static final String WEST_ARRIVAL_PROPERTY = "beckenburg.review.eightPinesWestArrival";
    static final String WEST_ARRIVAL_DIRECTORY = "/org/beckenburg/sites/wld-16/west-arrival/";
    static final String TOWN_ROAD_PROPERTY = "beckenburg.review.eightPinesTownRoad";
    static final String TOWN_ROAD_DIRECTORY = "/org/beckenburg/sites/wld-16/town-road/";
    static final String GUEST_BATH_PROPERTY = "beckenburg.review.eightPinesGuestBath";
    static final String GUEST_BATH_DIRECTORY = "/org/beckenburg/sites/wld-16/guest-bath/";
    static final String GUEST_BATH_ROSTER_PROPERTY = "beckenburg.review.eightPinesGuestBathRoster";
    static final String GUEST_BATH_ROSTER_DIRECTORY = "/org/beckenburg/sites/wld-16/guest-bath-roster/";
    static final String HOUSEKEEPING_PROPERTY = "beckenburg.review.eightPinesHousekeeping";
    static final String HOUSEKEEPING_DIRECTORY = "/org/beckenburg/sites/wld-16/housekeeping/";
    static final String MANAGER_BATH_PROPERTY = "beckenburg.review.eightPinesManagerBath";
    static final String MANAGER_BATH_DIRECTORY = "/org/beckenburg/sites/wld-16/manager-bath/";
    static final String MANAGER_LIVING_PROPERTY = "beckenburg.review.eightPinesManagerLiving";
    static final String MANAGER_LIVING_DIRECTORY = "/org/beckenburg/sites/wld-16/manager-living/";
    static final String HEATING_PLANT_PROPERTY = "beckenburg.review.eightPinesHeatingPlant";
    static final String HEATING_PLANT_DIRECTORY = "/org/beckenburg/sites/wld-16/heating-plant/";
    static final String MANAGER_STORY_PROPERTY = "beckenburg.review.eightPinesManagerStory";
    static final String MANAGER_STORY_BASELINE_PROPERTY = "beckenburg.review.eightPinesManagerStoryBaseline";
    static final String MANAGER_STORY_DIRECTORY = "/org/beckenburg/sites/wld-16/manager-story/";
    static final String MANAGER_TOILET_FIT_DIRECTORY = "/org/beckenburg/sites/wld-16/manager-toilet-fit/";
    private static final Set<NativeInvestigationScene> TOWN_ROAD_SCENES =
            Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));

    private PinesNativeLevel() {}

    private static SurveyedNativeLevel.Source loadTownRoad(String stem, String directory) {
        var source = SurveyedNativeLevel.load("wld-16", stem, "pines", "domestic", directory);
        TOWN_ROAD_SCENES.add(source.scene());
        return source;
    }

    private static final class Packaged {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge", "pines", "domestic");
    }

    private static final class Laundry {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-laundry",
                "pines", "domestic", LAUNDRY_DIRECTORY);
    }

    private static final class Roadhead {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-south-bank",
                "pines", "domestic", ROADHEAD_DIRECTORY);
    }

    private static final class EastVerge {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-east-verge",
                "pines", "domestic", EAST_VERGE_DIRECTORY);
    }

    private static final class NorthRidge {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-north-ridge",
                "pines", "domestic", NORTH_RIDGE_DIRECTORY);
    }

    private static final class CornerReturns {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-corner-returns",
                "pines", "domestic", CORNER_RETURNS_DIRECTORY);
    }

    private static final class WestArrival {
        private static final SurveyedNativeLevel.Source SOURCE = SurveyedNativeLevel.load("wld-16", "motor-lodge-west-arrival",
                "pines", "domestic", WEST_ARRIVAL_DIRECTORY);
    }

    private static final class TownRoad {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-town-road", TOWN_ROAD_DIRECTORY);
    }

    private static final class GuestBath {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-guest-bath", GUEST_BATH_DIRECTORY);
    }

    private static final class GuestBathRoster {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-guest-bath-roster",
                GUEST_BATH_ROSTER_DIRECTORY);
    }

    private static final class Housekeeping {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-housekeeping", HOUSEKEEPING_DIRECTORY);
    }

    private static final class ManagerBath {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-manager-bath", MANAGER_BATH_DIRECTORY);
    }

    private static final class ManagerLiving {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-manager-living", MANAGER_LIVING_DIRECTORY);
    }

    private static final class HeatingPlant {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-heating-plant", HEATING_PLANT_DIRECTORY);
    }

    private static final class ManagerStory {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-manager-story", MANAGER_STORY_DIRECTORY);
    }

    private static final class ManagerToiletFit {
        private static final SurveyedNativeLevel.Source SOURCE = loadTownRoad("motor-lodge-manager-toilet-fit", MANAGER_TOILET_FIT_DIRECTORY);
    }

    private static SurveyedNativeLevel.Source source() {
        if (Boolean.getBoolean(MANAGER_STORY_PROPERTY)) return ManagerToiletFit.SOURCE;
        if (Boolean.getBoolean(MANAGER_STORY_BASELINE_PROPERTY)) return ManagerStory.SOURCE;
        if (Boolean.getBoolean(HEATING_PLANT_PROPERTY)) return HeatingPlant.SOURCE;
        if (Boolean.getBoolean(MANAGER_LIVING_PROPERTY)) return ManagerLiving.SOURCE;
        if (Boolean.getBoolean(MANAGER_BATH_PROPERTY)) return ManagerBath.SOURCE;
        if (Boolean.getBoolean(HOUSEKEEPING_PROPERTY)) return Housekeeping.SOURCE;
        if (Boolean.getBoolean(GUEST_BATH_ROSTER_PROPERTY)) return GuestBathRoster.SOURCE;
        if (Boolean.getBoolean(GUEST_BATH_PROPERTY)) return GuestBath.SOURCE;
        if (Boolean.getBoolean(TOWN_ROAD_PROPERTY)) return TownRoad.SOURCE;
        if (Boolean.getBoolean(WEST_ARRIVAL_PROPERTY)) return WestArrival.SOURCE;
        if (Boolean.getBoolean(CORNER_RETURNS_PROPERTY)) return CornerReturns.SOURCE;
        if (Boolean.getBoolean(NORTH_RIDGE_PROPERTY)) return NorthRidge.SOURCE;
        if (Boolean.getBoolean(EAST_VERGE_PROPERTY)) return EastVerge.SOURCE;
        if (Boolean.getBoolean(ROADHEAD_PROPERTY)) return Roadhead.SOURCE;
        if (Boolean.getBoolean(LAUNDRY_PROPERTY)) return Laundry.SOURCE;
        return Boolean.getBoolean(BASELINE_PROPERTY) ? Packaged.SOURCE : ManagerToiletFit.SOURCE;
    }

    static LevelDefinition definition() {
        return source().level();
    }

    static NativeInvestigationScene sceneFor(LevelDefinition level) {
        return source().sceneFor(level);
    }

    static boolean isTownRoad(NativeInvestigationScene scene) {
        // Only loaded signed scenes are registered, so a contact never initializes another variant.
        return TOWN_ROAD_SCENES.contains(scene);
    }
}
