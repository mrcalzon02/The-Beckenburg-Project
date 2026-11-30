# Hollowmere Farm native runtime review

The measured Hollowmere Farm architecture now runs through the ordinary Solo and LAN investigation paths with `-Dbeckenburg.review.farmhouseNative=true`. Place the JVM property before `-jar`. Default launches and saved Farm editor scenes continue to use the legacy map.

The [measured construction packet](../measured-arrival-and-approach-pass/farmhouse/) supplies the exact packaged GLB and HCS2. The [schedule generator](../../../../tools/build_farmhouse_runtime.py) checks the original construction inputs and derives native schedule rows for 34 named spaces, 15 supported room anchors and 14 fitted doors. The [packaged source manifest](source-hashes.tsv) pins the geometry and resulting schedules. The van sits at `(26, 0, 44)` with a bearing of `−π/2`, and its negative-X cargo exit leads onto the measured apron. The workyard Absolution uses the supported dry apron at `(25, 0, 32.1)`.

Run the archive verifier from the repository root with Java 17 available.

```powershell
python tools/verify_farmhouse_runtime.py --jar build/beckenburg-game.jar --output build/farmhouse-native-proof
```

The [combined package receipt](../verification/farmhouse-native-2026-11-30/combined-package-receipt.json) records all seven checks on the normal game archive `b671d2f93ddd74ac22ada69d58dad729d601143a23e455c16285c35200a82922`. The [isolated package receipt](../verification/farmhouse-native-2026-11-30/receipt.json) has the same mounted resource hashes, runtime revision, case output and approach capture. Fit checks cover standing and crouched traversal in both directions, open and closed sight, acoustic state and swept object collisions. Three TCP peers used the regular LAN lobby. The hunter walked the cargo ramp and surveyed lane, opened two farmhouse doors, found EMF, and prepared the ward. The host refused an early Absolution attempt away from the workyard and completed it at the proper site. All peers reported `ABSOLVED` after 1,050 configured ticks and received 479 credits and 146 XP. The [approach capture](../captures/farmhouse-runtime-review/farmhouse-native-arrival.png) came from the verified supported lane in the headless software renderer.

The measured baseline has no installed native fixtures for electrical service, controls or refuge interactions. The review package's electrical schedule is empty. Default promotion remains gated on authoring and testing those fittings and completing the broader presentation and play review.
