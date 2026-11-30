"""Fit Blackthorn's breakfast room, ballroom, bedrooms, and estate archive."""

import argparse
from dataclasses import dataclass
import json
from math import hypot, pi
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy
from mathutils import Matrix

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from append_static_glb import append
from build_blackthorn_drawing_furnishings import OUTPUT as BASE, STEM as BASE_STEM
from build_blackthorn_servants_furnishings import DOORS, RUNTIME, SOURCE, digest, path_id, write_json
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN, ROUGH
from build_parish_vestry_fit import collision_records, samples
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

STEM = 'blackthorn-domestic-furnishings'
OUTPUT = BASE.parent/'blackthorn-domestic-furnishing-pass'
LINKS = {'L11', 'L12', 'L13', 'L14', 'L30', 'L36', 'L37', 'L46', 'L47', 'L52'}


@dataclass(frozen=True)
class Placement:
    room: str
    name: str
    asset: str
    x: float
    z: float
    yaw: float = 0


MORNING = 'morning'
BALLROOM = 'ballroom'
GUEST = 'guest-a'
STAFF_A = 'staff-a'
STAFF_B = 'staff-b'
ARCHIVE = 'archive'
FLOOR_FURNITURE = (
    Placement(MORNING, 'breakfast table', 'dinner_table_1', 36.70, 48.10),
    Placement(MORNING, 'breakfast north chair', 'chair_mp_5', 36.70, 46.78),
    Placement(MORNING, 'breakfast south chair', 'chair_mp_5', 36.70, 49.52, pi),
    Placement(MORNING, 'breakfast west chair', 'chair_mp_5', 34.96, 48.10, pi/2),
    Placement(MORNING, 'breakfast east chair', 'chair_mp_5', 38.44, 48.10, -pi/2),
    Placement(MORNING, 'breakfast sideboard', 'level_lived_sideboard_worn', 30.25, 49.44, pi),
    Placement(BALLROOM, 'northwest ballroom sofa', 'sofa_1', 44.80, 31.20),
    Placement(BALLROOM, 'northeast ballroom sofa', 'sofa_1', 49.25, 31.20),
    Placement(BALLROOM, 'southwest ballroom sofa', 'sofa_1', 45.00, 48.83, pi),
    Placement(BALLROOM, 'southeast ballroom sofa', 'sofa_1', 49.55, 48.83, pi),
    Placement(BALLROOM, 'north ballroom side table', 'level_event_side_table_worn', 47.03, 31.48),
    Placement(BALLROOM, 'south ballroom side table', 'level_event_side_table_worn', 47.28, 48.54, pi),
    Placement(GUEST, 'guest double bed', 'bed_4', 9.65, 26.05, pi),
    Placement(GUEST, 'guest nightstand', 'bedside_table_1', 8.91, 27.82, pi/2),
    Placement(GUEST, 'guest wardrobe', 'wardrobe_mp_1', 14.68, 24.57),
    Placement(STAFF_A, 'second staff A bed', 'level_blockout_ward_bed', 32.55, 15.18),
    Placement(STAFF_A, 'staff A nightstand', 'bedside_table_1', 31.03, 14.55),
    Placement(STAFF_B, 'west staff B bed', 'bed_5', 35.30, 15.67, pi/2),
    Placement(STAFF_B, 'east staff B bed', 'bed_5', 38.70, 15.67, pi/2),
    Placement(STAFF_B, 'staff B nightstand', 'bedside_table_1', 37.00, 14.55),
    Placement(STAFF_B, 'staff B wardrobe', 'wardrobe_mp_1', 35.18, 19.24, pi),
    Placement(ARCHIVE, 'estate archive cabinet west', 'level_blockout_archive_cabinet', 29.35, 14.59, pi),
    Placement(ARCHIVE, 'estate archive cabinet centre', 'level_blockout_archive_cabinet', 30.85, 14.59, pi),
    Placement(ARCHIVE, 'estate archive cabinet east', 'level_blockout_archive_cabinet', 32.35, 14.59, pi),
    Placement(ARCHIVE, 'archive indexing desk', 'level_blockout_headmaster_desk', 31.10, 19.29, pi),
    Placement(ARCHIVE, 'archive indexing chair', 'chair_mp_5', 31.10, 18.28),
)

SURFACE_FURNITURE = (
    (Placement(MORNING, 'breakfast crockery', 'level_lived_kitchenware_worn', 36.71, 48.11), 'breakfast table'),
    (Placement(GUEST, 'guest bedside book', 'level_loose_book_worn', 8.91, 27.78, .21), 'guest nightstand'),
    (Placement(ARCHIVE, 'estate index book', 'open_book_mp_1', 31.43, 19.17, .06), 'archive indexing desk'),
)

