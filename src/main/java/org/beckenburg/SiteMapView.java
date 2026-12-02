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
    public static void draw(Graphics2D graphics,int width,int height,HouseMap map,int requestedPage,
                            double px,double py,double pz){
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
            g.drawString(SitePlanLayout.fitLabel(g.getFontMetrics(),map.level().title()+" / "+plan.floorLabel(page),
                panel.width-24),left,top+11);
            g.setFont(new Font(Font.SANS_SERIF,Font.PLAIN,11));g.setColor(new Color(175,196,189));
            String hint=(page+1)+"/"+plan.floors().size()+"  •  "+(plan.surveyed()?"Surveyed rooms":"Room plan")+"  •  Page Up/Down  •  Esc";
            g.drawString(SitePlanLayout.fitLabel(g.getFontMetrics(),hint,panel.width-24),left,top+27);
            int landmarkRows=plan.landmarks().isEmpty()?0:13;
            var plot=new Rectangle(left,top+35,panel.width-24,Math.max(1,panel.height-70-landmarkRows));
            var projection=plan.fit(page,plot);
            if(projection!=null){
                plan.drawBase(g,page,projection);
                plan.drawPortals(g,map,page,projection);
                plan.drawLandmarks(g,page,projection);
                int owner=map.roomAt(px,py,pz);
                if(plan.positionPage(map,owner,px,py,pz)==page&&projection.visible(px,pz)){
                    var mark=(Graphics2D)g.create();
                    try{
                        mark.clip(plot);mark.setColor(new Color(241,210,117));
                        int x=projection.x(px),z=projection.z(pz);
                        mark.fillOval(x-4,z-4,9,9);mark.setColor(Color.BLACK);mark.drawOval(x-4,z-4,9,9);
                    }finally{mark.dispose();}
                }
            }
            SitePlanLayout.legend(g,left,panel.y+panel.height-9-landmarkRows,panel.width-24,plan.surveyed());
            plan.landmarkLegend(g,left,panel.y+panel.height-7,panel.width-24);
        }finally{g.dispose();}
    }
}
