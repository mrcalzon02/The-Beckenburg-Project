"""Exercise ordinary Blackthorn dispatch for a packaged or isolated review archive."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

from build_mansion_runtime import OUTPUT, schedules
from verify_blackthorn_doors import PACKET, ROOT, SOURCE, STEM, digest
from verify_northwatch_named import jdk

RESOURCE = "org/beckenburg/sites/mansion"


def native_files():
    schedule = schedules()
    resources = {name: OUTPUT / name for name in schedule}
    resources.update({name: SOURCE / name for name in (STEM + ".glb", STEM + ".hcs2")})
    resources["door-schedule.tsv"] = PACKET / "door-schedule.tsv"
    for name, required in schedule.items():
        if resources[name].read_bytes() != required:
            raise ValueError(f"Blackthorn's source schedule must be regenerated: {name}")
    return resources


def isolate(base, output, resources):
    source = ROOT / "src/main/java/org/beckenburg"
    temp = output / "dispatch-source/org/beckenburg"
    temp.mkdir(parents=True)
    home = output / "dispatch-classes"
    home.mkdir()
    hooks = {
        "HouseMap.java": ("            case FARMHOUSE -> FarmhouseNativeLevel.sceneFor(definition);",
                          "\n            case MANSION -> MansionNativeLevel.sceneFor(definition);"),
        "LevelPlans.java": ("            return LevelAuthoringSession.apply(site,source,FarmhouseNativeLevel::definition);",
                           "\n        if(site==HouseMap.Site.MANSION&&MansionNativeLevel.reviewEnabled())\n"
                           "            return LevelAuthoringSession.apply(site,source,MansionNativeLevel::definition);"),
    }
    for filename, (anchor, append) in hooks.items():
        text = (source / filename).read_text(encoding="utf-8")
        if text.count(anchor) != 1 or ("MansionNativeLevel" in text and anchor + append not in text):
            raise ValueError(f"Isolated Blackthorn hook location changed in {filename}")
        if anchor + append not in text:
            text = text.replace(anchor, anchor + append)
        (temp / filename).write_text(text, encoding="utf-8")
    shutil.copyfile(source / "MansionNativeLevel.java", temp / "MansionNativeLevel.java")
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(base), "-d", str(home),
                    *(str(temp / name) for name in (*hooks, "MansionNativeLevel.java"))], cwd=ROOT, timeout=180, check=True)
    package = home / RESOURCE
    package.mkdir(parents=True)
    for name, path in resources.items():
        shutil.copyfile(path, package / name)
    jar = output / "beckenburg-mansion-review.jar"
    shutil.copyfile(base, jar)
    subprocess.run([jdk("jar"), "--update", "--file", str(jar), "-C", str(home), "."], cwd=ROOT, timeout=180, check=True)
    return jar


def review(jar, output, resources):
    expected = {name: digest(path) for name, path in resources.items()}
    with ZipFile(jar) as archive:
        for name, identity in expected.items():
            if sha256(archive.read(f"{RESOURCE}/{name}")).hexdigest() != identity:
                raise ValueError(f"Packaged Blackthorn resource mismatch: {name}")
    sources = output / "source/org/beckenburg"
    sources.mkdir(parents=True)
    for source in (ROOT / "tools/java").glob("*.java"):
        shutil.copyfile(source, sources / source.name)
    preferences = ROOT / "src/test/java/org/beckenburg/VerificationPreferencesFactory.java"
    classes = output / "classes"
    classes.mkdir()
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp", str(jar),
                    "-sourcepath", str(sources.parents[1]), "-d", str(classes),
                    str(sources / "MansionNativeReview.java"), str(preferences)], cwd=ROOT, timeout=180, check=True)
    home, temp = output / "home", output / "temp"
    home.mkdir()
    temp.mkdir()
    subprocess.run([jdk("java"), "-ea", "-Xmx2048m", "-Djava.awt.headless=true",
                    "-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory",
                    f"-Duser.home={home}", f"-Djava.io.tmpdir={temp}", "-cp", os.pathsep.join((str(jar), str(classes))),
                    "org.beckenburg.MansionNativeReview", str(output)], cwd=ROOT, timeout=300, check=True)
    case = dict(line.split("\t", 1) for line in (output / "case.tsv").read_text(encoding="utf-8").splitlines()[1:])
    if case["collision_sha256"] != expected[STEM + ".hcs2"] or not case["lan_arrival"].startswith("PASS"):
        raise ValueError("The real TCP case did not mount the measured Blackthorn geometry")
    evidence = {name: digest(output / name) for name in ("case.tsv", "context-routes.tsv", "blackthorn-native-arrival.png")}
    receipt = {"jar_sha256": digest(jar), "resources": expected, "evidence": evidence, "case": case}
    (output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8", newline="\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    archive = parser.add_mutually_exclusive_group(required=True)
    archive.add_argument("--base-jar", type=Path, help="Create and test temporary dispatch hooks over this package")
    archive.add_argument("--jar", type=Path, help="Verify an archive that already contains Blackthorn review dispatch")
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    resources = native_files()
    output = args.output.resolve()
    output.mkdir(parents=True)
    jar = args.jar.resolve() if args.jar else isolate(args.base_jar.resolve(), output, resources)
    review(jar, output, resources)


if __name__ == "__main__":
    main()
