"""Fit two six-place dining groups without changing the furnished servants wing."""

import json
from math import hypot, pi
from pathlib import Path
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append
from build_blackthorn_servants_furnishings import (DOORS, OUTPUT as SERVANTS, RUNTIME, SOURCE,
                                                   STEM as SERVANTS_STEM, digest, path_id, route_samples, write_json)
from build_circulation_construction import native_write
from build_college_electrical import point, world
from build_college_grounds import import_scene
from build_mine_case import Case
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_college_services import bvh, match_geometry

OUTPUT = SERVANTS.parent / "blackthorn-dining-furnishing-pass"
STEM = "blackthorn-servants-and-dining"
TABLE_CENTRES = (30.8, 37.22)
TABLE_Z = 34.4
MEASURED_DOORS = {"L10": "x", "L12": "z", "L13": "x", "L15": "z"}


def floor_pieces():
    for table, x in enumerate(TABLE_CENTRES, 1):
        yield f"table {table}", "dinner_table_1", x, TABLE_Z, 0, None
        for side, yaw, z_offset in (("north", 0, -1.), ("south", pi, 1.)):
            for seat, offset in enumerate((-.44, .44), 1):
                yield f"table {table} {side} seat {seat}", "chair_mp_5", x + offset, TABLE_Z + z_offset, yaw, table
        yield f"table {table} west seat", "chair_mp_5", x - 1.23, TABLE_Z, pi / 2, table
        yield f"table {table} east seat", "chair_mp_5", x + 1.23, TABLE_Z, -pi / 2, table
    yield "serving sideboard", "level_lived_sideboard_worn", 28.45, 36.15, pi / 2, None


def seat_approach(seat, x, z):
    if "north" in seat:
        return [(34., 34.40), (34., 32.63), (x, 32.63)]
    if "south" in seat:
        return [(34., 37.), (34., 36.25), (x, 36.25)]
    if seat == "table 1 west seat":
        return [(34., 37.), (29.04, 38.0), (29.04, z), (28.95, z)]
    if seat == "table 2 east seat":
        return [(34., 37.), (39.17, 37.), (39.17, z)]
    return [(34., 34.40), (x + (.72 if x < 34 else -.72), z)]


def fit(case, layout):
    obstacles = [o for o in case.scene.objects if o.type == "MESH" and o.visible_get()
                 and not o.name.startswith("Floor ") and "terrain" not in o.name.lower()]
    room, = (zone for zone in layout["zones"] if zone["id"] == "dining")
    doors = [link for link in layout["links"] if link["id"] in MEASURED_DOORS]
    if room["bounds"] != [28, 32, 40, 42] or room["y"] != 0 or len(doors) != 4:
        raise ValueError("Blackthorn dining slab or its measured doors changed")
    paths = {link["id"]: [(p[0], p[2]) for p in link["points"]] for link in doors}
    samples = list(route_samples(paths))
    placed, approaches = [], {}
    for name, asset, x, z, yaw, table in floor_pieces():
        parts, receipt = case.fit(asset, name, "dining", x, 0, z, yaw=yaw)
        tree = bvh(parts)
        if bvh(obstacles).overlap(tree):
            raise ValueError(f"{name} intersects {[obj.name for obj in obstacles if bvh([obj]).overlap(tree)]}")
        lower, upper = receipt["bounds"]
        clearance, route = min((hypot(max(lower[0] - x, 0, x - upper[0]), max(lower[2] - z, 0, z - upper[2])), key)
                               for key, x, z in samples)
        if clearance < 1.30:
            raise ValueError(f"{name} narrows {route} to {clearance:.3f} m from the travel centre")
        for part in parts:
            part.name = "Blackthorn dining " + part.name.removeprefix("Mine case ")
            part["role"] = "slab-supported formal dining furniture"
        placed.append(dict(name=name, at=[x, 0, z], parts=[obj.name for obj in parts], table=table,
                           nearest_route=route, nearest_route_centre_m=round(clearance, 6), **receipt))
        if table is not None:
            approaches[name] = [[px, 0, pz] for px, pz in seat_approach(name, x, z)]
        obstacles.extend(parts)
    return placed, doors, approaches


