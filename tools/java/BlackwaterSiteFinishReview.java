package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.editor.EditorGlbReader;

/** Compares the packaged dam dressing to its measured source with the native renderer. */
final class BlackwaterSiteFinishReview {
    private static final HouseMap.Site SITE = HouseMap.Site.BLACKWATER;
    private static final String BASELINE = "beckenburg.review.blackwaterFurnishings";
    private static final String FINISH = "beckenburg.review.blackwaterSiteFinishes";
    private static final String STEM = "blackwater-site-finishes";
    private static final String RESOURCE = "/org/beckenburg/sites/wld-09/site-finishes/";
    private static final String PREFIX = "Beckenburg site finish / Blackwater / ";

    private record Corner(double x,double y,double z,double nx,double ny,double nz) {
        static Corner of(GlbProps.Vertex v) { return new Corner(v.x(),v.y(),v.z(),v.nx(),v.ny(),v.nz()); }
    }
    private record Face(Corner a,Corner b,Corner c) {}
    private record View(String label,Vec camera,Vec target,double lift) {}

    public static void main(String[] args) throws Exception {
        boolean packaged=args.length==3 && args[1].equals("--packaged");
        require(args.length==1 || packaged,"BlackwaterSiteFinishReview <output> [--packaged <source-hashes.tsv>]");
        var output=Files.createDirectories(Path.of(args[0]));
        System.clearProperty(FINISH);
        System.clearProperty(BASELINE);
        var defaultDam=new HouseMap(SITE);
        System.setProperty(BASELINE,"true");
        var old=new HouseMap(SITE);
        var fitted=packaged ? packaged(old,defaultDam,Path.of(args[2])) : overlay();
        verifySources(old,fitted);
        verifyAuthoredNormals();
        var finished=new HashSet<Integer>();
        int count=0;
        var current=fitted.nativeInvestigation();
        for(var face:current.model().triangles()) if(GlbProps.materialName(face.material()).startsWith(PREFIX)) {
            finished.add(face.material());
            count++;
        }
        require(finished.size()==10 && count>400,"Missing actual Blackwater surface bindings");
        long estimate=0;
        for(int material:finished) {
            int w=GlbProps.textureWidth(material),h=GlbProps.textureHeight(material);
            require(RuntimeTextureMipPolicy.eligible(material,w,h,false,false)
                && !RuntimeTextureMipPolicy.eligible(material,w,h,true,false)
                && !RuntimeTextureMipPolicy.eligible(material,w,h,false,true),"Incorrect authored diffuse mip scope");
            estimate+=RuntimeTextureMipPolicy.extraRgbaBytes(w,h);
        }
        for(var view:List.of(
            new View("office",new Vec(23.68,0,27.10),new Vec(21,.90,24.67),0),
            new View("control",new Vec(17,0,40.5),new Vec(12.8,1.04,36.8),0),
            new View("workshop",new Vec(41.8,-6,58.77),new Vec(37.25,-5,58.48),0),
            new View("turbine",new Vec(50,-6,35),new Vec(48,-4.65,27),0),
            new View("lower-valves",new Vec(43,-10,40),new Vec(39.65,-8.70,32.7),0),
            new View("switchgear",new Vec(42.55,-6,13.3),new Vec(42.20,-4.52,8.17),0),
            new View("crest-and-roof-elevated",new Vec(21.4,0,52.3),new Vec(17,2.90,40.8),4.7))) {
            capture(old,view,output.resolve(view.label()+"-original.png"));
            capture(fitted,view,output.resolve(view.label()+"-fitted.png"));
        }
        System.out.printf("PASS %d textured triangles on %d eligible material families; %d estimated extra diffuse mip bytes%n",count,finished.size(),estimate);
        System.out.println("PASS source geometry, vertex normals, original collision, water, doors and paired software renders");
        System.out.println("BLACKWATER FINISH "+fitted.level().revision()+" "+current.physics().sha256());
    }

