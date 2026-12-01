# St. Brigid Parish music archive

St. Brigid Parish now loads the cumulative music archive revision from the ordinary location picker. The explicit `-Dbeckenburg.review.parishMusicArchive=true` option selects the same revision and takes precedence over earlier named reviews. Existing Parish editor saves still load on their original coordinate source. [Ordinary dispatch verification](../verification/parish-default-2026-11-30/README.md)

The music room at Y3 was an empty shell beside the choir. It now has a writing desk with a clear knee opening, a chair facing the desk, and an archive cabinet with pulls facing the working aisle. The desk supports an open evensong score and a spare bound folio. The score's original book geometry and binding remain in use. The notation is applied to sixteen measured page faces and reads from the desk side.

| Native software view | Devotional parent | Music archive fit |
| --- | --- | --- |
| Archive entrance | [Before](../captures/parish-music-archive-pass/music-archive-from-entry-before.png) | [Fitted](../captures/parish-music-archive-pass/music-archive-from-entry-fitted.png) |
| Score and folio | [Before](../captures/parish-music-archive-pass/music-archive-working-score-before.png) | [Fitted](../captures/parish-music-archive-pass/music-archive-working-score-fitted.png) |
| Archive cabinet | [Before](../captures/parish-music-archive-pass/music-archive-cabinet-before.png) | [Fitted](../captures/parish-music-archive-pass/music-archive-cabinet-fitted.png) |

The isolated archive passed the original L33 choir stair, four upper doors, the route to the organ-service room and both archive working approaches in both directions and postures. The existing L09 confessional approach, three eye-occlusion checks, real hiding and reemergence also passed. All 586 unrelated collision components and all signed room, door, candle and refuge authority remain exact. Five fitted components add 888 native faces. The two books rest 0.5 mm above the measured Y3.711 m tabletop plane.

The exact standard Windows archive reproduced all six comparison images and verified both prior and newly signed content. The scene advances from 45,705 to 46,593 render triangles and from 52 to 54 embedded images. Its GLB grows by 285,820 bytes.

Three connected players shared the fitted Parish revision. The host accepted confessional hiding and emergence in both postures, rejected hiding from the aisle, and accepted the arrival door and nave EMF evidence. The same exact archive passed the independent packaged multiplayer round. [Parish case](case.tsv) · [Independent round](combined-full-round.txt)

Two RTX 5070 run orders used four fresh OpenGL processes and 30 warm draws per pose and process. The archive furnishing adds 888 submitted triangles at both poses, 85,248 geometry bytes and 1,204,224 texture bytes to the first score view. Both variants built 27 mip chains in that first view. All warm observations reused geometry and texture allocations. The warm OpenGL worker median increased by 0.077–0.216 ms at the score and 0.140–0.304 ms at the cabinet, including readback. Tail timings varied with run order. [Renderer comparison](rtx-comparison.tsv) · [Exact OpenGL archive](rtx-archive-identity.json)

- [Signed model and native resources](source-hashes.tsv)
- [Indexed assets, measured fittings and surface checks](construction.json)
- [Editable fitted scene](parish-music-archive.blend)
- [Original evensong page texture](parish-evensong-pages.png)
- [Isolated package and six capture hashes](isolated-receipt.json)
- [Standard archive and captured output](standard-package-receipt.json)

The authoring tool checks the signed devotional parent, builds the fittings and independently reimports the exported model. The package witness `org.beckenburg.ParishMusicArchiveReview` takes `<output> <signed-packet>`. The live witness `org.beckenburg.ParishNativeReview <output> --ordinary` checks the location picker, legacy saves and live three-peer confessional replay. `--music-archive` exercises the explicit selector.

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_music_archive.py
```
