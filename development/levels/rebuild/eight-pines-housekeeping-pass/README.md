# Eight Pines laundry shelf

Launch the packaged game with `-Dbeckenburg.review.eightPinesHousekeeping=true` to review the laundry placement from Castle dispatch. The regular Castle Solo picker still selects Town Road. The earlier Guest Bath Roster review is also available under its original selector.

The original linen shelf stood on its bracket tips near the folding table. Its two brackets now seat about 4 mm into the south masonry and the shelf faces the room above an open stretch of floor. The stored bottles and linen clear the wall by at least 20 mm. The original shelf scale, mesh, UVs and materials carry through the authored transform. [Construction](construction.json) · [Independent Blender reimport](reimport-summary.json)

[Before from the washer](../captures/eight-pines-housekeeping-pass/linen-shelf-from-washer-before.png) · [Fitted from the washer](../captures/eight-pines-housekeeping-pass/linen-shelf-from-washer-fitted.png) · [Fitted brackets and shelf contents](../captures/eight-pines-housekeeping-pass/linen-shelf-brackets-fitted.png)

The shelf's 512 collision faces match the relocated render mesh, including the original support flags. The other 458 collision components, all door records and the room and service declarations are preserved. Both nearby double doors cleared 364 sampled poses.

All 32 inherited service approaches retained their standing and crouched sweep results. The route from the folding table to the shelf and back now works in both postures. At the deeper overhang position the standing capsule meets the shelf and the crouched capsule passes underneath. [Independent capsule checks](independent-capsule.tsv)

## Packaged game

The packaged verifier reproduced six native renders and the movement table byte for byte. The game also reproduced all 36 historical Guest Bath Roster outputs and retains the 330 predecessor site resources and 1,115 model resources. Castle Solo dispatched the signed Town Road layout. The independent packaged TCP round reached absolution. [Runtime controls](linen-shelf-runtime.tsv) · [Archive receipt](archive-receipt.json) · [Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

In the named three-peer case, the hunter reached the shelf from the folding position and returned in both postures. The witness received both supported laundry positions. All eight private bathrooms, both closed reception jumps, the plant controls and the laundry route also passed. All three peers reached absolution. Each hunter earned 534 credits and 154 XP. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

## Reproduce the fit

Run `python tools/build_eight_pines_housekeeping.py <packet> --archive <signed Guest Bath Roster JAR>` with NumPy available. The generator verifies the signed roster and source shelf before applying the mount transform.

Compile `tools/java/EightPinesHousekeepingReview.java` against the game JAR and run `org.beckenburg.EightPinesHousekeepingReview <output> --packaged <packet>` with `org.beckenburg.VerificationPreferencesFactory` on the classpath to reproduce the packaged movement and capture checks.
