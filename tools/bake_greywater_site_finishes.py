"""Bake Greywater's industrial wet routes and architectural finishes over the signed fitting."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import re
import shutil
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from bake_blackthorn_kitchen_floor import png
from bind_site_finishes import Projection, bind

SOURCE = ROOT / 'development/levels/rebuild/greywater-processing-furnishing-pass'
STEM = 'greywater-review'
PREFIX = 'Beckenburg site finish / Greywater / '
PROCESS = 'damp processing quarry tile'
COLD = 'cold receiving blue tile'
WET = 'wash and steam red quarry tile'
BLOCK = 'salt-green painted factory block'
GLAZE = 'cold and wash enamel brick'
ROOF = 'staggered graphite slate'
YARD = 'weathered loading concrete'
WOOD = 'salt-dried crew and gallery pine'
CEILING = 'ivory salt-marked ceiling'
FLOORS = {'Cannery continuous processing ground floor': PROCESS, 'Floor cold': COLD,
          'Floor boiler': WET, 'Floor wash': WET, 'Floor office': WOOD, 'Floor stores': WOOD,
          'Floor bunk': WOOD, 'Floor mess': WOOD}
WALL = re.compile(r'^(?:WLD-13 clean |Header |(?:Opened stair shell )?Wall )'
                  r'(processing|cold|boiler|wash|office|stores|mess|bunk|gallery)\b')
ROOF_NODE = re.compile(r'(processing-hall|cold-store|boiler-and-wash|office-and-stores|crew-mess-and-bunks) roof (west|east|north|south)$')
SEED = 8026319


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def sample_grid(bounds, size):
    x0, z0, x1, z1 = bounds
    width, height = size
    dx, dz = (x1 - x0) / width, (z1 - z0) / height
    x, z = np.meshgrid(x0 + (np.arange(width) + .5) * dx, z0 + (np.arange(height) + .5) * dz)
    return x, z, dx, dz


def mix(a, b, alpha):
    alpha = np.asarray(alpha)[..., None]
    return a * (1 - alpha) + b * alpha


def field(u, v, frequency, rng):
    grid = rng.uniform(-.5, .5, (frequency, frequency))
    a, b = np.floor(u * frequency).astype(int), np.floor(v * frequency).astype(int)
    fx, fy = (u * frequency) % 1, (v * frequency) % 1
    fx, fy = fx**2 * (3 - 2 * fx), fy**2 * (3 - 2 * fy)
    x, y = a % frequency, b % frequency
    x1, y1 = (x + 1) % frequency, (y + 1) % frequency
    lo = (1 - fx) * grid[y, x] + fx * grid[y, x1]
    hi = (1 - fx) * grid[y1, x] + fx * grid[y1, x1]
    return lo * (1 - fy) + hi * fy


def segment(x, z, path):
    closest = np.full(x.shape, 1e8)
    for (ax, az), (bx, bz) in zip(path, path[1:]):
        dx, dz = bx - ax, bz - az
        if dx * dx + dz * dz < 1e-8:
            continue
        t = np.clip(((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz), 0, 1)
        closest = np.minimum(closest, np.hypot(x - ax - t * dx, z - az - t * dz))
    return closest


def file_pair(name, image, height, dx, dz, repeat, texture_dir):
    if repeat:
        hu = (np.roll(height, -1, axis=1) - np.roll(height, 1, axis=1)) / (2 * dx)
        hv = (np.roll(height, -1, axis=0) - np.roll(height, 1, axis=0)) / (2 * dz)
    else:
        hv, hu = np.gradient(height, dz, dx)
    normal = np.dstack((-hu, -hv, np.ones_like(hu)))
    normal /= np.linalg.norm(normal, axis=2, keepdims=True)
    albedo = np.round(np.clip(image, 0, 254) / 2).astype(np.uint8) * 2
    relief = np.clip(np.round(normal * 127 + 128), 0, 255).astype(np.uint8)
    h, w = height.shape
    albedo_png = png(albedo.tobytes(), w, h, True)
    normal_png = png(relief.tobytes(), w, h, False)
    slug = re.sub(r'[^a-z0-9]+', '-', name.lower()).strip('-')
    aname, nname = slug + '-albedo.png', slug + '-normal.png'
    (texture_dir / aname).write_bytes(albedo_png)
    (texture_dir / nname).write_bytes(normal_png)
    info = {'width': w, 'height': h, 'repeat': repeat, 'world_texel_metres': [dx, dz],
            'albedo': {'file': aname, 'sha256': sha256(albedo_png).hexdigest()},
            'normal': {'file': nname, 'sha256': sha256(normal_png).hexdigest()},
            'normal_tilt_fraction': float(np.mean(np.abs(hu) + np.abs(hv) > .015))}
    return (albedo_png, normal_png, repeat), info


def joints(x, z, tile_x, tile_z, width, pixel):
    column, row = x / tile_x, z / tile_z
    dx = np.minimum(column % 1, 1 - column % 1) * tile_x
    dz = np.minimum(row % 1, 1 - row % 1) * tile_z
    grout = np.clip((width + pixel * .4 - np.minimum(dx, dz)) / pixel, 0, 1)
    pattern = (np.sin(np.floor(row) * 14.812 + np.floor(column) * 5.896) + 1) * .5
    return grout, pattern


def floor_atlas(room, size, routes, stations, rng):
    x0, z0, x1, z1 = room
    x, z, dx, dz = sample_grid(room, size)
    u, v = (x - x0) / (x1 - x0), (z - z0) / (z1 - z0)
    is_processing = x0 < 48
    field1 = field(u, v, 11, rng)
    field2 = field(u, v, 67, rng)
    field3 = field(u, v, 173, rng)
    tile = (.31, .31) if is_processing else (.28, .30)
    grout, block = joints(x, z, *tile, .013, max(dx, dz))
    colors = ((106, 91, 75), (152, 132, 109), (92, 72, 53)) if is_processing else ((73, 93, 99), (129, 146, 147), (64, 78, 81))
    shade = np.clip(.50 + block * .29 + field1 * .35 + field2 * .17, 0, 1)
    color = mix(np.array(colors[0]), np.array(colors[1]), shade)
    color = mix(color, np.array(colors[2]), grout * .64)
    margin = np.minimum.reduce((x - x0, x1 - x, z - z0, z1 - z))
    edge = np.exp(-np.abs(margin) * 1.7)
    stain = np.zeros_like(x)
    for label, width in ((('rinse', .71), ('conveyor operator', .53), ('processing switch', .62)) if is_processing
                         else (('L06', .60), ('cold intake', .70), ('cold refuge', .55))):
        wear = np.exp(-(segment(x, z, routes[label]) / width)**2)
        stain = np.maximum(stain, wear * (.65 + .55 * field1))
    for station in stations:
        if station['work_area'] not in (('processing',) if is_processing else ('cold',)):
            continue
        (lo_x, _, lo_z), (hi_x, _, hi_z) = station['bounds']
        gap = np.hypot(np.maximum.reduce((lo_x - x, x - hi_x, np.zeros_like(x))),
                       np.maximum.reduce((lo_z - z, z - hi_z, np.zeros_like(x))))
        stain = np.maximum(stain, np.exp(-gap / .4) * (.45 + field2 * .4))
    color *= 1 - (.16 * stain + .12 * edge)[..., None]
    color += (field3 * 9 + field2 * 5)[..., None]
    paint = np.zeros_like(x)
    if is_processing:
        # Retain a weak work-bay edge beside the measured conveyor and seamer.
        # Door approaches and the route around the protection circle stay clear.
        side = np.abs(x - 41.24) < .055
        ends = (z > 40.50) & (z < 47.10)
        paint = side * ends * np.clip(.52 + field2 * .9 + field3 * .6 - stain * .35, 0, .72)
        color = mix(color, np.array((174, 139, 60)), paint)
    surface = -.0028 * grout + .0009 * field3 + .0018 * field2
    return color, surface, dx, dz, {'wet_texels': int(np.count_nonzero(stain > .27)),
        'paint_texels': int(np.count_nonzero(paint > .10)), 'bounds_xz_metres': room}


def repeat_surface(name, size, width, rise, rng):
    u, v, _, _ = sample_grid((0, 0, 1, 1), (size, size))
    x, z = u * width, v * rise
    macro, grit, fine = (field(u, v, n, rng) for n in (7, 37, 119))
    color = None
    if name == BLOCK:
        row = np.floor(z / .20)
        joint, tone = joints(x + (row % 2) * .20, z, .40, .20, .012, max(width, rise) / size)
        paint = np.clip((1.38 - z) * 40 + 2 * grit, 0, 1)
        base = mix(np.array((153, 158, 145)), np.array((83, 112, 98)), paint * (.8 + macro * .25))
        color = base * (1 + .06 * (tone - .5) + .17 * macro + .045 * fine)[..., None]
        color *= (1 - joint * .16)[..., None]
        streak = np.exp(-z*.82) * np.maximum(0, field(u, v*.39, 21, rng))
        color = mix(color, np.array((103, 96, 72)), streak*.33)
        height = .0016 * fine + .0024 * grit - .004 * joint
    elif name == GLAZE:
        joint, tone = joints(x, z, .20, .15, .009, max(width, rise) / size)
        band = np.clip(1 - np.abs(z - .875) * 14, 0, 1)
        base = mix(np.array((171, 184, 176)), np.array((84, 132, 124)), band * (.82 + macro * .13))
        color = base * (1 + .08 * (tone - .5) + .10 * macro + .035 * fine)[..., None]
        color *= (1 - joint * .27 - (z < .35) * (.05 + .05 * macro))[..., None]
        height = .00075 * fine + .0014 * grit - .0046 * joint
    elif name == WET:
        joint, tone = joints(x, z, .30, .30, .012, max(width, rise) / size)
        damp = np.clip(.30 + .47 * macro + .18 * grit, .06, .58)
        color = mix(np.array((96, 69, 57)), np.array((143, 102, 78)), np.clip(.46 + .36 * tone + .23 * grit, 0, 1))
        color *= (1 - .27 * joint - .23 * damp)[..., None]
        color += (5 * fine)[..., None]
        height = .0011 * fine + .003 * grit - .0045 * joint
    elif name == ROOF:
        course = z / .30
        row = np.floor(course)
        joint, tone = joints(x + (row % 2) * .1666666667, z, .3333333333, .30, .010, max(width, rise) / size)
        overlap = np.exp(-(course % 1) * 18)
        color = mix(np.array((55, 64, 75)), np.array((95, 113, 122)), np.clip(.32 + .43 * tone + .26 * macro, 0, 1))
        color *= (1 - .18 * joint - .12 * overlap)[..., None]
        color += (7 * fine + 9 * grit)[..., None]
        height = .0042 * overlap - .004 * joint + .0015 * fine + .0021 * grit
    elif name == WOOD:
        row = np.floor(x / .20)
        joint, tone = joints(x, z + (row % 3) * .60, .20, 1.80, .009, max(width, rise) / size)
        fibres = field(u*7, v*.45, 49, rng)
        color = mix(np.array((83, 64, 48)), np.array((159, 129, 89)), np.clip(.46 + .33 * tone + .16 * macro, 0, 1))
        color *= (1 + fibres*.14 - .24 * joint)[..., None]
        height = .0016 * fibres + .0007 * fine - .006 * joint
    elif name == YARD:
        joint, tone = joints(x, z, 2.4, 2.4, .020, max(width, rise) / size)
        dark = np.clip(.28 + macro*.8 + grit*.30,.05,.74)
        color = mix(np.array((86, 93, 92)), np.array((128, 137, 135)), .20 + .45 * tone)
        color *= (1 - dark*.25 - .22*joint)[..., None]
        color += (17 * fine + 13 * grit)[..., None]
        height = .005 * grit + .004 * fine - .006 * joint
    elif name == CEILING:
        dark = np.clip(.14 + .52 * macro + .16 * grit, .02, .4)
        color = mix(np.array((176, 177, 156)), np.array((126, 129, 111)), dark)
        color += (5 * fine)[...,None]
        height = .002 * grit + .001 * fine
    return color, height


def build(output):
    output.mkdir(parents=True, exist_ok=True)
    images = output / 'textures'
    images.mkdir(exist_ok=True)
    source_model = SOURCE / f'{STEM}.glb'
    collision = SOURCE / f'{STEM}.hcs2'
    source_schedule = (SOURCE / 'runtime-input.tsv').read_bytes().splitlines(keepends=True)
    _, source_hash, collision_hash = source_schedule[0].decode().strip().split('\t')
    assert digest(source_model) == source_hash and digest(collision) == collision_hash
    rooms = {}
    for row in source_schedule:
        fields = row.decode().rstrip().split('\t')
        if fields[0] == 'ROOM': rooms[fields[1]] = tuple(map(float, fields[3:7]))
    routes = {}
    for line in (SOURCE / 'routes.tsv').read_text(encoding='utf-8').splitlines():
        name, *points = line.split('\t')
        routes[name] = [(float(point.split(',')[0]), float(point.split(',')[2])) for point in points]
    stations = json.loads((SOURCE / 'placements.json').read_bytes())['placements']
    assets, descriptions = {}, {}
    sizes = {PROCESS: (1024, 1280), COLD: (640, 720)}
    for index, (name, room) in enumerate(((PROCESS, 'processing'), (COLD, 'cold'))):
        pixels, height, dx, dz, wear = floor_atlas(rooms[room], sizes[name], routes, stations, np.random.default_rng(SEED + index))
        assets[PREFIX + name], descriptions[name] = file_pair(name, pixels, height, dx, dz, False, images)
        descriptions[name]['route_wear'] = wear
    repeating = {WET: (384, 2.4, 2.4), BLOCK: (512, 4, 6), GLAZE: (384, 2.4, 3),
                 ROOF: (512, 4, 3.6), WOOD: (384, 2.4, 3.6), YARD: (384, 2.4, 2.4), CEILING: (256, 3, 3)}
    for index, (name, (size, width, rise)) in enumerate(repeating.items(), 2):
        image, height = repeat_surface(name, size, width, rise, np.random.default_rng(SEED + index))
        assets[PREFIX + name], descriptions[name] = file_pair(name, image, height, width / size, rise / size, True, images)

    def select(node, material, center, normal):
        x, y, z = center
        nx, ny, nz = normal
        if ny > .94:
            name = FLOORS.get(node)
            if 'Floor gallery' in node or 'gallery floor region' in node:
                name = WOOD
            if name in (PROCESS, COLD):
                x0, z0, x1, z1 = rooms['processing' if name == PROCESS else 'cold']
                return Projection(PREFIX + name, (1/(x1-x0),0,0), (0,0,1/(z1-z0)), (-x0/(x1-x0),-z0/(z1-z0)))
            if name == WET:
                return Projection(PREFIX + WET, (1/2.4,0,0), (0,0,1/2.4))
            if name == WOOD:
                return Projection(PREFIX + WOOD, (1/2.4,0,0), (0,0,1/3.6))
            if material == 'WLD-13 courtyard concrete' and 'structural surface' in node:
                return Projection(PREFIX + YARD, (1/2.4,0,0), (0,0,1/2.4))
        if ny > .72 and ROOF_NODE.fullmatch(node):
            # Align the first UV axis with the ridge and the second with the slope.
            ridge = (0,0,1/4) if abs(nx) >= abs(nz) else (1/4,0,0)
            slope = (np.copysign(1, nx)/(ny*3.6),0,0) if abs(nx) >= abs(nz) else (0,0,np.copysign(1, nz)/(ny*3.6))
            return Projection(PREFIX + ROOF, ridge, slope)
        if ny < -.95 and node.startswith('Ceiling cap ') and node.removeprefix('Ceiling cap ') in rooms:
            # Gallery and processing caps share the same visible plane.
            return Projection(PREFIX + CEILING, (1/3,0,0), (0,0,1/3))
        walls = WALL.match(node)
        if walls and abs(ny) < .1:
            role = walls.group(1)
            x0, z0, x1, z1 = rooms[role]
            inward = (x - (x0 + x1)*.5)*nx + (z - (z0 + z1)*.5)*nz < -.20
            name = GLAZE if inward and role in ('wash','cold') else BLOCK
            _, width, rise = repeating[name]
            u = (1/width,0,0) if abs(nz) >= abs(nx) else (0,0,1/width)
            return Projection(PREFIX + name, u, (0,1/rise,0))
        return None

    model = output / source_model.name
    proof = bind(source_model, model, assets, select, emit_tangents=True)
    assert len(proof['rebound_triangles_by_material']) == len(assets), proof
    assert model.stat().st_size <= 16_000_000, model.stat().st_size
    new_hash = digest(model)
    newline = b'\r\n' if source_schedule[0].endswith(b'\r\n') else b'\n'
    (output / 'runtime-input.tsv').write_bytes(f'SOURCE\t{new_hash}\t{collision_hash}'.encode() + newline + b''.join(source_schedule[1:]))
    for name in (collision.name, 'door-schedule.tsv', 'routes.tsv'):
        shutil.copyfile(SOURCE / name, output / name)
        assert digest(SOURCE / name) == digest(output / name)
    files = (model.name, collision.name, 'runtime-input.tsv', 'door-schedule.tsv', 'routes.tsv')
    (output / 'source-hashes.tsv').write_text(''.join(f'{name}\t{digest(output / name)}\n' for name in files), encoding='utf-8', newline='\n')
    proof.update({'base_glb_sha256': source_hash, 'candidate_glb_sha256': new_hash, 'candidate_bytes': model.stat().st_size,
                  'collision_sha256': collision_hash, 'finishes': descriptions,
                  'base_scene': SOURCE.relative_to(ROOT).as_posix(), 'atlas_seed': SEED})
    (output / 'material-proof.json').write_text(json.dumps(proof, indent=2) + '\n', encoding='utf-8')
    print(f"Built {sum(proof['rebound_triangles_by_material'].values())} faces across {len(proof['modified_architecture_nodes'])} actual nodes. GLB {model.stat().st_size:,} bytes")
    for name, count in proof['rebound_triangles_by_material'].items(): print(f'{count:5} {name}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', required=True, type=Path)
    build(parser.parse_args().output)
