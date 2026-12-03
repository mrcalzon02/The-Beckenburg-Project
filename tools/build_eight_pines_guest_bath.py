"""Fit the first two private sanitary rooms into the signed Eight Pines lodge."""

import argparse
import copy
from dataclasses import dataclass
from hashlib import file_digest
import json
from pathlib import Path
import struct
from zipfile import ZipFile

import numpy as np

from append_static_glb import append, read, share_duplicate_images
from bake_farmhouse_surfaces import png
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_north_ridge import digest, save_glb
from build_eight_pines_town_gate import BODY_AND_OPTICAL, GateAsset, face_normal, square_frustum
from native_collision_packet import split_native


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-town-road-pass'
PARENT_STEM = 'motor-lodge-town-road'
PREDECESSOR_ARCHIVE = '95e6f302bea610dac11c7807d8389767c36f6e0aad32e6cbf6acc007944f65ab'
STEM = 'motor-lodge-guest-bath'
LEAF_SHA = 'f1f0c2d39023e8c172fc8c85e20520f9a7d1d9d4ee8b380c57aacf4ce4530ed9'

WALL_LEFT, WALL_RIGHT = 9.92, 10.04
WALL_FRONT, BATH_FRONT = 28.18, 28.28
SIDE_FACE, BACK_FACE = 12.76, 29.76
CEILING = 2.84
DOOR_Z, DOOR_WIDTH, DOOR_HEIGHT = 28.93, .88, 2.10
DOOR_LOW, DOOR_HIGH = DOOR_Z - DOOR_WIDTH / 2, DOOR_Z + DOOR_WIDTH / 2
DOOR_Y, LATCH_CLEARANCE, HINGE_RELIEF = .007, .003, .033
FLOOR_Y = .004
SUPPORT, OPTICAL = 0x01, 0x02
PAINT, WALL_TILE, FLOOR_TILE, TRIM = range(4)
COLLISION_TRIANGLE = struct.Struct('>9fB')


@dataclass(frozen=True)
class Bath:
    room: int
    owner: int
    door: int
    reflect: bool

    @property
    def label(self):
        return f'Eight Pines room{self.room} bath'

    @property
    def space(self):
        return f'room{self.room}-bath'

    def x(self, value):
        return 52 - value if self.reflect else value

    def span(self, x0, x1):
        return sorted((self.x(x0), self.x(x1)))


BATHS = Bath(2, 1, 1414, False), Bath(6, 6, 1415, True)
FIXTURES = (
    ('basin', 'level_bath_basin', (10.53, 0.0, 29.509), (180, 180)),
    ('toilet', 'toilet_mp_1', (11.30, .23454, 29.15675), (180, 180)),
    ('shower', 'level_bath_shower', (12.299, 0.0, 28.84), (-90, 90)),
)


def number(value):
    return f'{value:.6f}'.rstrip('0').rstrip('.') or '0'


