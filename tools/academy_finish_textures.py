"""Baked palette and metre-scale wear for the Academy's measured surfaces."""

from hashlib import sha256
import math
from pathlib import Path
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from bake_blackthorn_kitchen_floor import png

WET_ROOMS = {'visitor-wc', 'student-wc', 'student-shower', 'staff-ground-wc', 'staff-wash', 'lab-wash', 'washup', 'laundry'}
WORN_ROOMS = ('visitor-wc', 'student-wc', 'student-change', 'student-shower', 'study', 'dorm-3')
PALETTE = {
    'ashlar': ((120, 113, 97), (83, 79, 66)),
    'slate': ((73, 81, 81), (48, 56, 58)),
    'lime plaster': ((176, 164, 132), (151, 139, 113)),
    'sage wainscot': ((111, 114, 83), (75, 77, 56)),
    'wash glazed tile': ((176, 169, 139), (102, 103, 88)),
    'ceiling limewash': ((172, 164, 138), (137, 131, 112)),
    'worn oak': ((121, 86, 57), (76, 54, 39)),
    'stone flags': ((136, 128, 108), (88, 83, 69)),
    'residential ceramic': ((159, 166, 142), (81, 94, 78)),
}


def grid(width, height, metres_x, metres_y):
    x = (np.arange(width, dtype=np.float64) + .5) * metres_x / width
    y = (np.arange(height, dtype=np.float64) + .5) * metres_y / height
    return np.meshgrid(x, y)


def variation(x, y, seed):
    coarse = np.sin(2.37 * x + seed) * np.sin(1.81 * y + .3 * seed)
    mottled = np.cos(5.79 * x - 2.63 * y + .51 * seed) * np.sin(4.62 * y + 2.96 * x)
    fine = np.sin(16.85 * x + 12.37 * y + seed) * np.cos(22.41 * y - 7.70 * x)
    micro = np.sin(47.43 * x + 46.87 * y) * np.cos(62.13 * y - 28.17 * x + seed)
    return coarse, mottled, fine, micro


def hashed(column, row):
    mixed = np.sin(column * 127.1 + row * 311.7 + 149.37) * 43758.5453
    return mixed - np.floor(mixed)


def board_cells(x, z):
    width = .20
    column = np.floor(x / width)
    u = np.mod(x, width)
    length = 1.55 + 1.2 * hashed(column, -63.2)
    shifted = z + length * hashed(column, 24.8)
    row = np.floor(shifted / length)
    v = np.mod(shifted, length)
    joint_distance = np.minimum(np.minimum(u, width - u), np.minimum(v, length - v))
    joint = 1 - np.clip((joint_distance - .003) / .008, 0, 1)
    return joint, 2 * hashed(column, row) - 1


def cells(x, y, width, length, bond, edge):
    row = np.floor(y / length)
    offset = np.mod(row, bond) * width / bond if bond > 1 else 0
    u = np.mod(x + offset, width)
    v = np.mod(y, length)
    boundary = np.minimum(np.minimum(u, width - u), np.minimum(v, length - v))
    joint = 1 - np.clip((boundary - edge * .40) / edge, 0, 1)
    column = np.floor((x + offset) / width)
    tone = 2 * hashed(column, row) - 1
    return joint, tone, u, v


def color(vec, tint=0):
    return np.asarray(vec, dtype=np.float64)[None, None, :] + np.asarray(tint)[..., None]


def mixed(base, accent, mask):
    return base * (1 - mask[..., None]) + accent * mask[..., None]


def wall_atlas(key, x, y):
    coarse, mottled, fine, tiny = variation(x, y, len(key))
    primary, secondary = PALETTE[key]
    height = .00018 * fine + .0001 * tiny
    plaster = color(primary, 5.1 * coarse + 2.6 * mottled + 1.1 * fine + .5 * tiny)
    if key == 'ashlar':
        joint, tone, u, v = cells(x, y, .60, .30, 2, .013)
        stone = color(primary, 8 * tone + 6 * coarse + 3 * mottled + 2.4 * fine)
        mortar = color(secondary, 3.1 * mottled)
        pitting = np.maximum(0, tiny - .72) * (1 - joint)
        return mixed(stone, mortar, joint), -.0040 * joint + .0008 * pitting + .00065 * fine
    if key == 'slate':
        joint, tone, u, v = cells(x, y, .3125, .25, 2, .008)
        overlap = np.exp(-np.abs(v - .228) / .012)
        stone = color(primary, 8.7 * tone + 4.3 * coarse + 2.5 * fine - 8.2 * overlap)
        return mixed(stone, color(secondary, 2.0 * fine), joint), -.0037 * joint + .0022 * overlap + height
    if key == 'wash glazed tile':
        # Full-height atlas anchors the tile datum at the current 3.6 m room cap.
        floor_y = 3.6 - y
        tile, tone, _, _ = cells(x, y, .20, .20, 1, .005)
        tiled = floor_y <= 1.61
        taper = (floor_y <= .20) | ((floor_y >= 1.21) & (floor_y <= 1.41))
        cream = color(primary, 2.9 * tone + 1.6 * mottled + 1.1 * fine)
        band = color((97, 112, 87), 3.5 * tone + 1.3 * fine)
        chosen = np.where(taper[..., None], band, cream)
        relief = np.where(tiled, -.002 * tile + height * .24, height)
        return np.where(tiled[..., None], mixed(chosen, color(secondary, 2 * fine), tile),
                        color(PALETTE['lime plaster'][0], 4 * coarse + 1.7 * fine)), relief
    if key == 'sage wainscot':
        floor_y = 3.6 - y
        paint = floor_y <= 1.05
        column = np.mod(x, .40)
        joint = np.exp(-np.minimum(column, .40 - column) / .012)
        dust = np.exp(-floor_y / .13)
        chalk = color(PALETTE['lime plaster'][0], 4.7 * coarse + 2.5 * fine)
        low = color(primary, 3.5 * coarse + 2.5 * mottled - 13 * joint - 6 * dust)
        low -= np.asarray((1, 1, 1))[None, None, :] * ((floor_y > .94) & paint)[..., None] * 12
        return np.where(paint[..., None], low, chalk), height - .0028 * joint * paint
    return plaster, height


