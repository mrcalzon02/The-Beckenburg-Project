package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Named selection controls through the ordinary Blackwater map and network constructors. */
public final class BlackwaterShiftRegisterSelectorReview {
    private static final HouseMap.Site SITE = HouseMap.Site.BLACKWATER;
    private static final String[] PROPERTIES = {
        "beckenburg.review.blackwaterFurnishings",
        "beckenburg.review.blackwaterSiteFinishes",
        "beckenburg.review.blackwaterPropPolish",
        "beckenburg.review.blackwaterShiftRegister"
    };
    private static final String[] NAMES = {"default","furnishings","palette","prop-polish","shift-register"};
    private static final String REGISTER = "04e223f196a426d3c685b2d938e8671f6bcb95ece878da57a5e1ffcc53425495-7181a6037fb6edf6";
    private static final String REGISTER_COLLISION = "a178f13a735849473d57a5d2963bc3fabdbe07ce1c13607d7569e591129913b4";

    public static void main(String[] args) throws Exception {
        require(args.length==2 && List.of("baseline","packaged").contains(args[0]),
            "BlackwaterShiftRegisterSelectorReview <baseline|packaged> <report.tsv>");
        boolean packaged=args[0].equals("packaged");
        for (String property:PROPERTIES) System.clearProperty(property);
        var rows=new ArrayList<String>();
        rows.add("stage\trevision\tcollision_sha256\tdoors\tnetwork");
        var loaded=new ArrayList<HouseMap>();
        loaded.add(survey(rows, NAMES[0]));
        for (int i=0;i<(packaged ? PROPERTIES.length : PROPERTIES.length-1);i++) {
            System.setProperty(PROPERTIES[i],"true");
            loaded.add(survey(rows,NAMES[i+1]));
        }
        if (packaged) {
            var previous=loaded.get(3);
            var current=loaded.get(4);
            var next=current.level();
            var last=previous.level();
            require(next.revision().equals(REGISTER) && current.nativeInvestigation().physics().sha256().equals(REGISTER_COLLISION),
                "The shift register loaded different signed geometry");
            require(next.rooms().equals(last.rooms()) && next.portals().equals(last.portals())
                 && next.sockets().equals(last.sockets()) && next.water().equals(last.water())
                 && next.dock().equals(last.dock()) && next.guards().equals(last.guards()),
                "A parent room, portal, socket, wall, water or dock schedule changed");
            require(current.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()
                    .equals(previous.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList()),
                "A parent door changed");
            String prefix="/org/beckenburg/sites/wld-09/shift-register/";
            for (String name:List.of("blackwater-shift-register.glb","blackwater-shift-register.hcs2","source-hashes.tsv")) {
                var url=BlackwaterNativeLevel.class.getResource(prefix+name);
                require(url!=null && url.getProtocol().equals("jar"),"Not supplied by ordinary archive lookup: "+name);
            }
            for (var ancestor:loaded.subList(0,loaded.size()-1)) {
                try {
                    HouseMap.forNetworkRevision(SITE,ancestor.level().revision());
                    throw new AssertionError("Ancestor revision handshake accepted for the selected descendant");
                } catch (IllegalArgumentException expected) {
                    require("incompatible level revision".equals(expected.getMessage()),"Wrong rejected-network result");
                }
            }
            for (int i=PROPERTIES.length-1;i>=0;i--) {
                System.clearProperty(PROPERTIES[i]);
                var want=loaded.get(i).level().revision();
                require(HouseMap.forNetworkRevision(SITE,want).level().revision().equals(want),
                     "Clearing a named selector failed to restore "+NAMES[i]);
            }
        }
        Files.write(Path.of(args[1]),rows);
    }

    private static HouseMap survey(List<String> rows,String name) {
        var map=new HouseMap(SITE);
        var scene=map.nativeInvestigation();
        var rev=map.level().revision();
        var replica=HouseMap.forNetworkRevision(SITE,rev);
        require(map.valid() && RitualSites.valid(map) && scene!=null && scene.doors().size()==14
                && replica.level().equals(map.level()) && replica.nativeInvestigation()==scene,
            "Ordinary or network selector failed for "+name);
        rows.add(name+"\t"+rev+"\t"+scene.physics().sha256()+"\t"+scene.doors().size()+"\tPASS");
        System.out.println("PASS "+name+" "+rev);
        return map;
    }

    private static void require(boolean check,String message) {
        if(!check)throw new AssertionError(message);
    }
}
