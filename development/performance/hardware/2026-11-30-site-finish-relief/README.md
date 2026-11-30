# Packaged site finish normal lighting

The shared renderer reads bounded linear normal maps from signed opaque native site finish materials. It reconstructs the tangent frame from the authored UVs and physical surface and applies the directional change to the player's flashlight. OpenGL builds a trilinear mip chain on first lit use. It holds reused textures through warm frames and retires absent site materials on scene changes. The software fallback uses the registered full-resolution normal samples.

The six reviewed sites were Blackthorn Manor, Hollowmere Farm, St. Alban Academy, Greywater Cannery, Blackwater Dam and St. Brigid Parish. The test used traversable eye positions, a Tier III flashlight, identical scene revisions and 640 × 400 render targets. One JVM per control used the same shaded archive `713be53bc784d136775f89127a561634e1092a8a98bb7b0b10d01acd0cd92167`. The flat arm set `-Dbeckenburg.siteFinishNormals.disabled=true`. The hardware was an NVIDIA RTX 5070 with OpenGL 3.3.0 and driver 616.64.

Each flashlight-on comparison changed both brighter and darker pixels. Both renderers matched every lamp-off color pixel and matched raw depth in all flashlight states. The physical first lit frame built 6–13 normal chains and uploaded 2.62–13.80 MB of normal base levels, depending on the visible materials. Warm views built zero additional chains and uploaded zero new textures. A Blackthorn revisit after five other sites rebuilt the retired chains and reproduced the original frame. [OpenGL comparison](opengl-relief.tsv) · [Software comparison](software-relief.tsv) · [First-view MIP and revisit test](mip-views.tsv)

Across 30 warm frames per site and arm, the fixed view median OpenGL worker time changed by −0.01 to +0.20 ms. The measured p95 moved in both directions. Software frame medians added 4.73–7.74 ms. The OpenGL number is worker wall time with framebuffer readback. These are fixed gameplay views and leave moving-camera, installed performance and long-tail acceptance open.

| View | Flat | Directional relief |
| --- | --- | --- |
| Greywater processing lane | [Flat](../../../levels/rebuild/captures/site-finish-relief/greywater-gpu-flat.png) | [Relief](../../../levels/rebuild/captures/site-finish-relief/greywater-gpu-mapped.png) |
| Blackwater gauge-house office | [Flat](../../../levels/rebuild/captures/site-finish-relief/blackwater-gpu-flat.png) | [Relief](../../../levels/rebuild/captures/site-finish-relief/blackwater-gpu-mapped.png) |
| Parish office | [Flat](../../../levels/rebuild/captures/site-finish-relief/parish-gpu-flat.png) | [Relief](../../../levels/rebuild/captures/site-finish-relief/parish-gpu-mapped.png) |

The harness is [SiteFinishGpuReview](../../../../tools/java/SiteFinishGpuReview.java). Compile it against the shaded archive and run it as `org.beckenburg.SiteFinishGpuReview <output> gpu` or `<output> software`. Compare the two arms with `--relief <flat> <mapped>`. A single output argument runs the first-view and scene retirement check.
