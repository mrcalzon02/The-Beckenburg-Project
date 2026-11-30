package org.beckenburg;
/** Dense receiver-side boundary probes on each built indoor map, not full visual acceptance. */
public final class AllMapArchitecturalJoinTest {
    public static void main(String[] args)throws Exception{try(var user=AuthoredTestSupport.userFixture()){int total=0,open=0;
        for(var site:HouseMap.Site.values()){
            var map=user.map(site);if(map.nativeSite())continue;int count=0,loftOpenings=0;
            if(site==HouseMap.Site.BLACKPINE)blackpineLoftControls(map);
            for(var r:map.level().rooms())if(!r.outside()){
                for(double t:new double[]{.05,.2,.5,.8,.95})for(double h:new double[]{.061,.12,r.height()-.061}){
                    double y=r.y()+h,x=r.x0()+(r.x1()-r.x0())*t,z=r.z0()+(r.z1()-r.z0())*t;
                    double[][] rays={{r.x0()-.5,y,z,r.x0()+.08,y,z},{r.x1()+.5,y,z,r.x1()-.08,y,z},{x,y,r.z0()-.5,x,y,r.z0()+.08},{x,y,r.z1()+.5,x,y,r.z1()-.08}};
                    for(var p:rays){
                        boolean visible=ArchitecturalLightOcclusion.visible(map,r.id(),p[0],p[1],p[2],p[3],p[4],p[5]);
                        boolean loftOpening=site==HouseMap.Site.BLACKPINE&&r.id()==11
                            &&p[2]<r.z0()&&p[5]>r.z0()&&map.level().floorVoid(p[0],r.y(),r.z0());
                        if(loftOpening){
                            if(!visible||!map.clearObjectPath(p[0],p[1],p[2],p[3],p[4],p[5],.015,.016))
                                throw new AssertionError("Blackpine loft stair opening must admit this boundary ray "+ArraysText(p));
                            loftOpenings++;
                        }else{
                            if(visible)throw new AssertionError("Boundary join leak "+site+" room"+r.id()+" "+ArraysText(p));
                            count++;
                        }
                    }
                }
                for(double t:new double[]{.2,.5,.8}){double x=r.x0()+(r.x1()-r.x0())*t,z=r.z0()+(r.z1()-r.z0())*t;if(map.level().floorVoid(x,r.y(),z))continue;if(ArchitecturalLightOcclusion.architecturalClear(map,x,r.y()-.2,z,x,r.y()+.2,z))throw new AssertionError("Floor join leak "+site+" room"+r.id());count++;}
            }
            int openings=stairApertures(map)+loftOpenings;open+=openings;
            total+=count;System.out.println("PASS "+site+" "+count+" closed wall/floor/corner boundary rays and "+openings+" actual clear stair rays");
        }
        if(open<1000)throw new AssertionError("Insufficient real stair-aperture coverage");
        System.out.println("PASS total"+total+" closed and "+open+" open stair probes; native maps require separate physical-mesh review");
      }
    }
    private static String ArraysText(double[] p){return java.util.Arrays.toString(p);}
    private static void blackpineLoftControls(HouseMap map){
        var loft=map.level().room(11);
        var stair=map.level().stairs().stream().filter(s->s.b()==loft.id()).findFirst().orElseThrow();
        double before=loft.z0()-.1,after=loft.z0()+.7;
        for(double height:new double[]{.55,.85})for(double offset:new double[]{-1.1,0,1.1}){
            double x=stair.x0()+offset,y=loft.y()+height;
            boolean clear=offset==0;
            if(map.clearObjectPath(x,y,before,x,y,after,.015,.016)!=clear
                ||ArchitecturalLightOcclusion.architecturalClear(map,x,y,before,x,y,after)!=clear
                ||ArchitecturalLightOcclusion.architecturalClear(map,x,y,after,x,y,before)!=clear
                ||ArchitecturalLightOcclusion.visible(map,loft.id(),x,y,before,x,y,after)!=clear)
                throw new AssertionError("Blackpine loft opening and neighboring railing mismatch at x="+x+" y="+y);
        }
    }
    private static int stairApertures(HouseMap map){int count=0;
        for(var s:map.level().stairs())for(double t:new double[]{.1,.25,.5,.75,.9})
            for(double h:new double[]{.3,1.3,1.6})for(double d:new double[]{.15,.4,.8})for(boolean axis:new boolean[]{true,false}){
                double x=s.x0()+(s.x1()-s.x0())*t,z=s.z0()+(s.z1()-s.z0())*t,y=s.y0()+(s.y1()-s.y0())*t+h;
                double ax=x-(axis?d:0),az=z-(axis?0:d),bx=x+(axis?d:0),bz=z+(axis?0:d);
                if(!axis&&s.a()==9&&map.level().id().equals("briar-rebuild")){
                    var cellar=map.level().room(s.a());
                    double wallFace=cellar.z0()+LevelDefinition.WALL_HALF_THICKNESS;
                    if(az>=cellar.z0()&&az<wallFace&&bz>wallFace&&s.z0()>wallFace){
                        // The long ray at the stair foot starts inside the solid cellar wall.
                        // Sampled sight skips the thin exit segment. Keep a blocked control,
                        // then start the open control just beyond the actual interior face.
                        if(map.clearObjectPath(ax,y,az,bx,y,bz,.015,.016)
                            ||ArchitecturalLightOcclusion.architecturalClear(map,ax,y,az,bx,y,bz))
                            throw new AssertionError("Embedded cellar endpoint leaked through the wall at "+ArraysText(new double[]{ax,y,az,bx,y,bz}));
                        az=wallFace+.03;
                        if(!map.clearObjectPath(ax,y,az,bx,y,bz,.015,.016)||!map.clearLineOfSight(ax,y,az,bx,y,bz))
                            throw new AssertionError("The cellar aperture control must begin in clear space at "+ArraysText(new double[]{ax,y,az,bx,y,bz}));
                    }
                }
                if(!map.clearLineOfSight(ax,y,az,bx,y,bz))continue;
                if(!ArchitecturalLightOcclusion.architecturalClear(map,ax,y,az,bx,y,bz))throw new AssertionError("Real clear staircase was made opaque: "+map.site()+" "+s+" "+ArraysText(new double[]{ax,y,az,bx,y,bz}));
                count++;
            }
        return count;
    }
}
