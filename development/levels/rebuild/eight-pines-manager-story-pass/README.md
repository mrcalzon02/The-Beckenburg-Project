# Eight Pines manager register and mug

The manager's side table now holds the original clothbound register and chipped mug. The register records stranded travellers from late 2022. Both objects can be examined, picked up and put down through the game's loose-object controls.

[Side table before](../captures/eight-pines-manager-story-pass/manager-side-table-before.png) · [Register and mug on the table](../captures/eight-pines-manager-story-pass/manager-side-table-after.png) · [Examining the register](../captures/eight-pines-manager-story-pass/manager-register-examined.png) · [Examining the mug](../captures/eight-pines-manager-story-pass/manager-shift-mug-examined.png)

The two actual tabletop triangles support loose objects. The walking and jump checks use the same player surfaces as the signed Heating Plant layout. The signed GLB, all 483 other native collision records and the door schedule remain exact. The site has 33 accessible spaces.

Launch the packaged game with `-Dbeckenburg.review.eightPinesManagerStory=true` and select Eight Pines from Castle dispatch. This opens the current [manager bathroom placement review](../eight-pines-manager-toilet-fit/README.md) with both belongings. In newer packages, use `-Dbeckenburg.review.eightPinesManagerStoryBaseline=true` to open the exact layout recorded below. The regular Castle Solo picker loads signed Town Road.

## Tabletop and interactions

An early tabletop trial using ordinary walking support changed five of 54 approaching jumps. The shipped fit classifies the two original tabletop triangles as loose-object bearings. Body collision and optical flags are preserved. The exact 54-jump comparison reproduced the Heating Plant traces, and both objects rested on the real tabletop after a standing release. [Construction](construction.json) · [Tabletop readback](tabletop-readback.json) · [Independent support and jumps](independent-support-and-jumps.tsv)

The solo loose-object prompt and pickup now use the exact visible native interaction target. This keeps the cue and selected object in agreement when the ledger and mug are close together. The signed lodge describes the two belongings locally when the hunter holds them. The multiplayer view wraps the authored text above its existing drop and turn controls. The host's object snapshots carry the held ID and pose. [Initial aim failure](aim-baseline-control.txt) · [Exact item controls](manager-story-items.tsv)

## Packaged game

The Windows JAR reproduced four captures and three runtime tables byte for byte. The reviewer passed 302 inherited movement sweeps and 63 jump and landing checks. Both postures selected the correct original mesh, prompt and F5 pickup. Release controls settled the items on the authored table and floor, and a fresh mission restored both signed placements. All seven historical Heating Plant outputs matched. Ordinary Castle Solo dispatched signed Town Road. The independent normal TCP round reached absolution, and the existing loose-object TCP tests passed. [Routes](manager-story-routes.tsv) · [Jumps](manager-story-jumps.tsv) · [Archive receipt](archive-receipt.json) · [Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

In the named three-peer case, the manager's ledger and mug each passed exact model aim from standing and crouched positions. The actor read the authored description while holding each object. The witness received the pickup and the supported return to the tabletop. The same case exercised all 21 open doors, both manager sinks and the earlier boiler and laundry routes. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

All three peers reached absolution in the named case. Each hunter received 534 credits and 154 XP.

## Reproduce

Run `python tools/build_eight_pines_manager_story.py --output <packet> --archive <signed Heating Plant JAR>`.

Compile `tools/java/EightPinesManagerStoryReview.java` against the game JAR and run `org.beckenburg.EightPinesManagerStoryReview <output> --packaged <packet>` with the test preferences factory on the classpath.
