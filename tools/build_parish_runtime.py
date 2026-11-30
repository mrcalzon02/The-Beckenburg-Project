"""Bind the measured St. Brigid Parish packet to the native review mission."""

from hashlib import sha256
import json
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
REBUILD = ROOT / 'development/levels/rebuild'
SOURCE = REBUILD / 'native-foyer-door-pass/church'
OUTPUT = REBUILD / 'parish-runtime-review'
DOOR_LEAF = ROOT / 'assets/runtime/models/door_1_loose.glb'
# The saved terrain supports the reserved garden point at this measured elevation.
GROUNDS = (7, .029297322034835815, 7)

ANCHORS = {
    'nave': (22, 0, 20), 'vestibule': (22, 0, 36.5), 'parish-lobby': (16, 0, 32),
    'conversation-entry': (16, 0, 22), 'chancel': (22, 0, 9), 'chapel': (30, 0, 20),
    'vestry': (28.5, 0, 10), 'choir': (23.5, 3, 30), 'tower-stair': (14, 3, 33.1),
    'music-entry': (27.5, 3, 30), 'belfry': (14, 6, 29), 'crypt-memorial': (16, -3, 30),
    'grounds': GROUNDS, 'entry': (22, 0, 45),
}
DOORS = (
    ('CHURCH bay indexed door 0', 'L20', 'choir-stair', 'tower-stair', 1, 1, 1),
    ('CHURCH bay indexed door 1', 'L19', 'choir-stair', 'choir', 1, 1, 1),
    ('CHURCH bay indexed door 2', 'L24', 'crypt-stair', 'crypt-aisle', 1, 1, 1),
    ('CHURCH bay indexed door 3', 'L16', 'chapel', 'crypt-entry', 1, 1, 1),
    ('CHURCH bay indexed door 4', 'L21', 'choir', 'music-entry', 1, 1, 1),
    ('CHURCH bay indexed door 5', 'L22', 'music-entry', 'music-archive', 1, 1, 1),
    ('CHURCH bay indexed door 6', 'L23', 'music-entry', 'organ-service', 1, 1, 1),
    ('vestibule s exterior doorway', 'L02', 'vestibule', 'entry', 2, 1, 1),
    ('chapel e exterior doorway', 'L17', 'chapel', 'grounds', 1, 1, 1),
    ('vestry n exterior doorway', 'L18', 'vestry', 'grounds', 1, 1, 1),
)


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def owner(zone):
    return 13 if zone['kind'] == 'staging' else zone['owner']


def table(path, rows):
    content = ''.join('\t'.join(map(str, row)) + '\n' for row in rows)
    path.write_text(content, encoding='utf-8', newline='\n')


def door_rows(zones, frames):
    leaf = digest(DOOR_LEAF)
    for identifier, (name, _, a, b, leaves, hinge, swing) in enumerate(DOORS, 1500):
        frame = frames[name]
        axis, plane = frame['axis'], frame['boundary']
        x, z = (frame['along'], plane) if axis == 'z' else (plane, frame['along'])
        start, end = frame.get('frame_span', (plane - .12, plane + .12))
        yield (identifier, name, a, b, owner(zones[a]), owner(zones[b]), x, frame['sill_y'], z,
               frame['clear_width'], axis, start, end, frame['clear_height'], leaves, hinge, swing, leaf)


def open_rows(zones, layout):
    fitted = {door[1] for door in DOORS}
    for link in layout['links']:
        a, b = zones[link['a']], zones[link['b']]
        if (link['id'] in fitted or owner(a) == owner(b)
                or not a['gameplay_eligible'] or not b['gameplay_eligible']):
            continue
        point = link.get('threshold') or link['points'][len(link['points']) // 2]
        normal_z = a['bounds'][3] == b['bounds'][1] or b['bounds'][3] == a['bounds'][1]
        kind = 'stair' if link['kind'] == 'stairs' else 'trail'
        yield (1600 + int(link['id'][1:]), owner(a), owner(b), *point, link['width'],
               'z' if normal_z else 'x', kind)
    yield (1699, 13, 14, 19.872, .50, 51, 1.32, 'x', 'trail')


def build():
    layout_path = SOURCE / 'authored-layout.json'
    layout = json.loads(layout_path.read_bytes())
    construction = json.loads((SOURCE / 'construction.json').read_bytes())
    geometry = {'fitted-approaches.glb': construction['glb_sha256'],
                'fitted-approaches.hcs2': construction['physics_sha256']}
    if digest(layout_path) != construction['layout_sha256']:
        raise ValueError('Parish authored layout differs from the selected construction')
    if any(digest(SOURCE / name) != identity for name, identity in geometry.items()):
        raise ValueError('Parish render or collision export differs from the selected construction')

    zones = {zone['id']: zone for zone in layout['zones']}
    frames = {frame['id']: frame for frame in layout['authored_doorways']}
    rows = []
    for name, zone in zones.items():
        outside = str(zone['kind'] in ('outside', 'staging')).lower()
        volume = name, owner(zone), *zone['bounds'], zone['y'], zone['height'], outside
        if name in ANCHORS:
            rows.append(('ROOM', *volume, zone['name'], *ANCHORS[name]))
        else:
            rows.append(('SPACE', *volume))
    rows.extend(('STEP', name) for name in construction['stair_components'])
    for rite in layout['rituals']:
        point = GROUNDS if rite['zone'] == 'grounds' else rite['point']
        rows.append(('RITUAL', rite['rite'].lower(), owner(zones[rite['zone']]), *point))
    rows.extend(('OPEN', *record) for record in open_rows(zones, layout))
    rows.extend(('POINT', *point, 'arrival') for point in layout['staging']['cargo_route'])
    for link in layout['links']:
        if link['kind'] == 'stairs':
            rows.extend(('POINT', *point, link['id']) for point in link['points'])

    OUTPUT.mkdir(parents=True, exist_ok=True)
    table(OUTPUT / 'runtime-input.tsv', rows)
    table(OUTPUT / 'door-schedule.tsv', door_rows(zones, frames))
    table(OUTPUT / 'electrical-schedule.tsv', ())
    geometry.update((name, digest(OUTPUT / name))
                    for name in ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv'))
    table(OUTPUT / 'source-hashes.tsv', geometry.items())


if __name__ == '__main__':
    build()
