# Greywater dense material research

The exact shaded baseline `50801f9ed5f9b49afa685854f0ae4c6262cc0a4754f2f1cea298fff587932329` supplies Greywater’s fitted processing scene. The experiment applied three 1024 × 1024 repeating albedos and matching normals to 2 floor, 112 wall, and 4 sloped roof triangles. Floor and wall views use supported standing positions. Roof views use an elevated review camera. The stock run uses the untouched package. Experimental classes and images reside only under `build/greywater-dense-materials/`. [Archive and payload provenance](provenance.json) · [Greywater furnishing packet](../../../levels/rebuild/greywater-processing-furnishing-pass/README.md)

## Sampling and lighting checks

All ten raw depth buffers match across stock, dense-nearest, dense-mipped diffuse, and dense-mipped normals in each renderer. The three lamp-off controls match the normal-off PNGs byte for byte in both renderers. The GPU mip toggle alters minified samples. On a fixed far east-roof patch, the average neighbor luma difference fell from 0.070865 to 0.021152 across 12,667 comparisons. The software mip toggle preserves the existing nearest sampler and produces identical images to its nearest control.

## Packaged site finish mipmaps

The standard Windows archive `4307c6e10f1ef0d21586733d3c8f0293dc20c086e093a942cd3f0021ac90753b` passed the full independent TCP round and loaded the three named finish packets. The complete shaded archive `128586100e256990dbde35f1afd0c6df3b7f29de4649267f999fee614aee604e` rendered their actual furnished interiors on the RTX 5070. The three closest matched views produced 7, 10, and 10 diffuse mip chains, with matching full depth and warm reuse. Returning to Blackthorn after the other maps reloaded its retired textures and reproduced its original finished pixels. The game uses the packaged diffuse mips. Directional normals below describe the separate Greywater experiment. [Packaged readback and upload counts](packaged-mip-views.tsv)

## Directional normal experiment

The separate directional replay uses a Tier I flashlight and neutral exposure to keep near-field software highlights below the brightness clamp. Each role contributes 4,225 registered world samples. The signed normal-only luma changes correlate negatively across opposed light angles. [Directional measurements](directional-response.csv)

| Surface | RTX 5070 | Software |
| --- | ---: | ---: |
| Concrete floor | −0.607 | −0.664 |
| Masonry wall | −0.821 | −0.658 |
| Sloped slate roof | −0.572 | −0.538 |

The experimental OpenGL shader reconstructs tangent directions from camera-space geometry and perspective UV gradients in the existing eight-float vertex stream. The UV determinant preserves mirrored orientation. Software derives the same frame per face. Both apply the mapped-minus-flat Lambert response to the flashlight while retaining native fixture color and occlusion. The GPU normal sampler uses linear data and renormalizes after the mip fetch.

## Pilot costs

The cost replay used one fresh JVM per arm and 30 warm frames at 768 × 480, PSX off, fixed room lighting, and tier III. The physical device was an RTX 5070 on Windows with OpenGL 3.3 and driver 616.64. [Measured counters and timings](measured.csv)

| Cost | Stock | Dense nearest | Mipped diffuse | Mipped diffuse and normals |
| --- | ---: | ---: | ---: | ---: |
| Physical first completed view | 270.36 ms | 292.70 ms | 326.40 ms | 420.80 ms |
| Physical warm readback median | 6.91 ms | 6.80 ms | 6.52 ms | 6.41 ms |
| Software warm median | 110.58 ms | 116.98 ms | 117.52 ms | 122.12 ms |
| GPU base texture bytes uploaded | 4,457,180 | 17,040,092 | 17,040,092 | 29,623,004 |
| Added estimated mip bytes | 0 | 0 | 4,194,300 | 8,388,600 |

The dense pack adds 12 MiB each for diffuse and normal base uploads and approximately 8 MiB of mip storage. These are counter and RGBA footprint results. Timing values are single-process observations. A balanced fresh-process replay is needed to attribute a timing change.

## Next integration

The exact baseline’s native finish path synthesizes sixteen roles from seven shared PNGs at 128 × 128, then caches by finish and tint. Approved site-specific albedos can supply distinct patterns and palettes at the existing opaque native import boundary. Keep the material identity scoped to the map and signed source. Preserve authored labels, alpha, UVs, and original source-specific material assignments. [Native finish classifier](../../../../src/main/java/org/beckenburg/LevelSurfaceFinish.java) · [Mip eligibility](../../../../src/main/java/org/beckenburg/RuntimeTextureMipPolicy.java)

A later normal-map pass can store optional linear normal image, UV set zero, scale, and sampler policy on the installed material descriptor. The tested derivative path covers planar architectural surfaces and the flashlight. Use flat lighting for degenerate UVs and verify glTF normal conventions independently of Morrow’s custom atlas. The runtime caches currently retain materials through scene changes, so measure repeated site switching and add bounded texture residency before broad adoption. A three-role mipped 512 × 512 diffuse and normal pack estimates about 8 MiB in GPU RGBA storage per site.

The local replay command is `pwsh -File build/greywater-dense-materials/run-study.ps1 -Phase both`. It uses Java 17, Python 3, and the exact copied shaded archive. Regenerating the local calibration images additionally uses Blender 5’s bundled NumPy. The tracked files preserve compact measurements and provenance for the palette checkpoint.
