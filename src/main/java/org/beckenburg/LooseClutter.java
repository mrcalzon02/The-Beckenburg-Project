package org.beckenburg;
import java.io.IOException;
import java.util.*;
import org.beckenburg.LevelDefinition.*;

/** Bounded 10 Hz host simulation, swept at 200 Hz. Clients submit intent only. */
public final class LooseClutter {
    public enum Kind {
        MUG(.10,.056,.35,"A chipped earthenware mug; tea stains mark the rim."),
        BOTTLE(.052,.14,.75,"A corked stoneware bottle with an old faded label."),
        BOOK(.14,.022,.55,"A clothbound household ledger with foxed, uneven pages."),
        TIN(.065,.085,.30,"A dented tea canister with a removable-looking fitted lid."),
        BOWL(.10,.041,.45,"A blue pottery bowl, worn around the foot and rim."),
        TOY(.105,.08,.18,"A small wooden locomotive with four carved wheels."),
        FRAME(.11,.111,.40,"An inherited easel frame containing a faded blank mount."),
        CANDLESTICK(.067,.165,.85,"A tarnished brass candlestick and an unlit wax stump."),
        FISH_TIN(.05,.045,.085,"A rusty cannery tin from the rejects.");
        final double radius,half,mass;public final String description;
        Kind(double radius,double half,double mass,String description){this.radius=radius;this.half=half;this.mass=mass;this.description=description;}
        public String mesh(){return "level_loose_"+name().toLowerCase(Locale.ROOT)+"_worn";}
    }
    private static final int DOMESTIC_KINDS=Kind.CANDLESTICK.ordinal()+1;

    /** A packaged loose object declares the exact physical component under its pivot. */
    static final class NativePlacements {
        private record Placement(Socket socket,Kind kind,String bearing){}
        private final Map<String,Placement> byId=new LinkedHashMap<>();

        Socket add(String site,String[] row)throws IOException{
            if(row.length!=9||byId.size()>=120||byId.containsKey(row[1])||row[4].isBlank())
                throw new IOException("Invalid native belonging");
            try{
                int owner=Integer.parseInt(row[2]);
                var kind=Kind.valueOf(row[3]);
                double x=Double.parseDouble(row[5]),y=Double.parseDouble(row[6]),z=Double.parseDouble(row[7]);
                double yaw=Double.parseDouble(row[8]);
                if(owner<0||owner>=HouseMap.ROOM_COUNT||!Double.isFinite(x+y+z+yaw))
                    throw new IllegalArgumentException("Invalid measured placement");
                SiteStories.nativeBelonging(site,row[1]);
                var socket=new Socket(row[1],"native_loose",owner,x,y,z,yaw,kind.name());
                byId.put(socket.id(),new Placement(socket,kind,row[4]));
                return socket;
            }catch(IllegalArgumentException invalid){
                throw new IOException("Invalid native belonging "+row[1],invalid);
            }
        }

        void verify(NativeInvestigationScene scene)throws IOException{
            for(var placement:byId.values()){
                var s=placement.socket();
                requireBearing(scene,placement,s.x(),s.z());
                if(placement.kind()==Kind.FISH_TIN){
                    double edge=placement.kind().radius*.92;
                    requireBearing(scene,placement,s.x()-edge,s.z());
                    requireBearing(scene,placement,s.x()+edge,s.z());
                    requireBearing(scene,placement,s.x(),s.z()-edge);
                    requireBearing(scene,placement,s.x(),s.z()+edge);
                }
                if(scene.spaces().stream().noneMatch(space->space.accessible()&&space.owner()==s.room()
                        &&space.contains(s.x(),s.y(),s.z())))
                    throw new IOException("Belonging outside its authored space "+s.id());
            }
        }

