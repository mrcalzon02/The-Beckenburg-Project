# Blackthorn Manor authored finishes

The Manor now carries its own palette. Formal rooms pair oxblood damask with walnut panelling. Plaster and aged oak give the bedrooms and service rooms a quieter finish. Outside, warm ashlar contrasts with blue-black slate. The kitchen keeps its earlier checker-tile bake. [Original concept board](../../../../assets/concept-art/v001/04-environments/mansion-environment-original.png)

Six room bakes use the furnished plan. The breakfast and ballroom floors have alternating oak staves, with chair and sofa scuffs around the measured fittings. The guest, staff and archive rooms use softer worn boards. Circulation affects polish, while small deposits sit near walls and settled objects. Each room has its own albedo. The two equally sized staff rooms share the plank relief. [Bake and support evidence](material-proof.json)

Launch with `-Dbeckenburg.review.mansionSiteFinishes=true` before `-jar`. The GLB installs 13 opaque surface materials across the furnished model, with 11 distinct tangent-normal images. The original binary geometry, visual triangle positions, collision, doors and rooms were verified. Six actual in-game software comparisons kept exact depth. [Breakfast before](../captures/blackthorn-site-finish-pass/breakfast-shared.png) · [Breakfast after](../captures/blackthorn-site-finish-pass/breakfast-blackthorn.png) · [Ballroom](../captures/blackthorn-site-finish-pass/ballroom-blackthorn.png) · [Guest bedroom](../captures/blackthorn-site-finish-pass/guest-blackthorn.png) · [Elevated slate view](../captures/blackthorn-site-finish-pass/roof-blackthorn.png) · [Frame checks](material-views.tsv)

The OpenGL path builds diffuse mip chains for the registered opaque site finishes and retires them when the replacement scene has no use for them. The signed GLB also carries tangent normals for authoring and the next shared lighting pass. [Normal lighting prototype and budget](../../../performance/hardware/2026-11-30-dense-site-materials/README.md)

The exact Windows archive `4307c6e10f1ef0d21586733d3c8f0293dc20c086e093a942cd3f0021ac90753b` selected revision `3de2349f590c2641ab721accedd5ce434b7c1db168c9f9b32c4f218618a28e20-4713b1dffc221e55`. All twelve software capture files reproduced byte for byte. The physical OpenGL breakfast pair changed 244,068 color pixels at 640 × 400 and matched every depth pixel. [OpenGL breakfast finish](../captures/blackthorn-site-finish-pass/opengl-blackthorn-fitted.png)

Ordinary Solo and all three LAN peers selected the textured revision. The hunter reached the breakfast aisle, shared ballroom EMF, placed the ward, and completed Banishment for 479 credits and 146 XP. [Packaged case receipt](case.tsv)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_blackthorn_site_finishes.py -- --output build/blackthorn-site-finishes/candidate
```
