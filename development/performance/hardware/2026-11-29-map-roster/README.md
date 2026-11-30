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
