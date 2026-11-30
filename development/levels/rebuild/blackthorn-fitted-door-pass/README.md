# Blackthorn Manor fitted doors

Eleven operating door fits use the original measured [interior stair landings](../interior-stair-landing-pass/mansion/construction.md) geometry and the same canonical leaf model shipped in the game. The [schedule](door-schedule.tsv) maps each frame to its surveyed link, two named spaces and real sill. All four service-stair leaves swing away from their landings. The two-leaf foyer and ballroom entries open into their rooms so the forecourt and terrace remain clear.

The [verification](verified-doors.tsv) checks the actual leaf sweep, supported standing and crouched crossing in both directions, optical and object obstruction at three heights, acoustics, and closed-door interaction focus. The [receipt](receipt.json) binds the exact measured layout, visible geometry, collision, packaged door asset and game kernel. Software captures show the [closed foyer](../captures/blackthorn-fitted-door-pass/blackthorn-foyer-closed.png) and [open foyer](../captures/blackthorn-fitted-door-pass/blackthorn-foyer-open.png) from the same surveyed forecourt with the Tier III flashlight. The fixture mounts the source in memory for this review. Normal Manor missions still dispatch the legacy geometry.

```powershell
python tools/verify_blackthorn_doors.py --jar build/beckenburg-game.jar --output build/blackthorn-door-proof
```

## First baked material candidate

The kitchen is the strongest first floor study. The [approved environment board](../../../../assets/concept-art/v001/04-environments/mansion-environment-original.png) shows a worn checker floor in the kitchen and scullery. The measured `Floor kitchen` is an 8 × 8 m slab at Y0, X28–36 and Z20–28. The real footpaths enter from the dining service passage at `(32, 0, 28)`, cross toward the scullery at `(36, 0, 24)`, and reach the pantry at `(31, 0, 20)`. The retained cooking range has a supported footprint X29.504–30.464 and Z20.160–20.910. Concentrate scuffs and reduced surface relief along those paths, with small spills and accumulated grit appropriate to the kitchen's former use. Use the fixture's actual footprint when placing baked grime, and review visible detritus at floor height.

The GLB floor currently uses the shared flat `Interior floors` color. It has a box UV net and geometric vertex normals. It carries no base-color image, tangent attribute or normal texture. A kitchen-specific material needs a padded world-scaled top-face UV island and an exported swatch check before reusing any atlas layout. Preserve the slab's geometry and the identical HCS2. Runtime GLB ingestion currently consumes base color and geometric normals. GPU mipmaps are opt-in for a limited material set that excludes the general GLB texture range. Verify tile alignment, color and dirt in the regular renderer, then measure a texture-scoped mip path and confirm runtime normal-map support before claiming either result in game.
