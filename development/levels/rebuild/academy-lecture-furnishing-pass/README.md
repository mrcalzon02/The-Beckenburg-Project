# St. Alban Academy lecture furnishings

The measured schedule assigns the 12 × 13 m lecture room to owner 2. This packet fits its sixteen authored student places on the measured slab with four rows of four existing `level_student_desk` and `chair_mp_5` models at original scale. The original lectern remains at the teaching front near Z=32 m. The central, outer and transverse aisles leave room for the east-cloister opening and the investigation spawn at X=51 m, Z=38.5 m. The minimum measured fixture-to-route-centre clearance is 0.400 m. [Measured placements and routes](placements.json)

The final GLB was reimported. For every chair, the backrest is 0.2548 m farther in +Z than the seat, and its facing vector points in −Z toward its own desk and the original lectern. At Y=0.62 m, each desk clears at least 0.5675 m from the +Z edge facing its chair and only 0.0575 m from the opposite edge. Three rays across each side use the actual exported underframe. The source models retain their pivots, geometry and UVs. [Per-station directions and probe results](placements.json)

## Runtime review

The fitted resources were mounted over the Windows archive `91826573d481fa330da4a76e45eb9dee6236180ff67dad4bfc470bc6fd9d761e` with the same measured Academy selector. Baseline revision `4328711fd648d85c0a741dd53ec2a9670786d1dac390117ad9aad4334dc82049-548e66a79656afaa` contained the lectern alone. Fitted revision `b5241258a2e18ddc918826c56fd86ee31d687a6a1ee1e40cb6a941ab0b3fdbc5-b95c89cd5fbd44a9` contained all 32 active furniture meshes at matching render and collision coordinates. All 32 centres reject a standing player body. Both postures passed the west approach, central aisle, cross aisle and sixteen individual seat approaches in both directions. [Lecture runtime proof](lecture-runtime-review.tsv)

The packet retains the original 694 collision records, all room and door schedules, and all 15 spawns. HCS2 adds 32 open contact meshes for the furniture, omitting 256 collapsed source triangles under its existing area threshold. Every remaining furniture triangle was matched against the reimported GLB. The full Academy regression also passed legacy and saved selection, all four fitted doors, van and archive/study routes, named Solo dispatch, and a three-peer LAN case through the archive and study. [Packet hashes](source-hashes.tsv) · [Regression results](academy-native-regression.tsv) · [Runtime proof source](../../../../tools/java/AcademyLectureFurnishingReview.java)

## Standard package verification

The standard Windows archive `build/beckenburg-game.jar` with SHA-256 `7dff0f73cbfb169732cd37a0826f1079be2baa6ea7b9f9cf55701422e8367437` passed the lecture review through its actual dispatch and packaged resources. `-Dbeckenburg.review.academyNative=true` opened the measured baseline with zero student stations. In a separate fresh JVM, `-Dbeckenburg.review.academyLectureFurnishings=true` alone opened the fitted revision with all sixteen stations and all 32 contact points. All 19 routes passed both directions and postures. The two fitted geometry payloads, three common schedule payloads, and fitted manifest matched their source bytes. The existing baseline GLB and HCS2 matched their earlier hashes. All three captures below reproduced byte for byte. [Resource hashes](source-hashes.tsv)

The standard archive also reproduced both saved test receipts byte for byte. Default and saved legacy selection, named Solo dispatch, all four fitted doors, and the three-peer LAN archive and study case passed. [Lecture runtime proof](lecture-runtime-review.tsv) · [Academy regression](academy-native-regression.tsv)

## Runtime captures

| View | Capture |
| --- | --- |
| Matched rear aisle before fitting | [Baseline runtime](../captures/academy-lecture-furnishing-review/academy-lecture-rear-stock.png) |
| Matched rear aisle after fitting | [Fitted runtime](../captures/academy-lecture-furnishing-review/academy-lecture-rear-fitted.png) |
| Inside the west threshold, showing the transverse aisle | [Fitted threshold](../captures/academy-lecture-furnishing-review/academy-lecture-threshold-fitted.png) |

The captures use the software world renderer at standing eye height, 768×480, PSX off, with a tier III flashlight and the world clock fixed at 2.5. Rebuild the scene files with Blender 5.0 from the repository root. [Furnishing build source](../../../../tools/build_academy_lecture_furnishings.py)

```powershell
blender --background --factory-startup --python-exit-code 1 --python tools/build_academy_lecture_furnishings.py
```
