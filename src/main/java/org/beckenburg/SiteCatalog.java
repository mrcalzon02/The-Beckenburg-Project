package org.beckenburg;

import java.util.Objects;

/** A location is selectable only when its authored production geometry can be built. */
public final class SiteCatalog {
    private SiteCatalog(){}
    public enum Location {
        HOUSE(MissionSites.title("HOUSE")), MANSION(MissionSites.title("MANSION")), PRISON(MissionSites.title("PRISON")),
        ASYLUM(MissionSites.title("ASYLUM")), SCHOOL(MissionSites.title("SCHOOL")), FARMHOUSE(MissionSites.title("FARMHOUSE")),
        ACADEMY(MissionSites.title("ACADEMY")), COLLEGE(MissionSites.title("COLLEGE")),
        CHURCH(MissionSites.title("CHURCH")), USER("User authored level"),
        HOLLOW_CREEK(MissionSites.title("HOLLOW_CREEK")),
        SEACLIFF(MissionSites.title("SEACLIFF")),
        BLACKPINE(MissionSites.title("BLACKPINE")),
        LOOKOUT(MissionSites.title("LOOKOUT")),
        MINE(MissionSites.title("MINE")),
        WHARF(WharfNativeLevel.TITLE),
        CEMETERY(CemeteryNativeLevel.TITLE),
        MORTUARY(CemeteryNativeLevel.ANNEX_TITLE),
        NORTHWATCH(NorthwatchNativeLevel.TITLE),
        BLACKWATER(BlackwaterNativeLevel.TITLE),
        MONASTERY(MonasteryNativeLevel.TITLE),
        RED_MESA(MissionSites.title("RED_MESA")),
        MOURNING_MARSH(MissionSites.title("MOURNING_MARSH")),
        GREYWATER(MissionSites.title("GREYWATER")),
        GALLOWS(MissionSites.title("GALLOWS")),
        MORROW(MissionSites.title("MORROW")),
        ELARA(MissionSites.title("ELARA")),
        PINES(MissionSites.title("PINES")),
        CINDER(MissionSites.title("CINDER"));
        public final String label;
        private volatile Boolean geometryValidated;
        Location(String label){this.label=label;}
        /** Catalog entries are shipped choices. Browsing must not load their scene assets. */
        boolean listed(){
            return this==USER?UserLevelLibrary.activeId()!=null:!Boolean.FALSE.equals(geometryValidated);
        }
        /** Authoring availability is static per build. Do not rebuild a complete
         * 15-room level every time Swing paints a combo-box label. */
        public synchronized boolean playable(){
            if(this==USER)return UserLevelLibrary.activeId()!=null;
            if(geometryValidated!=null)return geometryValidated;
            try{geometryValidated=LevelPlans.build(HouseMap.Site.valueOf(name())).rooms().size()==15;}
            catch(IllegalArgumentException unavailable){geometryValidated=false;}
            return geometryValidated;
        }
        @Override public String toString(){
            String userLevel=this==USER?UserLevelLibrary.activeId():null;
            return (userLevel==null?label:label+" ("+userLevel+")")
                +((this==USER?userLevel!=null:listed())?" / PLAYABLE":" / IN PRODUCTION");
        }
    }
    public enum Conditions {
        STANDARD("Normal weather",1.0,1.0,true),
        BLACKOUT("Power outage",1.0,1.15,false),
        FOGBOUND("Heavy ground fog",.88,2.0,true);
        public final String label;
        private final double light,fog;
        private final boolean powered;
        Conditions(String label,double light,double fog,boolean powered){
            this.label=label;this.light=light;this.fog=fog;this.powered=powered;
        }
        public double lightMultiplier(){return light;}
        public double fogMultiplier(){return fog;}
        public boolean initiallyPowered(){return powered;}
        @Override public String toString(){return label;}
    }
    static Location[] soloLocations(){
        return Location.values();
    }
    static Location[] freePlayLocations(){
        return java.util.Arrays.stream(soloLocations()).filter(Location::listed).toArray(Location[]::new);
    }
    static HouseMap.Site[] lanLocations(){
        var choices=java.util.EnumSet.noneOf(HouseMap.Site.class);
        for(Location location:freePlayLocations())choices.add(HouseMap.Site.valueOf(location.name()));
        return choices.toArray(HouseMap.Site[]::new);
    }
    public static void requirePlayable(Location chosen){
        if(!Objects.requireNonNull(chosen).playable())
            throw new IllegalArgumentException(chosen.label+" has no shipped level geometry");
    }
    /**
     * Multiplayer lists the entire HouseMap.Site authoring roster, which can
     * contain native prototypes before they receive a public contract entry.
     * Never throw during lobby construction or silently advertise an
     * uncatalogued site as an active mission.
     */
    public static boolean playable(HouseMap.Site site){
        Objects.requireNonNull(site,"site");
        try{return Location.valueOf(site.name()).playable();}
        catch(IllegalArgumentException notYetCatalogued){return false;}
    }
    public static HouseMap.Site mapFor(Location chosen){
        requirePlayable(chosen);
        return HouseMap.Site.valueOf(chosen.name());
    }
}
