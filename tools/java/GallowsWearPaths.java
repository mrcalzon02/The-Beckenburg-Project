package org.beckenburg;

/** Verifies the baked Gallows floor-wear centrelines against the furnished source. */
final class GallowsWearPaths {
    public static void main(String[] args) {
        System.clearProperty("beckenburg.review.gallowsSiteFinishes");
        System.setProperty("beckenburg.review.gallowsTrackStores","true");
        var map=new HouseMap(HouseMap.Site.GALLOWS);
        if (!map.level().revision().startsWith("a79733566b131b71553e9ad93c96c31910ad26e9a892cbf8cc490367152e20e7-")) {
            throw new AssertionError("Gallows wear paths require the signed Track Stores layout");
        }
        for(int door:new int[]{1100,1101,1102,1107}) map.toggleDoor(door,System.nanoTime()-2_000_000_000L);
        System.out.println("route\ttested_positions\trejected_positions");
        inspect(map,"stores main",58,29.88,58,23,58,18.45);
        inspect(map,"stores work",54.895,17.75,54.895,19.30,60.46,19.30,60.46,18.21);
        inspect(map,"stores bench",57.64,18.28,57.64,19.30);
        inspect(map,"stores refuge",58,23,60.37,22.82);
        inspect(map,"signal arrival and desk",20,76,20,69,19.6,67,17.6,65.17);
        inspect(map,"signal west exit",14,62.12,14.1,63.2,16.2,66.0,19.6,67);
        inspect(map,"signal east exit",27.88,69,24,69,20,69);
        inspect(map,"signal electrical",20,69,24,69,24,73.22,26.1,73.98);
        inspect(map,"signal refuge",20,69,18,72.5,16.24,72.5);
    }

    private static void inspect(HouseMap map,String name,double... points) {
        int failed=0,total=0;
        for(int i=0;i<points.length-2;i+=2){
            double x=points[i],z=points[i+1],dx=points[i+2]-x,dz=points[i+3]-z;
            int steps=(int)Math.ceil(Math.hypot(dx,dz)/.125);
            for(int p=0;p<=steps;p++){
                double cx=x+dx*p/steps,cz=z+dz*p/steps;
                total++;
                if(map.traversable(cx,0,cz)&&map.traversable(cx,0,cz,HunterPosture.CROUCH_HEIGHT)) continue;
                failed++;
                System.out.printf("BLOCKED\t%s\t%.3f\t%.3f%n",name,cx,cz);
            }
        }
        System.out.println(name+"\t"+total+"\t"+failed);
        if(failed!=0)throw new AssertionError("Gallows floor wear crosses an impassable point on "+name);
    }
}
