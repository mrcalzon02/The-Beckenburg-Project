package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Vec;

/** Compares the same furnished Manor with its shared and bespoke materials. */
final class BlackthornSiteFinishReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MANSION;
    private static final String RESOURCE = "/org/beckenburg/sites/mansion/site-finishes/";
    private static final String STEM = "blackthorn-domestic-furnishings";

    private record PositionFace(Vec a,Vec b,Vec c) {}
    private record View(String name,Vec feet,Vec gaze,boolean elevated) {}

    public static void main(String[] args) throws Exception {
        if (args.length!=2 && (args.length!=3 || !args[2].equals("--packaged"))) {
            throw new IllegalArgumentException("BlackthornSiteFinishReview <packet> <output> [--packaged]");
        }
        Path packet=Path.of(args[0]), output=Files.createDirectories(Path.of(args[1]));
        verifyResources(packet,args.length==3);
        System.clearProperty(MansionNativeLevel.FINISH_PROPERTY);
        System.setProperty(MansionNativeLevel.DOMESTIC_PROPERTY,"true");
        var original=new HouseMap(SITE);
        System.setProperty(MansionNativeLevel.FINISH_PROPERTY,"true");
        var fitted=new HouseMap(SITE);
        var baseline=original.nativeInvestigation();
        var scene=fitted.nativeInvestigation();
        require(scene!=null && original.valid() && fitted.valid() && RitualSites.valid(fitted),"Invalid loaded material scene");
        require(baseline.physics().sha256().equals(scene.physics().sha256()) && baseline.spaces().equals(scene.spaces())
            && original.level().portals().equals(fitted.level().portals()) && original.level().rooms().equals(fitted.level().rooms()),
            "Material fit changed the signed physical scene");
        require(!original.level().revision().equals(fitted.level().revision())
            && HouseMap.forNetworkRevision(SITE,fitted.level().revision()).nativeInvestigation()==scene,
            "Signed visual source is missing from ordinary named dispatch");
        var geometry=positions(baseline.model());
        require(geometry.equals(positions(scene.model())),"Original visual triangle positions changed");
        var selected=new HashSet<String>();
        var old=new HashSet<Integer>();
        for (var triangle:scene.model().triangles()) {
            int material=triangle.material();
            if (!old.add(material)) continue;
            String name=GlbProps.materialName(material);
            if (!name.startsWith("Beckenburg site finish / Blackthorn / ")) continue;
            var sampler=GlbProps.staticSampler(material);
            require(sampler!=null && sampler.authoredSiteFinish
                && RuntimeTextureMipPolicy.eligible(material,GlbProps.textureWidth(material),GlbProps.textureHeight(material),false,false),
                "A loaded finish missed its MIP gate " + name);
            selected.add(name);
        }
        require(selected.size()>=12,"Expected map-specific wall, roof and room floor textures " + selected);
        require(!RuntimeTextureMipPolicy.authoredSiteFinish(GlbProps.VAN_MAP_MATERIAL),"Van display entered the finish policy");
        var views=List.of(
            new View("breakfast",new Vec(39.20,0,45.08),new Vec(36.55,.99,48.08),false),
            new View("ballroom",new Vec(47,0,35.60),new Vec(47,1.05,31.10),false),
            new View("guest",new Vec(12.82,3.6,28.17),new Vec(9.88,4.48,26.01),false),
            new View("kitchen",new Vec(33.20,0,26.40),new Vec(33.15,.4,22.15),false),
            new View("entrance",new Vec(22,0,54),new Vec(22,2.35,49.70),false),
            new View("roof",new Vec(49,15.0,45.5),new Vec(39,8.0,38.0),true));
        var rows=new java.util.ArrayList<String>();
        rows.add("view\tchanged_pixels\texact_depth_differing_pixels");
        for (View view:views) {
            var left=capture(original,view,output.resolve(view.name()+"-shared.png"));
            var right=capture(fitted,view,output.resolve(view.name()+"-blackthorn.png"));
            int changed=0,differentDepth=0,visibleDepthChanged=0;
            double maxDepthDelta=0;
            for (int pixel=0;pixel<left.pixels().length;pixel++) {
                if(left.pixels()[pixel]!=right.pixels()[pixel]) changed++;
                double a=left.depths()[pixel],b=right.depths()[pixel];
                if(Double.doubleToLongBits(a)!=Double.doubleToLongBits(b)) {
                    differentDepth++;
                    if(Math.abs(a-b)>.00001 || Double.isFinite(a)!=Double.isFinite(b)) visibleDepthChanged++;
                    maxDepthDelta=Math.max(maxDepthDelta,Math.abs(a-b));
                }
            }
            require(visibleDepthChanged==0 && changed>1200,"Material render mismatch " + view.name() + " with " + changed
                + " changed color pixels, " + visibleDepthChanged + " depth changes and max depth delta " + maxDepthDelta);
            rows.add(String.format(Locale.ROOT,"%s\t%d\t%d",view.name(),changed,differentDepth));
        }
        Files.write(output.resolve("material-views.tsv"),rows);
        System.out.println("PASS " + selected.size() + " embedded map-specific textures and six matched render and depth views");
        System.out.println("BLACKTHORN FINISH " + fitted.level().revision() + " " + scene.physics().sha256());
    }

    private static HashMap<PositionFace,Integer> positions(GlbProps.Model model) {
        var positions=new HashMap<PositionFace,Integer>();
        for (var source:model.triangles()) {
            var face=new PositionFace(point(source.a()),point(source.b()),point(source.c()));
            positions.merge(face,1,Integer::sum);
        }
        return positions;
    }

    private static Vec point(GlbProps.Vertex v){return new Vec(v.x(),v.y(),v.z());}

    private static void verifyResources(Path packet,boolean packaged)throws Exception {
        for (String file:List.of(STEM+".glb",STEM+".hcs2","source-hashes.tsv")) {
            var url=BlackthornSiteFinishReview.class.getResource(RESOURCE+file);
            require(url!=null && (!packaged||url.getProtocol().equals("jar")),"Missing exact packet resource " + file);
            try(var input=url.openStream()){
                require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(packet.resolve(file))),"Packet bytes differed for " + file);
            }
        }
    }

    private static SceneRenderer capture(HouseMap map,View view,Path target)throws Exception {
        Vec feet=view.feet(), gaze=view.gaze();
        require(view.elevated()||map.traversable(feet.x(),feet.y(),feet.z()),"Unsupported player camera " + view.name());
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=feet.x();renderer.z=feet.z();renderer.eyeHeight=feet.y()+HunterPosture.STANDING_EYE;
        renderer.yaw=Math.atan2(gaze.x()-feet.x(),gaze.z()-feet.z());
        renderer.pitch=Math.atan2(gaze.y()-renderer.eyeHeight,Math.hypot(gaze.x()-feet.x(),gaze.z()-feet.z()));
        renderer.environmentLight=view.elevated()?2.15:1.35;
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",target.toFile()),"No PNG encoder");
        return renderer;
    }

    private static void require(boolean condition,String reason){if(!condition)throw new IllegalStateException(reason);}
}
