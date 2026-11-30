"""Fit functional Blackthorn servants' rooms on the measured native geometry."""

from hashlib import sha256
import json
from math import ceil, hypot, pi
from pathlib import Path
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import point, world
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_blackthorn_doors import PACKET as DOORS, REBUILD, SOURCE, STEM as BASE_STEM
from verify_college_services import bvh, match_geometry

RUNTIME = REBUILD / "mansion-runtime-review"
OUTPUT = REBUILD / "blackthorn-servants-furnishing-pass"
STEM = "blackthorn-servants-furnishings"

# Placement coordinates denote the centre of the transformed footprint at the
# support. Yaw rotates the original model about world up without changing its UVs.
FLOOR_PIECES = (
    ("kitchen", "prep table", "dinner_table_1", 30.70, 24.65, 0),
    ("kitchen", "serving sideboard", "level_lived_sideboard_worn", 28.45, 24.70, pi / 2),
    ("kitchen", "cook's ingredients", "level_lived_pantry", 33.86, 20.41, 0),
    ("scullery", "wash trough", "level_trace_wash_trough", 38.33, 20.46, 0),
    ("scullery", "draining table", "table_large_2", 39.38, 22.65, -pi / 2),
    ("scullery", "wash pail", "level_trace_leak_bucket", 36.81, 21.49, 0),
    ("pantry", "provisions cupboard", "level_lived_pantry_worn", 28.41, 16.17, pi / 2),
    ("pantry", "reserve dry goods", "level_lived_pantry", 30.26, 14.42, 0),
    ("pantry", "stock rotation sideboard", "level_lived_sideboard", 33.56, 17.66, -pi / 2),
    ("pantry", "delivery crate", "wooden_crate_1", 32.85, 14.71, 0),
    ("pantry", "bulk provisions crate", "wooden_crate_2", 32.72, 16.29, .05),
)

TABLE_ITEMS = (
    ("kitchen", "prep utensils", "prep table", "level_lived_kitchenware_worn", 30.42, 24.62, .12),
    ("kitchen", "prep bowl", "prep table", "level_loose_bowl_worn", 31.19, 24.74, -.30),
    ("scullery", "draining plate", "draining table", "plate_mp_1", 39.36, 22.99, 0),
    ("scullery", "rinsed mug", "draining table", "level_loose_mug_worn", 39.45, 22.47, .42),
)

# Existing link points are loaded from the measured layout. The complementary
# staff positions put the player in front of the working surfaces and range.
WORK_PATHS = {
    "prep": ((32, 24), (31.45, 23.3), (30.70, 23.30)),
    "range": ((30.70, 23.30), (30.0, 22.1), (29.984, 21.68)),
    "sideboard": ((30.70, 23.30), (29.35, 23.30), (29.35, 24.70)),
    "ingredients": ((32, 24), (33.86, 21.38)),
    "wash-up": ((38, 24), (38.05, 22.0), (38.33, 21.42)),
    "wash left tap": ((38.33, 21.42), (37.89, 21.42)),
    "wash right tap": ((38.33, 21.42), (38.77, 21.42)),
    "drain": ((38.05, 22.0), (38.18, 22.65)),
    "pantry stock": ((31.0, 17.2), (29.27, 16.17)),
    "pantry sorting": ((31.0, 17.2), (32.58, 17.66)),
    "pantry reserve": ((31.0, 17.2), (30.26, 15.35)),
}

