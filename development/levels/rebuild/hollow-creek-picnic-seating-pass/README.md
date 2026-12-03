# Camp Hollow Creek west picnic seating

Set `-Dbeckenburg.review.hollowCreekPicnicSeating=true` before `-jar` to select the picnic fit. This review includes the signed pavilion and dock furnishings. The earlier furnishings and legacy map still select their own revisions.

The west chair keeps its pivot at X15.70, Z30.40 and turns 0.376 radians toward the table. The second moves out of the uneven ground to X18.42, Z30.94 and turns −0.967 radians toward the table. Both chairs retain their original UVs, textures, pivots and triangle topology. The lower rails were refitted to eight measured terrain contacts. The working faces are clear from both standing and crouched approaches. [Installed measurements](construction.json) · [Native foot probes](foot-probes.tsv)

One cleanup group uses the existing worn tea tin and a small sage-enamel tray. The tray spans ordinary board joints on two short rails. Each rail rests on actual planks at Y0.410 m. The tea tin sits on the tray pan. The local shell has 288 triangles and a small chipped enamel texture. [Export readback](blender-readback.json)

The exact isolated game archive checked both directions in both postures at the chairs. All 656 existing body points and 641 swept segments on eleven L09 tracks stayed clear. The earlier native oracle passed 1,041 support points, 346 optical rays and 939 route sweeps. Four local TCP peers selected the same picnic revision and witnessed the van exit and return. [Isolated archive receipt](isolated-package-review.json) · [L09 tracks](l09-widths.tsv)

The combined Windows archive repeated the measured access and native checks, reproduced all eight captures byte for byte, and passed the named four-peer TCP review. [Combined archive receipt](standard-package-review.json)

| View | Existing furnishings | Cumulative picnic fit |
| --- | --- | --- |
| West picnic site | [Before](../captures/hollow-creek-picnic-seating-pass/picnic-overview-before.png) | [Fitted](../captures/hollow-creek-picnic-seating-pass/picnic-overview-fitted.png) |
| East chair approach | [Before](../captures/hollow-creek-picnic-seating-pass/inward-east-chair-before.png) | [Fitted](../captures/hollow-creek-picnic-seating-pass/inward-east-chair-fitted.png) |
| Tabletop cleanup tray | [Before](../captures/hollow-creek-picnic-seating-pass/table-tray-before.png) | [Fitted](../captures/hollow-creek-picnic-seating-pass/table-tray-fitted.png) |
| West chair at crouched eye height | [Before](../captures/hollow-creek-picnic-seating-pass/west-foot-contact-before.png) | [Fitted](../captures/hollow-creek-picnic-seating-pass/west-foot-contact-fitted.png) |

The editable Blender file holds the two chair models, tray, tin and original picnic table at their authored placements. The bake reads the original chairs and furnishing packet from the installed game archive. [Bake source](../../../../tools/build_hollow_creek_picnic_seating.py) · [Runtime review](../../../../tools/java/HollowCreekPicnicSeatingReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_hollow_creek_picnic_seating.py
```
