# Greywater processing and cold-store fit

Set `-Dbeckenburg.review.greywaterProcessingFurnishings=true` before `-jar` to open the named version in Solo or LAN. The processing floor has a rinse station, conveyor, can seamer and loading dolly. The cold room has open fish bins with a clear receiving approach.

The source tool checks four floor contacts for each installation and reimports the GLB to measure the actual working faces. Each station faces a usable work area. All 519 previous collision components are retained. The new route review covers 18 approaches in both directions and postures, 16 doors, two switch positions, and the cold room refuge. [Geometry, materials and working reaches](placements.json)

The standard Windows JAR `b05c8093fca99572ba698a6baea84869d31adfaecce070bd447e7456a1a01738` loaded named revision `7f8594b002dd1c4c820f42047ca218ad792c1b238f169a307a41fef03b2dc90d-1105c6f4e0edc1c9`. Both named and baseline sources passed the door states and sweeps. The named fit passed the five working-face checks and all 18 routes. [Processing stations](../captures/greywater-processing-furnishing-pass/processing-fitted.png) · [Cold store](../captures/greywater-processing-furnishing-pass/cold-store-fitted.png)

Three independent LAN peers completed the contract in that named revision. The run covered the cargo and gallery stair, replicated evidence collection, the breaker and generator, and settlement from the mess hall for 479 credits and 146 XP. [Recorded LAN case](case.tsv)

On an RTX 5070, the exact shaded archive `f52b7a4f8a994c8a1e8b58e1f9574bbb5e339eafeb76cac5153447b9e7c784d0` measured 5.88 ms median and 8.89 ms at the 95th percentile over 30 warmed frames in the scripted interior view at 640 × 400. This measures one view of the furnished review.

```powershell
python tools/verify_greywater_review.py --processing
python tools/verify_greywater_review.py --processing --case
```
