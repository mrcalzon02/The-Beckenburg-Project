# St. Alban Academy dining and food service

The measured Academy kitchen, dining room and serving passage share gameplay owner 4. The active lecture packet provides their Y=0 slabs and thresholds. This cumulative packet fits twenty dining places and sets out cooking, washing, preparation, ingredient storage and serving work areas. [Per-object placement and source identities](placements.json)

| Space | Installed furnishings |
| --- | --- |
| Dining | Five `level_blockout_school_cafeteria_table` assemblies from the Academy-assigned library. Each has two continuous benches with two places per bench. |
| Kitchen | A freestanding range, twin-tap wash trough, long preparation table and ingredient cupboard. |
| Serving | A pickup table with a kitchenware set on its measured 0.96 m tabletop. |

All ten floor models are supported on their measured slab, and the kitchenware fits on the pickup table at its four footprint corners. The five dining groups expose both ends of each bench. The export checks three points across each of the twenty places, including the 0.525 m bench, 0.865 m table surface and a 0.19 m open slot. The two benches of each table face inward from opposite sides. [Exported seats and supports](placements.json)

The fitted oven panel and both taps face +Z into the kitchen. The preparation table works from its −X edge, the ingredient cupboard label faces +X, and three sampled pickup edges face −Z into the serving passage. These directions come from first hits on the exported mesh. The build probe caught the range facing the wall during fitting and corrected it by rotating the model half a turn. The range and trough are static furniture in this packet. [Working faces and probe coordinates](placements.json)

## Runtime verification

The verification used the standard Windows archive `beckenburg-game.jar` with SHA-256 `7dff0f73cbfb169732cd37a0826f1079be2baa6ea7b9f9cf55701422e8367437`. Its `academyLectureFurnishings` dispatch loaded the committed lecture revision. In a separate isolated JVM, the same dispatch loaded the dining geometry, collision and manifest from a classpath resource overlay. All room, door and electrical schedule hashes matched the original resources. The fitted revision was `5583ed33924b070d2fb6ef9ee28f47ee1a0cdb0c1b6bfc144a1acc99cd691e1b-02dc5d754aff4793`. [Package identities](source-hashes.tsv) · [Baseline runtime](baseline-runtime-review.tsv) · [Fitted runtime](fitted-runtime-review.tsv)

The fitted game verified 11 active meshes and ten physical floor contacts. All eight work stances could see their sampled working faces, and all 23 routes swept in both directions in standing and crouched postures. The routes include L26 from the north cloister at `(28, 0, 19)`, L27 into serving at `(34, 0, 17)`, L28 from serving into the kitchen at `(37, 0, 15)`, and both ends of each dining assembly. Layout clearance from the nearest route centre to a furniture edge was at least 0.410 m when rounded to millimetres. All 726 prior collision records and all 16 lecture stations were retained. The existing lecture orientation proof matched its recorded values, and its two standing views reproduced byte for byte. [Retained lecture review](retained-lecture-review.tsv)

## Standard package verification

The complete Windows `build/beckenburg-game.jar` with SHA-256 `2cb9929e3ba9c659323479288da4ef069bcf8306cebfe60165411fd69eb9ebec` passed the same checks from its bundled resources. Separate fresh JVMs used `-Dbeckenburg.review.academyLectureFurnishings=true` and `-Dbeckenburg.review.academyDiningFurnishings=true` to confirm the named baseline and cumulative fitted dispatch. The archive's two geometry pairs and their manifests matched the source packets byte for byte, as did the three shared schedules. The fitted dispatch passed all 23 dining routes and all 19 lecture routes in both postures and directions. The three runtime receipts, the four captures below, and both retained lecture captures reproduced byte for byte. [Fitted package identities](source-hashes.tsv) · [Runtime receipts](fitted-runtime-review.tsv) · [Retained lecture proof](retained-lecture-review.tsv)

## Runtime captures

| View | Capture |
| --- | --- |
| Dining before furnishing | [Baseline runtime](../captures/academy-dining-furnishing-review/academy-dining-baseline.png) |
| Dining after furnishing | [Fitted runtime](../captures/academy-dining-furnishing-review/academy-dining-fitted.png) |
| Kitchen work stations | [Fitted kitchen](../captures/academy-dining-furnishing-review/academy-kitchen-fitted.png) |
| Serving pickup table | [Fitted serving](../captures/academy-dining-furnishing-review/academy-serving-fitted.png) |

The software captures use a tier III flashlight, standing eye height, 768×480, PSX off, and world clock 2.5. Rebuild from the repository root with Blender 5.0. The Java review accepts a probe table, output directory, packaged GLB resource and a fitted boolean. [Rebuild script](../../../../tools/build_academy_dining_furnishings.py) · [Runtime check](../../../../tools/java/AcademyDiningFurnishingReview.java)

```powershell
blender --background --factory-startup --python-exit-code 1 --python tools/build_academy_dining_furnishings.py
```
