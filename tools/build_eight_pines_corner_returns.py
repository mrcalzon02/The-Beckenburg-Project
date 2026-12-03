"""Join the fitted Eight Pines north cut to the guest wing and east service bank."""

import argparse
from collections import Counter
from copy import deepcopy
from hashlib import file_digest
import json
from pathlib import Path
import struct
from zipfile import ZipFile

import numpy as np

from append_static_glb import read
from build_eight_pines_east_verge import elevation, normals, smooth
from build_eight_pines_north_ridge import ATLAS, MATERIAL, SIZE, digest, save_glb
from native_collision_packet import split_native


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-north-ridge-pass'
PARENT_STEM = 'motor-lodge-north-ridge'
PARENT_ARCHIVE = 'f6278417f62f64138781d0508bb361c9d9603c67c575152f2947889437545c6c'
STEM = 'motor-lodge-corner-returns'
FINISH = 'Beckenburg site finish / Eight Pines / root-bound corner scree'
NORTHWEST = 'Eight Pines northwest terrain return'
NORTHEAST = 'Eight Pines northeast terrain return'


def ground_triangles(components, min_z=14.0, max_z=21.0):
    _, count, payload = next(part for part in components if part[0] == 'terrain-site:surface')
    start = len(payload) - count * 37
    faces = np.array([struct.unpack_from('>9f', payload, start + 37 * face) for face in range(count)]).reshape(-1, 3, 3)
    # Ignore components outside the local X/Z bands before doing exact support probes.
    return faces[(faces[:, :, 2].min(axis=1) < max_z) & (faces[:, :, 2].max(axis=1) > min_z)]


def ground_at(terrain, x, z):
    area = terrain[(terrain[:, :, 0].min(axis=1) <= x) & (terrain[:, :, 0].max(axis=1) >= x)
                   & (terrain[:, :, 2].min(axis=1) <= z) & (terrain[:, :, 2].max(axis=1) >= z)]
    return elevation(area, x, z)


def corners():
    # Draw the last quarter metre into the end wall so the brow does not poke
    # through the east face of the wing. Its real north wall closes the taper.
    west = np.array([(12.93 + .030 * np.sin(2.0 * (z - 17.23)) - .31 * smooth((z - 19.68) / .32), z)
                     for z in (16.70, 17.03, 17.34, 17.69, 18.08, 18.44, 18.79, 19.14, 19.49, 19.84, 20.02, 20.16)])
    # Leave the standing launch beside the service turn in the usable walk.
    north_leg = [(52.04 + .025 * np.sin(2.4 * (z - 17.4)) + .135 * np.exp(-((z - 19.07) / .67) ** 2), z)
                 for z in (16.67, 17.02, 17.36, 17.72, 18.05, 18.37, 18.73, 19.09, 19.45, 19.87)]
    east_leg = [(x, 19.87 + .018 * np.sin(2.0 * (x - 52.04)))
                for x in (52.34, 52.71, 53.06, 53.46, 53.79, 54.17, 54.48, 54.82, 55.17, 55.57, 55.81)]
    return ((NORTHWEST, west, -1, 14.0), (NORTHEAST, np.array(north_leg + east_leg), 1, 37.1))


def miter(points, direction):
    steps = np.diff(points, axis=0)
    unit = steps / np.linalg.norm(steps, axis=1)[:, None]
    into_bank = np.column_stack((unit[:, 1], -unit[:, 0])) * direction
    middle = (into_bank[:-1] + into_bank[1:]) / (1 + np.sum(into_bank[:-1] * into_bank[1:], axis=1)[:, None])
    return np.vstack((into_bank[0], middle, into_bank[-1]))


