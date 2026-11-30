package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import javax.imageio.ImageIO;
import org.beckenburg.LevelDefinition.Dock;
import org.beckenburg.LevelDefinition.Portal;
import org.beckenburg.LevelDefinition.Socket;

/** Exercises the measured Blackthorn fits with native movement, sight and interaction. */
final class BlackthornDoorReview {
    private static final HouseMap.Site SITE = HouseMap.Site.MANSION;
    private static final int FOYER = 1606;

    public static void main(String[] args) throws Exception {
        var output = Path.of(args[5]);
        var spaces = new ArrayList<NativeInvestigationScene.Space>();
        for (String line : Files.readAllLines(output.resolve("spaces.tsv"))) {
            var row = line.split("\t");
            spaces.add(new NativeInvestigationScene.Space(row[0], integer(row, 1), number(row, 2), number(row, 3),
                number(row, 4), number(row, 5), number(row, 6), number(row, 7), Boolean.parseBoolean(row[8]),
                Boolean.parseBoolean(row[9])));
        }
        var stairs = new HashSet<>(Files.readAllLines(output.resolve("steps.tsv")));
        var sockets = new ArrayList<Socket>();
        for (String line : Files.readAllLines(output.resolve("rituals.tsv"))) {
            var row = line.split("\t");
            sockets.add(new Socket("blackthorn-" + row[0], "ritual", integer(row, 1), number(row, 2),
                number(row, 3), number(row, 4), 0, row[0]));
        }
        var pose = Files.readString(output.resolve("staging.tsv")).strip().split("\t");
        var dock = new Dock(number(pose, 0), number(pose, 1), number(pose, 2), number(pose, 3));
        var doors = new ArrayList<NativeInvestigationDoor.Spec>();
        for (String line : Files.readAllLines(Path.of(args[4]))) {
            var row = line.split("\t");
            var portal = new Portal(integer(row, 0), integer(row, 4), integer(row, 5), number(row, 6), number(row, 7),
                number(row, 8), number(row, 9), row[10].equals("z"), "door", 1);
            doors.add(new NativeInvestigationDoor.Spec(row[1], row[2], row[3], portal, number(row, 11), number(row, 12),
                number(row, 13), integer(row, 14), integer(row, 15), integer(row, 16), row[17]));
        }

        try (var model = Files.newInputStream(Path.of(args[0])); var collision = Files.newInputStream(Path.of(args[2]))) {
            var scene = NativeInvestigationScene.read(model, args[1], collision, args[3], stairs, spaces, doors);
            var reference = LevelPlans.buildSource(SITE);
            var portals = doors.stream().map(NativeInvestigationDoor.Spec::portal).toList();
            var geometry = new LevelDefinition(reference.id(), scene.revision(), reference.title(), reference.rooms(),
                portals, List.of(), List.of(), List.of(), sockets, List.of(), dock, reference.ambience(),
                reference.water(), reference.sounds());
            var map = new HouseMap(SITE, geometry, null, scene);
            var rows = new ArrayList<>(List.of("id\tframe\tspace_a\tspace_b\tsweep\tclosed\topen"));
            for (var spec : doors) {
                if (!NativeSchoolInteriorReview.sweep(scene.physics(), spec))
                    throw new AssertionError("Leaf swept geometry or unsupported floor at " + spec.frameId());
                NativeSchoolInteriorReview.audit(map, spec, false);
                int id = spec.portal().id();
                map.toggleDoor(id, System.nanoTime() - 2_000_000_000L);
                NativeSchoolInteriorReview.audit(map, spec, true);
                map.toggleDoor(id, System.nanoTime() - 2_000_000_000L);
                rows.add(id + "\t" + spec.frameId() + "\t" + spec.roomA() + "\t" + spec.roomB()
                    + "\tPASS\tPASS\tPASS");
            }
            Files.writeString(output.resolve("verified-doors.tsv"), String.join("\n", rows) + "\n");

            var closed = new SceneRenderer();
            capture(map, closed, output.resolve("blackthorn-foyer-closed.png"));
            map.toggleDoor(FOYER, System.nanoTime() - 2_000_000_000L);
            var open = new SceneRenderer();
            capture(map, open, output.resolve("blackthorn-foyer-open.png"));
            if (Arrays.equals(closed.pixels(), open.pixels())) throw new AssertionError("Foyer door is visually static");
            System.out.println("Blackthorn native sweep, threshold states and render fit passed for " + doors.size() + " frames");
        }
    }

    private static void capture(HouseMap map, SceneRenderer renderer, Path output) throws Exception {
        renderer.setRenderSize(640, 400);
        renderer.x = 22;
        renderer.z = 53;
        renderer.eyeHeight = HunterPosture.STANDING_EYE;
        renderer.yaw = Math.PI;
        renderer.pitch = -.04;
        renderer.setLampHardware(EquipmentTiers.Tier.III, false);
        if (!map.traversable(renderer.x, 0, renderer.z)) throw new AssertionError("Unsupported foyer camera");
        renderer.drawNetwork(map, List.of(), -1, 0);
        if (!ImageIO.write(renderer.image(), "png", output.toFile())) throw new AssertionError("Cannot encode " + output);
    }

    private static int integer(String[] row, int index) { return Integer.parseInt(row[index]); }
    private static double number(String[] row, int index) { return Double.parseDouble(row[index]); }
}
