"""Replace the misoriented drawing-room rough on the cumulative Blackthorn scene."""

import json
from math import hypot, pi
from pathlib import Path
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append, read as read_glb
from build_blackthorn_dining_furnishings import OUTPUT as DINING, STEM as DINING_STEM
from build_blackthorn_servants_furnishings import DOORS, RUNTIME, SOURCE, digest, path_id, route_samples, write_json
from build_circulation_construction import native_write
from build_college_electrical import point, world
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_college_services import bvh, match_geometry

OUTPUT = DINING.parent / "blackthorn-drawing-furnishing-pass"
STEM = "blackthorn-servants-dining-and-drawing"
ROUGH = "level_blockout_mortuary_viewing_seat.001"
ROUGH_ID = "MANSION:drawing:1:0"
DRAWING_DOORS = {"L07": "x", "L09": "z"}
CENTER = (10.95, 43.10)
FURNITURE = (
    ("reception table", "coffee_table_1", *CENTER, 0),
    ("north visitor chair", "armchair_1", 10.95, 41.42, 0),
    ("south visitor chair", "armchair_1", 10.95, 44.80, pi),
    ("west visitor chair", "armchair_1", 8.95, 43.10, pi / 2),
)
TABLE_ITEMS = (
    ("cup for north chair", 10.61, 43.03, .70),
    ("cup for south chair", 11.24, 43.17, -.77),
)
APPROACHES = {
    "north visitor chair": ((14., 43.), (12.18, 42.34), (10.95, 42.34)),
    "south visitor chair": ((14., 43.), (12.18, 43.87), (10.95, 43.87)),
    "west visitor chair": ((14., 43.), (12.18, 42.34), (9.80, 42.34), (9.80, 43.10)),
}
REACH = {
    "north visitor chair": (10.95, 42.89),
    "south visitor chair": (10.95, 43.31),
    "west visitor chair": (10.27, 43.10),
}


def prior_orientation(model):
    by_part = {"seat_shell": [], "pedestal": []}
    for face in model.data.polygons:
        name = model.data.materials[face.material_index].name.lower()
        target = "seat_shell" if "wood" in name else "pedestal" if "stone" in name else None
        if target:
            by_part[target].extend(world(model.matrix_world @ model.data.vertices[i].co) for i in face.vertices)
    backs = [z for _, y, z in by_part["seat_shell"] if y > 1.28]
    seat = [z for _, y, z in by_part["seat_shell"] if .36 <= y <= .55]
    pedestal = [z for _, _, z in by_part["pedestal"]]
    if not backs or not seat or not pedestal or not max(pedestal) < min(backs) < max(backs) < max(seat):
        raise ValueError("The original joined reception rough no longer reproduces its facing defect")
    return dict(old_node=ROUGH, placement_id=ROUGH_ID, chair_front_world_xz=[0, 1],
                actual_backrest_z_m=[min(backs), max(backs)], actual_seat_nose_z_m=max(seat),
                actual_pedestal_z_m=[min(pedestal), max(pedestal)])


def fit(case, layout):
    doors = [link for link in layout["links"] if link["id"] in DRAWING_DOORS]
    room, = (zone for zone in layout["zones"] if zone["id"] == "drawing")
    if room["bounds"] != [8, 36, 20, 50] or room["y"] != 0 or len(doors) != 2:
        raise ValueError("Drawing room slab or openings changed from their measured source")
    routes = {link["id"]: [(p[0], p[2]) for p in link["points"]] for link in doors}
    samples = list(route_samples(routes))
    obstacles = [o for o in case.scene.objects if o.type == "MESH" and o.visible_get()
                 and not o.name.startswith("Floor ") and "terrain" not in o.name.lower()]
    fitted = []

    def install(name, asset, x, y, z, yaw, support=None):
        parts, receipt = case.fit(asset, name, "drawing", x, y, z, yaw=yaw, support=support)
        solid = bvh(parts)
        other = [obj for obj in obstacles if support is None or obj not in support]
        if bvh(other).overlap(solid):
            raise ValueError(f"{name} intersects {[o.name for o in other if bvh([o]).overlap(solid)]}")
        lo, hi = receipt["bounds"]
        if not (8.12 < lo[0] < hi[0] < 19.88 and 36.12 < lo[2] < hi[2] < 49.88):
            raise ValueError(f"{name} does not sit on the drawing room slab")
        gap, route = min((hypot(max(lo[0] - x, 0, x - hi[0]), max(lo[2] - z, 0, z - hi[2])), key)
                         for key, x, z in samples)
        if gap < 1.6:
            raise ValueError(f"{name} narrows retained circulation {route} to {gap:.3f} m from the travel centre")
        for part in parts:
            part.name = "Blackthorn drawing " + part.name.removeprefix("Mine case ")
            part["role"] = "supported drawing-room reception furniture"
        fitted.append(dict(name=name, at=[x, y, z], parts=[obj.name for obj in parts], closest_route=route,
                           closest_route_centre_m=round(gap, 6), **receipt))
        obstacles.extend(parts)
        return parts

    for name, asset, x, z, yaw in FURNITURE:
        parts = install(name, asset, x, 0, z, yaw)
        if name == "reception table":
            table = parts
    top = bvh(table)
    for name, x, z, yaw in TABLE_ITEMS:
        contact, normal, _, _ = top.ray_cast(point(x, 1.1, z), DOWN, .7)
        if contact is None or normal.z < .99:
            raise ValueError(f"No actual tabletop under {name}")
        install(name, "level_loose_mug_worn", x, contact.z + .0006, z, yaw, table)
    return fitted, doors


