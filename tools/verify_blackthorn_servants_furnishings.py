"""Compare existing and furnished Blackthorn in two isolated game archives."""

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

PACKET = REBUILD / "blackthorn-servants-furnishing-pass"
STEM = "blackthorn-servants-furnishings"
RESOURCE = "org/beckenburg/sites/mansion"
DERIVATIVE = f"{RESOURCE}/servants"
PROPERTY = "beckenburg.review.mansionServantsFurnishings"


def checked_archive(base, temporary, manifest, furnished):
    folder = temporary / "modeled-stages"
    folder.mkdir()
    for suffix in ("glb", "hcs2", "blend"):
        name = f"{STEM}.{suffix}"
        path = PACKET / name
        if digest(path) != manifest["output_sha256"][path.relative_to(ROOT).as_posix()]:
            raise ValueError(f"Source/export mismatch in {name}")
    pinned = dict(row.split("\t") for row in (PACKET / "source-hashes.tsv").read_text(encoding="utf-8").splitlines())
    with ZipFile(base) as archive:
        for name, expected in pinned.items():
            if name.startswith(STEM):
                actual = digest(PACKET / name)
            else:
                actual = sha256(archive.read(f"{RESOURCE}/{name}")).hexdigest()
            if actual != expected:
                raise ValueError(f"Existing or furnished resource differs from expected bytes: {name}")

    fitted = furnished
    if fitted is None:
        source = ROOT / "src/main/java/org/beckenburg"
        subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(base), "-d", str(folder),
                        str(source / "MansionNativeLevel.java"), str(source / "PackagedInvestigationLevel.java")],
                       check=True, cwd=ROOT, timeout=180)
        resource = folder / DERIVATIVE
        resource.mkdir(parents=True)
        for name in (f"{STEM}.glb", f"{STEM}.hcs2", "source-hashes.tsv"):
            shutil.copyfile(PACKET / name, resource / name)
        fitted = temporary / "beckenburg-servants-furnishing-proof.jar"
        shutil.copyfile(base, fitted)
        subprocess.run([jdk("jar"), "--update", "--file", str(fitted), "-C", str(folder), "."],
                       check=True, cwd=ROOT, timeout=180)
    with ZipFile(fitted) as archive:
        if any(sha256(archive.read(f"{DERIVATIVE if name.startswith(STEM) else RESOURCE}/{name}")).hexdigest() != expected
               for name, expected in pinned.items()):
            raise ValueError("A furnished package resource changed")
        if sha256(archive.read(f"{DERIVATIVE}/source-hashes.tsv")).hexdigest() != digest(PACKET / "source-hashes.tsv"):
            raise ValueError("The fitted derivative manifest changed bytes")
    return fitted


def run(base, output, furnished, manifest):
    sources = output / "source/org/beckenburg"
    sources.mkdir(parents=True)
    for source in (ROOT / "tools/java").glob("*.java"):
        shutil.copyfile(source, sources / source.name)
    preferences = ROOT / "src/test/java/org/beckenburg/VerificationPreferencesFactory.java"
    classes = output / "classes"
    classes.mkdir()
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(base),
                    "-sourcepath", str(sources.parents[1]), "-d", str(classes),
                    str(sources / "BlackthornServantsFurnishingReview.java"), str(preferences)],
                   check=True, cwd=ROOT, timeout=180)
    expected = [("PART", part) for item in manifest["placements"] for part in item["parts"]]
    expected.extend(("BODY", item["name"], *item["at"]) for item in manifest["placements"] if item["at"][1] == 0)
    expected.extend(("ROUTE", name, *position) for name, route in manifest["measured_circulation"].items() for position in route)
    expected.extend(("FACE", entry["asset"], entry["feature"], entry["room"], *entry["approach_at"],
                     *entry["facing_world_xz"], *entry["first_mesh_hit"]) for entry in manifest["working_faces"])
    inputs = output / "furnishing-probes.tsv"
    inputs.write_bytes(table(expected))
    for archive, mode in ((base, "original"), (furnished, "furnished")):
        report = output / mode
        scratch_home = report / "sandbox-home"
        scratch_home.mkdir(parents=True)
        subprocess.run([jdk("java"), "-ea", "-Xmx2048m", "-Djava.awt.headless=true",
                        "-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory",
                        f"-D{PROPERTY}={str(mode == 'furnished').lower()}",
                        f"-Duser.home={scratch_home}", "-cp", os.pathsep.join((str(archive), str(classes))),
                        "org.beckenburg.BlackthornServantsFurnishingReview", str(inputs), str(output), mode],
                       check=True, cwd=ROOT, timeout=180)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-jar", type=Path, required=True)
    parser.add_argument("--furnished-jar", type=Path, help="Verify an ordinary package containing the furnished review")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    output, base = args.output.resolve(), args.base_jar.resolve()
    output.mkdir(parents=True)
    manifest = json.loads((PACKET / "placements.json").read_bytes())
    fitted = checked_archive(base, output, manifest, args.furnished_jar.resolve() if args.furnished_jar else None)
    run(base, output, fitted, manifest)
    proof = {"base_archive_sha256": digest(base), "furnished_archive_sha256": digest(fitted),
             "placement_receipt_sha256": digest(PACKET / "placements.json"),
             "results": {mode: {p.name: digest(p) for p in sorted((output / mode).iterdir()) if p.is_file()}
                         for mode in ("original", "furnished")}}
    (output / "receipt.json").write_text(json.dumps(proof, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
