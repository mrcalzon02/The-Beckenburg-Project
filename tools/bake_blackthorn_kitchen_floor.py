"""Bake Blackthorn's measured kitchen floor as a source-only material study."""

import argparse
from array import array
from hashlib import sha256
import json
from math import cos, exp, floor, pi, sin, sqrt
from pathlib import Path
from random import Random
import struct
import zlib

ROOT = Path(__file__).resolve().parents[1]
REBUILD = ROOT / "development/levels/rebuild"
MEASURED = REBUILD / "interior-stair-landing-pass/mansion"
PLACEMENTS = REBUILD / "furnishings/mansion/placements.json"
BOARD = ROOT / "assets/concept-art/v001/04-environments/mansion-environment-original.png"
OUTPUT = REBUILD / "blackthorn-kitchen-floor-pass"
PREVIEW = REBUILD / "previews/blackthorn-kitchen-floor-pass/kitchen-floor-comparison.png"
SIZE = 1024
METRES = 8
TILE = .40
GROUT = .006
TEXELS_PER_METRE = SIZE / METRES
SEED = 1530172
LIGHT = (165, 150, 123)
DARK = (77, 81, 76)


def identity(path):
    return sha256(path.read_bytes()).hexdigest()


def png(rgb, width, height, srgb):
    def chunk(tag, data):
        return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", zlib.crc32(tag + data))

    stride = width * 3
    rows = b"".join(b"\0" + rgb[i:i + stride] for i in range(0, len(rgb), stride))
    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    profile = chunk(b"sRGB", b"\0") if srgb else b""
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + profile + chunk(b"IDAT", zlib.compress(rows, 9)) + chunk(b"IEND", b"")


def bounded(value):
    return max(0.0, min(1.0, value))


def pixel(value):
    return max(0, min(255, round(value)))


def read_plan():
    layout_file = MEASURED / "authored-layout.json"
    layout = json.loads(layout_file.read_bytes())
    construction = json.loads((MEASURED / "construction.json").read_bytes())
    sources = {layout_file: construction["layout_sha256"],
               MEASURED / "interior-stair-landings.glb": construction["glb_sha256"],
               MEASURED / "interior-stair-landings.hcs2": construction["physics_sha256"],
               PLACEMENTS: identity(PLACEMENTS), BOARD: identity(BOARD)}
    for path, expected in sources.items():
        if identity(path) != expected:
            raise ValueError(f"Measured kitchen inputs changed: {path.name}")
    kitchen = next(zone for zone in layout["zones"] if zone["id"] == "kitchen")
    if kitchen["bounds"] != [28, 20, 36, 28] or kitchen["y"] != 0:
        raise ValueError("Kitchen slab differs from the measured texture footprint")
    thresholds = {link["id"]: link["threshold"] for link in layout["links"] if link["id"] in ("L16", "L18", "L19")}
    if thresholds != {"L16": [32, 0, 28], "L18": [36, 0, 24], "L19": [31, 0, 20]}:
        raise ValueError("Kitchen circulation differs from the wear plan")
    placements = json.loads(PLACEMENTS.read_bytes())
    cooking_range = next(row for row in placements["placements"] if row["id"] == "MANSION:kitchen:2:0")
    if cooking_range["floor_y"] != 0 or cooking_range["asset"] != "level_blockout_domestic_kitchen_range":
        raise ValueError("Kitchen range mounting differs from the grime plan")
    return sources, thresholds, cooking_range


def noise_grid(rng, count):
    return [[rng.uniform(-1, 1) for _ in range(count)] for _ in range(count)]


def noise(grid, x, z, scale):
    gx, gz = x * scale, z * scale
    ix, iz = floor(gx), floor(gz)
    fx, fz = gx - ix, gz - iz
    fx, fz = fx * fx * (3 - 2 * fx), fz * fz * (3 - 2 * fz)
    a, b = grid[iz], grid[iz + 1]
    return (a[ix] * (1 - fx) + a[ix + 1] * fx) * (1 - fz) + (b[ix] * (1 - fx) + b[ix + 1] * fx) * fz


def segment(start, end, width, weight):
    sx, sz = start
    dx, dz = end[0] - sx, end[1] - sz
    return sx, sz, dx, dz, 1 / (dx * dx + dz * dz), 1 / (width * width), weight


