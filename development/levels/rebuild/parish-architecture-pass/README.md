# St. Brigid Parish first architectural pass

Set `-Dbeckenburg.review.parishArchitecture=true` before `-jar` to open the review in ordinary Solo or LAN. The first fit gives the forty-seat nave a physically closed pointed vault with an 8.18 m crown, four transverse ribs and engaged stone bearings. The four-metre chancel opening now has a 4.56 m pointed head. The upper opening lets the window read from the nave and preserves the ground-level route.

The chancel’s north façade has a 3.20 m pointed stained-glass opening with solid leadwork, sixty-four coloured panes, and direct-founded stepped buttresses at both corners. Two seven-candle stands frame the retained altar. The design uses the scale and bay logic of a parish church. [Historic England’s record of St Felix](https://historicengland.org.uk/listing/the-list/list-entry/1479297) documents a pointed barrel vault, engaged ribs, buttresses, and chancel stained glass.

The visual GLB and HCS2 were independently reimported and compared. The signed layout changes the nave height and retains the four-metre connection, original floors, doors, stairs, sealed vaults, and altar. Native equipment sweeps now honour the body surface of clear glazing. Sight remains open through the panes and stops at the lead and masonry.

The standard Windows archive `c2fec8e31efa6451dfc03655c03d7e4fdc37e5c1b13ea364c51eba84ec04b1e9` selected the architecture revision through ordinary dispatch and completed a three-peer LAN investigation. Its measured scene passed all forty seat-support groups and altar sightlines, the preserved arrival and interior routes, 58 paired pane tests, 53 lead tests, 380 masonry samples and 70 exterior ground bearings. [Exact window receipt](chancel-standard-receipt.json) · [Nave camera](../captures/parish-architecture-pass/nave-vault-fitted.png) · [Altar and stained glass](../captures/parish-architecture-pass/north-window-interior-fitted.png) · [Exterior buttresses](../captures/parish-architecture-pass/north-window-exterior-fitted.png)

The exact GPU archive `6d445b0b0df2f236970473e7dae32997f5e5663a92e02959340616404a0f273d` completed the scripted arrival and nave camera routes on the RTX 5070 at 640 × 400. One fresh-process sample gave a 5.49 ms median and 6.99 ms p95 across 30 warmed nave frames. The College comparator retained 324 small-object rays and 88 route directions across its fitted doors and apertures. `LooseClutterTest` also passed.

The candidate establishes the nave and chancel forms. The next passes cover the side chapel’s volume, additional window bays, candle flame lighting and light through coloured glass, followed by the room’s material refinement. [Vault and retained source checks](vault-construction.json) · [Window and buttress placement](construction.json)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_vault.py
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_chancel_arch.py -- --base build/parish-architecture/vault --output build/parish-architecture/combined
```
