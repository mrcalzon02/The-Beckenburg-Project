"""Cut a real townward road through the retained Eight Pines south approach."""

import argparse
from collections import Counter, defaultdict
from hashlib import file_digest
import json
from pathlib import Path
import struct
from zipfile import ZipFile

import numpy as np

from append_static_glb import append, read
from bake_farmhouse_surfaces import coords, field, png
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_east_verge import elevation, normals, smooth
from build_eight_pines_north_ridge import TERRAIN_NODE, TERRAIN_RECORD, digest, fan, save_glb
from native_collision_packet import split_native


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-west-arrival-pass'
PARENT_STEM = 'motor-lodge-west-arrival'
PARENT_ARCHIVE = '40efcae524683cf18aba91dbe1f9c3ade8fb8fecede68022a43a24c1dea478b1'
STEM = 'motor-lodge-town-road'
L, R, JOIN, END = 21.5, 30.6, 72.0, 101.6
GATE_Z = 73.48
PORTAL_Z = 83.9593
ATLAS = (12.0, JOIN, 33.0, 105.0)
SIZE = (1536, 1280)
MATERIAL = 'Beckenburg site finish / Eight Pines / townward gravel and slate'
SIGN = 'Eight Pines townward roadside lodge sign'
SIGN_SOURCE = ROOT / 'development/levels/primitive-props-v1/models/level_blockout_motel_sign.glb'
SIGN_HASH = '3eb6702ea9073a8a1775660314fdccfda043c1b5172e71cf78a60f8cc97e8f8d'


def cut(triangle):
    """Keep the terrain outside the surveyed road cut in its original coordinates."""
    inside = list(triangle)
    pieces = []
    for axis, boundary, direction in ((0, L, 1), (0, R, -1), (2, JOIN, 1)):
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
        pieces.extend(fan(discard))
        inside = keep
    if next(fan(inside), None) is None:
        return [triangle], []
    return pieces, inside


def parent_mesh():
    doc, data = read(PARENT / (PARENT_STEM + '.glb'))
    (_, node, transform), = [entry for entry in active_nodes(doc) if entry[1].get('name') == TERRAIN_NODE]
    assert np.allclose(transform, np.eye(4))
    front = {}
    borders = {L: set(), R: set()}
    retained = []
    for part in doc['meshes'][node['mesh']]['primitives']:
        attributes = part['attributes']
        rows = np.column_stack([accessor(doc, data, attributes[name]).astype(float)
                                for name in ('POSITION', 'NORMAL', 'TEXCOORD_0')])
        triangles = rows[accessor(doc, data, part['indices']).reshape((-1, 3))]
        rest = []
        changed = False
        for tri in triangles:
            keep, section = cut(tri)
            rest.extend(keep)
            changed |= bool(section)
            for i, point in enumerate(section):
                x, y, z = point[:3]
                if abs(z - JOIN) < 1e-7:
                    key = round(x, 7)
                    assert abs(front.get(key, y) - y) < .00004
                    front[key] = y
                other = section[i - 1]
                if x in borders and abs(other[0] - x) < 1e-7:
                    ends = tuple(round(v, 6) for v in (y, z)), tuple(round(v, 6) for v in other[1:3])
                    if ends[0] != ends[1]:
                        borders[x].add(tuple(sorted(ends)))
        retained.append((part, rest if changed else None))
    assert min(front) == L and max(front) == R
    return doc, data, node, retained, front, borders


def border_track(edges):
    graph = defaultdict(set)
    for a, b in edges:
        graph[a].add(b)
        graph[b].add(a)
    head, = [point for point, links in graph.items() if len(links) == 1 and abs(point[1] - JOIN) < 1e-6]
    points = [head]
    visited = {head}
    while onward := graph[points[-1]] - visited:
        next_point, = onward
        points.append(next_point)
        visited.add(next_point)
    assert len(visited) == len(graph), (len(visited), len(graph))
    y, z = np.array(points).T
    keys = [JOIN]
    for j in range(1, len(points)):
        # Use climb as well as distance to preserve the ordered seam even
        # where the older bank turns back across its own projecting brow.
        nominal = z[j] + .34 * (y[j] - y[0])
        advance = max(.00005, .12 * np.linalg.norm(np.array(points[j]) - points[j - 1]))
        keys.append(max(nominal, keys[-1] + advance))
    return np.array(keys), y, z


def road(z):
    x = np.interp(z, (JOIN, 75.0, 78.7, PORTAL_Z, 89.8, 95.2, END), (26.0, 26.0, 26.62, 26.0, 24.82, 22.18, 20.57))
    width = np.interp(z, (JOIN, 75.0, PORTAL_Z, 91, END), (3.4, 3.4, 4.0, 3.43, 2.99))
    level = np.interp(z, (JOIN, 74.12, 77.6, 80, PORTAL_Z, 88, 94.5, END), (0, 0, -.14, -.30, -.37, -.25, .22, .72))
    return x, width, level


