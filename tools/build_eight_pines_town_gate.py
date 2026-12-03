"""Author the fixed maintenance grille at the Eight Pines townward boundary."""

import argparse
import json
import math
import struct
from pathlib import Path

from build_eight_pines_north_ridge import save_glb


PREFIX = 'Eight Pines town gate '
BODY_AND_OPTICAL = 0x02 | 0x04
STONE = 0
MORTAR = 1
CAPSTONE = 2
STEEL = 3
HARDWARE = 4
KICKPLATE = 5

MATERIALS = (
    ('Town gate weathered cut stone', (0.18, 0.166, 0.135), 0.0, 0.96),
    ('Town gate recessed masonry joint', (0.106, 0.100, 0.084), 0.0, 0.98),
    ('Town gate pale coping stone', (0.236, 0.218, 0.180), 0.0, 0.89),
    ('Town gate worn green steel', (0.073, 0.112, 0.094), 0.45, 0.67),
    ('Town gate iron fittings', (0.094, 0.078, 0.055), 0.61, 0.73),
    ('Town gate painted kickplate', (0.091, 0.128, 0.105), 0.36, 0.79),
)


def square_frustum(x, z, lo, hi, lower_x, lower_z, upper_x, upper_z):
    points = [
        (x + offset_x, y, z + offset_z)
        for y, half_x, half_z in ((lo, lower_x, lower_z), (hi, upper_x, upper_z))
        for offset_x, offset_z in ((-half_x, -half_z), (half_x, -half_z),
                                   (half_x, half_z), (-half_x, half_z))
    ]
    bottom = (0, 1, 2, 3)
    top = (7, 6, 5, 4)
    sides = [(i, i + 4, (i + 1) % 4 + 4, (i + 1) % 4) for i in range(4)]
    return points, (bottom, top, *sides)


