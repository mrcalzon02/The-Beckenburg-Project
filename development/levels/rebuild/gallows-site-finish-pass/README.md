# Gallows Pass railway hut finishes

The ordinary Gallows picker selects the fitted and textured Track Stores and Signal Hut. `-Dbeckenburg.review.gallowsSiteFinishes=true` also selects these finishes and takes priority over earlier review options. `-Dbeckenburg.review.gallowsTrackStores=true` selects the prior furnishing pass. `-Dbeckenburg.review.gallowsBaseline=true` selects the original railway revision.

Track Stores has red stock brick below the old lime skim and an aggregate service floor. The work aisle shows polishing at the chest, vice bench and spare relay. Grit collects at the siding door and grease darkens the floor by the rail-maintenance fittings. The Signal Hut uses 210 mm pitch-pine boards, blue-green matchboarding and cream distemper. The worn boards follow three doors, the operator desk, the generator and breaker approach and the refuge.

| Native software view | Track Stores parent | Railway finishes |
| --- | --- | --- |
| Track Stores aisle | [Before](../captures/gallows-site-finish-pass/stores-main-aisle-before.png) | [Finished](../captures/gallows-site-finish-pass/stores-main-aisle-finished.png) |
| Workbench and floor | [Before](../captures/gallows-site-finish-pass/stores-bench-and-floor-before.png) | [Finished](../captures/gallows-site-finish-pass/stores-bench-and-floor-finished.png) |
| Siding threshold | [Before](../captures/gallows-site-finish-pass/stores-siding-threshold-before.png) | [Finished](../captures/gallows-site-finish-pass/stores-siding-threshold-finished.png) |
| Signal Hut approach | [Before](../captures/gallows-site-finish-pass/signal-approach-before.png) | [Finished](../captures/gallows-site-finish-pass/signal-approach-finished.png) |
| Signal operator desk | [Before](../captures/gallows-site-finish-pass/signal-desk-before.png) | [Finished](../captures/gallows-site-finish-pass/signal-desk-finished.png) |
| Generator and breaker | [Before](../captures/gallows-site-finish-pass/signal-power-and-floor-before.png) | [Finished](../captures/gallows-site-finish-pass/signal-power-and-floor-finished.png) |

The isolated ordinary archive reproduced all twelve palette captures and all eight earlier Track Stores images byte for byte. The six palette pairs retained all 510,400 depth values per view. The finish retains all 43,640 transformed scene triangles, the original fitted doors and the exact Track Stores collision and gameplay authority. Nine wear centre lines passed at 566 tested positions in each posture.

The four new opaque architectural material roles rebind 36 faces. Each has an embedded sRGB albedo, a non-color tangent normal and ten eligible static mip levels. The diffuse chains add an estimated 1,625,920 RGBA bytes above base levels. The normal chains have matching dimensions. The GLB adds 2,282,244 bytes. The periodic wall bake removed the visible seams in the first scratch trial at the 5.28 m texture repeats. Physical GPU measurements and the combined archive case are recorded separately as those checks complete.

- [Isolated ordinary package receipt](isolated-package-receipt.json)
- [Signed model, collision and schedule hashes](source-hashes.tsv)
- [Measured floor wear and wall mappings](surface-receipt.json)
- [Exact view depth and PNG hashes](matched-views.tsv)
- [Verified wear routes](wear-paths.tsv)
- [Reimported material channels](reimported-surface-materials.json)
- [Eligible static mip budgets](mip-budgets.tsv)
- [Combined archive, live signal-hut case and physical RTX measurements](../verification/wharf-gallows-2026-11-30/README.md)
- [Ordinary Castle dispatch](../verification/wharf-gallows-default-2026-11-30/README.md)

The authoring tool is `tools/bake_gallows_site_finishes.py`. Run it with a Python including NumPy and supply `--output` to choose the bake destination. Blender runs `tools/verify_gallows_site_finishes.py` against the promoted export. The package witness `org.beckenburg.GallowsSiteFinishReview` takes the review output path and this signed packet directory. `org.beckenburg.GallowsWearPaths` replays the standing and crouched floor-wear centre lines against the furnished Track Stores parent.
