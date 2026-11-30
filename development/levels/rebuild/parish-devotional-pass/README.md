# St. Brigid Parish devotional furnishings

Launch the named Parish review with `-Dbeckenburg.review.parishDevotionalFurnishings=true` before `-jar`. The previous Parish material review remains available through `-Dbeckenburg.review.parishSiteFinishes=true`.

The confessional keeps the installed library asset's placement identity and refits its actual screen leaf into a three-bay dark oak booth. The outer kneelers and framed speaking grilles face the central seat. A wool panel covers the front screen, and the right-hand opening gives access to the pocket behind it. Approach from the room passage at `(12.55, 0, 20.00)`, turn left after `(12.55, 0, 19.10)`, and tuck behind the screen at `(11.65, 0, 19.04)`. The cover lies inside that pocket. [Indexed source, dimensions and contact measurements](construction.json)

Two west-wall prayer stations in the side chapel face the aisle at Z15.70 and Z23.70. Each has a supported kneeler, wool pad, sloped book rest and cast brass cross. Six nave and two chapel wall sconces carry individually mounted beeswax candles with warm light through a breaker blackout. The two chancel candle groups keep their original signed rows. [Signed room input](runtime-input.tsv)

The new candle light exposed duplicate wall faces on three inherited partitions. The fitted export culls forty collocated render triangles and retains a measured same-plane receiver at all 2,640 sampled points. The before-and-after defect capture changed color near the lamps without moving the depth mask at any of six shared camera poses. Maximum depth interpolation delta was `5.33e-15` m. [Wall surface measurements](construction.json) · [Matched depth and image hashes](wall-receiver-depth-ab.json)

The native model uses 45,705 render triangles. Blender reimport matched all 34 newly fitted native components to their visible faces and measured the core and outer flame positions above each of the eight wax bodies. The existing physical records number 552 after retiring the original booth rough. The new fixture surfaces block bodies and equipment where the model touches them. [Independent reimport](blender-readback.json) · [Signed package files](source-hashes.tsv)

The exact Windows archive reproduced all twelve standing camera captures and all six fitted depth buffers byte for byte. Both player postures passed the booth approach, entry and exit and the two prayer-station approaches. All nine pocket points and three paired eye/equipment blockers passed. The original chapel windows, roof, altar sightlines, twelve bidirectional posture routes and three door sweeps passed again with the new fixtures fitted. [Exact packaged verification](standard-package-review.json)

## Matched standing views

| View | Parish site finishes | Devotional furnishings |
| --- | --- | --- |
| Confessional | [Before](../captures/parish-devotional-pass/confessional-before.png) | [Fitted](../captures/parish-devotional-pass/confessional-fitted.png) |
| Offset booth opening | [Before](../captures/parish-devotional-pass/confessional-opening-before.png) | [Fitted](../captures/parish-devotional-pass/confessional-opening-fitted.png) |
| North prayer station | [Before](../captures/parish-devotional-pass/chapel-north-prayer-before.png) | [Fitted](../captures/parish-devotional-pass/chapel-north-prayer-fitted.png) |
| South prayer station | [Before](../captures/parish-devotional-pass/chapel-south-prayer-before.png) | [Fitted](../captures/parish-devotional-pass/chapel-south-prayer-fitted.png) |
| Chapel sconce under blackout | [Before](../captures/parish-devotional-pass/chapel-wall-candle-before.png) | [Fitted](../captures/parish-devotional-pass/chapel-wall-candle-fitted.png) |
| Nave candles under blackout | [Before](../captures/parish-devotional-pass/nave-wall-candles-before.png) | [Fitted](../captures/parish-devotional-pass/nave-wall-candles-fitted.png) |

The [chapel sconce](../captures/parish-devotional-pass/chapel-wall-candle-before-trim.png) and [nave candle](../captures/parish-devotional-pass/nave-wall-candles-before-trim.png) captures from before the receiver cleanup show the separate inherited wall defect with the same fixtures and camera settings.

## Authoring and verification

The exact Windows archive passed a separate three-peer Parish run. The host rejected hiding in the aisle and accepted hiding and emerging from behind the confessional screen while standing and crouched. It also completed the independent full game round through settlement. [Parish TCP case](case.tsv) · [Cover and blackout checks](runtime-gameplay.tsv) · [Full round](combined-full-round.txt)

The dedicated Blender source contains the fitted scene and packed materials. The bake uses the signed Parish finish package and can reproduce the runtime GLB, HCS2 and layout. [Bake](../../../../tools/build_parish_devotional_furnishings.py) · [Receiver cleanup](../../../../tools/trim_parish_shared_wall_faces.py) · [Body, sight and render review](../../../../tools/java/ParishDevotionalFurnishingReview.java) · [Cover and candle gameplay review](../../../../tools/java/ParishDevotionalReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_devotional_furnishings.py
```
