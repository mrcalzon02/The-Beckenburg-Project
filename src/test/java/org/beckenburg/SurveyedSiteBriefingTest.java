package org.beckenburg;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.nio.file.*;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Public dossier follows loaded geometry rather than a development flag. */
public final class SurveyedSiteBriefingTest {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        for(var site:List.of(HouseMap.Site.PRISON,HouseMap.Site.ASYLUM,HouseMap.Site.SCHOOL,HouseMap.Site.COLLEGE)){
            var nativeMap=NativeMapReview.open(site);
            var legacy=new HouseMap(site,LevelPlans.buildSource(site));
            var file=SiteCaseFiles.forMap(nativeMap);
            var text=String.join("\n",file.conditions());
            var old=String.join("\n",SiteCaseFiles.forMap(legacy).conditions());
            check(file.name().equals(nativeMap.level().title()),"Dossier title lost");
            check(text.contains("SURVEYED FLOOR PAGES:")&&text.contains("MAIN BREAKER:")
                &&text.contains("Sealed Iron Circle:")&&text.contains("Purification Font:")&&text.contains("Memorial Lectern:"),
                "Missing public fixture index "+site);
            String upper=site==HouseMap.Site.SCHOOL||site==HouseMap.Site.COLLEGE?"UPPER +3.6 m":"UPPER +3.4 m";
            check(text.contains("LOWER -3 m")&&text.contains(upper),"Floor conditions lost "+site);
            check(!old.contains("SURVEYED FLOOR PAGES:")&&!old.contains("3.4 m")&&!old.contains("3.6 m"),
                "Native-specific claims appeared in saved legacy briefing");
            check(SiteCaseFiles.forMap(legacy).equals(SiteCaseFiles.forSite(legacy.level().id())),
                "Retained legacy conditions changed with native source selection "+site);
            if(site==HouseMap.Site.SCHOOL)
                check(text.contains("main school corridor")&&text.contains("separate service stair"),"School circulation guidance missing");
            if(site==HouseMap.Site.COLLEGE){
                check(text.contains("campus green")&&text.contains("Hatched rooms")&&text.contains("east cellar stairs"),
                    "College circulation or sealed-context guidance missing");
                check(!file.history().get(0).contains("not yet authored"),"College public history missing");
                check(text.contains("GENERATOR:"),"College generator missing");
            }
            var plan=nativeMap.sitePlan();
            for(var socket:nativeMap.level().sockets()){
                String name=switch(socket.type()){
                    case "breaker" -> "MAIN BREAKER";
                    case "generator" -> "GENERATOR";
                    case "ritual" -> switch(socket.style()){
                        case "banishment" -> "Sealed Iron Circle";
                        case "cleansing" -> "Purification Font";
                        case "absolution" -> "Memorial Lectern";
                        default -> "";
                    };
                    default -> "";
                };
                if(name.isEmpty())continue;
                var marker=plan.landmarks().stream().filter(m->m.id().equals(socket.id())).findFirst();
                if(marker.isEmpty()){
                    check(file.conditions().contains(name+": Survey location unresolved; confirm in the field"),
                        "Dossier guessed a floor for an uncharted installation "+socket.id());
                }else{
                    var m=marker.get();
                    var space=nativeMap.nativeInvestigation().spaceAt(m.x(),m.y(),m.z());
                    check(space!=null&&space.accessible()&&space.owner()==m.owner(),"Marker lost measured ownership "+socket.id());
                    check(file.conditions().contains(name+": "+space.id().replace('-', ' ')+" / "+plan.floorLabel(m.page())),
                        "Dossier disagrees with surveyed map marker "+socket.id());
                }
            }
            check(!text.contains("ANCHOR:")&&!text.contains("SPIRIT")&&!text.contains("HIDING|"),"Hidden mission data exposed");
            var first=SiteCaseFiles.page(nativeMap,2,List.of("LIVE TEST STATUS"));
            check(first.contains("LIVE TEST STATUS")&&first.containsAll(file.conditions()),"Field page did not retain live status");
            check(SiteStories.identity(nativeMap.level().id()).title().equals(file.name()),"Printed public identity differs");
            System.out.println("PASS "+site+" native and legacy field conditions; actual floor/fixture index, public history and live status");
            if(args.length>0)capture(nativeMap,Path.of(args[0]).resolve(site+"-briefing.png"));
        }
    }
    private static void capture(HouseMap map,Path out)throws Exception{
        Files.createDirectories(out.toAbsolutePath().getParent());
        var reader=new SiteCaseFiles.Reader();reader.key(KeyEvent.VK_RIGHT);reader.key(KeyEvent.VK_RIGHT);
        var frame=new JFrame("Production site field conditions — "+map.site());
        try{
            SwingUtilities.invokeAndWait(()->{
                frame.setContentPane(new JPanel(){
                    @Override protected void paintComponent(Graphics graphics){
                        super.paintComponent(graphics);reader.draw((Graphics2D)graphics,getWidth(),getHeight(),map,List.of());
                    }
                });
                frame.getContentPane().setBackground(new Color(24,31,34));
                frame.setSize(1050,700);frame.setLocation(40,40);
                frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
                frame.setAlwaysOnTop(true);frame.setVisible(true);frame.toFront();
            });
            var robot=new Robot();robot.waitForIdle();Thread.sleep(400);
            check(ImageIO.write(robot.createScreenCapture(frame.getBounds()),"png",out.toFile()),"PNG writer unavailable");
        }finally{SwingUtilities.invokeAndWait(frame::dispose);}
    }
}