def sections(terrain, name, points, direction, texture_origin):
    outward = miter(points, direction)
    distance = np.concatenate(([0.0], np.cumsum(np.linalg.norm(np.diff(points, axis=0), axis=1))))
    rows = []
    anchors = []
    for (x, z), normal, along in zip(points, outward, distance, strict=True):
        root = np.array((x, z))
        north_start = z < 17.60
        wing_end = name == NORTHWEST and z > 19.98
        if north_start or wing_end:
            # Extend the grounded face into the inherited ridge or wing so it
            # terminates inside existing geometry at both attached ends.
            test = root + normal * -.16
            test[1] = np.clip(test[1], 17.60, 19.96)
        else:
            test = root + normal * -.07
        toe_ground = ground_at(terrain, *test)
        toe_y = min(.12, toe_ground) - .035
        crest = 1.94 + .12 * np.sin(1.37 * along + .55) + .070 * np.sin(3.8 * along)
        brow = .258 + .023 * np.sin(1.21 * along + .3)
        width = (1.58 if name == NORTHWEST else 1.66) + .14 * np.sin(1.4 * along + .4)
        back = root + normal * width
        back_probe = back.copy()
        if wing_end:
            # The last section keys beneath the wing foundation, where the
            # original terrain was removed. Continue the adjacent soil grade.
            back_probe[1] = 19.95
        back_y = ground_at(terrain, *back_probe) - .05
        floor = min(toe_y - .19, back_y - .19)
        # Face offset grows monotonically toward the brow. The overshoot at
        # torso height keeps a tucked jump landing on the playable shoulder.
        depths = np.array((0, -.055, -.147, -.218, -brow, .18, width * .53, width, width, 0))
        heights = np.array((toe_y, toe_y + .21 * crest, toe_y + .49 * crest, toe_y + .78 * crest,
                            toe_y + crest, toe_y + crest + .11,
                            back_y + .44 * max(.45, toe_y + crest - back_y), back_y, floor, floor))
        depths_at_xz = root + depths[:, None] * normal
        position = np.column_stack((depths_at_xz[:, 0], heights, depths_at_xz[:, 1]))
        v = np.array((.18, .27, .36, .46, .56, .64, .76, .94, 1, 0))
        rows.append(np.column_stack((position, np.full(len(v), texture_origin + along), v)))
        if not wing_end:
            anchors.extend(position[[0, 7]].tolist())
    return rows, anchors


def mesh(rows):
    faces = []
    for a, b in zip(rows, rows[1:]):
        for i in range(len(a)):
            j = (i + 1) % len(a)
            faces.extend(((a[i], b[i], a[j]), (a[j], b[i], b[j])))
    for row, first in ((rows[0], True), (rows[-1], False)):
        # Each end section is star shaped about its lower inside shoulder.
        # The cap closes the soil volume below and behind the visible face.
        centre = row[0] * .58 + row[6] * .42
        for i in range(len(row)):
            j = (i + 1) % len(row)
            faces.append((centre, row[i], row[j]) if first else (centre, row[j], row[i]))
    result = np.asarray(faces, dtype='<f4')
    xyz = result[:, :, :3].astype(float) - result[0, 0, :3]
    volume = np.einsum('ij,ij->i', xyz[:, 0], np.cross(xyz[:, 1], xyz[:, 2])).sum() / 6
    assert abs(volume) > .5, volume
    if volume < 0:
        result = result[:, [0, 2, 1]]
    edges = Counter()
    for tri in result:
        normals(tri[:, :3])
        points = [tuple(point) for point in tri[:, :3]]
        edges.update(zip(points, points[1:] + points[:1]))
    assert all(count == 1 and edges[(b, a)] == 1 for (a, b), count in edges.items())
    return result, abs(volume)


def model(document, original, banks, target):
    binary = bytearray(original)
    material = next((i for i, mat in enumerate(document['materials']) if mat.get('name') == FINISH), None)
    if material is None:
        finish = deepcopy(next(mat for mat in document['materials'] if mat.get('name') == MATERIAL))
        finish['name'] = FINISH
        material = len(document['materials'])
        document['materials'].append(finish)
    roots = document['scenes'][document.get('scene', 0)]['nodes']

    def accessor(array, kind, component, target_type):
        binary.extend(b'\0' * (-len(binary) % 4))
        raw = array.tobytes()
        view = len(document['bufferViews'])
        document['bufferViews'].append(dict(buffer=0, byteOffset=len(binary), byteLength=len(raw), target=target_type))
        binary.extend(raw)
        entry = dict(bufferView=view, count=len(array), type=kind, componentType=component)
        if kind == 'VEC3':
            entry.update(min=array.min(axis=0).tolist(), max=array.max(axis=0).tolist())
        document['accessors'].append(entry)
        return len(document['accessors']) - 1

    for name, faces in banks:
        positions = faces[:, :, :3].reshape(-1, 3)
        face_normals = np.array([normals(triangle[:, :3]) for triangle in faces], dtype='<f4')
        uv = faces[:, :, 3:].reshape(-1, 2).copy()
        uv[:, 0] = (uv[:, 0] - ATLAS[0]) / (ATLAS[2] - ATLAS[0])
        assert np.min(uv) >= 0 and np.max(uv) <= 1
        primitive = dict(attributes=dict(POSITION=accessor(positions, 'VEC3', 5126, 34962),
            NORMAL=accessor(np.repeat(face_normals, 3, axis=0), 'VEC3', 5126, 34962),
            TEXCOORD_0=accessor(uv, 'VEC2', 5126, 34962)),
            indices=accessor(np.arange(len(positions), dtype='<u4'), 'SCALAR', 5125, 34963), material=material)
        roots.append(len(document['nodes']))
        document['nodes'].append(dict(name=name, mesh=len(document['meshes'])))
        document['meshes'].append(dict(name=name, primitives=[primitive]))
    save_glb(document, binary, target)


