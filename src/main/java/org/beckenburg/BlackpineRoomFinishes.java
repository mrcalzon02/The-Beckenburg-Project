package org.beckenburg;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The signed render-only finish of four rooms in the furnished camp. */
final class BlackpineRoomFinishes {
    static final String REVIEW_PROPERTY="beckenburg.review.blackpineSiteFinishes";
    static final String RESOURCE_DIRECTORY="/org/beckenburg/sites/wld-01/site-finishes/";
    static final String MODEL="blackpine-room-finishes.glb";
    private static final String REVISION="blackpine-room-finishes-v1-";
    private static final String MATERIAL="Beckenburg site finish / Blackpine / ";
    private static final Map<Integer,Finish> ROOMS=Map.of(
        2,new Finish(14,36,22,46,"scrubbed fir mess planks","smoke-marked ochre lining"),
        3,new Finish(14,30,22,36,"red kiln tiles","scoured sage washboards"),
        6,new Finish(24,8,30,16,"waxed cabin boards","aged limewashed cabin lining"),
        7,new Finish(34,4,40,12,"grey saw-cut service boards","resin-dark log cabin lining"));

    private record Finish(double x0,double z0,double x1,double z1,String floor,String wall) {
        boolean fits(LevelDefinition.Room room) {
            return room.x0()==x0 && room.z0()==z0 && room.x1()==x1 && room.z1()==z1 && room.height()==3;
        }
    }

    private record Library(String sha256,Map<String,Integer> materialIds,Set<Integer> walls) {}

    private static final class Loaded {
        static final Library LIBRARY=load();
    }

    private BlackpineRoomFinishes() {}

    static LevelDefinition apply(LevelDefinition furnished) {
        for(var entry:ROOMS.entrySet()) {
            if(!entry.getValue().fits(furnished.room(entry.getKey())))
                throw new IllegalArgumentException("Blackpine finish room dimensions changed: "+entry.getKey());
        }
        var source=Loaded.LIBRARY;
        return new LevelDefinition(furnished.id(),REVISION+source.sha256(),furnished.title(),furnished.rooms(),
            furnished.portals(),furnished.stairs(),furnished.voids(),furnished.props(),furnished.sockets(),
            furnished.colliders(),furnished.dock(),furnished.ambience(),furnished.water(),furnished.sounds());
    }

    private static boolean usesPalette(LevelDefinition level) {
        return level.id().equals("blackpine") && level.revision().startsWith(REVISION);
    }

    static String terrainRevision(LevelDefinition level) {
        String revision=level.revision();
        // LevelDefinition appends the same geometry/body fingerprint to both render revisions.
        return usesPalette(level)?BlackpineCampFurnishings.REVISION+revision.substring(revision.lastIndexOf('-')):revision;
    }

    private static Finish finish(LevelDefinition level,LevelDefinition.Room room) {
        return usesPalette(level)?ROOMS.get(room.id()):null;
    }

    static int floor(LevelDefinition level,LevelDefinition.Room room) {
        var finish=finish(level,room);
        return finish==null?-1:Loaded.LIBRARY.materialIds().get(finish.floor());
    }

    static int wall(LevelDefinition level,LevelDefinition.Room room) {
        var finish=finish(level,room);
        return finish==null?LevelMaterials.wall(room):Loaded.LIBRARY.materialIds().get(finish.wall());
    }

    static boolean isWall(int material) {
        return material>=GlbProps.TEXTURE_BASE && Loaded.LIBRARY.walls().contains(material);
    }

    /** One wall atlas runs clockwise around the measured room perimeter. */
    static double wallU(LevelDefinition.Room room,boolean alongX,double plane,double measure) {
        double w=room.x1()-room.x0(),d=room.z1()-room.z0();
        double midpoint=alongX?(room.z0()+room.z1())*.5:(room.x0()+room.x1())*.5;
        double u=alongX?(plane<midpoint?measure-room.x0():w+d+room.x1()-measure)
            :(plane>midpoint?w+measure-room.z0():2*w+d+room.z1()-measure);
        return u/(2*(w+d));
    }

    private static Library load() {
        try {
            String manifest=new String(resource("source-hashes.tsv",256),StandardCharsets.UTF_8).strip();
            String[] columns=manifest.split("\\t",-1);
            if(columns.length!=2 || !columns[0].equals(MODEL) || !columns[1].matches("[a-f0-9]{64}"))
                throw new IOException("Invalid Blackpine finish manifest");
            byte[] bytes=resource(MODEL,8_000_000);
            String digest=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            if(!columns[1].equals(digest)) throw new IOException("Blackpine finish checksum mismatch");
            var finishIds=new HashMap<String,Integer>();
            for(var triangle:GlbProps.decodeLevel(bytes).triangles()) {
                int id=triangle.material();
                String name=GlbProps.materialName(id);
                if(!name.startsWith(MATERIAL) || finishIds.putIfAbsent(name.substring(MATERIAL.length()),id)!=null)
                    throw new IOException("Unexpected Blackpine finish material "+name);
            }
            var names=ROOMS.values().stream().flatMap(finish->java.util.stream.Stream.of(finish.floor(),finish.wall()))
                .collect(Collectors.toUnmodifiableSet());
            if(!finishIds.keySet().equals(names)) throw new IOException("Incomplete signed Blackpine room finish materials");
            var walls=ROOMS.values().stream().map(finish->finishIds.get(finish.wall())).collect(Collectors.toUnmodifiableSet());
            return new Library(digest,Map.copyOf(finishIds),walls);
        } catch(IOException ex) {
            throw new UncheckedIOException(ex);
        } catch(NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }
    }

    private static byte[] resource(String name,int budget) throws IOException {
        try(var input=BlackpineRoomFinishes.class.getResourceAsStream(RESOURCE_DIRECTORY+name)) {
            if(input==null) throw new IOException("Missing Blackpine finish resource "+name);
            byte[] bytes=input.readNBytes(budget+1);
            if(bytes.length>budget) throw new IOException("Oversized Blackpine finish resource "+name);
            return bytes;
        }
    }
}