WORK_PATHS = {
    'breakfast-north': (MORNING, ((34,46),(35.70,46.40),(35.70,47.23),(36.70,47.29))),
    'breakfast-south': (MORNING, ((34,46),(34.20,48.88),(35.64,48.94),(36.70,48.94))),
    'breakfast-west': (MORNING, ((34,46),(35.53,47.02),(35.53,48.10))),
    'breakfast-east': (MORNING, ((39.25,46),(37.86,46.96),(37.86,48.10))),
    'breakfast-sideboard': (MORNING, ((34,46),(31.80,46.70),(30.25,48.46))),
    'ballroom-north-rest': (BALLROOM, ((47,40),(47,33.0),(44.80,32.20))),
    'ballroom-south-rest': (BALLROOM, ((47,40),(47,46.80),(49.55,47.91))),
    'guest-bedside': (GUEST, ((12,27),(11.65,27.75),(10.13,27.75),(9.70,27.82))),
    'guest-bed-north': (GUEST, ((12,27),(12.10,25.50),(11.65,24.55),(9.40,24.55))),
    'guest-wardrobe': (GUEST, ((12,27),(13.25,26.70),(14.68,25.56))),
    'staff-a-beds': (STAFF_A, ((31,17),(31.04,16.23),(31.02,15.41))),
    'staff-b-beds': (STAFF_B, ((37,17),(37,16.14),(37,15.42))),
    'staff-b-storage': (STAFF_B, ((37,17.82),(36.21,18.37),(35.18,18.36))),
    'archive-cabinets': (ARCHIVE, ((34,17.5),(32.65,16.72),(29.35,15.52))),
    'archive-desk': (ARCHIVE, ((34,17.5),(32.37,17.83),(31.75,18.28))),
}

CHAIR_FACES = {
    'breakfast north chair': (0,1), 'breakfast south chair': (0,-1),
    'breakfast west chair': (1,0), 'breakfast east chair': (-1,0),
    'northwest ballroom sofa': (0,1), 'northeast ballroom sofa': (0,1),
    'southwest ballroom sofa': (0,-1), 'southeast ballroom sofa': (0,-1),
    'archive indexing chair': (0,1),
}
BED_HEADS = {'guest double bed': (-1,0), 'east staff B bed': (0,-1), 'west staff B bed': (0,-1)}


