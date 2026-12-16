package org.beckenburg;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Actual production drawing methods, source volumes and clipping checks. */
public final class SitePlanLayoutTest {
    private static void check(boolean ok,String detail){if(!ok)throw new AssertionError(detail);}
    private static final int SENTINEL=0xffab2373;
    private static HouseMap map(HouseMap.Site site){
        return NativeMapReview.sites().contains(site)?NativeMapReview.open(site):new HouseMap(site);
    }
    public static void main(String[] args)throws Exception{
        var site=HouseMap.Site.valueOf(args[0]);
        HouseMap map=map(site);
        var plan=map.sitePlan();
        check(plan==map.sitePlan(),"Immutable plan not retained");
        verifyFloorIndex(map,plan);
        verifyHeadingAndHelp();
        check(!plan.floors().isEmpty()&&plan.floors().equals(VanSiteMapScreen.floors(map))&&
                plan.floors().size()==SiteMapView.floors(map).length,"Floor page authority differs");
        if(map.nativeInvestigation()!=null){
            check(plan.surveyed(),"Native layout ignored");
            for(var s:map.nativeInvestigation().spaces()){
                if(s.owner()==HouseMap.EXTRACTION_ROOM||s.outside()&&!s.accessible())continue;
                check(plan.all().stream().anyMatch(a->a.id().equals(s.id())&&a.owner()==s.owner()&&
                    a.x0()==s.x0()&&a.x1()==s.x1()&&a.z0()==s.z0()&&a.z1()==s.z1()&&
                    a.datum()==s.floor()&&a.accessible()==s.accessible()),"Lost measured volume "+s.id());
            }
            for(var a:plan.all())if(a.accessible())check(plan.nearest(a.datum())>=0,"Lost accessible floor "+a.id());
            if(site==HouseMap.Site.PRISON){
                check(plan.all().size()>40&&plan.all().stream().anyMatch(a->!a.accessible()),
                    "Prison cell and sealed volumes reduced to abstract owner boxes");
                check(plan.floors().stream().anyMatch(y->y<-.5)&&plan.floors().stream().anyMatch(y->y>1),
                    "Prison basement/upper gallery page missing");
            }
        }
        if(plan.surveyed()){
            for(var mark:plan.landmarks()){
                var socket=map.level().sockets().stream().filter(s->s.id().equals(mark.id())).findFirst().orElseThrow();
                check(java.util.Set.of("ritual","breaker","generator","switch","gate_release").contains(socket.type())
                    &&socket.x()==mark.x()&&socket.y()==mark.y()&&socket.z()==mark.z()
                    &&socket.room()==mark.owner(),"Nonpublic or invented landmark");
                check(mark.page()==plan.positionPage(map,mark.owner(),mark.x(),mark.y(),mark.z()),
                    "Landmark on the wrong floor");
            }
            if(site==HouseMap.Site.PRISON||site==HouseMap.Site.ASYLUM){
                check(plan.landmarks().stream().map(SitePlanLayout.Landmark::code).collect(java.util.stream.Collectors.toSet())
                    .containsAll(java.util.Set.of("A","B","P","X")),"Missing institutional public installations");
                check(plan.landmarks().stream().filter(m->m.code().equals("B")).allMatch(m->plan.floors().get(m.page())==-3.0),
                    "Basement breaker assigned to another floor");
            }
        }else for(var mark:plan.landmarks()){
            var socket=map.level().sockets().stream().filter(s->s.id().equals(mark.id())).findFirst().orElseThrow();
            check(java.util.Set.of("ritual","breaker","generator","switch","gate_release").contains(socket.type())
                &&plan.positionPage(map,socket.room(),socket.x(),socket.y(),socket.z())==mark.page(),
                "Legacy marker lacks authored socket/floor authority");
        }
        var rotated=SitePlanObstructions.colliderFootprint(new LevelDefinition.Collider(10,0,10,1,.25,1,Math.PI/2));
        check(rotated.contains(10,10.8)&&!rotated.contains(10.8,10),"Collider footprint yaw incorrect");
        int obstructionPixels=0;
        for(int p=0;p<plan.floors().size();p++){
            var projection=plan.fit(p,new Rectangle(8,8,304,224));
            if(projection==null)continue;
            var mask=new BufferedImage(320,240,BufferedImage.TYPE_INT_ARGB);
            var graphics=mask.createGraphics();
            try{plan.drawObstructions(graphics,p,projection);plan.drawObstructions(graphics,p,projection);}
            finally{graphics.dispose();}
            for(int y=0;y<240;y++)for(int x=0;x<320;x++)if((mask.getRGB(x,y)>>>24)!=0){
                check(projection.clip().contains(x,y),"Obstruction escaped map plot");obstructionPixels++;
            }
        }
        if(site==HouseMap.Site.PRISON||site==HouseMap.Site.ASYLUM||site==HouseMap.Site.HOUSE
                ||site==HouseMap.Site.SCHOOL||site==HouseMap.Site.COLLEGE)
            check(obstructionPixels>0,"No authored indoor obstruction geometry "+site);
        System.out.println("Fixed obstruction pixels="+obstructionPixels);
        var viewport=new SiteMapViewport();
        var samplePlot=new Rectangle(10,20,600,400);
        viewport.zoomAt(samplePlot,2,samplePlot.getCenterX()+50,samplePlot.getCenterY()-30);
        check(Math.abs(viewport.zoom()-2)<1e-9&&Math.abs(viewport.offsetX(samplePlot)+50)<1e-9
            &&Math.abs(viewport.offsetY(samplePlot)-30)<1e-9,"Cursor anchor drift");
        viewport.pan(samplePlot,100000,-100000);
        check(Math.abs(viewport.offsetX(samplePlot)-300)<1e-9&&Math.abs(viewport.offsetY(samplePlot)+200)<1e-9,"Pan escaped bounds");
        viewport.constrain(samplePlot,100,400);
        check(viewport.offsetX(samplePlot)==0,"Narrow floor escaped plot");
        viewport.zoomAt(samplePlot,10000,samplePlot.getCenterX(),samplePlot.getCenterY());
        check(viewport.zoom()==8,"Unbounded zoom");
        viewport.zoomAt(samplePlot,-10000,samplePlot.getCenterX(),samplePlot.getCenterY());
        check(viewport.zoom()==1&&viewport.offsetX(samplePlot)==0&&viewport.offsetY(samplePlot)==0,"Fit reset failed");
        viewport.reset();
        var start=map.spawn(0);
        var probe=new VanSensorStations.Station(1,0,"MOTION_SENSOR",0,Math.max(0,start.x()),
            Math.max(0,start.z()),EquipmentTiers.Tier.I);
        var camera=new LanVideoCameras.Camera(0,0,start.x(),start.y(),start.z(),0,EquipmentTiers.Tier.I);
        int cameraPage=plan.positionPage(map,camera.room(),camera.x(),camera.y(),camera.z());
        check(cameraPage>=0,"Camera on supported room anchor not located");
        int probePage=plan.sensorPage(map,probe.room(),probe.x(),probe.z());
        check(probePage<0||probePage<plan.floors().size(),"Invalid sensor floor");
        for(int page=0;page<plan.floors().size();page++){
            for(int[] size:new int[][]{{320,240},{640,400},{1280,720}}){
                for(boolean van:new boolean[]{false,true}){
                    var image=new BufferedImage(size[0],size[1],BufferedImage.TYPE_INT_ARGB);
                    var g=image.createGraphics();
                    try{
                        g.setColor(new Color(SENTINEL,true));g.fillRect(0,0,size[0],size[1]);
                        Rectangle oldClip=new Rectangle(0,0,size[0],size[1]);g.setClip(oldClip);
                        draw(g,size[0],size[1],map,page,van,probe,camera,false);
                        check(oldClip.equals(g.getClipBounds()),"Caller graphics clip leaked");
                        draw(g,size[0],size[1],map,page,van,probe,camera,true);
                        check(oldClip.equals(g.getClipBounds()),"Zoomed graphics clip leaked");
                    }finally{g.dispose();}
                    Rectangle panel=van?VanSiteMapScreen.panelBounds(size[0],size[1]):SiteMapView.panelBounds(size[0],size[1]);
                    for(var b:plan.floorControls(panel,page)){
                        int bx=b.bounds().x+b.bounds().width/2,by=b.bounds().y+b.bounds().height/2;
                        int hit=van?VanSiteMapScreen.floorAt(size[0],size[1],map,page,bx,by):
                            SiteMapView.floorAt(size[0],size[1],map,page,bx,by);
                        check(hit==b.target(),"Floor selector hit test does not match drawn button");
                        check(panel.contains(b.bounds()),"Floor control outside panel");
                    }
                    var home=SitePlanLayout.homeFloorBounds(panel);
                    int hx=home.x+home.width/2,hy=home.y+home.height/2;
                    int homeHit=van?VanSiteMapScreen.floorAt(size[0],size[1],map,page,hx,hy):
                        SiteMapView.floorAt(size[0],size[1],map,page,hx,hy,start.x(),start.y(),start.z());
                    check(homeHit==(van?plan.vanPage():plan.hunterPage(map,start.x(),start.y(),start.z())),
                        "Home shortcut does not return to the contextual floor");
                    check(panel.contains(home),"Home shortcut outside panel");
                    for(var b:plan.floorControls(panel,page))
                        check(!home.intersects(b.bounds()),"Home shortcut overlaps floor selector");
                    if(SiteMapViewport.toolbarHeight(panel)>0){
                        for(int action=-1;action<=1;action++){
                            var b=SiteMapViewport.control(panel,action);
                            check(SiteMapViewport.controlAt(panel,b.x+b.width/2,b.y+b.height/2)==action,"Zoom control hitbox");
                            check(panel.contains(b)&&!home.intersects(b),"Zoom control overlaps home");
                            for(var floor:plan.floorControls(panel,page))
                                check(!b.intersects(floor.bounds()),"Zoom control overlaps floor selector");
                        }
                    }
                    if(plan.floors().size()>1){
                        var buttons=plan.floorControls(panel,page);
                        check(buttons.get(0).target()==plan.page(page-1)&&buttons.get(1).target()==plan.page(page+1),
                            "Previous/next floor selectors do not navigate");
                    }
                    int changed=0;
                    for(int y=0;y<size[1];y++)for(int x=0;x<size[0];x++)if(image.getRGB(x,y)!=SENTINEL){
                        check(panel.contains(x,y),"Map escaped panel: "+site+" at "+x+","+y+" on "+page);
                        changed++;
                    }
                    check(changed>100,"Map overlay empty");
                    var plot=new Rectangle(5,5,Math.max(1,panel.width-10),Math.max(1,panel.height-10));
                    var projection=plan.fit(page,plot);
                    if(projection!=null)for(var a:plan.areas(page)){
                        var r=projection.bounds(a);
                        check(r.x>=plot.x&&r.y>=plot.y&&r.x+r.width<=plot.x+plot.width+1&&
                            r.y+r.height<=plot.y+plot.height+1,"Volume not fitted to plot "+a.id());
                    }
                }
            }
        }
        System.out.println("PASS "+site+" pages="+plan.floors()+" measured="+plan.surveyed()+
            " areas="+plan.all().size()+" publicLandmarks="+plan.landmarks().size()+" cameraPage="+cameraPage+" sensorPage="+probePage+
            " both production overlays clipped at 320x240, 640x400, 1280x720");
        if(args.length>1){
            Path out=Path.of(args[1]);Files.createDirectories(out);
            int ground=plan.nearest(map.van().placement().y());if(ground<0)ground=cameraPage;
            capture(out.resolve(site+"-handheld.png"),map,ground,false,probe,camera,false);
            capture(out.resolve(site+"-van.png"),map,cameraPage,true,probe,camera,false);
            capture(out.resolve(site+"-handheld-zoom.png"),map,ground,false,probe,camera,true);
            capture(out.resolve(site+"-van-zoom.png"),map,cameraPage,true,probe,camera,true);
            if(plan.floors().size()>1){
                capture(out.resolve(site+"-alternate-floor.png"),map,
                    (ground+1)%plan.floors().size(),false,probe,camera,false);
                if(ground!=0)capture(out.resolve(site+"-lower-floor.png"),map,0,false,probe,camera,false);
            }
        }
    }
    private static SitePlanLayout.Projection previousFit(List<VanStaging.Position> van,SitePlanLayout plan,int page,Rectangle plot){
        if(plot.width<2||plot.height<2)return null;
        double minX=Double.POSITIVE_INFINITY,minZ=Double.POSITIVE_INFINITY;
        double maxX=Double.NEGATIVE_INFINITY,maxZ=Double.NEGATIVE_INFINITY;
        for(var a:plan.all().stream().filter(a->plan.nearest(a.datum())==page).toList()){
            minX=Math.min(minX,a.x0());minZ=Math.min(minZ,a.z0());
            maxX=Math.max(maxX,a.x1());maxZ=Math.max(maxZ,a.z1());
        }
        if(page==plan.vanPage())for(var p:van){
            minX=Math.min(minX,p.x());minZ=Math.min(minZ,p.z());
            maxX=Math.max(maxX,p.x());maxZ=Math.max(maxZ,p.z());
        }
        if(!Double.isFinite(minX+minZ+maxX+maxZ))return null;
        double spanX=Math.max(1,maxX-minX),spanZ=Math.max(1,maxZ-minZ);
        double padding=Math.min(8,Math.min(plot.width,plot.height)*.08);
        double scale=Math.min((plot.width-2*padding)/spanX,(plot.height-2*padding)/spanZ);
        if(!(scale>0)||!Double.isFinite(scale))return null;
        return new SitePlanLayout.Projection(new Rectangle(plot),minX,minZ,scale,
            plot.x+(plot.width-spanX*scale)/2,plot.y+(plot.height-spanZ*scale)/2);
    }
    private static volatile double projectionSink;
    private static long projectionBatch(HouseMap map,SitePlanLayout plan,Rectangle[] plots,boolean indexed){
        var van=map.van().cargoCorners();
        long start=System.nanoTime();double score=0;
        for(int i=0;i<2048;i++){
            int page=i%plan.floors().size();
            var plot=plots[i%plots.length];
            var projected=indexed?plan.fit(page,plot):previousFit(van,plan,page,plot);
            if(projected!=null)score+=projected.scale()+projected.offsetX()+projected.offsetZ();
        }
        projectionSink=score;
        return System.nanoTime()-start;
    }
    private static void verifyFloorIndex(HouseMap map,SitePlanLayout plan){
        var van=map.van().cargoCorners();
        Rectangle[] plots={new Rectangle(0,0,2,2),new Rectangle(16,80,270,150),
            new Rectangle(23,110,600,400),new Rectangle(7,3,1260,680)};
        for(int page=0;page<plan.floors().size();page++){
            final int floor=page;
            var expected=plan.all().stream().filter(a->plan.nearest(a.datum())==floor).toList();
            check(plan.areas(page)==plan.areas(page)&&plan.areas(page).equals(expected),"Floor index changed source/order");
            for(var plot:plots)check(java.util.Objects.equals(plan.fit(page,plot),previousFit(van,plan,page,plot)),
                "Indexed projection differs from previous projection");
        }
        // Same map, same floor/plot sequence, same process, counterbalanced order.
        // This measures layout projection only, not frame time or GPU throughput.
        for(int i=0;i<8;i++){projectionBatch(map,plan,plots,false);projectionBatch(map,plan,plots,true);}
        long[] old=new long[15],indexed=new long[15];
        for(int i=0;i<old.length;i++){
            if(i%2==0){old[i]=projectionBatch(map,plan,plots,false);indexed[i]=projectionBatch(map,plan,plots,true);}
            else{indexed[i]=projectionBatch(map,plan,plots,true);old[i]=projectionBatch(map,plan,plots,false);}
            System.out.println("projection_batch,"+map.site()+","+i+","+old[i]+","+indexed[i]+",2048");
        }
        java.util.Arrays.sort(old);java.util.Arrays.sort(indexed);
        System.out.printf(java.util.Locale.ROOT,"projection ns/call batch median old=%.1f indexed=%.1f; p95 batch old=%.1f indexed=%.1f%n",
            old[7]/2048d,indexed[7]/2048d,old[14]/2048d,indexed[14]/2048d);
    }
    private static void verifyHeadingAndHelp(){
        int[][] tips={{0,10},{10,0},{0,-10},{-10,0}};
        for(int i=0;i<tips.length;i++){
            var arrow=SiteMapView.headingArrow(100,100,i*Math.PI/2);
            check(arrow.xpoints[0]==100+tips[i][0]&&arrow.ypoints[0]==100+tips[i][1],"Map heading disagrees with movement axes");
        }
        for(int[] size:new int[][]{{320,240},{640,400},{1280,720}}){
            var image=new BufferedImage(size[0],size[1],BufferedImage.TYPE_INT_ARGB);
            var g=image.createGraphics();
            try{
                var layout=GameControls.helpLayout(g,size[0],size[1]);
                check(layout!=null&&new Rectangle(0,0,size[0],size[1]).contains(layout.panel()),"Help does not fit");
                check(String.join(" ",GameControls.HINTS).equals(String.join(" ",layout.rows())),"Help lost controls");
                var fm=g.getFontMetrics(layout.font());
                for(var row:layout.rows())check(fm.stringWidth(row)<=layout.panel().width-24,"Help row clipped");
                check(32+fm.getAscent()+(layout.rows().size()-1)*layout.lineHeight()+fm.getDescent()<=layout.panel().height,
                    "Help last instruction clipped");
                GameControls.drawHelp(g,size[0],size[1]);
            }finally{g.dispose();}
        }
    }
    private static void draw(Graphics2D g,int w,int h,HouseMap map,int page,boolean van,
            VanSensorStations.Station probe,LanVideoCameras.Camera camera,boolean zoomed){
        var view=new SiteMapViewport();
        if(zoomed){
            var plot=van?VanSiteMapScreen.plotBounds(w,h,true):SiteMapView.plotBounds(w,h,true);
            view.zoomAt(plot,4,plot.getCenterX(),plot.getCenterY());
            view.pan(plot,plot.width/6,plot.height/7);
            var fitted=map.sitePlan().fit(page,plot);
            var enlarged=map.sitePlan().fit(page,plot,view);
            if(fitted!=null)check(enlarged!=null&&enlarged.clip().equals(plot)&&
                Math.abs(enlarged.scale()-4*fitted.scale())<1e-8,"Zoomed projection changed clip or scale");
        }
        if(van)VanSiteMapScreen.draw(g,w,h,map,List.of(probe),
            Map.of(1,new VanSiteMapScreen.Reading(100,"Motion: awaiting activity")),
            Map.of(),List.of(camera),Map.of(0,true),page,0,100,view);
        else{
            var p=map.spawn(0);SiteMapView.draw(g,w,h,map,page,p.x(),p.y(),p.z(),Math.PI/4,view);
        }
    }
    private static void capture(Path file,HouseMap map,int page,boolean van,VanSensorStations.Station probe,
                                LanVideoCameras.Camera camera,boolean zoomed)throws Exception{
        var frame=new JFrame("Production site map overlay / "+map.site());
        try{
            SwingUtilities.invokeAndWait(()->{
                frame.setContentPane(new JPanel(){
                    @Override protected void paintComponent(Graphics g){
                        super.paintComponent(g);
                        draw((Graphics2D)g,getWidth(),getHeight(),map,page,van,probe,camera,zoomed);
                    }
                });
                frame.getContentPane().setBackground(new Color(22,29,33));
                var available=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
                frame.setBounds(available.x+8,available.y+8,
                    Math.min(1120,available.width-16),Math.min(740,available.height-16));
                frame.setAlwaysOnTop(true);frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
                frame.setVisible(true);frame.toFront();
            });
            var robot=new Robot();robot.waitForIdle();Thread.sleep(400);
            var screen=GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
            check(screen.contains(frame.getBounds()),"Desktop proof window extends beyond visible work area");
            check(ImageIO.write(robot.createScreenCapture(frame.getBounds()),"png",file.toFile()),"PNG unavailable");
            System.out.println("Captured actual desktop production overlay "+file);
        }finally{SwingUtilities.invokeAndWait(frame::dispose);}
    }
}
