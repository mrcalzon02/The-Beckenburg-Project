# Greywater equipment live traversal

Both Greywater variants ran against OpenGL archive `c39b60ed838ff25ac1d2fc01c1bcfaa2f8cdb4df7941109dfed885dcdd93a358` on an NVIDIA RTX 5070 with OpenGL 3.3.0, driver 616.64. Every fresh process started a local TCP round with two hunters and a human ghost, crossed the loading entrance and gallery stair, and registered a live UV footprint. The renderer sampled two circuits of the processing aisle at 880 × 552 with a Tier III torch. The four runs alternated finish, equipment, equipment, finish. All 65 host-confirmed positions and the room circuit state matched across runs.

| Measurement | Site finishes | Refined equipment |
| --- | ---: | ---: |
| Moving client-submit median | 9.71–10.81 ms | 10.20–10.50 ms |
| Moving client-submit p95 | 15.26–15.37 ms | 14.09–16.27 ms |
| Moving OpenGL worker median | 2.48–3.39 ms | 2.76–2.96 ms |
| Moving OpenGL worker p95 | 3.60–5.19 ms | 3.84–4.60 ms |
| Moving median submitted triangles | 26,716 | 30,746 |
| First-view texture upload | 23,554,048 bytes | 28,047,392 bytes |
| First-view VBO upload | 3,037,440 bytes | 3,424,320 bytes |
| First-view mip chains | 16 | 16 |

The warm timings overlap across arms. The equipment adds 4,030 submitted triangles at median views and 4.49 MB of texture upload on first view. OpenGL timings include synchronous readback. The instrument renders one frame per acknowledged walking sample. Presentation cadence remains unmeasured. The independent software run measured a 4.22 ms lower moving median than the heavier art pilot and a 4.43 ms increase over the site finish. [OpenGL samples](summary.tsv) · [Software timing](../../../levels/rebuild/greywater-production-equipment-pass/timing.tsv)

[Signed cases and captures](../../../levels/rebuild/greywater-production-equipment-pass/README.md) · [Finish aisle](../../../levels/rebuild/captures/greywater-production-equipment-pass/finishes-a-opengl.png) · [Equipment aisle](../../../levels/rebuild/captures/greywater-production-equipment-pass/equipment-a-opengl.png)
