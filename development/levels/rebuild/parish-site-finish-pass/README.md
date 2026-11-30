# St. Brigid Parish material and palette review

Set `-Dbeckenburg.review.parishSiteFinishes=true` before `-jar` to open the named Parish material review.

Honey limestone and dark brown slate define the exterior. The nave, chancel and chapel have lime plaster above carved limestone ribs. Irregular dark stone courses distinguish the crypt. The nave floor carries muted terracotta bands along the actual processional route. The chancel and chapel change to altar flagstone and quarry tile. The offices, consultation room, vestry and vestments use warm oak with measured wear at foot traffic and working positions. [Approved Parish concept board](../../../../assets/concept-art/v001/04-environments/church-environment-original.png)

The fitted floor patterns follow 50 recorded routes and the measured furniture footprints, including pews, candle stands, the basin and the service desks. The processional atlas also covers the original crypt-wall cap at Y=0 where it meets the nave slab. Sharing that projection removes the competing colors along the centre aisle. [Surface and wear measurements](surface-receipt.json)

## Export and runtime review

The export binds sixteen texture pairs to 12,146 faces on 390 architecture nodes. All 38,325 parent triangles, original position and normal streams, HCS2, and room and service schedules match the signed base. The forty-one protected glass, lead, pew and candle nodes retain their exact render bindings. Blender reimported the albedo and tangent normals as sRGB and linear data. [Signed sources](source-hashes.tsv) · [Blender readback](blender-readback.json)

The fitted software preview changed color and kept byte-identical full-frame depth in all twelve matched views. The real candle controls verified fourteen emissive wicks and two warm light sources through a breaker blackout. The native checks also exercised the chapel glazing and aisle access and the service-room fixtures. The raised slate view is a survey camera. The remaining captures use standing eye height over supported floors. [Preview receipt and frame hashes](material-preview-review.json)

The GLB grew from 4,053,832 to 7,428,464 bytes. The new base color maps total 10,002,432 bytes at four bytes per texel before renderer residency. The GLB carries the tangent-normal companions for authored relief. The software comparison uses embedded albedo.

The exact Windows archive `f2ead544b6e6804e29e6798e216a086aea2574298996e978d24f13ae6b289f50` loaded the signed Parish Site Finishes packet directly and preserved full-frame depth at all twelve paired views. The named case repeated 116 glazing rays, twelve chapel sightlines, twelve two-way chapel routes, three door sweeps, nineteen service routes and the four furniture reaches. Both warm candle sources and all fourteen wicks passed the unchanged powered and blackout comparison. [Exact archive and physical controls](standard-package-review.json) · [Service routes](exact-service-checks.tsv)

## Matched views

| View | Furnished parent | Parish finish |
| --- | --- | --- |
| Nave processional aisle | [Before](../captures/parish-site-finish-pass/parish-nave-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-nave-fitted.png) |
| Nave vault | [Before](../captures/parish-site-finish-pass/parish-nave-vault-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-nave-vault-fitted.png) |
| Side chapel glazing | [Before](../captures/parish-site-finish-pass/parish-chapel-glass-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-chapel-glass-fitted.png) |
| Garden facade | [Before](../captures/parish-site-finish-pass/parish-garden-facade-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-garden-facade-fitted.png) |
| Chancel under blackout | [Before](../captures/parish-site-finish-pass/parish-chancel-blackout-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-chancel-blackout-fitted.png) |
| Parish office | [Before](../captures/parish-site-finish-pass/parish-office-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-office-fitted.png) |
| Vestry basin and tile | [Before](../captures/parish-site-finish-pass/parish-vestry-wash-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-vestry-wash-fitted.png) |
| Raised slate survey | [Before](../captures/parish-site-finish-pass/parish-roof-survey-before.png) | [Fitted](../captures/parish-site-finish-pass/parish-roof-survey-fitted.png) |

Rebuild from the signed fitted Parish packet using Blender. Import the emitted GLB to inspect the surface nodes and normal maps. [Bake source](../../../../tools/bake_parish_site_finish.py) · [Runtime review](../../../../tools/java/ParishSiteFinishReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_parish_site_finish.py
```
