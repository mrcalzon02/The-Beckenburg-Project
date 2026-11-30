package org.beckenburg;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import javax.imageio.ImageIO;

final class BlackpineRoomFinishReview {
    private record Survey(String name,int room,double x,double z,double tx,double ty,double tz) {}
    private record Frame(BufferedImage image,double[] depth) {}

    public static void main(String[] args) throws Exception {
        require(args.length==2,"BlackpineRoomFinishReview <output> <signed-packet-directory>");
        var output=Files.createDirectories(Path.of(args[0]));
        var packet=Path.of(args[1]);
        for(var name:List.of(BlackpineRoomFinishes.MODEL,"source-hashes.tsv")) {
            var asset=BlackpineRoomFinishes.class.getResource(BlackpineRoomFinishes.RESOURCE_DIRECTORY+name);
            require(asset!=null && asset.getProtocol().equals("jar"),"Missing JAR-only Blackpine asset "+name);
            try(var input=asset.openStream()) {
                require(Arrays.equals(input.readAllBytes(),Files.readAllBytes(packet.resolve(name))),"Bundled asset differs: "+name);
            }
        }

        System.clearProperty(BlackpineRoomFinishes.REVIEW_PROPERTY);
        System.clearProperty(BlackpineCampFurnishings.REVIEW_PROPERTY);
        var stock=new HouseMap(HouseMap.Site.BLACKPINE);
        System.setProperty(BlackpineCampFurnishings.REVIEW_PROPERTY,"true");
        var source=new HouseMap(HouseMap.Site.BLACKPINE);
        require(source.level().revision().equals("blackpine-camp-furnishings-v1-305b1ad2437e78f0") && resolves(source),
            "Wrong furnished Blackpine control");
        System.clearProperty(BlackpineCampFurnishings.REVIEW_PROPERTY);
        System.setProperty(BlackpineRoomFinishes.REVIEW_PROPERTY,"true");
        var fitted=new HouseMap(HouseMap.Site.BLACKPINE);
        require(fitted.valid() && RitualSites.valid(fitted) && resolves(fitted)
            && !fitted.level().revision().equals(source.level().revision()),"Named Blackpine finish did not dispatch");
        System.clearProperty(BlackpineRoomFinishes.REVIEW_PROPERTY);
        require(resolves(stock),"Default Blackpine build changed after finish selection");
        compareWorld(source.level(),fitted.level());
        require(source.terrain()==fitted.terrain(),"Palette split the exterior terrain cache");
        auditShell(source,fitted);
        for(var s:List.of(
            new Survey("mess-aisle",2,17.25,41.94,20.22,.61,44.1),
            new Survey("kitchen-prep",3,18.0,33.68,20.32,.76,30.71),
            new Survey("foreman-limewash",6,27.68,14.43,25.3,.85,9.91),
            new Survey("logging-cabin",7,37.1,8.62,35.15,.66,10.53))) {
            var before=draw(source,s,true);
            var after=draw(fitted,s,true);
            require(Arrays.equals(before.depth(),after.depth()),"Palette changed visible depth for "+s.name());
            int changed=changed(before.image(),after.image());
            require(changed>1000,"No actual room finish change for "+s.name());
            write(before,output.resolve(s.name()+"-source.png"));
            write(after,output.resolve(s.name()+"-fitted.png"));
            System.out.println("PASS "+s.name()+" changed RGB pixels "+changed+" and exact native depth");
            if(s.room()==2) {
                var diffuse=draw(fitted,s,false);
                require(Arrays.equals(diffuse.depth(),after.depth()) && changed(diffuse.image(),after.image())>100,
                    "Live texture relief did not change the actual lit material");
                write(diffuse,output.resolve(s.name()+"-fitted-diffuse-only.png"));
                System.out.println("PASS mapped live relief changed "+changed(diffuse.image(),after.image())+" lit pixels at exact depth");
            }
        }
        System.out.println("BLACKPINE FINISH "+source.level().revision()+" -> "+fitted.level().revision());
    }

    private static boolean resolves(HouseMap map) {
        return HouseMap.forNetworkRevision(map.site(),map.level().revision()).level().equals(map.level());
    }

