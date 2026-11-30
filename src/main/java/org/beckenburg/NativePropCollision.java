package org.beckenburg;

import java.util.List;
import org.beckenburg.LevelDefinition.Collider;

/** Prepared collision bodies for editable props above a native site's fixed geometry. */
final class NativePropCollision {
    private record Body(Collider bounds,double cos,double sin) {}
    private final Body[] bodies;

    NativePropCollision(List<Collider> colliders){
        bodies=new Body[colliders.size()];
        for(int i=0;i<bodies.length;i++){
            var bounds=colliders.get(i);
            bodies[i]=new Body(bounds,Math.cos(bounds.yaw()),Math.sin(bounds.yaw()));
        }
    }

    boolean blocksBody(double x,double y,double z,double height,double radius){
        for(var body:bodies){
            var box=body.bounds();
            if(y+height<=box.y()+.02||y>=box.y()+box.height()-.02)continue;
            double dx=x-box.x(),dz=z-box.z();
            if(Math.abs(dx*body.cos()+dz*body.sin())<box.halfX()+radius
                &&Math.abs(-dx*body.sin()+dz*body.cos())<box.halfZ()+radius)return true;
        }
        return false;
    }

    /** Separating axes for a finite segment against each oriented box. Expanding the
     * box conservatively handles a carried object's horizontal radius and half-height. */
    boolean blocksPath(double ax,double ay,double az,double bx,double by,double bz,double radius,double halfHeight){
        // Native optical tests ignore contact at the endpoints of the segment.
        double dx=(bx-ax)*.499999,dy=(by-ay)*.499999,dz=(bz-az)*.499999;
        if(dx*dx+dy*dy+dz*dz<1e-16)return false;
        double mx=(ax+bx)*.5,my=(ay+by)*.5,mz=(az+bz)*.5;
        double ady=Math.abs(dy);
        for(var body:bodies){
            var box=body.bounds();
            double x=mx-box.x(),y=my-box.y()-box.height()*.5,z=mz-box.z();
            double localX=x*body.cos()+z*body.sin(),localZ=-x*body.sin()+z*body.cos();
            double localDx=dx*body.cos()+dz*body.sin(),localDz=-dx*body.sin()+dz*body.cos();
            double adx=Math.abs(localDx),adz=Math.abs(localDz);
            double extentX=box.halfX()+radius,extentY=box.height()*.5+halfHeight,extentZ=box.halfZ()+radius;
            if(Math.abs(localX)>=extentX+adx||Math.abs(y)>=extentY+ady||Math.abs(localZ)>=extentZ+adz)continue;
            if(Math.abs(y*localDz-localZ*dy)>extentY*adz+extentZ*ady
                ||Math.abs(localZ*localDx-localX*localDz)>extentZ*adx+extentX*adz
                ||Math.abs(localX*dy-y*localDx)>extentX*ady+extentY*adx)continue;
            return true;
        }
        return false;
    }
}
