# Hollow Creek washhouse trail on the RTX 5070

Four fresh three-peer TCP cases used OpenGL archive `f0f9031498c598d6df445e7c8703dc8a75ce16a9ff5c160f31c55653cf5530bb` on an NVIDIA RTX 5070, OpenGL 3.3.0 driver 616.64. Each started inside the supported van, walked its ramp and the L03 trail, and rendered 33 identical host-accepted positions beside the washhouse. The observing peer received the same position. All four runs used identical room lighting and 880 × 552 frames. The run order was picnic, wash point, wash point, picnic.

| Measurement | Picnic parent | Wash point |
| --- | ---: | ---: |
| Warm client submit median | 13.86–15.60 ms | 12.62–15.51 ms |
| Warm OpenGL worker median | 3.82–8.93 ms | 3.93–5.74 ms |
| Warm submitted triangle median | 56,137 | 56,985 |
| First-view texture upload | 90,749,584 B | 91,962,000 B |
| First-view geometry upload | 8,656,320 B | 8,737,728 B |
| First-view mip chain builds | 0 | 0 |

The pump and pail added 848 rendered triangles and 1,212,416 first-view texture bytes. Timing ranges overlap and first-view latency varied substantially across runs. The OpenGL worker counter includes synchronous pixel readback. This instrument samples one completed frame per acknowledged pose, with desktop presentation cadence and total loading time unmeasured. [Frame summary](summary.tsv) · [Picnic parent view](../../../levels/rebuild/captures/hollow-creek-wash-point-pass/wash-trail-rtx-before.png) · [Fitted wash point view](../../../levels/rebuild/captures/hollow-creek-wash-point-pass/wash-trail-rtx-fitted.png)
