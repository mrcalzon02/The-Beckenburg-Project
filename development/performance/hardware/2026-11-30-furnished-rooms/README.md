# Furnished room package cost on RTX 5070

Four sites were profiled in OpenGL on an NVIDIA RTX 5070 with driver 616.64 at 640 × 400. The runner used the same van and interior camera routes for both versions of each site. Two paired runs alternated order. Each fresh process warmed 15 frames and timed 60 frames at each viewpoint, for 1,920 timed frames total. The timing starts at map construction and includes the first draw. The sustained timings describe scripted views of gameplay scenes. The Windows LAN and desktop checks separately exercised movement, evidence and match progression.

| Site | Map load plus first draw, before → fitted | Interior median, before → fitted | Interior p95, before → fitted |
| --- | ---: | ---: | ---: |
| Hollowmere Farm | 953.78 → 1,183.40 ms | 5.90 → 5.95 ms | 6.96 → 6.54 ms |
| Blackthorn Manor | 1,203.48 → 1,313.49 ms | 5.94 → 5.96 ms | 6.57 → 7.01 ms |
| St. Brigid Parish | 969.54 → 1,001.00 ms | 5.95 → 5.96 ms | 6.50 → 6.95 ms |
| St. Alban Academy | 1,321.72 → 1,379.88 ms | 6.32 → 5.98 ms | 6.95 → 6.93 ms |

All four fitted interiors had a warmed median at or below 5.98 ms in this sample. Hollowmere Farm showed the largest startup increase, about 230 ms across the two paired measurements. The map constructor accounted for about 153 ms of the increase. The set is small enough that larger launch samples and a load-phase breakdown are needed for an acceptance decision. [Startup rows](startup.csv) · [Timed frame rows](frames.csv)

The prior GPU package was built from the first furnishing checkpoint `92f9a06f33e9c783a90585bd1846079683e991ba`, SHA-256 `589436ee4353bc2f80eb7afd16ff04b382caf1b9f3a71f8058e577fa7e3145ef`. It selected measured Farm, Blackthorn servants, Parish vestry and Academy lecture. The fitted package belongs to `7b3d55c9f52efc6e9a057b6515d9d7f77b455585`, SHA-256 `3a2732f50cd65b9c4eaf7d232059a42b78f7b863c043cd6f56fd81b45b1b49c4`. It selected the corresponding cumulative room fits. [Runtime verification](../../../levels/rebuild/verification/furnishing-runtime-second-pass/README.md)

## Farmhouse load breakdown and shared PNG validation

Six alternating fresh CPU-process pairs used prior and fitted sources from the same standard Windows JAR `2cb9929e3ba9c659323479288da4ef069bcf8306cebfe60165411fd69eb9ebec`. Added fittings increased both geometry streams from 13,982 to 20,474 triangles. Median visual decode rose from 448.58 to 578.44 ms. Reading and indexing the collision stream rose from 51.12 to 62.56 ms. This isolated measurement omits doors, world-map construction and drawing. [Load phases](farm-load-phases.csv)

The fitted GLB uses 17 images for 66 materials. Some finishes reference the same PNG up to 13 times. The reader now validates each referenced image once inside the document and applies the same per-material decoded-pixel limit. Eight alternating fresh pairs used the fitted geometry from the same JAR, first with its original parser and then with only the candidate reader class. Median visual decode fell from 585.71 to 520.52 ms, an 11.1% reduction. Both paths decoded 20,474 faces. [Parser timings](farm-png-validation.csv) · [Phase probe](../../../../tools/java/FarmhouseLoadPhaseReview.java)

Three alternating RTX 5070 pairs compared identical fitted Farmhouse geometry on the original GPU archive and the integrated archive `c5bdbf20330ecc3015adea62acee192910022822c7836591cb87589936f1ab39`. Median map construction fell from 713.21 to 661.22 ms. Median construction plus first draw fell from 1,145.74 to 1,126.62 ms. Frame draw variability reduced the observed gain across the whole launch. Software captures of all four fitted and measured Farm viewpoints matched byte for byte. The integrated GPU archive also completed 30 timed frames per viewpoint on the new Morrow, Blackthorn, Parish and Marsh variants. [Farm package startup rows](farm-parser-package-startup.csv)
