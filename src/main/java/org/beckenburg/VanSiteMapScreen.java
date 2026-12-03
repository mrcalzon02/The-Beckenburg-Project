package org.beckenburg;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Large readable site plan and live, host-authorized sensor data. */
public final class VanSiteMapScreen {
    private VanSiteMapScreen(){}
    // Retain tested screen cells between genuine changes in placement,
    // projection, door/window state or source revision.
    private static final java.util.Map<String,List<java.awt.Point>> MASKS=
        new java.util.LinkedHashMap<>(48,.75f,true){
            @Override protected boolean removeEldestEntry(
                    java.util.Map.Entry<String,List<java.awt.Point>> eldest){return size()>48;}
        };
    private static synchronized List<java.awt.Point> footprint(HouseMap map,
            SitePlanLayout plan,int page,VanSensorStations.Station station,SitePlanLayout.Projection p){
        Rectangle clip=p.clip();
        String key=map.level().revision()+":"+map.doorSnapshot()+":"+map.windowSnapshot()+":"+page+":"+
            station.id()+":"+station.room()+":"+station.tool()+":"+station.tier()+":"+station.x()+":"+station.y()+":"+station.z()+":"+p;
        List<java.awt.Point> cached=MASKS.get(key);
        if(cached!=null)return cached;
        int radius=(int)Math.ceil(SensorCoverage.radius(station)*p.scale());
        int cx=p.x(station.x()),cy=p.z(station.z());
        var points=new ArrayList<java.awt.Point>();
        int step=4;
        // Bound iteration by the actual plot, not a fixed minimum zoom.
        for(int sy=Math.max(clip.y,cy-radius);sy<Math.min(clip.y+clip.height,cy+radius+1);sy+=step)
            for(int sx=Math.max(clip.x,cx-radius);sx<Math.min(clip.x+clip.width,cx+radius+1);sx+=step){
                double wx=p.worldX(sx+step/2d),wz=p.worldZ(sy+step/2d);
                if(SensorCoverage.contains(map,station,station.room(),wx,wz))
                    points.add(new java.awt.Point(sx,sy));
            }
        cached=List.copyOf(points);MASKS.put(key,cached);return cached;
    }
    public record Reading(int tick,String text){
        public Reading {
            if(tick<0||text==null||text.isBlank()||text.length()>150||text.indexOf('|')>=0)
                throw new IllegalArgumentException("bad sensor reading");
        }
    }
    public static List<Double> floors(HouseMap map){return map.sitePlan().floors();}
    static Rectangle panelBounds(int width,int height){
        int margin=width<600?10:20,top=height<340?36:64;
        return new Rectangle(margin,top,Math.max(0,width-margin*2),Math.max(0,height-top-14));
    }
    static int floorAt(int width,int height,HouseMap map,int current,int x,int y){
        var plan=map.sitePlan();
        return plan.floorControlPage(panelBounds(width,height),current,plan.vanPage(),x,y);
    }
    static Rectangle plotBounds(int width,int height,boolean expanded){
        var panel=panelBounds(width,height);
        int sidebar=Math.min(272,Math.max(100,panel.width/3));
        int toolbar=expanded?SiteMapViewport.toolbarHeight(panel):0;
        return new Rectangle(panel.x+10,panel.y+52+toolbar,Math.max(1,panel.width-sidebar-28),
            Math.max(1,panel.height-87-toolbar));
    }
    public static void draw(Graphics2D g,int width,int height,HouseMap map,
            List<VanSensorStations.Station> source,Map<Integer,Reading> readings,
            int requestedFloor,int requestedScroll,int tick){
        draw(g,width,height,map,source,readings,Map.of(),List.of(),Map.of(),requestedFloor,requestedScroll,tick);
    }
    public static void draw(Graphics2D graphics,int width,int height,HouseMap map,
            List<VanSensorStations.Station> source,Map<Integer,Reading> readings,
            Map<Integer,FieldSensorDetection.Pulse> alerts,
            List<LanVideoCameras.Camera> cameras,Map<Integer,Boolean> cameraPower,
            int requestedFloor,int requestedScroll,int tick){
        draw(graphics,width,height,map,source,readings,alerts,cameras,cameraPower,
            requestedFloor,requestedScroll,tick,null);
    }
    static void draw(Graphics2D graphics,int width,int height,HouseMap map,
            List<VanSensorStations.Station> source,Map<Integer,Reading> readings,
            Map<Integer,FieldSensorDetection.Pulse> alerts,
            List<LanVideoCameras.Camera> cameras,Map<Integer,Boolean> cameraPower,
            int requestedFloor,int requestedScroll,int tick,SiteMapViewport viewport){
        Rectangle panel=panelBounds(width,height);
        if(panel.width<180||panel.height<95)return;
        var g=(Graphics2D)graphics.create();
        try{
            g.clip(panel);
            var plan=map.sitePlan();int page=plan.page(requestedFloor);
            int x=panel.x,y=panel.y,w=panel.width,h=panel.height;
            int sidebar=Math.min(272,Math.max(100,w/3));
            var plot=plotBounds(width,height,viewport!=null);
            int left=x+10,right=x+w-sidebar-8,top=plot.y;
            int landmarkRows=13;
            var projection=plan.fit(page,plot,viewport);
            g.setColor(new Color(7,14,20,248));g.fillRoundRect(x,y,w,h,10,10);
            g.setColor(new Color(153,209,188));g.drawRoundRect(x,y,w-1,h-1,10,10);
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,14));
            g.drawString(SitePlanLayout.fitLabel(g.getFontMetrics(),
                "SITE MAP / "+plan.floorLabel(page)+"   M close / ↑↓ probes",
                SitePlanLayout.homeFloorBounds(panel).x-left-6),left,y+17);
            plan.drawHomeFloor(g,panel,page,plan.vanPage(),"VAN");
            plan.drawFloorControls(g,panel,page);
            if(viewport!=null)viewport.drawControls(g,panel);
            var placed=new ArrayList<VanSensorStations.Station>();
            var unresolved=new ArrayList<VanSensorStations.Station>();
            for(var s:source){
                int location=plan.sensorPage(map,s);
                if(location==page)placed.add(s);
                else if(location<0)unresolved.add(s);
            }
            if(projection!=null){
                plan.drawBase(g,page,projection);
                var overlay=(Graphics2D)g.create();
                try{
                    overlay.clip(plot);
                    for(var station:placed){
                        if(!station.tool().equals("MOTION_SENSOR")&&!station.tool().equals("SOUND_SENSOR"))continue;
                        boolean motion=station.tool().equals("MOTION_SENSOR");
                        boolean flashing=flashing(alerts,station.id(),tick);
                        overlay.setColor(motion?new Color(120,219,154,flashing?105:47):
                            new Color(119,176,237,flashing?107:48));
                        for(var pixel:footprint(map,plan,page,station,projection))
                            overlay.fillRect(pixel.x,pixel.y,4,4);
                    }
                }finally{overlay.dispose();}
                plan.drawPortals(g,map,page,projection);
                plan.drawLandmarks(g,page,projection);
                var marks=(Graphics2D)g.create();
                try{
                    marks.clip(plot);
                    marks.setFont(new Font(Font.SANS_SERIF,Font.BOLD,11));
                    for(var s:placed){
                        if(!projection.visible(s.x(),s.z()))continue;
                        int px=projection.x(s.x()),pz=projection.z(s.z());
                        marks.setColor(flashing(alerts,s.id(),tick)?new Color(255,241,141):toolColor(s.tool()));
                        marks.fillOval(px-5,pz-5,10,10);marks.setColor(Color.BLACK);marks.drawOval(px-5,pz-5,10,10);
                        marks.setColor(new Color(244,244,232));marks.drawString(prefix(s.tool())+s.id(),px+7,pz-4);
                    }
                    for(var camera:cameras){
                        if(plan.positionPage(map,camera.room(),camera.x(),camera.y(),camera.z())!=page||
                                !projection.visible(camera.x(),camera.z()))continue;
                        int px=projection.x(camera.x()),pz=projection.z(camera.z());
                        marks.setColor(cameraPower.getOrDefault(camera.owner(),false)?new Color(243,208,132):new Color(114,124,129));
                        marks.fillRect(px-4,pz-4,9,9);marks.drawString("C"+(camera.owner()+1),px+7,pz-5);
                    }
                }finally{marks.dispose();}
            }
            SitePlanLayout.legend(g,left,y+h-7-landmarkRows,Math.max(0,right-left-12),plan.surveyed());
            plan.landmarkLegend(g,left,y+h-6,Math.max(0,right-left-12),page,false);
            // A sensor whose elevation is absent/ambiguous is not removed from
            // the operator's readings; show it without a fabricated map marker.
            var rows=new ArrayList<VanSensorStations.Station>(placed);
            rows.sort(Comparator.comparingInt(VanSensorStations.Station::id));
            unresolved.sort(Comparator.comparingInt(VanSensorStations.Station::id));rows.addAll(unresolved);
            var side=(Graphics2D)g.create();
            try{
                int sideTop=top-6;
                side.clipRect(right,sideTop,sidebar+2,Math.max(1,y+h-sideTop-2));
                side.setColor(new Color(126,168,165));side.drawLine(right,sideTop,right,y+h-8);
                int sx=right+8,available=sidebar-10;
                side.setFont(new Font(Font.SANS_SERIF,Font.BOLD,12));
                side.setColor(new Color(214,225,217));
                side.drawString(SitePlanLayout.fitLabel(side.getFontMetrics(),"DEPLOYED / FLOOR "+(page+1),available),sx,top+11);
                side.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,11));
                int rowHeight=36;
                int footer=cameras.isEmpty()?22:39;
                int maxRows=Math.max(0,(y+h-footer-(top+28))/rowHeight);
                int start=Math.max(0,Math.min(requestedScroll,Math.max(0,rows.size()-maxRows)));
                if(rows.isEmpty())side.drawString(SitePlanLayout.fitLabel(side.getFontMetrics(),"No probes on this floor",available),sx,top+28);
                for(int i=start;i<Math.min(rows.size(),start+maxRows);i++){
                    var s=rows.get(i);Reading reading=readings.get(s.id());
                    int yy=top+28+(i-start)*rowHeight;
                    boolean unknown=i>=placed.size();
                    String location=unknown?"? elevation":map.roomName(s.room());
                    side.setColor(toolColor(s.tool()));
                    side.drawString(SitePlanLayout.fitLabel(side.getFontMetrics(),prefix(s.tool())+s.id()+"  "+location,available),sx,yy);
                    side.setColor(new Color(218,227,219));
                    String value=reading==null?"Awaiting first sample":
                        tick-reading.tick()>35?"Signal stale / no recent sample":reading.text();
                    side.drawString(SitePlanLayout.fitLabel(side.getFontMetrics(),value,available),sx,yy+15);
                }
                side.setColor(new Color(142,173,171));
                if(!cameras.isEmpty()){
                    long connected=cameras.stream().filter(c->cameraPower.getOrDefault(c.owner(),false)).count();
                    side.drawString(SitePlanLayout.fitLabel(side.getFontMetrics(),"CAMERAS "+connected+"/"+cameras.size()+" LIVE",available),sx,y+h-26);
                }
                side.drawString(SitePlanLayout.fitLabel(side.getFontMetrics(),
                    placed.size()+" on floor"+(unresolved.isEmpty()?"":" / "+unresolved.size()+" unresolved"),available),sx,y+h-10);
            }finally{side.dispose();}
        }finally{g.dispose();}
    }
    private static boolean flashing(Map<Integer,FieldSensorDetection.Pulse> alerts,int id,int tick){
        var alert=alerts.get(id);
        return alert!=null&&tick>=alert.tick()&&tick-alert.tick()<=20&&(tick/3)%2==0;
    }
    private static Color toolColor(String tool){
        return switch(tool){
            case "THERMAL_BEACON" -> new Color(249,180,111);
            case "MOTION_SENSOR" -> new Color(164,243,157);
            case "SOUND_SENSOR" -> new Color(118,184,240);
            default -> new Color(122,223,182);
        };
    }
    private static String prefix(String tool){
        return switch(tool){
            case "THERMAL_BEACON"->"T";case "MOTION_SENSOR"->"M";case "SOUND_SENSOR"->"S";
            case "LASER_GRID"->"L";default->"E";
        };
    }
}