def face_normal(a, b, c):
    ux, uy, uz = (b[i] - a[i] for i in range(3))
    vx, vy, vz = (c[i] - a[i] for i in range(3))
    normal = (uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
    length = math.hypot(*normal)
    return tuple(value / length for value in normal)


class GateAsset:
    def __init__(self):
        self.binary = bytearray()
        self.records = []
        self.document = {
            'asset': {'version': '2.0', 'generator': 'Beckenburg Eight Pines town gate'},
            'scene': 0,
            'scenes': [{'nodes': []}],
            'buffers': [{'byteLength': 0}],
            'bufferViews': [],
            'accessors': [],
            'nodes': [],
            'meshes': [],
            'materials': [
                {'name': name, 'pbrMetallicRoughness': {'baseColorFactor': [*color, 1.0],
                                                      'metallicFactor': metallic,
                                                      'roughnessFactor': roughness}}
                for name, color, metallic, roughness in MATERIALS
            ],
        }

    def accessor(self, values, format_code, target, component, accessor_type, bounds=None):
        payload = struct.pack('<' + format_code * len(values), *values)
        doc = self.document
        self.binary.extend(b'\0' * (-len(self.binary) % 4))
        row = {'buffer': 0, 'byteOffset': len(self.binary), 'byteLength': len(payload), 'target': target}
        view = len(doc['bufferViews'])
        doc['bufferViews'].append(row)
        self.binary.extend(payload)
        index = len(doc['accessors'])
        count = len(values) // {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3}[accessor_type]
        row = {'bufferView': view, 'componentType': component, 'count': count, 'type': accessor_type}
        if bounds is not None:
            row['min'], row['max'] = bounds
        doc['accessors'].append(row)
        return index

    def frustum(self, name, material, x, z, lo, hi, lower_x, lower_z, upper_x, upper_z):
        points, sides = square_frustum(x, z, lo, hi, lower_x, lower_z, upper_x, upper_z)
        # Store and compare the same float32 positions in the render and collision packets.
        points = [struct.unpack('<3f', struct.pack('<3f', *point)) for point in points]
        positions, normals, indices = [], [], []
        name = PREFIX + name
        encoded_name = name.encode('utf8')
        face_count = 2 * len(sides)
        collision = bytearray(struct.pack('>H', len(encoded_name)) + encoded_name
                              + struct.pack('>BI', 1, face_count))
        triangle = struct.Struct('>9fB')
        for face in sides:
            corners = [points[corner] for corner in face]
            start = len(positions) // 3
            normal = face_normal(*corners[:3])
            for point in corners:
                positions.extend(point)
                normals.extend(normal)
            for a, b, c in ((0, 1, 2), (0, 2, 3)):
                indices.extend((start + a, start + b, start + c))
                collision.extend(triangle.pack(*corners[a], *corners[b], *corners[c], BODY_AND_OPTICAL))
        bounds = ([min(axis) for axis in zip(*points)], [max(axis) for axis in zip(*points)])
        position_accessor = self.accessor(positions, 'f', 34962, 5126, 'VEC3', bounds)
        normal_accessor = self.accessor(normals, 'f', 34962, 5126, 'VEC3')
        index_accessor = self.accessor(indices, 'H', 34963, 5123, 'SCALAR')
        doc = self.document
        index = len(doc['meshes'])
        doc['meshes'].append({'name': name, 'primitives': [
            {'attributes': {'POSITION': position_accessor, 'NORMAL': normal_accessor},
             'indices': index_accessor, 'material': material},
        ]})
        doc['nodes'].append({'name': name, 'mesh': index})
        doc['scenes'][0]['nodes'].append(index)
        self.records.append((name, face_count, bytes(collision)))

    def box(self, name, material, x0, x1, y0, y1, z0, z1):
        half_x, half_z = (x1 - x0) / 2, (z1 - z0) / 2
        self.frustum(name, material, (x0 + x1) / 2, (z0 + z1) / 2, y0, y1,
                     half_x, half_z, half_x, half_z)


def build_gate(fragment_glb, west_x=22.1, east_x=29.9, gate_z=73.48, road_grade=0.0):
    """Write the render fragment and return its named HCS2 records and reach measurements."""
    if east_x - west_x < 2.0:
        raise ValueError('Gate masonry requires at least 2 m between pier axes')
    asset = GateAsset()
    y = road_grade
    z = gate_z
    for side, x in (('west', west_x), ('east', east_x)):
        asset.frustum(f'{side} buried footing', STONE, x, z, y - .52, y + .14,
                      .49, .46, .429, .403)
        # The narrow darker core closes the slightly inset bed joints between stone courses.
        asset.frustum(f'{side} masonry joints', MORTAR, x, z, y + .12, y + 2.12,
                      .429, .407, .429, .407)
        for number in range(5):
            bottom = .128 + number * .395
            lower_x = .445
            lower_z = .414
            asset.frustum(f'{side} stone course {number + 1}', STONE, x, z,
                          y + bottom, y + bottom + .379,
                          lower_x, lower_z, lower_x, lower_z)
        asset.frustum(f'{side} coping bed', CAPSTONE, x, z, y + 2.087, y + 2.153,
                      .37, .366, .45, .432)
        asset.frustum(f'{side} sloped coping', CAPSTONE, x, z, y + 2.146, y + 2.277,
                      .45, .432, .375, .36)

    west_edge, east_edge = west_x + .325, east_x - .325
    seam = (west_x + east_x) / 2
    front = z - .053
    kickplate_top = y + .12
    asset.box('buried threshold', CAPSTONE, west_edge, east_edge,
              y - .235, y - .02, z - .12, z + .12)
    asset.box('center seam', HARDWARE, seam - .064, seam + .064,
              y + .042, y + 2.17, z - .103, z + .092)
    asset.box('lock keeper', HARDWARE, seam - .117, seam + .117,
              y + 1.016, y + 1.182, front + .027, z + .112)

    bar_width = .046
    clearances = {}
    for side, pier, x0, x1 in (('west', west_x, west_edge, seam + .012),
                               ('east', east_x, seam - .012, east_edge)):
        # Keep the low continuous plate behind the bars so a capsule stopped in
        # an optical slit can descend to the road without catching on a lip.
        asset.box(f'{side} kickplate', KICKPLATE, x0, x1, y + .045, kickplate_top, front + .030, z + .09)
        asset.box(f'{side} kickplate hem', STEEL, x0, x1, y + .097, y + .146, front + .027, z + .098)
        asset.box(f'{side} head rail', STEEL, x0, x1, y + 2.071, y + 2.17, front, z + .09)
        jamb_x = pier + (.378 if side == 'west' else -.378)
        asset.box(f'{side} jamb', STEEL, jamb_x - .066, jamb_x + .066,
                      y - .03, y + 2.153, z - .101, z + .105)
        for label, hinge_y in (('lower', .52), ('upper', 1.86)):
            asset.box(f'{side} {label} hinge strap', HARDWARE, jamb_x - .125, jamb_x + .125,
                      y + hinge_y - .045, y + hinge_y + .045, front + .027, z + .074)

        opening_left = jamb_x + .066 if side == 'west' else seam + .064
        opening_right = seam - .064 if side == 'west' else jamb_x - .066
        opening_width = opening_right - opening_left
        bar_count = math.ceil(opening_width / (bar_width + .155))
        spacing = opening_width / bar_count
        for bar in range(bar_count):
            x = opening_left + (bar + .5) * spacing
            asset.box(f'{side} bar {bar + 1:02}', STEEL, x - bar_width / 2, x + bar_width / 2,
                      y - .03, y + 2.09, front, z + .053)
        clearances[side] = {
            'opening_x': [opening_left, opening_right],
            'bar_count': bar_count,
            'first_bar_x': opening_left + spacing / 2,
            'bar_spacing': spacing,
            'clear_gap': spacing - bar_width,
        }

    fragment_glb = Path(fragment_glb)
    fragment_glb.parent.mkdir(parents=True, exist_ok=True)
    save_glb(asset.document, asset.binary, fragment_glb)
    receipt = {
        'gate_z': gate_z,
        'road_grade': road_grade,
        'front_z': front,
        'pier_x_bounds': [[west_x - .49, west_x + .49], [east_x - .49, east_x + .49]],
        'pier_z_bounds': [z - .46, z + .46],
        'pier_min_y': y - .52,
        'pier_max_y': y + 2.277,
        'kickplate_top': kickplate_top,
        'bar_width': bar_width,
        'max_clear_bar_gap': max(leaf['clear_gap'] for leaf in clearances.values()),
        'leaves': clearances,
        'components': len(asset.records),
        'triangles': sum(faces for _, faces, _ in asset.records),
    }
    return asset.records, receipt


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path, help='Directory for the gate fragment and HCS2 packet')
    args = parser.parse_args()
    records, metrics = build_gate(args.output / 'town-gate.glb')
    packet_header = struct.pack('>III', 0x48435332, len(records), metrics['triangles'])
    (args.output / 'town-gate.hcs').write_bytes(packet_header + b''.join(raw for _, _, raw in records))
    print(json.dumps(metrics, indent=2))
