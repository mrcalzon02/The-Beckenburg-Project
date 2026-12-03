# Eight Pines manager bathroom

The manager's quarters now have a private bathroom in the northeast bay. Its west-facing door opens into the lodging. The original toilet faces the aisle with its cistern and waste connection against the north wall. A basin, a recessed shower tray and a wall lamp complete the fit. The lamp follows the manager circuit EP-09.

Launch the packaged game with `-Dbeckenburg.review.eightPinesManagerBath=true` and select Eight Pines from Castle dispatch to review the fit. The regular Castle Solo picker still selects signed Town Road.

[Lodging before](../captures/eight-pines-manager-bath-pass/manager-bedroom-before.png) · [Closed bathroom door from the lodging](../captures/eight-pines-manager-bath-pass/manager-bedroom-after.png) · [Original toilet mounted at the north wall](../captures/eight-pines-manager-bath-pass/manager-toilet-mount.png) · [Recessed shower](../captures/eight-pines-manager-bath-pass/manager-shower.png)

The child space remains part of the manager's existing gameplay zone. The map contains 33 accessible physical spaces within its 40-space brief. The bed, cupboard, linen press and working office door retain their signed placement. [Construction](construction.json)

Independent Blender reimport matched all 13 new render and collision components. The 459 inherited collision records and all live predecessor GLB buffer contents were preserved. The original toilet retains all 750 faces, UVs and material. The existing office leaf and the new bathroom leaf cleared 182 tested positions, with six privacy rays blocked before reaching the fixtures. All 40 standing and crouched capsule checks passed, including the original furnishing routes and the new fixture approaches. [Blender reimport](reimport-summary.json) · [Movement checks](independent-capsule.tsv) · [Runtime GLB readback](decoder-readback.txt)

## Packaged game

The frozen Windows package reproduced five comparison renders and the runtime table byte for byte. The verifier checked 80 inherited lodging sweeps, 16 doorway checks, 12 fixture approaches and returns, both eye heights and the manager circuit. All seven historical housekeeping outputs also matched. The package preserved 335 previous site resources and all 1,115 model resources. Ordinary Castle Solo dispatched and played signed Town Road. The independent normal TCP case reached absolution. [Runtime review](manager-bath-runtime.tsv) · [Archive receipt](archive-receipt.json) · [Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

The initial live case caught a first-contact stall during the closed reception jump. Recovery now uses the identity registered by the signed scene loader. The cold check no longer initializes the other named scenes, and the focused TCP case landed both jumps on the inherited supported positions. [Initial failure and isolated diagnosis](cold-reception-recovery.txt) · [Focused TCP results](cold-tcp-jumps.tsv)

The next live case exposed the door snapshot's 96-character field limit when the manager's entry became the twentieth open door. The snapshot now uses the existing frame budget and keeps the same validated list of door IDs. [Door snapshot reproduction and checks](door-snapshot-recovery.txt)

The accepted three-peer case kept all 21 doors open through the manager bathroom entry. Host and witness received the same 104-character door snapshot. The hunter entered and returned in both postures, and the witness saw the bathroom as a child of the manager's existing gameplay zone. All eight inherited guest bathroom routes, both reception landings, the laundry shelf and the power and washer controls passed. The plant breaker had tripped, and live interaction restored it. All three peers reached absolution. Both hunters earned 534 credits and 154 XP. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

## Reproduce the fit

Run `python tools/build_eight_pines_manager_bath.py --output <packet> --archive <signed Housekeeping JAR>` with NumPy available.

Compile `tools/java/EightPinesManagerBathReview.java` against the game JAR and run `org.beckenburg.EightPinesManagerBathReview <output> --packaged <packet>` with the test preferences factory on the classpath.
