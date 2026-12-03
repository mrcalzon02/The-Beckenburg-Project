"""Build a pointed, ribbed nave vault inside St. Brigid's measured pitched roof."""

import argparse
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bmesh
import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_mine_case import Case
from build_prison_sally_gate import export
from build_roster_foundations import material
from compose_room_terrain import split_native
from review_roster_macroterrain import records, sha
from verify_college_services import bvh, match_geometry

REBUILD = ROOT / "development/levels/rebuild"
BASE = REBUILD / "parish-nave-fit-pass"
SHARED = REBUILD / "parish-runtime-review"
NAVE = "parish-nave-fit"
OUTPUT = ROOT / "build/parish-architecture/vault"
STEM = "parish-vault"
OLD_CEILING = "Ceiling cap nave"
OLD_CHANCEL_LINTEL = "Parish nave fit lintel"
ROOF = ("nave-and-choir roof west", "nave-and-choir roof east")
SPAN = 3.96
CENTRE = 22
SPRING = 4.34
CROWN = 8.18
RIB_STATIONS = (12.30, 16.55, 21.12, 25.70)
LEVEL_HEIGHT = 8.36


def section(centre=CENTRE, span=SPAN, spring=SPRING, crown=CROWN, radius=18):
    # Two scaled circular arcs meet at the ridge. Keep the shell within the
    # measured roof slope and leave headroom above its entire web.
    arc_top = math.sqrt(radius ** 2 - (radius - span) ** 2)
    side = []
    for step in range(15):
        offset = span * step / 14
        rise = math.sqrt(max(0, radius ** 2 - (radius - offset) ** 2))
        side.append((centre - span + offset, spring + (crown - spring) * rise / arc_top))
    return side + [(2 * centre - x, y) for x, y in reversed(side[:-1])]


def extrude_profile(name, profile, z0, z1, finish, role):
    count = len(profile)
    vertices = [point(x, y, z) for z in (z0, z1) for x, y in profile]
    faces = [tuple(range(count)), tuple(reversed(range(count, 2 * count)))]
    faces.extend((i, (i + 1) % count, (i + 1) % count + count, i + count) for i in range(count))
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices, [], faces)
    mesh.update()
    bm = bmesh.new()
    bm.from_mesh(mesh)
    bmesh.ops.recalc_face_normals(bm, faces=list(bm.faces))
    assert all(edge.is_manifold for edge in bm.edges) and bm.calc_volume(signed=True) > .001, name
    bm.to_mesh(mesh)
    bm.free()
    mesh.materials.append(finish)
    uv = mesh.uv_layers.new(name="Parish stone metres")
    for face in mesh.polygons:
        for loop in face.loop_indices:
            x, y, z = world(mesh.vertices[mesh.loops[loop].vertex_index].co)
            uv.data[loop].uv = (x, y if abs(face.normal.y) > .99 else z)
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.collection.objects.link(obj)
    obj.update_tag()
    obj["role"] = role
    obj["zone"] = "nave"
    return obj


def ribbon(section, below, above):
    return [(x, y - below) for x, y in section] + [(x, y + above) for x, y in reversed(section)]


def infill(section):
    base = 5.78
    end_height = 5.84
    inside = [point for point in section if point[1] > end_height]
    before, begin = section[section.index(inside[0]) - 1], inside[0]
    left = before[0] + (begin[0] - before[0]) * (end_height - before[1]) / (begin[1] - before[1])
    right = 2 * CENTRE - left
    return [(left, base), (right, base), (right, end_height), *reversed(inside), (left, end_height)]


