package org.beckenburg;

import java.awt.*;

/** Client-only map framing: floor authority and game state remain unchanged. */
final class SiteMapViewport {
    private static final double MAX_ZOOM=8, STEP=Math.sqrt(2);
    private double zoom=1, panX=0, panY=0;
    double zoom(){return zoom;}
    void reset(){zoom=1;panX=panY=0;}
    double offsetX(Rectangle plot){return panX*plot.width;}
    double offsetY(Rectangle plot){return panY*plot.height;}
    private void clamp(){
        double limit=(zoom-1)/2;
        panX=Math.max(-limit,Math.min(limit,panX));
        panY=Math.max(-limit,Math.min(limit,panY));
    }
    /** A narrow floor cannot be dragged completely off the plot. */
    void constrain(Rectangle plot,double fittedWidth,double fittedHeight){
        if(plot.width<2||plot.height<2){reset();return;}
        double x=Math.max(0,(zoom*fittedWidth/plot.width-1)/2);
        double y=Math.max(0,(zoom*fittedHeight/plot.height-1)/2);
        panX=Math.max(-x,Math.min(x,panX));panY=Math.max(-y,Math.min(y,panY));
    }
    void pan(Rectangle plot,int dx,int dy){
        if(plot.width<2||plot.height<2)return;
        panX+=(double)dx/plot.width;panY+=(double)dy/plot.height;clamp();
    }
    void zoomAt(Rectangle plot,int steps,double x,double y){
        if(plot.width<2||plot.height<2||steps==0)return;
        double next=Math.max(1,Math.min(MAX_ZOOM,zoom*Math.pow(STEP,steps)));
        if(next==zoom)return;
        double ratio=next/zoom;
        double ax=(x-plot.getCenterX())/plot.width,ay=(y-plot.getCenterY())/plot.height;
        panX=ax+(panX-ax)*ratio;panY=ay+(panY-ay)*ratio;
        zoom=next;clamp();
    }
    static final int NO_CONTROL=-2;
    static int toolbarHeight(Rectangle panel){return panel.width>=180&&panel.height>=130?24:0;}
    static Rectangle control(Rectangle panel,int action){
        int x=panel.x+10,y=panel.y+49;
        return switch(action){
            case -1 -> new Rectangle(x,y,26,20);
            case 0 -> new Rectangle(x+29,y,58,20);
            case 1 -> new Rectangle(x+90,y,26,20);
            default -> throw new IllegalArgumentException("zoom control");
        };
    }
    static int controlAt(Rectangle panel,int x,int y){
        if(toolbarHeight(panel)==0)return NO_CONTROL;
        for(int i=-1;i<=1;i++)if(control(panel,i).contains(x,y))return i;
        return NO_CONTROL;
    }
    void drawControls(Graphics2D graphics,Rectangle panel){
        if(toolbarHeight(panel)==0)return;
        var g=(Graphics2D)graphics.create();
        try{
            g.clip(panel);g.setFont(new Font(Font.SANS_SERIF,Font.BOLD,10));
            for(int i=-1;i<=1;i++){
                var b=control(panel,i);
                g.setColor(new Color(31,45,51));g.fillRoundRect(b.x,b.y,b.width,b.height,5,5);
                g.setColor(new Color(148,185,178));g.drawRoundRect(b.x,b.y,b.width-1,b.height-1,5,5);
                String label=i<0?"−":i>0?"+":(Math.round(zoom*100)+"% FIT");
                g.drawString(label,b.x+(b.width-g.getFontMetrics().stringWidth(label))/2,b.y+14);
            }
            g.setColor(new Color(169,190,184));
            int textX=panel.x+134;
            g.drawString(SitePlanLayout.fitLabel(g.getFontMetrics(),"CTRL+wheel zoom / drag pan / 0 fit",panel.x+panel.width-textX-8),textX,panel.y+63);
        }finally{g.dispose();}
    }
}
