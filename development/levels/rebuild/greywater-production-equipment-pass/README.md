# Greywater production equipment

The processing room uses the existing west-facing conveyor and seamer positions. The conveyor runs through guarded rollers to a catch plate, with open floor space for hand transfer. The seamer keeps an exposed forming head and lift nest, a guarded drive, a foot treadle and a bolted operator control. Open feed tins, sealed tins and an adjustment wrench sit on the measured trays and worktop. The scene represents a static cannery station.

The final pass replaces the conveyor’s small round bearing caps and the seamer’s louvres with material detail on their supporting faces. The two maker's plates, bearing web and both louvred panels share a padded 768 × 192 atlas. The smaller tin rims and fixtures use fewer sides. The actual 23 rollers, working tools, mounting frame and bench silhouettes remain. [Locked line](../captures/greywater-production-equipment-pass/line-west-locked.png) · [First pilot](../captures/greywater-production-equipment-pass/line-west-pilot.png) · [Final line](../captures/greywater-production-equipment-pass/line-west-fitted.png) · [Final transfer](../captures/greywater-production-equipment-pass/transfer-fitted.png)

## Signed source and physical review

- Parent archive SHA-256 `f2ead544b6e6804e29e6798e216a086aea2574298996e978d24f13ae6b289f50` loaded the locked site finish revision `c9f4a4791c949337541960c6d2fc67af48a747cd7afe587a6a95b29b2776319f-1105c6f4e0edc1c9`. The signed site finish supplies the original scene. [Site finish manifest](../greywater-site-finish-pass/source-hashes.tsv)
- The production GLB is `b93b1b150058b52a32d23b318e7e9a25d40dbd2b4f44b6389be86ba1b1b1ed6d` and HCS2 is `05345fa5049f7447e460428f9b0ee5623e042bd4adc4996713526b2286527d1e`. The signed overlay loaded revision `4d42d17f9a9c90df2b2ecb553e5a6e0f291712d388c8517924c8f5f05254676c-1105c6f4e0edc1c9`. [Payload manifest](source-hashes.tsv)
- Both exported machines retain their indexed source IDs and original pivots. The original GLB buffer and unchanged resources are retained. The collision packet replaces the two machine components and retains the other 522 components byte for byte. Room, portal, switch, door schedule and route inputs are preserved. [Geometry and placement receipt](proof.json)
- Reimport verified ten floor contacts and thirteen supported tool or supply pieces. West-facing front hits are 1.018 m and 1.363 m from the known operating positions. The native review passed the 18 routes in both directions and postures, all 16 doors per source, five working faces, both switches, the cold refuge and ritual validity.
- Five matched floor-level software views use the same 880 × 552 cameras, open doors, tier III light and active site normal detail. The maker’s plates face the operator. The rear export view shows the supported controls and floor anchors, and the neutral closeup reveals the remaining small rim facets. [Locked seamer](../captures/greywater-production-equipment-pass/seamer-face-locked.png) · [Pilot seamer](../captures/greywater-production-equipment-pass/seamer-face-pilot.png) · [Final seamer](../captures/greywater-production-equipment-pass/seamer-face-fitted.png) · [Studio head](../captures/greywater-production-equipment-pass/working-head-studio.png) · [Studio drive side](../captures/greywater-production-equipment-pass/drive-side-studio.png) · [Neutral geometry](../captures/greywater-production-equipment-pass/structure-clay-studio.png) · [Paired RGB checks](gameplay-captures.tsv)

## Geometry and material budgets

| Scope | Locked site finish | First pilot | Production pass |
| --- | ---: | ---: | ---: |
| Conveyor and seamer triangles | 440 | 10,512 | 4,320 |
| GLB bytes | 11,676,324 | 12,507,212 | 12,202,932 |
| Embedded images in the site | 57 | 64 | 63 |
| Base RGBA-equivalent bytes for the equipment textures | — | 1,925,120 | 1,900,544 |

The production pass removes 6,192 pilot faces, 304,280 GLB bytes and one image slot. The RGBA figures describe decoded base pixels. [Independent export readback](independent-glb.json)

## Matched software timing

Nine fresh Java 17 processes replayed the locked site finish and both equipment exports on the same archive. Each variant occupied each position in the order once. The camera moved during the 880 × 552 software draws, with 24 timed frames per process after six warm-up draws.

| Paired median change in milliseconds | Production versus first pilot | Production versus locked site finish |
| --- | ---: | ---: |
| Map construction | −64.50 | +70.85 |
| First draw | −7.84 | +33.02 |
| Moving-draw median | −4.22 | +4.43 |
| Moving-draw 90th percentile | −6.02 | +10.26 |

The moving-draw median and 90th percentile improved over the first pilot in every pair. First-draw and map-construction changes against that pilot varied by run. The production export still carries a moving-view cost against the simpler locked scene. The results are specific to this camera and software replay. [Fresh-process timing rows](timing.tsv) · [Timing driver](../../../../tools/java/GreywaterProductionEquipmentTiming.java)

## Rebuild and verify

Use Python with NumPy and Pillow for texture authoring, and Blender 5 for placement, export and collider readback. The image tool uses the Arial fonts from the normal Windows font directory. Its `--fonts` option can point to the same font files on another machine. [Packed editable Blender source](greywater-equipment-editable.blend)

~~~powershell
& $python tools/bake_greywater_production_equipment_textures.py --output build/greywater-production-equipment/textures
& $blender -b --python-exit-code 2 --python tools/build_greywater_production_equipment.py -- --output build/greywater-production-equipment
& $python tools/verify_greywater_production_equipment.py --packet build/greywater-production-equipment/candidate
~~~

The checked-in tools rebuilt all five signed runtime inputs byte for byte. The Java camera verifier also reproduced the five final encoded PNGs on the signed overlay.

The Windows archive completed an independent full TCP round and the named cannery case through ABSOLVED for all three peers. All five packaged software views reproduced the overlay’s raw depth. The fitted images above are from the bundled renderer. Four physical GPU runs sampled the same host-accepted path. [Archive and view hashes](standard-package-review.json) · [Cannery case](case.tsv) · [Full TCP round](packaged-full-round.txt) · [RTX traversal](../../../performance/hardware/2026-11-30-greywater-equipment-traversal/README.md)

The runtime property is `beckenburg.review.greywaterProductionEquipment` with the stem `greywater-review` at `org/beckenburg/sites/wld-13/production-equipment/`. The Java camera verifier accepts `locked` for the original site finish, `overlay` for a scratch override at the old site finish path and `packaged` for the named runtime. [Camera verifier](../../../../tools/java/GreywaterProductionEquipmentReview.java)
