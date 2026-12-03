"""Verify Greywater directly from the ordinary software or OpenGL archive."""
import argparse
import os
from pathlib import Path
import subprocess
from zipfile import ZipFile

from verify_mine_investigation import CLASSES
from verify_northwatch_named import jdk

ROOT = Path(__file__).resolve().parents[1]
STAGE = ROOT / "development/levels/rebuild/greywater-native-pass"
BUILD = ROOT / "build/greywater-package-review"
MEMBERS = ("greywater-review.glb", "greywater-review.hcs2", "runtime-input.tsv", "door-schedule.tsv")


def main():
    parser = argparse.ArgumentParser()
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--gpu", action="store_true")
    modes.add_argument("--case", action="store_true")
    parser.add_argument("--processing", action="store_true", help="Select the fitted processing and cold-store review")
    args = parser.parse_args()
    archive = ROOT / ("gpu-client/target/BeckenburgGPU.jar" if args.gpu else "build/beckenburg-game.jar")
    stage = STAGE.with_name("greywater-processing-furnishing-pass") if args.processing else STAGE
    prefix = "org/beckenburg/sites/wld-13/" + ("processing/" if args.processing else "")
    build = BUILD / "processing" if args.processing else BUILD
    with ZipFile(archive) as package:
        for name in MEMBERS:
            if package.read(prefix + name) != (stage / name).read_bytes():
                raise RuntimeError(f"Archive contains a different Greywater payload: {name}")
    print("PASS four exact Greywater archive payloads", flush=True)

    mode = "case" if args.case else "opengl" if args.gpu else "software"
    classes = build / mode / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    main_class = "GreywaterInvestigationReview" if args.case else "GreywaterNativeReview"
    dependencies = (*(name for name in CLASSES if name != "MineInvestigationReview"), main_class)
    sources = [str(ROOT / "tools/java" / (name + ".java")) for name in dependencies]
    subprocess.run([jdk("javac"), "--release", "17", "-encoding", "UTF-8", "-cp",
                    str(archive), "-d", str(classes), *sources], cwd=ROOT, check=True)
    cp = os.pathsep.join(map(str, (archive, classes)))
    cmd = [jdk("java"), "-Djava.awt.headless=true", "-Xmx3g"]
    if args.processing:
        cmd.append("-Dbeckenburg.review.greywaterProcessingFurnishings=true")
    if args.gpu and os.name == "nt":
        native = ROOT / ".lwjgl/3.3.3+5/x64"
        if native.is_dir():
            cmd.append("-Dorg.lwjgl.librarypath=" + str(native))
    output = build / ("case.tsv" if args.case else "opengl" if args.gpu else "software")
    if args.case:
        output.unlink(missing_ok=True)
    cmd.extend(["-cp", cp, "org.beckenburg." + main_class, str(output)])
    if args.gpu:
        cmd.append("--gpu")
    subprocess.run(cmd, cwd=ROOT, check=True, timeout=660)


if __name__ == "__main__":
    main()