def tile_texture(wall):
    """Period sea-glass wall tile or textured dark ceramic with dry grout."""
    y, x = np.indices((128, 128))
    tile_width = 32
    tile_height = 11 if wall else 32
    xx, yy = np.mod(x, tile_width), np.mod(y, tile_height)
    pattern = (x // tile_width * 13 + y // tile_height * 7) % 13 - 6
    speck = np.random.default_rng(83 if wall else 241).normal(0, 1.8, x.shape)
    joints = (xx < 1) | (yy < 1)
    glaze = 4 * (xx == 1) + 3 * (yy == 1) - 3 * (yy == tile_height - 1)
    base = np.array([111, 143, 136] if wall else [92, 110, 105])
    colour = base + (pattern + speck + glaze)[:, :, None]
    colour[joints] = np.array([144, 147, 127] if wall else [112, 112, 100]) + speck[joints, None]
    if wall:
        cap = (y >= 66) & (y < 69)
        colour[cap] = np.array([76, 108, 104]) + speck[cap, None]
        upper = y >= 69
        finish = np.array([174, 169, 150])
        distress = speck + 2 * np.sin(x / 7) * np.sin(y / 9)
        colour[upper] = finish + distress[upper, None]
    return png(np.clip(np.rint(colour), 0, 255).astype(np.uint8))


def component(name, triangles, flags, closed):
    encoded = name.encode('utf8')
    raw = struct.pack('>H', len(encoded)) + encoded + struct.pack('>BI', int(closed), len(triangles))
    raw += b''.join(COLLISION_TRIANGLE.pack(*face.reshape(-1), kind) for face, kind in zip(triangles, flags, strict=True))
    return name, len(triangles), raw


class BathroomShell:
    def __init__(self):
        self.mesh = GateAsset()
        doc = self.mesh.document
        doc['asset']['generator'] = 'Beckenburg Eight Pines guest bath partitions'
        doc.update(images=[], textures=[], samplers=[])
        materials = [
            (PAINT, 'Guest room worn cream paint', [.48, .45, .36, 1.0]),
            (WALL_TILE, 'Bath sea-glass tile and ivory plaster', [1.0] * 4),
            (FLOOR_TILE, 'Bath dark ceramic and pale grout', [1.0] * 4),
            (TRIM, 'Bath painted jamb and threshold', [.24, .18, .11, 1.0]),
        ]
        doc['materials'] = [
            dict(name=name, pbrMetallicRoughness=dict(baseColorFactor=base, metallicFactor=0, roughnessFactor=.88))
            for _, name, base in materials
        ]
        for material, wall in ((WALL_TILE, True), (FLOOR_TILE, False)):
            pixels = tile_texture(wall)
            offset = len(self.mesh.binary)
            doc['bufferViews'].append(dict(buffer=0, byteOffset=offset, byteLength=len(pixels)))
            self.mesh.binary.extend(pixels)
            doc['images'].append(dict(bufferView=len(doc['bufferViews']) - 1, mimeType='image/png'))
            doc['samplers'].append(dict(magFilter=9729, minFilter=9729, wrapS=10497, wrapT=33071 if wall else 10497))
            index = len(doc['textures'])
            doc['textures'].append(dict(sampler=index, source=index))
            doc['materials'][material]['pbrMetallicRoughness']['baseColorTexture'] = dict(index=index)

    def box(self, bath, label, x0, x1, y0, y1, z0, z1, *, inside=None, single=None, walkable=False):
        lo, hi = bath.span(x0, x1)
        vertices, sides = square_frustum((lo + hi) / 2, (z0 + z1) / 2, y0, y1,
                                         (hi - lo) / 2, (z1 - z0) / 2, (hi - lo) / 2, (z1 - z0) / 2)
        vertices = np.asarray(vertices, dtype='<f4')
        if inside is not None and bath.reflect:
            inside = (-inside[0], inside[1], inside[2])
        triangles, flags, primitives = [], [], []
        for side in sides:
            corners = vertices[list(side)]
            normal = face_normal(*corners[:3])
            material = single if single is not None else (WALL_TILE if normal == inside else PAINT)
            triangles.extend((corners[[0, 1, 2]], corners[[0, 2, 3]]))
            flags.extend([BODY_AND_OPTICAL | (SUPPORT if walkable and normal[1] > .9 else 0)] * 2)
            if material == FLOOR_TILE:
                uv = np.column_stack((corners[:, 0] / .72, corners[:, 2] / .72))
            else:
                tangent = corners[:, 2] if abs(normal[0]) > .5 else corners[:, 0]
                uv = np.column_stack((tangent / .72, corners[:, 1] / CEILING))
            position = self.mesh.accessor(corners.ravel(), 'f', 34962, 5126, 'VEC3',
                                          (corners.min(axis=0).tolist(), corners.max(axis=0).tolist()))
            normals = self.mesh.accessor(normal * 4, 'f', 34962, 5126, 'VEC3')
            texture = self.mesh.accessor(uv.ravel(), 'f', 34962, 5126, 'VEC2')
            indices = self.mesh.accessor((0, 1, 2, 0, 2, 3), 'H', 34963, 5123, 'SCALAR')
            primitives.append(dict(attributes=dict(POSITION=position, NORMAL=normals, TEXCOORD_0=texture),
                                   indices=indices, material=material))
        name = f'{bath.label} {label}'
        doc = self.mesh.document
        doc['nodes'].append(dict(name=name, mesh=len(doc['meshes'])))
        doc['meshes'].append(dict(name=name, primitives=primitives))
        doc['scenes'][0]['nodes'].append(len(doc['nodes']) - 1)
        self.mesh.records.append(component(name, triangles, flags, True))

    def build(self, path):
        for bath in BATHS:
            self.box(bath, 'north partition', WALL_LEFT, SIDE_FACE + .02, -.006, CEILING + .008,
                     WALL_FRONT, BATH_FRONT, inside=(0, 0, 1))
            self.box(bath, 'side return north pier', WALL_LEFT, WALL_RIGHT, -.006, CEILING + .008,
                     BATH_FRONT, DOOR_LOW - LATCH_CLEARANCE, inside=(1, 0, 0))
            self.box(bath, 'side return south pier', WALL_LEFT, 10.015, -.006, CEILING + .008,
                     DOOR_HIGH + HINGE_RELIEF, BACK_FACE + .02)
            self.box(bath, 'wet side hinge seat', 10.015, WALL_RIGHT, -.006, CEILING + .008,
                     DOOR_HIGH, BACK_FACE + .02, inside=(1, 0, 0))
            self.box(bath, 'door lintel', WALL_LEFT, WALL_RIGHT, DOOR_Y + DOOR_HEIGHT + .002, CEILING + .008,
                     DOOR_LOW - LATCH_CLEARANCE, DOOR_HIGH + HINGE_RELIEF, inside=(1, 0, 0))
            self.box(bath, 'south tile facing', WALL_RIGHT, SIDE_FACE, -.006, CEILING,
                     BACK_FACE - .006, BACK_FACE + .002, inside=(0, 0, -1))
            self.box(bath, 'arcade wall tile facing', SIDE_FACE - .006, SIDE_FACE + .002, -.006, CEILING,
                     BATH_FRONT, BACK_FACE - .006, inside=(-1, 0, 0))
            self.box(bath, 'supported tile floor', WALL_RIGHT, SIDE_FACE - .006, -.010, FLOOR_Y,
                     BATH_FRONT, BACK_FACE - .006, single=FLOOR_TILE, walkable=True)
            self.box(bath, 'flush threshold', WALL_LEFT, WALL_RIGHT, -.010, FLOOR_Y,
                     DOOR_LOW, DOOR_HIGH, single=TRIM, walkable=True)
        save_glb(self.mesh.document, self.mesh.binary, path)


def transform(tx, ty, tz, yaw):
    a = np.deg2rad(yaw)
    c, s = np.cos(a), np.sin(a)
    return np.array(((c, 0, s, tx), (0, 1, 0, ty), (-s, 0, c, tz), (0, 0, 0, 1)))


def shape_triangles(doc, binary, node, pose):
    for primitive in doc['meshes'][node['mesh']]['primitives']:
        positions = accessor(doc, binary, primitive['attributes']['POSITION'])
        indices = accessor(doc, binary, primitive['indices']).reshape((-1, 3))
        positions = np.asarray(positions @ pose[:3, :3].T + pose[:3, 3], dtype=np.float32)
        material = doc['materials'][primitive['material']]['name']
        for triangle in positions[indices]:
            yield triangle, material


def recess_shower(source, output):
    """Fit the lower source assembly into the slab without altering its footprint or UVs."""
    doc, original = read(source)
    binary = bytearray(original)
    (_, node, pose), = list(active_nodes(doc))
    assert np.allclose(pose, np.eye(4)), 'Unexpected shower source basis'
    levels = np.array((.0075, .075, .155, .24, 3.0))
    recessed = np.array((-.015, .006, .008, .24, 3.0))
    scales = np.diff(recessed) / np.diff(levels)

    def write(index, values):
        attribute = doc['accessors'][index]
        view = doc['bufferViews'][attribute['bufferView']]
        assert view.get('byteStride', 12) == 12 and attribute['componentType'] == 5126
        start = view.get('byteOffset', 0) + attribute.get('byteOffset', 0)
        values = np.asarray(values, dtype='<f4')
        binary[start:start + values.nbytes] = values.tobytes()
        for key, bound in (('min', values.min(axis=0)), ('max', values.max(axis=0))):
            if key in attribute:
                attribute[key] = bound.tolist()

    for primitive in doc['meshes'][node['mesh']]['primitives']:
        attributes = primitive['attributes']
        position = accessor(doc, original, attributes['POSITION']).astype(float)
        normal = accessor(doc, original, attributes['NORMAL']).astype(float)
        source_y = position[:, 1].copy()
        segment = np.clip(np.searchsorted(levels, source_y, side='right') - 1, 0, len(scales) - 1)
        position[:, 1] = np.interp(source_y, levels, recessed)
        normal[:, 1] /= scales[segment]
        normal /= np.linalg.norm(normal, axis=1)[:, None]
        write(attributes['POSITION'], position)
        write(attributes['NORMAL'], normal)
    save_glb(doc, binary, output)
    return output


def append_fixtures(scene, out, records):
    placed = []
    for part, asset, pivot, angles in FIXTURES:
        path = ROOT / 'assets/runtime/models' / f'{asset}.glb'
        combined = out / f'{part}-staging.glb'
        fitted_source = path
        if part == 'shower':
            fitted_source = recess_shower(path, out / 'recessed-shower.glb')
        append(scene, fitted_source, combined)
        doc, binary = read(combined)
        roots = doc['scenes'][doc.get('scene', 0)]['nodes']
        source_id = roots.pop()
        source, local_pose = next((n, m) for i, n, m in active_nodes(read(path)[0]) if i == 0)
        assert not source.get('children') and 'mesh' in source, asset
        original = doc['nodes'][source_id]
        assert not original.get('children') and 'mesh' in original, asset
        for bath, angle in zip(BATHS, angles, strict=True):
            tx, ty, tz = bath.x(pivot[0]), pivot[1], pivot[2]
            pose = transform(tx, ty, tz, angle) @ local_pose
            name = f'{bath.label} {part}'
            fitted = copy.deepcopy(original)
            for field in ('matrix', 'translation', 'rotation', 'scale'):
                fitted.pop(field, None)
            fitted.update(name=name, matrix=pose.T.ravel().tolist(), extras=dict(sourceAsset=asset))
            doc['nodes'].append(fitted)
            roots.append(len(doc['nodes']) - 1)
            geometry = list(shape_triangles(doc, binary, fitted, pose))
            faces, flags = [], []
            for tri, material in geometry:
                n = np.cross(tri[1] - tri[0], tri[2] - tri[0])
                if np.dot(n, n) < 1e-23:
                    continue
                faces.append(tri)
                # The flexible curtain has real optical faces. The tray has its own
                # load-bearing floor triangles and all rigid fittings block the body.
                if part == 'shower' and material.endswith(' cloth'):
                    flags.append(OPTICAL)
                elif (part == 'shower' and material.endswith(' ivory') and n[1] > 0
                      and np.linalg.norm(n[[0, 2]]) <= .19 * n[1] and np.mean(tri[:, 1]) < .11):
                    flags.append(BODY_AND_OPTICAL | SUPPORT)
                else:
                    flags.append(BODY_AND_OPTICAL)
            records.append(component(name, faces, flags, False))
            positions = np.concatenate(faces)
            placed.append(dict(component=name, asset=asset, source_sha256=digest(path.read_bytes()),
                               fitted_source_sha256=digest(fitted_source.read_bytes()),
                               translation=[tx, ty, tz], yaw=angle, bounds=[positions.min(0).tolist(), positions.max(0).tolist()],
                               collision_faces=len(faces), supported_faces=sum(bool(flag & SUPPORT) for flag in flags)))
        save_glb(doc, binary, combined)
        scene = combined
    return scene, placed


def fit_lights(doc, binary, records):
    roots = doc['scenes'][doc.get('scene', 0)]['nodes']
    source, pose = next((n, m) for _, n, m in active_nodes(doc) if n.get('name') == 'pines-room2-light 01')
    assert 'mesh' in source and not source.get('children')
    placements = []
    origin = transform(-6.24, -2.35, -28.35, 0)
    for bath in BATHS:
        x, y, z = bath.x(11.48), 2.35, BACK_FACE
        fitted_pose = transform(x, y, z, 90) @ origin @ pose
        name = f'pines-room{bath.room}-bath-light 01'
        fitted = dict(name=name, mesh=source['mesh'], matrix=fitted_pose.T.ravel().tolist())
        doc['nodes'].append(fitted)
        roots.append(len(doc['nodes']) - 1)
        faces = [tri for tri, _ in shape_triangles(doc, binary, fitted, fitted_pose)
                 if np.linalg.norm(np.cross(tri[1] - tri[0], tri[2] - tri[0])) > 1e-11]
        records.append(component(f'{bath.label} light fitting', faces, [BODY_AND_OPTICAL] * len(faces), False))
        placements.append(dict(room=bath.room, socket=name.removesuffix(' 01'), circuit=f'EP-{bath.owner:02}',
                               position=[x, y, z - .184], mount=[x, y, z]))
    return placements


def write_packet(output, model, parts, lamps, original):
    doc, binary = read(model)
    base_doc, base_binary = read(PARENT / f'{PARENT_STEM}.glb')
    assert binary.startswith(base_binary)
    for key in ('nodes', 'meshes', 'materials', 'textures', 'images', 'accessors', 'bufferViews'):
        values = base_doc.get(key, [])
        assert doc.get(key, [])[:len(values)] == values, key
    render = output / f'{STEM}.glb'
    save_glb(doc, binary, render)
    if render.stat().st_size > 16_000_000:
        raise ValueError(f'Fitted guest bath exceeds the signed GLB byte limit: {render.stat().st_size}')
    physical = output / f'{STEM}.hcs2'
    combined = original + parts
    physical.write_bytes(struct.pack('>III', 0x48435332, len(combined), sum(t for _, t, _ in combined))
                         + b''.join(data for _, _, data in combined))
    layout = (PARENT / 'runtime-input.tsv').read_bytes()
    previous_header, newline, authority = layout.partition(b'\n')
    assert newline and previous_header.startswith(b'SOURCE\t')
    line_end = b'\r\n' if previous_header.endswith(b'\r') else b'\n'
    schedule = (PARENT / 'door-schedule.tsv').read_bytes()
    door_end = b'\r\n' if b'\r\n' in schedule else b'\n'
    assert layout.endswith(line_end) and schedule.endswith(door_end)
    additions, doors = [], []
    for bath, lamp in zip(BATHS, lamps, strict=True):
        wall = bath.span(WALL_LEFT, WALL_RIGHT)
        interior = bath.span(WALL_RIGHT, SIDE_FACE - .006)
        additions.append(('SPACE', bath.space, bath.owner, number(interior[0]), number(BATH_FRONT),
                          number(interior[1]), number(BACK_FACE - .006), '0', number(CEILING), 'false'))
        additions.append(('SERVICE', lamp['socket'], 'light', bath.owner,
                          *(number(v) for v in lamp['position']), '0', 'native-string'))
        doors.append((bath.door, f'WLD-16-bath-room{bath.room}', f'room{bath.room}', bath.space,
                      bath.owner, bath.owner, number(sum(wall) / 2), number(DOOR_Y), number(DOOR_Z),
                      number(DOOR_WIDTH), 'x', *(number(v) for v in wall), number(DOOR_HEIGHT), 1, 1,
                      1 if bath.reflect else -1, LEAF_SHA))
    def encode(rows, ending):
        return b''.join('\t'.join(str(value) for value in row).encode() + ending for row in rows)
    header = f'SOURCE\t{digest(render.read_bytes())}\t{digest(physical.read_bytes())}'.encode()
    (output / 'runtime-input.tsv').write_bytes(header + line_end + authority + encode(additions, line_end))
    (output / 'door-schedule.tsv').write_bytes(schedule + encode(doors, door_end))
    signed = {name: digest((output / name).read_bytes()) for name in
              (render.name, physical.name, 'runtime-input.tsv', 'door-schedule.tsv')}
    (output / 'source-hashes.tsv').write_text(
        ''.join(f'{name}\t{hash_value}\n' for name, hash_value in signed.items()), encoding='utf8', newline='\n')
    return signed


def build(output, archive):
    output.mkdir(parents=True, exist_ok=True)
    staging = output / 'staging'
    staging.mkdir(exist_ok=True)
    parent = dict(line.split('\t') for line in (PARENT / 'source-hashes.tsv').read_text(encoding='utf8').splitlines())
    assert all(digest((PARENT / name).read_bytes()) == sha for name, sha in parent.items())
    if archive:
        with archive.open('rb') as stream:
            assert file_digest(stream, 'sha256').hexdigest() == PREDECESSOR_ARCHIVE
        with ZipFile(archive) as package:
            prefix = 'org/beckenburg/sites/wld-16/town-road/'
            assert all(package.read(prefix + name) == (PARENT / name).read_bytes() for name in parent)
    architecture = BathroomShell()
    walls = staging / 'guest-bath-partitions.glb'
    architecture.build(walls)
    shell = staging / 'lodge-with-bath-partitions.glb'
    append(PARENT / f'{PARENT_STEM}.glb', walls, shell)
    records = architecture.mesh.records
    model, fixtures = append_fixtures(shell, staging, records)
    doc, binary = read(model)
    lamps = fit_lights(doc, binary, records)
    share_duplicate_images(doc, binary)
    if len(doc['images']) > 64:
        raise ValueError('Fitted guest bath exceeds the native GLB image budget')
    assembly = staging / 'guest-bath-render.glb'
    save_glb(doc, binary, assembly)
    original = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    signed = write_packet(output, assembly, records, lamps, original)
    forensic = dict(base=parent, predecessor_archive_sha256=PREDECESSOR_ARCHIVE,
                    original_collision_components=len(original), fitted_collision_components=len(records),
                    fitted_collision_triangles=sum(count for _, count, _ in records),
                    bath_spaces=[bath.space for bath in BATHS], operable_doors=[bath.door for bath in BATHS],
                    interior=[WALL_RIGHT, BATH_FRONT, SIDE_FACE - .006, BACK_FACE - .006, CEILING],
                    threshold=[DOOR_Z, DOOR_WIDTH, DOOR_Y, DOOR_HEIGHT, FLOOR_Y],
                    latch_relief=LATCH_CLEARANCE, hinge_relief=HINGE_RELIEF, fixtures=fixtures, lamps=lamps, signed=signed)
    (output / 'construction.json').write_text(json.dumps(forensic, indent=2) + '\n', encoding='utf8', newline='\n')
    print(f'PASS inherited {len(original)} native parts. Added {len(records)} matching parts and two operable doors.')
    print(json.dumps(signed, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path)
    options = parser.parse_args()
    build(options.output, options.archive)
