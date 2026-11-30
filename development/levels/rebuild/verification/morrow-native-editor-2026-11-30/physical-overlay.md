# Morrow Point native prop runtime verification

The packaged Keeper entrance was loaded through ordinary Morrow Point dispatch in an isolated Windows profile. The editor saved one `chair_mp_5` in room 0 at `(29.35, 0, 48.4)`, scale `0.8`, yaw `π/6`. Dispatch loaded the saved chair and the packaged native scene. Network reconstruction accepted the edited level revision and rejected the earlier stock revision.

The chair blocked standing and airborne movement at its rotated footprint, blocked a sight ray and a carried-object sweep, and left the surrounding floor and a nearby walking approach usable. A wider object sweep clipped the chair at a position a zero-radius ray cleared. The fixed camera showed one added instance, with 2,134 software depth pixels and 2,114 completed OpenGL depth pixels changed at 640 × 400. Returning to the stock map reproduced its depth buffer bit for bit in both renderers. The repeated edited OpenGL frame uploaded zero geometry bytes. [Stock entrance](../../captures/morrow-native-editor-2026-11-30/runtime-stock.png) · [Saved chair](../../captures/morrow-native-editor-2026-11-30/runtime-edited.png)

## Matched local frame timings

Windows 11, Java 17.0.12, GeForce RTX 5070, OpenGL 3.3, NVIDIA driver 616.64, Classic PS1 preset, and 320 × 200 internal resolution. Each pair used the same saved fixture, room lights, and camera settings. The held shot stayed at `(26.8, 1.2, 48.4)`. The moving shot traversed one metre in X with a 0.12 m lateral curve and 0.08 rad yaw sweep. Every movement step passed the actual map collision sweep. Pair order was stock/edited, edited/stock, stock/edited. Each arm warmed 24 frames per phase and recorded 60 distinct completed frames per phase.

Elapsed time starts before submitting a scene draw and ends after its matching OpenGL result arrives. It includes Java rendering and polling overhead. The table pools 180 frames per combination using nearest-rank percentiles. [720 raw frame timings and camera poses](frame-times.csv)

| Camera | Map | p50 ms | p95 ms | p99 ms | Maximum ms | Uploaded geometry bytes |
|---|---|---:|---:|---:|---:|---:|
| Held | Stock | 6.076 | 9.616 | 10.390 | 10.806 | 0 |
| Held | Edited | 5.638 | 9.640 | 11.177 | 15.879 | 0 |
| Moving | Stock | 6.000 | 9.999 | 10.654 | 12.685 | 169,344 |
| Moving | Edited | 5.511 | 10.122 | 11.978 | 12.536 | 169,344 |

Moving p95 varied by order and pair. Every measured draw finished within 33.3 ms. The comparison covers one room and one prop on a scripted route. The reported timings are submission-to-completion latency and include no monitor presentation interval or live multiplayer traffic.

Source provenance is working checkout `2ca6a2235e1df8eb72b623c3784138278763e9e1` with development classes compiled ahead of GPU archive SHA-256 `1f675ad242ea7043e4d13503648e2a08bc63f9a3a26c7606490ecc8ef6edb6a7`. The overlay includes `HouseMap`, `SceneRenderer`, `NativePropCollision`, `MorrowNativeLevel`, `LevelPlans`, `LevelAuthoringSession`, and the concurrent Farmhouse adapter required for compilation. Timings and matched captures describe this local working build.

The standard shaded GPU package, SHA-256 `432dbd1163e16be81278dc5c098e58ab960638cf029b6f89b93fe91972c0e744`, passed the independent saved-game, peer-revision and stock-to-edited-to-stock render check at 320 × 200. It changed 522 software and 508 OpenGL depth pixels and uploaded zero bytes on the repeated edited frame. The standard Windows archive also passed the headless CLI save/reopen and the native authoring regression.
