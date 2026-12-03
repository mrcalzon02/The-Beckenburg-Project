"""Fit the Eight Pines north walk against an authored, terrain-backed pine ridge."""

import argparse
from collections import Counter
from hashlib import file_digest, sha256
import json
from pathlib import Path
import struct
from zipfile import ZipFile

import numpy as np

from append_static_glb import append, read
from bake_farmhouse_surfaces import coords, field, png
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_east_verge import elevation, normals, smooth
from native_collision_packet import split_native


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-east-verge-pass'
ARCHIVE_SHA = '4dbab2aa856653ea00ec3ea01a9998ecb2644ba64c68b9021e7f2adeb9b125c7'
TERRAIN_NODE = 'Saved editor geographic earthworks WLD-16'
TERRAIN_RECORD = 'terrain-site:surface'
STEM = 'motor-lodge-north-ridge'
MATERIAL = 'Beckenburg site finish / Eight Pines / north ridge turf and pale scree'
WEST, EAST, SEAM, RIM = 8.0, 53.25, 17.60, 8.0
ATLAS = (WEST, 0.0, EAST, 1.0)
SIZE = (2048, 640)
PROFILE = np.linspace(0, 1, 12)
SOURCES = {
    'level_camp_pine_refined_a': (
        '2fe925caef9c10b8190103369b5cc5cb890828e1f421b6269e9569a262c1287e',
        [(13.4, 11.8, .60, .7), (22.5, 9.8, .51, -1.0), (34.3, 11.6, .69, 2.2), (48.1, 10.7, .62, -.8)]),
    'level_camp_pine_refined_b': (
        'f5224aefa1f456f2dffb3f5b92d4af1314ac7e94827bd2fcf95a72817da595f8',
        [(17.8, 8.4, .68, .4), (28.6, 12.0, .53, -1.6), (40.8, 9.35, .69, 1.72), (51.7, 12.3, .48, .9)]),
    'level_camp_fern_refined': (
        'baf6d26cf9ed1a302ff91830aa405d831b17a5e25a8bc59c2655774c38c8be61',
        [(14.7, 16.05, .90, 1.7), (19.3, 15.5, .85, .1), (24.4, 16.0, 1.03, 1.4),
         (33.2, 15.65, 1.0, 2.6), (37.8, 16.1, .83, -.5), (43.6, 15.38, .94, 2.3), (50.8, 15.6, 1.09, -.9)]),
}


def digest(content):
    return sha256(content).hexdigest()


def fan(polygon):
    for index in range(1, len(polygon) - 1):
        triangle = np.array((polygon[0], polygon[index], polygon[index + 1]))
        if np.linalg.norm(np.cross(triangle[1, :3] - triangle[0, :3], triangle[2, :3] - triangle[0, :3])) > 1e-8:
            yield triangle


def cut(triangle):
    """Return original-side triangles and the polygon inside the replaced strip."""
    inside = list(triangle)
    outside = []
    for axis, boundary, direction in ((0, WEST, 1), (0, EAST, -1), (2, SEAM, -1)):
        if not inside:
            return [triangle], []
        keep, discard = [], []
        previous = inside[-1]
        for point in inside:
            a = direction * (previous[axis] - boundary)
            b = direction * (point[axis] - boundary)
            if (a < 0) != (b < 0):
                crossing = previous + (point - previous) * a / (a - b)
                crossing[axis] = boundary
                keep.append(crossing)
                discard.append(crossing)
            (keep if b >= 0 else discard).append(point)
            previous = point
        outside.extend(fan(discard))
        inside = keep
    if next(fan(inside), None) is None:
        return [triangle], []
    return outside, inside


def parent_mesh():
    document, binary = read(PARENT / 'motor-lodge-east-verge.glb')
    (_, node, transform), = [item for item in active_nodes(document) if item[1].get('name') == TERRAIN_NODE]
    assert np.allclose(transform, np.eye(4))
    front, left, right = {}, {}, {}
    retained = []
    for primitive in document['meshes'][node['mesh']]['primitives']:
        attributes = primitive['attributes']
        data = np.column_stack([accessor(document, binary, attributes[name]).astype(float)
                                for name in ('POSITION', 'NORMAL', 'TEXCOORD_0')])
        source = data[accessor(document, binary, primitive['indices']).reshape((-1, 3))]
        pieces = []
        changed = False
        for triangle in source:
            outside, inside = cut(triangle)
            pieces.extend(outside)
            changed |= bool(inside)
            for x, y, z, *_ in inside:
                for present, edge, coordinate in ((x == WEST, left, z), (x == EAST, right, z),
                                                     (z == SEAM, front, x)):
                    if present:
                        key = round(coordinate, 7)
                        assert abs(edge.get(key, y) - y) < .00003, (coordinate, edge.get(key), y)
                        edge[key] = y
        retained.append((primitive, pieces if changed else None))
    assert min(front) == WEST and max(front) == EAST
    assert all(min(edge) == RIM and max(edge) == SEAM for edge in (left, right))
    return document, binary, node, retained, front, left, right


