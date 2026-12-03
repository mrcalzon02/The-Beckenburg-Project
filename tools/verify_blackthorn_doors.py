"""Fit and verify Blackthorn's measured doorway schedule on the native game kernel."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

from verify_northwatch_named import jdk

ROOT = Path(__file__).resolve().parents[1]
REBUILD = ROOT / "development/levels/rebuild"
SOURCE = REBUILD / "interior-stair-landing-pass/mansion"
PACKET = REBUILD / "blackthorn-fitted-door-pass"
STEM = "interior-stair-landings"
LEAF = ROOT / "assets/runtime/models/door_1_loose.glb"

# Order preserves portal IDs. Service leaves swing south out of their stair
# landings. Other inward and outward choices leave ordinary approaches clear.
FITS = (
    ("MANSION bay indexed door 0", "L06", 2, 1, 1),
    ("MANSION bay indexed door 1", "L08", 1, 1, -1),
    ("MANSION bay indexed door 2", "L54", 1, 1, 1),
    ("MANSION bay indexed door 4", "L23", 1, 1, 1),
    ("MANSION bay indexed door 5", "L50", 1, 1, 1),
    ("MANSION bay indexed door 6", "L51", 1, 1, 1),
    ("foyer s exterior doorway", "L02", 2, 1, -1),
    ("receiving n exterior doorway", "L26", 2, 1, 1),
    ("service-stair n exterior doorway", "L28", 1, -1, -1),
    ("library w exterior doorway", "L29", 1, 1, 1),
    ("ballroom e exterior doorway", "L30", 2, 1, -1),
)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def table(rows):
    return "".join("\t".join(map(str, row)) + "\n" for row in rows).encode("utf-8")


def survey():
    construction = json.loads((SOURCE / "construction.json").read_bytes())
    source_hashes = {"authored-layout.json": construction["layout_sha256"],
                     STEM + ".glb": construction["glb_sha256"], STEM + ".hcs2": construction["physics_sha256"]}
    for name, expected in source_hashes.items():
        if digest(SOURCE / name) != expected:
            raise ValueError(f"Blackthorn source differs from measured receipt: {name}")
    layout = json.loads((SOURCE / "authored-layout.json").read_bytes())
    zones = {zone["id"]: zone for zone in layout["zones"]}
    frames = {frame["id"]: frame for frame in layout["authored_doorways"]}
    links = {link["id"]: link for link in layout["links"]}
    if frames.keys() != {fit[0] for fit in FITS}:
        raise ValueError("The measured doorway inventory changed")

    leaf_hash = digest(LEAF)
    rows = []
    for identifier, (name, link_id, leaves, hinge, swing) in enumerate(FITS, 1600):
        frame, link = frames[name], links[link_id]
        a, b = link["a"], link["b"]
        axis, plane = frame["axis"], frame["boundary"]
        x, z = (frame["along"], plane) if axis == "z" else (plane, frame["along"])
        if list(link["threshold"]) != [x, frame["sill_y"], z]:
            raise ValueError(f"Misaligned Blackthorn doorway link: {link_id}")
        start, end = frame.get("frame_span", (plane - .12, plane + .12))
        rows.append((identifier, name, a, b, zones[a]["owner"], zones[b]["owner"], x, frame["sill_y"], z,
                     frame["clear_width"], axis, start, end, frame["clear_height"], leaves, hinge, swing, leaf_hash))

    spaces = table((zone["id"], zone["owner"], *zone["bounds"], zone["y"], zone["height"],
                    str(zone["kind"] in ("staging", "outside")).lower(), str(zone["gameplay_eligible"]).lower())
                   for zone in zones.values())
    steps = table((name,) for name in construction["stair_components"])
    rites = [(rite["rite"].lower(), zones[rite["zone"]]["owner"], *rite["point"]) for rite in layout["rituals"]]
    staging = layout["staging"]
    return source_hashes, table(rows), spaces, steps, table(rites), table([(*staging["point"], staging["yaw"])]), leaf_hash


def verify(jar, output, source_hashes, spaces, steps, rites, staging, leaf_hash):
    with ZipFile(jar) as archive:
        runtime_leaf = archive.read("org/beckenburg/models/" + LEAF.name)
    if sha256(runtime_leaf).hexdigest() != leaf_hash:
        raise ValueError("Packaged leaf differs from the fitted reference")

    output.mkdir(parents=True)
    (output / "spaces.tsv").write_bytes(spaces)
    (output / "steps.tsv").write_bytes(steps)
    (output / "rituals.tsv").write_bytes(rites)
    (output / "staging.tsv").write_bytes(staging)
    classes = output / "classes"
    java_sources = output / "source/org/beckenburg"
    java_sources.mkdir(parents=True)
    for source in (ROOT / "tools/java").glob("*.java"):
        shutil.copyfile(source, java_sources / source.name)
    preferences = ROOT / "src/test/java/org/beckenburg/VerificationPreferencesFactory.java"
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(jar),
                    "-sourcepath", str(java_sources.parents[1]), "-d", str(classes),
                    str(java_sources / "BlackthornDoorReview.java"), str(preferences)], check=True, cwd=ROOT, timeout=180)
    home = output / "home"
    home.mkdir()
    subprocess.run([jdk("java"), "-ea", "-Djava.awt.headless=true", f"-Duser.home={home}",
                    "-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory",
                    "-cp", os.pathsep.join((str(jar), str(classes))), "org.beckenburg.BlackthornDoorReview",
                    str(SOURCE / (STEM + ".glb")), source_hashes[STEM + ".glb"],
                    str(SOURCE / (STEM + ".hcs2")), source_hashes[STEM + ".hcs2"],
                    str(PACKET / "door-schedule.tsv"), str(output)], check=True, cwd=ROOT, timeout=180)

    evidence = {name: digest(output / name) for name in ("verified-doors.tsv", "blackthorn-foyer-closed.png",
                                                         "blackthorn-foyer-open.png")}
    proof = {"game_kernel_sha256": digest(jar), "source": source_hashes, "leaf_sha256": leaf_hash,
             "schedule_sha256": digest(PACKET / "door-schedule.tsv"), "verified_frames": len(FITS), "evidence": evidence}
    (output / "receipt.json").write_text(json.dumps(proof, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--write-schedule", action="store_true")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--output", type=Path)
    args = parser.parse_args()
    if (args.jar is None) != (args.output is None):
        parser.error("--jar and --output must be provided together")
    sources, schedule, spaces, steps, rites, staging, leaf = survey()
    path = PACKET / "door-schedule.tsv"
    if args.write_schedule:
        path.write_bytes(schedule)
    if path.read_bytes() != schedule:
        raise ValueError("Blackthorn door schedule is stale")
    if args.jar is not None:
        verify(args.jar.resolve(), args.output.resolve(), sources, spaces, steps, rites, staging, leaf)


if __name__ == "__main__":
    main()