        private static void requireBearing(NativeInvestigationScene scene,Placement placement,double x,double z)
            throws IOException{
            var physics=scene.physics();
            var bearing=physics.supportForLooseObject(x,z,placement.socket().y(),.006);
            if(bearing==null||!physics.componentName(physics.triangle(bearing.triangle()).component()).equals(placement.bearing()))
                throw new IOException("Missing physical support for "+placement.socket().id());
        }
    }
    public record Observer(int seat,double x,double y,double z,double yaw,double pitch,boolean exposed,double eye){
        public Observer(int seat,double x,double y,double z,double yaw,double pitch,boolean exposed){this(seat,x,y,z,yaw,pitch,exposed,HunterPosture.STANDING_EYE);}
        public Observer {if(!Double.isFinite(eye)||eye<.8||eye>1.7)throw new IllegalArgumentException("observer eye height");}
        public double eyeY(){return y+eye;}
    }
    public record State(int id,Kind kind,double x,double y,double z,double yaw,double roll,int holder){}
    public record Hit(int seat,int damage,int object){}
    public record Noise(double x,double y,double z,double speed){}
    private final List<Noise> noises=new ArrayList<>();
    private final Map<Integer,String> authoredDescriptions=new HashMap<>();
    private final Map<String,Integer> authoredItems=new HashMap<>();
    public synchronized List<Noise> drainNoises(){var result=List.copyOf(noises);noises.clear();return result;}
    private void noise(Item i,double speed){if(speed>1.2&&noises.size()<8)noises.add(new Noise(i.x,i.y,i.z,speed));}
    private static final class Item {
        int id,holder=-1,immunity,thrower=-1;Kind kind;double x,y,z,vx,vy,vz,yaw,roll,spin;boolean armed;
        private final Vec home;
        private final double homeYaw;
        Item(int id,Kind kind,double x,double bottom,double z,double yaw){
            this.id=id;this.kind=kind;this.x=x;this.y=bottom+kind.half;this.z=z;this.yaw=yaw;
            home=new Vec(x,this.y,z);homeYaw=yaw;
        }
        void restore(){
            x=home.x();y=home.y();z=home.z();yaw=homeYaw;
            vx=vy=vz=roll=spin=0;holder=thrower=-1;immunity=0;armed=false;
        }
        State state(){return new State(id,kind,x,y,z,yaw,roll,holder);}
        double extent(){return Math.abs(Math.cos(roll))*kind.half+Math.abs(Math.sin(roll))*kind.radius;}
    }
    private final HouseMap map;private final CastleClutterWorld castle;
    private final boolean authoredContacts,nativeContacts,worldGroundContacts;private final List<Item> items=new ArrayList<>();
    private final int[] last={-1000,-1000,-1000,-1000,-1000,-1000};
    public LooseClutter(HouseMap map){
        this.map=Objects.requireNonNull(map);castle=null;
        authoredContacts=map.level().sockets().stream().anyMatch(s->s.type().equals("authored-clutter"));
        nativeContacts=map.nativeInvestigation()!=null&&map.level().sockets().stream().anyMatch(s->s.type().equals("native_loose"));
        worldGroundContacts=WorldTerrainSurface.walking(map.level());seed();
    }
    LooseClutter(CastleHubMap map){this.map=null;authoredContacts=false;nativeContacts=false;worldGroundContacts=false;castle=new CastleClutterWorld(map);for(var s:castle.seeds())items.add(new Item(s.id(),s.kind(),s.x(),s.bottom(),s.z(),s.yaw()));}
    private boolean clearSight(double ax,double ay,double az,double bx,double by,double bz){return castle==null?map.clearLineOfSight(ax,ay,az,bx,by,bz):castle.clearSight(ax,ay,az,bx,by,bz);}
    private boolean clearPath(double ax,double ay,double az,double bx,double by,double bz,double radius,double half){return castle==null?map.clearObjectPath(ax,ay,az,bx,by,bz,radius,half):castle.clearPath(ax,ay,az,bx,by,bz,radius,half);}
    private void seed(){
        if(nativeContacts){
            for(var socket:map.level().sockets())if(socket.type().equals("native_loose")){
                var item=new Item(items.size()+1,Kind.valueOf(socket.style()),socket.x(),socket.y()+.001,
                    socket.z(),socket.yaw());
                items.add(item);
                authoredDescriptions.put(item.id,SiteStories.nativeBelonging(map.level().id(),socket.id()));
                authoredItems.put(socket.id(),item.id);
            }
            return;
        }
        if(authoredContacts){
            for(var socket:map.level().sockets())if(socket.type().equals("loose-object")){
                var binding=socket.style().split("\\|");if(binding.length!=6)throw new IllegalArgumentException("Invalid authored clutter binding "+socket.id());
                var kind=Kind.valueOf(binding[0]);var parent=map.level().props().stream().filter(p->p.room()==socket.room()&&p.mesh().equals(binding[1])).findFirst().orElse(null);if(parent==null)continue;
                double lx=Double.parseDouble(binding[2])*parent.scale(),lz=Double.parseDouble(binding[3])*parent.scale(),c=Math.cos(parent.yaw()),sn=Math.sin(parent.yaw());
                double x=parent.x()+lx*c-lz*sn,z=parent.z()+lx*sn+lz*c,top=HouseRebuildStory.supported(parent,kind,x,z);if(!Double.isFinite(top))continue;
                var item=new Item(items.size()+1,kind,x,top+.004,z,parent.yaw()+Double.parseDouble(binding[4]));items.add(item);authoredDescriptions.put(item.id,HouseRebuildStory.description(binding[5]));authoredItems.put(binding[5],item.id);
            }return;
        }
        if(map.site()!=HouseMap.Site.HOUSE&&map.site()!=HouseMap.Site.FARMHOUSE&&map.site()!=HouseMap.Site.SCHOOL)return;
        int n=0;
        for(Prop p:map.level().props()){
            double top=switch(p.mesh()){case "dinner_table_1"->.86;case "bedside_table_1"->.64;case "coffee_table_1"->.66;case "wooden_crate_2"->1.09;default->-1;};
            if(top<0||p.room()>=12)continue;
            int count=p.mesh().equals("bedside_table_1")?1:p.mesh().equals("wooden_crate_2")?3:4;
            for(int i=0;i<count;i++){
                Kind k=count==1?Kind.MUG:count==3?(i==0?Kind.TIN:i==1?Kind.BOTTLE:Kind.BOWL):Kind.values()[n++%DOMESTIC_KINDS];
                double side=count==1?-.19:count==3?-.29+i*.29:(i<2?-.63:.63),depth=count==1?.18:count==3?(i==1?-.24:.23):(i%2==0?-.32:.32);
                double x=p.x()+Math.cos(p.yaw())*side-Math.sin(p.yaw())*depth;
                double z=p.z()+Math.sin(p.yaw())*side+Math.cos(p.yaw())*depth;
                items.add(new Item(items.size()+1,k,x,p.y()+top*p.scale()+.004,z,p.yaw()+.17*i));
            }
        }
        for(Prop p:map.level().props())if(LivedAssets.base(p.mesh()).equals("level_lived_shelf")){
            for(int side:new int[]{-1,1}){
                double x=p.x()+Math.cos(p.yaw())*side*.43-Math.sin(p.yaw())*.68;
                double z=p.z()+Math.sin(p.yaw())*side*.43+Math.cos(p.yaw())*.68;
                var room=map.level().room(p.room());boolean clear=map.traversable(x,room.y(),z)&&Math.hypot(x-room.spawn().x(),z-room.spawn().z())>.75;
                for(var s:map.level().sockets())if(s.type().equals("hide")&&Math.hypot(x-s.x(),z-s.z())<1.6)clear=false;
                for(var door:map.level().portals())if(door.door()&&Math.abs(door.y()-room.y())<.2&&Math.hypot(x-door.x(),z-door.z())<1.1)clear=false;
                if(clear)items.add(new Item(items.size()+1,side<0?Kind.BOOK:room.name().toLowerCase(Locale.ROOT).contains("child")?Kind.TOY:Kind.BOTTLE,x,room.y()+.004,z,side*.35));
            }
        }
        // Toys and displaced books accumulate beside bedroom furniture, off the room route.
        for(Room room:map.level().rooms())if(room.name().toLowerCase(Locale.ROOT).contains("bedroom")){
            for(Prop p:map.level().props())if(p.room()==room.id()&&p.mesh().startsWith("bed_")){
                for(double side:new double[]{-1,1}){
                    double x=p.x()+side*1.4,z=p.z()+.7;
                    if(map.traversable(x,room.y(),z))items.add(new Item(items.size()+1,side<0?Kind.TOY:Kind.BOOK,x,room.y()+.004,z,.4));
                }break;
            }
        }
    }
    public synchronized List<State> states(){return items.stream().map(Item::state).toList();}
    synchronized State authoredItem(String key){
        Integer id=authoredItems.get(key);if(id==null)return null;
        return items.stream().filter(i->i.id==id).map(Item::state).findFirst().orElse(null);
    }
    /** Host location script, never a network intent. Preserve support, momentum and ownership. */
    synchronized boolean turnRestingAuthoredToy(String key,State anchor,double radians){
        if(!Double.isFinite(radians)||Math.abs(radians)>Math.PI)return false;
        var state=authoredItem(key);if(state==null||anchor==null||state.kind()!=Kind.TOY||state.holder()!=-1
            ||Math.hypot(state.x()-anchor.x(),state.z()-anchor.z())>.015||Math.abs(state.y()-anchor.y())>.02
            ||Math.abs(state.roll())>.025||Math.abs(state.yaw()-anchor.yaw())>.025)return false;
        var i=item(state.id());if(i.armed||Math.abs(i.vx)+Math.abs(i.vy)+Math.abs(i.vz)+Math.abs(i.spin)>.015)return false;
        // A complete rigid quarter-turn stays within the existing source support.
        double next=i.yaw+radians;var source=map.level().sockets().stream().filter(s->s.type().equals("loose-object")&&s.id().equals(key)).findFirst().orElse(null);
        if(source==null)return false;var binding=source.style().split("\\|");
        var parent=map.level().props().stream().filter(p->p.room()==source.room()&&p.mesh().equals(binding[1])).findFirst().orElse(null);if(parent==null)return false;
        double bottom=SceneRenderer.castleBounds(i.kind.mesh())[1];
        for(var triangle:GlbProps.model(i.kind.mesh()).triangles())for(var v:List.of(triangle.a(),triangle.b(),triangle.c()))if(v.y()<bottom+.003){
            double x=i.x+v.x()*Math.cos(next)-v.z()*Math.sin(next),z=i.z+v.x()*Math.sin(next)+v.z()*Math.cos(next);
            try{if(Math.abs(HouseRebuildStory.surface(parent,x,z)-(i.y-i.kind.half+v.y()))>.012)return false;}catch(IllegalArgumentException unsupported){return false;}
        }
        i.yaw=next;return true;
    }
    private Item item(int id){return items.stream().filter(i->i.id==id).findFirst().orElseThrow(()->new IllegalArgumentException("unknown clutter object"));}
    public synchronized int held(int seat){return items.stream().filter(i->i.holder==seat).mapToInt(i->i.id).findFirst().orElse(-1);}
    public synchronized State aimed(Observer o){
        if(castle!=null){
            double best=2;State result=null,blocked=null;
            double dx=Math.sin(o.yaw)*Math.cos(o.pitch),dy=Math.sin(o.pitch),dz=Math.cos(o.yaw)*Math.cos(o.pitch);
            for(var i:items)if(i.holder==-1){double d=CastleObjectRay.looseHit(i.state(),o.x,o.eyeY(),o.z,dx,dy,dz,best);
                if(Double.isFinite(d)){best=d;blocked=i.state();}}
            if(blocked!=null&&clearSight(o.x,o.eyeY(),o.z,o.x+dx*(best-.001),o.eyeY()+dy*(best-.001),o.z+dz*(best-.001)))result=blocked;
            return result;
        }
        if(nativeContacts){
            var target=InteractionFocus.pick(map,o,List.of());
            return target!=null&&target.kind()==InteractionFocus.Kind.CLUTTER
                ?item(Integer.parseInt(target.id())).state():null;
        }
        double best=2.0;State result=null;
        for(Item i:items)if(i.holder==-1){
            double dx=i.x-o.x,dy=i.y-o.eyeY(),dz=i.z-o.z,d=Math.sqrt(dx*dx+dy*dy+dz*dz);
            double dot=dx*(Math.sin(o.yaw)*Math.cos(o.pitch))+dy*Math.sin(o.pitch)+dz*Math.cos(o.yaw)*Math.cos(o.pitch);
            if(d<best&&dot>0&&dot/d>.91&&clearSight(o.x,o.eyeY(),o.z,i.x,i.y,i.z)){best=d;result=i.state();}
        }return result;
    }
    /** E pickup uses the same exact visible mesh as its prompt, including an object's edge. */
    public synchronized void takeFocused(int id,Observer o,int tick){
        if(castle!=null){action("TAKE",id,o,tick);return;}
        if(o.seat<0||o.seat>=6||!o.exposed||!Double.isFinite(o.pitch)||Math.abs(o.pitch)>1.4||tick<=last[o.seat])throw new IllegalArgumentException("cannot handle clutter now");
        var target=InteractionFocus.pick(map,o,List.of());
        if(held(o.seat)>=0||target==null||target.kind()!=InteractionFocus.Kind.CLUTTER||!target.id().equals(""+id))throw new IllegalArgumentException("look directly at an unheld object");
        Item i=item(id);i.holder=o.seat;i.armed=false;i.vx=i.vy=i.vz=i.spin=0;carry(i,o);last[o.seat]=tick;
    }
    public synchronized void action(String action,int id,Observer o,int tick){
        if(castle!=null&&!castle.valid(o))throw new IllegalArgumentException("Castle objects require the local player on a supported clear route");
        if(o.seat<0||o.seat>=6||!o.exposed||!Double.isFinite(o.pitch)||Math.abs(o.pitch)>1.4)throw new IllegalArgumentException("cannot handle clutter now");
        if(tick<=last[o.seat])throw new IllegalArgumentException("object action cooling down");
        Item i=item(id);
        if(action.equals("TAKE")){
            State aimed=aimed(o);if(held(o.seat)>=0||aimed==null||aimed.id!=id)throw new IllegalArgumentException("aim at an unheld object within two metres");
            i.holder=o.seat;i.armed=false;i.vx=i.vy=i.vz=i.spin=0;carry(i,o);
        }else{
            if(i.holder!=o.seat)throw new IllegalArgumentException("object is not in your hand");
            if(action.equals("ROTATE")){i.yaw+=.35;i.roll+=.20;}
            else if(action.equals("DROP")||action.equals("THROW")){
                carry(i,o);i.holder=-1;i.thrower=o.seat;i.immunity=5;i.armed=false;
                double speed=action.equals("THROW")?6:0;
                i.vx=Math.sin(o.yaw)*Math.cos(o.pitch)*speed;i.vz=Math.cos(o.yaw)*Math.cos(o.pitch)*speed;i.vy=Math.sin(o.pitch)*speed;
                i.spin=action.equals("THROW")?4:0;
            }else throw new IllegalArgumentException("invalid clutter action");
        }last[o.seat]=tick;
    }
    private void carry(Item i,Observer o){
        double x=o.x+Math.sin(o.yaw)*.62,z=o.z+Math.cos(o.yaw)*.62,y=o.eyeY()-.27;
        if(clearSight(o.x,o.eyeY()-.27,o.z,x,y,z)){i.x=x;i.y=y;i.z=z;}
        else{i.x=o.x;i.y=y;i.z=o.z;}
    }
    /** Shared solo/host rule: sanity events fling props; only a poltergeist DISTURB aims armed throws. */
    public synchronized int haunt(GhostIdentity.Type type,GhostDomain.Resolution event,List<Observer> observers,int tick){
        Objects.requireNonNull(type);Objects.requireNonNull(event);
        if(castle!=null)return 0;
        if(!event.applied())return 0;
        return switch(event.action()){
            case DISTURB -> type.baseType()==GhostIdentity.Type.POLTERGEIST
                ?barrage(event.room(),observers):sanityScatter(event.room(),tick);
            case MANIFEST,SIGNATURE -> sanityScatter(event.room(),tick);
            default -> 0;
        };
    }
    /** Environmental sanity flings never acquire a player or arm collision damage, including DREAD. */
    public synchronized int sanityScatter(int room,int tick){
        if(castle!=null)return 0;
        Random random=new Random(0x53414e495459L+31L*tick+997L*room);int count=0;
        for(Item i:items)if(i.holder==-1&&!i.armed&&map.roomAt(i.x,i.y-i.extent(),i.z)==room){
            double angle=random.nextDouble()*Math.PI*2,speed=2.8+random.nextDouble()*2;
            i.vx=Math.cos(angle)*speed;i.vz=Math.sin(angle)*speed;i.vy=2.4+random.nextDouble()*1.4;
            i.armed=false;i.thrower=-1;i.immunity=0;i.spin=3+random.nextDouble()*3;
            if(++count==3)break;
        }return count;
    }
    /** Only haunt's species-checked path can arm props. Held possessions are never stolen. */
    private int barrage(int room,List<Observer> observers){
        int count=0;
        for(Item i:items)if(i.holder==-1&&!i.armed&&map.roomAt(i.x,i.y-i.extent(),i.z)==room){
            Observer target=null;double distance=Double.POSITIVE_INFINITY;
            for(Observer o:observers)if(o.exposed&&map.roomAt(o.x,o.y,o.z)==room){
                double d=Math.hypot(i.x-o.x,i.z-o.z);if(d<distance&&d>.45&&d<12&&map.clearLineOfSight(i.x,i.y,i.z,o.x,o.y+1,o.z)){target=o;distance=d;}
            }
            if(target==null)continue;
            double flight=Math.max(.18,distance/7),dx=target.x-i.x,dz=target.z-i.z;
            i.vx=dx/flight;i.vz=dz/flight;i.vy=(target.y+1.0-i.y+4.9*flight*flight)/flight;
            i.armed=true;i.thrower=-1;i.immunity=0;i.spin=5;
            if(++count==3)break;
        }return count;
    }
    private double nativeSupport(double x,double z,double before,double after){
        double top=before+.003, bottom=after-.003;
        var deck=map.van().supportHeight(x,z);
        var bearing=map.nativeInvestigation().physics().supportForLooseObject(x,z,(top+bottom)*.5,(top-bottom)*.5);
        double surface=bearing==null?-100:bearing.y();
        return deck!=null&&deck>=bottom&&deck<=top?Math.max(surface,deck):surface;
    }

