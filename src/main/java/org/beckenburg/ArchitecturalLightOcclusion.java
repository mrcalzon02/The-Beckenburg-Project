package org.beckenburg;
import org.beckenburg.LevelDefinition.*;
/** Continuous architectural shadow rays, including the receiving side of joins.
 * Interaction/movement sampling stays unchanged. Open portals and stair voids
 * remain genuine apertures; endpoint bias may never skip an architectural face.
 */
public final class ArchitecturalLightOcclusion {
    private ArchitecturalLightOcclusion(){}
    private static final double EPS=.003,HALF=LevelDefinition.WALL_HALF_THICKNESS;
    public static boolean visible(HouseMap map,int receiver,double ax,double ay,double az,double x,double y,double z){
        if(!Double.isFinite(ax+ay+az+x+y+z))return false;
        if(receiver>=0&&receiver<12){
            var r=map.level().room(receiver);
            // A shared edge belongs to each face's authored room. Nudge it onto
            // that room's side, instead of pulling it toward the light source.
            x=inside(x,r.x0()+HALF,r.x1()-HALF);
            z=inside(z,r.z0()+HALF,r.z1()-HALF);
            if(Math.abs(y-r.y())<.001)y+=EPS;
            if(Math.abs(y-(r.y()+r.height()-.04))<.001)y-=EPS;
        }
        if(!architecturalClear(map,ax,ay,az,x,y,z))return false;
        // Existing collider sight handles props without self-shadowing their
        // receiving surface. Architecture was checked to the FULL endpoint.
        double dx=x-ax,dy=y-ay,dz=z-az,d=Math.sqrt(dx*dx+dy*dy+dz*dz);
        double back=Math.min(.12,d*.20)/Math.max(.001,d);
        return map.clearLineOfSight(ax,ay,az,x-dx*back,y-dy*back,z-dz*back);
    }
    private static double inside(double value,double lo,double hi){
        if(value>=lo-HALF-.001&&value<=lo+.001)return lo+EPS;
        if(value<=hi+HALF+.001&&value>=hi-.001)return hi-EPS;
        return value;
    }
    public static boolean architecturalClear(HouseMap map,double ax,double ay,double az,double bx,double by,double bz){
        // Conservative segment/room broadphase. Every possible deck hit lies
        // within the room's XZ rectangle; every wall hit lies within its
        // WALL_HALF_THICKNESS-expanded bounds and vertical room extent.
        // If a segment cannot overlap that volume, none of the original
        // ordered narrow-phase tests can reject it. Never approximate a
        // doorway, stair void, light leak or visibility result here.
        double minX=Math.min(ax,bx),maxX=Math.max(ax,bx);
        double minY=Math.min(ay,by),maxY=Math.max(ay,by);
        double minZ=Math.min(az,bz),maxZ=Math.max(az,bz);
        for(var r:map.level().rooms())if(!r.outside()){
            if(maxX<r.x0()-HALF-1e-7||minX>r.x1()+HALF+1e-7
                    ||maxZ<r.z0()-HALF-1e-7||minZ>r.z1()+HALF+1e-7
                    ||maxY<r.y()-1e-7||minY>r.y()+r.height()+1e-7)continue;
            // This is the cold shadow-ray hot path: millions of rays can
            // visit every room. Iterate the same two planes without creating
            // a new double[2] for each room on each ray.
            for(int deckIndex=0;deckIndex<2;deckIndex++){
                double deck=deckIndex==0?r.y():r.y()+r.height()-.04;
                double t=at(ay,by,deck);
                if(hit(t)){
                    double x=ax+(bx-ax)*t,z=az+(bz-az)*t;
                    double voidY=Math.abs(deck-r.y())<.001?r.y():r.y()+r.height();
                    if(x>=r.x0()-1e-7&&x<=r.x1()+1e-7&&z>=r.z0()-1e-7&&z<=r.z1()+1e-7&&!map.level().floorVoid(x,voidY,z))return false;
                }
            }
            // Preserve the exact axis / low-high / inner-outer order of the
            // old loops, but allocate no temporary boolean[] or double[].
            for(int axis=0;axis<2;axis++){
                boolean alongX=axis==0;
                double low=alongX?r.z0():r.x0(),high=alongX?r.z1():r.x1();
                for(int edge=0;edge<2;edge++)for(int sideIndex=0;sideIndex<2;sideIndex++){
                    double centre=edge==0?low:high;
                    double side=sideIndex==0?-HALF:HALF;
                    double t=at(alongX?az:ax,alongX?bz:bx,centre+side);
                    if(!hit(t))continue;
                    double y=ay+(by-ay)*t,tangent=alongX?ax+(bx-ax)*t:az+(bz-az)*t;
                    double start=alongX?r.x0():r.z0(),end=alongX?r.x1():r.z1();
                    if(y<r.y()-1e-7||y>r.y()+r.height()+1e-7||tangent<start-HALF||tangent>end+HALF)continue;
                    if(!aperture(map,r,alongX,centre,tangent,y))return false;
                }
            }
        }
        return true;
    }
    private static boolean aperture(HouseMap map,Room room,boolean alongX,double plane,double tangent,double y){
        // The Blackpine inspection loft's north railing has a physical cut
        // wherever this edge crosses the authored stair void.
        if(map.site()==HouseMap.Site.BLACKPINE&&room.id()==11&&alongX&&plane==room.z0()
                &&map.level().floorVoid(tangent,room.y(),plane))return true;
        for(var p:map.lightPortals(room.id()))if(p.alongX()==alongX&&!p.kind().equals("stair")&&Math.abs((alongX?p.z():p.x())-plane)<.01){
            if(Math.abs(tangent-(alongX?p.x():p.z()))>=p.width()/2-.001)continue;
            if(p.kind().equals("window")){if(y>p.y()+1.0&&y<p.y()+2.35)return true;}
            else if((!p.door()||map.doorOpen(p.id()))&&y>=p.y()-.10&&y<=p.y()+2.45)return true;
        }
        return false;
    }
    private static double at(double a,double b,double plane){return Math.abs(b-a)<1e-10?-1:(plane-a)/(b-a);}
    private static boolean hit(double t){return t>1e-7&&t<1-1e-7;}
}