def measure_use(exported, placed):
    by_name = {item["name"]: item for item in placed}
    table = bvh([exported[by_name["reception table"]["parts"][0]]])
    look = []
    for name, path in APPROACHES.items():
        x, _, z = by_name[name]["at"]
        mesh, = by_name[name]["parts"]
        chair = exported[mesh]
        fx, fz = CENTER[0] - x, CENTER[1] - z
        scale = hypot(fx, fz)
        fx, fz = fx / scale, fz / scale
        all_vertices = [world(chair.matrix_world @ v.co) for v in chair.data.vertices]
        backs = [(u - x) * fx + (w - z) * fz for u, y, w in all_vertices if y > .94]
        front = [(u - x) * fx + (w - z) * fz for u, y, w in all_vertices if .36 <= y <= .56]
        if not backs or max(backs) > -.22 or not front or max(front) < .32:
            raise ValueError(f"Actual shell of {name} does not face the shared table")
        end, target = path[-1], REACH[name]
        top, normal, _, _ = table.ray_cast(point(target[0], 1.6, target[1]), DOWN, 1.2)
        reach = hypot(end[0] - target[0], end[1] - target[1])
        if top is None or normal.z < .99 or not .36 <= reach <= .64:
            raise ValueError(f"{name} cannot reach the supported shared table")
        look.append(dict(chair=name, mesh=mesh, world_front_xz=[fx, fz],
                         measured_back_projection_m=round(max(backs), 6), measured_front_projection_m=round(max(front), 6),
                         working_path=[[px, 0, pz] for px, pz in path], supported_reach_target=world(top),
                         horizontal_reach_m=round(reach, 6)))
    return look


def build():
    carry = json.loads((DINING / "placements.json").read_bytes())
    baseline = {ext: DINING / f"{DINING_STEM}.{ext}" for ext in ("blend", "glb", "hcs2")}
    layout_path = SOURCE / "authored-layout.json"
    for path in baseline.values():
        if digest(path) != carry["output_sha256"][path_id(path)]:
            raise ValueError(f"The exact cumulative dining source changed: {path.name}")
    if digest(layout_path) != carry["baseline"][path_id(layout_path)]:
        raise ValueError("Measured room source changed")
    layout = json.loads(layout_path.read_bytes())
    glb, _ = read_glb(baseline["glb"])
    controls = [row for row in glb["nodes"] if row.get("name") == ROUGH and row.get("extras", {}).get("placement_id") == ROUGH_ID]
    if len(controls) != 1:
        raise ValueError("Drawing correction requires the named original active rough")
    before = split_native(baseline["hcs2"])
    excluded = [name for name, *_ in before if name.split(":", 1)[-1] == ROUGH]
    if len(excluded) != 1:
        raise ValueError("Drawing correction requires one old native collision record")
    bpy.ops.wm.open_mainfile(filepath=str(baseline["blend"]))
    bpy.context.preferences.filepaths.save_version = 0
    old = bpy.context.scene.objects[ROUGH]
    orientation = prior_orientation(old)
    bpy.data.objects.remove(old, do_unlink=True)
    case = Case()
    placed, doors = fit(case, layout)

    OUTPUT.mkdir(parents=True, exist_ok=True)
    targets = {ext: OUTPUT / f"{STEM}.{ext}" for ext in baseline}
    fragment = OUTPUT / "_drawing-only.glb"
    export(fragment, case.built)
    append(baseline["glb"], fragment, targets["glb"], remove_mesh_names={ROUGH}, reuse_embedded_images=True)
    fragment.unlink()
    added = native_write(baseline["hcs2"], targets["hcs2"], {ROUGH}, case.built,
                         open_components={obj.name for obj in case.built})
    after = split_native(targets["hcs2"])
    retained = [part for part in before if part[0] not in excluded]
    if after[:len(retained)] != retained or len(after) - len(retained) != len(added):
        raise ValueError("Drawing fit altered unrelated native geometry")
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(targets["blend"]), compress=True)
    exported = import_scene(targets["glb"])
    if ROUGH in exported:
        raise ValueError("The former wrong-facing rough is still a rendered mesh")
    for name, tris in added:
        if not match_geometry([tri for tri, _ in tris], [tri for tri, _ in records(exported[name])]):
            raise ValueError(f"Drawing render/collision mismatch at {name}")
    tested_use = measure_use(exported, placed)
    manifest = OUTPUT / "source-hashes.tsv"
    package = (targets["glb"], targets["hcs2"], RUNTIME / "runtime-input.tsv", DOORS / "door-schedule.tsv",
               RUNTIME / "electrical-schedule.tsv")
    manifest.write_text("".join(f"{path.name}\t{digest(path)}\n" for path in package), encoding="utf-8", newline="\n")
    write_json(OUTPUT / "placements.json", dict(
        status="Three table-facing visitor chairs replace the backwards memorial seat rough",
        baseline={path_id(path): digest(path) for path in (*baseline.values(), layout_path)},
        output_sha256={path_id(path): digest(path) for path in (*targets.values(), manifest)},
        retained_records=len(retained), removed_record=excluded[0], removed_rough_orientation=orientation,
        added_render_collision_meshes=len(added), placements=placed, working_faces=tested_use,
        door_lanes=[dict(id=line["id"], a=line["a"], b=line["b"], axis=DRAWING_DOORS[line["id"]],
                         points=line["points"], threshold=line["threshold"]) for line in doors]))
    print(f"PASS one wrong-facing rough replaced, {len(retained)} unchanged records, {len(added)} matched meshes")


if __name__ == "__main__":
    build()