def traffic_at(x, z, routes):
    value = 0
    for sx, sz, dx, dz, inverse_length, inverse_width, weight in routes:
        rx, rz = x - sx, z - sz
        along = bounded((rx * dx + rz * dz) * inverse_length)
        ox, oz = rx - along * dx, rz - along * dz
        value = max(value, weight * exp(-(ox * ox + oz * oz) * inverse_width))
    return value


def bake(cooking_range):
    rng = Random(SEED)
    large = noise_grid(rng, 16)
    mineral = noise_grid(rng, 82)
    tile_count = round(METRES / TILE)
    tones = [(rng.uniform(-12, 12), rng.uniform(-3, 3), rng.uniform(0, pi * 2)) for _ in range(tile_count ** 2)]
    # Arrival joins the scullery route while pantry traffic bends around the range.
    routes = (segment((4, 8), (4.7, 4.6), .63, .92), segment((4.7, 4.6), (8, 4), .66, 1),
              segment((4.7, 4.6), (3.4, 2.15), .57, .78), segment((3.4, 2.15), (3, 0), .5, .74))
    rx0, rz0, rx1, rz1 = (cooking_range["rect"][0] - 28, cooking_range["rect"][1] - 20,
                          cooking_range["rect"][2] - 28, cooking_range["rect"][3] - 20)
    rgb, clean = bytearray(SIZE * SIZE * 3), bytearray(SIZE * SIZE * 3)
    height = array("f", [0]) * (SIZE * SIZE)
    coords = [(i + .5) / TEXELS_PER_METRE for i in range(SIZE)]
    for row, z in enumerate(coords):
        tz = int(z / TILE)
        fz = z - tz * TILE
        for col, x in enumerate(coords):
            tx = int(x / TILE)
            fx = x - tx * TILE
            corner = min(fx, TILE - fx, fz, TILE - fz)
            macro = noise(large, x, z, 1.6)
            grains = noise(mineral, x, z, 9.7)
            speck = rng.random() - .5
            joint = 1 - bounded((corner - GROUT / 2 + grains * .0015) / .008)
            traffic = traffic_at(x, z, routes)
            wall = min(x, METRES - x, z, METRES - z)
            wall_dust = .62 * exp(-wall * 6.7) * (1 - .85 * traffic) * (.74 + .26 * grains)
            range_dx = max(rx0 - x, 0, x - rx1)
            range_dz = max(rz0 - z, 0, z - rz1)
            grease = .78 * exp(-((range_dx / .38) ** 2 + (range_dz / .48) ** 2)) * (.72 + .28 * macro)
            wet = .27 * exp(-((x - 7.4) / .60) ** 2 - ((z - 4.05) / .70) ** 2) * (.66 + .34 * grains)
            dust = bounded(wall_dust + grease + wet + .075 * joint * (1 - traffic))
            tone, warmth, phase = tones[tz * tile_count + tx]
            vein_position = 8 * fx + 8.5 * fz + phase + .25 * grains + .9 * macro
            vein = (1 - abs(sin(vein_position))) ** 13
            variation = tone + 11.5 * macro + 9 * grains + 10 * vein + speck * 8
            colors = LIGHT if (tz + tx) % 2 == 0 else DARK
            point = row * SIZE + col
            for channel, base in enumerate(colors):
                clear = (base + variation + warmth * (1 - channel)) * (1 - joint) + (51 + channel * -5) * joint
                clean[point * 3 + channel] = pixel(clear)
                polish = traffic * (5.4 + 2.2 * macro) * (1 - joint)
                dirt_color = (58, 47, 35)[channel] + 10 * grains + 6 * speck
                rgb[point * 3 + channel] = pixel((clear + polish) * (1 - dust) + dirt_color * dust)
            height[point] = -.0026 * joint + (grains * .00031 + speck * .00011 + vein * .00013) * (1 - .58 * traffic)

    wear_marks(rgb, height, rng, routes)
    scatter(rgb, height, rng, routes)
    normal = bytearray(len(rgb))
    for row in range(SIZE):
        north, south = max(0, row - 1) * SIZE, min(SIZE - 1, row + 1) * SIZE
        for col in range(SIZE):
            point = row * SIZE + col
            dx = (height[point + (col < SIZE - 1)] - height[point - (col > 0)]) * TEXELS_PER_METRE / 2
            dz = (height[south + col] - height[north + col]) * TEXELS_PER_METRE / 2
            put_normal(normal, point, -dx, -dz, 1)
    return rgb, clean, normal


