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

/** Verifies actual native renderer color bindings while measuring unchanged world geometry. */
final class FarmhouseSiteFinishReview {
    private static final HouseMap.Site SITE = HouseMap.Site.FARMHOUSE;
    private static final String PREFIX = "Beckenburg site finish / Hollowmere / ";
    private static final String PROPERTY = "beckenburg.review.farmhouseSiteFinishes";
    private static final String RESOURCE = "/org/beckenburg/sites/farmhouse/site-finishes/";
    private record Corner(double x,double y,double z) {
        static Corner of(GlbProps.Vertex v) { return new Corner(v.x(),v.y(),v.z()); }
    }
    private record Face(Corner a,Corner b,Corner c) {}
    private record View(String label,Vec camera,Vec target,boolean lamp,double raisedCameraMetres) {
        View(String label,Vec camera,Vec target,boolean lamp) { this(label,camera,target,lamp,0); }
    }

    public static void main(String[] args) throws Exception {
        boolean packaged = args.length==3 && args[1].equals("--packaged");
        if(args.length!=1 && !packaged) throw new IllegalArgumentException("FarmhouseSiteFinishReview <output> [--packaged <source-hashes.tsv>]");
        var out=Files.createDirectories(Path.of(args[0]));
        System.clearProperty(PROPERTY);
        require(!new HouseMap(SITE).nativeSite(),"Legacy Farm default changed during finish dispatch");
        System.setProperty("beckenburg.review.farmhouseServiceFurnishings","true");
        var original=new HouseMap(SITE);
        var fitted=packaged ? packaged(Path.of(args[2]),original) : isolated(original);
        authoredNormalBindings();
        require(original.valid() && fitted.valid() && RitualSites.valid(fitted),"Farm fixture lost support or ownership");
        var previous=original.nativeInvestigation(); var current=fitted.nativeInvestigation();
        require(previous.physics().sha256().equals(current.physics().sha256()) && previous.spaces().equals(current.spaces())
            && previous.doors().stream().map(NativeInvestigationDoor::spec).toList()
                .equals(current.doors().stream().map(NativeInvestigationDoor::spec).toList()),"Material-only update changed physical authority");
        require(geometry(previous.model()).equals(geometry(current.model())),"World position or winding changed");
        var finishes=new HashSet<String>();
        var materialIds=new HashSet<Integer>();
        int textured=0;
        for(var tri:current.model().triangles()) {
            var name=GlbProps.materialName(tri.material());
            if(name.startsWith(PREFIX)) {
                finishes.add(name.substring(PREFIX.length()));
                materialIds.add(tri.material());
                textured++;
            }
        }
        require(finishes.size()==16 && textured>=2000 && finishes.containsAll(List.of("house upper","house ground",
            "barn ground","barn loft","root cellar","silvered clapboards","house broken-coursed slate")),"Missing imported Farm finish families");
        if(packaged) checkMipEligibility(materialIds);
        for(var view:List.of(
            new View("parlour",new Vec(17.2,0,24.8),new Vec(14.2,.94,24.15),true),
            new View("children",new Vec(18.72,3,17.34),new Vec(14.82,3.70,15.22),true),
            new View("prep",new Vec(16.54,0,11.72),new Vec(19.17,.92,11.61),true),
            new View("laundry",new Vec(28.84,0,32.02),new Vec(30.38,1.10,30.08),true),
            new View("barn",new Vec(37,0,20),new Vec(34.9,.80,13.15),true),
            new View("roof-and-siding",new Vec(9.70,0,29.90),new Vec(17.9,4.65,22.0),false),
            new View("elevated-roof-detail",new Vec(9.70,0,29.90),new Vec(16.5,6.76,22.0),true,6.4))) {
            capture(original,view,out.resolve(view.label()+"-original.png"));
            capture(fitted,view,out.resolve(view.label()+"-fitted.png"));
        }
        System.out.println("PASS geometry, windings, collision, room spaces, and original door schedules");
        System.out.println("PASS "+textured+" real textured triangles across "+finishes.size()+" Farm material families");
        System.out.println("FINISHES "+finishes.stream().sorted().toList());
        System.out.println("FARM FINISH "+fitted.level().revision()+" "+current.physics().sha256());
    }

    private static void checkMipEligibility(Set<Integer> materials) {
        long estimate=0;
        for(int material:materials) {
            int width=GlbProps.textureWidth(material),height=GlbProps.textureHeight(material);
            require(RuntimeTextureMipPolicy.eligible(material,width,height,false,false)
                && !RuntimeTextureMipPolicy.eligible(material,width,height,true,false)
                && !RuntimeTextureMipPolicy.eligible(material,width,height,false,true),
                "Inactive or indiscriminate authored texture mip gate "+GlbProps.materialName(material));
            estimate+=RuntimeTextureMipPolicy.extraRgbaBytes(width,height);
        }
        System.out.println("PASS authored static mip eligibility for "+materials.size()+" diffuse maps, "+estimate+" estimated extra mip bytes");
    }

