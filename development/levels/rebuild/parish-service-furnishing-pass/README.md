# St. Brigid side chapel and service rooms

Set `-Dbeckenburg.review.parishServiceFurnishings=true` before `-jar` for the cumulative Parish review in Solo or LAN.

The side chapel has a pointed limestone vault with a 5.93 m visible crown and a 6.05 m signed room height. Two ribs run between measured corbels and align with the existing exterior buttresses. The web fits below the retained roof with at least 0.103 m of clearance across 297 measured locations. Both large stained-glass windows and the garden doorway remain readable from the aisle. The roof, gables and eaves passed closure probes, and the three tested doors and approach routes remain clear. [Vault construction](chapel-vault-construction.json) · [Chapel from the south](../captures/parish-service-furnishing-pass/chapel-north-fitted.png)

The parish office has a desk with a reachable knee opening, an operator chair facing the desk, and a cabinet with aisle-facing pulls. The consultation chairs face one another across a shared side table. The basin can be approached from its bowl side, and the vestment wardrobe opens toward its aisle. The builders verify all eight supported positions and read the actual working sides back from the exported visual. The runtime exercise checks twelve existing links and seven work approaches, both standing and crouched, in both directions. [Furnishing construction and measured fronts](construction.json) · [Room and route receipt](service-room-checks.tsv) · [Office](../captures/parish-service-furnishing-pass/office-fitted.png) · [Consultation seating](../captures/parish-service-furnishing-pass/consultation-fitted.png)

The fourteen chancel flames and their two sources still light the chancel during both powered and blackout conditions. The chapel glazing passes sight and stops equipment. Coloured light projection and surface wear remain open. Floor, wall and clutter work should use the measured furnishing positions and access lanes after the room layouts are accepted.

The exact standard Windows archive `3e6f1e03d0aba951c2d4240607a5694f4dc5419d0e032d744c5399ff05fea0e0` selected network revision `07f62232bbd51eb3c03bedcc07aa4dab7b8e19b01826e4987555276c8c2e09ea-81927a3e92957bca`. The named archive retained all 116 sampled chapel panes, twelve altar sightlines, four buttresses, twelve chapel route groups, three door sweeps, and two blackout candle sources. It passed the ordinary independent three-peer LAN round as well. [Chapel and candle checks](chapel-runtime-checks.txt)

The shaded archive `d4063b4227b807872b6a6206db9f844c6328ee147326545647c5cbf390c69b94` mounted the same named revision on an RTX 5070 with OpenGL 3.3. The scripted interior view measured 5.87 ms at the median and 8.48 ms at the 95th percentile over 30 warmed frames at 640 × 400.

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_chapel_vault.py -- --output build/parish-chapel-vault-audit/reproduction
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_service_furnishings.py -- --base build/parish-chapel-vault-audit/reproduction --output build/parish-service-furnishing-audit/reproduction
```
