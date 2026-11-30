# Blackthorn Manor kitchen floor material

The original Manor board's kitchen and scullery show a checker floor worn by daily work. This candidate covers the measured `Floor kitchen` top at X28–36 and Z20–28, using twenty 0.4 m tile modules on each axis and a nominal 6 mm grout joint. Its muted buff and charcoal tiles retain visible mineral variation without baked highlights or shadows. Polishing follows the service passage, scullery and pantry routes. Grime follows the actual range footprint and wash-up approach. Small crumbs and fragments sit mainly along the perimeter, away from the main walking lanes.

The [source comparison](../previews/blackthorn-kitchen-floor-pass/kitchen-floor-comparison.png) shows clean checker, worn albedo and tangent-normal mips across the top. The bottom row shows original-resolution crops at the range in albedo and normals, then the scullery threshold in albedo. The clean checker is a control from the same bake. The [albedo](kitchen-floor-albedo.png) is sRGB, and the [normal texture](kitchen-floor-normal.png) stores untagged linear vector data.

The [manifest](manifest.json) pins the approved board, original measured layout, placed range, GLB, HCS2, generated PNGs and every downsampled mip level. Color mips average in linear light. Normal mips average vectors and normalize the result. Both 1,024² base images represent 128 texels per metre.

The future UV binding assigns the top face its own clamped material. Use `u = (worldX − 28) / 8` and `v = (worldZ − 20) / 8` with the authored upper-left image origin. The normal axes are world `+X`, `+Z`, `+Y`, which correspond to tangent `(1, 0, 0, −1)` on the upward face. The game renderer and existing GLB and HCS2 keep their current bytes. Runtime integration still needs a measured material binding, normal-map sampling and CPU/GPU comparisons at near- and far-view angles.

```powershell
python tools/bake_blackthorn_kitchen_floor.py
python tools/bake_blackthorn_kitchen_floor.py --check
```
