package org.beckenburg;

import java.awt.*;
import java.nio.file.*;
import java.util.Properties;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Scoped source/inspection smoke; not complete map or hardware acceptance. */
public final class NativeMapInspectorTest {
    public static void main(String[] args)throws Exception{
        var site=HouseMap.Site.valueOf(args[0]);
        if(!NativeMapReview.sites().contains(site))throw new AssertionError("not an inspection source");
        var legacy=NativeMapReview.institutional(site)?LevelPlans.buildSource(site).revision():null;
        Properties before=(Properties)System.getProperties().clone();
        var map=NativeMapReview.open(site);
        var scene=map.nativeInvestigation();
        if(scene==null||!map.level().equals(NativeMapReview.source(site)))
            throw new AssertionError("not exact packaged source");
        if(legacy!=null&&(legacy.equals(map.level().revision())||
                !legacy.equals(LevelPlans.buildSource(site).revision())))
            throw new AssertionError("institutional native review changed legacy authority");
        for(String key:before.stringPropertyNames())if(key.startsWith("beckenburg.review.")&&
                !java.util.Objects.equals(before.getProperty(key),System.getProperty(key)))
            throw new AssertionError("review property changed");
        var stops=NativeMapReview.stops(map);
        if(NativeMapReview.standingPoint(map,stops.get(0))==null)
            throw new AssertionError("van has no real standing spawn");
        int supported=0,sealed=0,unavailable=0;
        for(var stop:stops.subList(1,stops.size())){
            var p=NativeMapReview.standingPoint(map,stop);
            if(!stop.space().accessible()){
                sealed++;if(p!=null)throw new AssertionError("sealed viewpoint exposed");
            }else if(p==null)unavailable++;
            else{
                supported++;
                if(!map.traversable(p.x(),p.y(),p.z())||!stop.space().equals(scene.spaceAt(p.x(),p.y(),p.z())))
                    throw new AssertionError("unsupported or incorrect architectural viewpoint");
            }
        }
        if(supported==0)throw new AssertionError("no supported room viewpoint");
        if(!scene.doors().isEmpty()){
            int id=scene.doors().get(0).spec().portal().id();
            boolean initial=map.doorOpen(id);
            map.toggleDoor(id,System.nanoTime()-2_000_000_000L);
            if(map.doorOpen(id)==initial||NativeMapReview.open(site).doorOpen(id)!=initial)
                throw new AssertionError("isolated review door state leaked");
        }
        System.out.println(site+" revision="+map.level().revision()+" collision="+scene.physics().sha256()
            +" supported="+supported+" sealed="+sealed+" unavailable="+unavailable);
        if(args.length>1){
            Path target=Path.of(args[1]);Files.createDirectories(target.toAbsolutePath().getParent());
            var frame=new JFrame("Native map inspection acceptance — "+site);
            try{
                SwingUtilities.invokeAndWait(()->{
                    frame.setContentPane(new NativeMapInspector(frame,NativeMapReview.open(site)));
                    frame.setSize(1100,740);frame.setLocation(30,30);
                    frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
                    frame.setAlwaysOnTop(true);frame.setVisible(true);frame.toFront();
                });
                var robot=new Robot();robot.waitForIdle();Thread.sleep(600);
                if(!ImageIO.write(robot.createScreenCapture(frame.getBounds()),"png",target.toFile()))
                    throw new AssertionError("PNG writer missing");
                System.out.println("Actual visible inspector captured: "+target);
            }finally{SwingUtilities.invokeAndWait(frame::dispose);}
        }
    }
}
