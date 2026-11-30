# Gallows Pass track stores

Launch Gallows Pass Railway with `-Dbeckenburg.review.gallowsTrackStores=true` before `-jar` to review the fitted track stores. Ordinary Gallows dispatch still uses the original signed railway. The named scene has its own revision for multiplayer.

The north work bay has a painted rail-tool chest, a disconnected spare points relay and a clearance card with two shims beside the existing vice. The chest and cabinet draw on the indexed Gallows railway models. Their working faces open toward the south aisle. The clearance card reads left to right from the same aisle. The relay spare has no electrical function. The operational register, radio and electrical controls are the original Gallows equipment.

| Native software view | Ordinary source | Fitted work bay |
| --- | --- | --- |
| Track stores | [Before](../captures/gallows-track-stores-pass/stores-work-bay-source.png) | [Fitted](../captures/gallows-track-stores-pass/stores-work-bay-fitted.png) |
| Workbench and card | [Before](../captures/gallows-track-stores-pass/repair-card-source.png) | [Fitted](../captures/gallows-track-stores-pass/repair-card-fitted.png) |
| Rail-tool chest | [Before](../captures/gallows-track-stores-pass/rail-tool-chest-source.png) | [Fitted](../captures/gallows-track-stores-pass/rail-tool-chest-fitted.png) |
| Spare points relay | [Before](../captures/gallows-track-stores-pass/spare-points-relay-source.png) | [Fitted](../captures/gallows-track-stores-pass/spare-points-relay-fitted.png) |

The original chest intersected the north wall by 80 mm and its upper hardware floated 67.5 mm above the lid. The replacement clears the finished wall by 69 mm. The chest and relay have eight floor bearings each. The three worktop pieces have four bearings each, with a 0.5 mm separation from the bench plane in the rendered geometry. Native optical rays reached the chest pull, relay handle and inspection card. The signed packet retained 320 unrelated collision components byte for byte. The second bake reproduced the signed model, collision and schedules. Reimporting the exported GLB confirmed 1,456 corresponding UV and collision triangles, nondegenerate UVs and the embedded non-color normal maps.

The isolated ordinary archive passed 2,492 focused rite, work aisle, threshold and refuge posture controls. All 18 inherited routes retained the same traversal outcomes across 6,112 supported samples, including 6,026 accepted stances. All 11 doors retained their closed and open outcomes across 396 standing and crouched controls. The default and named dispatch each resolved their own network revision and rejected the other. All eight PNGs reproduced byte for byte.

- [Runtime hashes](source-hashes.tsv)
- [Source and physical construction](construction.json)
- [Editable fitted work bay](railway-stores-editable.blend)
- [Native fit and capture receipt](native-review.json)
- [Standard archive dispatch and traversal receipt](standard-package-receipt.json)
- [Isolated packaged dispatch and traversal receipt](isolated-package-receipt.json)
- [Original chest and wall measurements](original-chest-bearings.tsv)

The exact combined Windows archive `6a18638c08ee8337255a1aa4661f766d911377e2ef99c6f796070122ccfb8e68` reproduced all eight captures and retained the nine source entries byte for byte. It passed the full three-peer named Gallows case, including the physical signal door, live UV footprint, generator and breaker, cupboard hiding and `ABSOLVED` settlement with 479 credits and 146 XP. The independent packaged multiplayer round also passed. [Standard archive proof](standard-package-receipt.json) · [Gallows case](case.tsv) · [Independent packaged case](packaged-full-round.txt)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_gallows_track_stores.py
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/verify_gallows_track_stores.py
$review = 'build/gallows-stores-review/standard'
New-Item -ItemType Directory -Force "$review/java", "$review/home" | Out-Null
javac --release 17 -encoding UTF-8 -cp build/beckenburg-game.jar -d "$review/java" tools/java/GallowsTrackStoresReview.java src/test/java/org/beckenburg/VerificationPreferencesFactory.java
java '-Djava.awt.headless=true' '-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory' "-Duser.home=$review/home" "-Djava.io.tmpdir=$review/home" -cp "build/beckenburg-game.jar;$review/java" org.beckenburg.GallowsTrackStoresReview "$review/views" development/levels/rebuild/gallows-pass --packaged development/levels/rebuild/gallows-track-stores-pass
```
