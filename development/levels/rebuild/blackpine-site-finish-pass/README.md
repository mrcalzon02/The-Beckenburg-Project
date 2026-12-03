# Blackpine occupied-room finishes

The Blackpine palette builds on the furnished camp. Its floor and wall maps use the original logging-camp board, the wet timber and dust design direction, and measured fixture coordinates. [Furnished source](../blackpine-functional-furnishing-pass/README.md) · [Signed materials and measurements](surface-receipt.json)

| Space | Floor and lining | Where wear accumulates |
| --- | --- | --- |
| Mess hall | Scrubbed fir and ochre boards | Kitchen and yard entries, both table rows, and soot near the west hearth |
| Mess kitchen | Red kiln tiles and sage washboards | Damp around the sink, char by the range, and worn grout along the two entries |
| Foreman cabin | Narrow waxed boards and pale limewash | The south entrance, writing area, hearth and bed approach |
| Logging cabin | Wide saw-cut boards and resin-dark lining | Cabin doors, bed and stove approaches, and sawdust along lower-traffic board edges |

| Native software view | Furnished source | Authored surfaces |
| --- | --- | --- |
| Mess aisle | [Before](../captures/blackpine-site-finish-pass/mess-aisle-source.png) | [After](../captures/blackpine-site-finish-pass/mess-aisle-fitted.png) |
| Kitchen prep | [Before](../captures/blackpine-site-finish-pass/kitchen-prep-source.png) | [After](../captures/blackpine-site-finish-pass/kitchen-prep-fitted.png) |
| Foreman cabin | [Before](../captures/blackpine-site-finish-pass/foreman-limewash-source.png) | [After](../captures/blackpine-site-finish-pass/foreman-limewash-fitted.png) |
| Logging cabin | [Before](../captures/blackpine-site-finish-pass/logging-cabin-source.png) | [After](../captures/blackpine-site-finish-pass/logging-cabin-fitted.png) |

The floor UVs run in world metres across each existing deck. Each wall atlas runs around its own room perimeter and carries soot or moisture by measured elevation. The review compares all 40,888 shell faces and confirms 210 receive the eight new finishes with identical world geometry and ownership. The four matched captures retain exact per-pixel depth. The mess hall has a [diffuse-only comparison](../captures/blackpine-site-finish-pass/mess-aisle-fitted-diffuse-only.png) at the same depth. All eight static diffuse textures qualify for runtime mipmapping, with 4,500,068 additional uncompressed RGBA bytes estimated for complete chains.

The signed GLB carries 16 diffuse and tangent-normal textures for material registration. It introduces no faces to the runtime level. The level revision identifies the material digest while retaining the furnishings, collision, routes, sockets and room geometry. Earlier scratch and dirt scenery remains at its original places. [Runtime material digest](source-hashes.tsv)

An isolated Windows archive loaded the JAR-only material library and resolved the named, furnished and default map revisions. The palette and furnished source shared the same exterior heightfield and texture identity. All nine review PNGs reproduced byte for byte, and the four default Blackpine movement, dressing, lighting and ritual checks passed. [Isolated package receipt](isolated-package-receipt.json)

The combined Windows archive `212d5e49c1634686d62f525e87c5fca36bd21d6ba68a60625834206e069d895c` reproduced all nine captures and completed the independent three-seat round through settlement. [Full-round receipt](combined-full-round.txt)

On the RTX 5070, OpenGL archive `df196f4395ab5666f76ae045502739076c5b17c7357abba514ef7c8eee49f8b0` retained exact depth and lamp-off color. Normal detail changed 39,096 lit pixels at the mess hall aisle. Two visible diffuse maps built mip chains on the first frame. Turning on the lamp uploaded 4,259,840 bytes for two normal maps and built their two chains. Both arms reused the uploaded textures across 30 warm frames. This was a fixed-pose renderer check. [Measured readback](rtx-refinement.tsv) · [Flat normal control](../captures/blackpine-site-finish-pass/mess-aisle-rtx-flat.png) · [Mapped normals](../captures/blackpine-site-finish-pass/mess-aisle-rtx-mapped.png)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_blackpine_room_finishes.py
```

Set `-Dbeckenburg.review.blackpineSiteFinishes=true` before `-jar`. Run `BlackpineRoomFinishReview <output> <signed-packet-directory>` against the game archive to repeat resource, named revision, geometry, lighting and capture checks.
