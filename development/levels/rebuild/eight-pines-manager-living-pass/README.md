# Eight Pines manager kitchenette and sitting area

The manager's quarters now have the original oak kitchenette on the east wall and a reading chair and side table along the south side. The counter, chair and side table use the project's original models. The manager's bed, linen press, cupboard, private bathroom and office entrance retain their signed positions.

[Kitchenette before](../captures/eight-pines-manager-living-pass/manager-kitchenette-before.png) · [Fitted kitchenette](../captures/eight-pines-manager-living-pass/manager-kitchenette-after.png) · [Sitting area before](../captures/eight-pines-manager-living-pass/manager-sitting-area-before.png) · [Fitted sitting area](../captures/eight-pines-manager-living-pass/manager-sitting-area-after.png)

Both the kitchenette sink and the bathroom basin can be aimed at and operated. The kitchen counter's placed mesh opens two hidden faces beneath the bowl, so the rising water is visible. The faucet and bowl have their own aimed collision component. The hob and cabinets keep their physical surfaces.

[Kitchen sink filling](../captures/eight-pines-manager-living-pass/manager-kitchen-sink-running.png) · [Bathroom basin filling](../captures/eight-pines-manager-living-pass/manager-bath-sink-running.png) · [Fixture controls](manager-living-sinks.tsv)

Open the packaged game with `-Dbeckenburg.review.eightPinesManagerLiving=true` and select Eight Pines from Castle dispatch to review the fit. The regular Castle Solo picker loads signed Town Road.

## Geometry and movement

Independent reimport confirmed the three original furniture fits, the two removed cabinet faces and all 182 existing office and bathroom leaf positions. The new GLB is 14,665,132 bytes with 60 embedded images. Compacting unused asset data preserved the active vertex, normal, material, UV and image data and the 164,935 inherited ordered face identities. All 472 inherited native collision records and the signed door schedule were preserved. The room layout still has 33 accessible physical spaces within the 40-space brief. [Construction](construction.json) · [Blender reimport](reimport-summary.json) · [Runtime decoder](decoder-readback.txt)

The 246 standing and crouched movement checks covered the office, bathroom, bed, cupboard, linen press, switch and the new cooker, sink, chair and table approaches. Both sinks responded to physical aim, visibly filled with electrical supply off, and drained after shutoff. The cabinet and hob produced no sink target. A closed bathroom door took selection priority over the basin. [Independent movement](independent-capsule.tsv) · [Packaged movement](manager-living-movement.tsv) · [Sink controls and frame readback](manager-living-sinks.tsv)

## Packaged game

The Windows JAR reproduced the eight captures and both runtime tables byte for byte. It also reproduced all six historical Manager Bath outputs and preserved the 340 predecessor site resources and all 1,115 model resources. Castle Solo dispatched signed Town Road. The independent normal TCP match reached absolution. [Archive receipt](archive-receipt.json) · [Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

In the named three-peer case, the running water, shutoff and drained states at both signed sinks matched on the host and witness. The eight guest bathroom routes, manager bathroom, reception landings, plant controls, washer and shelf also passed. Host and witness retained the same 21 open doors. All three peers reached absolution, and both hunters earned 534 credits and 154 XP. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

## Reproduce

Run `python tools/build_eight_pines_manager_living.py --output <packet> --archive <signed Manager Bath JAR>` with NumPy available. Compile `tools/java/EightPinesManagerLivingReview.java` against the game JAR and run `org.beckenburg.EightPinesManagerLivingReview <output> --packaged <packet>` with the test preferences factory.
