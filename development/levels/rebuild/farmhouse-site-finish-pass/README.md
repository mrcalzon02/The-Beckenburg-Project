# Hollowmere Farm authored finishes

Hollowmere’s farmhouse has honey-toned boards and wheat lime plaster in the living areas, soft bedroom distemper upstairs, and quarry tiles under the prep station. Washhouse surfaces use muted blue-green milk paint. The barn has worn sawn boards, a compacted ground surface, and separate loft boards. Silvered horizontal siding, broken-coursed slate, and outbuilding shakes carry the approved farmstead concept across the exterior.

- [Parlour boards and lime plaster](../captures/farmhouse-site-finish-pass/parlour-fitted.png)
- [Children’s room distemper and pine ceiling](../captures/farmhouse-site-finish-pass/children-fitted.png)
- [Prep tiles and milk paint](../captures/farmhouse-site-finish-pass/prep-fitted.png)
- [Laundry finish](../captures/farmhouse-site-finish-pass/laundry-fitted.png)
- [Barn work aisle](../captures/farmhouse-site-finish-pass/barn-fitted.png)
- [Exterior boards from ground level](../captures/farmhouse-site-finish-pass/roof-and-siding-fitted.png)
- [Slate from the elevated material review camera](../captures/farmhouse-site-finish-pass/elevated-roof-detail-fitted.png)

Six floor atlases use measured circulation, weather-exposed doors, and 23 furniture footprints to place wear, damp, and edge deposits. The signed model binds 16 distinct material families to 2,933 existing triangles on 260 architectural nodes, within the native limits at 13,020,700 bytes and 63 embedded images. Native verification confirmed identical world-space triangles and windings, collision, room spaces, and fitted doors. The scoped UV changes leave the existing furnished scene in place. [Signed inputs and runtime digests](source-hashes.tsv)

The scene embeds tangent-space normal textures for all 16 materials. Blender reimport recovered every normal-map shader connection with non-color image sampling. The bake receipt measures the projected tangent frames and offline mip chains down to 1×1. The seven paired software views show the albedo through the native decoder and renderer. [Material bindings and offline mip measurements](surface-receipt.json)

The Windows archive `4307c6e10f1ef0d21586733d3c8f0293dc20c086e093a942cd3f0021ac90753b` loaded the signed finish through named and network dispatch, then resolved the prior furnished revision and stock legacy option. All 14 software captures reproduced the isolated renders byte for byte. The runtime mip policy accepts the 16 static diffuse maps, with 6,484,880 additional uncompressed RGBA bytes estimated for a full set of mip chains. [Exact package receipt](standard-receipt.json)

Rebuild with `blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_farmhouse_surfaces.py`. The review generator starts from the signed service-furnished variant and reproduces the embedded images and their projected UVs. Use `FarmhouseSiteFinishReview <output> --packaged <source-hashes.tsv>` with the game archive to reproduce the matching views for the `beckenburg.review.farmhouseSiteFinishes` revision.
