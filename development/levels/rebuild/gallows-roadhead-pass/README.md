# Gallows Pass maintenance roadhead

Ordinary Gallows Pass now includes the fitted southern arrival. The explicit roadhead option still takes precedence. The original railway, Track Stores and Site Finishes launches retain their prior revisions. [Ordinary runtime verification](../verification/gallows-roadhead-default-2026-11-30/README.md)

The original south apron continued past the van to an exposed terrain lip. At seven stations from X30 m to X42 m the shipped scene had ground at Z107 and Z107.9 and no ground at Z108.5. Across each lip, the eye-height and low body rays remained open. The fitted roadhead closes the shoulder at Z99.65 m inside the existing maintenance-road stage and movement bounds.

Founded shale returns meet the original road with a buried sill, steel leaves, and a welded upper grille. The gravel service road continues through the cut toward a maintenance depot. Its scenery joins the 14 saved terrain-rim points at Z108 m. The new cut finish uses one mapped image. The gate, cut and preserved van are visible in the actual software scene.

| Supported software inspection pose | Previous Site Finishes | Fitted roadhead |
| --- | --- | --- |
| Maintenance road and cut | [Before](../captures/gallows-roadhead-pass/before-road-gate.png) | [Fitted](../captures/gallows-roadhead-pass/fitted-road-gate.png) |
| Canonical van clearance | [Before](../captures/gallows-roadhead-pass/before-van-road.png) | [Fitted](../captures/gallows-roadhead-pass/fitted-van-road.png) |
| Grille and road continuation | [Before](../captures/gallows-roadhead-pass/before-grille-continuation.png) | [Fitted](../captures/gallows-roadhead-pass/fitted-grille-continuation.png) |
| West return and cut face | [Before](../captures/gallows-roadhead-pass/before-west-return.png) | [Fitted](../captures/gallows-roadhead-pass/fitted-west-return.png) |

The native export adds 60 closure components with 864 triangles and retains all 323 incoming collision records. The prior GLB resources and binary prefix, runtime schedule bytes after the digest header and door schedule bytes were preserved. A fresh Blender run reproduced all five runtime package members. Reopening the exported GLB verified every new physical triangle. The scene has 63 embedded images and the site keeps its 67 × 103 m movement bounds.

The earlier `b6d89c53` standard package passed named dispatch, positive network revision binding and rejection of inactive revisions. Its eight images and runtime boundary receipt match the isolated review byte for byte.

- The gate blocked all 324 two-sided crouched and standing sweeps and 648 low and jump-height capsule probes. All 81 crouched rays hit its lower leaves. At standing eye height, 50 rays pass through real grille gaps and 31 hit bars.
- The quarter-metre arrival search reached 1,513 far-side locations per posture before the fit and zero afterward. A running jump lands on existing ground at Z99.255 m, compared with Z101.8125 m in the ordinary scene.
- Spectral movement around the original van sanctuary stopped against the east return at Z98.130 m, compared with Z99.990 m in the ordinary scene. The canonical van deck spawn remains X35.75 m, Z92.90 m.

This checkpoint covers the southern arrival and its returns. The remaining railway edges need their own station and sightline reviews. [Exact package receipt](standard-package-receipt.json) · [Runtime measurements](runtime-boundary.tsv) · [Isolated receipt](isolated-receipt.json) · [Geometry readback](construction.json) · [Signed files](source-hashes.tsv)

Rebuild with `blender --background --factory-startup --disable-autoexec --python-exit-code 9 --python tools/build_gallows_roadhead.py`. The exact package witness is `org.beckenburg.GallowsRoadheadReview <output> <signed-packet>`.
