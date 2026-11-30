"""Fit a working keeper kitchen and correct the dining bench on the native source."""

import argparse
import json
from math import hypot, pi
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "tools"))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import point, world
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN
from build_morrow_entry_furnishings import route_samples, seat_facing
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records, sha
from verify_college_services import bvh, match_geometry

REBUILD = ROOT / "development/levels/rebuild"
BASE = REBUILD / "morrow-entry-furnishing-pass"
OUTPUT = REBUILD / "morrow-kitchen-furnishing-pass"
ORIGINAL = "lightstation-furnished-entry"
FITTED = "lightstation-furnished-kitchen"
OLD_BENCH = "Morrow keeper kitchen bench 01"
TABLE = (35, 51)
BENCH = (35, 52.48)
FLOOR = (
    ("dining bench", "level_camp_bench", *BENCH, pi),
    ("keeper range", "level_blockout_domestic_kitchen_range", 33.58, 42.59, pi),
    ("preparation table", "table_large_2", 41.29, 44.88, pi / 2),
    ("provisions cupboard", "level_lived_pantry_worn", 41.52, 47.23, -pi / 2),
)


def install(case, rows):
    obstacles = [obj for obj in case.scene.objects if obj.type == "MESH" and obj.visible_get()
                 and "floor" not in obj.name.lower() and "floor" not in obj.get("role", "").lower()]
    routes = list(route_samples(rows))
    placements, groups = [], {}

    def add(name, asset, x, y, z, yaw, support=None):
        parts, info = case.fit(asset, name, "kitchen", x, y, z, yaw=yaw, support=support)
        low, high = info["bounds"]
        assert 32.09 < low[0] < high[0] < 41.90 and 42.09 < low[2] < high[2] < 53.90, (name, low, high)
        shape = bvh(parts)
        solid = [obj for obj in obstacles if support is None or obj not in support]
        if bvh(solid).overlap(shape):
            raise ValueError((name, [obj.name for obj in solid if bvh([obj]).overlap(shape)]))
        gap, link = min((hypot(max(low[0] - px, 0, px - high[0]), max(low[2] - pz, 0, pz - high[2])), ident)
                        for ident, (px, py, pz) in routes if low[1] - 1.78 <= py <= high[1] + .03)
        assert gap >= .46, (name, link, gap)
        for obj in parts:
            obj.name = "Morrow kitchen fit " + obj.name.removeprefix("Mine case ")
            obj["role"] = "supported keeper kitchen furnishing"
        placements.append(dict(name=name, at=[x, y, z], nearest_route=link, route_clearance_m=round(gap, 4),
                               parts=[obj.name for obj in parts], **info))
        if name == "dining bench":
            placements[-1]["facing"] = seat_facing(parts, BENCH, TABLE, high[1])
        obstacles.extend(parts)
        groups[name] = parts

    for name, asset, x, z, yaw in FLOOR:
        add(name, asset, x, 0, z, yaw)
    x, z = 41.28, 44.75
    preparation = groups["preparation table"]
    top, normal, _, _ = bvh(preparation).ray_cast(point(x, 1.2, z), DOWN, .65)
    assert top is not None and normal.z > .99, "The prep kit requires a real tabletop"
    add("preparation bowls and utensils", "level_lived_kitchenware_worn", x, top.z + .001, z, -pi / 2, preparation)
    return placements


def working_faces(imported, placements):
    work = (
        ("keeper range", (33.58, 44.08), (0, -1), .45, "industrial"),
        ("provisions cupboard", (40.55, 47.25), (1, 0), 1.16, "paper"),
        ("preparation table", (40.25, 45.23), (1, 0), .95, "wood"),
    )
    by_name = {item["name"]: item for item in placements}
    for name, (x, z), (dx, dz), y, material in work:
        model, = (imported[obj] for obj in by_name[name]["parts"])
        direction = point(dx, 0, dz)
        hit, normal, face, distance = bvh([model]).ray_cast(point(x, y, z), direction, 1.6)
        assert hit is not None and normal.dot(-direction) > .35, (name, hit)
        actual = model.data.materials[model.data.polygons[face].material_index].name
        assert material in actual.lower(), (name, actual, world(hit))
        by_name[name]["working_face"] = dict(stance=[x, 0, z], hit=world(hit), reach_m=round(distance, 5), material=actual)


def main(output):
    previous = json.loads((BASE / "placements.json").read_bytes())
    original = {ext: BASE / f"{ORIGINAL}.{ext}" for ext in ("blend", "glb", "hcs2")}
    assert all(sha(path) == previous["exports"][ext] for ext, path in original.items())
    rows = [line.split("\t") for line in (BASE / "runtime-input.tsv").read_text(encoding="utf-8").splitlines()]
    assert rows[0] == ["SOURCE", sha(original["glb"]), sha(original["hcs2"])]
    assert sha(BASE / "door-schedule.tsv") == previous["door_schedule_sha256"]
    bpy.ops.wm.open_mainfile(filepath=str(original["blend"]))
    bpy.context.preferences.filepaths.save_version = 0
    inherited = bpy.data.objects[OLD_BENCH]
    original_facing = seat_facing([inherited], (35, 52.06), TABLE, .88, minimum_agreement=-1.01)
    assert original_facing["directional_agreement"] < -.90, original_facing
    bpy.data.objects.remove(inherited, do_unlink=True)
    case = Case()
    placements = install(case, rows)

    output.mkdir(parents=True, exist_ok=True)
    blend, model, physics = (output / f"{FITTED}.{ext}" for ext in original)
    with TemporaryDirectory(dir=ROOT / "build", prefix="morrow-kitchen-fit-") as scratch:
        fragment = Path(scratch) / "fittings.glb"
        export(fragment, case.built)
        append(original["glb"], fragment, model, remove_mesh_names=(OLD_BENCH,), reuse_embedded_images=True)
    before = split_native(original["hcs2"])
    kept = [record for record in before if record[0] != OLD_BENCH]
    assert len(kept) == len(before) - 1
    added = native_write(original["hcs2"], physics, {OLD_BENCH}, case.built,
                         open_components={obj.name for obj in case.built})
    after = split_native(physics)
    assert after[:len(kept)] == kept and len(after) == len(kept) + len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)

    reimported = import_scene(model)
    for name, faces in added:
        assert match_geometry([face for face, _ in faces], [face for face, _ in records(reimported[name])]), name
    working_faces(reimported, placements)
    rows[0] = ["SOURCE", sha(model), sha(physics)]
    (output / "runtime-input.tsv").write_text("".join("\t".join(row) + "\n" for row in rows), encoding="utf-8", newline="\n")
    (output / "door-schedule.tsv").write_bytes((BASE / "door-schedule.tsv").read_bytes())
    evidence = dict(removed=OLD_BENCH, original_facing=original_facing, source=previous["exports"],
                    exports={item.suffix[1:]: sha(item) for item in (blend, model, physics)},
                    retained_components=len(kept), added_components=len(added), furnishings=placements)
    (output / "placements.json").write_text(json.dumps(evidence, indent=2) + "\n", encoding="utf-8", newline="\n")
    print(f"PASS corrected backwards bench, fitted {len(placements)} working objects, retained {len(kept)} original components")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=OUTPUT)
    main(parser.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []).output)