    private double support(Item i,double before,double after){
        if(castle!=null)return castle.support(i.x,i.z,before,after);
        double best=-100;
        for(Room r:map.level().rooms())if(i.x>=r.x0()&&i.x<=r.x1()&&i.z>=r.z0()&&i.z<=r.z1()&&!map.level().floorVoid(i.x,r.y(),i.z)){
            double floor=worldGroundContacts&&r.outside()&&r.id()!=14?map.groundHeight(i.x,i.z,r.id()):map.terrain()!=null&&r.outside()&&r.id()!=14?map.terrain().height(i.x,i.z):r.y();
            if(floor<=before+.01&&floor>=after-.02)best=Math.max(best,floor);
        }
        for(Stair s:map.level().stairs())if(s.contains(i.x,i.z,0)){
            double t=s.t(i.x,i.z);if(authoredContacts&&(t<0||t>1))continue;
            double y=authoredContacts?s.y0()+(Math.min(s.steps()-1,(int)Math.floor(Math.max(0,t)*s.steps()))+1)*(s.y1()-s.y0())/s.steps():s.yAt(i.x,i.z);
            if(y<=before+.01&&y>=after-.02)best=Math.max(best,y);
        }
        for(Collider c:map.level().colliders()){
            double dx=i.x-c.x(),dz=i.z-c.z(),x=dx*Math.cos(c.yaw())+dz*Math.sin(c.yaw()),z=-dx*Math.sin(c.yaw())+dz*Math.cos(c.yaw());
            double y=c.y()+c.height();if(Math.abs(x)<c.halfX()&&Math.abs(z)<c.halfZ()&&y<=before+.01&&y>=after-.02)best=Math.max(best,y);
        }return best;
    }
    private double slideX(Item i,double x,double y,double z,double next,double extent){
        if(next==x||clearPath(x,y,z,next,y,z,i.kind.radius,extent))return next;
        noise(i,Math.abs(i.vx));i.vx*=-.3;return x;
    }

