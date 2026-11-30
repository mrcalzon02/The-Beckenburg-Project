"""Summarize whole-process pairs from profile_greywater_furnishings.ps1."""

import argparse
import csv
import hashlib
import json
from pathlib import Path
from statistics import median
from zipfile import ZipFile


PHASE_COUNTS = {
    "cold": 1, "discover": 120, "prime": 120, "motion1": 120, "motion2": 120,
    "still-process": 20, "relocate": 1, "still-cold-store": 20,
}
TIMED_PHASES = {
    "cold": ("cold",), "discovery": ("discover",), "warm_motion": ("motion1", "motion2"),
    "still_processing": ("still-process",), "still_cold_store": ("still-cold-store",),
}
MEDIAN_FIELDS = (
    "cpu_ms", "e2e_ms", "build_ms", "geometry_ms", "gl_issue_ms", "gl_total_ms", "gl_transfer_ms",
    "cpu_alloc", "submitted_triangles", "light_samples", "light_cache_hits", "vertex_reused_bytes",
)
TOTAL_FIELDS = ("vertex_uploaded_bytes", "texture_upload_bytes", "shadow_rays", "invalidated_cells", "gc_ms")
SOURCE_PREFIX = "org/beckenburg/sites/wld-13/"


def percentile(values, fraction):
    values = sorted(values)
    index = (len(values) - 1) * fraction
    lower = int(index)
    upper = min(lower + 1, len(values) - 1)
    return values[lower] + (values[upper] - values[lower]) * (index - lower)


def read_run(path, variant, waiter):
    info = dict(line.split("=", 1) for line in (path / "environment.txt").read_text(encoding="utf-8").splitlines())
    if info["arm"] != variant or info.get("waiter", waiter) != waiter:
        raise ValueError(f"Unexpected map or waiter in {path}")
    with (path / "frames.csv").open(encoding="utf-8", newline="") as stream:
        rows = list(csv.DictReader(stream))
    actual = [(row["mode"], int(row["frame"])) for row in rows]
    expected = [(phase, index) for phase, count in PHASE_COUNTS.items() for index in range(count)]
    if actual != expected:
        raise ValueError(f"Incomplete or reordered camera plan in {path}")
    camera = [[row[field] for field in ("x", "z", "aim_x", "aim_y", "aim_z")] for row in rows]
    return info, rows, camera


def summarize_run(info, rows):
    summary = {("startup", name, "value"): float(info[name]) for name in ("context_ms", "map_build_ms", "collision_triangles")}
    for phase, mode in TIMED_PHASES.items():
        frames = [row for row in rows if row["mode"] in mode]
        for field in MEDIAN_FIELDS:
            values = [float(frame[field]) for frame in frames]
            summary[phase, field, "p50"] = median(values)
            if len(values) > 1 and field.endswith("_ms"):
                summary[phase, field, "p95"] = percentile(values, .95)
        for field in TOTAL_FIELDS:
            summary[phase, field, "sum"] = sum(int(frame[field]) for frame in frames)
    return summary


def asset_hashes(path):
    with ZipFile(path) as archive:
        files = {}
        for name in archive.namelist():
            if name.startswith(SOURCE_PREFIX) and name.endswith((".glb", ".hcs2", "runtime-input.tsv")):
                payload = archive.read(name)
                files[name] = {"bytes": len(payload), "sha256": hashlib.sha256(payload).hexdigest()}
        return files


def file_sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def compare(root, jar, comparison, waiter, pair_count):
    candidate = "baseline-repeat" if comparison == "AA" else "fitted"
    settings = None
    route = None
    identities = {}
    pairs = []
    pair_dirs = root.joinpath("runs").glob("pair-*")
    pair_dirs = sorted(pair_dirs, key=lambda path: int(path.name.removeprefix("pair-")))
    if not pair_dirs or (pair_count is not None and len(pair_dirs) != pair_count):
        raise ValueError("Missing fresh-process pairs")
    for pair in pair_dirs:
        summaries = []
        for arm in ("baseline", candidate):
            info, metrics, camera = read_run(pair / arm, "fitted" if arm == "fitted" else "baseline", waiter)
            machine = {name: info[name] for name in ("gpu", "java", "resolution")}
            if "os" in info:
                machine["os"] = info["os"]
            state = {"revision": info["revision"], "collision_sha256": info["collision_sha"]}
            if identities.setdefault(arm, state) != state:
                raise ValueError(f"Map identity changed across {arm} runs")
            if route is not None and (camera != route or machine != settings):
                raise ValueError(f"Camera or runtime settings differ in {pair / arm}")
            route, settings = camera, machine
            summaries.append(summarize_run(info, metrics))
        pairs.append(summaries)

    same = identities["baseline"] == identities[candidate]
    if same != (comparison == "AA"):
        raise ValueError("The selected map identities do not match the requested comparison")
    files = asset_hashes(jar)
    for arm, state in identities.items():
        directory = "processing/" if arm == "fitted" else ""
        collision = files.get(f"{SOURCE_PREFIX}{directory}greywater-review.hcs2")
        if collision is None or state["collision_sha256"] != collision["sha256"]:
            raise ValueError(f"The {arm} run did not use the matching packaged collision")

    rows = []
    for phase, field, statistic in pairs[0][0]:
        key = phase, field, statistic
        baseline, treatment = zip(*[(first[key], second[key]) for first, second in pairs])
        shifts = [second - first for first, second in zip(baseline, treatment)]
        rows.append({
            "phase": phase, "metric": field, "statistic": statistic,
            "baseline": round(median(baseline), 4), "candidate": round(median(treatment), 4),
            "paired_delta": round(median(shifts), 4), "delta_min": round(min(shifts), 4),
            "delta_max": round(max(shifts), 4), "pairs_lower": sum(delta < 0 for delta in shifts),
            "pairs_higher": sum(delta > 0 for delta in shifts), "pairs_equal": sum(delta == 0 for delta in shifts),
        })
    with (root / "paired-summary.csv").open("w", encoding="utf-8", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)

    provenance = {
        "archive_sha256": file_sha256(jar), "comparison": comparison, "waiter": waiter, "pairs": len(pairs),
        "frames_per_process": len(route), "camera_sha256": hashlib.sha256(json.dumps(route).encode()).hexdigest(),
        "runtime": settings, "arms": identities, "assets": files,
    }
    (root / "provenance.json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf-8")
    print(f"PASS {comparison} with {len(pairs)} matched pairs, {2 * len(pairs) * len(route):,} frames, {waiter} waiter")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--comparison", choices=("AB", "AA"), default="AB")
    parser.add_argument("--waiter", choices=("ordinary", "high-resolution"), required=True)
    parser.add_argument("--pairs", type=int)
    arguments = parser.parse_args()
    compare(arguments.output, arguments.jar, arguments.comparison, arguments.waiter, arguments.pairs)
