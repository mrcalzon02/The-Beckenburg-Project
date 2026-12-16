package org.beckenburg;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Shared measured-volume plan for the handheld map and the van sensor monitor.
 * These are authored room-volume footprints, not inferred wall meshes or a
 * new navigation authority. Geometry is immutable; doors and readings are live.
 */
final class SitePlanLayout {
    private static final double DATUM_EPS=.125;
    static final Color OPEN=new Color(132,209,166), CLOSED=new Color(232,159,88),
        WINDOW=new Color(116,182,221), STAIR=new Color(193,170,226);
    private static final Color INSIDE=new Color(39,57,62), OUTSIDE=new Color(25,40,41),
        BORDER=new Color(124,156,155), MUTED=new Color(129,151,149),
        TEXT=new Color(222,228,213), VAN=new Color(222,199,127);
    private static final TexturePaint SEALED=sealedPattern();

    record Area(String id,int owner,double x0,double z0,double x1,double z1,
                double datum,boolean outside,boolean accessible){
        double area(){return (x1-x0)*(z1-z0);}
        boolean at(double x,double z){return x>=x0&&x<=x1&&z>=z0&&z<=z1;}
        String label(){return id.replace('-', ' ');}
    }
    record Projection(Rectangle clip,double minX,double minZ,double scale,double offsetX,double offsetZ){
        int x(double wx){return (int)Math.round(offsetX+(wx-minX)*scale);}
        int z(double wz){return (int)Math.round(offsetZ+(wz-minZ)*scale);}
        double worldX(double px){return minX+(px-offsetX)/scale;}
        double worldZ(double pz){return minZ+(pz-offsetZ)/scale;}
        boolean visible(double wx,double wz){return clip.contains(x(wx),z(wz));}
        Rectangle bounds(Area a){
            return new Rectangle(x(a.x0()),z(a.z0()),Math.max(1,x(a.x1())-x(a.x0())),
                Math.max(1,z(a.z1())-z(a.z0())));
        }
    }
    /** Static public navigation mounts, never the selected rite or current evidence. */
    record Landmark(String id,String code,int owner,double x,double y,double z,int page){}
    private static final Color POWER_MARK=new Color(249,204,119), RITE_MARK=new Color(219,190,243);
    private final List<Landmark> landmarks;
    private final SitePlanObstructions obstructions;
    private final boolean surveyed;
    private final List<Area> all;
    private final List<Double> floors;
    private final List<VanStaging.Position> van;
    private final int vanPage;
    /** All of this comes from immutable source geometry, not live case data. */
    private record Extent(double minX,double minZ,double maxX,double maxZ){}
    private record FloorGeometry(List<Area> areas,List<Area> labelOrder,Extent extent,String label){}
    private final List<FloorGeometry> geometry;
    private final List<List<Landmark>> floorLandmarks;
    private final List<java.util.Set<String>> floorCodes;

