# Eight Pines heating plant

The heating room now has the original indexed boiler on the west side of its slab. The two branches attach at the stock terminals and run into the floor on supported wall fittings. The steel flue joins the boiler collar and rises through fitted flashing in the roof cap to a supported rain hood. The aisle keeps access to the boiler face and the working generator and breaker.

Launch the packaged game with `-Dbeckenburg.review.eightPinesHeatingPlant=true` and select Eight Pines from Castle dispatch to review the fit. The regular Castle Solo picker loads signed Town Road.

[Plant room before](../captures/eight-pines-heating-plant-pass/plant-interior-before.png) · [Fitted boiler and pipes](../captures/eight-pines-heating-plant-pass/plant-interior-after.png) · [Couplings and ceiling flashing](../captures/eight-pines-heating-plant-pass/plant-couplings-and-flue.png) · [Roof before](../captures/eight-pines-heating-plant-pass/plant-roof-before.png) · [Fitted rain hood](../captures/eight-pines-heating-plant-pass/plant-roof-after.png)

## Fit and route checks

The indexed boiler retains its 1,452 original render faces, UVs and textures. Its four feet seat on the room's slab. Blender reimport confirmed the terminal, pipe bracket, flue collar, roof flashing and rain hood contacts. All 364 sampled positions of the two service doors cleared the new equipment. The placement cleared the 15 existing electrical components and retained the movement results for all 56 standing and crouched service sweeps. [Construction](construction.json) · [Blender reimport](reimport-summary.json) · [Native movement and roof probes](independent-capsule-and-roof.tsv)

The rebuilt roof cap keeps the original supports and sightlines outside the flue opening. The fitted flashing closes the opening around the duct, and the hollow bore reaches the rain hood. All 475 other collision records carry through byte for byte. The GLB is 14,919,856 bytes with 64 embedded images. The site has 33 accessible physical spaces within its 40-space brief. [Roof and flue study](sealed-flue-study.json)

## Packaged game

The Windows JAR reproduced five captures and two native review tables byte for byte. The verifier checked aisle movement in both postures, access to the generator, breaker and switch, and the roof's optical and support surfaces. All ten historical Manager Living outputs matched, and the archive preserved all 345 previous site resources and 1,115 model resources. Ordinary Castle Solo dispatched signed Town Road. The independent packaged TCP match reached absolution. [Packaged movement](heating-plant-movement.tsv) · [Packaged geometry](heating-plant-geometry.tsv) · [Archive receipt](archive-receipt.json) · [Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

The named three-peer case verified the boiler approach and return standing and crouched, including the same supported plant position on the witness. The generator, breaker, washer, linen shelf, all eight guest bathrooms and both manager sinks passed in the same run. Host and witness retained all 21 open doors. All three peers reached absolution, and both hunters earned 534 credits and 154 XP. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

## Reproduce

Run `python tools/build_eight_pines_heating_plant.py --output <packet> --archive <signed Manager Living JAR>` with NumPy available.

Compile `tools/java/EightPinesHeatingPlantReview.java` against the game JAR and run `org.beckenburg.EightPinesHeatingPlantReview <output> --packaged <packet>` with the test preferences factory.
