package org.beckenburg;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import org.beckenburg.LevelDefinition.Collider;
import org.beckenburg.LevelDefinition.Vec;

/** Static, advisory projection of authored indoor collision. It does not
 * query ghost state, live hiding candidates, or a changing physics world.
 * Geometry and projection images are cached per map, not recalculated per frame.
 */
final class SitePlanObstructions {
    static final Color INK=new Color(139,118,91);
    private static final double MIN_HEIGHT=.08;
    private final HouseMap map;
    private final HashMap<Integer,Geometry> geometry=new HashMap<>();
    private record Geometry(Path2D.Double solids,Path2D.Double edges,Path2D.Double indoors){}
    private record Key(int page,SitePlanLayout.Projection projection){}
    private final LinkedHashMap<Key,BufferedImage> images=new LinkedHashMap<>(8,.75f,true){
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<Key,BufferedImage> e){return size()>6;}
    };
    SitePlanObstructions(HouseMap map){this.map=map;}
    synchronized void draw(Graphics2D target,int page,double floor,List<SitePlanLayout.Area> areas,
                           SitePlanLayout.Projection projection){
        if(projection==null)return;
        Rectangle plot=projection.clip();
        if(plot.width<2||plot.height<2||plot.width>4096||plot.height>4096)return;
        var key=new Key(page,projection);
        var image=images.get(key);
        if(image==null){
            var data=geometry.computeIfAbsent(page,ignored->build(floor,areas));
            image=new BufferedImage(plot.width,plot.height,BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();
            try{
                g.translate(projection.offsetX()-plot.x,projection.offsetZ()-plot.y);
                g.scale(projection.scale(),projection.scale());
                g.translate(-projection.minX(),-projection.minZ());
                g.clip(data.indoors());
                g.setColor(INK);g.fill(data.solids());
                g.setStroke(new BasicStroke(.065f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.draw(data.edges());
            }finally{g.dispose();}
            images.put(key,image);
        }
        var g=(Graphics2D)target.create();
        try{g.clip(plot);g.drawImage(image,plot.x,plot.y,null);}finally{g.dispose();}
    }
    private Geometry build(double floor,List<SitePlanLayout.Area> areas){
        var solid=new Path2D.Double(Path2D.WIND_NON_ZERO);
        var edge=new Path2D.Double();
        var indoor=new Path2D.Double(Path2D.WIND_NON_ZERO);
        for(var a:areas)if(a.accessible()&&!a.outside())
            indoor.append(new Rectangle2D.Double(a.x0(),a.z0(),a.x1()-a.x0(),a.z1()-a.z0()),false);
        var primary=map.siteMapPhysics();
        if(primary!=null)appendNative(primary,floor,solid,edge);
        else for(var c:map.level().colliders())
            if(c.y()+c.height()>floor+MIN_HEIGHT&&c.y()<floor+HunterPosture.STANDING_HEIGHT)
                solid.append(colliderFootprint(c),false);
        if(map.envelope()!=null)appendNative(map.envelope().physics(),floor,solid,edge);
        if(map.services()!=null)appendNative(map.services().physics(),floor,solid,edge);
        return new Geometry(solid,edge,indoor);
    }
    /** Legacy collision boxes use the exact yaw convention of HouseMap.boxHit. */
    static Path2D.Double colliderFootprint(Collider c){
        var p=new Path2D.Double();
        double cos=Math.cos(c.yaw()),sin=Math.sin(c.yaw());
        double[][] corners={{-c.halfX(),-c.halfZ()},{c.halfX(),-c.halfZ()},
            {c.halfX(),c.halfZ()},{-c.halfX(),c.halfZ()}};
        for(int i=0;i<corners.length;i++){
            var q=corners[i];double x=c.x()+q[0]*cos-q[1]*sin,z=c.z()+q[0]*sin+q[1]*cos;
            if(i==0)p.moveTo(x,z);else p.lineTo(x,z);
        }
        p.closePath();return p;
    }
    private static void appendNative(AuthoredSitePhysics physics,double floor,Path2D.Double solid,Path2D.Double edge){
        double low=floor+MIN_HEIGHT,high=floor+HunterPosture.STANDING_HEIGHT;
        for(int i=0;i<physics.triangleCount();i++){
            var t=physics.triangle(i);
            if((t.flags()&AuthoredSitePhysics.BODY)==0||physics.mapStepComponent(t.component()))continue;
            double min=Math.min(t.a().y(),Math.min(t.b().y(),t.c().y()));
            double max=Math.max(t.a().y(),Math.max(t.b().y(),t.c().y()));
            boolean full=physics.mapCompactFloorSolid(t.component(),floor);
            if(!full&&(max<low||min>high))continue;
            List<Vec> face=List.of(t.a(),t.b(),t.c());
            if(!full)face=clipHeight(clipHeight(face,low,true),high,false);
            if(face.size()<2)continue;
            double area=0;
            for(int j=0;j<face.size();j++){
                var a=face.get(j);var b=face.get((j+1)%face.size());area+=a.x()*b.z()-b.x()*a.z();
            }
            // Identical winding prevents overlapping projected collision
            // triangles from cancelling one another in the filled footprint.
            if(Math.abs(area)>1e-8){
                for(int j=0;j<face.size();j++){
                    var v=face.get(area>0?j:face.size()-1-j);
                    if(j==0)solid.moveTo(v.x(),v.z());else solid.lineTo(v.x(),v.z());
                }
                solid.closePath();
            }else{
                // Vertical faces may have zero projected area, but still
                // represent a real wall/obstacle boundary.
                var first=face.get(0);edge.moveTo(first.x(),first.z());
                for(int j=1;j<face.size();j++)edge.lineTo(face.get(j).x(),face.get(j).z());
            }
        }
    }
    private static List<Vec> clipHeight(List<Vec> in,double y,boolean above){
        if(in.isEmpty())return in;
        var out=new ArrayList<Vec>(5);
        Vec a=in.get(in.size()-1);
        boolean insideA=above?a.y()>=y:a.y()<=y;
        for(var b:in){
            boolean insideB=above?b.y()>=y:b.y()<=y;
            if(insideA!=insideB){
                double f=(y-a.y())/(b.y()-a.y());
                out.add(new Vec(a.x()+(b.x()-a.x())*f,y,a.z()+(b.z()-a.z())*f));
            }
            if(insideB)out.add(b);
            a=b;insideA=insideB;
        }
        return out;
    }
}
