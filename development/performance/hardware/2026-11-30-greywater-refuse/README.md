# Greywater refuse and loose tin upload

Two equipment runs and two refuse runs used GPU archive `658e19a8bfe29a684246699f9b858c7b545154bef03773e78f2d4af8f8423c56`, assembled from `e47037a56a6847d96f16a4a30d8dbd10d94a485f`. Each run started three local TCP peers and sampled the same 65 host-accepted positions at 880 × 552 on an NVIDIA RTX 5070, OpenGL 3.3.0 driver 616.64. The five runs passed the gallery stair, live UV footprint and processing approach, with identical room light state. The refuse runs kept both loose tins in the world.

The compact check used archive `24c9608aebfd767ac66e35bb762f56753d6f9ef21363a77d633d88ca98b4e6c6`, with only `org/beckenburg/models/level_loose_fish_tin_worn.glb` replaced. The positions, triangle counts, two GPU PNGs, seven software RGB and depth pairs and the tabletop PNG matched the original refuse renders exactly. [Frame measurements](summary.tsv) · [Software render hashes](software-matched.tsv)

| Measurement | Equipment only | Original refuse | Compact refuse |
| --- | ---: | ---: | ---: |
| First-view texture upload | 28,047,392 B | 31,193,120 B | 30,301,376 B |
| First-view geometry upload | 3,424,320 B | 3,656,064 B | 3,656,064 B |
| First-view mip chains | 16 | 16 | 16 |
| Moving client submit p50 | 5.40–5.59 ms | 6.58–7.16 ms | 6.44 ms |
| Moving OpenGL worker p50 | 2.91–3.46 ms | 2.97–3.82 ms | 3.41 ms |
| Moving submitted triangle median | 30,746 | 33,160 | 33,160 |

The compact texture saves 891,744 first-view upload bytes. It packs the four padded tin patches from the original atlas at their original texel density, shrinking the exported tin from 431,544 to 194,664 bytes. The compact timing is a single verification run. The route instrument captures one frame per accepted position. Desktop presentation cadence and the total loading delay remain unmeasured.
