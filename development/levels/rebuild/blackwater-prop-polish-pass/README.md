# Blackwater workshop and valve fittings

The lower valve manifold has three forged handwheels, bolted bonnets and a pressure gauge. Two rear feed necks join the header to the existing north concrete wall. The feet and anchor shoes remain at the surveyed gallery floor. The fittings end at the visible wall interface.

The workshop has a steel and ash rack with three open levels and the retained shipping crate. The middle board holds bored spare couplings and a gasket tin. A shallow tray holds a hand file and feeler gauge case. The chest uses dark oak, steel straps and an aisle-facing pull. The paint chips expose dull cast metal, with brighter wear concentrated around handles and working edges.

| Native software view | Prior finish | Fitted |
| --- | --- | --- |
| Workshop approach | [Before](../captures/blackwater-prop-polish-pass/workshop-source.png) | [After](../captures/blackwater-prop-polish-pass/workshop-fitted.png) |
| Rack and supported stock | [Before](../captures/blackwater-prop-polish-pass/rack-side-source.png) | [After](../captures/blackwater-prop-polish-pass/rack-side-fitted.png) |
| Service chest front | [Before](../captures/blackwater-prop-polish-pass/chest-latch-source.png) | [After](../captures/blackwater-prop-polish-pass/chest-latch-fitted.png) |
| Lower gallery approach | [Before](../captures/blackwater-prop-polish-pass/valve-deck-source.png) | [After](../captures/blackwater-prop-polish-pass/valve-deck-fitted.png) |
| Valve controls | [Before](../captures/blackwater-prop-polish-pass/valve-controls-source.png) | [After](../captures/blackwater-prop-polish-pass/valve-controls-fitted.png) |
| Wall flange at crouch height | [Before](../captures/blackwater-prop-polish-pass/valve-oblique-source.png) | [After](../captures/blackwater-prop-polish-pass/valve-oblique-fitted.png) |

The source wall is at Z = 32.08 m. The two flange back faces seat at Z = 32.079 m, centred at X = 38.66 and 40.67 m and Y = −9.39 m. Native rays hit the new flange faces at Z = 32.144 m and the original wall beside them. The shelf checks cover three exact bearing surfaces and a reach ray from the aisle to the supported hand file. The prior and fitted scenes both pass 1,008 standing and crouched samples along the workshop, valve, and doorway approaches.

The 13,286,388-byte model embeds 62 images and changes only the three indexed model groups. The 825 other native collision records remain byte-identical. Room, portal, door, power and water schedules retain their source digests. Blender reimport verified all 6,188 new UV-mapped triangles against their collision records and recovered the packed non-color tangent normal. A separate build reproduced the runtime payloads and construction receipt exactly. [Inputs and outputs](source-hashes.tsv) · [Construction evidence](construction.json) · [Editable fittings](industrial-fittings-editable.blend)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_blackwater_prop_polish.py
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/verify_blackwater_prop_polish.py -- development/levels/rebuild/blackwater-prop-polish-pass
```

The standard Windows archive loaded the named polish and resolved its network revision, the earlier palette and the default map. All six bundled assets and shared schedules matched their signed digests. The clearance and support controls passed, and all 12 captures reproduced byte for byte from the integrated archive. [Standard archive receipt](standard-receipt.json) · [Capture hashes](native-review.json)

Three TCP peers played the fitted valve gallery and workshop revision through `CLEANSED`, including both stair approaches, all three refuges, witnessed EMF and lower-gallery settlement for 479 credits and 146 XP. [Exact fitted case](case.tsv)

The review switch is `-Dbeckenburg.review.blackwaterPropPolish=true`. Run `BlackwaterPropPolishReview <output> --packaged <source-hashes.tsv>` against the game archive to repeat the checks.
