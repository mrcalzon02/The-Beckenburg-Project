"""Verify the drawing-room correction in an isolated or normally packaged game."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

from verify_blackthorn_doors import REBUILD, ROOT, digest, table
from verify_northwatch_named import jdk

PACKET = REBUILD / "blackthorn-drawing-furnishing-pass"
STEM = "blackthorn-servants-dining-and-drawing"
RESOURCE = "org/beckenburg/sites/mansion"
DRAWING = RESOURCE + "/drawing"
PROPERTY = "beckenburg.review.mansionDrawingFurnishings"
CAPTURES = ("blackthorn-drawing-original.png", "blackthorn-drawing-furnished.png",
            "blackthorn-drawing-reception-original.png", "blackthorn-drawing-reception-furnished.png")


def isolated(base, output):
    original = (ROOT / "src/main/java/org/beckenburg/MansionNativeLevel.java").read_text(encoding="utf-8")
    edits = {
        "    private static final String BINDING": f'    private static final String DRAWING_PROPERTY = "{PROPERTY}";\n'
                                                   "    private static final String BINDING",
        "|| Boolean.getBoolean(DINING_PROPERTY);": "|| Boolean.getBoolean(DINING_PROPERTY)\n"
                                                   "            || Boolean.getBoolean(DRAWING_PROPERTY);",
        "    private static PackagedInvestigationLevel.Source selected() {":
            "    private static final class Drawing {\n"
            f'        static final PackagedInvestigationLevel.Source SOURCE = load("{STEM}", "drawing/");\n'
            "    }\n\n    private static PackagedInvestigationLevel.Source selected() {\n"
            "        if (Boolean.getBoolean(DRAWING_PROPERTY)) return Drawing.SOURCE;",
    }
    for old, new in edits.items():
        if original.count(old) != 1:
            raise ValueError("Use --drawing-jar once shared drawing dispatch is wired")
        original = original.replace(old, new)
    source = output / "MansionNativeLevel.java"
    source.write_text(original, encoding="utf-8", newline="\n")
    classes = output / "dispatch-classes"
    classes.mkdir()
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(base),
                    "-d", str(classes), str(source)], check=True, cwd=ROOT, timeout=180)
    resources = classes / DRAWING
    resources.mkdir(parents=True)
    for name in (STEM + ".glb", STEM + ".hcs2", "source-hashes.tsv"):
        shutil.copyfile(PACKET / name, resources / name)
    archive = output / "blackthorn-drawing-review.jar"
    shutil.copyfile(base, archive)
    subprocess.run([jdk("jar"), "--update", "--file", str(archive), "-C", str(classes), "."],
                   check=True, cwd=ROOT, timeout=180)
    return archive


def verify_bytes(archive, data):
    for path, expected in (data["baseline"] | data["output_sha256"]).items():
        if digest(ROOT / path) != expected:
            raise ValueError(f"Blackthorn source differs from its placement receipt: {path}")
    manifest = PACKET / "source-hashes.tsv"
    expected = dict(row.split("\t") for row in manifest.read_text(encoding="utf-8").splitlines())
    with ZipFile(archive) as game:
        for name, digest_value in expected.items():
            prefix = DRAWING if name.startswith(STEM) else RESOURCE
            if sha256(game.read(f"{prefix}/{name}")).hexdigest() != digest_value:
                raise ValueError(f"Packaged drawing resource mismatch: {name}")
        if game.read(f"{DRAWING}/source-hashes.tsv") != manifest.read_bytes():
            raise ValueError("Packaged drawing manifest differs from its source")
    return expected


def probes(data):
    yield "REMOVED", data["removed_record"]
    for lane in data["door_lanes"]:
        yield "DOOR", lane["id"], lane["a"], lane["b"], lane["axis"], *lane["threshold"]
        for point in lane["points"]:
            yield "ROUTE", lane["id"], *point
    by_name = {placement["name"]: placement for placement in data["placements"]}
    for item in data["placements"]:
        yield "PART", item["parts"][0], *item["at"]
    for face in data["working_faces"]:
        name = face["chair"]
        yield ("CHAIR", name, face["mesh"], *by_name[name]["at"], *face["world_front_xz"], *face["supported_reach_target"])
        for point in face["working_path"]:
            yield "APPROACH", name, *point


def run(archive, output, data):
    sources = output / "source/org/beckenburg"
    sources.mkdir(parents=True)
    for source in (ROOT / "tools/java").glob("*.java"):
        shutil.copyfile(source, sources / source.name)
    classes = output / "verification-classes"
    classes.mkdir()
    preferences = ROOT / "src/test/java/org/beckenburg/VerificationPreferencesFactory.java"
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(archive),
                    "-sourcepath", str(sources.parents[1]), "-d", str(classes),
                    str(sources / "BlackthornDrawingFurnishingReview.java"), str(preferences)],
                   check=True, cwd=ROOT, timeout=180)
    scratch_home = output / "profile"
    scratch_home.mkdir()
    inputs = output / "drawing-probes.tsv"
    inputs.write_bytes(table(probes(data)))
    subprocess.run([jdk("java"), "-ea", "-Xmx2048m", "-Djava.awt.headless=true",
                    "-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory",
                    f"-Duser.home={scratch_home}", "-cp", os.pathsep.join((str(archive), str(classes))),
                    "org.beckenburg.BlackthornDrawingFurnishingReview", str(inputs), str(output)],
                   check=True, cwd=ROOT, timeout=180)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--base-jar", type=Path, help="Use the standard dining archive to make a separate fixture")
    mode.add_argument("--drawing-jar", type=Path, help="Verify the ordinary archive carrying drawing dispatch")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True)
    data = json.loads((PACKET / "placements.json").read_bytes())
    archive = args.drawing_jar.resolve() if args.drawing_jar else isolated(args.base_jar.resolve(), output)
    expected = verify_bytes(archive, data)
    run(archive, output, data)
    proof = {"game_archive_sha256": digest(archive), "resources": expected,
             "placement_receipt_sha256": digest(PACKET / "placements.json"),
             "evidence": {name: digest(output / name) for name in ("drawing-checks.tsv", *CAPTURES)}}
    (output / "receipt.json").write_text(json.dumps(proof, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
