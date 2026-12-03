# Blackthorn Manor kitchen, scullery, and pantry

The original native scene contains one cooking range in the kitchen and empty scullery and pantry floors. This pass retains that range and adds 15 assemblies from the indexed asset library. The work areas follow the Manor brief and the measured service-room boundaries.

| Space | Fitted work area |
| --- | --- |
| Kitchen | Prep table with utensils and a bowl, serving sideboard, and an ingredient cupboard within reach of the retained range |
| Scullery | Twin wash trough, drain table with a plate and mug, and a floor-supported pail |
| Pantry | Two stocks of dry goods, a sorting sideboard, and two delivery crates in the retained sealed interior |

The [placement record](placements.json) gives each asset's original identity, hash, fitted X/Y/Z, yaw, native bounds, and measured clearance. The retained cooking range occupies X29.504–30.464 and Z20.160–20.910 on the Y0 slab. Every floor asset is supported by the existing slab. Four corner rays confirm each tabletop item bears on the actual table surface. The GLB authoring step appends the new models with their source UVs and materials. The HCS2 keeps all 670 original records byte for byte and adds collision that matches the 15 render meshes. Floor finishes and the separate kitchen material study retain their existing source files.

The [isolated archive receipt](receipt.json) compares the original and furnished packages on the same routes and from the same standing cameras. The fitout preserves the kitchen/scullery passage and access to preparation, ingredient, cooking, washing and draining positions. Pantry views are controlled interior inspections. Its sealed boundary and nonsearchable owner remain verified.

The facing audit reads the working mesh in the exported model. The range oven faces south, the kitchen drawers face east, and the pantry drawers face west. The cupboard labels face the aisle in each room. The wash trough's two taps sit on its back rail and operate from the south. The former draining-table position blocked the right tap's working stance at `(38.77, 0, 21.42)` in both postures. Moving the table and its supported plate and mug 0.55 m south restored both tap approaches. The `working_faces` entries in the placement record identify all 14 actual front hits, including six drawer pulls and the long preparation and draining edges. The runtime tests confirm a supported stance and an unobstructed approach to each face.

| Space | Before | After |
| --- | --- | --- |
| Kitchen | [Original](../captures/blackthorn-servants-furnishing-pass/blackthorn-kitchen-original.png) | [Furnished](../captures/blackthorn-servants-furnishing-pass/blackthorn-kitchen-furnished.png) |
| Scullery | [Original](../captures/blackthorn-servants-furnishing-pass/blackthorn-scullery-original.png) | [Furnished](../captures/blackthorn-servants-furnishing-pass/blackthorn-scullery-furnished.png) |
| Pantry | [Original](../captures/blackthorn-servants-furnishing-pass/blackthorn-pantry-original.png) | [Furnished](../captures/blackthorn-servants-furnishing-pass/blackthorn-pantry-furnished.png) |

The fitted review is selected with `-Dbeckenburg.review.mansionServantsFurnishings=true` before `-jar`. The [resource manifest](source-hashes.tsv) binds the furnished exports and the existing room, door and electrical schedules. The trough and range are physical furnishings. Active water, connected electrical service and later surface refinements remain separate work.

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_blackthorn_servants_furnishings.py
python tools/verify_blackthorn_servants_furnishings.py --base-jar build/beckenburg-game.jar --output build/blackthorn-servants-proof
```