def working_faces(exported, placed):
    chairs = []
    for item in placed:
        if item["table"] is None:
            continue
        name, = item["parts"]
        mesh = exported[name]
        x, _, z = item["at"]
        dx, dz = TABLE_CENTRES[item["table"] - 1] - x, TABLE_Z - z
        length = hypot(dx, dz)
        # The intended seating face is cardinal for paired side seats. The
        # occupant's sightline to table centre can have a small lateral offset.
        front = (0, 1 if dz > 0 else -1) if abs(dz) > abs(dx) else (1 if dx > 0 else -1, 0)
        vertices = [world(mesh.matrix_world @ vertex.co) for vertex in mesh.data.vertices]
        back = [(u - x) * front[0] + (w - z) * front[1] for u, v, w in vertices if v > .74]
        seat = [(u - x) * front[0] + (w - z) * front[1] for u, v, w in vertices if .36 < v < .56]
        if not back or max(back) >= -.12 or not seat or max(seat) <= .19:
            raise ValueError(f"The actual chair shell faces away from its table: {name}")
        chairs.append(dict(name=item["name"], mesh=name, front_world_xz=front, target_table=item["table"],
                           max_back_projection_m=round(max(back), 6), leading_seat_projection_m=round(max(seat), 6),
                           metres_to_table_centre=round(length, 6)))
    sideboard = next(item for item in placed if item["name"] == "serving sideboard")
    model = exported[sideboard["parts"][0]]
    tree = bvh([model])
    draws = []
    for z in (35.68, 36.15, 36.62):
        hit, normal, face, distance = tree.ray_cast(point(29.45, .59, z), point(-1, 0, 0), 1.2)
        if hit is None or normal.x < .35 or "brass" not in model.data.materials[model.data.polygons[face].material_index].name.lower():
            raise ValueError("The serving sideboard drawer pulls do not face the west work aisle")
        draws.append(dict(stance=[29.45, 0, z], first_hit=world(hit), range_m=round(distance, 6)))
    return chairs, draws


def build():
    prior_receipt = json.loads((SERVANTS / "placements.json").read_bytes())
    original = {ext: SERVANTS / f"{SERVANTS_STEM}.{ext}" for ext in ("blend", "glb", "hcs2")}
    layout_path = SOURCE / "authored-layout.json"
    for path in original.values():
        if digest(path) != prior_receipt["output_sha256"][path_id(path)]:
            raise ValueError(f"Blackthorn servants source differs from its fit receipt: {path.name}")
    if digest(layout_path) != prior_receipt["baseline"][path_id(layout_path)]:
        raise ValueError("Blackthorn original layout changed after the servants fit")
    layout = json.loads(layout_path.read_bytes())
    bpy.ops.wm.open_mainfile(filepath=str(original["blend"]))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    installed, doors, approaches = fit(case, layout)

    OUTPUT.mkdir(parents=True, exist_ok=True)
    targets = {ext: OUTPUT / f"{STEM}.{ext}" for ext in original}
    fragment = OUTPUT / "_dining-only.glb"
    export(fragment, case.built)
    append(original["glb"], fragment, targets["glb"], reuse_embedded_images=True)
    fragment.unlink()
    added = native_write(original["hcs2"], targets["hcs2"], set(), case.built,
                         open_components={obj.name for obj in case.built})
    before, after = split_native(original["hcs2"]), split_native(targets["hcs2"])
    if after[:len(before)] != before or len(after) - len(before) != len(added):
        raise ValueError("Dining placement altered an existing native record")
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(targets["blend"]), compress=True)
    exported = import_scene(targets["glb"])
    for name, tris in added:
        if not match_geometry([tri for tri, _ in tris], [tri for tri, _ in records(exported[name])]):
            raise ValueError(f"Dining render and collision meshes disagree at {name}")
    chairs, drawers = working_faces(exported, installed)
    manifest = OUTPUT / "source-hashes.tsv"
    live = (targets["glb"], targets["hcs2"], RUNTIME / "runtime-input.tsv", DOORS / "door-schedule.tsv",
            RUNTIME / "electrical-schedule.tsv")
    manifest.write_text("".join(f"{path.name}\t{digest(path)}\n" for path in live), encoding="utf-8", newline="\n")
    write_json(OUTPUT / "placements.json", dict(
        status="Two six-place formal dining groups fitted to the existing servants scene",
        baseline={path_id(path): digest(path) for path in (*original.values(), layout_path)},
        output_sha256={path_id(path): digest(path) for path in (*targets.values(), manifest)},
        retained_records=len(before), added_render_collision_meshes=len(added), placements=installed,
        door_lanes=[dict(id=link["id"], a=link["a"], b=link["b"], axis=MEASURED_DOORS[link["id"]],
                         points=link["points"], threshold=link["threshold"]) for link in doors],
        chair_fronts=chairs, chair_approaches=approaches, sideboard_drawers=drawers))
    print(f"PASS {len(installed)} installed meshes, {len(before)} unchanged records, {len(chairs)} actual fronts toward their table")


if __name__ == "__main__":
    build()
