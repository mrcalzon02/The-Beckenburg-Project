# Blackthorn Manor kitchen floor material

The original Manor board's kitchen and scullery show a checker floor worn by daily work. This candidate covers the measured `Floor kitchen` top at X28–36 and Z20–28, using twenty 0.4 m tile modules on each axis and a nominal 6 mm grout joint. Its muted buff and charcoal tiles retain visible mineral variation without baked highlights or shadows. Polishing follows the service passage, scullery and pantry routes. Grime follows the actual range footprint and wash-up approach. Small crumbs and fragments sit mainly along the perimeter, away from the main walking lanes.

The [source comparison](../previews/blackthorn-kitchen-floor-pass/kitchen-floor-comparison.png) shows clean checker, worn albedo and tangent-normal mips across the top. The bottom row shows original-resolution crops at the range in albedo and normals, then the scullery threshold in albedo. The clean checker is a control from the same bake. The [albedo](kitchen-floor-albedo.png) is sRGB, and the [normal texture](kitchen-floor-normal.png) stores untagged linear vector data.

The [manifest](manifest.json) pins the approved board, original measured layout, placed range, GLB, HCS2, generated PNGs and every downsampled mip level. Color mips average in linear light. Normal mips average vectors and normalize the result. Both 1,024² base images represent 128 texels per metre.

The running Manor review binds the top face to its own clamped material with continuous perspective UVs. The authored upper-left image uses `u = (worldX − 28) / 8` and `v = (worldZ − 20) / 8`. The normal axes are world `+X`, `+Z`, `+Y`, which correspond to tangent `(1, 0, 0, −1)` on the upward face. The map review retains its exact GLB and HCS2. The normal texture is ready for a separate light response pass.

## Packaged material review

Enable the measured scene with `-Dbeckenburg.review.mansionNative=true` and the floor with `-Dbeckenburg.review.blackthornKitchenFinish=true`. The [paired camera runner](../../../../tools/java/BlackthornKitchenBakeReview.java) drew the stock and baked kitchen on the standard shaded archive `91826573d481fa330da4a76e45eb9dee6236180ff67dad4bfc470bc6fd9d761e`. The test selected exactly two walking-face triangles and used a supported camera at X33.2, Z26.4. Each renderer kept matching full depth. The gameplay revision remained `291dd2eb5917dc3456c15abc532176c4493381125d128c293dd9dcd380c7d25b-a42468dba3c55931`.

The RTX 5070 built one 1024² color mip chain with 1,398,100 estimated extra RGBA bytes. Texture upload rose by 4,194,304 base bytes. Both arms uploaded 888,480 bytes of geometry. The capture covers a fixed angle. The moving and grazing-angle checks remain open.

| Renderer | Stock floor | Baked floor |
| --- | --- | --- |
| OpenGL | [Stock](../captures/blackthorn-kitchen-runtime/kitchen-stock-opengl.png) | [Baked](../captures/blackthorn-kitchen-runtime/kitchen-baked-opengl.png) |
| Software | [Stock](../captures/blackthorn-kitchen-runtime/kitchen-stock-software.png) | [Baked](../captures/blackthorn-kitchen-runtime/kitchen-baked-software.png) |

```powershell
python tools/bake_blackthorn_kitchen_floor.py
python tools/bake_blackthorn_kitchen_floor.py --check
```
