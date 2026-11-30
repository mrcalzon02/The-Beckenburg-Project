# Camp Hollow Creek washhouse approach

Set `-Dbeckenburg.review.hollowCreekWashPoint=true` before `-jar` to select the wash point. This named revision includes the pavilion and dock furnishings and the west picnic fit. The three earlier selectors retain their original revisions.

The outward-facing hand pump and pail sit beside the washhouse approach. The pump uses the indexed camp rough and the pail retains its original bowl and handle UVs. Weathered cast iron, a recessed bronze outlet, the fitted lever hinge and galvanized fasteners distinguish the working faces. Four mounting points and twelve pail bearings follow the measured terrain. The pump and pail are collision-bearing scenery. [Placement and source model measurements](construction.json)

The wash point adds one scene instance and six native collision components with 848 triangles. It retains all 602 parent scene instances and all 7,085 collision components. Both standing and crouched hunters can reach the pail and lever positions and approach from either direction. The signed review preserved all 2,222 sampled body positions and 2,200 swept segments on the two washhouse approaches, plus 656 positions and 641 sweeps on L09. The inherited native oracle passed 1,041 support probes, 346 sight rays and 939 route sweeps. Four local TCP peers witnessed the van exit and return using the same map revision. [Isolated package proof](isolated-package-review.json) · [L09 samples](l09-widths.tsv)

The ordinary Windows archive selected the four expected revisions, mounted matching scene and collision bytes, rejected mismatched network revisions, and reproduced all six gameplay captures byte for byte. [Standard archive proof](standard-package-review.json)

The exact Windows build also passed four-peer van departure and return on both the legacy and wash selectors. Four paired hardware runs reached the washhouse on actual TCP movement, with the observer receiving the same supported stance. [Live route and RTX measurements](../../../performance/hardware/2026-11-30-hollow-creek-wash-point/README.md)

| View | Earlier picnic fit | Added wash point |
| --- | --- | --- |
| Washhouse approach | [Before](../captures/hollow-creek-wash-point-pass/wash-approach-before.png) | [Fitted](../captures/hollow-creek-wash-point-pass/wash-approach-fitted.png) |
| Pump and recessed outlet | [Before](../captures/hollow-creek-wash-point-pass/wash-spout-before.png) | [Fitted](../captures/hollow-creek-wash-point-pass/wash-spout-fitted.png) |
| Pail and terrain at crouched eye height | [Before](../captures/hollow-creek-wash-point-pass/pail-bearing-before.png) | [Fitted](../captures/hollow-creek-wash-point-pass/pail-bearing-fitted.png) |

The editable Blender source includes the original supporting terrain for inspection. [Blender source](wash-point.blend) · [Bake tool](../../../../tools/build_hollow_creek_wash_point.py) · [Archive review tool](../../../../tools/java/HollowCreekWashPointReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_hollow_creek_wash_point.py
```
