package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.beckenburg.LevelDefinition.Socket;
import org.beckenburg.LevelDefinition.Vec;

/** Measures the authored confessional approach and the blackout candle additions. */
final class ParishDevotionalReview {
    private static final HouseMap.Site SITE=HouseMap.Site.CHURCH;
    static final List<Vec> APPROACH=List.of(new Vec(16,0,22),new Vec(15.05,0,20),new Vec(14,0,20),
        new Vec(13.2,0,20),new Vec(12.55,0,20),new Vec(12.55,0,19.10));

    public static void main(String[] args)throws Exception{
        if(args.length!=1)throw new IllegalArgumentException("ParishDevotionalReview <receipt.tsv>");
        System.clearProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY);
        System.setProperty(ParishNativeLevel.FINISH_PROPERTY,"true");
        var parent=new HouseMap(SITE);
        System.setProperty(ParishNativeLevel.DEVOTIONAL_PROPERTY,"true");
        var map=new HouseMap(SITE);
        require(map.valid()&&RitualSites.valid(map)&&map.level().rooms().equals(parent.level().rooms())
            &&map.level().portals().equals(parent.level().portals()),"Parish room or door authority changed");
        require(!map.level().revision().equals(parent.level().revision())
            &&HouseMap.forNetworkRevision(SITE,map.level().revision()).nativeInvestigation()==map.nativeInvestigation(),
            "Devotional variant is absent from named network dispatch");
        var rows=new ArrayList<>(List.of("check\tresult","revision\t"+map.level().revision(),
            "collision_sha256\t"+map.nativeInvestigation().physics().sha256()));
        confessional(map,rows);
        candles(map,parent,rows);
        Files.write(Path.of(args[0]),rows);
        System.out.println("PASS Parish confessional approach, tuck and exit, real hiding, ghost rules and blackout sconces");
    }

    private static void confessional(HouseMap map,List<String> rows){
        var cover=map.level().socket("hide",3);
        require(LevelClosets.confessional(cover)&&cover.id().equals("parish-confessional-booth"),"Missing measured confessional");
        var inside=LevelClosets.world(cover,0,0,0);
        var path=new ArrayList<>(APPROACH);
        path.add(inside);
        map.configureHiding(100);
        for(boolean crouched:List.of(false,true)){
            sweep(map,path,HunterPosture.height(crouched));
            Collections.reverse(path);
            sweep(map,path,HunterPosture.height(crouched));
            Collections.reverse(path);
        }
        var outside=LevelClosets.world(cover,0,0,.75);
        var eye=new Vec(inside.x(),inside.y()+HunterPosture.STANDING_EYE,inside.z());
        for(double x:new double[]{11.05,11.65,12.10}){
            var from=new Vec(x,1.62,20.22);
            require(!map.nativeInvestigation().physics().clearSight(from,eye),
                "The tucked stance is visible from the main aisle "+from);
        }
        require(!LevelClosets.inside(cover,outside.x(),outside.y(),outside.z()),"Open aisle entered cover bounds");
        require(!LanGhostSpatial.hidingPocketAt(map,3,outside.x(),outside.y(),outside.z())
            &&LanGhostSpatial.hidingPocketAt(map,3,inside.x(),inside.y(),inside.z()),
            "Protection includes the aisle or misses the tucked player");
        require(LevelClosets.blocks(map.level(),outside,inside,100),"Ghost exclusion disagrees with the authored pocket");
        var session=new InvestigationSession(map,InvestigationSession.Role.CLERIC,42);
        require(!session.toggleHide(outside.x(),outside.y(),outside.z()),"Could hide from the open aisle");
        require(session.toggleHide(inside.x(),inside.y(),inside.z())&&session.hidden(),"Player could not hide behind the screen");
        require(session.toggleHide(inside.x(),inside.y(),inside.z())&&!session.hidden(),"Player could not emerge");
        require(session.toggleHide(inside.x(),inside.y(),inside.z()),"Player could not re-enter cover");
        var shuffle=LevelClosets.world(cover,.12,0,0);
        session.tick(shuffle.x(),shuffle.y(),shuffle.z(),false);
        require(!session.hidden(),"Moving did not expose the player");
        map.configureHiding(0);
        require(!session.toggleHide(inside.x(),inside.y(),inside.z())&&!session.hidden()
            &&!LanGhostSpatial.hidingPocketAt(map,3,inside.x(),inside.y(),inside.z()),"Zero-cover contract still permits hiding");
        sweep(map,path,HunterPosture.STANDING_HEIGHT);
        rows.add("confessional\tPASS L09 and turning approach in both postures, occluded standing eye, solo hide/reveal/movement, host ghost exclusion and zero-cover access");
    }

    private static void sweep(HouseMap map,List<Vec> route,double height){
        Vec from=route.get(0);
        require(map.traversable(from.x(),from.y(),from.z(),height),"Blocked route start "+from);
        for(var next:route.subList(1,route.size())){
            double dx=next.x()-from.x(),dz=next.z()-from.z();
            int steps=Math.max(1,(int)Math.ceil(Math.hypot(dx,dz)/.25));
            var start=from;
            for(int step=1;step<=steps;step++){
                from=map.resolveMove(from,start.x()+dx*step/steps,start.z()+dz*step/steps,height);
                require(from!=null,"Body sweep blocked toward "+next+" at "+step+"/"+steps);
            }
            require(Math.abs(from.y()-next.y())<.05,"Route left the physical floor near "+next);
        }
    }

    private static void candles(HouseMap map,HouseMap parent,List<String> rows){
        var previous=candleSockets(parent.level());
        var current=candleSockets(map.level());
        require(previous.size()==2&&current.containsAll(previous),"Existing chancel candle group changed");
        var sconceSockets=current.stream().filter(socket->!previous.contains(socket)).toList();
        require(sconceSockets.stream().filter(s->s.room()==0).count()==6
            &&sconceSockets.stream().filter(s->s.room()==5).count()==2,"Missing nave or side chapel candles");
        var level=map.level();
        var originalSockets=level.sockets().stream().filter(s->!sconceSockets.contains(s)).toList();
        var unlitLevel=new LevelDefinition(level.id(),level.revision(),level.title(),level.rooms(),level.portals(),
            level.stairs(),level.voids(),level.props(),originalSockets,level.colliders(),level.dock(),level.ambience(),
            level.water(),level.sounds());
        var lit=new FixtureLighting(map);
        var unlit=new FixtureLighting(new HouseMap(SITE,unlitLevel,null,map.nativeInvestigation()));
        var blackout=new RoomLighting();
        blackout.setBreaker(false);
        lit.frame(blackout,0);
        unlit.frame(blackout,0);
        for(var sconce:sconceSockets){
            require(lit.sources().stream().anyMatch(s->s.kind()==FixtureLighting.Kind.FIRELIGHT&&s.room()==sconce.room()
                &&s.x()==sconce.x()&&s.y()==sconce.y()&&s.z()==sconce.z()),"Missing real candle source "+sconce.id());
            double towardAisle=sconce.room()==5||sconce.x()<22?1:-1;
            double x=sconce.x()+towardAisle*.52,y=sconce.y()-.47;
            var visible=lit.sample(sconce.room(),x,y,sconce.z());
            var dark=unlit.sample(sconce.room(),x,y,sconce.z());
            require(visible.r()>dark.r()+.02,"No warm candle contribution during blackout "+sconce.id());
            rows.add(sconce.id()+"\tPASS source and warm nearby receiver with breaker off");
        }
    }

    private static List<Socket> candleSockets(LevelDefinition level){
        return level.sockets().stream().filter(s->s.style().equals(FixtureLighting.CANDLE_GROUP_STYLE)).toList();
    }

    private static void require(boolean condition,String why){if(!condition)throw new AssertionError(why);}
}
