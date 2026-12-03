"""Build the named Academy packet from the measured threshold source."""

import argparse
from hashlib import sha256
import json
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
REBUILD = ROOT / 'development/levels/rebuild'
SOURCE = REBUILD / 'flush-porch-and-threshold-pass/academy'
OUTPUT = REBUILD / 'academy-runtime-review'
STEM = 'surveyed-thresholds'
LEAF = ROOT / 'assets/runtime/models/door_1_loose.glb'

ANCHORS = {
    'west': (20.5, 0, 31), 'reception': (27, 0, 49), 'lecture': (51, 0, 38.5),
    'lab': (49, 0, 24), 'dining': (28, 0, 14), 'office': (15, 0, 14),
    'reading': (13, 0, 37), 'upper-west': (20.5, 3.6, 31), 'dorm-1': (25, 3.6, 10),
    'dorm-3': (37, 3.6, 10), 'study': (51, 3.6, 38.5), 'archive': (10, -3, 30),
    'quad': (32, 0, 32), 'entry': (32.5, 0, 61.5),
}

# The study and archive use the existing 1.30 m masonry openings. Their jambs
# and lintels are preserved in the threshold source, unlike the wider indexed
# exterior frames, which already have their own authored records.
INTERIOR_FRAMES = {
    'ACADEMY-study-west': dict(axis='x', boundary=45, along=38, sill_y=3.6,
        clear_width=1.30, clear_height=2.45, frame_span=(44.92, 45.08)),
    'ACADEMY-archive-south': dict(axis='z', boundary=38, along=10, sill_y=-3,
        clear_width=1.30, clear_height=2.45, frame_span=(37.92, 38.08)),
}
FITTED = (
    (1700, 'ACADEMY-arrival-reception-south-27', 'L03', 2, 1, 1),
    (1701, 'ACADEMY-east-stair-east-50', 'L42', 2, 1, 1),
    (1702, 'ACADEMY-study-west', 'L58', 1, 1, 1),
    (1703, 'ACADEMY-archive-south', 'L60', 1, 1, -1),
)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def table(path, rows):
    content = ''.join('\t'.join(map(str, row)) + '\n' for row in rows)
    path.write_text(content, encoding='utf-8', newline='\n')


def door_rows(zones, links, frames):
    leaf = digest(LEAF)
    for identifier, name, link_id, count, hinge, swing in FITTED:
        frame, link = frames[name], links[link_id]
        a, b = link['a'], link['b']
        axis, plane = frame['axis'], frame['boundary']
        x, z = (frame['along'], plane) if axis == 'z' else (plane, frame['along'])
        yield (identifier, name, a, b, zones[a]['owner'], zones[b]['owner'], x, frame['sill_y'], z,
               frame['clear_width'], axis, *frame['frame_span'], frame['clear_height'], count, hinge, swing, leaf)


def open_rows(zones, links):
    fitted = {item[2] for item in FITTED}
    for identifier, link in links.items():
        a, b = zones[link['a']], zones[link['b']]
        if identifier in fitted or a['owner'] == b['owner'] or link['player_access'] != 'OPEN_ROUTE':
            continue
        point = (27, 0, 55) if identifier == 'L02' else link.get('threshold', link['points'][0])
        normal_z = a['bounds'][3] == b['bounds'][1] or b['bounds'][3] == a['bounds'][1]
        kind = 'stair' if link['kind'] == 'stairs' else 'trail'
        yield (1800 + int(identifier[1:]), a['owner'], b['owner'], *point, link['width'],
               'z' if normal_z else 'x', kind)


def build(output):
    layout_path = SOURCE / 'authored-layout.json'
    layout = json.loads(layout_path.read_bytes())
    construction = json.loads((SOURCE / 'construction.json').read_bytes())
    geometry = {STEM + '.glb': construction['glb_sha256'], STEM + '.hcs2': construction['physics_sha256']}
    if digest(layout_path) != construction['layout_sha256']:
        raise ValueError('Academy layout differs from the selected threshold construction')
    if any(digest(SOURCE / name) != identity for name, identity in geometry.items()):
        raise ValueError('Academy render or collision export differs from the selected construction')

    zones = {zone['id']: zone for zone in layout['zones']}
    links = {link['id']: link for link in layout['links']}
    frames = {frame['id']: frame for frame in layout['authored_doorways']} | INTERIOR_FRAMES
    rows = []
    for name, zone in zones.items():
        accessible = zone['player_access'] == 'OPEN_SEARCH'
        outside = str(zone['kind'] in ('outside', 'staging')).lower()
        volume = name, zone['owner'], *zone['bounds'], zone['y'], zone['height'], outside
        if name in ANCHORS:
            assert accessible
            rows.append(('ROOM', *volume, zone['name'], *ANCHORS[name]))
        else:
            rows.append(('SPACE', *volume, 'open' if accessible else 'sealed'))
    rows.extend(('STEP', name) for name in construction['stair_components'])
    for rite in layout['rituals']:
        zone = zones[rite['zone']]
        assert zone['gameplay_eligible']
        rows.append(('RITUAL', rite['rite'].lower(), zone['owner'], *rite['point']))
    rows.extend(('OPEN', *record) for record in open_rows(zones, links))
    rows.extend(('POINT', *point, 'arrival') for point in layout['staging']['cargo_route'])
    for link in links.values():
        if link['player_access'] == 'OPEN_ROUTE':
            rows.extend(('POINT', *point, link['id']) for point in link['points'])

    output.mkdir(parents=True, exist_ok=True)
    table(output / 'runtime-input.tsv', rows)
    table(output / 'door-schedule.tsv', door_rows(zones, links, frames))
    table(output / 'electrical-schedule.tsv', ())
    geometry.update((name, digest(output / name))
                    for name in ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv'))
    table(output / 'source-hashes.tsv', geometry.items())


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=OUTPUT)
    build(parser.parse_args().output)