    private static void compareWorld(LevelDefinition before,LevelDefinition after) {
        require(before.rooms().equals(after.rooms())&&before.portals().equals(after.portals())
            &&before.stairs().equals(after.stairs())&&before.voids().equals(after.voids())
            &&before.colliders().equals(after.colliders())&&before.props().equals(after.props())
            &&before.sockets().equals(after.sockets())&&before.dock().equals(after.dock())
            &&before.water().equals(after.water())&&before.sounds().equals(after.sounds()),"Blackpine finish changed gameplay authority");
    }

    private static void auditShell(HouseMap source,HouseMap fitted) throws Exception {
        var shell=SceneRenderer.class.getDeclaredMethod("buildLevelShell",HouseMap.class);
        shell.setAccessible(true);
        var before=(List<?>)shell.invoke(null,source);
        var after=(List<?>)shell.invoke(null,fitted);
        require(before.size()==after.size(),"Blackpine source face count changed");
        var fields=Arrays.stream(before.get(0).getClass().getDeclaredFields()).toList();
        fields.forEach(field->field.setAccessible(true));
        var material=fields.stream().filter(field->field.getName().equals("material")).findFirst().orElseThrow();
        var room=fields.stream().filter(field->field.getName().equals("room")).findFirst().orElseThrow();
        var keep=fields.stream().filter(field->List.of("a","b","c","room","na","nb","nc").contains(field.getName())).toList();
        var distinct=new HashSet<Integer>();
        int count=0;
        long extra=0;
        for(int i=0;i<before.size();i++) {
            var a=before.get(i);var b=after.get(i);
            for(var field:keep) require(java.util.Objects.equals(field.get(a),field.get(b)),"Shell changed "+i+" "+field.getName());
            int id=material.getInt(b);
            if(id==material.getInt(a))continue;
            require(java.util.Set.of(2,3,6,7).contains(room.getInt(b)),"Unaudited Blackpine room "+room.getInt(b)
                +" changed material from "+GlbProps.materialName(material.getInt(a))+" to "+GlbProps.materialName(id));
            count++;
            if(distinct.add(id)) {
                var sampler=GlbProps.staticSampler(id);
                int w=GlbProps.textureWidth(id),h=GlbProps.textureHeight(id);
                require(sampler!=null && sampler.normalMap!=null && sampler.authoredSiteFinish
                    && RuntimeTextureMipPolicy.eligible(id,w,h,false,false)
                    && !RuntimeTextureMipPolicy.eligible(id,w,h,true,false),"Unexpected normal/sampler scope "+id);
                extra+=RuntimeTextureMipPolicy.extraRgbaBytes(w,h);
            }
        }
        require(distinct.size()==8 && count==210,"Incomplete authored material binding");
        System.out.println("PASS "+before.size()+" exact shell geometry faces, "+count+" material-bound faces, "+distinct.size()+
                           " normal-bearing finishes and "+extra+" estimated diffuse mip bytes");
    }

    private static Frame draw(HouseMap map,Survey s,boolean normal) {
        System.setProperty("beckenburg.siteFinishNormals.disabled",Boolean.toString(!normal));
        double y=map.floorY(s.room());
        require(map.traversable(s.x(),y,s.z()),"Unsupported measured camera "+s.name());
        var r=new SceneRenderer();
        r.setRenderSize(680,450);
        r.setPsxPreset(PsxPipeline.Preset.OFF);
        r.x=s.x();r.z=s.z();r.eyeHeight=y+HunterPosture.STANDING_EYE;
        r.yaw=Math.atan2(s.tx()-s.x(),s.tz()-s.z());
        r.pitch=Math.atan2(y+s.ty()-r.eyeHeight,Math.hypot(s.tx()-s.x(),s.tz()-s.z()));
        r.lamp=true;r.setLampHardware(EquipmentTiers.Tier.III,false);r.environmentLight=1.3;
        r.drawNetwork(map,List.of(),-1,0);
        return new Frame(r.image(),r.depths().clone());
    }

    private static int changed(BufferedImage a,BufferedImage b) {
        int count=0;
        for(int y=0;y<a.getHeight();y++) for(int x=0;x<a.getWidth();x++) if(a.getRGB(x,y)!=b.getRGB(x,y)) count++;
        return count;
    }

    private static void write(Frame frame,Path path) throws Exception {
        require(ImageIO.write(frame.image(),"png",path.toFile()),"No PNG writer");
    }

    private static void require(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
}
