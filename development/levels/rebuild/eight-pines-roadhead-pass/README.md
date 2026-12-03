# Eight Pines south roadhead

Launch this signed intermediate revision with `-Dbeckenburg.review.eightPinesRoadhead=true` before `-jar`. It carries forward the fitted washer and folding station. The roadhead flag takes precedence over the laundry flag. Ordinary play loads the cumulative [east service verge](../eight-pines-east-verge-pass/README.md).

At the south end of the van apron, the original ground let a hunter travel 8.9 m from X29, Z70.8 to an unowned exterior edge. The new terrain joins the original mesh at Z72. The gravel shoulder bends toward the low end of a cut into the bank, with exposed shale below the uneven grass crest. The upper cut projects slightly toward the road so the jumping capsule stops over a full footprint of walkable soil. The canonical dock at X26, Z68 and the cargo approach remain in place.

| Native software view | Laundry parent | South roadhead |
| --- | --- | --- |
| Left of the van, standing | [Before](../captures/eight-pines-roadhead-pass/left-arrival-before.png) | [Fitted](../captures/eight-pines-roadhead-pass/left-arrival-fitted.png) |
| Right of the van, standing | [Before](../captures/eight-pines-roadhead-pass/right-arrival-before.png) | [Fitted](../captures/eight-pines-roadhead-pass/right-arrival-fitted.png) |
| Right of the van, crouched | [Before](../captures/eight-pines-roadhead-pass/right-arrival-crouched-before.png) | [Fitted](../captures/eight-pines-roadhead-pass/right-arrival-crouched-fitted.png) |

- Standing and crouched sweeps at X29 stop in room 13 after 2.3 m and 2.4 m. The signed terrain contacts the capsule and intercepts all 20 formerly clear southward optical probes.
- The standing-speed jump from X29, Z72.15 lands. Maximum travel is Z73.111 on the fitted terrain versus Z74.165 into unowned space on the laundry parent. The review also passed 444 trajectories across 37 supported launch stations, three bearings, two speeds and two collision witnesses. Every fitted trajectory landed in room 13 with its center north of Z74.
- Independent Blender reimport matched all 4,797 terrain triangles against the signed HCS2. The source retains 3,681 exact terrain records on the arrival side and 277 unchanged collision components. The terrain grows by 620 triangles net and adds one 1,536 × 640 baked albedo.

The east service verge and other perimeter sections still need field surveys. A future roadhead pass can investigate a landscape-supported continuation toward town with roadside planting and a visible road closure. The current approach ends at the shaped bank. This packet keeps the existing site-wide movement fallback in place for unaudited edges.

- [Signed runtime hashes](source-hashes.tsv)
- [Construction and retained geometry](construction.json)
- [Editable Blender scene](motor-lodge-south-bank-editable.blend) and [reimport result](reimport.json)
- [Walking sweeps](movement.tsv), [optical probes](optical.tsv) and [jump trajectories](jumps.tsv)

Run `python tools/build_eight_pines_roadhead.py --output <scratch>` with Python 3.11+ and NumPy. The builder checks the signed laundry inputs. Its optional `--archive` reads the immutable parent archive listed in the script. For Blender readback, run `blender --background --python-exit-code 2 --python tools/verify_eight_pines_roadhead_export.py -- <scratch> <review-output>`. Compile `tools/java/EightPinesRoadheadJumpReview.java` against the standard game archive. Run `org.beckenburg.EightPinesRoadheadJumpReview <report.tsv> --packaged <signed-packet>` with the compiled reviewer and game archive on the classpath.
