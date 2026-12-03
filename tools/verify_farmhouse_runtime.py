"""Verify the measured Hollowmere runtime from a packaged Java 17 game."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

from build_farmhouse_runtime import OUTPUT, ROOT, SOURCE, digest
from verify_northwatch_named import jdk

RESOURCE = "org/beckenburg/sites/farmhouse/"


def verify_archive(jar):
    expected = dict(line.split("\t") for line in (OUTPUT / "source-hashes.tsv")
                    .read_text(encoding="utf-8").splitlines())
    expected["source-hashes.tsv"] = digest(OUTPUT / "source-hashes.tsv")
    with ZipFile(jar) as archive:
        for filename, identity in expected.items():
            source = SOURCE if filename.startswith("measured-architecture.") else OUTPUT
            if digest(source / filename) != identity or sha256(archive.read(RESOURCE + filename)).hexdigest() != identity:
                raise ValueError(f"Packaged Hollowmere resource mismatch: {filename}")
    return expected


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, default=ROOT / "build/beckenburg-game.jar")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    jar, output = args.jar.resolve(), args.output.resolve()
    expected = verify_archive(jar)
    output.mkdir(parents=True)
    sources = output / "source"
    package = sources / "org/beckenburg"
    package.mkdir(parents=True)
    for source in (ROOT / "tools/java").glob("*.java"):
        shutil.copyfile(source, package / source.name)
    preferences = ROOT / "src/test/java/org/beckenburg/VerificationPreferencesFactory.java"
    classes = output / "classes"
    classes.mkdir()
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8",
                    "-cp", str(jar), "-sourcepath", str(sources), "-d", str(classes),
                    str(package / "FarmhouseNativeReview.java"), str(preferences)],
                   cwd=ROOT, timeout=180, check=True)

    home, temporary = output / "home", output / "temp"
    home.mkdir()
    temporary.mkdir()
    classpath = os.pathsep.join((str(jar), str(classes)))
    subprocess.run([jdk("java"), "-ea", "-Xmx2048m", "-Djava.awt.headless=true",
                    "-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory",
                    f"-Duser.home={home}", f"-Djava.io.tmpdir={temporary}", "-cp", classpath,
                    "org.beckenburg.FarmhouseNativeReview", str(output)], cwd=ROOT, timeout=480, check=True)
    case = dict(line.split("\t", 1) for line in (output / "case.tsv").read_text(encoding="utf-8").splitlines()[1:])
    if case["collision_sha256"] != expected["measured-architecture.hcs2"] or not case["absolution"].startswith("PASS ABSOLVED"):
        raise ValueError("The actual case did not settle against the measured Hollowmere geometry")
    receipt = {"jar_sha256": digest(jar), "collision": case["collision_sha256"],
               "runtime_revision": case["named_revision"], "resources": expected, "case": case}
    (output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