def native(components, banks, target):
    records = list(components)
    for label, faces in banks:
        name = label.encode('utf8')
        prefix = struct.pack('>H', len(name)) + name + struct.pack('>BI', 1, len(faces))
        # The cap is outside the assigned investigation and provides a body
        # and sight boundary. Walking support remains the retained site grade.
        data = b''.join(struct.pack('>9fB', *triangle[:, :3].reshape(-1), 6) for triangle in faces)
        records.append((label, len(faces), prefix + data))
    target.write_bytes(struct.pack('>III', 0x48435332, len(records), sum(n for _, n, _ in records))
                       + b''.join(payload for _, _, payload in records))


def build(out, archive_path):
    out.mkdir(parents=True, exist_ok=True)
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    for name, expected in (line.split('\t') for line in manifest.decode('utf8').splitlines()):
        assert digest((PARENT / name).read_bytes()) == expected, name
    if archive_path:
        with archive_path.open('rb') as archive:
            assert file_digest(archive, 'sha256').hexdigest() == PARENT_ARCHIVE
        with ZipFile(archive_path) as archive:
            for name in (PARENT_STEM + '.glb', PARENT_STEM + '.hcs2', 'door-schedule.tsv', 'runtime-input.tsv', 'source-hashes.tsv'):
                assert archive.read('org/beckenburg/sites/wld-16/north-ridge/' + name) == (PARENT / name).read_bytes(), name
    components = split_native(PARENT / (PARENT_STEM + '.hcs2'))
    terrain = ground_triangles(components)
    banks, fit = [], []
    for name, points, direction, texture_origin in corners():
        profiles, anchors = sections(terrain, name, points, direction, texture_origin)
        triangles, volume = mesh(profiles)
        banks.append((name, triangles))
        fit.append(dict(name=name, triangles=len(triangles), volume_m3=round(volume, 4),
                        front_stations=points.tolist(), anchors=anchors))
    doc, data = read(PARENT / (PARENT_STEM + '.glb'))
    geometry = out / (STEM + '.glb')
    collision = out / (STEM + '.hcs2')
    model(doc, data, banks, geometry)
    native(components, banks, collision)
    original = (PARENT / 'runtime-input.tsv').read_bytes()
    header, _, payload = original.partition(b'\n')
    layout = out / 'runtime-input.tsv'
    newline = b'\r\n' if header.endswith(b'\r') else b'\n'
    layout.write_bytes(f'SOURCE\t{digest(geometry.read_bytes())}\t{digest(collision.read_bytes())}'.encode() + newline + payload)
    doors = out / 'door-schedule.tsv'
    doors.write_bytes((PARENT / doors.name).read_bytes())
    signed = {path.name: digest(path.read_bytes()) for path in (geometry, collision, layout, doors)}
    (out / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()), encoding='utf8', newline='\n')
    evidence = dict(parent_archive_sha256=PARENT_ARCHIVE, preserved_native_components=len(components),
                    texture_size=list(SIZE), corners=fit, signed=signed)
    (out / 'construction.json').write_text(json.dumps(evidence, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(dict(corners={name: len(faces) for name, faces in banks}, preserved=len(components), signed=signed), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='Check the signed North Ridge files against the retained Windows archive')
    args = parser.parse_args()
    build(args.output, args.archive)