def border_at(track, edge, station, centre, width, level):
    keys, ys, zs = track
    if station <= keys[-1]:
        return edge, np.interp(station, keys, ys), np.interp(station, keys, zs)
    amount = smooth((station - keys[-1]) / 11.0)
    direction = -1 if edge == L else 1
    target_x = centre + direction * (width + 2.05 + .29 * np.sin(.43 * station + direction))
    target_y = level + 1.26 + .28 * np.sin(.48 * station + direction) + .17 * np.sin(1.35 * station)
    return (edge + amount * (target_x - edge), ys[-1] + amount * (target_y - ys[-1]),
            zs[-1] + station - keys[-1] + amount * (keys[-1] - zs[-1]))


def road_mesh(front, borders):
    west, east = border_track(borders[L]), border_track(borders[R])
    stations = sorted({*west[0], *east[0], *np.arange(72.15, 77.0, .21), *np.arange(77.1, END, .65),
                       JOIN, GATE_Z, PORTAL_Z, 74.12, END})
    front_x, front_y = np.array(sorted(front.items())).T
    datum = np.array((0, .06, .15, .23, .30, .385, .5, .615, .70, .77, .85, .94, 1))
    subdivisions = np.concatenate((datum, np.arange(15) / 14, (front_x - L) / (R - L)))
    fractions = np.unique(np.round(subdivisions, 7))
    rows = []
    for z in stations:
        cx, width, level = road(z)
        left_x, ly, lz = border_at(west, L, z, cx, width, level)
        right_x, ry, rz = border_at(east, R, z, cx, width, level)
        assert left_x < cx - width and right_x > cx + width, (z, left_x, right_x, cx, width)
        if z == JOIN:
            x = L + (R - L) * fractions
            rows.append(np.column_stack((x, np.interp(x, front_x, front_y), np.full(len(x), JOIN))))
            continue
        shoulder_l = cx - width - .12 - .04 * np.sin(.82 * z)
        shoulder_r = cx + width + .12 + .04 * np.sin(.66 * z + .3)
        if z <= 74.12:
            # The west verge doubles as a landing shelf at the pier. Keep a
            # capsule's downhill support under its whole footprint here.
            shoulder_l = 21.71 + .08 * smooth((z - 73.05) / (GATE_Z - 73.05))
            shoulder_r = 29.40
        elif z < 75.5:
            shoulder_l = 21.79 + smooth((z - 74.12) / (75.5 - 74.12)) * (shoulder_l - 21.79)
        outer_l, outer_r = shoulder_l - left_x, right_x - shoulder_r
        dl, dr = ly - level, ry - level
        crown = .032 * smooth((z - 74.1) / 3.2)
        x = (left_x, left_x + .18 * outer_l, left_x + .62 * outer_l, shoulder_l, cx - .79 * width,
             cx - .48 * width, cx, cx + .48 * width, cx + .79 * width, shoulder_r,
             right_x - .62 * outer_r, right_x - .18 * outer_r, right_x)
        y = (ly, level + .93 * dl, level + .53 * dl, level, level + .4 * crown,
             level + .78 * crown, level + crown, level + .78 * crown, level + .4 * crown, level,
             level + .53 * dr, level + .93 * dr, ry)
        depth = (lz, lz + .22 * (z - lz), lz + .62 * (z - lz), z, z, z, z, z, z, z,
                 rz + .62 * (z - rz), rz + .22 * (z - rz), rz)
        rows.append(np.column_stack(tuple(np.interp(fractions, datum, values) for values in (x, y, depth))))
    faces = []
    for a, b in zip(rows, rows[1:]):
        for i in range(len(a) - 1):
            faces.extend((np.array((a[i], b[i], a[i + 1])), np.array((a[i + 1], b[i], b[i + 1]))))
    return rows, np.array(faces), west, east


def bake():
    (x, z), _, _ = coords(ATLAS, SIZE)
    centre, width, _ = road(z)
    lane = x - centre
    broad = field(x, z, .82, 447) - .5
    silt = field(x, z, .21, 141) - .5
    stone = field(x, z, .085, 927) - .5
    dust = field(x, z, .041, 253) - .5
    grass = np.asarray((76, 93, 55)) + (34 * broad + 30 * silt + 27 * stone + 19 * dust)[:, :, None]
    slate = np.asarray((125, 107, 85)) + (39 * broad + 33 * silt + 27 * stone + 19 * dust)[:, :, None]
    scree = smooth((width + 1.22 + .38 * broad - np.abs(lane)) / .95)
    ground = grass + scree[:, :, None] * (slate - grass)
    tracks = np.exp(-((np.abs(lane + .14 * np.sin(z * .53)) - 1.36) / .38) ** 2)
    gravel = np.asarray((151, 139, 115)) + (31 * broad + 23 * silt + 26 * stone + 28 * dust - 13 * tracks)[:, :, None]
    road_mask = smooth((width + .08 + .34 * broad - np.abs(lane)) / .58)
    return png(np.clip(np.round(ground + road_mask[:, :, None] * (gravel - ground)), 0, 255).astype('u1'))


