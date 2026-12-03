# Greywater furnishing performance

The exact shaded archive `f52b7a4f8a994c8a1e8b58e1f9574bbb5e339eafeb76cac5153447b9e7c784d0` supplied both Greywater variants. The fitted scene adds five processing and cold-store assets. The two variants retain their own collision and level revisions, recorded with the packaged payload hashes. [Provenance](provenance.json) · [Furnishing packet](../../greywater-processing-furnishing-pass/README.md)

## Reproduce the replay

Run from the repository root with the shaded JAR, Java 17, and Python 3 on a physical OpenGL host. Use `-Java` or `-Jar` for alternate locations.

```powershell
pwsh -File tools/profile_greywater_furnishings.ps1 -Comparison AA -Waiter high-resolution -Pairs 4
pwsh -File tools/profile_greywater_furnishings.ps1 -Comparison AB -Waiter high-resolution -Pairs 4
```

The launcher alternates the order of the two arms and starts a fresh JVM with isolated preferences for each run. A/A uses stock Greywater in both arms. A/B compares stock with `beckenburg.review.greywaterProcessingFurnishings`. The 522-frame plan holds the doors, standing camera, light tick, flashlight, 768 × 480 resolution, and PSX settings constant. It records the first processing frame, first discovery and priming traverses, 240 warm motion frames, and 20 stationary frames in each room. Process-local and GPU scene caches start cold. The host's file cache and driver state follow ordinary use. The launcher keeps raw samples, counters, and logs in `build/greywater-furnishing-profile/`. [Launcher](../../../../../tools/profile_greywater_furnishings.ps1) · [Java replay](../../../../../tools/java/GreywaterFurnishingProfile.java) · [Summary](../../../../../tools/summarize_greywater_furnishings.py)

## Results

The RTX 5070, OpenGL 3.3, driver 616.64 completed six A/B pairs with the ordinary waiter and four A/B pairs with the high-resolution waiter. Four additional high-resolution A/A pairs ran through the promoted tools. The ordinary waiter put most warm acknowledgements near 15.3 ms on this Windows host. The high-resolution waiter polls the completed frame ID and yields periodically. Results are grouped by waiter so their scheduling effects stay visible. [Paired metrics](paired-metrics.csv)

| First processing frame | Stock | Fitted | Paired change |
| --- | ---: | ---: | ---: |
| Submitted triangles | 43,769 | 44,803 | +1,034 |
| Vertex upload | 4,201,824 B | 4,301,088 B | +99,264 B |
| Shadow rays | 12,466 | 12,711 | +245 |

These work counts repeated across both A/B runs. The warm motion median adds 870 submitted triangles. Every pair in both rooms had zero new vertex uploads and shadow rays after priming.

| High-resolution readback latency | A/B paired median and range | A/A paired median and range |
| --- | ---: | ---: |
| First processing frame | +9.089 ms [−29.203, +62.548] | −34.970 ms [−111.391, +40.186] |
| Warm motion p50 | +0.022 ms [−0.029, +0.119] | −0.281 ms [−0.475, +0.023] |
| Warm motion p95 | +0.103 ms [+0.001, +0.406] | −0.256 ms [−0.825, +0.023] |
| Stationary processing p95 | +0.441 ms [+0.340, +0.681] | −0.379 ms [−1.118, −0.185] |

The first-view counters establish the cost of the added furnishings. The measured warm timing increases were smaller than the absolute variation observed when replaying the same package. For a later optimization, repeat the A/A control, compare whole fresh-process pairs phase by phase, and look for a repeatable reduction larger than the observed drift. Confirm the responsible work counter and compare the existing RGB, depth, and collision checks when the optimization is intended to preserve the scene. The timing samples measure CPU work and physical OpenGL issue and readback wall time.
