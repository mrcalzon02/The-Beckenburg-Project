# Blackwater Dam authored finishes

Blackwater's gauge house uses muted teal enamel below pale skimcoat, with linoleum around the writing desk and control positions. The turbine hall and workshop have patched concrete, rust near equipment, and wear between the shelves, toolbox and turbine aisle. Lower valve galleries use damp concrete and more closely jointed slabs. Weathered crest concrete and dark rolled roofing draw on the blue-grey mission board and the approved dam assembly study. [Mission board](../../../../assets/runtime/mission-board/wld-09.png) · [Exterior study](../../previews/terrain-foundations/wld-09/site-native-fitout.png)

| View | Furnished source | Authored finishes |
| --- | --- | --- |
| Office floor and enamel | [Before](../captures/blackwater-site-finish-pass/office-original.png) | [After](../captures/blackwater-site-finish-pass/office-fitted.png) |
| Control room | [Before](../captures/blackwater-site-finish-pass/control-original.png) | [After](../captures/blackwater-site-finish-pass/control-fitted.png) |
| Workshop benches and aisle | [Before](../captures/blackwater-site-finish-pass/workshop-original.png) | [After](../captures/blackwater-site-finish-pass/workshop-fitted.png) |
| Turbine hall | [Before](../captures/blackwater-site-finish-pass/turbine-original.png) | [After](../captures/blackwater-site-finish-pass/turbine-fitted.png) |
| Lower valve gallery | [Before](../captures/blackwater-site-finish-pass/lower-valves-original.png) | [After](../captures/blackwater-site-finish-pass/lower-valves-fitted.png) |
| Switchgear deck | [Before](../captures/blackwater-site-finish-pass/switchgear-original.png) | [After](../captures/blackwater-site-finish-pass/switchgear-fitted.png) |
| Crest and rolled roof from the elevated review camera | [Before](../captures/blackwater-site-finish-pass/crest-and-roof-elevated-original.png) | [After](../captures/blackwater-site-finish-pass/crest-and-roof-elevated-fitted.png) |

Five floor atlases use walkable routes and nine measured equipment or furnishing footprints to position scuffs and deposits. The original `Flat route shell Wall gallery S` and `Flat route shell Wall valve N` overlap on the lower valve door's south-facing surface at Z = 32.08 m, X = 36.00–42.25 m and Y = −7.80 to −7.00 m. The first bake used a Y = −7.80 m triangle-centre cutoff and exposed a sharp triangular patch in the software view. The final bake uses the same damp concrete and UV phase on the overlapping faces below the turbine slab at Y = −6.025 m and preserves both source surfaces.

Ten authored materials cover 6,215 existing triangles. The 12,396,840-byte GLB contains 60 embedded images. The builder drops 1,621 unreachable buffer views left by earlier append passes and checks every retained source view byte for byte. The native review verifies identical world-space geometry, windings, vertex normals, signed collision, room spaces, fitted doors, water, and sockets. [Signed inputs and output](source-hashes.tsv) · [Material bindings and offline mip measurements](surface-receipt.json)

Blender reimport recovered all ten tangent normal maps as non-color inputs to normal-map shader nodes. The UV audit checks the tangent frame on every surfaced triangle, and the offline mip checks run down to 1×1. The seven matched views show the diffuse maps through the native software renderer. The runtime policy accepts ten static diffuse maps for mipmapping, with 5,811,804 additional uncompressed RGBA bytes estimated for complete chains.

The standard Windows archive selected the signed finish through the named and network paths, then resolved the previous furnished revision and default dam. The seven baseline images matched the isolated review byte for byte. The seven fitted images above come directly from the standard archive with its runtime normal lighting. [Exact package and capture hashes](standard-receipt.json)

The same archive cleared both switchbacks, three refuges, replicated EMF and the final ritual over local TCP. Three independent peers received `CLEANSED`. The investigator received 479 credits and 146 XP. [Exact named case](case.tsv)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/bake_blackwater_surfaces.py
```

Launch with `-Dbeckenburg.review.blackwaterSiteFinishes=true` before `-jar`. Run `BlackwaterSiteFinishReview <output> --packaged <source-hashes.tsv>` against the game archive to reproduce the paired views.
