# Hollowmere Farm children’s room and service furnishings

Launch with `-Dbeckenburg.review.farmhouseServiceFurnishings=true` before `-jar` to open this named Solo and LAN revision. This revision extends the fitted parlour and family dining layout.

- The upstairs children’s room has two usable single beds, with both pillows at the measured headboards. A shared drawer, toy basket, and clothing trunk face supported floor approaches. [Children’s room](../captures/farmhouse-service-furnishing-pass/children-fitted.png)
- The prep table and utensils occupy the east side of the room. The passage between the garden door, kitchen, and pantry stays clear. [Prep station](../captures/farmhouse-service-furnishing-pass/prep-fitted.png)
- The pantry’s stocked shelf faces the receiving aisle, with a bulk produce crate beside it. [Pantry](../captures/farmhouse-service-furnishing-pass/pantry-fitted.png)
- The washer hatch faces the service aisle and has a nearby hamper. Both brackets of the laundry shelf meet the existing wall. [Laundry](../captures/farmhouse-service-furnishing-pass/laundry-fitted.png)

The signed exports add 15 native mesh components for 14 supported placements. All 490 retained collision records and the original room, door, and electrical schedules are byte-identical. The verifier swept entrances and work aisles in both directions, standing and crouching. Openings retain body-centre spans of 1.125 m for the bedroom, 0.875 m for each exterior service door, 0.900 m between the kitchen and prep station, and 0.800 m at the pantry. The aisle between beds measures 1.325 m and the washer approach measures 2.000 m. [Placement, facing, and support measurements](placements.json)

The prep room’s east wall has a visible line in the original and fitted views. Seventeen target probes confirmed that the existing join blocks sight and a 50 mm diameter equipment sweep. [Original prep wall](../captures/farmhouse-service-furnishing-pass/prep-original.png)

The standard Windows archive `0b55395b07fbac2af56ba2cd1bf01259ed2f28bb2879a230a1648609a63c2e9a` loaded the signed furnishing revision through named dispatch and resolved the same revision for networking. It also resolved the earlier domestic revision and the legacy default. All eight archived player views reproduced the isolated views byte for byte. [Exact package receipt](standard-room-receipt.json) · [Clearance measurements](clear-widths.tsv)

An isolated copy of the existing Farm case verifier selected the service furnishing revision after its legacy control. All fourteen fitted leaves and fifteen spawns passed, ordinary Solo started, and a three-peer LAN investigation reached Absolution after 1,050 host ticks. The host settled 479 credits and 146 XP. [Exact LAN case receipt](standard-case.tsv)

Rebuild the candidate with `blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_farmhouse_service_furnishings.py`. The Java verifier in `tools/java/FarmhouseServiceFurnishingReview.java` reopens the signed named revision and reproduces the matched room views and clearance measurements.
