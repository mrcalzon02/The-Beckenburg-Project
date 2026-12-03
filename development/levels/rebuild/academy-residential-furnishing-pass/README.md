# St. Alban Academy residential and study furnishings

Set `-Dbeckenburg.review.academyResidentialFurnishings=true` before `-jar` to open the cumulative review in Solo or LAN.

The measured dining packet provides the parent floor, door and room geometry. This pass furnishes six accessible spaces with furniture and fittings drawn from the repository asset library. [Placements and source hashes](placements.json)

| Space | Fittings |
| --- | --- |
| Visitor washroom | Front-facing toilet and pedestal basin. |
| Student WC | Two toilets, a continuous inset privacy panel in the source divider frame, and a two-tap trough. |
| Changing approach | Two three-door locker banks with pulls facing the room. |
| Student showers | Two widened, curtained enclosures with reachable mixer handles and flush enamel trays. |
| Upper study | Four desk and chair stations and two reference bookcases. Chairs face their writing surfaces and the central ritual space stays accessible. |
| Dormitory 3 | Two double bunk assemblies with four measured mattress surfaces and ladders facing the central aisle. |

The independently reimported export passed 18 working-face checks. The horizontal distance from each measured use stance to the feature is 0.442–1.252 m. The nearest furniture edge is 417 mm from its checked route centre after rounding. Both shower trays carry foot support at the existing slab, and the new WC divider blocks sight across the bays at seated and standing eye heights. These fitted objects are static scenery with physical contact. [Measured stances and paths](runtime-probes.tsv)

## Packaged runtime

The exact Windows Java 17 JAR `0b55395b07fbac2af56ba2cd1bf01259ed2f28bb2879a230a1648609a63c2e9a` mounted both the Dining parent and Residential review from their bundled resources. The Residential revision is `0eddf6c61f5317cf2107800f21df65252f0cc938bfa85fbdc8815b9c293993d6-9e37fcd07395b2d4`. The fitted map passed 28 approach routes in both directions and postures, both shower entries and returns, and the existing Study door sweep and open and closed checks. All sixteen matched PNGs reproduced byte for byte from the separate classpath review. [Exact archive receipt](standard-review.json) · [Residential runtime proof](residential-runtime-review.tsv)

Ordinary Solo mounted the same named Residential revision. Three real TCP peers received that revision, crossed the existing fitted doors from the van to the lower archive and upstairs study, and shared live EMF evidence from both locations. The review also checked all four fitted doors, all fifteen spawns and the existing default and saved Academy dispatch. [Solo and TCP receipt](solo-lan-review.tsv)

The export keeps all 737 inherited collision records and adds 22 fitted components. Independent reads count 39,698 native triangles in Dining and 52,014 in Residential. The signed geometry, collision and three schedules reproduced on a second Blender export. The earlier dining test also passed its 23 routes and eight work stances against the residential fit. [Export data](placements.json) · [Archive receipt](standard-review.json)

## Matched player-height views

| View | Dining parent | Residential fit |
| --- | --- | --- |
| Visitor washroom | [Before](../captures/academy-residential-furnishing-pass/academy-visitor-wc-before.png) | [Fitted](../captures/academy-residential-furnishing-pass/academy-visitor-wc-fitted.png) |
| Student WC and divider | [Before](../captures/academy-residential-furnishing-pass/academy-student-wc-before.png) | [Fitted](../captures/academy-residential-furnishing-pass/academy-student-wc-fitted.png) |
| Changing approach and locker banks | [Before](../captures/academy-residential-furnishing-pass/academy-student-change-before.png) | [Fitted](../captures/academy-residential-furnishing-pass/academy-student-change-fitted.png) |
| Student shower bays | [Before](../captures/academy-residential-furnishing-pass/academy-student-shower-before.png) | [Fitted](../captures/academy-residential-furnishing-pass/academy-student-shower-fitted.png) |
| Upper study | [Before](../captures/academy-residential-furnishing-pass/academy-study-before.png) | [Fitted](../captures/academy-residential-furnishing-pass/academy-study-fitted.png) |
| Dormitory 3 | [Before](../captures/academy-residential-furnishing-pass/academy-dormitory-before.png) | [Fitted](../captures/academy-residential-furnishing-pass/academy-dormitory-fitted.png) |

The software captures use standing eye height, a tier III flashlight, 880×580, and the same clock and camera position for each pair. [Builder](../../../../tools/build_academy_residential_furnishings.py) · [Runtime check](../../../../tools/java/AcademyResidentialFurnishingReview.java)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_academy_residential_furnishings.py
```