def fit():
    ceiling = bpy.data.objects[OLD_CEILING]
    assert bounds([ceiling]) == [[18.0, 5.84, 12.0], [26.0, 6.0, 26.0]]
    lintel = bpy.data.objects[OLD_CHANCEL_LINTEL]
    assert bounds([lintel]) == [[20, 2.45, 11.92], [24, 6, 12.08]]
    wall_material = lintel.data.materials[0]
    stone = material("Parish buff limestone vault web", (.36, .33, .275))
    dressing = material("Parish cut limestone ribs and bearings", (.49, .43, .34))
    profile = section()
    roof = bvh([bpy.data.objects[name] for name in ROOF])
    headroom = []
    for x, y in profile:
        for z in (12.40, 14.8, 19, 23, 25.60):
            overhead, _, _, distance = roof.ray_cast(point(x, y + .18, z), point(0, 1, 0), 1.7)
            assert overhead is not None and distance >= .14, (x, y, z, overhead, distance)
            headroom.append(distance)

    bpy.data.objects.remove(ceiling, do_unlink=True)
    bpy.data.objects.remove(lintel, do_unlink=True)
    case = Case()
    structure = [extrude_profile("Parish nave pointed barrel web", ribbon(profile, 0, .18), 12.06, 25.97, stone,
                                 "closed nave vault web")]
    chancel_arch = section(span=2, spring=2.45, crown=4.56, radius=4)
    structure.append(extrude_profile("Parish raised chancel arch wall", chancel_arch + [(24, 6), (20, 6)],
                                     11.92, 12.08, wall_material, "chancel interface above retained doorway"))
    structure.append(extrude_profile("Parish dressed chancel arch stone", ribbon(chancel_arch, 0, .16),
                                     11.87, 12.18, dressing, "dressed chancel arch ring"))
    structure += [extrude_profile(f"Parish nave upper {end} closure", infill(profile), z0, z1, stone,
                                  "closed nave vault end")
                  for end, z0, z1 in (("chancel", 12.03, 12.22), ("choir", 25.82, 26.02))]
    for number, station in enumerate(RIB_STATIONS, 1):
        structure.append(extrude_profile(f"Parish nave transverse rib {number:02d}", ribbon(profile, .16, .045),
                                         station - .105, station + .105, dressing, "vault bearing rib"))
        for label, x0, x1 in (("west", 17.995, 18.255), ("east", 25.745, 26.005)):
            support = case.box(f"{label} engaged shaft {number:02d}", (x0, station - .095, x1, station + .095),
                               0, SPRING - .065, dressing, "stone vault bearing", "nave")
            cap = case.box(f"{label} engaged capital {number:02d}",
                           (x0 - .019, station - .135, x1 + .019, station + .135),
                           SPRING - .27, SPRING + .06, dressing, "stone vault bearing capital", "nave")
            for obj in (support, cap):
                obj.name = "Parish nave " + obj.name.removeprefix("College ")
    structure.extend(case.built)

    candidates = [obj for obj in case.scene.objects if obj.type == 'MESH' and obj not in structure
                  and not any(word in obj.get('role', '').lower() for word in ('floor','terrain','route support'))]
    fittings = []
    for label, x in (("west", 19.35), ("east", 24.65)):
        parts, _ = case.fit("level_blockout_castle_iron_candelabrum", f"{label} chancel candle stand", "chancel", x, 0, 8.25)
        assert not bvh(candidates).overlap(bvh(parts)), (label, [o.name for o in candidates if bvh([o]).overlap(bvh(parts))])
        for obj in parts:
            obj.name = "Parish " + f"{label} chancel candle stand"
            obj["role"] = "supported chancel candle fixture"
        fittings.extend(parts)
        candidates.extend(parts)
    return structure, fittings, min(headroom)


def main(output):
    previous = json.loads((BASE / "construction.json").read_text(encoding="utf-8"))
    identities = dict(row.split("\t") for row in (BASE / "source-hashes.tsv").read_text().splitlines())
    for name, expected in identities.items():
        assert sha((SHARED if name in ("door-schedule.tsv", "electrical-schedule.tsv") else BASE) / name) == expected, name
    source_blend = BASE / f"{NAVE}.blend"
    assert sha(source_blend) == previous["editable_sha256"]
    bpy.ops.wm.open_mainfile(filepath=str(source_blend))
    bpy.context.preferences.filepaths.save_version = 0
    structure, fittings, roof_gap = fit()
    built = structure + fittings

    output.mkdir(parents=True, exist_ok=True)
    blend, model, physics = (output / f"{STEM}.{suffix}" for suffix in ("blend", "glb", "hcs2"))
    with TemporaryDirectory(dir=ROOT / "build", prefix="parish-vault-") as temporary:
        fragment = Path(temporary) / "vault.glb"
        export(fragment, built)
        visual = append(BASE / f"{NAVE}.glb", fragment, model,
                        remove_mesh_names=(OLD_CEILING, OLD_CHANCEL_LINTEL), reuse_embedded_images=True)
    source = BASE / f"{NAVE}.hcs2"
    before = split_native(source)
    removed = {OLD_CEILING, OLD_CHANCEL_LINTEL}
    unchanged = [part for part in before if part[0].split(":", 1)[-1] not in removed]
    assert len(unchanged) == len(before) - len(removed)
    added = native_write(source, physics, removed, built, open_components={obj.name for obj in fittings})
    assert split_native(physics)[:len(unchanged)] == unchanged
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    structure_names = [obj.name for obj in structure]
    candle_names = [obj.name for obj in fittings]
    reimport = import_scene(model)
    for name, faces in added:
        assert match_geometry([face for face, _ in faces], [face for face, _ in records(reimport[name])]), name

    runtime = output / "runtime-input.tsv"
    rows = (BASE / runtime.name).read_text(encoding="utf-8").splitlines()
    index = next(i for i, row in enumerate(rows) if row.startswith("ROOM\tnave\t"))
    room = rows[index].split("\t")
    assert room[8] == "6"
    room[8] = str(LEVEL_HEIGHT)
    rows[index] = "\t".join(room)
    runtime.write_text("\n".join(rows) + "\n", encoding="utf-8", newline="\n")
    fitted = {path.name: sha(path) for path in (model, physics, runtime)}
    fitted.update({name: identities[name] for name in ("door-schedule.tsv", "electrical-schedule.tsv")})
    (output / "source-hashes.tsv").write_text("".join(f"{name}\t{digest}\n" for name, digest in fitted.items()),
                                               encoding="utf-8", newline="\n")
    receipt = dict(source=identities, fitted=fitted, editable_sha256=sha(blend), replaced=sorted(removed), original_glb=visual,
                   retained_physics=len(unchanged), new_parts=len(added), profile=section(), rib_stations=RIB_STATIONS,
                   minimum_measured_roof_gap_m=round(roof_gap, 5), structural=structure_names,
                   candle_stands=candle_names)
    (output / "construction.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"PASS pointed vault, four rib bearings, two chancel candle stands, {len(unchanged)} retained native records")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=OUTPUT)
    main(parser.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []).output)
