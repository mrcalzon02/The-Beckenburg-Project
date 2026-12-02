package org.beckenburg;

import java.util.List;

/** XYZ deployment, height-bounded retrieval, legacy packet decoding and native floor isolation. */
public final class SensorElevationTest {
    private static void check(boolean condition,String detail){if(!condition)throw new AssertionError(detail);}
    public static void main(String[] args){
        var map=NativeMapReview.open(HouseMap.Site.PRISON);
        var plan=map.sitePlan();
        var ground=map.spawn(0);var upper=map.spawn(7);var lower=map.spawn(11);
        check(ground.y()==0&&upper.y()>3&&lower.y()<0,"Prison fixture floors changed");
        for(int owner:new int[]{0,7,11}){
            var point=map.spawn(owner);
            var node=new VanSensorStations.Station(owner+1,0,"MOTION_SENSOR",owner,
                point.x(),point.y(),point.z(),EquipmentTiers.Tier.II);
            check(node.hasElevation()&&node.floor(map)==point.y(),"Explicit placement Y lost");
            check(plan.sensorPage(map,node)==plan.positionPage(map,owner,point.x(),point.y(),point.z()),"Wrong floor");
            var decoded=VanSensorStations.Station.decode(map,LanProtocol.parts(node.frame(true)));
            check(decoded.equals(node)&&LanProtocol.parts(node.frame(false)).size()==9,"XYZ/legacy wire shape");
            var old=VanSensorStations.Station.decode(map,LanProtocol.parts(node.frame(false)));
            check(!old.hasElevation()&&Double.isNaN(old.y()),"Legacy packet fabricated an elevation");
            check(SensorCoverage.contains(map,node,owner,point.x(),point.y(),point.z()),"Physical placement not covered");
            check(!SensorCoverage.contains(map,node,owner,point.x(),point.y()+6,point.z()),"Different elevation detected");
            var laser=new VanSensorStations.Station(owner+1,0,"LASER_GRID",owner,
                point.x(),point.y(),point.z(),EquipmentTiers.Tier.I);
            check(StructuredLightVolume.beams(map,laser).stream().allMatch(b->Math.abs(b.a().y()-(point.y()+1))<.001)
                &&!StructuredLightVolume.beams(map,laser).isEmpty(),"Laser beam origin lost elevation");
        }
        var nodes=new VanSensorStations();
        var a=nodes.placeOrRetrieve(0,"MOTION_SENSOR",0,ground.x(),0,ground.z(),EquipmentTiers.Tier.II).placed();
        var b=nodes.placeOrRetrieve(0,"MOTION_SENSOR",0,ground.x(),3.4,ground.z(),EquipmentTiers.Tier.II).placed();
        check(a!=null&&b!=null&&a.id()!=b.id()&&nodes.count(0,"MOTION_SENSOR")==2,"Overlapping heights retrieved each other");
        check(nodes.placeOrRetrieve(0,"MOTION_SENSOR",0,ground.x(),0,ground.z(),EquipmentTiers.Tier.II).removed().id()==a.id()
            &&nodes.at(b.id())!=null,"Pickup removed another floor's node");
        check(nodes.snapshot(false).size()==2&&LanProtocol.parts(nodes.snapshot(false).get(1)).size()==9
            &&LanProtocol.parts(nodes.snapshot(true).get(1)).size()==10,"Reconnect snapshot negotiation");
        // A real stacked owner exists in the Prison plant-stair survey. Search
        // measured support for two different accessible datums without inventing a room.
        int overlap=0;
        for(var lo:plan.all())for(var hi:plan.all()){
            if(!lo.accessible()||!hi.accessible()||lo.owner()!=hi.owner()||lo.owner()>=12||hi.datum()-lo.datum()<1.6)continue;
            double x0=Math.max(lo.x0(),hi.x0()),x1=Math.min(lo.x1(),hi.x1());
            double z0=Math.max(lo.z0(),hi.z0()),z1=Math.min(lo.z1(),hi.z1());
            if(x1<=x0||z1<=z0)continue;
            double x=(x0+x1)/2,z=(z0+z1)/2;
            var low=new VanSensorStations.Station(21,0,"MOTION_SENSOR",lo.owner(),x,lo.datum(),z,EquipmentTiers.Tier.II);
            var high=new VanSensorStations.Station(22,0,"MOTION_SENSOR",hi.owner(),x,hi.datum(),z,EquipmentTiers.Tier.II);
            // Only count real surveyed ownership, not hypothetical overlapping boxes.
            if(plan.sensorPage(map,low)<0||plan.sensorPage(map,high)<0)continue;
            check(plan.sensorPage(map,low)!=plan.sensorPage(map,high),"Same-owner floor alias");
            check(!SensorCoverage.sameFloor(map,low,hi.owner(),x,hi.datum(),z),"Motion crossed surveyed storeys");
            check(!SensorCoverage.containsSound(map,low,hi.owner(),x,hi.datum(),z),"Microphone crossed surveyed storeys");
            check(plan.sensorPage(map,new VanSensorStations.Station(23,0,"MOTION_SENSOR",lo.owner(),x,z,EquipmentTiers.Tier.I))<0,
                "Legacy ambiguous placement must remain unresolved");
            overlap++;
        }
        check(overlap>0,"No same-owner stacked surveyed fixture was exercised");
        System.out.println("PASS real Prison ground/upper/cellar node origins, "+overlap+" stacked owner pairs, XYZ/legacy packets, floor-specific retrieval and optical origin");
    }
}
