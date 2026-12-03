# Camp Hollow Creek pavilion and dock service fittings

Use `-Dbeckenburg.review.hollowCreekFurnishings=true` before `-jar` to select the named review. The fitted source retains all 598 original scene placements and 7,070 physical records. The existing pavilion tables, hearth, dock starter, breaker and ventilation remain in their original measured positions. [Signed source files](source-hashes.tsv) · [Measured model placements](construction.json)

The pavilion washstand faces the working aisle from `(36.45, 0, 46.60)`. The installed WLD-02 timber fitting retains its source model and adds a recessed enamel bowl, metal drain, supported catch pan and folded cotton towel. Its approach stays clear of the pavilion crossing between the washhouse and tent loops.

The boat-service shed has a wall-mounted first-aid cabinet and one supported shallow shelf for a latched spare-parts case and short wrench. Both working faces open toward the interior. The 90 mm entrance rise previously stopped the normal native body capsule. A 760 mm timber ramp meets the actual shed floor and dock deck at a 0.118 grade. Its footprint fits the measured doorway and leaves the original starter sightline available.

## Physical and visual verification

The standard legacy geometry stops both postures at `(26.68, −1.30, −6.347)` on the old threshold. The fitted geometry passes approach, entry and exit in both postures, both pavilion paths, the measured starter sightline, the visible working faces and seven points on the threshold incline. Independent reimport matched thirteen fitted mesh components to their actual HCS2 triangles. Only the ramp contributes new walking support. The runtime model, collision and manifest bytes reproduced in a second Blender export. [Blender measurements](blender-readback.json)

The existing native oracle passed 1,041 support samples, eight non-walkable roof samples, 346 sight rays, fourteen bank interiors and twelve standing zone anchors. It accepted all 969 route points and 939 route sweeps in its existing sample set.

The exact Windows archive reproduced all ten legacy and named camera frames byte for byte. Both scene selections passed the original native oracle. The named case also passed the supported physical starter and breaker controls, independent power behavior for all ten dock lights, and a four-peer TCP round with replicated van exit and return. [Exact package receipt](standard-package-review.json)

| Standing view | Previous ordinary scene | Fitted scene |
| --- | --- | --- |
| Pavilion from the aisle | [Before](../captures/hollow-creek-furnishing-pass/pavilion-approach-before.png) | [Fitted](../captures/hollow-creek-furnishing-pass/pavilion-approach-fitted.png) |
| Washstand and towel | [Before](../captures/hollow-creek-furnishing-pass/pavilion-washstand-before.png) | [Fitted](../captures/hollow-creek-furnishing-pass/pavilion-washstand-fitted.png) |
| Dock threshold and generator | [Before](../captures/hollow-creek-furnishing-pass/shed-exterior-before.png) | [Fitted](../captures/hollow-creek-furnishing-pass/shed-exterior-fitted.png) |
| First aid and repair shelf | [Before](../captures/hollow-creek-furnishing-pass/shed-service-before.png) | [Fitted](../captures/hollow-creek-furnishing-pass/shed-service-fitted.png) |

The west picnic site's two chairs face outward from their table approach. Their measured forward directions have dot products of 0.64 and 0.46 with the vectors toward the table centre. Reorienting these chairs requires refitting their individual feet on the terrain. The ranger and washhouse map owners are currently outdoor clearings. [West picnic seating audit](../captures/hollow-creek-furnishing-pass/west-table-seating-audit.png)

## Rebuild the fitted models

The dedicated Blender file contains editable props and packed textures at their measured site coordinates. [Bake source](../../../../tools/build_hollow_creek_furnishings.py) · [Native gameplay review](../../../../tools/java/HollowCreekFurnishingReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_hollow_creek_furnishings.py
```