    private static HouseMap overlay() {
        var source=PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile("wld-09",BlackwaterNativeLevel.TITLE,
            STEM,new Dock(36,0,82,0),"dam-","metal","concrete","dam-closed-channel","blackwater.water"),"site-finishes/");
        return new HouseMap(SITE,source.level(),null,source.scene());
    }

    private static HouseMap packaged(HouseMap old,HouseMap defaultDam,Path hashes) throws Exception {
        for(String file:List.of(STEM+".glb",STEM+".hcs2","source-hashes.tsv")) {
            var entry=BlackwaterNativeLevel.class.getResource(RESOURCE+file);
            require(entry!=null && entry.getProtocol().equals("jar"),"Missing exact packaged finish "+file);
        }
        try(var manifest=BlackwaterNativeLevel.class.getResourceAsStream(RESOURCE+"source-hashes.tsv")) {
            require(manifest!=null && Arrays.equals(manifest.readAllBytes(),Files.readAllBytes(hashes)),"Packaged dam finish manifest changed");
        }
        System.setProperty(FINISH,"true");
        var result=new HouseMap(SITE);
        require(!result.level().revision().equals(old.level().revision())
            && HouseMap.forNetworkRevision(SITE,result.level().revision()).nativeInvestigation()==result.nativeInvestigation(),
            "Named finish or network dispatch used another revision");
        System.clearProperty(FINISH);
        require(HouseMap.forNetworkRevision(SITE,old.level().revision()).nativeInvestigation()==old.nativeInvestigation(),"Earlier named furnishing revision changed");
        System.clearProperty(BASELINE);
        require(HouseMap.forNetworkRevision(SITE,defaultDam.level().revision()).nativeInvestigation()==defaultDam.nativeInvestigation(),"Default dam revision changed");
        return result;
    }

    private static void verifySources(HouseMap a,HouseMap b) {
        require(a.valid() && b.valid() && RitualSites.valid(b) && a.level().rooms().equals(b.level().rooms())
            && a.level().water().equals(b.level().water()) && a.level().sockets().equals(b.level().sockets())
            && a.level().portals().equals(b.level().portals()),"Dam finish changed playable schedules");
        var prior=a.nativeInvestigation(); var current=b.nativeInvestigation();
        require(prior.physics().sha256().equals(current.physics().sha256()) && prior.spaces().equals(current.spaces())
            && prior.doors().stream().map(NativeInvestigationDoor::spec).toList()
            .equals(current.doors().stream().map(NativeInvestigationDoor::spec).toList()),"Dam finish changed native collision or fitted doors");
        require(geometry(prior.model()).equals(geometry(current.model())),"Dam finish changed actual world vertices, windings or normals");
    }

    private static Map<Face,Integer> geometry(GlbProps.Model model) {
        var triangles=new HashMap<Face,Integer>();
        for(var face:model.triangles()) triangles.merge(new Face(Corner.of(face.a()),Corner.of(face.b()),Corner.of(face.c())),1,Integer::sum);
        return triangles;
    }

    private static void verifyAuthoredNormals() throws Exception {
        try(var input=BlackwaterNativeLevel.class.getResourceAsStream(RESOURCE+STEM+".glb")) {
            require(input!=null,"No exact Blackwater model for GLB normal-bind audit");
            var model=EditorGlbReader.readLevel(input.readAllBytes());
            var nodes=(List<?>)model.root().get("nodes"); var meshes=(List<?>)model.root().get("meshes");
            for(var part:model.primitives()) if(model.materials().get(part.material()).name().startsWith(PREFIX)) {
                var node=(Map<?,?>)nodes.get(part.node());
                var mesh=(Map<?,?>)meshes.get(((Number)node.get("mesh")).intValue());
                var primitive=(Map<?,?>)((List<?>)mesh.get("primitives")).get(part.primitive());
                require(((Map<?,?>)primitive.get("attributes")).keySet().equals(Set.of("POSITION","NORMAL","TEXCOORD_0")),
                    "A new authored Dam primitive carries unsupported mesh attributes");
            }
            int normals=0;
            for(Object raw:(List<?>)model.root().get("materials")) {
                var material=(Map<?,?>)raw;
                if(!String.valueOf(material.get("name")).startsWith(PREFIX)) continue;
                require(material.containsKey("normalTexture"),"Missing Blackwater normal texture binding");
                normals++;
            }
            require(normals==10,"Incomplete Blackwater encoded normal bindings");
        }
    }

    private static void capture(HouseMap map,View view,Path output) throws Exception {
        var p=view.camera(); var target=view.target();
        var floor=map.nativeInvestigation().physics().support(p.x(),p.z(),p.y(),.5);
        require(floor!=null && map.traversable(p.x(),floor.y(),p.z()),"Unsupported Blackwater camera "+view.label());
        var renderer=new SceneRenderer();
        renderer.setRenderSize(880,580);
        renderer.setPsxPreset(PsxPipeline.Preset.OFF);
        renderer.x=p.x(); renderer.z=p.z(); renderer.eyeHeight=floor.y()+HunterPosture.STANDING_EYE+view.lift();
        renderer.yaw=Math.atan2(target.x()-p.x(),target.z()-p.z());
        renderer.pitch=Math.atan2(target.y()-renderer.eyeHeight,Math.hypot(target.x()-p.x(),target.z()-p.z()));
        renderer.lamp=true;
        renderer.setLampHardware(EquipmentTiers.Tier.III,false);
        renderer.environmentLight=1.30;
        renderer.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(renderer.image(),"png",output.toFile()),"No native PNG encoder");
    }

    private static void require(boolean value,String message) {
        if(!value) throw new AssertionError(message);
    }
}
