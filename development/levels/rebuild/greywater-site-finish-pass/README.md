# Greywater site finishes

Greywater’s processing hall has warm quarry tile, worn amber at the conveyor work edge, and water-darkened tile along the surveyed rinse and receiving paths. Salt-green factory block meets pale enamel tile in the washroom and cold store. Red quarry tile marks the wash and boiler rooms, worn pine follows the crew and gallery floors, and graphite slate follows all ten roof slopes. The yard carries damp concrete, and the two physically overlapping processing and gallery ceiling caps use the same ivory projection. [Route and material measurements](material-proof.json)

The packet builds from fitted GLB `79b602039a48ea94f1550eca020ca678d1ca08d788343e6cc5381a45dd173773`. The new signed GLB `06af5387d20bc81992f6404ffea5a2d5300afb3342c8005617c422aa80bd087d` is 11,676,324 bytes. It rebinds 883 faces across 132 actual architectural nodes, with nine sRGB albedos and nine linear normal maps. Independent export inspection matched all 40,738 source triangles, 526 active nodes, and 208 existing textured or alpha primitives. It verified unit tangents, UV bindings, embedded image hashes and intended clamp or repeat samplers. The HCS2, door and route digests match the fitted source. [Signed packet](source-hashes.tsv) · [Independent export check](export-validation.json)

## Runtime review

The site option is `-Dbeckenburg.review.greywaterSiteFinishes=true` and the resource directory is `org/beckenburg/sites/wld-13/site-finishes/`. On the standard base JAR `4307c6e10f1ef0d21586733d3c8f0293dc20c086e093a942cd3f0021ac90753b`, an isolated overlay with this selector loaded revision `c9f4a4791c949337541960c6d2fc67af48a747cd7afe587a6a95b29b2776319f-1105c6f4e0edc1c9`, including through the network revision constructor. Ten software views matched the furnished parent’s raw depth exactly and showed changed color. The production room review passed all 18 routes in both directions and postures, 16 door sweeps, five working faces, both switches, the cold refuge and ritual validity. The roof views use an elevated review camera. The software capture checks the albedo. The embedded normal maps are independently validated source for the shared normal-light pass. [Matched readbacks](paired-readbacks.tsv)

[Processing before](../captures/greywater-site-finish-pass/processing-before.png) · [Processing fitted](../captures/greywater-site-finish-pass/processing-fitted.png) · [Rinse work lane](../captures/greywater-site-finish-pass/rinse-wet-route-fitted.png) · [Cold receiving](../captures/greywater-site-finish-pass/cold-receiving-fitted.png) · [Washroom](../captures/greywater-site-finish-pass/wash-fitted.png) · [Gallery](../captures/greywater-site-finish-pass/gallery-fitted.png) · [South roof eave](../captures/greywater-site-finish-pass/south-eave-fitted.png)

The standard game JAR `f2ead544b6e6804e29e6798e216a086aea2574298996e978d24f13ae6b289f50` carried the signed GLB, collision, runtime inputs and door schedule byte for byte. In `GreywaterSiteFinishReview` packaged mode, `-Dbeckenburg.siteFinishNormals.disabled=true` reproduced all ten depth, RGB and encoded PNG hashes in [the matched readbacks](paired-readbacks.tsv). The Greywater processing review selected the furnished parent for comparison and enabled the site finish for the fitted level. With normal detail enabled, the named revision passed 16 door checks per source, 18 routes, five working faces, both switches, the cold refuge and ritual validation.

`GreywaterInvestigationReview` ran from that JAR with `-Dbeckenburg.review.greywaterSiteFinishes=true`. The investigator, witness and Spirit joined through real loopback TCP with the signed finish revision. The case passed the gallery stair, UV footprint, anchor ward, three walk-in refuges and replicated boiler controls. All three peers received `ABSOLVED`, and the investigator received 479 credits and 146 XP. [Exact packaged case](case.tsv)

The room atlases resolve about 40–43 texels per metre, and the repeat textures resolve up to 160 texels per metre. The nine albedos total 11,804,672 bytes of base RGBA data and an estimated 3,934,768 additional bytes for complete mip chains. These are projected texture sizes ahead of the packaged hardware replay.

## Rebuild and verify

Run the bake and independent inspection with Python and NumPy. The bake writes textures and a signed candidate to the chosen output. [Bake source](../../../../tools/bake_greywater_site_finishes.py) · [Export verifier](../../../../tools/verify_greywater_site_finishes.py) · [Runtime camera review](../../../../tools/java/GreywaterSiteFinishReview.java)

```powershell
& $python tools/bake_greywater_site_finishes.py --output build/greywater-site-finishes/rebuilt
& $python tools/verify_greywater_site_finishes.py --packet build/greywater-site-finishes/rebuilt
```