def distance_to_segment(x, z, a, b):
    dx, dz = b[0] - a[0], b[1] - a[1]
    length_sq = dx * dx + dz * dz
    if length_sq < .00001:
        return (x - a[0]) ** 2 + (z - a[1]) ** 2
    t = np.clip(((x - a[0]) * dx + (z - a[1]) * dz) / length_sq, 0, 1)
    return (x - a[0] - t * dx) ** 2 + (z - a[1] - t * dz) ** 2


def room_masks(x, z, room, placements, bounds, floor):
    lo_x, lo_z, hi_x, hi_z = bounds
    traffic = np.zeros_like(x)
    for name, points in placements['routes'].items():
        if abs(points[0][1] - floor) > .002:
            continue
        weight = .81 if name.startswith('L') else .58
        for a, b in zip(points, points[1:]):
            if (max(a[0], b[0]) < lo_x - .20 or min(a[0], b[0]) > hi_x + .20 or
                    max(a[2], b[2]) < lo_z - .20 or min(a[2], b[2]) > hi_z + .20):
                continue
            t = distance_to_segment(x, z, (a[0],a[2]), (b[0],b[2]))
            traffic = np.maximum(traffic, weight * np.exp(-t / .48 ** 2))
    fixtures = np.zeros_like(x)
    scuffs = np.zeros_like(x)
    for item in placements['working_faces']:
        if item['room'] != room:
            continue
        px, _, pz = item['stance']
        scuffs = np.maximum(scuffs, np.exp(-(((x - px) / .31) ** 2 + ((z - pz) / .29) ** 2)))
    for item in placements['placements'].values():
        if item['room'] != room:
            continue
        (ax,_,az), (bx,_,bz) = item['bounds']
        clearance = np.maximum(np.maximum(ax - x, x - bx), 0) ** 2 + np.maximum(np.maximum(az - z, z - bz), 0) ** 2
        fixtures = np.maximum(fixtures, np.exp(-clearance / .22 ** 2))
    wall = np.minimum(np.minimum(x - lo_x, hi_x - x), np.minimum(z - lo_z, hi_z - z))
    perimeter = np.exp(-wall / .19) * (1 - .72 * traffic)
    return traffic,fixtures,scuffs,perimeter,wall < .125


def floor_atlas(key, x, z, wear):
    coarse,mottled,fine,tiny = variation(x,z,16.5)
    primary,secondary = PALETTE[key]
    if wear is None:
        traffic,fixtures,scuffs,perimeter,border = (np.zeros_like(x) for _ in range(5))
    else:
        traffic,fixtures,scuffs,perimeter,border = wear
    rng_texture = 2.5 * coarse + 1.8 * mottled + 1.25 * fine + .4 * tiny
    dust = np.clip(.18 * perimeter + .18 * fixtures + .10 * scuffs,0,.35)
    polish = 8.5 * traffic * (1 - .4 * fixtures)
    if key == 'worn oak':
        joint,tone = board_cells(x,z)
        grain = np.sin(140 * x + 3 * np.sin(2.5 * z + coarse) + .65 * tone)
        wood = color(primary, 5.6 * tone + 4.0 * grain + rng_texture + polish)
        wood = mixed(wood,color(secondary,3.0 * fine),joint)
        pigment = mixed(wood,color((79,66,53),2.5 * mottled),dust)
        height = -.0026 * joint + .00046 * grain * (1 - .65 * traffic) + .00014 * fine
        return pigment,height
    if key == 'residential ceramic':
        joint,tone,u,v = cells(x,z,.20,.20,1,.006)
        top = color(primary, 4.8 * tone + rng_texture + 5.2 * traffic)
        edge = color(secondary,4.3 * tone + rng_texture)
        pigment = np.where(border[...,None],edge,top)
        damp = (.14 * fixtures + .15 * scuffs) * (.76 + .24 * mottled)
        pigment = mixed(pigment,color((95,100,79),2.2 * fine),damp)
        grout = color((105,107,93),2.5 * fine)
        return mixed(pigment,grout,joint), -.0021 * joint + .0002 * fine * (1 - .75 * traffic)
    joint,tone,u,v = cells(x,z,.50,.50,2,.009)
    warm = color(primary,6.9 * tone + rng_texture + 5.2 * traffic)
    warm = mixed(warm,color(secondary,2.4 * fine),joint)
    pigment = mixed(warm,color((90,78,64),2.1 * mottled),dust)
    return pigment, -.0028 * joint + .00072 * fine * (1 - .56 * traffic)


