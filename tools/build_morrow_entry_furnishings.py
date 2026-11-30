"""Fit functional keeper entrance and sitting-room furnishings on the native scene."""
import json
import math
from pathlib import Path
from statistics import median
import sys

import bmesh
import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import world
from build_college_grounds import import_scene
from build_deliberate_entrances import write
from build_mine_case import Case
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from prepare_cemetery_doors import write_tsv
from review_roster_macroterrain import records, sha
from verify_college_services import bvh, match_geometry

BASE = ROOT / "development/levels/rebuild/morrow-point"
OUTPUT = ROOT / "development/levels/rebuild/morrow-entry-furnishing-pass"
STEM = "lightstation-furnished-entry"
SITTING_TABLE = (19.31, 45.36)


def yaw_toward(x, z, target):
    return math.atan2(target[0] - x, target[1] - z)


PIECES = (
    ("foyer", "arrival bench", "level_camp_bench", 25.14, 50.62, math.pi / 2),
    ("foyer", "muddy boot rack", "level_work_boot_rack", 25.04, 52.58, math.pi / 2),
    ("foyer", "outdoor clothing trunk", "level_lived_trunk_worn", 26.85, 53.00, 0),
    ("sitting", "visitor armchair", "armchair_1", 17.66, 44.10, yaw_toward(17.66, 44.10, SITTING_TABLE)),
    ("sitting", "keeper armchair", "armchair_1", 17.67, 46.77, yaw_toward(17.67, 46.77, SITTING_TABLE)),
    ("sitting", "shared sitting table", "coffee_table_1", *SITTING_TABLE, math.pi / 2),
    ("sitting", "household sideboard", "level_lived_sideboard", 22.86, 51.77, math.pi / 2),
)
SEAT_TARGETS = {"arrival bench": (26.1, 50.62), "visitor armchair": SITTING_TABLE, "keeper armchair": SITTING_TABLE}


def seat_facing(parts, centre, target, top, *, minimum_agreement=.90):
    # The highest portion of these specific source seats is the actual backrest.
    vertices = [world(part.matrix_world @ vertex.co) for part in parts for vertex in part.data.vertices]
    backrest = [point for point in vertices if point[1] >= .88 * top]
    back = (median(point[0] for point in backrest), median(point[2] for point in backrest))
    vector = (centre[0] - back[0], centre[1] - back[1])
    length = math.hypot(*vector)
    assert length > .18, (centre, back)
    front = tuple(component / length for component in vector)
    to_target = (target[0] - centre[0], target[1] - centre[1])
    agreement = sum(a * b for a, b in zip(front, to_target)) / math.hypot(*to_target)
    assert agreement > minimum_agreement, (centre, back, front, target, agreement)
    return dict(backrest=back, front=front, toward=target, directional_agreement=round(agreement, 4))


def route_samples(rows):
    routes = {}
    for row in rows:
        if row[0] == "POINT":
            routes.setdefault(row[1], []).append(tuple(map(float, row[2:5])))
    for name, route in routes.items():
        for start, end in zip(route, route[1:]):
            count = max(1, math.ceil(math.dist(start, end) / .08))
            for i in range(count + 1):
                yield name, tuple(a + (b - a) * i / count for a, b in zip(start, end))


def install(case, rows):
    meshes = [obj for obj in case.scene.objects if obj.type == "MESH"]
    obstacles = [obj for obj in meshes
                 if "floor" not in obj.get("role", "").lower() and "floor" not in obj.name.lower()]
    routes = list(route_samples(rows))
    placed = []
    for room, name, model, x, z, yaw in PIECES:
        parts, fit = case.fit(model, name, room, x, 0, z, yaw=yaw)
        discarded = 0
        for part in parts:
            dead = [face.index for face in part.data.polygons if face.area < 1e-12]
            if dead:
                # Clean the placed copy. The indexed master and its original UVs remain available.
                cleaned = part.data.copy()
                mesh = bmesh.new()
                mesh.from_mesh(cleaned)
                mesh.faces.ensure_lookup_table()
                bmesh.ops.delete(mesh, geom=[mesh.faces[i] for i in dead], context="FACES")
                mesh.to_mesh(cleaned)
                mesh.free()
                part.data = cleaned
                discarded += len(dead)
        tree = bvh(parts)
        if bvh(obstacles).overlap(tree):
            raise AssertionError((name, [obj.name for obj in obstacles if bvh([obj]).overlap(tree)]))
        low, high = fit["bounds"]
        margin, route = min(
            (math.hypot(max(low[0] - px, 0, px - high[0]), max(low[2] - pz, 0, pz - high[2])), ident)
            for ident, (px, py, pz) in routes if low[1] - 1.72 <= py <= high[1] + .03
        )
        assert margin >= .50, (name, route, margin)
        for part in parts:
            part.name = "Morrow furnished " + part.name.removeprefix("Mine case ")
            part["role"] = "supported keeper furnishing"
        evidence = dict(room=room, purpose=name, centre=[x, 0, z], nearest_route=route,
                        route_clearance_m=round(margin, 4), objects=[p.name for p in parts],
                        removed_zero_area_faces=discarded, **fit)
        if name in SEAT_TARGETS:
            evidence["facing"] = seat_facing(parts, (x, z), SEAT_TARGETS[name], high[1])
        placed.append(evidence)
        obstacles.extend(parts)
    return placed


def main():
    meta = json.loads((BASE / "construction.json").read_bytes())
    for suffix in ("blend", "glb", "hcs2"):
        assert sha(BASE / f"lightstation.{suffix}") == meta["exports"][suffix]
    rows = [line.split("\t") for line in (BASE / "runtime-input.tsv").read_text(encoding="utf-8").splitlines()]
    assert rows[0] == ["SOURCE", meta["exports"]["glb"], meta["exports"]["hcs2"]]
    bpy.ops.wm.open_mainfile(filepath=str(BASE / "lightstation.blend"))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    placed = install(case, rows)

    OUTPUT.mkdir(parents=True, exist_ok=True)
    blend, model, collision = (OUTPUT / (STEM + ext) for ext in (".blend", ".glb", ".hcs2"))
    addition = ROOT / "build/morrow-entry-furnishings-addition.glb"
    export(addition, case.built)
    append(BASE / "lightstation.glb", addition, model, reuse_embedded_images=True)
    added = native_write(BASE / "lightstation.hcs2", collision, set(), case.built,
                         open_components={obj.name for obj in case.built})
    before, after = split_native(BASE / "lightstation.hcs2"), split_native(collision)
    assert after[:len(before)] == before and len(after) == len(before) + len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    objects = import_scene(model)
    for name, faces in added:
        assert match_geometry([face for face, _ in faces],
                              [face for face, _ in records(objects[name])]), name
    rows[0] = ["SOURCE", sha(model), sha(collision)]
    write_tsv(OUTPUT / "runtime-input.tsv", rows)
    (OUTPUT / "door-schedule.tsv").write_bytes((BASE / "door-schedule.tsv").read_bytes())
    write(OUTPUT / "placements.json", dict(
        site="WLD-14", rooms=["foyer", "sitting"], source=meta["exports"],
        exports={item.suffix[1:]: sha(item) for item in (blend, model, collision)},
        unchanged_native_records=len(before), added_physical_components=len(added), furnishings=placed,
        door_schedule_sha256=sha(OUTPUT / "door-schedule.tsv")))
    print("PASS", len(placed), "fitted furnishings with", len(added), "matched physical components")


if __name__ == "__main__":
    main()