def wear_marks(rgb, height, rng, routes):
    for sx, sz, dx, dz, _, _, weight in routes:
        length = sqrt(dx * dx + dz * dz)
        for _ in range(round(length * 60)):
            along, shift = rng.random(), rng.gauss(0, .37)
            x = sx + along * dx - shift * dz / length
            z = sz + along * dz + shift * dx / length
            if not (.07 < x < 7.93 and .07 < z < 7.93) or traffic_at(x, z, routes) < .50:
                continue
            col, row = x * TEXELS_PER_METRE, z * TEXELS_PER_METRE
            angle = rng.uniform(-.7, .7)
            u = (dx * cos(angle) - dz * sin(angle)) / length
            v = (dz * cos(angle) + dx * sin(angle)) / length
            count = rng.randint(3, 11)
            strength = rng.uniform(2, 10) * weight
            for step in range(count):
                sample_x, sample_z = int(col + step * u), int(row + step * v)
                if not (0 <= sample_x < SIZE and 0 <= sample_z < SIZE):
                    continue
                point = sample_z * SIZE + sample_x
                opacity = sin(pi * (step + 1) / (count + 1))
                for channel in range(3):
                    rgb[point * 3 + channel] = pixel(rgb[point * 3 + channel] + strength * opacity)
                height[point] -= opacity * .00022


def scatter(rgb, height, rng, routes):
    for _ in range(225):
        side, along, inset = rng.randrange(4), rng.uniform(.08, 7.92), .06 + rng.random() ** 2 * .49
        x, z = ((inset, along), (8 - inset, along), (along, inset), (along, 8 - inset))[side]
        if traffic_at(x, z, routes) > .32:
            continue
        angle = rng.uniform(0, pi * 2)
        long, short = rng.uniform(.008, .042), rng.uniform(.004, .016)
        color = rng.choice(((68, 52, 34), (82, 64, 42), (97, 81, 57), (94, 91, 74)))
        px, pz = x * TEXELS_PER_METRE, z * TEXELS_PER_METRE
        reach = long * TEXELS_PER_METRE + 2
        for row in range(max(0, int(pz - reach)), min(SIZE, int(pz + reach))):
            for col in range(max(0, int(px - reach)), min(SIZE, int(px + reach))):
                ox, oz = (col + .5 - px) / TEXELS_PER_METRE, (row + .5 - pz) / TEXELS_PER_METRE
                u, v = (ox * cos(angle) + oz * sin(angle)) / long, (-ox * sin(angle) + oz * cos(angle)) / short
                shape = abs(u) ** 1.6 + abs(v) ** 1.1
                if shape < 1:
                    point = row * SIZE + col
                    opacity = min(.9, (1 - shape) * 1.9)
                    for channel in range(3):
                        original = rgb[point * 3 + channel]
                        rgb[point * 3 + channel] = pixel(original * (1 - opacity) + color[channel] * opacity)
                    height[point] += opacity * .00085


def put_normal(data, point, x, y, z):
    magnitude = sqrt(x * x + y * y + z * z)
    data[3 * point:3 * point + 3] = bytes(pixel(127.5 * (1 + value / magnitude)) for value in (x, y, z))


def linear(value):
    value /= 255
    return value / 12.92 if value <= .04045 else ((value + .055) / 1.055) ** 2.4


def srgb(value):
    return pixel(255 * (value * 12.92 if value <= .0031308 else 1.055 * value ** (1 / 2.4) - .055))


def mipmap(data, width, normals):
    half = width // 2
    output = bytearray(half * half * 3)
    conversions = [linear(i) for i in range(256)]
    for y in range(half):
        for x in range(half):
            first = (y * 2 * width + x * 2) * 3
            offsets = (first, first + 3, first + width * 3, first + (width + 1) * 3)
            point = y * half + x
            if normals:
                averages = [sum(data[offset + c] for offset in offsets) - 510 for c in range(3)]
                put_normal(output, point, *averages)
            else:
                for channel in range(3):
                    output[point * 3 + channel] = srgb(sum(conversions[data[offset + channel]] for offset in offsets) / 4)
    return output


def extract(data, width, x, y, size):
    return b"".join(data[(row * width + x) * 3:(row * width + x + size) * 3] for row in range(y, y + size))


