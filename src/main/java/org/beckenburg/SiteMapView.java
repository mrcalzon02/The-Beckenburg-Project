package org.beckenburg;

import java.awt.*;

/** Handheld map, using the same floor authority as the live van monitor.
 * Only the caller's own position is rendered; no hidden entity or player data.
 */
public final class SiteMapView {
    private SiteMapView(){}
    public static double[] floors(HouseMap map){return map.sitePlan().floors().stream().mapToDouble(Double::doubleValue).toArray();}
    static Rectangle panelBounds(int width,int height){
        int left=width<500?10:16,top=height<350?35:85;
        return new Rectangle(left,top,Math.max(0,width-2*left),Math.max(0,height-top-20));
    }
    static int floorAt(int width,int height,HouseMap map,int current,int x,int y){
        return map.sitePlan().floorControlPage(panelBounds(width,height),current,x,y);
    }
    static int floorAt(int width,int height,HouseMap map,int current,int x,int y,
                       double px,double py,double pz){
        var plan=map.sitePlan();
        return plan.floorControlPage(panelBounds(width,height),current,plan.hunterPage(map,px,py,pz),x,y);
    }
    static Rectangle plotBounds(int width,int height,boolean expanded){
        var panel=panelBounds(width,height);
        int toolbar=expanded?SiteMapViewport.toolbarHeight(panel):0;
        return new Rectangle(panel.x+12,panel.y+52+toolbar,Math.max(1,panel.width-24),
            Math.max(1,panel.height-91-toolbar));
    }
    /** The game moves forward in +sin(yaw) X and +cos(yaw) Z.
     * The plan uses the same axes; yaw zero therefore points down the page. */
    static Polygon headingArrow(int x,int z,double yaw){
        double dx=Math.sin(yaw),dz=Math.cos(yaw),rx=dz,rz=-dx;
        return new Polygon(new int[]{
            x+(int)Math.round(10*dx),
            x+(int)Math.round(-6*dx+6*rx),
            x+(int)Math.round(-3*dx),
            x+(int)Math.round(-6*dx-6*rx)
        },new int[]{
            z+(int)Math.round(10*dz),
            z+(int)Math.round(-6*dz+6*rz),
            z+(int)Math.round(-3*dz),
            z+(int)Math.round(-6*dz-6*rz)
        },4);
    }
    public static void draw(Graphics2D graphics,int width,int height,HouseMap map,int requestedPage,
                            double px,double py,double pz){
        draw(graphics,width,height,map,requestedPage,px,py,pz,Double.NaN,null);
    }
    static void draw(Graphics2D graphics,int width,int height,HouseMap map,int requestedPage,
                            double px,double py,double pz,SiteMapViewport viewport){
        draw(graphics,width,height,map,requestedPage,px,py,pz,Double.NaN,viewport);
    }
    static void draw(Graphics2D graphics,int width,int height,HouseMap map,int requestedPage,
                            double px,double py,double pz,double yaw,SiteMapViewport viewport){
        Rectangle panel=panelBounds(width,height);
        if(panel.width<100||panel.height<85)return;
        var g=(Graphics2D)graphics.create();
        try{
            g.clip(panel);
            var plan=map.sitePlan();
            int page=plan.page(requestedPage);
            int left=panel.x+12,top=panel.y+12;
            g.setColor(new Color(10,17,23,248));g.fillRoundRect(panel.x,panel.y,panel.width,panel.height,12,12);
            g.setColor(new Color(148,185,178));g.drawRoundRect(panel.x,panel.y,panel.width-1,panel.height-1,12,12);
            g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,14));g.setColor(new Color(228,209,166));
            int owner=map.roomAt(px,py,pz);
            int actual=plan.positionPage(map,owner,px,py,pz);
            int home=actual>=0?actual:plan.hunterPage(map,px,py,pz);
            g.drawString(SitePlanLayout.fitLabel(g.getFontMetrics(),map.level().title()+" / "+plan.floorLabel(page)+"   M / Esc close",
                SitePlanLayout.homeFloorBounds(panel).x-left-6),left,top+5);
            plan.drawHomeFloor(g,panel,page,home,actual>=0?"YOU":"NEAR");
            plan.drawFloorControls(g,panel,page);
            if(viewport!=null)viewport.drawControls(g,panel);
            int landmarkRows=13;
            var plot=plotBounds(width,height,viewport!=null);
            var projection=plan.fit(page,plot,viewport);
            if(projection!=null){
                plan.drawBase(g,page,projection);
                plan.drawPortals(g,map,page,projection);
                plan.drawLandmarks(g,page,projection);
                if(actual==page&&projection.visible(px,pz)){
                    var mark=(Graphics2D)g.create();
                    try{
                        mark.clip(plot);mark.setColor(new Color(241,210,117));
                        int x=projection.x(px),z=projection.z(pz);
                        if(Double.isFinite(yaw)){
                            var arrow=headingArrow(x,z,yaw);
                            mark.fillPolygon(arrow);mark.setColor(Color.BLACK);mark.drawPolygon(arrow);
                        }else{
                            mark.fillOval(x-4,z-4,9,9);mark.setColor(Color.BLACK);mark.drawOval(x-4,z-4,9,9);
                        }
                    }finally{mark.dispose();}
                }
            }
            SitePlanLayout.legend(g,left,panel.y+panel.height-9-landmarkRows,panel.width-24,plan.surveyed());
            plan.landmarkLegend(g,left,panel.y+panel.height-7,panel.width-24,page,Double.isFinite(yaw)?"▲ You":"● You");
        }finally{g.dispose();}
    }
}