# Source front markers are actual exposed oven metal, drawer pulls and label
# faces. Approach vectors point outward from the fixture into the work aisle.
FACES = (
    ("kitchen", "range", "oven panel", (29.984, 21.68), (0, 1), .45, "industrial"),
    ("kitchen", "serving sideboard", "left drawer pull", (29.35, 24.23), (1, 0), .59, "brass"),
    ("kitchen", "serving sideboard", "middle drawer pull", (29.35, 24.70), (1, 0), .59, "brass"),
    ("kitchen", "serving sideboard", "right drawer pull", (29.35, 25.17), (1, 0), .59, "brass"),
    ("kitchen", "cook's ingredients", "ingredient label", (33.84, 21.38), (0, 1), 1.16, "paper"),
    ("kitchen", "prep table", "long prep edge", (30.70, 23.30), (0, -1), .85, "wood"),
    ("scullery", "wash trough", "left tap", (37.89, 21.42), (0, 1), 1.14, "brass"),
    ("scullery", "wash trough", "right tap", (38.77, 21.42), (0, 1), 1.14, "brass"),
    ("scullery", "draining table", "long draining edge", (38.18, 22.65), (-1, 0), .95, "wood"),
    ("pantry", "provisions cupboard", "provision label", (29.27, 16.19), (1, 0), 1.16, "paper"),
    ("pantry", "reserve dry goods", "reserve label", (30.24, 15.35), (0, 1), 1.16, "paper"),
    ("pantry", "stock rotation sideboard", "left drawer pull", (32.58, 17.19), (-1, 0), .59, "brass"),
    ("pantry", "stock rotation sideboard", "middle drawer pull", (32.58, 17.66), (-1, 0), .59, "brass"),
    ("pantry", "stock rotation sideboard", "right drawer pull", (32.58, 18.13), (-1, 0), .59, "brass"),
)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def path_id(path):
    return path.relative_to(ROOT).as_posix()


def route_samples(routes):
    for name, segments in routes.items():
        for (ax, az), (bx, bz) in zip(segments, segments[1:]):
            count = max(1, ceil(hypot(bx - ax, bz - az) / .08))
            for index in range(count + 1):
                fraction = index / count
                yield name, ax + (bx - ax) * fraction, az + (bz - az) * fraction


def fit(case, layout, source_names):
    existing = [o for o in case.scene.objects if o.type == "MESH" and o.visible_get()]
    obstacles = [o for o in existing if not o.name.startswith("Floor ") and "terrain" not in o.name.lower()]
    room_bounds = {room["id"]: room["bounds"] for room in layout["zones"]}
    routes = {link["id"]: [(p[0], p[2]) for p in link["points"]] for link in layout["links"]
              if link["id"] in ("L16", "L17", "L18", "L21")}
    routes.update(WORK_PATHS)
    samples = list(route_samples(routes))
    placed, supports = [], {}

    def install(room, name, asset, x, y, z, yaw, floor, support=None):
        parts, info = case.fit(asset, name, room, x, y, z, yaw=yaw, support=support)
        first, last = info["bounds"]
        x0, z0, x1, z1 = room_bounds[room]
        if not (x0 + .08 <= first[0] < last[0] <= x1 - .08 and z0 + .08 <= first[2] < last[2] <= z1 - .08):
            raise ValueError(f"{name} extends into a wall: {info['bounds']}")
        tree = bvh(parts)
        forbidden = [o for o in obstacles if support is None or o not in support]
        if bvh(forbidden).overlap(tree):
            hits = [o.name for o in forbidden if bvh([o]).overlap(tree)]
            raise ValueError(f"{name} intersects {hits}")
        stance_gap, route = min((hypot(max(first[0] - sx, 0, sx - last[0]),
                                       max(first[2] - sz, 0, sz - last[2])), route) for route, sx, sz in samples)
        if floor and stance_gap < .35:
            raise ValueError(f"{name} has only {stance_gap:.3f} m clearance to {route}")
        for part in parts:
            part.name = "Blackthorn servants " + part.name.removeprefix("Mine case ")
            if part.name in source_names:
                raise ValueError(f"Fitting ID collides with baseline object {part.name}")
            part["role"] = "supported servants furniture" if floor else "supported servants tabletop object"
        placed.append(dict(room=room, name=name, at=[x, y, z], parts=[p.name for p in parts],
                           nearest_route=route, nearest_route_centre_m=round(stance_gap, 6), **info))
        obstacles.extend(parts)
        return parts

    for room, name, asset, x, z, yaw in FLOOR_PIECES:
        supports[name] = install(room, name, asset, x, 0, z, yaw, True)
    for room, name, under, asset, x, z, yaw in TABLE_ITEMS:
        top, normal, _, _ = bvh(supports[under]).ray_cast(point(x, 1.24, z), DOWN, .52)
        if top is None or normal.z < .99:
            raise ValueError(f"No usable tabletop for {name}")
        install(room, name, asset, x, top.z + .0006, z, yaw, False, supports[under])
    return placed, routes


def write_json(path, data):
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8", newline="\n")


