"""Fit the inhabited west approach between the office wall and south roadhead."""

import argparse
from hashlib import file_digest
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from append_static_glb import read
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_corner_returns import ground_at, ground_triangles, mesh, miter, model, native
from build_eight_pines_east_verge import elevation, smooth
from build_eight_pines_north_ridge import SIZE, SOURCES, digest, save_glb
from native_collision_packet import split_native


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-corner-returns-pass'
PARENT_STEM = 'motor-lodge-corner-returns'
PARENT_ARCHIVE = '86cc9a24a09a3d452132215e0c94e4b883fe93cab0a74f89184717939326275c'
STEM = 'motor-lodge-west-arrival'
RETURN = 'Eight Pines west arrival return'
PLANTS = {
    'level_camp_fern_refined': [(15.68, 53.20, .89, -.5), (15.46, 56.20, 1.11, 1.44), (16.87, 59.95, .93, .1),
                                (16.73, 63.78, 1.02, -.9), (16.58, 67.57, .86, .74), (16.46, 70.45, 1.04, 2.1)],
    'level_camp_pine_refined_b': [(15.72, 59.42, .51, 2.3), (16.28, 68.49, .48, -.83)],
}


def toe_at(z):
    # Keep the authored X18 turn clear, then carry the folded shoulder into
    # the staging edge after the turn has widened into the arrival apron.
    entry = .60 * smooth((z - 55.95) / 1.05) + .60 * smooth((z - 57.13) / .90)
    wall = .24 * smooth((50.16 - z) / .33)
    return 16.79 + entry - wall + .031 * np.sin(1.28 * (z - 50.06)) + .017 * np.sin(3.19 * (z - 50.00))


def sections(terrain):
    stations = sorted({49.97, 50.14, 50.38, 55.96, 56.19, 56.43, 56.65, 56.84,
                       56.96, 57.07, 57.25, 57.45, 57.70, 57.95, 58.08, 72.15, 72.32, 72.53, 72.76, 73.04,
                       *(float(z) for z in np.arange(50.55, 72.15, .58))})
    path = np.array([(toe_at(z), z) for z in stations])
    normals = miter(path, -1)
    distances = np.concatenate(([0], np.cumsum(np.linalg.norm(np.diff(path, axis=0), axis=1))))
    rows, anchors = [], []
    for root, away, distance in zip(path, normals, distances, strict=True):
        _, z = root
        width = 2.55 + .43 * np.sin(distance * .338 + .1) + .21 * np.sin(distance * .87)
        back = root + away * width
        toe_probe = root - away * .075
        back_probe = back.copy()
        buried = z <= 50.0 or z >= 72.32
        if buried:
            # Extend the closed volume into the office foundation and old
            # roadhead. Sample each visible shoulder outside the joint.
            toe_probe[1] = np.clip(toe_probe[1], 50.02, 72.15)
            back_probe[1] = np.clip(back_probe[1], 50.02, 72.15)
        toe_y = min(.12, ground_at(terrain, *toe_probe)) - .042
        back_y = ground_at(terrain, *back_probe) - .056
        crest = 1.97 + .14 * np.sin(distance * .67 + .43) + .09 * np.sin(distance * 1.51)
        brow = .271 + .018 * np.sin(distance * 1.17 + .63)
        floor = min(toe_y, back_y) - .21
        shoulder = toe_y + crest + .15 + .11 * np.sin(1.21 * distance)
        shoulder_low = back_y + .29 * (shoulder - back_y)
        # Maintain a monotone player-facing face. The slope behind it
        # varies in depth and height independently of the walking edge.
        depths = np.array((0, -.05, -.136, -.218, -brow, .33, width * .54, width, width, 0))
        heights = np.array((toe_y, toe_y + .22 * crest, toe_y + .51 * crest, toe_y + .79 * crest,
                            toe_y + crest, shoulder, shoulder_low, back_y, floor, floor))
        points = root + depths[:, None] * away
        positions = np.column_stack((points[:, 0], heights, points[:, 1]))
        v = np.array((.18, .27, .36, .46, .56, .65, .77, .94, 1, 0))
        rows.append(np.column_stack((positions, np.full(len(v), 17.0 + distance), v)))
        if not buried:
            anchors.extend(positions[[0, 7]].tolist())
    return rows, anchors, path


