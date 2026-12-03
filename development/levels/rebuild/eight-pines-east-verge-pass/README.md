# Eight Pines east service verge

The cumulative east verge, south roadhead and laundry are now the ordinary Eight Pines map. The explicit `eightPinesEastVerge`, `eightPinesRoadhead`, `eightPinesLaundry` and `eightPinesBaseline` review options select their signed revisions. [Ordinary play verification](../verification/eight-pines-default-2026-12-03/README.md)

In this named checkpoint, launch the cumulative view with `-Dbeckenburg.review.eightPinesEastVerge=true` before `-jar`. It includes the south roadhead, washer and folding station. The east flag takes precedence over the roadhead flag, which takes precedence over the laundry flag. Ordinary play in the checkpoint archive loads the preceding revision when all three flags are clear.

The original service verge let hunters cross the X56 room edge, stand on unowned ground and see straight past the terrain. The fitted grading begins east of X53.5, leaving the 18–56 m service loop and the route to the plant room inside the existing facility. Exposed shale, a shallow gravel margin, earth-backed returns and a planted crest screen the outside. The projecting lip keeps a colliding jump over usable ground. The two turns were fitted to the existing margins north and south of the service loop.

| View | South-roadhead parent | East service verge |
| --- | --- | --- |
| Service loop by the rooms | [Before](../captures/eight-pines-east-verge-pass/service-loop-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/service-loop-fitted.png) |
| Northern return | [Before](../captures/eight-pines-east-verge-pass/service-north-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/service-north-fitted.png) |
| Central standing | [Before](../captures/eight-pines-east-verge-pass/service-center-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/service-center-fitted.png) |
| Central crouched | [Before](../captures/eight-pines-east-verge-pass/service-center-crouched-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/service-center-crouched-fitted.png) |
| Southern return | [Before](../captures/eight-pines-east-verge-pass/service-south-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/service-south-fitted.png) |
| Southern crouched | [Before](../captures/eight-pines-east-verge-pass/service-south-crouched-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/service-south-crouched-fitted.png) |
| Central lamp at the shale | [Before](../captures/eight-pines-east-verge-pass/center-lamp-before.png) | [Fitted](../captures/eight-pines-east-verge-pass/center-lamp-fitted.png) |

All 22 eastward standing and crouched sweeps and eight longitudinal return sweeps met real ground collision and stopped in the assigned room. The native cut intercepts all matched eye rays in these sweeps. A normal-speed game sprint jump from X54.4, Z37 previously reached X57.423 outside the room. It now lands at X54.865 inside the room. The verifier confirmed all 744 eastward jumps and 32 return jumps with normal movement callbacks and a second collision witness using raw HCS2. The previous 444 south-roadhead jumps, 24 matched southwest controls and all 4,518 posture samples through the 22 authored routes reproduced against this cumulative packet. Room, door, socket and truck contracts remained exact.

Independent Blender reimport matched 6,332 terrain triangles and 154 exact rock triangles against signed native data. Six ferns reuse the indexed refined source and seat on the sampled shelf. The grounded rocks reuse one shipped mesh with scale and orientation set per placement. Construction retains all 1,116 south-bank surfaces and 277 unchanged collision components. The signed GLB grows by 2,193,780 bytes. Its 1,536 × 768 baked slate, soil and gravel albedo has its own material. This covers the service-facing east verge and the previously reviewed south roadhead. The rest of the north and west perimeter, distant skyline and townward continuation remain open.

## Standard Windows package verification

The standard Windows archive `34359125b8b86690aef8d9856e77ae0c1da0dd588fcff1e2db55817e6932d8f5` contains all five signed east-verge resources, retains the 295 site resources from the Gallows roadhead parent archive, and reproduces all 14 comparison captures byte for byte. The packaged chooser checks confirm the ordinary, laundry, south-roadhead and east-verge revisions, including precedence when the flags are combined. The packaged movement recheck reports zero failures across the retained routes and the east and return jumps. [Archive receipt](standard-package-receipt.json) · [Chooser readback](standard-choosers.tsv) · [Native movement readback](standard-native-review.txt)

Three TCP peers loaded the named revision, walked from the van through the court and east walk to the fitted laundry door, started and stopped the washer while standing and crouched, and reached the open side of the folding table. The same archive passed the independent packaged full multiplayer round and the TCP below-world truck rescue recheck. Ordinary Castle selection and a complete Eight Pines investigation through settlement are the next acceptance gates for this checkpoint. [Named TCP route](standard-named-tcp.tsv) · [Independent full round](standard-full-round.txt) · [Truck rescue](standard-truck-rescue.txt)

- [Signed runtime hashes](source-hashes.tsv), [construction](construction.json) and [capture hashes](capture-hashes.json)
- [Independent reimport](reimport.json) and [editable Blender scene](motor-lodge-east-verge-editable.blend)
- [Eastward walks](east-walks.tsv), [return walks](east-returns.tsv), [eastward jumps](east-jumps.tsv) and [return jumps](return-jumps.tsv)

Run `python tools/build_eight_pines_east_verge.py --output <scratch>` with Python 3.11+ and NumPy. `--archive <immutable-70d7bf18-game.jar>` also tests the source against the original packaged resources. Run `blender --background --python-exit-code 2 --python tools/verify_eight_pines_east_verge_export.py -- <packet> <scratch-output>` for Blender readback. Compile `tools/java/EightPinesEastVergeReview.java` against the game archive and run `org.beckenburg.EightPinesEastVergeReview <output> --packaged <packet>` on Java 17 with the reviewer classes and archive on the classpath.