def render(doc, old, node, retained, faces, target):
    data = bytearray(old)

    def view(raw, target_type=None):
        data.extend(b'\0' * (-len(data) % 4))
        entry = dict(buffer=0, byteOffset=len(data), byteLength=len(raw))
        if target_type:
            entry['target'] = target_type
        doc['bufferViews'].append(entry)
        data.extend(raw)
        return len(doc['bufferViews']) - 1

    def pack(array, kind, component, target_type):
        item = dict(bufferView=view(array.tobytes(), target_type), count=len(array), type=kind, componentType=component)
        if kind == 'VEC3':
            item.update(min=array.min(axis=0).tolist(), max=array.max(axis=0).tolist())
        doc['accessors'].append(item)
        return len(doc['accessors']) - 1

    def primitive(material, triangles):
        vertices = np.concatenate(triangles).astype('<f4')
        attrs = dict(POSITION=pack(vertices[:, :3], 'VEC3', 5126, 34962),
                     NORMAL=pack(vertices[:, 3:6], 'VEC3', 5126, 34962),
                     TEXCOORD_0=pack(vertices[:, 6:8], 'VEC2', 5126, 34962))
        return dict(attributes=attrs, indices=pack(np.arange(len(vertices), dtype='<u4'), 'SCALAR', 5125, 34963), material=material)

    doc['images'].append(dict(bufferView=view(bake()), mimeType='image/png', name=MATERIAL))
    doc['samplers'].append(dict(magFilter=9729, minFilter=9987, wrapS=33071, wrapT=33071))
    doc['textures'].append(dict(sampler=len(doc['samplers']) - 1, source=len(doc['images']) - 1))
    doc['materials'].append(dict(name=MATERIAL, pbrMetallicRoughness=dict(
        baseColorTexture=dict(index=len(doc['textures']) - 1), metallicFactor=0, roughnessFactor=.93)))
    x0, z0, x1, z1 = ATLAS
    fresh = []
    for tri in faces:
        n = normals(tri)
        uv = np.column_stack(((tri[:, 0] - x0) / (x1 - x0), (tri[:, 2] + .28 * tri[:, 1] - z0) / (z1 - z0)))
        fresh.append(np.column_stack((tri, np.broadcast_to(n, (3, 3)), uv)))
    elements = [part if triangles is None else primitive(part['material'], triangles) for part, triangles in retained]
    elements.append(primitive(len(doc['materials']) - 1, fresh))
    node['mesh'] = len(doc['meshes'])
    doc['meshes'].append(dict(name='Eight Pines earthworks and continued town road', primitives=elements))
    save_glb(doc, data, target)


def terrain_collision(components, faces):
    records = []
    stats = Counter()
    for name, count, raw in components:
        if name != TERRAIN_RECORD:
            records.append((name, count, raw))
            stats['inherited_nonterrain_exact'] += 1
            continue
        label_end = 2 + len(name.encode('utf8'))
        closed, _ = struct.unpack_from('>BI', raw, label_end)
        rows = []
        for offset in range(label_end + 5, len(raw), 37):
            original = raw[offset:offset + 37]
            values = struct.unpack('>9fB', original)
            tri = np.array(values[:9]).reshape((3, 3))
            rest, removed = cut(tri)
            if removed:
                stats['intersected_parent_terrain'] += 1
                rows.extend(struct.pack('>9fB', *part.reshape(-1), values[-1]) for part in rest)
            else:
                stats['inherited_terrain_faces_exact'] += 1
                rows.append(original)
        for tri in faces:
            normal = normals(tri)
            support = normal[1] > 0 and np.linalg.norm(normal[[0, 2]]) <= .23 * normal[1]
            rows.append(struct.pack('>9fB', *tri.reshape(-1), 7 if support else 6))
        records.append((name, len(rows), raw[:label_end] + struct.pack('>BI', closed, len(rows)) + b''.join(rows)))
        stats['terrain_faces_after'] = len(rows)
    stats['new_road_faces'] = len(faces)
    return records, dict(stats)


