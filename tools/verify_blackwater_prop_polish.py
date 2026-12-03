"""Independently reimport Blackwater's replacement meshes and compare native collision."""

import argparse
import json
from pathlib import Path
from struct import unpack_from
import sys

import bpy
import numpy as np

sys.path.insert(0,str(Path(__file__).resolve().parent))
from append_static_glb import read
from bind_site_finishes import accessor
from build_college_electrical import bounds
from build_parish_vestry_fit import collision_records
from compose_room_terrain import split_native
from review_roster_macroterrain import sha
from verify_college_services import match_geometry


def verify(packet):
    manifest = dict(row.split('\t') for row in (packet/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    for name in ('blackwater-prop-polish.glb','blackwater-prop-polish.hcs2'):
        assert sha(packet/name)==manifest[name], name
    authored = json.loads((packet/'construction.json').read_bytes())
    expected = {row['name'] for row in authored['geometry']}
    physical = {name:(count,data) for name,count,data in split_native(packet/'blackwater-prop-polish.hcs2')}
    bpy.ops.wm.read_factory_settings(use_empty=True)
    model = packet/'blackwater-prop-polish.glb'
    bpy.ops.import_scene.gltf(filepath=str(model))
    document,binary = read(model)
    meshes = [node['mesh'] for node in document['nodes'] if node.get('name') in expected]
    assert len(meshes)==len(expected)
    checked = 0
    for index in meshes:
        for part in document['meshes'][index]['primitives']:
            attrs = part['attributes']
            assert set(attrs)=={'POSITION','NORMAL','TEXCOORD_0'}
            indexes = accessor(document,binary,part['indices']).reshape(-1,3)
            uv = accessor(document,binary,attrs['TEXCOORD_0']).astype(float)[indexes]
            delta = uv[:,1:]-uv[:,0,None]
            determinant = delta[:,0,0]*delta[:,1,1]-delta[:,0,1]*delta[:,1,0]
            assert np.isfinite(uv).all() and np.min(abs(determinant))>1e-10
            checked += len(indexes)

    for name in sorted(expected):
        obj = bpy.context.scene.objects[name]
        count, raw = physical[name]
        start = 2+len(name.encode())+5
        actual = [xyz for xyz,_ in collision_records(obj)]
        expected_faces = [unpack_from('>9f',raw,start+37*i) for i in range(count)]
        assert len(actual)==count and match_geometry(actual,expected_faces), name
        shader, = [n for n in obj.data.materials[0].node_tree.nodes if n.type=='BSDF_PRINCIPLED']
        normal, = shader.inputs['Normal'].links
        assert normal.from_node.type=='NORMAL_MAP'
        pixels, = normal.from_node.inputs['Color'].links
        assert pixels.from_node.image.colorspace_settings.name=='Non-Color'
        print(name,bounds([obj]),count)
    print(f'PASS reimported {len(expected)} models with {checked} finite UV triangles, exact collision, and packed normal shading')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('packet',type=Path)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    verify(args.packet.resolve())
