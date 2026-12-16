package org.beckenburg;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.awt.event.KeyEvent;

/** Default field layout shared by Castle, solo and LAN. No routine function keys. */
public final class GameControls {
    private GameControls(){}
    public static final int RUN=KeyEvent.VK_SHIFT, CROUCH=KeyEvent.VK_CONTROL, JUMP=KeyEvent.VK_SPACE,
        USE=KeyEvent.VK_F, DROP=KeyEvent.VK_R, LIGHT=KeyEvent.VK_T,
        SWAP=KeyEvent.VK_Q, HELP=KeyEvent.VK_H;
    public static final String[] HINTS={
        "WASD move / SHIFT run / CTRL crouch / SPACE jump",
        "E interact / Q cycle / 1-4 slots / F use or raise camera",
        "LMB use or shutter / RMB power / T light / G place",
        "R drop / LMB throw held prop / wheel turn held prop",
        "TAB journal / J casefile / M map (wheel / PgUp/Dn floors / Home return) / H help / ESC menu",
        "Map: CTRL+wheel or +/- zoom / drag to pan / 0 or % FIT reset",
        "C radio voice / V local voice / ENTER local text / SHIFT+ENTER radio text",
        "K field actions, supplies, rituals and voice options",
        "CTRL+SHIFT+F7 performance HUD / CTRL+SHIFT+F8 save frame capture"
    };
    /** Wrap real instructions rather than letting new help rows escape the panel. */
    static List<String> helpRows(FontMetrics fm,int width){
        var rows=new ArrayList<String>();
        for(String hint:HINTS){
            String row="";
            for(String word:hint.split(" ")){
                String next=row.isEmpty()?word:row+" "+word;
                if(!row.isEmpty()&&fm.stringWidth(next)>width){rows.add(row);row=word;}
                else row=next;
            }
            if(!row.isEmpty())rows.add(row);
        }
        return List.copyOf(rows);
    }
    record HelpLayout(Rectangle panel,Font font,List<String> rows,int lineHeight){}
    static HelpLayout helpLayout(Graphics2D graphics,int width,int height){
        int hw=Math.min(width-20,640);
        if(hw<100||height<90)return null;
        int available=hw-24;
        for(int size=14;size>=8;size--){
            var font=new Font(Font.SANS_SERIF,Font.PLAIN,size);
            var fm=graphics.getFontMetrics(font);
            var rows=helpRows(fm,available);
            int line=fm.getHeight()+1,hh=35+rows.size()*line+8;
            if(hh<=height-12&&rows.stream().allMatch(row->fm.stringWidth(row)<=available))
                return new HelpLayout(new Rectangle((width-hw)/2,(height-hh)/2,hw,hh),font,rows,line);
        }
        return null;
    }
    static void drawHelp(Graphics2D graphics,int width,int height){
        var layout=helpLayout(graphics,width,height);
        if(layout==null)return;
        var g=(Graphics2D)graphics.create();
        try{
            var panel=layout.panel();
            int hx=panel.x,hy=panel.y,hw=panel.width,hh=panel.height;
            g.setFont(layout.font());g.clip(panel);
            g.setColor(new Color(13,19,27,245));g.fillRoundRect(hx,hy,hw,hh,10,10);
            g.setColor(new Color(236,207,157));
            g.drawString(SitePlanLayout.fitLabel(g.getFontMetrics(),"HUNTER CONTROLS / H CLOSE",hw-24),hx+12,hy+20);
            g.setColor(new Color(218,225,221));
            int yy=hy+32+g.getFontMetrics().getAscent();
            for(String row:layout.rows()){g.drawString(row,hx+12,yy);yy+=layout.lineHeight();}
        }finally{g.dispose();}
    }
    public static String help(){return String.join("\n",HINTS)+
        "\n\nSolo and multiplayer use the same equipment and interaction simulation."+
        "\nGhost: E fixture / Q next target / Z previous target / 1-8 abilities / SPACE drift.";}
    public static int choose(Component parent,String... labels){
        Object selected=GameDialogs.showInputDialog(parent,"Choose an action","FIELD ACTIONS",
            GameDialogs.PLAIN_MESSAGE,null,labels,labels[0]);
        if(selected==null)return -1;
        for(int i=0;i<labels.length;i++)if(labels[i].equals(selected))return i;
        return -1;
    }
}