def place_sign(source, assembled, records):
    assert digest(SIGN_SOURCE.read_bytes()) == SIGN_HASH
    append(source, SIGN_SOURCE, assembled, reuse_embedded_images=True)
    model, binary = read(assembled)
    roots = model['scenes'][model.get('scene', 0)]['nodes']
    node = model['nodes'][roots[-1]]
    assert 'mesh' in node and 'children' not in node
    x, z = 20.55, 82.30
    terrain, = [raw for name, _, raw in records if name == TERRAIN_RECORD]
    triangle = np.dtype([('vertices', '>f4', (3, 3)), ('flags', 'u1')])
    ground = np.frombuffer(terrain, dtype=triangle, offset=7 + len(TERRAIN_RECORD.encode('utf8')))['vertices']
    parts = model['meshes'][node['mesh']]['primitives']
    vertices = np.concatenate([accessor(model, binary, part['attributes']['POSITION']) for part in parts])
    sole_y = vertices[:, 1].min()
    soles = np.unique(vertices[np.isclose(vertices[:, 1], sole_y)][:, [0, 2]], axis=0)
    soils = [elevation(ground, x + float(dx), z + float(dz)) for dx, dz in soles]
    attachment_y = min(soils) - float(sole_y) - .085
    assert max(soils) - min(soils) < .12, soils
    for key in ('matrix', 'rotation', 'translation', 'scale'):
        node.pop(key, None)
    node.update(name=SIGN, translation=[x, attachment_y, z], extras=dict(source_asset=SIGN_SOURCE.stem))
    save_glb(model, binary, assembled)
    return dict(node=SIGN, asset=SIGN_SOURCE.stem, sha256=SIGN_HASH,
                foot_ground_y=[min(soils), max(soils)], translation=node['translation'])


def assemble_terrain(out):
    out.mkdir(parents=True, exist_ok=True)
    doc, raw, node, retained, front, borders = parent_mesh()
    rows, faces, left, right = road_mesh(front, borders)
    initial = out / 'road-terrain.glb'
    render(doc, raw, node, retained, faces, initial)
    road_model = out / 'road-and-sign.glb'
    records, stats = terrain_collision(split_native(PARENT / (PARENT_STEM + '.hcs2')), faces)
    sign = place_sign(initial, road_model, records)
    receipt = dict(seam_z=JOIN, clipped_x=[L, R], road_end_z=END, gate_z=GATE_Z,
                   planned_portal=[26, PORTAL_Z], left_retained_samples=len(left[0]), right_retained_samples=len(right[0]),
                   sections=len(rows), triangle_counts=stats, texture_size=list(SIZE), sign=sign)
    return road_model, records, receipt


def build(out, archive_path):
    from build_eight_pines_town_gate import build_gate

    signatures = (PARENT / 'source-hashes.tsv').read_bytes()
    for name, expected in (line.split('\t') for line in signatures.decode('utf8').splitlines()):
        assert digest((PARENT / name).read_bytes()) == expected, name
    if archive_path is not None:
        with archive_path.open('rb') as archive:
            assert file_digest(archive, 'sha256').hexdigest() == PARENT_ARCHIVE
        with ZipFile(archive_path) as archive:
            for name in (PARENT_STEM + '.glb', PARENT_STEM + '.hcs2', 'door-schedule.tsv', 'runtime-input.tsv', 'source-hashes.tsv'):
                assert archive.read('org/beckenburg/sites/wld-16/west-arrival/' + name) == (PARENT / name).read_bytes(), name
    road_model, records, receipt = assemble_terrain(out)
    gate_model = out / 'gate-fragment.glb'
    gate, gate_receipt = build_gate(gate_model, west_x=22.1, east_x=29.9, gate_z=GATE_Z, road_grade=0.0)
    model_file = out / (STEM + '.glb')
    collision = out / (STEM + '.hcs2')
    append(road_model, gate_model, model_file, reuse_embedded_images=True)
    combined = records + gate
    collision.write_bytes(struct.pack('>III', 0x48435332, len(combined), sum(n for _, n, _ in combined))
                          + b''.join(data for _, _, data in combined))
    original = (PARENT / 'runtime-input.tsv').read_bytes()
    header, _, payload = original.partition(b'\n')
    newline = b'\r\n' if header.endswith(b'\r') else b'\n'
    layout = out / 'runtime-input.tsv'
    layout.write_bytes(f'SOURCE\t{digest(model_file.read_bytes())}\t{digest(collision.read_bytes())}'.encode() + newline + payload)
    doors = out / 'door-schedule.tsv'
    doors.write_bytes((PARENT / doors.name).read_bytes())
    signed = {path.name: digest(path.read_bytes()) for path in (model_file, collision, layout, doors)}
    (out / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()), encoding='utf8', newline='\n')
    (out / 'construction.json').write_text(json.dumps(dict(parent_archive_sha256=PARENT_ARCHIVE, terrain=receipt,
        gate=gate_receipt, signed=signed), indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(dict(terrain=receipt, gate_components=len(gate), signed=signed), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='Check the signed source against the retained West Arrival Windows archive')
    args = parser.parse_args()
    build(args.output, args.archive)
