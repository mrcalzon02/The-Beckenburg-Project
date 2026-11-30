"""Verify the cumulative Blackthorn dining packet in a game archive."""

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

PACKET = REBUILD / "blackthorn-dining-furnishing-pass"
STEM = "blackthorn-servants-and-dining"
RESOURCE = "org/beckenburg/sites/mansion"
DINING = RESOURCE + "/dining"
PROPERTY = "beckenburg.review.mansionDiningFurnishings"


def candidate(source, output):
    authored = ROOT / "src/main/java/org/beckenburg/MansionNativeLevel.java"
    original = authored.read_text(encoding="utf-8")
    edits = {
        "    private static final String BINDING": f'    private static final String DINING_PROPERTY = "{PROPERTY}";\n'
                                                   "    private static final String BINDING",
        "|| Boolean.getBoolean(SERVANTS_PROPERTY);": "|| Boolean.getBoolean(SERVANTS_PROPERTY)\n"
                                                     "            || Boolean.getBoolean(DINING_PROPERTY);",
        "    private static PackagedInvestigationLevel.Source selected() {":
            "    private static final class Dining {\n"
            f'        static final PackagedInvestigationLevel.Source SOURCE = load("{STEM}", "dining/");\n'
            "    }\n\n    private static PackagedInvestigationLevel.Source selected() {\n"
            "        if (Boolean.getBoolean(DINING_PROPERTY)) return Dining.SOURCE;",
    }
    for old, new in edits.items():
        if original.count(old) != 1:
            raise ValueError("Use --dining-jar once the normal selector incorporates this derivative")
        original = original.replace(old, new)
    temporary = output / authored.name
    temporary.write_text(original, encoding="utf-8", newline="\n")
    classes = output / "dispatch-classes"
    classes.mkdir()
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(source),
                    "-d", str(classes), str(temporary)], check=True, cwd=ROOT, timeout=180)
    resources = classes / DINING
    resources.mkdir(parents=True)
    for name in (STEM + ".glb", STEM + ".hcs2", "source-hashes.tsv"):
        shutil.copyfile(PACKET / name, resources / name)
    archive = output / "blackthorn-dining-review.jar"
    shutil.copyfile(source, archive)
    subprocess.run([jdk("jar"), "--update", "--file", str(archive), "-C", str(classes), "."],
                   check=True, cwd=ROOT, timeout=180)
    return archive


def verify_bytes(archive, data):
    for relative, expected in (data["baseline"] | data["output_sha256"]).items():
        if digest(ROOT / relative) != expected:
            raise ValueError(f"Dining source differs from its receipt: {relative}")
    manifest = PACKET / "source-hashes.tsv"
    expected = dict(row.split("\t") for row in manifest.read_text(encoding="utf-8").splitlines())
    with ZipFile(archive) as game:
        for name, identity in expected.items():
            prefix = DINING if name.startswith(STEM) else RESOURCE
            if sha256(game.read(f"{prefix}/{name}")).hexdigest() != identity:
                raise ValueError(f"Packaged dining resource mismatch: {name}")
        if game.read(f"{DINING}/source-hashes.tsv") != manifest.read_bytes():
            raise ValueError("Packaged dining manifest differs from its source")
    return expected


def probes(data):
    for link in data["door_lanes"]:
        yield "DOOR", link["id"], link["a"], link["b"], link["axis"], *link["threshold"]
        for position in link["points"]:
            yield "PATH", link["id"], *position
    by_name = {entry["name"]: entry for entry in data["placements"]}
    for chair in data["chair_fronts"]:
        name = chair["name"]
        yield "CHAIR", name, chair["mesh"], *by_name[name]["at"], *chair["front_world_xz"], *by_name[f"table {chair['target_table']}"]["at"]
    for name, route in data["chair_approaches"].items():
        for position in route:
            yield "CHAIRPATH", name, *position
    for index, drawer in enumerate(data["sideboard_drawers"], 1):
        yield "DRAWER", index, *drawer["stance"], *drawer["first_hit"]
    for entry in data["placements"]:
        for part in entry["parts"]:
            yield "PART", part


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
                    str(sources / "BlackthornDiningFurnishingReview.java"), str(preferences)],
                   check=True, cwd=ROOT, timeout=180)
    scratch_home = output / "profile"
    scratch_home.mkdir()
    inputs = output / "dining-probes.tsv"
    inputs.write_bytes(table(probes(data)))
    subprocess.run([jdk("java"), "-ea", "-Xmx2048m", "-Djava.awt.headless=true",
                    "-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory",
                    f"-Duser.home={scratch_home}", "-cp", os.pathsep.join((str(archive), str(classes))),
                    "org.beckenburg.BlackthornDiningFurnishingReview", str(inputs), str(output)],
                   check=True, cwd=ROOT, timeout=180)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    options = parser.add_mutually_exclusive_group(required=True)
    options.add_argument("--base-jar", type=Path, help="Create an isolated review alongside the committed servants option")
    options.add_argument("--dining-jar", type=Path, help="Verify an archive with the ordinary dining option")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True)
    data = json.loads((PACKET / "placements.json").read_bytes())
    archive = args.dining_jar.resolve() if args.dining_jar else candidate(args.base_jar.resolve(), output)
    resources = verify_bytes(archive, data)
    run(archive, output, data)
    proof = {"game_archive_sha256": digest(archive), "resources": resources,
             "placement_receipt_sha256": digest(PACKET / "placements.json"),
             "evidence": {name: digest(output / name) for name in
                          ("dining-checks.tsv", "blackthorn-dining-original.png", "blackthorn-dining-furnished.png",
                           "blackthorn-dining-work-aisle-original.png", "blackthorn-dining-work-aisle-furnished.png")}}
    (output / "receipt.json").write_text(json.dumps(proof, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