    private double slideZ(Item i,double x,double y,double z,double next,double extent){
        if(next==z||clearPath(x,y,z,x,y,next,i.kind.radius,extent))return next;
        noise(i,Math.abs(i.vz));i.vz*=-.3;return z;
    }

    private static void advanceRoll(Item item,double speed,double dt){
        if(speed>.35)item.roll+=item.spin*dt;
        else{item.spin=0;item.roll*=.92;}
    }

    public synchronized List<Hit> advance(List<Observer> observers){
        List<Hit> hits=new ArrayList<>();
        boolean nativeScene=nativeContacts;
        for(Item i:items){
            if(nativeScene&&(Math.abs(i.x)>=255||Math.abs(i.z)>=255||i.y < -95))i.restore();
            double ground=castle==null&&!nativeScene?map.groundHeight(i.x,i.z,map.roomAt(i.x,i.y-i.extent(),i.z)):-100;
            if(castle==null&&!nativeScene&&i.y-i.extent()<ground-.05){
                var recovered=GroundRecovery.recover(map,new Vec(i.x,i.y-i.extent(),i.z),map.roomAt(i.x,i.z),HunterPosture.CROUCH_HEIGHT);
                i.x=recovered.x();i.y=recovered.y()+i.extent()+.002;i.z=recovered.z();i.holder=-1;i.vx=i.vy=i.vz=0;i.armed=false;
            }
            if(i.holder>=0){Observer o=observers.stream().filter(p->p.seat==i.holder&&p.exposed).findFirst().orElse(null);
                if(o==null){i.holder=-1;i.vy=0;}else{carry(i,o);continue;}}
            if(i.immunity>0)i.immunity--;
            if((castle!=null||nativeScene)&&Math.abs(i.vx)+Math.abs(i.vy)+Math.abs(i.vz)+Math.abs(i.spin)<1e-8&&(!nativeScene||Math.abs(i.roll)<1e-8)){
                double foot=i.y-i.extent();
                double rest=nativeScene?nativeSupport(i.x,i.z,foot,foot-.005):support(i,foot,foot-.005);
                if(Math.abs(rest-foot)<.003)continue;
            }
            for(int step=0;step<20;step++){
                double dt=.005,extent=i.extent(),ox=i.x,oy=i.y,oz=i.z;
                i.vy-=9.8*dt;double nx=ox+i.vx*dt,ny=oy+i.vy*dt,nz=oz+i.vz*dt;
                double startingExtent=extent;
                if(nativeScene){
                    // Sweep both extents. A tumbling mug can cross the support
                    // even when its centre rose during this substep.
                    advanceRoll(i,Math.sqrt(i.vx*i.vx+i.vy*i.vy+i.vz*i.vz),dt);
                    extent=i.extent();
                    nx=slideX(i,ox,oy,oz,nx,extent);
                    nz=slideZ(i,nx,oy,oz,nz,extent);
                }
                double before=oy-startingExtent, after=ny-extent;
                if(nativeScene?after<=before:i.vy<0){
                    double floor=nativeScene?nativeSupport(nx,nz,before,after):support(i,before,after);
                    if(floor>-99){
                        noise(i,Math.abs(i.vy));
                        ny=floor+extent+.001;
                        if(i.vy<0)i.vy=Math.abs(i.vy)<.8?0:-i.vy*.24;
                        i.vx*=.78;i.vz*=.78;i.spin*=.75;
                    }
                }
                if(!nativeScene){
                    nx=slideX(i,ox,oy,oz,nx,extent);
                    nz=slideZ(i,nx,oy,oz,nz,extent);
                }
                if(ny>oy&&!clearPath(ox,oy,oz,nx,ny,nz,i.kind.radius,extent)){noise(i,Math.abs(i.vy));i.vy*=-.25;ny=oy;}
                i.x=nx;i.y=ny;i.z=nz;
                double speed=Math.sqrt(i.vx*i.vx+i.vy*i.vy+i.vz*i.vz);
                if(speed>2)for(Observer o:observers)if(o.exposed&&!(i.immunity>0&&o.seat==i.thrower)&&i.y>o.y+.15&&i.y<o.eyeY()+.16
                        &&Math.hypot(i.x-o.x,i.z-o.z)<i.kind.radius+.25){
                    if(i.armed)hits.add(new Hit(o.seat,Math.min(15,Math.max(1,(int)Math.round(i.kind.mass*speed*1.8))),i.id));
                    i.armed=false;i.vx*=-.2;i.vz*=-.2;i.vy*=.2;break;
                }
                if(!nativeScene)advanceRoll(i,speed,dt);
                i.vx*=.999;i.vz*=.999;
            }
        }
        // Inelastic contact between independent loose bodies.
        for(int a=0;a<items.size();a++)for(int b=a+1;b<items.size();b++){
            Item i=items.get(a),j=items.get(b);if(i.holder!=-1||j.holder!=-1||Math.abs(i.y-j.y)>i.extent()+j.extent())continue;
            double dx=i.x-j.x,dz=i.z-j.z,d=Math.hypot(dx,dz),r=i.kind.radius+j.kind.radius;
            if(d>.001&&d<r){double push=Math.min(.015,(r-d)*.25),ux=dx/d,uz=dz/d;
                if(clearPath(i.x,i.y,i.z,i.x+ux*push,i.y,i.z+uz*push,i.kind.radius,i.extent())){i.x+=ux*push;i.z+=uz*push;}
                if(clearPath(j.x,j.y,j.z,j.x-ux*push,j.y,j.z-uz*push,j.kind.radius,j.extent())){j.x-=ux*push;j.z-=uz*push;}
                double impulse=((i.vx-j.vx)*dx+(i.vz-j.vz)*dz)/d;
                if(impulse<0){double q=-(1.25)*impulse/(1/i.kind.mass+1/j.kind.mass);i.vx+=q*dx/d/i.kind.mass;i.vz+=q*dz/d/i.kind.mass;j.vx-=q*dx/d/j.kind.mass;j.vz-=q*dz/d/j.kind.mass;}}
        }return hits;
    }
    public synchronized String snapshot(boolean ghostView){
        StringJoiner rows=new StringJoiner(";");for(Item i:items){boolean hide=ghostView&&i.holder>=0;
            rows.add(i.id+","+i.kind+","+Math.round((hide?0:i.x)*1000)+","+Math.round((hide?0:i.y)*1000)+","+Math.round((hide?0:i.z)*1000)+","+Math.round(i.yaw*1000)+","+Math.round(i.roll*1000)+","+(hide?-2:i.holder));}
        return "CLUTTER|"+rows;
    }
    synchronized boolean occludesRay(double x,double y,double z,double dx,double dy,double dz,double distance){
        for(var i:items)if(i.holder!=-2&&Double.isFinite(CastleObjectRay.looseHit(i.state(),x,y,z,dx,dy,dz,distance)))return true;
        return false;
    }
    public synchronized void accept(String encoded){
        if(encoded.length()>48000)throw new IllegalArgumentException("clutter snapshot too large");
        List<Item> next=new ArrayList<>();Set<Integer> ids=new HashSet<>();
        if(!encoded.isEmpty())for(String row:encoded.split(";")){
            String[] v=row.split(",");if(v.length!=8)throw new IllegalArgumentException("invalid clutter state");
            int id=LanProtocol.integer(v[0],1,500);if(!ids.add(id))throw new IllegalArgumentException("duplicate object");
            Kind kind=Kind.valueOf(v[1]);Item i=new Item(id,kind,LanProtocol.integer(v[2],-1000000,1000000)/1000.0,0,LanProtocol.integer(v[4],-1000000,1000000)/1000.0,0);
            i.y=LanProtocol.integer(v[3],-100000,100000)/1000.0;i.yaw=LanProtocol.integer(v[5],-100000000,100000000)/1000.0;i.roll=LanProtocol.integer(v[6],-100000000,100000000)/1000.0;i.holder=LanProtocol.integer(v[7],-2,5);next.add(i);
        }items.clear();items.addAll(next);
    }
    public synchronized void acceptOne(String row){
        var old=new ArrayList<>(items);accept(row);Item incoming=items.get(0);items.clear();items.addAll(old);
        for(int n=0;n<items.size();n++)if(items.get(n).id==incoming.id){items.set(n,incoming);return;}
        if(items.size()>=120)throw new IllegalArgumentException("too many objects");items.add(incoming);
    }
    public synchronized String hint(Observer o){int id=held(o.seat);State s=id>=0?item(id).state():aimed(o);
        return s==null?"F5 pick up clutter / F12 throw":authoredDescriptions.getOrDefault(s.id,s.kind.description)+"  [F5 "+(id>=0?"drop / ] rotate / F12 throw":"pick up")+"]";}
    synchronized String authoredDescription(int id){return authoredDescriptions.get(id);}
}