def mean_albedo_delta(albedo, clean, world_x, world_z, radius):
    middle_x = int((world_x - 28) * TEXELS_PER_METRE)
    middle_z = int((world_z - 20) * TEXELS_PER_METRE)
    span = int(radius * TEXELS_PER_METRE)
    summed, count = 0, 0
    for y in range(middle_z - span, middle_z + span + 1):
        for x in range(middle_x - span, middle_x + span + 1):
            point = (y * SIZE + x) * 3
            summed += .2126 * (albedo[point] - clean[point]) + .7152 * (albedo[point + 1] - clean[point + 1])
            summed += .0722 * (albedo[point + 2] - clean[point + 2])
            count += 1
    return round(summed / count, 3)


def contact_sheet(panels):
    size, margin = 256, 8
    width, height = size * 3 + margin * 4, size * 2 + margin * 3
    board = bytearray((24, 25, 24)) * (width * height)
    for index, panel in enumerate(panels):
        column, row = index % 3, index // 3
        for dy in range(size):
            point = ((margin + row * (size + margin) + dy) * width + margin + column * (size + margin)) * 3
            board[point:point + size * 3] = panel[dy * size * 3:(dy + 1) * size * 3]
    return png(board, width, height, True)


def outputs():
    sources, thresholds, cooking_range = read_plan()
    albedo, clean, normal = bake(cooking_range)
    measurements = {"traffic at X32.7 Z24.6": mean_albedo_delta(albedo, clean, 32.7, 24.6, .27),
                    "range grime at X30.0 Z21.05": mean_albedo_delta(albedo, clean, 30., 21.05, .23),
                    "perimeter at X28.15 Z25.6": mean_albedo_delta(albedo, clean, 28.15, 25.6, .1)}
    if not all(delta * expected_direction > .8 for delta, expected_direction in zip(measurements.values(), (1, -1, -1))):
        raise ValueError("Kitchen samples must show brighter tread wear and darker range and perimeter dirt")
    generated = {OUTPUT / "kitchen-floor-albedo.png": png(albedo, SIZE, SIZE, True),
                 OUTPUT / "kitchen-floor-normal.png": png(normal, SIZE, SIZE, False)}
    mips = {}
    panels = []
    for name, data in (("albedo", albedo), ("normal", normal), ("clean", clean)):
        size = SIZE
        mips[name] = []
        while size > 1:
            data = mipmap(data, size, name == "normal")
            size //= 2
            if name != "clean":
                mips[name].append({"size": size, "rgb_sha256": sha256(data).hexdigest()})
            if size == 256:
                panels.append(data)
    generated[PREVIEW] = contact_sheet([panels[2], panels[0], panels[1], extract(albedo, SIZE, 120, 0, 256),
                                       extract(normal, SIZE, 120, 0, 256), extract(albedo, SIZE, 768, 365, 256)])
    receipt = {"status": "source-only concept candidate", "site": "MANSION", "mesh": "Floor kitchen",
               "footprint_m": {"x": [28, 36], "y": 0, "z": [20, 28]}, "input_sha256": {
                   path.relative_to(ROOT).as_posix(): hashed for path, hashed in sources.items()},
               "material": {"size_px": SIZE, "texels_per_m": TEXELS_PER_METRE, "tile_m": TILE,
                            "tiles_per_axis": round(METRES / TILE), "nominal_grout_m": GROUT,
                            "seed": SEED, "albedo_color_space": "sRGB", "normal_color_space": "linear"},
               "thresholds_world_xyz_m": thresholds, "range_footprint_xz_m": cooking_range["rect"],
               "mean_albedo_luma_delta_from_clean_8bit": measurements,
               "uv_target": {"top_face_only": True, "u": "(world_x - 28) / 8", "v": "(world_z - 20) / 8",
                             "origin": "upper-left at X28, Z20", "wrap": "clamp to edge",
                             "tangent_rgb_axes": ["+X", "+Z", "+Y"], "gltf_tangent_xyzw": [1, 0, 0, -1]},
               "mip_verification": {"albedo": mips["albedo"], "normal": mips["normal"]},
               "output_sha256": {path.relative_to(ROOT).as_posix(): sha256(data).hexdigest() for path, data in generated.items()}}
    generated[OUTPUT / "manifest.json"] = (json.dumps(receipt, indent=2) + "\n").encode("utf-8")
    return generated


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Verify source output without writing")
    args = parser.parse_args()
    for path, data in outputs().items():
        if args.check:
            if path.read_bytes() != data:
                raise ValueError(f"Stale kitchen floor source bake: {path.name}")
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
    print("Verified the Blackthorn kitchen bake" if args.check else "Baked the Blackthorn kitchen material and source comparison")


if __name__ == "__main__":
    main()
