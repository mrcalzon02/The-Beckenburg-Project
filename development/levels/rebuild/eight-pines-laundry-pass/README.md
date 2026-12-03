# Eight Pines laundry

Launch the signed laundry-only revision with `-Dbeckenburg.review.eightPinesLaundry=true` before `-jar`. Use `-Dbeckenburg.review.eightPinesBaseline=true` for the original lodge. Ordinary play loads the cumulative [east service verge](../eight-pines-east-verge-pass/README.md), which includes this fit.

The original washer had its drum and control knob on the east side of the appliance. Its device record pointed into the aisle on the +Z side. The washer now faces that aisle and rests on all four feet. The native device retains the original identity, position, room and power behavior. A narrow folding table and folded towels fit against the east wall. The table uses the lodge's reception table model and the towels use the existing laundry shelf stock. Its west edge has a clear working approach.

| Native software view | Original room | Laundry fit |
| --- | --- | --- |
| Washer working face | [Before](../captures/eight-pines-laundry-pass/washer-working-face-before.png) | [Fitted](../captures/eight-pines-laundry-pass/washer-working-face-fitted.png) |
| Laundry from the west door | [Before](../captures/eight-pines-laundry-pass/laundry-west-approach-before.png) | [Fitted](../captures/eight-pines-laundry-pass/laundry-west-approach-fitted.png) |
| Washer side clearance | [Before](../captures/eight-pines-laundry-pass/washer-side-clearance-before.png) | [Fitted](../captures/eight-pines-laundry-pass/washer-side-clearance-fitted.png) |
| Folding relationship | [Before](../captures/eight-pines-laundry-pass/linen-folding-relationship-before.png) | [Fitted](../captures/eight-pines-laundry-pass/linen-folding-relationship-fitted.png) |

The washer turns 90 degrees and shifts 140 mm toward the wall. An earlier smaller shift removed a standing or crouched stance near the cleansing circle at X43.2, Z41.4. The 2,502 cleansing posture checks preserved every previously usable stance and gained two. All 22 authored routes retained their matching 4,518 paired posture outcomes, as did 504 open and closed posture controls across the fourteen doors. The table and towel bearings pass independent reimport. The towels sit 0.5 mm above the table surface plane. The four table feet and four washer feet meet the original floor, and the 144 folding-approach controls remain clear. The named native washer focuses and toggles in both postures, rejects unpowered use and produces the existing electric hum when running.

The exact standard Windows archive passed the independent full round. The named three-peer laundry replay verified the signed map, actual van-to-laundry path, fitted door, powered washer start and stop in both postures with a remote witness, and the approach to the folding side. The folding station adds 224 faces using the existing meshes and textures. The model archive grows by 660 bytes, with no added texture payload.

- [Signed resource hashes](source-hashes.tsv)
- [Measured transforms, asset provenance and original component counts](construction.json)
- [Packed editable Blender scene](motor-lodge-laundry-editable.blend)
- [Standard archive receipt](standard-package-receipt.json)
- [Named three-peer laundry replay](case.tsv)
- [Independent packaged full round](combined-full-round.txt)

The portable Python bakers are `tools/build_eight_pines_laundry.py` and `tools/build_eight_pines_folding.py`. Run them in sequence with Python and NumPy, passing the first packet output as the folding builder's `--input`. Blender can independently reimport the promoted GLB through `tools/verify_eight_pines_laundry_export.py`. The packaged witness `org.beckenburg.EightPinesLaundryReview` takes `<output> <default-layout> --packaged <signed-packet>`. The separate `org.beckenburg.EightPinesLaundryLanReview` drives the named host and three peers through the van, actual fitted laundry door, direct washer interaction and folding approach.
