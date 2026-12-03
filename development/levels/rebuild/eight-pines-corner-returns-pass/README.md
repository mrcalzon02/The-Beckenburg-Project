# Eight Pines north corner returns

Launch with `-Dbeckenburg.review.eightPinesCornerReturns=true` before `-jar`. The review carries forward the North Ridge, east service verge, south roadhead and laundry. The earlier North Ridge and ordinary east-verge revisions remain available.

The northwest bank meets the existing guest-wing end wall. The northeast bank turns into the east service cut and leaves access through the paved service return at X50 and Z18–22. Both are closed, soil-backed meshes with real collision and sight surfaces. The corners reuse the North Ridge stone and turf atlas. Independent Blender readback matched all 660 new faces, measured ground contact at 62 anchors, and confirmed exact preservation of the inherited 285 native collision components and 535 render nodes. The northwest join meets the existing wall from grade to Y1.963 m and leaves the guest room clear. [Construction](construction.json) · [Blender readback](reimport.json) · [Editable scene](motor-lodge-corner-returns-editable.blend)

| Runtime view | North Ridge parent | Fitted return |
| --- | --- | --- |
| Northwest guest-wing join | [Before](../captures/eight-pines-corner-returns-pass/northwest-join-before.png) | [Fitted](../captures/eight-pines-corner-returns-pass/northwest-join-fitted.png) |
| Northwest lamp close-up | [Before](../captures/eight-pines-corner-returns-pass/northwest-join-lamp-before.png) | [Fitted](../captures/eight-pines-corner-returns-pass/northwest-join-lamp-fitted.png) |
| Northeast service-bank join | [Before](../captures/eight-pines-corner-returns-pass/northeast-join-before.png) | [Fitted](../captures/eight-pines-corner-returns-pass/northeast-join-fitted.png) |
| Northeast lamp close-up | [Before](../captures/eight-pines-corner-returns-pass/northeast-join-lamp-before.png) | [Fitted](../captures/eight-pines-corner-returns-pass/northeast-join-lamp-fitted.png) |

The westward and diagonal corner controls now land inside room 12. Twenty-eight standing and crouched sweeps met physical ground or the wall, and 104 corner jump trials grounded with the same result from game movement and raw collision. Four host-owned spectral approaches and 4,518 inherited route posture samples passed. The verifier also retained 12 jumps from the standing start at X51.6 and Z19. [Corner walks](corner-walks.tsv) · [Corner jumps](corner-jumps.tsv) · [Spectral approaches](corner-spectral.tsv)

An intermediate northeast fit narrowed the approach and blocked that standing start. The final fit recovered the original width and all 884 inherited North Ridge jump trials. The east service return still passes the prior approach controls, including the X54.35 and X54.45 starts near Z21.05. [Rejected launch readback](rejected-standing-launch.txt) · [Retained corridor widths](corner-service-width.tsv) · [North Ridge continuity](north-ridge-continuity.txt)

The Windows package retained every one of the 305 earlier site resources and reproduced all eight comparisons byte for byte. Castle's regular Solo picker opened the ordinary east-verge map and advanced live frames. The independent packaged multiplayer round passed. In a separate named Corner Returns investigation, all three TCP peers received `ABSOLVED` after 1,050 host ticks, and both hunters received 534 credits and 154 XP. [Archive and capture receipt](archive-receipt.json) · [Packaged movement](packaged-movement.txt) · [Ordinary Solo readback](ordinary-desktop.txt) · [Independent round](packaged-full-round.txt) · [Named investigation](packaged-named-case.tsv)

The west arrival by the office drive and truck and the road view toward town are the next exterior passes. The corner review covers the two north joins.

Run `python tools/build_eight_pines_corner_returns.py --output <packet>` on Python 3.11 with NumPy. The optional `--archive` checks the exact retained North Ridge Windows package. Use `blender --background --python-exit-code 2 --python tools/verify_eight_pines_corner_returns_export.py -- <packet> <output>` for Blender readback. Compile `tools/java/EightPinesCornerReturnsReview.java` against the game JAR and run `org.beckenburg.EightPinesCornerReturnsReview <output> --packaged <packet>`. Use `org.beckenburg.VerificationPreferencesFactory` from the test classes for isolated software captures on Windows.
