package org.beckenburg;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Host-owned, physically placed field monitoring stations. No ghost identity packets. */
public final class VanSensorStations {
    public record Station(int id,int owner,String tool,int room,double x,double y,double z,
                          EquipmentTiers.Tier tier) {
        /** Legacy packets and old tests have no trustworthy placement elevation. */
        public Station(int id,int owner,String tool,int room,double x,double z,EquipmentTiers.Tier tier){
            this(id,owner,tool,room,x,Double.NaN,z,tier);
        }
        public Station {
            if(id<1||id>999999999||owner<0||owner>=6||room<0||room>=HouseMap.INDOOR_ROOMS
                    ||!supported(tool)||!Double.isFinite(x)||!Double.isFinite(z)
                    ||(!Double.isNaN(y)&&(!Double.isFinite(y)||Math.abs(y)>50))||tier==null)
                throw new IllegalArgumentException("invalid sensor station");
        }
        public boolean hasElevation(){return Double.isFinite(y);}
        /** All live placements are XYZ. Legacy consumers still receive the old nine fields. */
        public String frame(){return frame(true);}
        public String frame(boolean elevated){
            String legacy="SENSOR|PLACE|"+id+"|"+owner+"|"+tool+"|"+room+"|"
                +Math.round(x*1000)+"|"+Math.round(z*1000)+"|"+tier;
            return elevated&&hasElevation()?legacy+"|"+Math.round(y*1000):legacy;
        }
        public static Station decode(HouseMap map,List<String> p){
            if((p.size()!=9&&p.size()!=10)||!p.get(0).equals("SENSOR")||!p.get(1).equals("PLACE"))
                throw new IllegalArgumentException("invalid sensor placement packet");
            return new Station(LanProtocol.integer(p.get(2),1,999999999),
                LanProtocol.integer(p.get(3),0,5),p.get(4),
                LanProtocol.integer(p.get(5),0,HouseMap.INDOOR_ROOMS-1),
                LanProtocol.worldX(map,p.get(6)),
                p.size()==10?LanProtocol.integer(p.get(9),-50000,50000)/1000.0:Double.NaN,
                LanProtocol.worldZ(map,p.get(7)),EquipmentTiers.Tier.valueOf(p.get(8)));
        }
        /** Never infer one of multiple overlapping native floors for a legacy device. */
        public double floor(HouseMap map){
            if(hasElevation())return y;
            var plan=map.sitePlan();
            int page=plan.sensorPage(map,room,x,z);
            if(page<0)return Double.NaN;
            if(!plan.surveyed())return map.groundHeight(x,z,room);
            Double supported=map.supportNear(x,z,plan.floors().get(page));
            return supported!=null&&plan.positionPage(map,room,x,supported,z)==page?supported:Double.NaN;
        }
        public String model(){
            if(tool.equals("EMF_ARRAY")||tool.equals("THERMAL_BEACON"))
                return EquipmentModelCatalog.variant(tool,tier,"node");
            return EquipmentModelCatalog.model(tool,tier);
        }
    }
    public record Change(Station placed,Station removed){
        public Change {
            if((placed==null)==(removed==null))
                throw new IllegalArgumentException("exactly one placement or removal");
        }
    }
    private final Map<Integer,Station> stations=new LinkedHashMap<>();
    private int nextId=1;

    public static boolean supported(String tool){
        return "EMF_ARRAY".equals(tool)||"THERMAL_BEACON".equals(tool)
            ||"MOTION_SENSOR".equals(tool)||"SOUND_SENSOR".equals(tool)||"LASER_GRID".equals(tool);
    }
    public static int capacity(String tool,EquipmentTiers.Tier tier){
        if(!supported(tool)||tier==null)throw new IllegalArgumentException("unknown array");
        return switch(tool){
            case "EMF_ARRAY" -> switch(tier){case I->2;case II->3;case III->5;};
            case "THERMAL_BEACON" -> switch(tier){case I->2;case II->4;case III->6;};
            case "MOTION_SENSOR","SOUND_SENSOR","LASER_GRID" ->
                switch(tier){case I->1;case II->2;case III->3;};
            default -> throw new IllegalArgumentException("unknown station");
        };
    }
    public Change placeOrRetrieve(int owner,String tool,int room,double x,double z,
                                  EquipmentTiers.Tier tier){
        return placeOrRetrieve(owner,tool,room,x,Double.NaN,z,tier);
    }
    public Change placeOrRetrieve(int owner,String tool,int room,double x,double y,double z,
                                  EquipmentTiers.Tier tier){
        if(owner<0||owner>=6||room<0||room>=HouseMap.INDOOR_ROOMS
                ||!Double.isFinite(x)||!Double.isFinite(z)
                ||(!Double.isNaN(y)&&(!Double.isFinite(y)||Math.abs(y)>50)))
            throw new IllegalArgumentException("station requires a real indoor hunter position");
        int max=capacity(tool,tier);
        int count=0;
        for(Station station:stations.values())if(station.owner()==owner
                &&station.tool().equals(tool)){
            count++;
            boolean sameHeight=Double.isNaN(y)?!station.hasElevation():
                station.hasElevation()&&Math.abs(station.y()-y)<=.55;
            if(station.room()==room&&sameHeight&&Math.hypot(station.x()-x,station.z()-z)<=.8){
                stations.remove(station.id());
                return new Change(null,station);
            }
        }
        if(count>=max)
            throw new IllegalArgumentException("array full: retrieve a nearby node first");
        if(nextId>=1000000000)throw new IllegalStateException("station identifiers exhausted");
        Station placed=new Station(nextId++,owner,tool,room,x,y,z,tier);
        stations.put(placed.id(),placed);
        return new Change(placed,null);
    }
    public List<Station> all(){return List.copyOf(stations.values());}
    public Station at(int id){return stations.get(id);}
    public int count(int owner,String tool){
        Objects.requireNonNull(tool);
        int count=0;
        for(Station s:stations.values())if(s.owner()==owner&&s.tool().equals(tool))count++;
        return count;
    }
    public List<String> snapshot(){return snapshot(true);}
    public List<String> snapshot(boolean elevated){
        List<String> frames=new ArrayList<>();
        frames.add("SENSOR|RESET");
        for(Station station:stations.values())frames.add(station.frame(elevated));
        return List.copyOf(frames);
    }
}