    private static HouseMap isolated(HouseMap original) {
        var source=PackagedInvestigationLevel.load(new PackagedInvestigationLevel.Profile(
            "farmhouse","Hollowmere Farm","measured-architecture",new Dock(26,0,44,-Math.PI/2),
            "hollowmere-","wood","timber",null,null),"site-finishes/");
        return new HouseMap(SITE,original.level(),null,source.scene());
    }

    private static HouseMap packaged(Path expected,HouseMap original) throws Exception {
        for(String file:List.of("measured-architecture.glb","measured-architecture.hcs2","source-hashes.tsv")) {
            var entry=FarmhouseNativeLevel.class.getResource(RESOURCE+file);
            require(entry!=null && entry.getProtocol().equals("jar"),"Missing packaged finish resource "+file);
        }
        try(var manifest=FarmhouseNativeLevel.class.getResourceAsStream(RESOURCE+"source-hashes.tsv")) {
            require(manifest!=null && Arrays.equals(manifest.readAllBytes(),Files.readAllBytes(expected)),"Packaged finish manifest changed");
        }
        System.setProperty(PROPERTY,"true");
        var fitted=new HouseMap(SITE);
        require(!fitted.level().revision().equals(original.level().revision())
            && HouseMap.forNetworkRevision(SITE,fitted.level().revision()).nativeInvestigation()==fitted.nativeInvestigation(),
            "Named Farm finish and network revisions differ");
        System.clearProperty(PROPERTY);
        require(HouseMap.forNetworkRevision(SITE,original.level().revision()).nativeInvestigation()==original.nativeInvestigation(),
            "Earlier furnished Farm revision did not resolve after the finish check");
        return fitted;
    }

    private static void authoredNormalBindings() throws Exception {
        try(var input=FarmhouseNativeLevel.class.getResourceAsStream(RESOURCE+"measured-architecture.glb")) {
            require(input!=null,"No finish GLB source for editor verification");
            var parsed=EditorGlbReader.readLevel(input.readAllBytes());
            var nodes=(List<?>)parsed.root().get("nodes");
            var meshes=(List<?>)parsed.root().get("meshes");
            for(var primitive:parsed.primitives()) {
                if(!parsed.materials().get(primitive.material()).name().startsWith(PREFIX)) continue;
                var node=(Map<?,?>)nodes.get(primitive.node());
                var mesh=(Map<?,?>)meshes.get(((Number)node.get("mesh")).intValue());
                var definition=(Map<?,?>)((List<?>)mesh.get("primitives")).get(primitive.primitive());
                var attributes=(Map<?,?>)definition.get("attributes");
                require(Set.of("POSITION","NORMAL","TEXCOORD_0").containsAll(attributes.keySet())
                    && attributes.containsKey("TEXCOORD_0"),"Finish added unsupported editor vertex data");
            }
            int normalMaps=0;
            for(Object value:(List<?>)parsed.root().get("materials")) {
                var material=(Map<?,?>)value;
                if(String.valueOf(material.get("name")).startsWith(PREFIX)) {
                    require(material.containsKey("normalTexture"),"Missing tangent normal binding "+material.get("name"));
                    normalMaps++;
                }
            }
            require(normalMaps==16,"Missing authored normals in the revisable GLB");
        }
        System.out.println("PASS sixteen embedded tangent-normal bindings and supported vertex attributes on the new finish primitives");
    }

    private static Map<Face,Integer> geometry(GlbProps.Model model) {
        var result=new HashMap<Face,Integer>();
        for(var tri:model.triangles()) {
            var face=new Face(Corner.of(tri.a()),Corner.of(tri.b()),Corner.of(tri.c()));
            result.merge(face,1,Integer::sum);
        }
        return result;
    }

    private static void capture(HouseMap map,View view,Path path) throws Exception {
        var camera=view.camera(); var aim=view.target();
        var height=map.nativeInvestigation().physics().support(camera.x(),camera.z(),camera.y(),.7);
        require(height!=null && map.traversable(camera.x(),height.y(),camera.z()),"Unsupported render camera "+view.label());
        var r=new SceneRenderer();
        r.setRenderSize(880,580);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.x=camera.x(); r.z=camera.z(); r.eyeHeight=height.y()+HunterPosture.STANDING_EYE+view.raisedCameraMetres();
        r.yaw=Math.atan2(aim.x()-camera.x(),aim.z()-camera.z());
        r.pitch=Math.atan2(aim.y()-r.eyeHeight,Math.hypot(aim.x()-camera.x(),aim.z()-camera.z()));
        r.lamp=view.lamp();
        r.setLampHardware(EquipmentTiers.Tier.III,false);
        r.environmentLight=view.lamp()?1.22:1.6;
        r.drawNetwork(map,List.of(),-1,0);
        require(ImageIO.write(r.image(),"png",path.toFile()),"PNG capture failed");
    }

    private static void require(boolean value,String note) {
        if(!value) throw new AssertionError(note);
    }
}
