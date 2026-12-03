# Eight Pines bathrooms across all eight guest rooms

Launch the packaged game with `-Dbeckenburg.review.eightPinesGuestBathRoster=true` to review these bathrooms in Eight Pines from Castle dispatch. The regular Castle Solo picker still selects the signed Town Road map.

All eight guest rooms have a private, full-height bathroom with an operable door, basin, walk-in shower, original toilet and a lamp on the room circuit. The six new bathrooms use the verified fit from the same wing. Each stock toilet faces the aisle, with its pedestal seated on the tile and its cistern and waste connection against the south wall. Each keeps its 750 original faces, UVs and material.

| Room | Signed Town Road | Guest Bath Roster |
| --- | --- | --- |
| Room 1 entrance | [Before](../captures/eight-pines-guest-bath-roster-pass/room-1-at-the-door-before.png) | [Fitted](../captures/eight-pines-guest-bath-roster-pass/room-1-at-the-door-fitted.png) |
| Room 8 entrance | [Before](../captures/eight-pines-guest-bath-roster-pass/room-8-at-the-door-before.png) | [Fitted](../captures/eight-pines-guest-bath-roster-pass/room-8-at-the-door-fitted.png) |

[Room 1 toilet placement](../captures/eight-pines-guest-bath-roster-pass/room1-bath-fixture-fit.png) · [Room 1 bathroom from the bedroom](../captures/eight-pines-guest-bath-roster-pass/room1-bath-from-bedroom.png) · [Room 8 bathroom from the bedroom](../captures/eight-pines-guest-bath-roster-pass/room8-bath-from-bedroom.png)

## Geometry and movement

The signed packet adds 78 mesh instances and 78 corresponding collision components, totaling 20,232 new collision faces. It preserves all 381 predecessor collision records and the original GLB binary payload. At 15,995,792 bytes and 63 embedded images the GLB fits the native loader limits. The map has 32 accessible physical spaces within the 40-space brief. [Construction](construction.json) · [Independent Blender reimport](reimport-summary.json)

The new guest and bathroom leaves cleared 1,092 independently measured positions. All 36 new arcade sightlines hit solid geometry before reaching fixtures. The standing and crouched routes reached each fixture and returned to the bedroom. All eight bath lamps followed their signed guest circuits. The 88 inherited open and closed guest and service sweeps passed on the ordinary and roster layouts. [Swept routes](guest-room-sweeps.tsv) · [Doors, fixture placement and light controls](guest-room-controls.tsv)

## Packaged acceptance

The Windows JAR contains all five signed roster resources and preserves all 325 prior site resources and 1,115 model resources byte for byte. The isolated and packaged runs produced identical results across 36 roster outputs. The 11 historical Rooms 2 and 6 outputs also matched on the new JAR. Ordinary Castle Solo dispatched and played Town Road. The independent packaged multiplayer round reached absolution. [Archive receipt](archive-receipt.json) · [Ordinary Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

In the named three-peer case, the host crossed both real leaves in all eight guest rooms. The witness saw the hunter inside each signed bathroom under its guest room owner. The hunter crouch-walked back to the court from each bathroom. Both closed reception jumps, the washer, the plant controls and the reception investigation also passed. All three peers reached absolution. Both hunters earned 534 credits and 154 XP. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

The roster remains a named review. Manager accommodation, housekeeping, encounters and clean-machine acceptance remain part of the site program.

## Reproduce the review

Run `python tools/build_eight_pines_guest_bath_roster.py <packet> --archive <signed Rooms 2/6 JAR>` with NumPy available. Compile `tools/java/EightPinesGuestBathReview.java` against the game JAR and run `org.beckenburg.EightPinesGuestBathReview <output> --all-baths <packet>` with the test preferences factory for the packaged route and capture checks.
