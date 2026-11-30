# Blackwater records aisle on the RTX 5070

OpenGL archive `1545a46b33318e49925977558defd416f7efab99850fddedaaa81a1319e31a17` ran the prop-polish and records-office profiles on an NVIDIA RTX 5070 with OpenGL 3.3.0 driver 616.64. Four fresh three-seat TCP cases ran in the order workshop, records, records, workshop. Each crossed the cargo ramp and two replicated office doors, then captured 33 frames at identical host-accepted positions along the desk at 880 × 552. The room lighting and renderer state matched across arms.

| Measurement | Prop polish | Shift records |
| --- | ---: | ---: |
| Moving client submit median | 15.09–15.51 ms | 14.93–16.53 ms |
| Moving OpenGL worker median | 2.92–3.14 ms | 3.21–3.61 ms |
| Moving OpenGL worker p95 | 4.64–4.82 ms | 5.08–6.19 ms |
| Moving submitted triangle median | 47,056 | 47,344 |
| First-view texture upload | 33,620,512 B | 34,669,088 B |
| First-view geometry upload | 5,157,120 B | 5,184,768 B |
| First-view mip chains | 18 | 18 |

The new paper and book surfaces add 1 MiB at first view, and the submitted scene adds 288 triangles. Client submit medians overlap. The OpenGL worker median was higher in both fitted runs. Its metric includes pixel readback. The instrument captures one completed frame per host-accepted position, with presentation cadence unmeasured. [Measurements](summary.tsv) · [Earlier office view](../../../levels/rebuild/captures/blackwater-shift-register-pass/records-aisle-rtx-before.png) · [Fitted office view](../../../levels/rebuild/captures/blackwater-shift-register-pass/records-aisle-rtx-fitted.png)
