# Drowned Fisherman's Wharf fish house fitting

The ordinary Wharf picker selects the fitted fish house. `-Dbeckenburg.review.wharfSorterFit=true` also selects the fitting. Use `-Dbeckenburg.review.wharfNative=true` before `-jar` to review the original signed revision.

The existing sorting bench had its 1.075 m backsplash on the aisle side. The original crouched interaction ray struck the backsplash before reaching the Crossing Sheet. The fitting turns the bench 180 degrees, moves it 170 mm west, and leaves 85 mm behind the backsplash. Four measured apron contacts brace the new 840 mm reading ledge. The original sheet keeps its identity and can be read from the working aisle at standing and crouched eye height. [Construction and contacts](construction.json)

The indexed fish crate bodies bear on the existing slab. The two faded labels distinguish the empty returns box from the crate with the indexed hemp line. The line coils bear on the 143 mm crate bottom. The crates are fixed scenery. [Blender source](wharf-sorter-fit.blend) · [Bake tool](../../../../tools/build_wharf_sorter_fit.py)

The exact isolated archive verified all 19 paths and eight doors in the native case, plus both authoritative Crossing Sheet interactions with four real TCP peers. It preserved 912 unchanged native components and the five original resource files. The fitted selector carries 1,012 additional active triangles and a 310,356 byte raw GLB increase. [Archive receipt](isolated-package-review.json) · [Physical checks](gameplay.tsv) · [TCP reading](four-peer-reading.txt)

| Gameplay view | Previous case | Fitted case |
| --- | --- | --- |
| Fish house arrival | [Before](../captures/wharf-sorter-fit-pass/fish-house-arrival-before.png) | [Fitted](../captures/wharf-sorter-fit-pass/fish-house-arrival-fitted.png) |
| Sorter working face | [Before](../captures/wharf-sorter-fit-pass/sorter-working-face-before.png) | [Fitted](../captures/wharf-sorter-fit-pass/sorter-working-face-fitted.png) |
| Crossing Sheet at crouched eye height | [Before](../captures/wharf-sorter-fit-pass/crossing-sheet-crouched-before.png) | [Fitted](../captures/wharf-sorter-fit-pass/crossing-sheet-crouched-fitted.png) |
| Returns and line crates | [Before](../captures/wharf-sorter-fit-pass/catch-crates-before.png) | [Fitted](../captures/wharf-sorter-fit-pass/catch-crates-fitted.png) |

The bake reads the exact preceding Wharf source and writes to an isolated build directory by default. The runtime verifier reads the baseline from the supplied archive and verifies the fitted packet from the archive when passed `--packaged`. [Archive verifier](../../../../tools/java/WharfSorterFitReview.java) · [Live reading verifier](../../../../tools/java/WharfSorterLive.java)

The combined Windows archive reproduced all eight frames and both authoritative reading positions. [Combined archive and TCP replay](../verification/wharf-gallows-2026-11-30/README.md)

The ordinary Windows package passed the Castle picker and the working-bay reads without review flags. [Standard dispatch evidence](../verification/wharf-gallows-default-2026-11-30/README.md)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_wharf_sorter_fit.py
```
