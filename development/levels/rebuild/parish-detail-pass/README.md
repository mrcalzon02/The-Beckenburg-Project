# St. Brigid chancel, chapel and candlelight pass

Set `-Dbeckenburg.review.parishDetail=true` before `-jar` to open this review in Solo or LAN.

The chancel has a 6.70 m vault with three transverse ribs that follow its own roof orientation. The side chapel’s east wall has two pointed stained-glass bays and four grounded buttresses around the garden door. The new leadwork, glass and wall edges were checked against the measured opening and adjoining roof. Both chapel routes toward the altar and crypt remain usable.

Fourteen flames sit on the measured wax tops. Two warm light sources illuminate the chancel through the common software and OpenGL lighting path. They stay lit during a building blackout and use stable light values so stationary geometry can reuse prepared lighting. The glass panes admit sight and stop bodies and equipment.

The vault, chapel wall, and flames are built in sequence from the published first-pass packet. Each builder checks its source hashes and retains the existing scene components outside the affected assembly. The staged Blender file contains all three passes, and the signed layout carries the taller chancel volume and two candle sockets.

The exact Windows JAR `b05c8093fca99572ba698a6baea84869d31adfaecce070bd447e7456a1a01738` passed the independent LAN round and mounted named revision `cb1b979c8aac3c26e4ab6520820265a2b65c8db704d51246cae71d1b80d0fdae-d6b5a82347fdf957`. The chancel passed roof bearing, closure and altar-sightline probes. All 116 sampled chapel panes admitted sight and stopped bodies and equipment, and the east garden door, chapel and crypt stairs, altar, and older site approaches passed their measured probes. [Packaged chapel checks](chapel-package-receipt.json) · [Chancel construction](chancel-vault-construction.json) · [Chapel east construction](chapel-east-construction.json) · [Chancel from the nave](../captures/parish-detail-pass/chancel-arch-fitted.png) · [Chapel windows inside](../captures/parish-detail-pass/chapel-interior-fitted.png)

The exact shaded archive `f52b7a4f8a994c8a1e8b58e1f9574bbb5e339eafeb76cac5153447b9e7c784d0` matched the powered and blackout color and depth frames on an RTX 5070 with OpenGL 3.3. All 220 resident GPU batches were reused with zero new shadow rays on the warmed view. The initial lit frame uploaded 275,904 more vertex bytes than the same scene with the two light sockets omitted. The comparison measures upload and cache behaviour in that view. [Actual blackout view](../captures/parish-detail-pass/opengl-chancel-candles-blackout.png) · [Software blackout view](../captures/parish-detail-pass/chancel-candles-blackout.png)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_chancel_vault.py -- --base development/levels/rebuild/parish-architecture-pass --output build/parish-chancel-vault-audit/candidate
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_chapel_east.py -- --base build/parish-chancel-vault-audit/candidate --output build/parish-architecture/second-architecture
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_parish_candles.py -- --base build/parish-architecture/second-architecture --output development/levels/rebuild/parish-detail-pass
```

The side chapel ceiling, remaining parish-room furnishing, and coloured glass light projection are still open.
