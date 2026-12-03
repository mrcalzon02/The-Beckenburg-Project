# Blackpine Camp usable furnishings and work clutter

Eight desks and cabin tables now have chairs facing the actual work surfaces. The mess hall has two four-seat tables with opposing benches, and worn tins, mugs and plates sit on the measured tabletops. The southeast furniture stays clear of the defended rite and common throughway.

The kitchen plate bears on the prep table beside the journal. It previously had 65 mm of air beneath it over the sink bowl. The repair service note had a 970 mm gap above the hollow supply crate's centre. It now sits on a clear patch of the workbench. The tabletop, pegboard and vice collision follows the visible pieces, so players can look over the front edge and select the actual story note from standing or crouching.

The mess hall, washhouse and foreman rain barrels now sit outside their south walls at graded footing, with taps facing the yard. The timber store has a low board-offcut pile in the back corner. The signed model retains the original pivot and 84 grounded triangles, with separate sawn ends and longitudinal grain. The rough's detached canvas was at least 55 mm above the boards. [Permanent placement coordinates](placements.tsv) · [Offcut construction and signed source](offcut-materials.json)

| Native software view | Before | Fitted |
| --- | --- | --- |
| North mess table and tins | [Before](../captures/blackpine-functional-furnishing-pass/mess-near-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/mess-near-fitted.png) |
| South mess table and throughway | [Before](../captures/blackpine-functional-furnishing-pass/mess-seating-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/mess-seating-fitted.png) |
| Mill office | [Before](../captures/blackpine-functional-furnishing-pass/mill-office-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/mill-office-fitted.png) |
| Foreman cabin | [Before](../captures/blackpine-functional-furnishing-pass/foreman-cabin-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/foreman-cabin-fitted.png) |
| Kitchen prep table | [Before](../captures/blackpine-functional-furnishing-pass/kitchen-prep-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/kitchen-prep-fitted.png) |
| Repair service note | [Before](../captures/blackpine-functional-furnishing-pass/repair-service-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/repair-service-fitted.png) |
| Timber offcuts | [Before](../captures/blackpine-functional-furnishing-pass/timber-offcuts-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/timber-offcuts-fitted.png) |
| Exterior rain barrel | [Before](../captures/blackpine-functional-furnishing-pass/mess-rainwater-exterior-before.png) | [Fitted](../captures/blackpine-functional-furnishing-pass/mess-rainwater-exterior-fitted.png) |

The native review recorded 1,540 rite and mess route controls, 330 timber-store route controls and 299 successful service-note focus probes. It preserved room, door, van, electrical and ritual coordinates. The small table objects and offcuts are static scenery. [Native review and image hashes](native-review.json)

The standard Windows archive loaded the signed timber asset and resolved the named and default revisions through the normal map and network dispatch. All 16 captures reproduced byte for byte. The default camp also passed its graybox, dressing, lighting and ritual acceptance tests. [Exact standard archive receipt](standard-receipt.json)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_blackpine_timber_offcuts.py
```

Set `-Dbeckenburg.review.blackpineFurnishings=true` to select the named revision. Run `BlackpineCampFurnishingsReview <output> <signed-offcut.glb>` against the ordinary game archive to check named dispatch and capture the matched views.