def profile_at(x):
    toe = 17.08 + .042 * np.sin(.49 * x) + .025 * np.sin(1.32 * x + .4)
    face = 1.93 + .14 * np.sin(.35 * x + 1.4) + .075 * np.sin(.91 * x)
    crest = 2.80 + .40 * np.sin(.28 * x + .4) + .25 * np.sin(.59 * x - .8)
    brow = 13.36 + .73 * np.sin(.28 * x + .6) + .38 * np.sin(.67 * x)
    horizon = 6.15 + .72 * np.sin(.25 * x + 1) + .32 * np.sin(.63 * x)
    return toe, face, crest, brow, horizon


def ridge_mesh(front, left, right):
    front_x, front_y = np.array(sorted(front.items())).T
    stations = sorted(set(front) | {float(x) for x in np.arange(8.25, EAST, .75)} | {10.75, 52.35, 52.65, 52.95})
    profiles = []
    for x in stations:
        base_y = np.interp(x, front_x, front_y)
        toe, face, crest, brow, horizon = profile_at(x)
        shelf = .15 * np.sin(1.52 * x) + .09 * np.sin(2.81 * x - .1)
        # The face opens toward the walk continuously from foot to brow.
        # A reentrant shelf below the brow can trap a tucked body in midair.
        depth = np.array((SEAM, (SEAM + toe) / 2, toe, toe + .055, toe + .175,
                          toe + .27, toe + .29, toe - .58 + shelf, (toe + brow) * .5,
                          brow, (brow + horizon) * .5, horizon))
        relief = np.array((0, -.006, -.014, .19 * face, .52 * face, .81 * face, face,
                           face + .25, crest - .10, crest, crest - .25, crest - .49))
        boundary = left if x < (WEST + EAST) / 2 else right
        keys, values = np.array(sorted(boundary.items())).T
        fractions = PROFILE
        if x in (WEST, EAST):
            fractions = np.array(sorted({*((SEAM - z) / (SEAM - RIM) for z in keys), *PROFILE}))
        parent_z = SEAM + (RIM - SEAM) * fractions
        parent_y = np.interp(parent_z, keys, values) + base_y - values[-1]
        amount = smooth(min((x - WEST) / 3.2, (EAST - x) / .90))
        new_y = base_y + np.interp(fractions, PROFILE, relief)
        new_z = np.interp(fractions, PROFILE, depth)
        profiles.append((fractions, np.column_stack((np.full(len(fractions), x),
                            parent_y + amount * (new_y - parent_y), parent_z + amount * (new_z - parent_z), fractions))))
    bank = []
    for (af, a), (bf, b) in zip(profiles, profiles[1:]):
        i = j = 0
        while i + 1 < len(a) or j + 1 < len(b):
            if j + 1 == len(b) or (i + 1 < len(a) and af[i + 1] <= bf[j + 1]):
                bank.append(np.array((a[i], b[j], a[i + 1])))
                i += 1
            else:
                bank.append(np.array((a[i], b[j], b[j + 1])))
                j += 1
    triangles = np.array(bank)
    return profiles, triangles[:, :, :3], triangles[:, :, (0, 3)]


def bake_scree():
    (x, slope), _, _ = coords(ATLAS, SIZE)
    # Use the actual section path for UVs so the nearly vertical face keeps
    # roughly the same texel density as the inclined ground behind it.
    metres = slope * 5.8
    dry = field(x, metres, .84, 316) - .5
    ripple = field(x + .42 * metres, metres, .23, 717) - .5
    grit = field(x, metres, .075, 28) - .5
    flecks = field(x, metres, .039, 333) - .5
    layers = np.sin(metres * 17 + 3.7 * dry + 1.6 * np.sin(x * .81))
    beds = np.sin(metres * 44 + 4.0 * ripple) * (.5 + .7 * dry)
    peat = np.array((79, 99, 57)) + (38 * dry + 28 * ripple + 22 * grit + 18 * flecks)[:, :, None]
    chalk = np.array((142, 132, 110)) + (44 * dry + 32 * ripple + 35 * grit + 27 * flecks
                                            + 10 * layers + 8 * beds)[:, :, None]
    exposure = smooth((slope - .205 + .058 * dry + .06 * ripple) / .075)
    exposure *= smooth((.578 + .10 * dry + .069 * ripple - slope) / .13)
    exposure *= 1 - .48 * smooth((ripple + .6 * dry - .07) / .38)
    color = peat + exposure[:, :, None] * (chalk - peat)
    return png(np.clip(np.round(color), 0, 255).astype('u1'))


