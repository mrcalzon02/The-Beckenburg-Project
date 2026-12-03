# Hollowmere Farm parlour and dining fit

Use `-Dbeckenburg.review.farmhouseDomesticFurnishings=true` before `-jar` to open the fit in Solo or LAN. The measured architecture review remains available through `beckenburg.review.farmhouseNative`.

The parlour has a sofa and two armchairs arranged around a coffee table. The east-wall sideboard's three drawer pulls face west into the room. The six dining chairs face their own table edges, with the kitchen and parlour passage kept open along x=16.

The authoring tool verified each floor contact, the actual seat backrest and front, and the visible drawer pulls after reimport. All 478 source collision components were retained byte for byte. Twelve new components match the exported furnishing meshes. The runtime check swept the four original room connections and eight furniture approaches in both directions, standing and crouched. [Placement and source hashes](placements.json) · [Parlour fitted view](../captures/farmhouse-domestic-furnishing-pass/farm-parlour-fitted.png) · [Dining fitted view](../captures/farmhouse-domestic-furnishing-pass/farm-dining-fitted.png)

The standard Windows JAR `2cb9929e3ba9c659323479288da4ef069bcf8306cebfe60165411fd69eb9ebec` selected fitted revision `ecbd7910374c0f5840165d538c232eadee81aafe5b9dd7289bbd2957a1867a6c-e973d4541f7658fb` by the named property and reproduced all four measured and fitted views byte for byte. Ordinary network selection rebuilt the fitted revision. The legacy selector and the earlier measured scene both passed.
