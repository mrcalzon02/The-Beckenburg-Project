# Blackwater office and workshop fittings

Set `-Dbeckenburg.review.blackwaterFurnishings=true` before `-jar` to review the fitted office and workshop in Solo or LAN.

The office has a writing desk with usable knee clearance, a correctly facing chair, and a supported ledger. The workshop has three open shelf bays, a spare-stock crate, and an aisle-facing toolbox. Six indexed pieces use the measured floor and work surfaces. The builders verify the chair back, desk opening, toolbox latch, and cabinet reach against real geometry. All 822 prior native collision records are retained. The signed room, door, electrical, and water schedules are shared with the packaged Blackwater baseline. [Placement and source evidence](construction.json) · [Office](../captures/blackwater-functional-furnishing-pass/office-fitted.png) · [Workshop](../captures/blackwater-functional-furnishing-pass/workshop-fitted.png)

The dam's two ritual crossings still have at least 2.50 m of body-centre clearance. The nearby doorways retain their 1.025 m, 1.025 m and 1.100 m widths. The renovated office has 1.35–1.775 m working bands around the chair. The workshop has 1.75 m at the stocked shelves and 1.60 m at the toolbox. The archive check also exercises the nearby door sweeps, standing and crouched approaches, and all three refuges. [Measured clearance bands](clear-widths.tsv) · [Archive room checks](room-checks.tsv)

The exact standard Windows archive `3e6f1e03d0aba951c2d4240607a5694f4dc5419d0e032d744c5399ff05fea0e0` selected network revision `f0a2ddcc55f085ec6b48be6a747027a87e66c8682be91e1248b3a16982137714-7181a6037fb6edf6`. The verification exercised the archive's signed collision and restored the existing revision when the review selector was unset.

Three independent peers completed the named Blackwater contract. They crossed the west and east switchbacks, verified all three refuge pockets, shared workshop EMF, warded the real anchor, and reached the lower valve gallery at −10 m before completing the cleansing rite. All three saw the result, with 479 credits and 146 XP. [Three-peer contract receipt](case.tsv)

The shaded archive `d4063b4227b807872b6a6206db9f844c6328ee147326545647c5cbf390c69b94` mounted the same named revision on an RTX 5070 with OpenGL 3.3. The scripted interior view measured 9.85 ms at the median and 11.52 ms at the 95th percentile over 30 warmed frames at 640 × 400.

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_blackwater_functional_furnishings.py
```