def bake_texture(folder, name, colors, height, size_x, size_y, repeat_u, repeat_v):
    rows, cols = height.shape
    x_edge = np.roll(height, -1, axis=1) - np.roll(height, 1, axis=1)
    y_edge = np.roll(height, -1, axis=0) - np.roll(height, 1, axis=0)
    if not repeat_u:
        x_edge[:,0],x_edge[:,-1] = height[:,1]-height[:,0],height[:,-1]-height[:,-2]
    if not repeat_v:
        y_edge[0],y_edge[-1] = height[1]-height[0],height[-1]-height[-2]
    sx, sy = -x_edge * cols / (2 * size_x), -y_edge * rows / (2 * size_y)
    normal = np.stack((sx,sy,np.ones_like(sx)),axis=2)
    unit = normal / np.linalg.norm(normal,axis=2)[...,None]
    assert np.max(np.abs(np.linalg.norm(unit,axis=2)-1)) < 1e-12
    encode = lambda data: np.clip(np.rint(data),0,255).astype(np.uint8).tobytes()
    albedo = png(encode(colors),cols,rows,True)
    normals = png(encode((unit*.5+.5)*255),cols,rows,False)
    part = name.replace(' ','-')
    (folder / f'{part}-albedo.png').write_bytes(albedo)
    (folder / f'{part}-normal.png').write_bytes(normals)
    return dict(name=name,albedo=albedo,normals=normals,width=cols,height=rows,metres=[size_x,size_y],
                color_sha256=sha256(albedo).hexdigest(),normal_sha256=sha256(normals).hexdigest(),
                texture_period=[repeat_u,repeat_v],peak_slope=float(np.max(np.hypot(sx,sy))))


def bake_all(folder, zones, placements):
    folder.mkdir(parents=True,exist_ok=True)
    maps = {}
    for key,size in {
        'ashlar':(512,384,3.60,2.40), 'slate':(384,384,2.50,2.00),
        'lime plaster':(256,256,3.00,2.70), 'sage wainscot':(384,384,2.40,3.60),
        'wash glazed tile':(384,512,2.40,3.60), 'ceiling limewash':(256,256,3.00,3.00),
        'worn oak':(384,384,2.40,4.00), 'stone flags':(384,384,3.00,3.00),
        'residential ceramic':(384,384,2.40,2.40),
    }.items():
        w,h,span_u,span_v = size
        x,y = grid(w,h,span_u,span_v)
        col,relief = floor_atlas(key,x,y,None) if key in ('worn oak','stone flags','residential ceramic') else wall_atlas(key,x,y)
        maps[key] = bake_texture(folder,key,col,relief,span_u,span_v,True,key not in ('sage wainscot','wash glazed tile'))
    # The ground cloister shell and the visitor/reception walls share this
    # exact face. One long datum preserves each room's different treatment
    # without two surfaces competing for the same pixel.
    x,y = grid(1280,320,20.0,3.60)
    world_x = x + 22
    lime_hue,lime_relief = wall_atlas('sage wainscot',np.mod(world_x,2.40),y)
    wash_hue,wash_relief = wall_atlas('wash glazed tile',np.mod(world_x,2.40),y)
    masonry,stone_relief = wall_atlas('ashlar',np.mod(world_x,3.60),np.mod(y-3.60,2.40))
    is_wash = (world_x >= 32) & (world_x < 36)
    hues = np.where((world_x < 32)[...,None],lime_hue,np.where(is_wash[...,None],wash_hue,masonry))
    relief = np.where(world_x < 32,lime_relief,np.where(is_wash,wash_relief,stone_relief))
    maps['visitor-cloister wall datum'] = bake_texture(folder,'visitor-cloister wall datum',hues,relief,20,3.60,False,False)
    for name in WORN_ROOMS:
        zone = zones[name]
        lo_x,lo_z,hi_x,hi_z = zone['bounds']
        w_span,h_span = hi_x-lo_x,hi_z-lo_z
        w = min(640,math.ceil(w_span*56/32)*32)
        h = min(640,math.ceil(h_span*56/32)*32)
        x,z = grid(w,h,w_span,h_span)
        x,z = x+lo_x,z+lo_z
        wear = room_masks(x,z,name,placements,zone['bounds'],zone['y'])
        kind = 'residential ceramic' if name in WET_ROOMS else 'stone flags' if name == 'student-change' else 'worn oak'
        color_values,relief = floor_atlas(kind,x,z,wear)
        maps[name] = bake_texture(folder,name,color_values,relief,w_span,h_span,False,False)
    return maps
