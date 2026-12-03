# Eight Pines west arrival

Launch with `-Dbeckenburg.review.eightPinesWestArrival=true` before `-jar`. This named scene carries forward the northwest and northeast returns, North Ridge, east service verge, south roadhead and laundry. The preceding review revisions remain available. Ordinary play selects the signed east-verge map.

The planted west bank connects the reception pier at Z50 to the retained south roadhead. It follows the office drive, bends into the staging approach, and meets old ground alongside the van. The closed collision matches all 1,160 rendered bank faces. Blender confirmed support at 106 anchors and all eight reused fern and pine models, real mesh contact at both ends, and exact preservation of the preceding 287 native collision components and 537 render nodes. The bank leaves the surveyed 1.302 m reception opening clear. [Construction](construction.json) · [Blender readback](reimport.json) · [Editable scene](motor-lodge-west-arrival-editable.blend)

| Runtime view | Corner Returns parent | Fitted west arrival |
| --- | --- | --- |
| Reception door and west bank join | [Before](../captures/eight-pines-west-arrival-pass/west-office-joint-before.png) | [Fitted](../captures/eight-pines-west-arrival-pass/west-office-joint-fitted.png) |
| Office-drive turn | [Before](../captures/eight-pines-west-arrival-pass/west-crossover-before.png) | [Fitted](../captures/eight-pines-west-arrival-pass/west-crossover-fitted.png) |
| Flashlight at the turn | [Before](../captures/eight-pines-west-arrival-pass/west-crossover-lamp-before.png) | [Fitted](../captures/eight-pines-west-arrival-pass/west-crossover-lamp-fitted.png) |
| Truck and staging approach | [Before](../captures/eight-pines-west-arrival-pass/west-stage-and-van-before.png) | [Fitted](../captures/eight-pines-west-arrival-pass/west-stage-and-van-fitted.png) |
| South roadhead join | [Before](../captures/eight-pines-west-arrival-pass/west-south-join-before.png) | [Fitted](../captures/eight-pines-west-arrival-pass/west-south-join-fitted.png) |

The first fit pinched the turn at X18 and Z57. The revised bank leaves the original route open and gives its level recess the existing room 13 ownership through a single added space. All inherited layout and door rows retain their bytes. Standing and crouched hunters can follow the exact turn and enter and exit the reception. Van cargo, ramp and shutter checks retain their earlier results. [Rejected turn](rejected-office-turn.txt) · [Retained routes and doors](west-protected-routes.tsv)

All 38 standing and crouched westward and oblique walks found physical and visible closure, and all 228 jump trials passed with game movement and raw collision. Six host-owned spectral approaches passed. The fitted package retained 4,518 inherited route posture samples, 444 south-roadhead jump trials, and 42 north, east and corner controls. [Walks](west-walks.tsv) · [Jumps](west-jumps.tsv) · [Spectral approaches](west-spectral.tsv)

The Windows package retained all 310 earlier site resources and reproduced all ten software comparisons byte for byte. Castle's regular Solo picker loaded the signed ordinary east-verge scene and advanced live frames. The independent packaged multiplayer round passed. In the named three-peer investigation, the hunter walked the west turn in both postures, operated the plant's live generator and breaker, and verified the powered washer. All three peers reached `ABSOLVED`. Each hunter received 534 credits and 154 XP. [Archive and capture receipt](archive-receipt.json) · [Packaged movement](packaged-movement.txt) · [Ordinary Solo](ordinary-desktop.txt) · [Independent round](packaged-full-round.txt) · [Named case](packaged-named-case.tsv)

Two oblique sprint jumps at the closed reception jamb reproduce identically on the prior and fitted scenes. The normal office and van routes passed. [Inherited jamb samples](inherited-jamb-two-sprints.tsv)

The townward view still ends at the inherited south bank. From X31 and Z65.5, the first solid standing eye-ray hit at bearing 195° is 8.135 m away. The next pass needs a grounded road beyond visible physical closure while retaining the authored van and its cargo approach. [Townward baseline from the signed west scene](townward-baseline.tsv)

Run `python tools/build_eight_pines_west_arrival.py --output <packet>` with Python 3.11 and NumPy. The optional `--archive` verifies the exact retained Corner Returns Windows package. Run `blender --factory-startup --background --python-exit-code 2 --python tools/verify_eight_pines_west_arrival_export.py -- <packet> <output>` for independent reimport. Compile `tools/java/EightPinesWestArrivalReview.java` against the game JAR and run `org.beckenburg.EightPinesWestArrivalReview <output> --packaged <packet>`. For Windows software captures, use `org.beckenburg.VerificationPreferencesFactory` from the test classes.
