# Blackthorn Manor drawing-room reception

The former joined viewing assembly placed its seat fronts at Z37.865 and its pedestal at Z36.160–36.810. It faced away from its own pedestal. The fitted drawing room uses three indexed `armchair_1` visitor chairs, a shared `coffee_table_1` and two existing `level_loose_mug_worn` cups. The furnishings support the room's seated reception use.

The [placement record](placements.json) pins the exact removed mesh and records fitted pivots, floor and cup supports, and the original and replacement facing measurements. The exported GLB and HCS2 retire that one old assembly. The cumulative scene keeps all 699 unrelated collision records byte for byte, including the earlier servants and dining fits. Six distinct render meshes match their added collision records. The former pedestal footprint is walkable again.

The [native checks](drawing-checks.tsv) confirm the real chair fronts point toward the shared surface. Standing and crouched movement passed the three reception approaches, both hall and library routes and three lanes in each opening. The table is visible from every work approach, with measured horizontal reach of 0.47–0.56 m to the supported surface.

| Matched in-game viewpoint | Before | Furnished |
| --- | --- | --- |
| Hall-side visit | [Old chairs and pedestal](../captures/blackthorn-drawing-furnishing-pass/blackthorn-drawing-original.png) | [Reception grouping](../captures/blackthorn-drawing-furnishing-pass/blackthorn-drawing-furnished.png) |
| Reception work aisle | [Unfitted space](../captures/blackthorn-drawing-furnishing-pass/blackthorn-drawing-reception-original.png) | [Three seats and shared surface](../captures/blackthorn-drawing-furnishing-pass/blackthorn-drawing-reception-furnished.png) |

The [manifest](source-hashes.tsv) binds both native files and the unchanged mission schedules. The [receipt](receipt.json) binds the isolated game archive and all four software views. The draft drawing option is `-Dbeckenburg.review.mansionDrawingFurnishings=true` before `-jar`. The same verifier accepts `--drawing-jar` when the archive includes the option through its ordinary build.

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_blackthorn_drawing_furnishings.py
python tools/verify_blackthorn_drawing_furnishings.py --base-jar build/beckenburg-game.jar --output build/blackthorn-drawing-proof
```
