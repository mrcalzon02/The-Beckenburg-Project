package org.beckenburg;

/** Physical floor/room-bounded coverage shared by host detectors and the van map. */
public final class SensorCoverage {
    private SensorCoverage(){}
    public static double radius(VanSensorStations.Station station){
        if(!VanSensorStations.supported(station.tool()))throw new IllegalArgumentException("unsupported sensor");
        return EquipmentTiers.stage(station.tool(),station.tier()).reachCm()/100d;
    }
    /** Same measured floor, even when multiple architectural spaces share one gameplay owner.
     * Old room-only sources retain the original owner boundary.
     */
    static boolean sameFloor(HouseMap map,VanSensorStations.Station station,int room,double x,double y,double z){
        if(map==null||station==null||room!=station.room()||!Double.isFinite(x+y+z))return false;
        double floor=station.floor(map);
        if(!Double.isFinite(floor))return false;
        var plan=map.sitePlan();
        int origin=plan.positionPage(map,room,station.x(),floor,station.z());
        int target=plan.positionPage(map,room,x,y,z);
        return origin>=0&&origin==target;
    }
    /** Find real support near the deployed device's floor for a 2D plan sample.
     * A known XYZ station cannot inherit the other storey's support.
     */
    static double sampleFloor(HouseMap map,VanSensorStations.Station station,double x,double z){
        if(map==null||station==null||!Double.isFinite(x+z))return Double.NaN;
        double origin=station.floor(map);
        if(!Double.isFinite(origin))return Double.NaN;
        if(map.nativeInvestigation()==null)return map.groundHeight(x,z,station.room());
        Double support=map.supportNear(x,z,origin);
        if(support!=null&&sameFloor(map,station,station.room(),x,support,z))return support;
        // For a sloping floor, try the ordinary support query, but never accept
        // a different architectural floor or room at the resulting coordinates.
        double candidate=map.groundHeight(x,z,station.room());
        return sameFloor(map,station,station.room(),x,candidate,z)?candidate:Double.NaN;
    }
    public static boolean contains(HouseMap map,VanSensorStations.Station station,
                                   int room,double x,double z){
        if(map==null||station==null||room!=station.room()||!Double.isFinite(x+z)
                ||Math.hypot(x-station.x(),z-station.z())>radius(station))return false;
        return contains(map,station,room,x,sampleFloor(map,station,x,z),z);
    }
    /** Movement carries the actual host body XYZ, not a reconstructed floor. */
    public static boolean contains(HouseMap map,VanSensorStations.Station station,
                                   int room,double x,double y,double z){
        if(map==null||station==null||room!=station.room()||!Double.isFinite(x+y+z)
                ||Math.hypot(x-station.x(),z-station.z())>radius(station)
                ||!sameFloor(map,station,room,x,y,z))return false;
        double sourceY=station.floor(map)+1.0,targetY=y+1.0;
        return map.roomAt(x,targetY,z)==room
            &&map.roomAt(station.x(),sourceY,station.z())==room
            &&map.clearLineOfSight(station.x(),sourceY,station.z(),x,targetY,z);
    }
    /** A sound source may be mounted above the floor. Use its true elevation to
     * reject a different storey, then use the same physical floor footprint
     * as the existing microphone and plan coverage.
     */
    static boolean containsSound(HouseMap map,VanSensorStations.Station station,
                                 int room,double x,double y,double z){
        return sameFloor(map,station,room,x,y,z)&&contains(map,station,room,x,z);
    }
}
