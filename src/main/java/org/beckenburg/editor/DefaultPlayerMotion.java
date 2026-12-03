package org.beckenburg.editor;

/** Portable default player jump. Units are metres and seconds; adapters own collision.
 * Ground locomotion supplies takeoff velocity. Air input cannot create extra speed.
 */
public final class DefaultPlayerMotion {
    public static final double GRAVITY=18, TAKEOFF_SPEED=4.8, TUCK=.73, LAND_SECONDS=.12;
    private static final double DESCENT_CONTACT_DEPTH=.08, RECOVERY_STEP=.01, RECOVERY_SWEEP_STEP=.005;
    private static final int RECOVERY_RINGS=5, RECOVERY_DIRECTIONS=16;
    private static final double SUPPORT_DEPTH=1.15, SUPPORT_BAND=.16, SUPPORT_TOLERANCE=.02;
    public interface Collision {
        boolean clear(double x,double y,double z,double height);
        /** Highest support crossed while descending, or NaN. */
        double landing(double x,double z,double fromY,double toY);
        /** Authorizes a clearance search at an identified obstruction during descent. */
        default boolean allowLateralDescent(double x,double blockedY,double z,double height){return false;}
    }
    private double x,y,z,vx,vy,vz,landingTime;
    private boolean airborne,recoveryAttempted;
    public boolean active(){return airborne||landingTime>0;}
    public boolean airborne(){return airborne;}
    public double x(){return x;} public double y(){return y;} public double z(){return z;}
    public void reset(){airborne=false;recoveryAttempted=false;landingTime=0;vx=vy=vz=0;}
    public void jump(double x,double y,double z,double vx,double vz,double height,Collision collision){
        if(active())throw new IllegalArgumentException("jump requires grounded feet");
        if(!collision.clear(x,y+TUCK,z,height))throw new IllegalArgumentException("not enough headroom to jump");
        this.x=x;this.y=y+TUCK;this.z=z;this.vx=vx;this.vz=vz;vy=TAKEOFF_SPEED;airborne=true;
        recoveryAttempted=false;
    }
    private void land(double floor){
        y=floor;airborne=false;landingTime=LAND_SECONDS;vx=vy=vz=0;
    }
    private double supportBelow(double atX,double atZ,Collision collision){
        double bottom=y-SUPPORT_DEPTH;
        for(double top=y;top>bottom;top-=SUPPORT_BAND){
            double floor=collision.landing(atX,atZ,top,Math.max(bottom,top-SUPPORT_BAND));
            if(Double.isFinite(floor))return floor;
        }
        return Double.NaN;
    }
    private static boolean sweepClear(double x,double y,double z,double dx,double dy,double dz,
                                      double height,Collision collision){
        int steps=Math.max(1,(int)Math.ceil(Math.sqrt(dx*dx+dy*dy+dz*dz)/RECOVERY_SWEEP_STEP));
        for(int step=1;step<=steps;step++){
            double fraction=(double)step/steps;
            if(!collision.clear(x+dx*fraction,y+dy*fraction,z+dz*fraction,height))return false;
        }
        return true;
    }
    private void tryLateralDescent(double next,double height,Collision collision){
        if(recoveryAttempted||!collision.allowLateralDescent(x,Math.max(next,y-DESCENT_CONTACT_DEPTH),z,height))return;
        recoveryAttempted=true;
        double floor=supportBelow(x,z,collision);
        if(!Double.isFinite(floor))return;
        // Check the shift and the descent with the ordinary capsule before changing position.
        for(int ring=1;ring<=RECOVERY_RINGS;ring++){
            double distance=ring*RECOVERY_STEP;
            for(int direction=0;direction<RECOVERY_DIRECTIONS;direction++){
                double angle=direction*(2*Math.PI/RECOVERY_DIRECTIONS);
                double dx=distance*Math.cos(angle), dz=distance*Math.sin(angle);
                if(!sweepClear(x,y,z,dx,0,dz,height,collision))continue;
                double targetFloor=supportBelow(x+dx,z+dz,collision);
                if(!Double.isFinite(targetFloor)||Math.abs(targetFloor-floor)>SUPPORT_TOLERANCE)continue;
                if(!sweepClear(x+dx,y,z+dz,0,targetFloor-y,0,height,collision))continue;
                x+=dx;z+=dz;
                if(next<=targetFloor)land(targetFloor);else y=next;
                return;
            }
        }
    }
    /** Small sweeps prevent tunnelling even at the host's 10 Hz update rate. */
    public void advance(double seconds,double height,Collision collision){
        if(!Double.isFinite(seconds)||seconds<0||seconds>.25)throw new IllegalArgumentException("invalid physics step");
        int steps=Math.max(1,(int)Math.ceil(seconds/.01));double dt=seconds/steps;
        for(int i=0;i<steps;i++){
            if(!airborne){landingTime=Math.max(0,landingTime-dt);continue;}
            double nx=x+vx*dt,nz=z+vz*dt;
            if(collision.clear(nx,y,z,height))x=nx;else vx=0;
            if(collision.clear(x,y,nz,height))z=nz;else vz=0;
            vy-=GRAVITY*dt;double next=y+vy*dt;
            double floor=vy<=0?collision.landing(x,z,y,next):Double.NaN;
            if(Double.isFinite(floor))land(floor);
            else if(collision.clear(x,next,z,height))y=next;
            else if(vy>0)vy=0;
            else{
                if(vx==0&&vz==0)tryLateralDescent(next,height,collision);
                vx=vz=0;
            }
        }
    }
}
