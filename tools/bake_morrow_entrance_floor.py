"""Bake the keeper entrance's floor on its measured 8 m by 12 m footprint."""
import argparse
from array import array
from bisect import bisect_right
import math
from pathlib import Path
import random
import struct
import zlib

WIDTH, HEIGHT = 768, 1152
TEXELS_PER_METRE = 96
ASSETS = Path(__file__).resolve().parents[1] / "assets/runtime/level-textures"


def png(rgb):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

    rows = bytearray()
    for y in range(HEIGHT):
        rows.append(0)
        rows.extend(rgb[y * WIDTH * 3:(y + 1) * WIDTH * 3])
    header = struct.pack(">IIBBBBB", WIDTH, HEIGHT, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")


def grain_board(rng):
    ends = [-rng.uniform(0, 3.2)]
    while ends[-1] < 12:
        ends.append(ends[-1] + rng.uniform(1.85, 4.1))
    return (ends, [rng.uniform(-11, 11) for unused in ends],
            rng.uniform(0, 2 * math.pi), rng.uniform(.025, .17), rng.uniform(0, 12))


def wear_masks(x, z):
    # Surveyed south frame at world X30/Z54 and the cross-room route
    # through both east and west wall openings at world Z48.
    entry_centre = 5.5 + .5 * (z - 6) / 6
    entry = math.exp(-((x - entry_centre) / .72) ** 2) * max(0, min(1, (z - 4.6) / 1.4))
    cross = .83 * math.exp(-((z - 6) / .78) ** 2)
    traffic = max(entry, cross)
    edge = min(x, 8 - x, z, 12 - z)
    eddies = .76 + .16 * math.sin(13.4 * x + 6.1 * z) + .08 * math.cos(8 * z - 2 * x)
    perimeter = .75 * math.exp(-edge * 4.2) * (1 - .8 * traffic) * eddies
    tracked = .58 * math.exp(-((x - 6) / 1.17) ** 2 - ((z - 11.64) / .82) ** 2) * eddies
    heel = 0
    if 8.8 < z < 11.9 and 5.2 < x < 6.45:
        step = round((11.68 - z) / .47)
        centre_x = 5.98 - step * .074 + (.105 if step % 2 else -.105)
        centre_z = 11.68 - step * .47
        shape = ((x - centre_x) / .112) ** 2 + ((z - centre_z) / .164) ** 2
        heel = .26 * max(0, 1 - shape) * (.55 + .45 * abs(math.sin(z * 104))) / (1 + step * .23)
    return traffic, perimeter + tracked + heel


def byte(value):
    return max(0, min(255, round(value)))


def bake():
    rng = random.Random(14001)
    board_edges = [-.11]
    while board_edges[-1] < 8:
        board_edges.append(board_edges[-1] + rng.uniform(.165, .24))
    boards = [grain_board(rng) for unused in board_edges[1:]]
    columns = []
    for column in range(WIDTH):
        x = (column + .5) / TEXELS_PER_METRE
        i = bisect_right(board_edges, x) - 1
        columns.append((x, x - board_edges[i], board_edges[i + 1] - x, boards[i]))
    rgb = bytearray(WIDTH * HEIGHT * 3)
    relief = array("f", [0]) * (WIDTH * HEIGHT)
    for row in range(HEIGHT):
        z = (row + .5) / TEXELS_PER_METRE
        for column, (x, local, other_edge, board) in enumerate(columns):
            ends, tones, phase, knot_x, knot_z = board
            i = bisect_right(ends, z) - 1
            edge = min(local, other_edge, z - ends[i], ends[i + 1] - z)
            seam = 1 - min(1, edge / .010)
            traffic, dirt = wear_masks(x, z)
            dz = z - knot_z
            knot_distance = math.hypot(5.3 * (local - knot_x), dz)
            knot = math.exp(-13 * knot_distance * knot_distance)
            drift = .009 * math.sin(4 * z + phase) + .019 * knot
            grain = (math.sin(235 * (local + drift) + phase) * .67
                     + math.sin(390 * local + 1.3 * z - phase) * .19)
            ring = knot * math.sin(58 * knot_distance + phase)
            fibrous = math.sin(x * 17 + math.sin(z * 8)) * math.cos(z * 11 + local * 52)
            speck = rng.random()
            grit = 1 if dirt > .22 and speck < .035 + dirt * .06 else 0
            # Worn finish exposes brighter wood along the actual circulation.
            value = tones[i] + (9 * grain + 7 * ring) * (1 - .48 * traffic)
            value += 14 * traffic - 54 * seam - 33 * dirt - 11 * grit + fibrous * 3 + (speck - .5) * 4
            pixel = row * WIDTH + column
            rgb[3 * pixel:3 * pixel + 3] = bytes((byte(120 + value), byte(95 + value * .91), byte(72 + value * .82)))
            relief[pixel] = -.0020 * seam + grain * .00031 + ring * .00021 + grit * .00038
    normal = bytearray(len(rgb))
    for row in range(HEIGHT):
        north, south = max(0, row - 1) * WIDTH, min(HEIGHT - 1, row + 1) * WIDTH
        for column in range(WIDTH):
            pixel = row * WIDTH + column
            dx = (relief[pixel + (column < WIDTH - 1)] - relief[pixel - (column > 0)]) * TEXELS_PER_METRE / 2
            dz = (relief[south + column] - relief[north + column]) * TEXELS_PER_METRE / 2
            length = math.sqrt(1 + dx * dx + dz * dz)
            normal[3 * pixel:3 * pixel + 3] = bytes((
                byte(127.5 * (1 - dx / length)), byte(127.5 * (1 + dz / length)), byte(127.5 * (1 + 1 / length))))
    return {"morrow_keeper_entrance_albedo.png": png(rgb), "morrow_keeper_entrance_normal.png": png(normal)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Verify both bakes without writing")
    args = parser.parse_args()
    for name, data in bake().items():
        target = ASSETS / name
        if args.check:
            if target.read_bytes() != data:
                raise SystemExit("Stale floor bake " + name)
        else:
            target.write_bytes(data)
    print("Verified keeper entrance floor bakes" if args.check else "Baked keeper entrance floor albedo and tangent normals")


if __name__ == "__main__":
    main()
