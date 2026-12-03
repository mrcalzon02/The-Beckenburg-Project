# Eight Pines private bathrooms in Rooms 2 and 6

Use `-Dbeckenburg.review.eightPinesGuestBath=true` to select the signed guest-room fit in the Windows JAR. The regular Castle Solo picker selects Town Road.

## Room fit and toilet placement

The mirrored bathrooms join the existing south and arcade walls. Each has a full-height privacy partition, an operable out-swing door, a tiled floor, a basin, a toilet, a walk-in shower and a lamp on the guest room's existing circuit. The original toilet is turned 180° so the bowl faces the aisle. The pedestal seats on the tile, with the cistern and existing waste connection toward the south wall. Its 750 original faces, UVs and material are preserved. [Room 2 fixture close-up](../captures/eight-pines-guest-bath-pass/room2-bath-fixture-fit.png) · [Room 6 from the bedroom](../captures/eight-pines-guest-bath-pass/room6-bath-from-bedroom.png)

| Room | Signed Town Road | Guest Bath fit |
| --- | --- | --- |
| Room 2 entrance | [Before](../captures/eight-pines-guest-bath-pass/room-2-at-the-door-before.png) | [Fitted](../captures/eight-pines-guest-bath-pass/room-2-at-the-door-fitted.png) |
| Room 6 entrance | [Before](../captures/eight-pines-guest-bath-pass/room-6-at-the-door-before.png) | [Fitted](../captures/eight-pines-guest-bath-pass/room-6-at-the-door-fitted.png) |

The thin tile finish and recessed shower pans have corresponding supported floor facets. Independent Blender reimport matched all 26 new collision components and measured clear swings at 91 positions per door for the two guest entrances and both bath doors. All twelve arcade sightline checks hit solid geometry before reaching a fixture. [Construction and source identity](construction.json) · [Independent reimport](reimport-summary.json) · [Rejected fits](rejected-fits.txt)

## Movement and working fixtures

Both postures reached the basin, toilet and shower, then returned to the bedroom. The bath leaves blocked the closed approaches and allowed the open routes. Each bath light followed its existing parent circuit. The signed beds and cupboards and all 88 inherited open and closed guest and service route sweeps passed. [Swept routes](guest-room-sweeps.tsv) · [Doors, privacy and fixture controls](guest-room-controls.tsv)

The packaged and isolated runs reproduced all nine renders and both verification tables byte for byte. Ordinary Castle Solo loaded the signed Town Road and advanced live frames, and the independent packaged TCP round passed through settlement. [Archive receipt](archive-receipt.json) · [Ordinary Castle Solo](desktop-load.txt) · [Independent full round](packaged-full-round.txt)

In the named three-peer case, the host resolved both bathrooms' real doors, the witness saw the hunter inside each child space, and the hunter returned to the court crouched. The inherited reception jumps, working plant and laundry route, and full investigation also passed. All peers reached absolution. Each hunter received 534 credits and 154 XP. [Named multiplayer case](packaged-named-case.tsv) · [Selector and revision checks](packaged-selectors.txt)

The editable generator is `tools/build_eight_pines_guest_bath.py`. Run it with `--output <packet> --archive <signed reception-fix JAR>` under Python with NumPy. It consumes the signed Town Road packet, preserves its geometry and uses the original indexed toilet source.

Compile `tools/java/EightPinesGuestBathReview.java` against the packaged game JAR and run `org.beckenburg.EightPinesGuestBathReview <output> --packaged <packet>` with the test preferences factory to reproduce the route and capture checks.
