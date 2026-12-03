# Beckenburg map roster performance review

## Map picker

Three paired Windows JDK 17 trials timed the Solo and LAN choice models, their Swing combo boxes, and their preferred sizes together on the event dispatch thread. Each trial used a fresh JVM, the same game archive and an empty authoring home. Both versions listed all 28 investigations. Median setup fell from **9,034 ms to 115 ms** when the picker switched to catalog metadata. Deployment still validates the selected map using the game runtime. The full roster render check also covered the custom slot before and after selecting a saved project. [Raw timings](catalog-picker.csv)

## Packaged RTX 5070 baseline

The all-playable runner discovered the roster from the packaged game and measured each site in a fresh JVM. It completed **29 of 29** sites using the NVIDIA RTX 5070, driver 616.64, OpenGL 3.3, Classic rendering at 320 × 200, one warmup and three timed frames at each viewpoint. Castle has four viewpoints and each investigation has two. The 180 warmed frames are a baseline for follow-up profiling.

| Measurement | Minimum | Median | Maximum |
| --- | ---: | ---: | ---: |
| Map constructor | 120 ms | 1,167 ms | 2,195 ms |
| First completed draw | 571 ms | 908 ms | 8,777 ms |

Castle, Blackpine, School and Farmhouse had the longest first draws at 8,777 ms, 4,887 ms, 2,790 ms and 2,435 ms respectively. Castle's courtyard also had a 314 ms warmed frame. Use longer installed solo and LAN passes to evaluate sustained movement and frame-time tails. [Startup rows](startup.csv) · [Warm frame rows](frames.csv)

The local GPU package used checkout base `cad0f82176d732062fd0095c98c8c9e0b3eb458d` plus the profiling and map-picker work under review. It preceded the final kitchen switch placement. Package SHA-256 `0bd90c7d74a3abc3719bff8d10539e0e466c8924e8867cd6754cdc06af57db98`.

```powershell
pwsh -File tools/profile_world_performance.ps1 -AllPlayable -Runs 1 -Samples 3 -Warmup 1 -Width 320 -Output build/map-roster-profile
```

## GPU package and atmosphere capture

The standard Maven package now compiles its shared diagnostic helper alongside the two GPU test sources. Two independent real OpenGL runs passed the far-surface fog/depth control. The whole-roster run captured 58 completed runtime views at 640 × 400 with the post-repair kitchen and the same RTX 5070. Package SHA-256 `015ea067147214bf0a03929240c63515439fe749f9927700c0764ff14d6de71f`. [Per-view coverage](../../../levels/rebuild/captures/atmosphere-all-levels/roster-2026-11-29/runtime-coverage.csv)

## House cellar navigation

Seven scripted trials per version started at the same recorded kitchen approach. The earlier navigator stalled in all seven under a 240-decision limit. The repaired navigator reached the cellar at y = −2.4 m in 84 decisions in every trial. Median total decision time fell from **1,338.6 ms to 294.2 ms** as it stopped retrying the blocked search. Individual decisions cost more at the tail. Median p95 rose from 10.77 to 13.59 ms and median p99 from 13.79 to 31.57 ms. The versions ran sequentially with one warmup each. Separate real TCP round trips covered House and Farmhouse. [Before](cellar-nav-before.csv) · [After](cellar-nav-after.csv)
