# Blackpine terrain bake and first draw

The terrain diffuse uses the measured camp paths to blend grass and soil. Each texel previously calculated a projected distance to every segment, even where it was beyond the maximum wear reach. The revised bake considers only expanded segment bounds that intersect the current atlas row and column. It uses the original projection and falloff for the remaining segments.

Three fresh JVM pairs on Windows 11, Java 17.0.12, RTX 5070, OpenGL 3.3 and NVIDIA driver 616.64 compared stock and bounded paths. Each draw used the same Blackpine van and interior cameras at 320 × 200 with the Classic preset. The fit comparison used GPU archive `73433aed8e49f76f6898a95d2f91e5693aba969d2d69270840299c1d4649ef88`. The bounded arm loaded only the changed `SiteTerrain` classes ahead of that archive.

| Measurement | Stock median | Bounded median | Reduction |
| --- | ---: | ---: | ---: |
| Cold terrain diffuse | 574.9 ms | 147.0 ms | 74.4% |
| First completed van draw | 3,263.2 ms | 2,733.0 ms | 16.2% |

The first draw improved by 495 to 616 ms in the matched pairs. The 1,048,576 diffuse pixels, terrain height grid and level revision matched across all six atlas probes. Both captured GPU views matched between all six render runs. First-draw geometry uploads were 5,001,792 bytes per run.

The Blackpine graybox, floor depth, native lighting and terrain foundation regressions passed with the bounded terrain classes.

The next viewpoint had one timed sample per run and varied from 3.38 to 4.24 s. These cold scripted observations measure startup and early draw cost. Sustained gameplay remains a separate performance check. [Atlas results](atlas.csv) · [GPU draw timings and capture hashes](first-frames.csv)
