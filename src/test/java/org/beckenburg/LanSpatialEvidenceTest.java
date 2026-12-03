package org.beckenburg;

/** Spatial evidence requires a real host body close enough for the selected instrument. */
public final class LanSpatialEvidenceTest {
    static void ok(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    private record RangeBodies(LanWorld.Body near,LanWorld.Body distant,LanWorld.Body farther){}
    private static RangeBodies authoredRange(HouseMap map){
        for(int room=0;room<map.interiorRoomCount();room++){
            var origin=map.spawn(room);
            for(int ray=0;ray<32;ray++){
                double angle=ray*Math.PI/16;
                var near=bodyAt(map,room,origin,angle,1.2);
                var distant=bodyAt(map,room,origin,angle,3.0);
                var farther=bodyAt(map,room,origin,angle,3.7);
                if(near!=null&&distant!=null&&farther!=null)return new RangeBodies(near,distant,farther);
            }
        }
        throw new AssertionError("No authored room supports all instrument range fixtures");
    }
    private static LanWorld.Body bodyAt(HouseMap map,int room,LevelDefinition.Vec origin,double angle,double distance){
        double x=origin.x()+distance*Math.cos(angle),z=origin.z()+distance*Math.sin(angle);
        double y=map.groundHeight(x,z,room);
        if(map.roomAt(x,y,z)!=room||!map.traversable(x,y,z))return null;
        return new LanWorld.Body(x,y,z,0,room);
    }
    public static void main(String[] args){
        HouseMap map=new HouseMap();
        var fixture=authoredRange(map);
        var near=fixture.near();
        var distant=fixture.distant();
        var farther=fixture.farther();
        int anchor=near.room(),other=(anchor+1)%map.interiorRoomCount();
        LanCase caseFile=new LanCase(anchor,map);
        var baselineEmf=caseFile.scanSpatial(0,LanCase.Tool.EMF,near,anchor,map);
        var nearEmf=caseFile.scanSpatialMeasured(0,LanCase.Tool.EMF,near,anchor,map,0,anchor,9);
        var distantEmf=caseFile.scanSpatialMeasured(0,LanCase.Tool.EMF,distant,anchor,map,0,anchor,9);
        ok(nearEmf.accepted()&&!nearEmf.equals(baselineEmf)&&distantEmf.equals(baselineEmf),
                "EMF reads an event at 1.2m and ordinary background at 3.0m");
        var baselineAir=caseFile.scanSpatial(0,LanCase.Tool.THERMOMETER,distant,anchor,map);
        var distantAir=caseFile.scanSpatialMeasured(0,LanCase.Tool.THERMOMETER,distant,anchor,map,0,anchor,9);
        var fartherAir=caseFile.scanSpatialMeasured(0,LanCase.Tool.THERMOMETER,farther,anchor,map,0,anchor,9);
        ok(distantAir.accepted()&&!distantAir.equals(baselineAir)&&fartherAir.equals(baselineAir),
                "Temperature reads an event at 3.0m but loses it at 3.7m within the same room");
        ok(caseFile.scanSpatial(0,LanCase.Tool.SPIRIT_BOX,distant,anchor,map).message().startsWith("READING ")
                &&caseFile.scanSpatial(0,LanCase.Tool.SPIRIT_BOX,near,anchor,map).message().startsWith("READING "),
                "Near and distant spirit box scans give observations without a live utterance");
        ok(caseFile.evidenceCount()==0,"repeated measurements do not unlock clues");
        ok(!caseFile.scanSpatial(1,LanCase.Tool.EMF,new LanWorld.Body(near.x(),near.y(),near.z(),0,other),anchor,map)
                .accepted(),"mismatched body room rejected");
        ok(!caseFile.scanSpatial(1,LanCase.Tool.EMF,new LanWorld.Body(Double.NaN,near.y(),near.z(),0,anchor),anchor,map)
                .accepted(),"invalid body coordinate rejected");
        LanCase legacy=new LanCase(anchor,map);
        ok(legacy.scan(0,LanCase.Tool.EMF,anchor,anchor).message().startsWith("READING "),
                "room-only callers receive a measurement");
        ok(legacy.scanSpatial(0,LanCase.Tool.EMF,AuthoredTestSupport.body(map,other),anchor,map)
                .message().startsWith("READING "),"outside rooms give observations, never auto proof");
        System.out.println("PASS: real 3D instrument ranges, no remote evidence, body validation and room-mode compatibility");
    }
}