def landscape(target, faces):
    document, binary = read(target)
    roots = document['scenes'][document.get('scene', 0)]['nodes']
    actions = []
    for asset, locations in PLANTS.items():
        chosen = next(node for node in document['nodes'] if node.get('extras', {}).get('source_asset') == asset)
        path = ROOT / 'assets/runtime/models' / (asset + '.glb')
        expected, _ = SOURCES[asset]
        assert digest(path.read_bytes()) == expected, asset
        source, source_bytes = read(path)
        (_, native_node, frame), = [entry for entry in active_nodes(source) if 'mesh' in entry[1]]
        vertices = np.concatenate([accessor(source, source_bytes, part['attributes']['POSITION'])
                                   for part in source['meshes'][native_node['mesh']]['primitives']])
        low = min((vertices @ frame[:3, :3].T + frame[:3, 3])[:, 1])
        for index, (x, z, scale, yaw) in enumerate(locations, 1):
            assert x < toe_at(z) - .70
            ground = elevation(faces[:, :, :3], x, z)
            buried = .085 if 'pine' in asset else .045
            y = ground - low * scale - buried
            c, s = np.cos(yaw) * scale, np.sin(yaw) * scale
            pose = np.array(((c, 0, s, x), (0, scale, 0, y), (-s, 0, c, z), (0, 0, 0, 1))) @ frame
            label = f'Eight Pines west arrival {asset.removeprefix("level_camp_")} {index:02d}'
            roots.append(len(document['nodes']))
            document['nodes'].append(dict(name=label, mesh=chosen['mesh'], matrix=pose.T.reshape(-1).tolist(),
                                          extras=dict(source_asset=asset)))
            actions.append(dict(node=label, asset=asset, sha256=expected, center=[x, y, z], sampled_ground_y=ground,
                                buried_vertex_y=y + low * scale, scale=scale, heading=yaw))
    save_glb(document, binary, target)
    return actions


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
                assert archive.read('org/beckenburg/sites/wld-16/corner-returns/' + name) == (PARENT / name).read_bytes(), name
    components = split_native(PARENT / (PARENT_STEM + '.hcs2'))
    assert len(components) == 287
    terrain = ground_triangles(components, min_z=49, max_z=74)
    profiles, anchors, points = sections(terrain)
    faces, volume = mesh(profiles)
    solid = [(RETURN, faces)]
    doc, data = read(PARENT / (PARENT_STEM + '.glb'))
    geometry = out / (STEM + '.glb')
    model(doc, data, solid, geometry)
    planted = landscape(geometry, faces)
    collision = out / (STEM + '.hcs2')
    native(components, solid, collision)
    original = (PARENT / 'runtime-input.tsv').read_bytes()
    header, _, payload = original.partition(b'\n')
    newline = b'\r\n' if header.endswith(b'\r') else b'\n'
    # The existing route turns on the edge of the old ownership rectangle.
    # Give the physically supported recess at the fold the same room owner.
    office_turn = b'SPACE\twest office turn\t13\t17.35\t57\t19.4\t58.08\t0\t3\ttrue' + newline
    office_drive = b'SPACE\toffice drive\t13\t16.8\t50\t34\t57\t0\t3\ttrue' + newline
    assert payload.count(office_drive) == 1
    payload = payload.replace(office_drive, office_drive + office_turn)
    layout = out / 'runtime-input.tsv'
    layout.write_bytes(f'SOURCE\t{digest(geometry.read_bytes())}\t{digest(collision.read_bytes())}'.encode() + newline + payload)
    doors = out / 'door-schedule.tsv'
    doors.write_bytes((PARENT / doors.name).read_bytes())
    signed = {path.name: digest(path.read_bytes()) for path in (geometry, collision, layout, doors)}
    (out / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()), encoding='utf8', newline='\n')
    evidence = dict(parent_archive_sha256=PARENT_ARCHIVE, preserved_native_components=len(components), texture_size=list(SIZE),
                    crest_placements=planted, signed=signed)
    evidence['room_13_turn'] = dict(space='west office turn', x_min=17.35, x_max=19.4, z_min=57, z_max=58.08)
    evidence['return'] = dict(name=RETURN, triangles=len(faces), volume_m3=round(volume, 4),
                              front_stations=points.tolist(), anchors=anchors)
    (out / 'construction.json').write_text(json.dumps(evidence, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(dict(west_return_faces=len(faces), preserved=len(components), planted=len(planted), signed=signed), indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='Check the signed parent files against the retained corner-returns Windows archive')
    args = parser.parse_args()
    build(args.output, args.archive)
