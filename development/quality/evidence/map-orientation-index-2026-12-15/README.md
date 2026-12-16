# Map orientation, indexed layouts and operability audit — 2026-12-15

## Reconciled baseline

Exact main f3d9cb7a1c1a161583f89e94ad6ed1a2db5f7844. Its push runs completed SUCCESS:
- [Map layout and Windows desktop diagnostic 46797935301](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/46797935301): all seven named site receipts PASS; five headed site sets captured.
- [Full multiplayer acceptance 46797935203](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/46797935203).
- [Installer 46797935439](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/46797935439).
- [Development gallery 46797935360](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/46797935360).

Downloaded prior map artifact 15564957339, verified SHA-256 de62b8e46c9c23e862553aa585cd8ac7bad0d6f7af6183452c3b34e960b616b6 and read all seven headless receipts. Inspected PRISON-handheld-zoom.png. Its window extends beyond the available Windows desktop; DEV-810 corrects future capture sizing instead of interpreting the cropped image as complete visual acceptance.

## This implementation

- The handheld's own visible-position marker now points along the actual hunter movement heading (+sin yaw X, +cos yaw Z); no additional player, ghost, evidence or network data. Legacy call sites without yaw retain their dot and matching legend. A marker remains absent when its floor/position is unresolved.
- Explicit Home/YOU/NEAR/VAN returns to fit even on the current page. Host-interaction opens and closing/focus-loss paths clear stale drag/framing state; no host protocol change.
- A content-sized wrapped controls panel preserves all nine controls. Prior fixed 210px box let later rows escape (DEV-808). DEV-809 tracks transition input replay.
- Store floor area membership, label order, extents, public landmark membership/codes and display floor labels once per immutable SitePlanLayout. Projection still changes on zoom/pan/resize. Live door state, sensor alert/coverage, camera power, support and obstruction authority are not cached by the new index. Existing obstruction and coverage cache mechanisms stay intact.
- Existing seven-site Windows production-overlay gate stays intact. A separate advisory step audits the remaining 15 surveyed sites (21 native in total, plus House), recording receipts, without turning map diagnostics into new release-blocking rules. Desktop proof now fits the work area and asserts actual full window containment.

## Executed local checks

Sparse clone at exact baseline, changed sources compiled with resident OpenJDK 21 compiler using -source 17 -target 17 (the stripped JRE lacks ct.sym for --release 17); not a complete Java 17 packaging claim. Full main source compile passed, followed by final changed source/test compilation. Native Prison, School and College resources staged directly from the exact authored GLB/HCS2/TSV files, canonical door GLB and real finish PNGs, using build.sh destinations. Initial sparse test attempts failed on omitted surface finishes; the original failures are retained. House's separate preliminary attempt lacked level_kitchen_counter.glb; House is deferred to normal complete-package CI, not a runtime failure attribution.

Final source diagnostics passed across all three named native maps with both production displays at 320x240, 640x400, 1280x720, heading cardinal directions, complete help layout, exact previous-vs-indexed projection equality, floor volumes, obstruction footprints and marker/floor authority. Raw paired projection batches below are 2,048 projections per sample, 15 pairs per map after 8 warm-up pairs, with order counterbalanced and shared precomputed van corners. This measures layout projection only; p95 is the 95th percentile of batch means, NOT frame p95.

| Native site | median prior ns/call | median indexed ns/call | p95 prior ns/call | p95 indexed ns/call |
|---|---:|---:|---:|---:|
| Prison | 3994.0 | 383.9 | 6996.8 | 640.3 |
| School | 920.4 | 101.2 | 2938.0 | 257.2 |
| College | 877.1 | 71.6 | 2611.2 | 148.4 |

Raw receipts: PRISON-final.txt, SCHOOL-final.txt, COLLEGE-final.txt. Linux headless Java2D is not physical Windows GPU or installed game acceptance. No scene, terrain, lighting, collision, movement clocks, or menu simulation behavior altered. No map is promoted to a completed stage.

## Next gate

Collect current-commit map audit, actual headed captures and full multiplayer/installer results. Inspect new roster failures per site and publish actual accepted images to the gallery (new headed images are not yet available). Retest the Prison west upper stair physical route; it remains independent and unresolved. Return to first-moving-pose sanctuary shading attribution on physical GTX hardware; current projection microbenchmark does not establish renderer A–G acceptance.
