# Eight Pines manager toilet placement

The original toilet is centered between the basin and shower, with its cistern lid seated at the finished north tile. The first placement lined up the waste pipe and left the cistern lid 29.8 mm off the tile. The new placement moves the fixture 55.75 mm east and 29.5 mm north. The pedestal remains seated in the finished floor, the waste pipe enters the wall, and the bowl-to-partition clearance grows from 582 to 612 mm. Both side gaps now measure 215 mm.

The correction moves one GLB node and its 750 corresponding collision faces. The asset's mesh, pivot, orientation, UVs and materials are carried forward byte for byte. The other 483 collision components, all house services, both manager belongings and the 21-door schedule carry through from Manager Story. [Measurements and signed resources](construction.json)

Independent Blender reimport matched the 750 faces to within 0.004 mm. The packaged review passed 14 bathroom collision checks, 302 walk sweeps and 63 jump and landing controls. Four previously blocked aisle sweeps passed on the new fit. Both signed tabletop objects remained interactive and the historical Manager Story replay passed. [Blender readback](reimport-summary.json) · [Aisle sweeps](manager-toilet-aisle.tsv) · [Packaged review](packaged-review.txt)

The Windows archive preserves 355 earlier site resources and 1,115 model resources byte for byte. Castle Solo dispatched the previous ordinary Town Road revision. The fitted named TCP case passed both bathroom postures and the shared 21-door snapshot, then all three peers reached `ABSOLVED`. [Archive receipt](archive-receipt.json) · [Castle Solo](desktop-load.txt) · [Named TCP case](packaged-named-case.tsv)

| Runtime view | Earlier placement | Fitted placement |
| --- | --- | --- |
| Bathroom entry | [Before](../captures/eight-pines-manager-toilet-fit/manager-bath-entry-before.png) | [Fitted](../captures/eight-pines-manager-toilet-fit/manager-bath-entry-after.png) |
| Side aisle | [Before](../captures/eight-pines-manager-toilet-fit/manager-toilet-side-before.png) | [Fitted](../captures/eight-pines-manager-toilet-fit/manager-toilet-side-after.png) |

Launch the game with `-Dbeckenburg.review.eightPinesManagerStory=true` and select Eight Pines from Castle dispatch. The historical Manager Story packet is available through `-Dbeckenburg.review.eightPinesManagerStoryBaseline=true`.

## Reproduce

Run `python tools/build_eight_pines_manager_toilet_fit.py --output <packet> --archive <signed Manager Story JAR>` with NumPy available.