def verify_actual_faces(exported, installed, range_name):
    assets = {entry["name"]: entry["parts"] for entry in installed}
    assets["range"] = [range_name]
    verified = []
    for room, asset, feature, (x, z), (dx, dz), height, expected in FACES:
        name, = assets[asset]
        model = exported[name]
        ray = point(-dx, 0, -dz)
        hit, normal, face, distance = bvh([model]).ray_cast(point(x, height, z), ray, 1.45)
        if hit is None:
            raise ValueError(f"The aisle cannot see {asset} {feature} at its fitted front")
        material = model.data.materials[model.data.polygons[face].material_index].name
        if expected not in material.lower() or normal.dot(-ray) < .35:
            raise ValueError(f"{asset} {feature} faces away from the aisle or hits {material}")
        verified.append(dict(room=room, asset=asset, feature=feature, mesh=name,
                             approach_at=[x, 0, z], facing_world_xz=[dx, dz],
                             first_mesh_hit=world(hit), surface_material=material, range_m=round(distance, 6)))
    return verified


def build():
    meta = json.loads((SOURCE / "construction.json").read_bytes())
    layout_path = SOURCE / "authored-layout.json"
    layout = json.loads(layout_path.read_bytes())
    original = {ext: SOURCE / f"{BASE_STEM}.{ext}" for ext in ("blend", "glb", "hcs2")}
    for path, key in ((layout_path, "layout_sha256"), (original["blend"], "blend_sha256"),
                      (original["glb"], "glb_sha256"), (original["hcs2"], "physics_sha256")):
        if digest(path) != meta[key]:
            raise ValueError(f"Blackthorn measured construction differs from its receipt: {path.name}")
    before = split_native(original["hcs2"])
    before_names = {name for name, *_ in before}
    range_names = sorted(name for name in before_names if "domestic_kitchen_range" in name or "MANSION:kitchen" in name)
    if len(range_names) != 1:
        raise ValueError(f"Expected exactly one physical cooking range, found {range_names}")
    bpy.ops.wm.open_mainfile(filepath=str(original["blend"]))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    placed, routes = fit(case, layout, before_names)

    OUTPUT.mkdir(parents=True, exist_ok=True)
    targets = {ext: OUTPUT / f"{STEM}.{ext}" for ext in original}
    fragment = OUTPUT / "_furnishing-only.glb"
    export(fragment, case.built)
    append(original["glb"], fragment, targets["glb"], reuse_embedded_images=True)
    fragment.unlink()
    added = native_write(original["hcs2"], targets["hcs2"], set(), case.built,
                         open_components={o.name for o in case.built})
    measured = split_native(targets["hcs2"])
    if measured[:len(before)] != before or len(measured) - len(before) != len(added):
        raise ValueError("Furnishing export altered a measured architectural collision record")
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(targets["blend"]), compress=True)
    exported = import_scene(targets["glb"])
    for name, tris in added:
        if not match_geometry([tri for tri, _ in tris], [tri for tri, _ in records(exported[name])]):
            raise ValueError(f"Render/collision mesh mismatch for {name}")
    faces = verify_actual_faces(exported, placed, range_names[0].split(":", 1)[-1])

    shared = {"runtime-input.tsv": RUNTIME / "runtime-input.tsv", "door-schedule.tsv": DOORS / "door-schedule.tsv",
              "electrical-schedule.tsv": RUNTIME / "electrical-schedule.tsv"}
    package_inputs = {**{targets[ext].name: targets[ext] for ext in ("glb", "hcs2")}, **shared}
    manifest = OUTPUT / "source-hashes.tsv"
    manifest.write_text("".join(f"{name}\t{digest(path)}\n" for name, path in package_inputs.items()),
                        encoding="utf-8", newline="\n")
    placement_path = OUTPUT / "placements.json"
    write_json(placement_path, dict(status="native fittings added on measured Blackthorn servant floors",
        baseline={path_id(path): digest(path) for path in (*original.values(), layout_path)},
        output_sha256={path_id(path): digest(path) for path in (*targets.values(), manifest)},
        retained_records=len(before), retained_cooking_range=range_names, installed_components=len(added),
        supports="slab corners for floor models; sampled horizontal top and four corners for tabletop models",
        pantry="permanently sealed context; physical interior furnished", placements=placed, working_faces=faces,
        measured_circulation={name: [[x, 0, z] for x, z in path] for name, path in routes.items()}))
    print(f"PASS {len(placed)} supported furniture assemblies, {len(before)} retained native parts, {len(added)} new matched meshes")


if __name__ == "__main__":
    build()
