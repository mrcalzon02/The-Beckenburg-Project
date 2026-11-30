"""Bind Hollowmere Farm's measured native construction to the review mission."""

from hashlib import sha256
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "development/levels/rebuild/measured-arrival-and-approach-pass/farmhouse"
OUTPUT = ROOT / "development/levels/rebuild/farmhouse-runtime-review"
DOOR_LEAF = ROOT / "assets/runtime/models/door_1_loose.glb"

# Select the primary standing anchor for each stable gameplay owner. The
# remaining architectural volumes share that owner without creating new slots.
ANCHORS = {
    "mudroom": (23, 0, 25),
    "parlour": (16, 0, 24),
    "kitchen": (16, 0, 14.5),
    "dining": (16, 0, 18),
    "stairs": (21.2, 0, 19.5),
    "upper-hall": (21.5, 3, 20),
    "parents": (16, 3, 24),
    "children": (16, 3, 17),
    "hayloft": (35, 3, 20),
    "root-store": (16, -3, 21),
    "barn-aisle": (37, 0, 17),
    "repair": (33.5, 0, 30),
    "grounds": (24.1, 0, 32.1),
    "entry": (22.4, 0, 41),
}

# Measured frame IDs and their architectural spaces. Hinge and swing follow
# the clear side of each surveyed threshold, including both barn leaves.
DOORS = (
    ("FARMHOUSE bay indexed door 0", "L19", "cellar-stair", "cellar-landing", 1, -1, 1),
    ("FARMHOUSE bay indexed door 1", "L12", "stairs", "cleaner", 1, -1, -1),
    ("FARMHOUSE bay indexed door 2", "L05", "mudroom", "stairs", 1, -1, 1),
    ("FARMHOUSE bay indexed door 3", "L08", "dining", "stairs", 1, 1, -1),
    ("FARMHOUSE bay indexed door 4", "L13", "upper-hall", "upper-stair", 1, -1, -1),
    ("FARMHOUSE bay indexed door 5", None, "equipment", "loft-stair", 2, 1, -1),
    ("FARMHOUSE bay indexed door 6", "L28", "barn-aisle", "loft-stair", 1, 1, -1),
    ("FARMHOUSE bay indexed door 7", "L29", "loft-landing", "hayloft", 2, 1, -1),
    ("mudroom s exterior doorway", "L03", "mudroom", "grounds", 1, -1, 1),
    ("prep n exterior doorway", "L11", "prep", "grounds", 1, 1, -1),
    ("barn-aisle n exterior doorway", "L22", "barn-aisle", "grounds", 2, 1, -1),
    ("barn-aisle s exterior doorway", "L23", "barn-aisle", "grounds", 2, 1, 1),
    ("repair s exterior doorway", "L30", "repair", "grounds", 2, 1, 1),
    ("laundry s exterior doorway", "L33", "laundry", "grounds", 1, -1, 1),
)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def table(path, rows):
    content = "".join("\t".join(map(str, row)) + "\n" for row in rows)
    path.write_text(content, encoding="utf-8", newline="\n")


def owner(zone):
    # Only the actual van hull owns the cargo slot. Its surrounding apron is
    # part of the lane arrival, including the ground under the rotated ramp.
    return 13 if zone["id"] == "stage" else zone["owner"]


def door_rows(zones, frames):
    leaf_sha = digest(DOOR_LEAF)
    for identifier, config in enumerate(DOORS, 1200):
        name, _, a, b, leaves, hinge, swing = config
        frame = frames[name]
        axis, plane = frame["axis"], frame["boundary"]
        x, z = (frame["along"], plane) if axis == "z" else (plane, frame["along"])
        start, end = frame.get("frame_span", (plane - .12, plane + .12))
        yield (identifier, name, a, b, owner(zones[a]), owner(zones[b]), x, frame["sill_y"], z,
               frame["clear_width"], axis, start, end, frame["clear_height"], leaves, hinge, swing, leaf_sha)


def open_rows(zones, layout):
    fitted = {entry[1] for entry in DOORS}
    for link in layout["links"]:
        a, b = zones[link["a"]], zones[link["b"]]
        if link["id"] in fitted or owner(a) == owner(b):
            continue
        p = link.get("threshold") or link["points"][len(link["points"]) // 2]
        along_z = a["bounds"][2] == b["bounds"][0] or b["bounds"][2] == a["bounds"][0]
        kind = "stair" if link["kind"] == "stairs" else "trail"
        yield (1300 + int(link["id"][1:]), owner(a), owner(b), *p, link["width"], "x" if along_z else "z", kind)

    # The yaw of -90 degrees turns the canonical cargo deck normal toward -X.
    # The measured transition is its rear opening at (23.872, 44).
    yield (1399, 13, 14, 23.872, .50, 44, 1.32, "x", "trail")


def build():
    layout_path = SOURCE / "authored-layout.json"
    layout = json.loads(layout_path.read_bytes())
    construction = json.loads((SOURCE / "construction.json").read_bytes())
    geometry = {
        "measured-architecture.glb": ("glb_sha256", construction["glb_sha256"]),
        "measured-architecture.hcs2": ("physics_sha256", construction["physics_sha256"]),
    }
    if digest(layout_path) != construction["layout_sha256"]:
        raise ValueError("Measured Farmhouse layout differs from the construction receipt")
    for filename, (_, expected) in geometry.items():
        if digest(SOURCE / filename) != expected:
            raise ValueError(f"Measured Farmhouse export differs from the construction receipt: {filename}")

    zones = {zone["id"]: zone for zone in layout["zones"]}
    frames = {frame["id"]: frame for frame in layout["authored_doorways"]}
    rows = []
    for name, zone in zones.items():
        if not zone["gameplay_eligible"]:
            raise ValueError(f"Farmhouse review contains an unbound context space: {name}")
        outside = str(zone["kind"] in ("outside", "staging")).lower()
        body = (name, owner(zone), *zone["bounds"], zone["y"], zone["height"], outside)
        if name in ANCHORS:
            rows.append(("ROOM", *body, zone["name"], *ANCHORS[name]))
        else:
            rows.append(("SPACE", *body))
    rows.extend(("STEP", name) for name in construction["stair_components"])
    for ritual in layout["rituals"]:
        # The rough orchard reservation was outside the exported terrain.
        # Place the lectern beside the surveyed dry workyard approach.
        point = (25, 0, 32.1) if ritual["rite"] == "Absolution" else ritual["point"]
        rows.append(("RITUAL", ritual["rite"].lower(), owner(zones[ritual["zone"]]), *point))
    rows.extend(("OPEN", *row) for row in open_rows(zones, layout))

    OUTPUT.mkdir(parents=True, exist_ok=True)
    table(OUTPUT / "runtime-input.tsv", rows)
    table(OUTPUT / "door-schedule.tsv", door_rows(zones, frames))
    # This geometry checkpoint has no installed native electrical fittings.
    # The file reserves the existing packaged service schedule alongside it.
    table(OUTPUT / "electrical-schedule.tsv", ())
    hashes = [(name, expected) for name, (_, expected) in geometry.items()]
    hashes.extend((name, digest(OUTPUT / name))
                  for name in ("runtime-input.tsv", "door-schedule.tsv", "electrical-schedule.tsv"))
    table(OUTPUT / "source-hashes.tsv", hashes)


if __name__ == "__main__":
    build()
