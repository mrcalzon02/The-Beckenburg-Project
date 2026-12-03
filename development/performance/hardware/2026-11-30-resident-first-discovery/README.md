# Resident first-discovery vertex preparation

Resident chunks now write prepared lighting directly into their final vertex buffers on the initial build and on occluder-triggered rebuilds. The previous build path constructed a sampled RGB value and a renderer vertex per receiver before packing them. The new path uses the same prepared writer that already updates resident lighting. It retains the position and UV casts, RGB arithmetic, material and vertex ordering, shadow queries, and existing resource revisions. [Renderer entry point](../../../../src/main/java/org/beckenburg/SceneRenderer.java)

In a separate first-view Java Flight Recorder run on the exact baseline, 36 of 69 main-thread render samples included resident chunk preparation and 26 included `prepareVertex`. The allocation samples included the temporary renderer vertices and RGB records within that call path. Timing and exact byte counts below come from separate runs without JFR.

## Physical results

Both arms used shaded baseline `d4063b4227b807872b6a6206db9f844c6328ee147326545647c5cbf390c69b94` from `7a37102d2`. The second arm put only the candidate `SceneRenderer` classes ahead of that JAR. The promoted source matches the measured candidate. Fitted Greywater revision `7f8594b002dd1c4c820f42047ca218ad792c1b238f169a307a41fef03b2dc90d-1105c6f4e0edc1c9` ran in four fresh-JVM pairs on Windows 11, Java 17.0.12, and an RTX 5070 with OpenGL 3.3 driver 616.64. The pair order alternated. Each arm used 768 × 480, PSX off, a fixed tier-III flashlight, and the same settled doors and standing camera. The latency measurement starts at render submission from the caller and ends at acknowledgment of the exact completed OpenGL frame. [Matched frames and counters](matched-frames.csv)

| First processing view | Baseline median | Packed median | Paired median change | Paired range |
| --- | ---: | ---: | ---: | ---: |
| Main-thread allocation | 194.84 MB | 176.86 MB | −17.29 MB | −25.61 to −15.64 MB |
| Caller time | 345.37 ms | 333.61 ms | −14.36 ms | −21.22 to +2.17 ms |
| Completed readback | 425.03 ms | 397.62 ms | −28.25 ms | −43.64 to +9.43 ms |

Every pair allocated fewer bytes on first view. The closed-threshold rebuild also saved 2.98 MB by paired median. The already reused cold-store discovery step allocated the same 225,168 bytes in both arms. Timing ranges crossed zero, so the established gain is lower allocation during preparation. Across 24 paired views the raw ARGB and depth bits, shadow and normal ray counts, submitted triangles, vertex uploads, and reused VBO bytes matched. The Greywater door changed depth when shut and recovered the open depth on reopening.

## Shared path checks

The promoted replay reproduced the Greywater result and compared the packaged Parish chancel candles in powered and blackout states plus the chapel stained windows. The nine paired OpenGL readbacks matched in raw ARGB and depth. All three Parish PNGs matched byte for byte, with the fourteen visible flames and installed colored panes inspected. [Replay digests](replay-parity.csv)

The focused regressions passed for exact direct and sampled lighting bits, prepared fixture controls, shell geometry, scenery retention, and resident VBO payload changes. The shared batch recorder at a 4 GiB heap passed across Castle and all map types, including flicker, blackout, doors, and immutable published vertex arrays.

The complete shaded archive `50801f9ed5f9b49afa685854f0ae4c6262cc0a4754f2f1cea298fff587932329` matched the earlier complete `d4063b4227b807872b6a6206db9f844c6328ee147326545647c5cbf390c69b94` archive in all six Greywater and three Parish hardware views. ARGB, depth, rays and vertex upload/reuse counters matched exactly. Three separately sampled named interiors from the new archive also rendered on that GPU at 640 × 400 over 30 warmed frames.

| Sampled interior | Median | 95th percentile |
| --- | ---: | ---: |
| Blackthorn | 5.87 ms | 8.91 ms |
| Hollowmere | 5.43 ms | 6.49 ms |
| St. Alban | 6.38 ms | 6.99 ms |

## Reproduce

Compile the focused replay and the preferences factory against the shaded JAR on Java 17. Use a fresh output, home, temp directory, and JVM for each arm. The candidate can use its own packaged JAR or a directory with the compiled `SceneRenderer` classes before the stock JAR on the classpath. Run `parish` in place of `greywater` for the candle and stained-glass captures. [Replay source](../../../../tools/java/ResidentFirstDiscoveryReview.java)

```powershell
& $javac --release 17 -cp $jar -d $proofClasses src/test/java/org/beckenburg/VerificationPreferencesFactory.java tools/java/ResidentFirstDiscoveryReview.java
& $java -Xms256m -Xmx1g '-Djava.awt.headless=true' '-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory' "-Duser.home=$runHome" "-Djava.io.tmpdir=$runTemp" -cp $armClasspath org.beckenburg.ResidentFirstDiscoveryReview $output greywater
& $java -cp $armClasspath org.beckenburg.ResidentFirstDiscoveryReview --compare $baselineCsv $candidateCsv
```