def save_glb(document, binary, path):
    document['buffers'][0]['byteLength'] = len(binary)
    binary = bytes(binary) + b'\0' * (-len(binary) % 4)
    header = json.dumps(document, separators=(',', ':'), ensure_ascii=False).encode('utf8')
    header += b' ' * (-len(header) % 4)
    path.write_bytes(struct.pack('<III', 0x46546c67, 2, 28 + len(header) + len(binary))
                     + struct.pack('<II', len(header), 0x4e4f534a) + header
                     + struct.pack('<II', len(binary), 0x004e4942) + binary)


def render_mesh(document, original, node, retained, bank, bank_coordinates, target):
    binary = bytearray(original)

    def view(content, target_type=None):
        binary.extend(b'\0' * (-len(binary) % 4))
        entry = dict(buffer=0, byteOffset=len(binary), byteLength=len(content))
        if target_type is not None:
            entry['target'] = target_type
        document['bufferViews'].append(entry)
        binary.extend(content)
        return len(document['bufferViews']) - 1

    def pack(array, kind, component, target_type):
        entry = dict(bufferView=view(array.tobytes(), target_type), count=len(array), type=kind, componentType=component)
        if kind == 'VEC3':
            entry.update(min=array.min(axis=0).tolist(), max=array.max(axis=0).tolist())
        document['accessors'].append(entry)
        return len(document['accessors']) - 1

    def primitive(material, triangles):
        values = np.concatenate(triangles).astype('<f4')
        attributes = dict(POSITION=pack(values[:, :3], 'VEC3', 5126, 34962),
                          NORMAL=pack(values[:, 3:6], 'VEC3', 5126, 34962),
                          TEXCOORD_0=pack(values[:, 6:8], 'VEC2', 5126, 34962))
        return dict(attributes=attributes, indices=pack(np.arange(len(values), dtype='<u4'), 'SCALAR', 5125, 34963),
                    material=material)

    document['images'].append(dict(bufferView=view(bake_scree()), mimeType='image/png', name=MATERIAL))
    document['samplers'].append(dict(magFilter=9729, minFilter=9987, wrapS=33071, wrapT=33071))
    document['textures'].append(dict(sampler=len(document['samplers']) - 1, source=len(document['images']) - 1))
    document['materials'].append(dict(name=MATERIAL, pbrMetallicRoughness=dict(
        baseColorTexture=dict(index=len(document['textures']) - 1), metallicFactor=0, roughnessFactor=.94)))
    x0, z0, x1, z1 = ATLAS
    surface = []
    for tri, coordinate in zip(bank, bank_coordinates, strict=True):
        uv = (coordinate - (x0, z0)) / (x1 - x0, z1 - z0)
        surface.append(np.column_stack((tri, np.broadcast_to(normals(tri), (3, 3)), uv)))
    elements = [part if triangles is None else primitive(part['material'], triangles) for part, triangles in retained]
    elements.append(primitive(len(document['materials']) - 1, surface))
    node['mesh'] = len(document['meshes'])
    document['meshes'].append(dict(name='Eight Pines cumulative earthworks with north ridge', primitives=elements))
    save_glb(document, binary, target)


def plant_ridge(terrain, bank, out):
    target = out / (STEM + '.glb')
    temporary = out / 'north-ridge-with-source.glb'
    placements = []
    for name, (signature, locations) in SOURCES.items():
        asset = ROOT / 'assets/runtime/models' / (name + '.glb')
        assert digest(asset.read_bytes()) == signature, name
        definition, raw = read(asset)
        (_, source_node, frame), = [item for item in active_nodes(definition) if 'mesh' in item[1]]
        vertices = np.concatenate([accessor(definition, raw, part['attributes']['POSITION'])
                                   for part in definition['meshes'][source_node['mesh']]['primitives']])
        source_y = min((vertices @ frame[:3, :3].T + frame[:3, 3])[:, 1])
        append(terrain, asset, temporary, reuse_embedded_images=True)
        document, binary = read(temporary)
        roots = document['scenes'][document.get('scene', 0)]['nodes']
        mesh = document['nodes'][roots.pop()]['mesh']
        for index, (x, z, scale, heading) in enumerate(locations, 1):
            ground = elevation(bank, x, z)
            y = ground - source_y * scale - (.10 if 'pine' in name else .045)
            c, s = np.cos(heading) * scale, np.sin(heading) * scale
            transform = np.array(((c, 0, s, x), (0, scale, 0, y), (-s, 0, c, z), (0, 0, 0, 1))) @ frame
            label = f'Eight Pines north ridge {name.removeprefix("level_camp_")} {index:02d}'
            roots.append(len(document['nodes']))
            document['nodes'].append(dict(name=label, mesh=mesh, matrix=transform.T.reshape(-1).tolist(),
                                          extras=dict(source_asset=name)))
            placements.append(dict(node=label, asset=name, sha256=signature, center=[x, y, z], sampled_ground_y=ground,
                                   buried_vertex_y=y + source_y * scale, scale=scale, heading=heading))
        save_glb(document, binary, target)
        terrain = target
    temporary.unlink()
    return placements


