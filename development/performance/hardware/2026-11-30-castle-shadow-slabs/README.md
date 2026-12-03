# Castle first-draw shadow preparation

The stock Castle courtyard recording attributed 401 of 542 first-draw caller samples to `FixtureLighting.castleRayClear`. Of those, 96 included `CastleRooms.slabBottom`. Blackpine showed a separate hotspot in path-distance queries while baking terrain diffuse pixels. This change prepares Castle’s slab bottoms inside the existing authored structure cache, using the original deck midpoint, floor order, and slab intersection.

## Matched Windows measurements

Three fresh-JVM pairs used Windows 11, Java 17.0.12, NVIDIA GeForce RTX 5070, driver 616.64, OpenGL 3.3, and the Classic preset at 320 × 200. Every run drew the courtyard first from `(13.5, 1.62, 20.5)` with yaw `0.1`, pitch `−0.05`, lights on, flashlight off, and game clock `2.5`. Run order was stock/prepared, prepared/stock, stock/prepared. Timing starts after the map and GL context exist and ends on the exact submitted frame result. [Raw timing and frame digests](first-frames.csv)

| Pair | Stock caller ms | Prepared caller ms | Stock completed ms | Prepared completed ms |
|---|---:|---:|---:|---:|
| 1 | 7,027 | 6,127 | 7,456 | 6,560 |
| 2 | 6,813 | 6,552 | 7,224 | 6,923 |
| 3 | 6,857 | 5,984 | 7,245 | 6,368 |

The median first completed draw fell from 7,245 to 6,560 ms, a 9.5% reduction. The paired savings ranged from 301 to 896 ms. Median caller time fell from 6,857 to 6,127 ms. All six runs produced identical OpenGL ARGB, raw depth, composited ARGB and PNG hashes, with 21,738,912 first-frame VBO upload bytes per run. These measurements cover first-draw latency at a fixed scripted camera on this machine. Installed startup and sustained movement have separate timing paths.

## Ray and revision checks

The two builds agreed on all 20,739 physical ray results across the closed gate, open gate, added floor, thickened floor and removed floor. The added floor changed a horizontal control ray when its depth grew from 0.20 m to 0.48 m. Removing it restored the original outcome. The editor geometry regression and the 20-toggle Castle door locality regression also passed. [Exact matched ray outcomes](matched-rays.csv)

Both arms used GPU archive SHA-256 `1f675ad242ea7043e4d13503648e2a08bc63f9a3a26c7606490ecc8ef6edb6a7`. The prepared arm placed only the compiled `CastleRooms` and `FixtureLighting` classes ahead of that archive. With those classes compiled into an overlay directory, reproduce the cold timing using the standard runner. Pass `-ExtraClasspath` for the prepared arm and a fresh output directory for each run.

```powershell
pwsh -File tools/profile_world_performance.ps1 -Jar $jar -Sites CASTLE -Runs 1 -Samples 1 -Warmup 0 -Width 320 -Output $output
```
