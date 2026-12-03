# Mourning Marsh east house and fishing shack

The east stilt house now has a bed and bedside drawer, a dining table and two chairs, provisions storage, and supported tableware. The fishing shack has a sorting bench, net-drying frame, tool shelf and dry crate. The original east-house refuge and both rooms’ switches and light fittings are retained. [Placements and source assets](placements.json)

Ten floor assemblies bear on the existing +1.20 m plank decks. Four footprint corners check each floor placement and confirm the tableware’s support on the dining table. The exported chair seat and backrest positions show both chairs facing their table. The drawer pull faces +Z, the provision label faces −Z, and the shack’s sorting surface, woven net and shelf edge face +Z, −Z and −X respectively into their work space. Actual first mesh hits identify these five features. [Support and orientation measurements](placements.json)

## Runtime review

The Windows archive with SHA-256 `2cb9929e3ba9c659323479288da4ef069bcf8306cebfe60165411fd69eb9ebec` loaded the shipped Marsh through ordinary dispatch. The fitted runs mounted the room packet as isolated resources over that archive. The original 426 collision components were retained byte for byte, and all 12 added meshes matched their physical contact triangles. The room and door schedules retain the authored records. Only the runtime schedule’s `SOURCE` row changes to bind the furnished GLB and HCS2. [Payload hashes](source-hashes.tsv) · [Baseline review](baseline-runtime-review.tsv) · [Fitted review](fitted-runtime-review.tsv)

The fitted runtime passed all 14 room routes in both directions and postures. These include L08 and L12 from the service boardwalk, access to both dining seats, five working fronts, the crate, and both switch stances. The nearest route centre stays at least 0.548 m from a furniture edge. Both fitted double door assemblies pass their swing, open and closed state, and peer-state checks. The east-house refuge remains reachable to its rear and still allows exit in both postures. [Runtime inputs and measured routes](runtime-probes.tsv)

The retained native map review passed all seven fitted door assemblies, 56 route replays, the raised causeway and three deck guards. Each of the three walk-in refuges still has 69 usable protected samples and passes standing, crouched and zero-cover checks. [Retained map review](retained-marsh-review.tsv)

Three local TCP peers completed the continuous case on the fitted revision. They crossed the levee, used all three original refuges, replicated warehouse evidence and reached the chapel rite. All three received `ABSOLVED`, and the host awarded 479 credits and 146 XP. [Live case receipt](retained-marsh-case.tsv)

## Standard package verification

The standard Windows archive `build/beckenburg-game.jar` with SHA-256 `90c791c8a2d7f3a73676c75d5de30c58572c2fbe17b448a1037a72d759568f93` passed both dispatches from its bundled resources. The option `-Dbeckenburg.review.mourningMarshRoomFurnishings=true` selected the fitted revision and its 11 assemblies. A separate JVM with the option off selected the original revision. All eight packaged payloads matched their source files, including the fitted GLB, HCS2 and schedules under `sites/wld-11/rooms/`. The focused room reviews and retained native review reproduced all three receipts and all five room captures byte for byte. The live case above ran on the isolated resource overlay. [Fitted receipt](fitted-runtime-review.tsv) · [Retained map receipt](retained-marsh-review.tsv) · [Payload hashes](source-hashes.tsv)

## Runtime captures

| View | Baseline | Fitted |
| --- | --- | --- |
| East stilt house | [Before](../captures/mourning-marsh-room-furnishing-review/east-stilt-house-baseline.png) | [House furnishings](../captures/mourning-marsh-room-furnishing-review/east-stilt-house-fitted.png) |
| Fishing shack | [Before](../captures/mourning-marsh-room-furnishing-review/fishing-shack-baseline.png) | [Shack furnishings](../captures/mourning-marsh-room-furnishing-review/fishing-shack-fitted.png) |
| Sorting surface | | [Work side of the bench](../captures/mourning-marsh-room-furnishing-review/fishing-shack-sorting-fitted.png) |

The software captures use 768×480, the PSX preset off, standing eye height and a tier III flashlight. Rebuild from the repository root with Blender 5.0. The Java review takes the probe table, output directory, fitted-state boolean and optional bundled GLB resource path. [Build script](../../../../tools/build_mourning_marsh_room_furnishings.py) · [Runtime check](../../../../tools/java/MourningMarshRoomFurnishingReview.java)

```powershell
blender --background --factory-startup --python-exit-code 1 --python tools/build_mourning_marsh_room_furnishings.py
```