def native_mesh(bank, target):
    components = []
    stats = Counter()
    for name, count, raw in split_native(PARENT / 'motor-lodge-east-verge.hcs2'):
        if name != TERRAIN_RECORD:
            components.append((count, raw))
            stats['other_components_exact'] += 1
            continue
        label = name.encode()
        end = 2 + len(label)
        closed, _ = struct.unpack_from('>BI', raw, end)
        retained = []
        for offset in range(end + 5, len(raw), 37):
            record = raw[offset:offset + 37]
            values = struct.unpack('>9fB', record)
            triangle = np.array(values[:9]).reshape((3, 3))
            outside, inside = cut(triangle)
            if not inside:
                retained.append(record)
                stats['original_terrain_records_exact'] += 1
                if triangle[:, 2].min() >= 72:
                    stats['south_roadhead_records_exact'] += 1
                continue
            stats['original_terrain_records_intersecting_cut'] += 1
            for part in outside:
                retained.append(struct.pack('>9fB', *part.reshape(-1), values[-1]))
        for tri in bank:
            normal = normals(tri)
            walkable = normal[1] > 0 and np.linalg.norm(normal[[0, 2]]) <= .20 * normal[1]
            retained.append(struct.pack('>9fB', *tri.reshape(-1), 7 if walkable else 6))
            stats['north_nonwalkable_faces'] += not walkable
        components.append((len(retained), raw[:end] + struct.pack('>BI', closed, len(retained)) + b''.join(retained)))
        stats['total_terrain_triangles'] = len(retained)
    stats['north_triangles'] = len(bank)
    assert stats['other_components_exact'] == 284 and stats['south_roadhead_records_exact'] == 1116, stats
    target.write_bytes(struct.pack('>III', 0x48435332, len(components), sum(n for n, _ in components))
                       + b''.join(data for _, data in components))
    return dict(stats)


def build(out, archive_path):
    out.mkdir(parents=True, exist_ok=True)
    source = (PARENT / 'source-hashes.tsv').read_bytes()
    members = dict(line.split('\t') for line in source.decode().splitlines())
    for name, signature in members.items():
        assert digest((PARENT / name).read_bytes()) == signature, name
    if archive_path is not None:
        with archive_path.open('rb') as stream:
            assert file_digest(stream, 'sha256').hexdigest() == ARCHIVE_SHA
        with ZipFile(archive_path) as archive:
            for name in (*members, 'source-hashes.tsv'):
                assert archive.read('org/beckenburg/sites/wld-16/east-verge/' + name) == (PARENT / name).read_bytes(), name
    document, binary, node, retained, front, left, right = parent_mesh()
    profiles, bank, bank_coordinates = ridge_mesh(front, left, right)
    terrain = out / 'terrain-before-planting.glb'
    render_mesh(document, binary, node, retained, bank, bank_coordinates, terrain)
    planted = plant_ridge(terrain, bank, out)
    terrain.unlink()
    model = out / (STEM + '.glb')
    collision = out / (STEM + '.hcs2')
    stats = native_mesh(bank, collision)
    original = (PARENT / 'runtime-input.tsv').read_bytes()
    header, _, payload = original.partition(b'\n')
    newline = b'\r\n' if header.endswith(b'\r') else b'\n'
    layout = out / 'runtime-input.tsv'
    layout.write_bytes(f'SOURCE\t{digest(model.read_bytes())}\t{digest(collision.read_bytes())}'.encode() + newline + payload)
    doors = out / 'door-schedule.tsv'
    doors.write_bytes((PARENT / doors.name).read_bytes())
    signed = {path.name: digest(path.read_bytes()) for path in (model, collision, layout, doors)}
    (out / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()), encoding='utf8', newline='\n')
    record = dict(parent=ARCHIVE_SHA, limits=dict(west=WEST, east=EAST, south=SEAM, former_north=RIM),
                  sections=len(profiles), triangles=stats, crest_placements=planted, texture_size=list(SIZE), signed=signed)
    (out / 'construction.json').write_text(json.dumps(record, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(dict(sections=len(profiles), triangles=stats, signed=signed), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='Check the signed east-verge packet against the retained ordinary Windows archive')
    args = parser.parse_args()
    build(args.output, args.archive)
