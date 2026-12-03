# Morrow Point Keeper entrance floor

The first location-specific floor bake fits the existing 8 × 12 m foyer at X24–32, Z42–54, and Y0. The 768 × 1152 atlas uses 96 texels per metre. The planks follow the foyer's length with staggered ends, grain and knots. Polish follows the measured route between the sitting room and kitchen at Z48 and the approach to the porch door at X30/Z54. Damp tread marks start near that door and fade into the room. Grit collects at the edges and between boards.

The albedo is visible through `-Dbeckenburg.review.morrowEntranceFinish=true`. The tangent-space normal bake uses the same coordinates and a metre-based relief field. Its separate [runtime normal-shading review](../morrow-floor-normal-2026-11-30/README.md) verifies direct flashlight response. The review uses the exact existing walking-face triangles and their geometry normals. Perspective-correct UVs keep long planks continuous across the two triangles in both renderers.

| Asset | SHA-256 |
| --- | --- |
| [Albedo](../../../../../assets/runtime/level-textures/morrow_keeper_entrance_albedo.png) | `cfcd29d6c1904d43898aead689568846cc347bf282481dc93a7aefd92fa0f899` |
| [Tangent normals](../../../../../assets/runtime/level-textures/morrow_keeper_entrance_normal.png) | `990b2327217107ce5ffe2ffa94ffb07483c7f1c17e8f89bdb9c8c4c4f747f89a` |

The deterministic [bake tool](../../../../../tools/bake_morrow_entrance_floor.py) reproduces both files and supports `--check`.

## Matched gameplay renders

The [review runner](../../../../../tools/java/MorrowEntranceBakeReview.java) uses the ordinary packaged lightstation at 640 × 400 under a fixed player flashlight. It compares every triangle position and geometry normal and checks that the authored material covers exactly the two existing foyer walking-face triangles. Full software and OpenGL depth buffers matched across the two versions. The software render changed 162,143 pixels.

An RTX 5070 with OpenGL 3.3 and NVIDIA driver 616.64 built one additional mip chain for the floor with the general world mip flag off. The estimated extra uncompressed RGBA storage was 1,179,636 bytes. This proof measures chain creation and visual output on a fixed camera. Longer camera-motion captures are the next check for aliasing and texture upload cost.

The standard shaded GPU package `73433aed8e49f76f6898a95d2f91e5693aba969d2d69270840299c1d4649ef88` contained both source images and reproduced all four checked-in captures byte for byte.

| Renderer | Original | Baked |
| --- | --- | --- |
| OpenGL | [Original floor](../../captures/morrow-entrance-floor-2026-11-30/entrance-stock-opengl.png) | [Baked floor](../../captures/morrow-entrance-floor-2026-11-30/entrance-baked-opengl.png) |
| Software | [Original floor](../../captures/morrow-entrance-floor-2026-11-30/entrance-stock-software.png) | [Baked floor](../../captures/morrow-entrance-floor-2026-11-30/entrance-baked-software.png) |
