# St. Alban Academy material and palette review

Set `-Dbeckenburg.review.academySiteFinishes=true` before `-jar` to select the Academy finish over the Residential layout.

The Academy uses brown-grey ashlar and charcoal slate on the exterior. Lime plaster and olive wainscot tie its circulation and study spaces together. The study and dormitory have broad, oiled oak boards with irregularly staggered joints. The residential washrooms use pale ceramic, darker sage tile bands and a washable glazed base. Stone flags distinguish the changing approach and cloisters. [Approved Academy concept board](../../../../assets/concept-art/v001/04-environments/academy-environment-original.png)

The floor maps cover the measured room slabs. Wear follows the tested doorway and aisle routes, fixture footprints, and working stances. The common wall projection follows the repeated source plane at each overlapping visitor and study joint so the facing finishes align. Existing fixture textures carry through the material pass. [Surface bindings and measured identities](surface-receipt.json)

## Export and playback

The finished GLB binds 16 texture pairs to 5,907 faces on 447 architecture nodes. The archive model contains all 52,014 original render triangles and the same signed HCS2 and room, door and electrical schedules. The renderer samples embedded sRGB albedo. Blender independently reimported all sixteen normal maps as linear tangent-space data and packed the textures into an editable review file. [Signed source identities](source-hashes.tsv) · [Blender readback](blender-readback.json)

Both software and Windows OpenGL renderers drew all twelve matched viewpoints with identical full-frame depth and changed color. The in-game controls used the exact Residential software and shaded archives with a private overlay for the authored scene. The slate overview uses a raised survey camera. The other views use supported standing positions. [Hashes and raw frame samples](material-preview-review.json)

The GLB grew from 7,392,628 to 10,640,416 bytes. The authored base color images total 10,973,184 bytes at four bytes per texel. On the RTX 5070 preview, the first Study view uploaded the same 2,449,248 vertex bytes in both arms. Its texture upload changed from 13,985,664 to 20,211,568 bytes. The fixed Study view has eighteen warm samples per arm. [Physical preview](material-preview-review.json)

The standard Windows archive `4307c6e10f1ef0d21586733d3c8f0293dc20c086e093a942cd3f0021ac90753b` loaded the signed Residential and Academy Site Finishes resources directly. All twelve matched captures kept exact full-frame depth and changed the color buffer. The named fit passed 18 working-face checks, 28 approaches in both directions and postures, both flush shower tray crossings, and the Study door sweep plus closed and open checks. [Standard archive receipt](standard-package-review.json) · [Room check](academy-site-finish-runtime.tsv)

## Matched views

| View | Residential source | Academy finish |
| --- | --- | --- |
| Upper study | [Before](../captures/academy-site-finish-pass/academy-study-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-study-fitted.png) |
| Dormitory 3 | [Before](../captures/academy-site-finish-pass/academy-dormitory-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-dormitory-fitted.png) |
| Visitor washroom | [Before](../captures/academy-site-finish-pass/academy-visitor-wc-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-visitor-wc-fitted.png) |
| Student showers | [Before](../captures/academy-site-finish-pass/academy-student-shower-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-student-shower-fitted.png) |
| West cloister | [Before](../captures/academy-site-finish-pass/academy-cloister-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-cloister-fitted.png) |
| Reception ashlar | [Before](../captures/academy-site-finish-pass/academy-roof-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-roof-fitted.png) |
| Raised slate survey | [Before](../captures/academy-site-finish-pass/academy-roof-survey-before.png) | [Fitted](../captures/academy-site-finish-pass/academy-roof-survey-fitted.png) |

Rebuild from the signed Residential packet in Blender. The script writes generated images and the signed candidate to the ignored build directory. Import the candidate GLB in Blender to inspect the mapped source. [Bake source](../../../../tools/bake_academy_site_finish.py) · [Texture recipes](../../../../tools/academy_finish_textures.py) · [Java review](../../../../tools/java/AcademySiteFinishReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_academy_site_finish.py
```
