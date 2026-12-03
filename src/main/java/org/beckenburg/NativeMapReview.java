package org.beckenburg;

import java.util.EnumSet;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;

/** Explicit read-only source authority for the packaged surveyed maps.
 * The ordinary document editor still owns legacy .bscn sources. Do not pass
 * baked geometry into its prop/partition composer until an actual mesh adapter exists.
 */
final class NativeMapReview {
    private NativeMapReview(){}
    private static final EnumSet<HouseMap.Site> SITES=EnumSet.of(
        HouseMap.Site.ASYLUM,HouseMap.Site.PRISON,HouseMap.Site.SCHOOL,HouseMap.Site.COLLEGE,
        HouseMap.Site.SEACLIFF,HouseMap.Site.LOOKOUT,HouseMap.Site.MINE,HouseMap.Site.WHARF,
        HouseMap.Site.CEMETERY,HouseMap.Site.MORTUARY,HouseMap.Site.NORTHWATCH,
        HouseMap.Site.BLACKWATER,HouseMap.Site.MONASTERY,HouseMap.Site.RED_MESA,
        HouseMap.Site.MOURNING_MARSH,HouseMap.Site.GREYWATER,HouseMap.Site.GALLOWS,
        HouseMap.Site.MORROW,HouseMap.Site.ELARA,HouseMap.Site.PINES,HouseMap.Site.CINDER);

    static List<HouseMap.Site> sites(){return List.copyOf(SITES);}
    static boolean institutional(HouseMap.Site site){
        return switch(site){case ASYLUM,PRISON,SCHOOL,COLLEGE -> true;default -> false;};
    }

    static LevelDefinition source(HouseMap.Site site){
        if(!SITES.contains(site))throw new IllegalArgumentException("No surveyed native packet for "+site);
        // Explicit reconstruction selection never changes a JVM review property,
        // user library selection or saved built-in document.
        return switch(site){
            case ASYLUM -> AsylumNativeLevel.definition();
            case PRISON -> PrisonNativeLevel.definition();
            case SCHOOL -> SchoolNativeLevel.definition();
            case COLLEGE -> CollegeNativeLevel.definition();
            default -> LevelPlans.buildSource(site);
        };
    }

    static HouseMap open(HouseMap.Site site){
        var map=new HouseMap(site,source(site));
        if(map.nativeInvestigation()==null)
            throw new IllegalStateException("Missing measured native scene for "+site);
        return map;
    }

    record Stop(String label,NativeInvestigationScene.Space space){
        @Override public String toString(){return label;}
    }

    static List<Stop> stops(HouseMap map){
        var result=new java.util.ArrayList<Stop>();
        result.add(new Stop("Expedition van (supported cargo spawn)",null));
        for(var s:map.nativeInvestigation().spaces())
            result.add(new Stop(s.id()+" / owner "+s.owner()+" / "+s.floor()+" m"+
                (s.accessible()?(s.outside()?" / exterior":""):" / SEALED"),s));
        return List.copyOf(result);
    }

    /** Every jump is explicitly requested by the reviewer and validated against
     * actual HCS2 standing support and the same body solver used in gameplay.
     * No arbitrary center or guessed room floor is used as a fallback.
     */
    static Vec standingPoint(HouseMap map,Stop stop){
        var space=stop.space();
        if(space==null){
            var van=map.spawn(HouseMap.EXTRACTION_ROOM);
            return map.traversable(van.x(),van.y(),van.z())?van:null;
        }
        if(!space.accessible())return null;
        var spawn=map.spawn(space.owner());
        if(inside(map,space,spawn))return spawn;
        double[] fractions={.5,.25,.75,.1,.9,.375,.625,.15,.85};
        var physics=map.nativeInvestigation().physics();
        for(double fx:fractions)for(double fz:fractions){
            double x=space.x0()+fx*(space.x1()-space.x0());
            double z=space.z0()+fz*(space.z1()-space.z0());
            var floor=physics.support(x,z,space.floor(),space.outside()?1.4:.25);
            if(floor==null)continue;
            var p=new Vec(x,floor.y(),z);
            if(inside(map,space,p))return p;
        }
        return null;
    }

    private static boolean inside(HouseMap map,NativeInvestigationScene.Space space,Vec point){
        var actual=map.nativeInvestigation().spaceAt(point.x(),point.y(),point.z());
        return space.equals(actual)&&map.roomAt(point.x(),point.y(),point.z())==space.owner()
            &&map.traversable(point.x(),point.y(),point.z());
    }
}