def source_paths():
    paths = {kind: BASE/f'{BASE_STEM}.{kind}' for kind in ('blend','glb','hcs2')}
    manifest = dict(row.split('\t') for row in (BASE/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    receipt = json.loads((BASE/'placements.json').read_bytes())
    layout = SOURCE/'authored-layout.json'
    assert all(digest(path) == receipt['output_sha256'][path_id(path)] for path in paths.values())
    assert digest(layout) == receipt['baseline'][path_id(layout)]
    schedules = (RUNTIME/'runtime-input.tsv', DOORS/'door-schedule.tsv', RUNTIME/'electrical-schedule.tsv')
    assert all(digest(path) == manifest[path.name] for path in (*schedules,paths['glb'],paths['hcs2']))
    return paths, layout, schedules


def fit_rooms(case, layout):
    zones = {zone['id']:zone for zone in layout['zones']}
    routes = [link for link in layout['links'] if link['id'] in LINKS]
    assert {link['id'] for link in routes} == LINKS and all(link['player_access'] == 'OPEN_ROUTE' for link in routes)
    traffic = list(samples(routes))
    obstacles = [o for o in case.scene.objects if o.type == 'MESH' and o.visible_get()
                 and not o.name.startswith('Floor ') and 'terrain' not in o.name.lower()]
    built = {}
    proof = {}

    def install(fit, support=None):
        zone = zones[fit.room]
        y = zone['y']
        if support is not None:
            hit, normal, _, _ = bvh(support).ray_cast(point(fit.x,y+1.60,fit.z),DOWN,1.52)
            assert hit is not None and normal.z > .99, fit.name
            y = hit.z + .0006
        parts, receipt = case.fit(fit.asset, fit.name, fit.room, fit.x, y, fit.z, yaw=fit.yaw, support=support)
        solid = bvh(parts)
        other = [obj for obj in obstacles if support is None or obj not in support]
        assert not bvh(other).overlap(solid), (fit.name,[obj.name for obj in other if bvh([obj]).overlap(solid)])
        (lo_x,lo_y,lo_z),(hi_x,_,hi_z) = receipt['bounds']
        x0,z0,x1,z1 = zone['bounds']
        assert x0+.12 <= lo_x < hi_x <= x1-.12 and z0+.12 <= lo_z < hi_z <= z1-.12, fit.name
        gap, link = min((hypot(max(lo_x-u,0,u-hi_x),max(lo_z-v,0,v-hi_z)),name)
                        for name,(u,h,v) in traffic if abs(h-zone['y']) < .03)
        assert gap >= .42, (fit.name,link,gap)
        for index, part in enumerate(parts,1):
            part.name = f'Blackthorn {fit.name} {index:02d}'
            part['role'] = 'supported Blackthorn domestic furnishing'
        obstacles.extend(parts)
        built[fit.name] = parts
        proof[fit.name] = dict(room=fit.room, at=[fit.x,lo_y,fit.z], nodes=[p.name for p in parts],
                               nearest_retained_route=link, route_centre_gap_m=round(gap,5), **receipt)

    for piece in FLOOR_FURNITURE:
        install(piece)
    for piece, support_name in SURFACE_FURNITURE:
        install(piece, built[support_name])
    fit_bedding(case,built,proof,obstacles)
    for name, (room, route) in WORK_PATHS.items():
        routes.append(dict(id=name, points=[(x,zones[room]['y'],z) for x,z in route]))
    return routes, proof


def fit_bedding(case, built, proof, obstacles):
    for label, (dx,dz) in BED_HEADS.items():
        bed = proof[label]
        x,y,z = bed['pivot']
        yaw = bed['yaw']+pi
        asset = 'level_bedding_double' if label=='guest double bed' else 'level_bedding_single'
        name = label+' linen'
        frame = Matrix.Translation(point(x,y-.025,z)) @ Matrix.Rotation(yaw,4,'Z')
        textile = case.place(asset,frame,name,'draped against the supported mattress',bed['room'])
        bed_parts = built[label]
        original, cloth = bvh(bed_parts), bvh(textile)
        assert original.overlap(cloth) and not cloth.overlap(bvh([p for p in obstacles if p not in bed_parts])), name
        heights = []
        for stride in (-.40,0,.40):
            probe = point(x+dx*stride,y+1.05,z+dz*stride)
            mattress = original.ray_cast(probe,DOWN,.6)[0]
            quilt = cloth.ray_cast(probe,DOWN,.6)[0]
            assert mattress is not None and quilt is not None and -.006 < quilt.z-mattress.z < .070, name
            heights.append(round(quilt.z-mattress.z,5))
        for index, part in enumerate(textile,1):
            part.name = f'Blackthorn {name} {index:02d}'
        obstacles.extend(textile)
        proof[name] = dict(room=bed['room'], asset=asset, sha256=digest(ROOT/'assets/runtime/models'/f'{asset}.glb'),
                           support=label, nodes=[p.name for p in textile], measured_quilt_m=heights, yaw=yaw)


def chandelier(case):
    label = 'Blackthorn ballroom chandelier'
    asset = ROUGH/'level_blockout_ballroom_chandelier.glb'
    x, z = 47.0, 40.0
    up = point(0,1,0)
    roof = bvh([obj for obj in case.scene.objects if obj.type == 'MESH' and obj.visible_get()])
    bearings = []
    for dx, dz in ((0,0),(-.08,-.08),(.08,-.08),(-.08,.08),(.08,.08)):
        hit, normal, _, _ = roof.ray_cast(point(x+dx,6.8,z+dz),up,.4)
        assert hit is not None and normal.z < -.99 and abs(hit.z-7.04) < .003, hit
        bearings.append(world(hit))
    prior = set(case.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(asset))
    created = set(case.scene.objects)-prior
    original, = [p for p in created if p.type == 'MESH']
    high = bounds([original])[1][1]
    piece = bpy.data.objects.new(label,original.data)
    case.scene.collection.objects.link(piece)
    piece.matrix_world = original.matrix_world.copy()
    piece.location += point(x,7.042-high,z)
    for node in created:
        bpy.data.objects.remove(node, do_unlink=True)
    piece['source_asset'] = asset.stem
    piece['zone'] = BALLROOM
    piece['role'] = 'chandelier founded at the ballroom ceiling plate'
    case.built.append(piece)
    bpy.context.view_layer.update()
    low, high = bounds([piece])
    assert low[1] > 5.45 and abs(high[1]-7.042) < .003
    mount = bvh([piece])
    for bx, by, bz in bearings:
        hit,n,_,_=mount.ray_cast(point(bx,by+.02,bz),DOWN,.035)
        assert hit is not None and n.z > .99 and abs(hit.z-by) <= .004, (bx,by,bz)
    return dict(node=piece.name, asset=path_id(asset), sha256=digest(asset), bounds=[low,high], ceiling_bearings=bearings)


def readback(installed, placements):
    directions = {}

    def spread(label, direction, min_height):
        fit = placements[label]
        x,y,z = fit['at']
        dx,dz = direction
        projections = []
        for name in fit['nodes']:
            part = installed[name]
            for vertex in part.data.vertices:
                u,h,v = world(part.matrix_world@vertex.co)
                if h-y >= min_height:
                    projections.append((u-x)*dx+(v-z)*dz)
        assert projections, label
        return min(projections),max(projections)

    for name, direction in CHAIR_FACES.items():
        high = 1.05 if 'sofa' in name else .83
        _, top = spread(name,direction,high)
        _, front = spread(name,direction,.15)
        assert top < -.13 and front > .20, (name,top,front)
        directions[name] = dict(front_xz=direction, highest_back_projection_m=round(top,4), forward_edge_m=round(front,4))
    for name, head in BED_HEADS.items():
        base, high = spread(name,head,.864)
        assert 1.19 < base < high < 1.39, (name,base,high)
        directions[name] = dict(head_toward_xz=head, headboard_extent_m=[round(base,4),round(high,4)])
        x,_,z = placements[name]['at']
        dx,dz = head
        pillow = []
        for node in placements[name+' linen']['nodes']:
            part = installed[node]
            for face in part.data.polygons:
                if 'pillow' in part.data.materials[face.material_index].name.lower():
                    for index in face.vertices:
                        u,_,v = world(part.matrix_world@part.data.vertices[index].co)
                        pillow.append((u-x)*dx+(v-z)*dz)
        assert pillow and .61 < min(pillow) < max(pillow) < 1.18, name
        directions[name]['pillow_toward_head_m'] = [round(min(pillow),5),round(max(pillow),5)]
    desk = bvh([installed[name] for name in placements['archive indexing desk']['nodes']])
    assert desk.ray_cast(point(31.10,7.75,18.67),point(0,0,1),.51)[0] is None
    assert desk.ray_cast(point(31.10,7.75,19.91),point(0,0,-1),.51)[0] is not None
    return directions


def build(output):
    original, layout, schedules = source_paths()
    bpy.ops.wm.open_mainfile(filepath=str(original['blend']))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    routes, placements = fit_rooms(case,json.loads(layout.read_bytes()))
    overhead = chandelier(case)
    output.mkdir(parents=True,exist_ok=True)
    targets = {kind:output/f'{STEM}.{kind}' for kind in original}
    with TemporaryDirectory(dir=output,prefix='furnishings-') as temporary:
        fragment = Path(temporary)/'room-furnishings.glb'
        export(fragment,case.built)
        retained_render = append(original['glb'],fragment,targets['glb'],reuse_embedded_images=True)
    old = split_native(original['hcs2'])
    added = native_write(original['hcs2'],targets['hcs2'],set(),case.built,
                         open_components={obj.name for obj in case.built},mesh_records=collision_records)
    after = split_native(targets['hcs2'])
    assert after[:len(old)] == old and len(after)==len(old)+len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(targets['blend']),compress=True)
    installed = import_scene(targets['glb'])
    for name, triangles in added:
        assert match_geometry([face for face,_ in triangles],[face for face,_ in collision_records(installed[name])]), name
    oriented = readback(installed,placements)
    manifest = output/'source-hashes.tsv'
    manifest.write_text(''.join(f'{p.name}\t{digest(p)}\n' for p in (targets['glb'],targets['hcs2'],*schedules)),
                        encoding='utf-8',newline='\n')
    route_file = output/'routes.tsv'
    route_file.write_text(''.join(route['id']+'\t'+'\t'.join(str(v) for p in route['points'] for v in p)+'\n' for route in routes),
                          encoding='utf-8',newline='\n')
    write_json(output/'placements.json',dict(source={path_id(p):digest(p) for p in (*original.values(),layout)},
        fitted={p.name:digest(p) for p in (*targets.values(),manifest,route_file)}, preserved_records=len(old),
        added_records=len(added), preserved_render=retained_render, placements=placements,
        orientation=oriented, chandelier=overhead))
    print(f'PASS {len(placements)} supported fittings and one mounted chandelier, {len(old)} retained native components')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.output.resolve())
