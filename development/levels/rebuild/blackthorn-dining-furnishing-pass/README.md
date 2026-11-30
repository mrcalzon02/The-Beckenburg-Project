# Blackthorn Manor dining furnishings

The measured 12 × 10 m dining room now has two six-place tables and a serving sideboard. This pass uses the original `dinner_table_1`, `chair_mp_5` and `level_lived_sideboard_worn` assets. The source meshes retain their pivots, UVs and materials. The four dining openings and the central aisle stay clear. The tables occupy the former empty floor west and east of the service approach.

The [placement record](placements.json) identifies the 15 added meshes, exact positions and rotations, all four door lanes, every chair approach and the three sideboard pulls. The seat pans and upper backs were read from the exported meshes to determine facing. All 12 chairs face inward toward their assigned tables. The nearest furniture remains 1.337 m from the centerline of the retained main routes.

The combined native package keeps the 685 measured and servants-furnishing collision records byte for byte. The [isolated game review](dining-checks.tsv) checks three lanes in each of the hall, morning room, ballroom and service passage openings. Both directions and both standing and crouched postures pass those lanes, the four ordinary routes and all 12 chair work approaches. Three drawer positions pass supported stance and front occlusion checks. The default legacy Manor and the earlier servants-only variant remain available.

| Actual software viewport | Servants-only source | Cumulative dining fit |
| --- | --- | --- |
| Morning-room entrance | [Before](../captures/blackthorn-dining-furnishing-pass/blackthorn-dining-original.png) | [After](../captures/blackthorn-dining-furnishing-pass/blackthorn-dining-furnished.png) |
| West table work aisle | [Before](../captures/blackthorn-dining-furnishing-pass/blackthorn-dining-work-aisle-original.png) | [After](../captures/blackthorn-dining-furnishing-pass/blackthorn-dining-work-aisle-furnished.png) |

The [source manifest](source-hashes.tsv) binds the new GLB and HCS2 to the existing mission schedules. The [receipt](receipt.json) binds the isolated archive and matched views. For an archive that already ships the version, use `--dining-jar` and select `-Dbeckenburg.review.mansionDiningFurnishings=true` before `-jar` in the game launcher.

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_blackthorn_dining_furnishings.py
python tools/verify_blackthorn_dining_furnishings.py --base-jar build/beckenburg-game.jar --output build/blackthorn-dining-proof
```

The drawing room remains separate work. Its inherited mortuary-viewing model joins two seats that face away from their own pedestal. Turning the whole assembly would retain that alignment. The ballroom remains open at the current Banishment site and terrace approach.
