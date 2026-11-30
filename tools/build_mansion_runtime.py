"""Prepare the Blackthorn Manor measured runtime schedules without packaging the game."""

import argparse
from hashlib import sha256
import json

from verify_blackthorn_doors import FITS, PACKET, REBUILD, SOURCE, STEM, digest, survey, table

OUTPUT = REBUILD / "mansion-runtime-review"
# The lectern reservation already owns this X/Z. The exported saved
# terrain supports its feet 205.56955 mm above the old schematic datum.
GARDEN = (14, .2055695503950119, 14)

# The main room of each stable mission owner plus the surveyed van forecourt.
# Coordinates are world metres, independently checked with the native capsule.
ANCHORS = {
    "foyer": (22, 0, 47), "library": (14, 0, 33), "dining": (34, 0, 39),
    "kitchen": (32, 0, 24), "ballroom": (47, 0, 40), "drawing": (14, 0, 43),
    "morning": (34, 0, 45), "gallery": (24, 3.6, 37), "suite-entry": (14, 3.6, 38),
    "service": (41.5, 0, 21), "archive": (35, 7.2, 18), "wine": (34, -3, 24),
    "garden": GARDEN, "entry": (22, 0, 54),
}


def owner(zone):
    return 13 if zone["kind"] == "staging" else zone["owner"]


def room_rows(zones):
    for name, zone in zones.items():
        outside = zone["kind"] in ("outside", "staging")
        body = (name, owner(zone), *zone["bounds"], zone["y"], zone["height"], str(outside).lower())
        if name in ANCHORS:
            if not zone["gameplay_eligible"]:
                raise ValueError(f"Blackthorn anchor assigned to a context room: {name}")
            yield ("ROOM", *body, zone["name"], *ANCHORS[name])
        else:
            yield ("SPACE", *body)


def open_rows(zones, layout):
    fitted = {row[1] for row in FITS}
    for link in layout["links"]:
        a, b = zones[link["a"]], zones[link["b"]]
        if (link["id"] in fitted or owner(a) == owner(b)
                or not a["gameplay_eligible"] or not b["gameplay_eligible"]):
            continue
        point = link.get("threshold") or link["points"][len(link["points"]) // 2]
        normal_z = a["bounds"][3] == b["bounds"][1] or b["bounds"][3] == a["bounds"][1]
        kind = "stair" if link["kind"] == "stairs" else "trail"
        yield ("OPEN", 1700 + int(link["id"][1:]), owner(a), owner(b), *point, link["width"],
               "z" if normal_z else "x", kind)
    yield ("OPEN", 1799, 13, 14, 25.872, .50, 71, 1.32, "x", "trail")


def schedules():
    hashes, fitted, *_ = survey()
    if (PACKET / "door-schedule.tsv").read_bytes() != fitted:
        raise ValueError("Blackthorn's fitted door pass has changed")
    layout = json.loads((SOURCE / "authored-layout.json").read_bytes())
    construction = json.loads((SOURCE / "construction.json").read_bytes())
    zones = {zone["id"]: zone for zone in layout["zones"]}
    rows = list(room_rows(zones))
    rows.extend(("STEP", name) for name in construction["stair_components"])
    for rite in layout["rituals"]:
        zone = zones[rite["zone"]]
        if not zone["gameplay_eligible"]:
            raise ValueError("Rite was assigned to a Blackthorn context room")
        point = GARDEN if rite["zone"] == "garden" else rite["point"]
        rows.append(("RITUAL", rite["rite"].lower(), owner(zone), *point))
    rows.extend(open_rows(zones, layout))
    rows.extend(("POINT", *point, "arrival") for point in layout["staging"]["cargo_route"])
    for link in layout["links"]:
        if link["kind"] == "stairs":
            rows.extend(("POINT", *point, link["id"]) for point in link["points"])
    links = {link["id"]: link for link in layout["links"]}
    for boundary in layout["search_envelope"]["barriers"]:
        link = links[boundary["link"]]
        a, b = zones[link["a"]], zones[link["b"]]
        normal_z = a["bounds"][3] == b["bounds"][1] or b["bounds"][3] == a["bounds"][1]
        rows.append(("POINT", *link["threshold"], "context", link["id"], "z" if normal_z else "x"))
    records = {"runtime-input.tsv": table(rows), "electrical-schedule.tsv": b""}
    manifest = {name: hashes[name] for name in (STEM + ".glb", STEM + ".hcs2")}
    manifest["door-schedule.tsv"] = digest(PACKET / "door-schedule.tsv")
    manifest.update((name, sha256(data).hexdigest()) for name, data in records.items())
    records["source-hashes.tsv"] = table(manifest.items())
    return records


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    for filename, data in schedules().items():
        path = OUTPUT / filename
        if args.check:
            if path.read_bytes() != data:
                raise ValueError(f"Blackthorn runtime schedule is stale: {filename}")
        else:
            path.write_bytes(data)


if __name__ == "__main__":
    main()