    private SitePlanLayout(boolean surveyed,List<Area> areas,List<Double> floors,
                           List<VanStaging.Position> van,double dockY,HouseMap map){
        this.surveyed=surveyed;
        this.all=areas.stream().sorted(Comparator.comparing(Area::outside).reversed()
            .thenComparing(Comparator.comparingDouble(Area::area).reversed())
            .thenComparing(Area::id)).toList();
        this.floors=List.copyOf(floors);this.van=List.copyOf(van);
        this.vanPage=nearest(dockY);
        var indexed=new ArrayList<FloorGeometry>();
        for(int page=0;page<this.floors.size();page++){
            final int floor=page;
            var owned=all.stream().filter(a->nearest(a.datum())==floor).toList();
            var ordered=owned.stream().sorted(Comparator.comparingDouble(Area::area)).toList();
            double minX=Double.POSITIVE_INFINITY,minZ=Double.POSITIVE_INFINITY;
            double maxX=Double.NEGATIVE_INFINITY,maxZ=Double.NEGATIVE_INFINITY;
            for(var a:owned){
                minX=Math.min(minX,a.x0());minZ=Math.min(minZ,a.z0());
                maxX=Math.max(maxX,a.x1());maxZ=Math.max(maxZ,a.z1());
            }
            if(page==vanPage)for(var v:this.van){
                minX=Math.min(minX,v.x());minZ=Math.min(minZ,v.z());
                maxX=Math.max(maxX,v.x());maxZ=Math.max(maxZ,v.z());
            }
            indexed.add(new FloorGeometry(owned,ordered,new Extent(minX,minZ,maxX,maxZ),
                formatFloorLabel(this.floors.get(page))));
        }
        this.geometry=List.copyOf(indexed);
        var publicMounts=new ArrayList<Landmark>();
        for(var s:map.level().sockets()){
            String code=switch(s.type()){
                case "breaker"->"B";
                case "generator"->"G";
                case "switch"->"S";
                case "gate_release"->"R";
                case "ritual"->switch(s.style()){
                    case "absolution"->"A";case "cleansing"->"P";case "banishment"->"X";
                    default->"";
                };
                default->"";
            };
            if(code.isEmpty())continue;
            int floor=positionPage(map,s.room(),s.x(),s.y(),s.z());
            // Socket heights are wall/lens heights rather than hunter feet.
            // Resolve measured space ownership only; don't guess a storey.
            if(floor>=0&&(surveyed||areas.stream().anyMatch(a->a.owner()==s.room()&&a.accessible()&&a.at(s.x(),s.z()))))
                publicMounts.add(new Landmark(s.id(),code,s.room(),s.x(),s.y(),s.z(),floor));
        }
        // Important public installations remain on top of numerous room switches.
        publicMounts.sort(Comparator.comparingInt(m->m.code().equals("S")?0:m.code().equals("R")?1:2));
        this.landmarks=List.copyOf(publicMounts);
        var marks=new ArrayList<List<Landmark>>();
        var codes=new ArrayList<java.util.Set<String>>();
        for(int page=0;page<this.floors.size();page++){
            final int floor=page;
            var onFloor=landmarks.stream().filter(m->m.page()==floor).toList();
            marks.add(onFloor);
            codes.add(onFloor.stream().map(Landmark::code).collect(java.util.stream.Collectors.toUnmodifiableSet()));
        }
        this.floorLandmarks=List.copyOf(marks);
        this.floorCodes=List.copyOf(codes);
        this.obstructions=new SitePlanObstructions(map);
    }
    static SitePlanLayout from(HouseMap map){
        var areas=new ArrayList<Area>();
        var datums=new TreeSet<Double>();
        var scene=map.nativeInvestigation();
        if(scene!=null){
            for(var s:scene.spaces()){
                if(s.owner()==HouseMap.EXTRACTION_ROOM)continue;
                // Keep indoor sealed context visible. Omit sealed exterior land
                // so an inaccessible landscape cannot shrink the entire plan.
                if(s.outside()&&!s.accessible())continue;
                areas.add(new Area(s.id(),s.owner(),s.x0(),s.z0(),s.x1(),s.z1(),
                    s.floor(),s.outside(),s.accessible()));
                if(s.accessible())datums.add(s.floor());
            }
            datums.add(map.van().placement().y());
        }else{
            // Retain legacy room data and legacy floor paging. No invented
            // architectural subdivision for a level lacking a surveyed scene.
            for(var r:map.level().rooms())if(!r.outside()&&r.id()!=HouseMap.EXTRACTION_ROOM){
                areas.add(new Area(r.name(),r.id(),r.x0(),r.z0(),r.x1(),r.z1(),r.y(),false,true));
                datums.add(r.y());
            }
        }
        var pages=new ArrayList<Double>();
        for(double raw:datums){
            double datum=scene!=null&&Math.abs(raw)<.08?0:raw;
            if(pages.isEmpty()||(scene==null?datum!=pages.get(pages.size()-1):
                    Math.abs(datum-pages.get(pages.size()-1))>DATUM_EPS))pages.add(datum);
        }
        if(pages.isEmpty())pages.add(map.van().placement().y());
        return new SitePlanLayout(scene!=null,areas,pages,map.van().cargoCorners(),map.van().placement().y(),map);
    }
    boolean surveyed(){return surveyed;}
    List<Double> floors(){return floors;}
    List<Area> all(){return all;}
    int vanPage(){return vanPage;}
    int page(int requested){return Math.floorMod(requested,floors.size());}
    /** Geometry and input use exactly the same button bounds on both displays. */
    record FloorControl(Rectangle bounds,int target,String label,boolean selected){}
    List<FloorControl> floorControls(Rectangle panel,int requested){
        int current=page(requested);
        var bar=new Rectangle(panel.x+10,panel.y+24,Math.max(0,panel.width-20),22);
        if(bar.width<40)return List.of();
        var result=new ArrayList<FloorControl>();
        if(floors.size()==1)return List.of(new FloorControl(bar,0,floorLabel(0),true));
        int arrow=Math.min(29,bar.width/5);
        result.add(new FloorControl(new Rectangle(bar.x,bar.y,arrow,bar.height),page(current-1),"‹",false));
        result.add(new FloorControl(new Rectangle(bar.x+bar.width-arrow,bar.y,arrow,bar.height),page(current+1),"›",false));
        int start=bar.x+arrow+3,available=bar.width-2*arrow-6;
        if(available>=floors.size()*39){
            for(int i=0;i<floors.size();i++){
                int x=start+i*available/floors.size(),end=start+(i+1)*available/floors.size();
                String label=floorLabel(i).replace("LOWER ","").replace("UPPER ","").replace("GROUND","G");
                result.add(new FloorControl(new Rectangle(x,bar.y,Math.max(1,end-x-2),bar.height),i,label,i==current));
            }
        }else result.add(new FloorControl(new Rectangle(start,bar.y,available,bar.height),current,
            floorLabel(current)+"  "+(current+1)+"/"+floors.size(),true));
        return List.copyOf(result);
    }
    int floorControlPage(Rectangle panel,int current,int x,int y){
        for(var b:floorControls(panel,current))if(b.bounds().contains(x,y))return b.target();
        return -1;
    }
    /** Header shortcut uses the same bounds for drawing and hit testing. */
    static Rectangle homeFloorBounds(Rectangle panel){
        int width=Math.min(146,Math.max(64,panel.width/3));
        return new Rectangle(panel.x+panel.width-width-10,panel.y+3,width,20);
    }
    int floorControlPage(Rectangle panel,int current,int home,int x,int y){
        if(home>=0&&home<floors.size()&&homeFloorBounds(panel).contains(x,y))return home;
        return floorControlPage(panel,current,x,y);
    }
    void drawHomeFloor(Graphics2D graphics,Rectangle panel,int current,int home,String context){
        if(home<0||home>=floors.size())return;
        var g=(Graphics2D)graphics.create();
        try{
            Rectangle r=homeFloorBounds(panel);
            g.clip(r);
            boolean selected=page(current)==home;
            g.setColor(selected?new Color(69,101,103):new Color(31,45,51));
            g.fillRoundRect(r.x,r.y,r.width,r.height,5,5);
            g.setColor(new Color(241,210,117));
            g.drawRoundRect(r.x,r.y,r.width-1,r.height-1,5,5);
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,11));
            String floor=floorLabel(home).replace("LOWER ","").replace("UPPER ","").replace("GROUND","G");
            String label=fitLabel(g.getFontMetrics(),context+": "+floor,r.width-8);
            g.drawString(label,r.x+(r.width-g.getFontMetrics().stringWidth(label))/2,r.y+14);
        }finally{g.dispose();}
    }
    void drawFloorControls(Graphics2D g,Rectangle panel,int current){
        g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,11));
        for(var b:floorControls(panel,current)){
            var r=b.bounds();
            g.setColor(b.selected()?new Color(69,101,103):new Color(31,45,51));
            g.fillRoundRect(r.x,r.y,r.width,r.height,5,5);
            g.setColor(b.selected()?new Color(238,215,153):new Color(138,178,172));
            g.drawRoundRect(r.x,r.y,r.width-1,r.height-1,5,5);
            String label=fitLabel(g.getFontMetrics(),b.label(),r.width-6);
            g.drawString(label,r.x+(r.width-g.getFontMetrics().stringWidth(label))/2,r.y+15);
        }
    }
    int hunterPage(HouseMap map,double x,double y,double z){
        int actual=positionPage(map,map.roomAt(x,y,z),x,y,z);
        if(actual>=0)return actual;
        // A hunter between floor datums may still browse the nearest page.
        // The position marker itself remains subject to exact ownership.
        int best=0;
        for(int i=1;i<floors.size();i++)if(Math.abs(floors.get(i)-y)<Math.abs(floors.get(best)-y))best=i;
        return best;
    }
    int nearest(double y){
        if(!Double.isFinite(y))return -1;
        int best=-1;double distance=Double.POSITIVE_INFINITY;
        for(int i=0;i<floors.size();i++){
            double d=Math.abs(floors.get(i)-y);
            if(d<distance){distance=d;best=i;}
        }
        return distance<=DATUM_EPS?best:-1;
    }
    List<Area> areas(int page){return page>=0&&page<geometry.size()?geometry.get(page).areas():List.of();}
    String floorLabel(int page){return geometry.get(page).label();}
    private static String formatFloorLabel(double y){
        String number=String.format(Locale.ROOT,"%+.2f",y).replaceFirst("0+$","").replaceFirst("\\.$","");
        return Math.abs(y)<.08?"GROUND":(y<0?"LOWER ":"UPPER ")+number+" m";
    }
    int positionPage(HouseMap map,int owner,double x,double y,double z){
        if(owner<0||owner>=HouseMap.ROOM_COUNT)return -1;
        if(owner==HouseMap.EXTRACTION_ROOM)return vanPage;
        if(!surveyed)return map.outside(owner)?nearest(y):nearest(map.floorY(owner));
        var space=map.nativeInvestigation().spaceAt(x,y,z);
        return space!=null&&space.accessible()&&space.owner()==owner?nearest(space.floor()):-1;
    }
    /** Legacy SENSOR packets carry X/Z and an owner but no elevation. A native
     * owner may cover multiple floors. Refuse a guessed marker in that case;
     * the monitor still lists the authoritative reading as unresolved elevation.
     */
    int sensorPage(HouseMap map,VanSensorStations.Station station){
        return station.hasElevation()?positionPage(map,station.room(),station.x(),station.y(),station.z()):
            sensorPage(map,station.room(),station.x(),station.z());
    }
    int sensorPage(HouseMap map,int owner,double x,double z){
        if(owner<0||owner>=HouseMap.INDOOR_ROOMS)return -1;
        if(!surveyed)return nearest(map.floorY(owner));
        int found=-1;
        for(var a:all)if(a.accessible()&&a.owner()==owner&&a.at(x,z)){
            int candidate=nearest(a.datum());
            if(candidate<0)continue;
            if(found!=-1&&found!=candidate)return -1;
            found=candidate;
        }
        return found;
    }
    Projection fit(int page,Rectangle plot){
        if(plot.width<2||plot.height<2)return null;
        if(page<0||page>=geometry.size())return null;
        var extent=geometry.get(page).extent();
        double minX=extent.minX(),minZ=extent.minZ(),maxX=extent.maxX(),maxZ=extent.maxZ();
        if(!Double.isFinite(minX+minZ+maxX+maxZ))return null;
        double spanX=Math.max(1,maxX-minX),spanZ=Math.max(1,maxZ-minZ);
        double padding=Math.min(8,Math.min(plot.width,plot.height)*.08);
        double scale=Math.min((plot.width-2*padding)/spanX,(plot.height-2*padding)/spanZ);
        if(!(scale>0)||!Double.isFinite(scale))return null;
        return new Projection(new Rectangle(plot),minX,minZ,scale,
            plot.x+(plot.width-spanX*scale)/2,plot.y+(plot.height-spanZ*scale)/2);
    }
    Projection fit(int page,Rectangle plot,SiteMapViewport viewport){
        var base=fit(page,plot);
        if(base==null||viewport==null)return base;
        double cx=plot.getCenterX(),cz=plot.getCenterY(),zoom=viewport.zoom();
        viewport.constrain(plot,2*(cx-base.offsetX()),2*(cz-base.offsetZ()));
        return new Projection(base.clip(),base.minX(),base.minZ(),base.scale()*zoom,
            cx+(base.offsetX()-cx)*zoom+viewport.offsetX(plot),
            cz+(base.offsetZ()-cz)*zoom+viewport.offsetY(plot));
    }
    void drawBase(Graphics2D graphics,int page,Projection projection){
        if(projection==null)return;
        var g=(Graphics2D)graphics.create();
        try{
            g.clip(projection.clip());
            var spaces=areas(page);
            for(var a:spaces){
                Rectangle r=projection.bounds(a);
                g.setPaint(!a.accessible()?SEALED:a.outside()?OUTSIDE:INSIDE);
                g.fillRect(r.x,r.y,r.width,r.height);
                g.setColor(a.accessible()?BORDER:MUTED);
                g.drawRect(r.x,r.y,r.width,r.height);
            }
            drawObstructions(g,page,projection);
            // Draw the smaller rooms first for label placement, then the large
            // courtyard/background names only where they do not obscure them.
            var labels=new ArrayList<Rectangle>();
            g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,11));
            for(var a:geometry.get(page).labelOrder()){
                Rectangle r=projection.bounds(a).intersection(projection.clip());
                if(r.width<25||r.height<15)continue;
                String title=fitLabel(g.getFontMetrics(),a.accessible()?a.label():"× "+a.label(),r.width-6);
                if(title.isEmpty())continue;
                Rectangle text=new Rectangle(r.x+3,r.y+2,g.getFontMetrics().stringWidth(title),13);
                if(labels.stream().anyMatch(text::intersects))continue;
                labels.add(text);g.setColor(a.accessible()?(a.outside()?MUTED:TEXT):new Color(172,172,155));
                g.drawString(title,text.x,text.y+11);
            }
            if(page==vanPage){
                var polygon=new Polygon();
                for(var p:van)polygon.addPoint(projection.x(p.x()),projection.z(p.z()));
                g.setColor(new Color(67,67,46));g.fillPolygon(polygon);
                g.setColor(VAN);g.drawPolygon(polygon);
                Rectangle r=polygon.getBounds();
                int cx=r.x+r.width/2,cz=r.y+r.height/2;
                g.fillOval(cx-2,cz-2,5,5);
                g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,11));
                g.drawString("VAN",cx+5,cz-4);
            }
        }finally{g.dispose();}
    }
    void drawObstructions(Graphics2D graphics,int page,Projection projection){
        obstructions.draw(graphics,page,floors.get(page),areas(page),projection);
    }
    void drawPortals(Graphics2D graphics,HouseMap map,int page,Projection projection){
        if(projection==null)return;
        var g=(Graphics2D)graphics.create();
        try{
            g.clip(projection.clip());
            for(var p:map.level().portals()){
                int floor=p.a()==HouseMap.EXTRACTION_ROOM||p.b()==HouseMap.EXTRACTION_ROOM?vanPage:nearest(p.y());
                if(floor!=page||!projection.visible(p.x(),p.z()))continue;
                int x=projection.x(p.x()),z=projection.z(p.z());
                int half=Math.max(2,(int)Math.round(p.width()*projection.scale()/2));
                g.setColor(p.kind().equals("window")?WINDOW:p.kind().equals("stair")?STAIR:
                    p.door()?(map.doorOpen(p.id())?OPEN:CLOSED):MUTED);
                if(p.alongX())g.fillRect(x-half,z-2,2*half,4);
                else g.fillRect(x-2,z-half,4,2*half);
                if(p.kind().equals("stair")||p.door()&&map.outside(p.a())!=map.outside(p.b())){
                    // Portal coordinate is the authored threshold, not a guessed
                    // second stair landing. Use a symbol in addition to the line.
                    String symbol=p.kind().equals("stair")?"↕":"E";
                    Color ink=p.kind().equals("stair")?STAIR:VAN;
                    g.setColor(new Color(15,24,30));g.fillRoundRect(x+4,z-12,12,12,3,3);
                    g.setColor(ink);g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,10));
                    g.drawString(symbol,x+6,z-2);
                }
            }
        }finally{g.dispose();}
    }
    List<Landmark> landmarks(){return landmarks;}
    void drawLandmarks(Graphics2D graphics,int page,Projection projection){
        if(projection==null||floorLandmarks.get(page).isEmpty())return;
        var g=(Graphics2D)graphics.create();
        try{
            g.clip(projection.clip());
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,10));
            for(var m:floorLandmarks.get(page)){
                if(!projection.visible(m.x(),m.z()))continue;
                int x=projection.x(m.x()),z=projection.z(m.z());
                g.setColor(new Color(15,24,30));g.fillRoundRect(x-6,z-6,13,13,4,4);
                g.setColor(switch(m.code()){
                    case "B","G" -> POWER_MARK;
                    case "S" -> new Color(169,221,175);
                    case "R" -> VAN;
                    default -> RITE_MARK;
                });
                g.drawRoundRect(x-6,z-6,12,12,4,4);
                g.drawString(m.code(),x-g.getFontMetrics().stringWidth(m.code())/2,z+4);
            }
        }finally{g.dispose();}
    }
    /** Always explain the entry symbol, including sites without authored sockets. */
    void landmarkLegend(Graphics2D g,int x,int baseline,int width,int page,String youLabel){
        if(width<35)return;
        g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,10));g.setColor(TEXT);
        var codes=floorCodes.get(page);
        var labels=new ArrayList<String>();
        if(youLabel!=null)labels.add(youLabel);
        labels.add("E entry");
        if(codes.contains("B"))labels.add("B breaker");
        if(codes.contains("G"))labels.add("G generator");
        if(codes.contains("R"))labels.add("R gate");
        if(codes.contains("A"))labels.add("A absolution");
        if(codes.contains("P"))labels.add("P cleansing");
        if(codes.contains("X"))labels.add("X banishment");
        if(codes.contains("S"))labels.add("S switch");
        String full=String.join("  ",labels);
        if(g.getFontMetrics().stringWidth(full)>width){
            labels.clear();
            if(youLabel!=null)labels.add(youLabel);
            labels.add("E entry");
            if(codes.contains("B")||codes.contains("G"))
                labels.add((codes.contains("B")&&codes.contains("G")?"B/G":codes.contains("B")?"B":"G")+" power");
            if(codes.contains("R"))labels.add("R gate");
            String rites=String.join("/",List.of("A","P","X").stream().filter(codes::contains).toList());
            if(!rites.isEmpty())labels.add(rites+" rites");
            if(codes.contains("S"))labels.add("S switch");
        }
        g.drawString(fitLabel(g.getFontMetrics(),String.join("  ",labels),width),x,baseline);
    }
    static String fitLabel(FontMetrics fm,String text,int width){
        if(width<=0)return "";
        if(fm.stringWidth(text)<=width)return text;
        if(fm.stringWidth("…")>width)return "";
        int end=text.length();
        while(end>0&&fm.stringWidth(text.substring(0,end)+"…")>width)end--;
        return end==0?"":text.substring(0,end)+"…";
    }
    static void legend(Graphics2D g,int x,int baseline,int width,boolean surveyed){
        g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,11));
        int at=x;
        Color[] colors={SitePlanObstructions.INK,CLOSED,OPEN,STAIR,WINDOW};
        String[] labels={"Fixed solids","Closed","Open","Stair","Window"};
        for(int i=0;i<labels.length;i++){
            int size=13+g.getFontMetrics().stringWidth(labels[i])+9;
            if(at+size>x+width)break;
            g.setColor(colors[i]);g.fillRect(at,baseline-8,9,8);
            g.setColor(TEXT);g.drawString(labels[i],at+12,baseline);
            at+=size;
        }
        if(surveyed&&at+13+g.getFontMetrics().stringWidth("Sealed")<=x+width){
            g.setPaint(SEALED);g.fillRect(at,baseline-8,9,8);
            g.setColor(TEXT);g.drawString("Sealed",at+12,baseline);
        }
    }
    private static TexturePaint sealedPattern(){
        var tile=new BufferedImage(8,8,BufferedImage.TYPE_INT_RGB);
        var g=tile.createGraphics();
        try{
            g.setColor(new Color(28,33,37));g.fillRect(0,0,8,8);
            g.setColor(new Color(55,63,64));g.drawLine(0,7,7,0);
            g.drawLine(-4,7,7,-4);g.drawLine(4,7,7,4);
        }finally{g.dispose();}
        return new TexturePaint(tile,new Rectangle(0,0,8,8));
    }
}
