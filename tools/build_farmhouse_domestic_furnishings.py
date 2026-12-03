"""Fit the measured Hollowmere parlour and family dining room."""

import argparse
import json
from math import hypot, pi
from pathlib import Path
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append
from build_blackthorn_servants_furnishings import route_samples
from build_circulation_construction import native_write
from build_college_electrical import point, world
from build_college_grounds import import_scene
from build_mine_case import Case
from build_morrow_entry_furnishings import seat_facing, yaw_toward
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records, sha
from verify_college_services import bvh, match_geometry

REBUILD = ROOT / "development/levels/rebuild"
SOURCE = REBUILD / "measured-arrival-and-approach-pass/farmhouse"
RUNTIME = REBUILD / "farmhouse-runtime-review"
OUTPUT = REBUILD / "farmhouse-domestic-furnishing-pass"
STEM = "measured-architecture"
DINING = (13.98, 17.95)
PARLOUR = (14.53, 24.18)
PIECES = (
    ("parlour", "coffee table", "coffee_table_1", *PARLOUR, pi / 2, None),
    ("parlour", "family sofa", "sofa_1", 12.90, 24.18, None, PARLOUR),
    ("parlour", "north armchair", "armchair_1", 14.77, 22.28, None, PARLOUR),
    ("parlour", "south armchair", "armchair_1", 14.77, 26.28, None, PARLOUR),
    ("parlour", "household sideboard", "level_lived_sideboard", 19.48, 22.50, -pi / 2, None),
    ("dining", "family dining table", "dinner_table_1", *DINING, 0, None),
    ("dining", "north west place", "chair_mp_5", 13.54, 16.95, 0, (13.54, DINING[1])),
    ("dining", "north east place", "chair_mp_5", 14.42, 16.95, 0, (14.42, DINING[1])),
    ("dining", "south west place", "chair_mp_5", 13.54, 18.95, pi, (13.54, DINING[1])),
    ("dining", "south east place", "chair_mp_5", 14.42, 18.95, pi, (14.42, DINING[1])),
    ("dining", "west head place", "chair_mp_5", 12.75, 17.95, pi / 2, DINING),
    ("dining", "east head place", "chair_mp_5", 15.21, 17.95, -pi / 2, DINING),
)


def install(case, layout):
    rooms = {room["id"]: room["bounds"] for room in layout["zones"]}
    routes = {link["id"]: [(x, z) for x, _, z in link["points"]] for link in layout["links"]
              if link["a"] in ("parlour", "dining") or link["b"] in ("parlour", "dining")}
    samples = list(route_samples(routes))
    obstacles = [obj for obj in case.scene.objects if obj.type == "MESH" and obj.visible_get()
                 and not obj.name.startswith("Floor ") and "terrain" not in obj.name.lower()]
    placements = []
    for room, name, asset, x, z, rotation, target in PIECES:
        yaw = yaw_toward(x, z, target) if rotation is None else rotation
        parts, fit = case.fit(asset, name, room, x, 0, z, yaw=yaw)
        low, high = fit["bounds"]
        x0, z0, x1, z1 = rooms[room]
        assert x0 + .08 < low[0] < high[0] < x1 - .08, (name, low, high)
        assert z0 + .08 < low[2] < high[2] < z1 - .08, (name, low, high)
        shape = bvh(parts)
        if bvh(obstacles).overlap(shape):
            raise ValueError((name, [obj.name for obj in obstacles if bvh([obj]).overlap(shape)]))
        gap, route = min((hypot(max(low[0] - px, 0, px - high[0]),
                                max(low[2] - pz, 0, pz - high[2])), route) for route, px, pz in samples)
        assert gap >= .44, (name, route, gap)
        for obj in parts:
            obj.name = "Hollowmere domestic " + obj.name.removeprefix("Mine case ")
            obj["role"] = "supported domestic furnishing"
        placement = dict(room=room, name=name, centre=[x, 0, z], objects=[o.name for o in parts],
                         nearest_route=route, route_clearance_m=round(gap, 4), **fit)
        if target is not None:
            placement["facing"] = seat_facing(parts, (x, z), target, high[1])
        placements.append(placement)
        obstacles.extend(parts)
    return placements


def main(output):
    construction = json.loads((SOURCE / "construction.json").read_bytes())
    layout = SOURCE / "authored-layout.json"
    for name, key in ((layout, "layout_sha256"), (SOURCE / f"{STEM}.blend", "blend_sha256"),
                      (SOURCE / f"{STEM}.glb", "glb_sha256"), (SOURCE / f"{STEM}.hcs2", "physics_sha256")):
        assert sha(name) == construction[key], name
    manifest = dict(row.split("\t") for row in (RUNTIME / "source-hashes.tsv").read_text().splitlines())
    for name in ("runtime-input.tsv", "door-schedule.tsv", "electrical-schedule.tsv"):
        assert sha(RUNTIME / name) == manifest[name], name

    bpy.ops.wm.open_mainfile(filepath=str(SOURCE / f"{STEM}.blend"))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    placements = install(case, json.loads(layout.read_bytes()))
    output.mkdir(parents=True, exist_ok=True)
    addition = ROOT / "build/hollowmere-domestic-addition.glb"
    blend, model, collision = (output / f"{STEM}.{ext}" for ext in ("blend", "glb", "hcs2"))
    export(addition, case.built)
    append(SOURCE / model.name, addition, model, reuse_embedded_images=True)
    added = native_write(SOURCE / collision.name, collision, set(), case.built,
                         open_components={obj.name for obj in case.built})
    before, after = split_native(SOURCE / collision.name), split_native(collision)
    assert after[:len(before)] == before and len(after) == len(before) + len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    loaded = import_scene(model)
    for name, faces in added:
        assert match_geometry([face for face, _ in faces], [face for face, _ in records(loaded[name])]), name
    sideboard = next(fitting for fitting in placements if fitting["name"] == "household sideboard")
    cupboard, = (loaded[name] for name in sideboard["objects"])
    actual = bvh([cupboard])
    ray = point(1, 0, 0)
    pulls = []
    for z in (22.03, 22.50, 22.97):
        hit, normal, triangle, _ = actual.ray_cast(point(18.45, .59, z), ray, 1.35)
        assert hit is not None and normal.dot(-ray) > .35, (z, hit)
        assert "brass" in cupboard.data.materials[cupboard.data.polygons[triangle].material_index].name.lower(), z
        pulls.append(list(world(hit)))
    sideboard["drawer_pulls_visible_from_west"] = pulls

    manifest[model.name] = sha(model)
    manifest[collision.name] = sha(collision)
    (output / "source-hashes.tsv").write_text("".join(f"{name}\t{digest}\n" for name, digest in manifest.items()),
                                               encoding="utf-8", newline="\n")
    (output / "placements.json").write_text(json.dumps(dict(
        site="FARMHOUSE", source=construction["glb_sha256"], exports={blend.name: sha(blend), **manifest},
        retained_components=len(before), fitted_components=len(added), placements=placements), indent=2) + "\n",
        encoding="utf-8", newline="\n")
    print(f"PASS {len(placements)} domestic furnishings, {len(before)} retained parts, {len(added)} matched additions")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=OUTPUT)
    main(parser.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []).output)
