package org.beckenburg;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.beckenburg.LevelDefinition.Collider;
import org.beckenburg.LevelDefinition.Prop;
import org.beckenburg.LevelDefinition.Socket;

/** Fitted camp furnishings derived from the ordinary graded Blackpine definition. */
final class BlackpineCampFurnishings {
    static final String REVIEW_PROPERTY="beckenburg.review.blackpineFurnishings";
    static final String REVISION="blackpine-camp-furnishings-v1";
    static final Set<Integer> DESKS=Set.of(1,3,4,6,7,9,10,11);
    static final String CHAIR="chair_mp_5", BENCH="level_camp_bench", TABLE="dinner_table_1";
    static final String OFFCUTS="level_work_timber_offcuts";

    private BlackpineCampFurnishings() {}

    static LevelDefinition apply(LevelDefinition source) {
        var props=new ArrayList<>(source.props());
        var colliders=new ArrayList<>(source.colliders());
        var sockets=new ArrayList<>(source.sockets());
        for (int index=0;index<props.size();index++) {
            var p=props.get(index);
            if((p.mesh().equals(CHAIR)&&DESKS.contains(p.room())) || p.mesh().equals(BENCH)&&p.room()==2) {
                props.set(index,move(p,p.x(),p.y(),p.z(),Math.PI,p.support()));
                // The source body is centred and rectangular, so a half turn keeps its footprint.
            }
        }

        var hall=source.floorY(2);
        fit(props,colliders,BENCH,2,19.7,hall,36.74,0,.875,.34,.88);
        fit(props,colliders,TABLE,2,20.42,hall,44.22,0,.85,.55,.86);
        fit(props,colliders,BENCH,2,20.42,hall,43.06,0,.875,.34,.88);
        fit(props,colliders,BENCH,2,20.42,hall,45.38,Math.PI,.875,.34,.88);
        for(double x:new double[]{20.01,20.73}) {
            props.add(new Prop("plate_mp_1",2,x,hall+.861,44.06,1,0,0,0,.04,TABLE));
            props.add(new Prop("level_loose_mug_worn",2,x+.145,hall+.861,44.46,1,0,0,0,.11,TABLE));
        }
        props.add(new Prop("level_loose_tin_worn",2,20.08,hall+.861,37.72,1,.32,0,0,.170,TABLE));
        props.add(new Prop("level_loose_tin_worn",2,20.36,hall+.861,37.52,1,-.28,0,0,.170,TABLE));
        var shop=source.floorY(10);
        props.add(new Prop(OFFCUTS,10,60.67,shop,25.13,.46,0,.511,.521,.111,"floor"));
        colliders.add(new Collider(60.67,shop,25.13,.511,.521,.111,0));

        // The prior exterior-labelled barrels were placed within the building footprints.
        // Keep their north-facing feed and south-facing taps at the real exterior wall.
        var terrain=SiteTerrain.of(source);
        outsideBarrel(props,colliders,terrain,21.35,45.58,21.35,46.46);
        outsideBarrel(props,colliders,terrain,11.35,41.58,11.35,42.46);
        outsideBarrel(props,colliders,terrain,29.35,15.58,29.53,16.46);

        // The plate was hung over the sink opening. The existing prep table has a clear work surface.
        var dish=one(props,3,"plate_mp_1");
        props.replaceAll(p->p==dish?move(p,16.18,source.floorY(3)+.861,31.77,p.yaw(),TABLE):p);

        var crate=one(props,8,"wooden_crate_1");
        colliders.removeIf(c->c.x()==crate.x()&&c.y()==crate.y()&&c.z()==crate.z());
        colliders.add(new Collider(crate.x(),crate.y(),crate.z(),.36,.252,.36,0));
        props.replaceAll(p->p==crate?new Prop(p.mesh(),p.room(),p.x(),p.y(),p.z(),p.scale(),p.yaw(),.36,.252,.36,p.support()):p);
        var bench=one(props,8,"level_work_repair_bench");
        // Use the tabletop, rear pegboard and small protrusions instead of one invisible box up to the highest trim.
        colliders.removeIf(c->c.x()==bench.x()&&c.y()==bench.y()&&c.z()==bench.z());
        colliders.add(new Collider(47,bench.y(),46.689,1.225,.384,.923,0));
        colliders.add(new Collider(47,bench.y()+.923,46.378,1.215,.067,.722,0));
        colliders.add(new Collider(46.25,bench.y()+.923,47.06,.13,.242,.187,0));
        colliders.add(new Collider(47.945,bench.y()+.923,46.90,.11,.14,.233,0));
        var note=one(props,8,"level_trace_records");
        var newNote=move(note,46.64,bench.y()+.924,46.855,0,bench.mesh());
        props.replaceAll(p->p==note?newNote:p);
        for(int i=0;i<sockets.size();i++) {
            var s=sockets.get(i);
            if(s.id().equals("blackpine-story-SERVICE")) sockets.set(i,new Socket(s.id(),s.type(),s.room(),newNote.x(),newNote.y(),newNote.z(),s.yaw(),s.style()));
        }
        return new LevelDefinition(source.id(),REVISION,source.title(),source.rooms(),source.portals(),
            source.stairs(),source.voids(),props,sockets,colliders,source.dock(),source.ambience(),source.water(),source.sounds());
    }

    private static Prop move(Prop p,double x,double y,double z,double yaw,String support) {
        return new Prop(p.mesh(),p.room(),x,y,z,p.scale(),yaw,p.halfX(),p.halfZ(),p.height(),support);
    }

    private static void outsideBarrel(List<Prop> props,List<Collider> bodies,SiteTerrain terrain,double oldX,double oldZ,double x,double z) {
        var barrel=props.stream().filter(p->p.mesh().equals("level_camp_rainbarrel") && p.x()==oldX && p.z()==oldZ).findFirst().orElseThrow();
        double y=terrain.height(x,z);
        props.replaceAll(p->p==barrel?move(p,x,y,z,0,"floor"):p);
        bodies.removeIf(c->c.x()==oldX&&c.z()==oldZ || c.x()==oldX+.2&&c.z()==oldZ-.2);
        bodies.add(new Collider(x,y,z,.38,.38,1.18,0));
        bodies.add(new Collider(x+.2,y+1.18,z-.2,.04,.04,1.72,0));
    }

    private static Prop one(List<Prop> props,int room,String mesh) {
        var contents=props.stream().filter(p->p.room()==room&&p.mesh().equals(mesh)).toList();
        if(contents.size()!=1) throw new IllegalStateException("Expected exact camp prop "+room+" "+mesh);
        return contents.get(0);
    }

    private static void fit(List<Prop> props,List<Collider> bodies,String mesh,int room,double x,double y,double z,
                            double yaw,double halfX,double halfZ,double height) {
        props.add(new Prop(mesh,room,x,y,z,1,yaw,halfX,halfZ,height,"floor"));
        bodies.add(new Collider(x,y,z,halfX,halfZ,height,yaw));
    }
}
