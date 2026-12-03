# Morrow Point entrance floor normal review

Enable the existing entrance bake with `-Dbeckenburg.review.morrowEntranceFinish=true` and its flashlight relief with `-Dbeckenburg.experimental.morrowEntranceNormal=true`. Both switches default to off. The normal atlas uses the same measured UVs as the entrance floor albedo. Relief follows the flashlight position. Geometry, depth and collision stay on the original floor.

## Runtime captures

Each pair shows the same scene, camera, beam, clock, and baked albedo on the Windows OpenGL renderer. The camera is 1.32 m high at X=26.60 m for the west view and X=29.40 m for the east view. Both poses look down at X=28.00 m, Z=48.80 m, with Z=48.80 m for the camera. Images are 640×400 with the PSX preset off and the world clock held at 2.5.

| Flashlight side | Baked albedo | Baked albedo and relief |
| --- | --- | --- |
| West | [West diffuse](../../captures/morrow-floor-normal-review/morrow-entrance-west-diffuse.png) | [West normal](../../captures/morrow-floor-normal-review/morrow-entrance-west-normal.png) |
| East | [East diffuse](../../captures/morrow-floor-normal-review/morrow-entrance-east-diffuse.png) | [East normal](../../captures/morrow-floor-normal-review/morrow-entrance-east-normal.png) |

At 5,929 paired world points under the beam, compare luma against the corresponding diffuse frame for each side. Among points with a change of at least half an 8-bit luma unit in both views, 1,193 reversed sign and 9 kept their sign on OpenGL. Software produced 1,153 reversals and 3 same-sign changes. [Directional samples](directional-deltas.csv)

All three poses kept byte-identical full-frame depth in each backend. The saved level revision and HCS2 collision digest matched across all cases, and the sampled floor remained walkable at its original height. Turning the flashlight off yielded identical raw color and composed PNG hashes with the relief enabled. Stock and baked albedo output matched the baseline package from `e07f965e` in both backends. The baseline archive SHA-256 is `73433aed8e49f76f6898a95d2f91e5693aba969d2d69270840299c1d4649ef88`. [Render hashes](render-hashes.csv)

## Physical performance

Measured on Windows using Java 17.0.12 and an NVIDIA GeForce RTX 5070 with OpenGL 3.3, driver 616.64. Both timing arms used the same combined GPU archive and Morrow albedo, toggling only the normal switch. The combined archive SHA-256 is `91826573d481fa330da4a76e45eb9dee6236180ff67dad4bfc470bc6fd9d761e`.

Each pair used two fresh JVMs, ordered diffuse/normal, normal/diffuse, then diffuse/normal. Wall-clock timing started on the first draw after loading the packaged level and initializing the renderer. For OpenGL, each interval ended upon observation of its submitted completed frame. For software, it ended when `drawNetwork` returned. Each JVM then drew 10 warm-up frames followed by 36 timed draws at the fixed west pose.

| Backend | Arm | Cold median (observed range), ms | Warm p50, ms | Warm p95, ms | Warm p99, ms |
| --- | --- | ---: | ---: | ---: | ---: |
| OpenGL | Diffuse | 431.679 (416.468–456.471) | 8.864 | 11.454 | 13.750 |
| OpenGL | Normal | 429.600 (428.355–435.469) | 8.978 | 12.219 | 13.551 |
| Software | Diffuse | 297.034 (283.594–313.257) | 75.255 | 78.814 | 93.487 |
| Software | Normal | 382.404 (327.222–382.514) | 77.306 | 79.323 | 82.699 |

OpenGL cold pair deltas varied from −28.116 to +19.001 ms, with a −2.079 ms median. Software cold draws took 13.965, 98.920, and 85.370 ms longer with relief. Warm percentiles use 108 pooled samples per arm and the nearest-rank method. First-frame texture telemetry recorded one extra mip chain, with 3,538,944 base upload bytes and 1,179,636 estimated additional RGBA mip bytes. [Raw frame samples](frame-samples.csv)

## Repeat the review

Build the Windows GPU archive and run from the repository root with Java 17 on `PATH`. The review tool records the west, east, and flashlight-off PNGs and the raw render hashes for one settings arm per process. [Review source](../../../../../tools/java/MorrowFloorNormalReview.java)

```powershell
$archive = (Resolve-Path gpu-client/target/BeckenburgGPU.jar).Path
$driver = New-Item -ItemType Directory -Force build/morrow-normal-review-driver
javac --release 17 -encoding UTF-8 -cp $archive -d $driver.FullName `
  tools/java/MorrowFloorNormalReview.java src/test/java/org/beckenburg/VerificationPreferencesFactory.java
$arm = 'false'
$backend = 'gpu'
$out = New-Item -ItemType Directory -Force "build/morrow-normal-review-$backend-$arm"
$testHome = New-Item -ItemType Directory -Force (Join-Path $out.FullName home)
$testTemp = New-Item -ItemType Directory -Force (Join-Path $out.FullName tmp)
java '-Djava.awt.headless=true' `
  '-Djava.util.prefs.PreferencesFactory=org.beckenburg.VerificationPreferencesFactory' `
  "-Duser.home=$($testHome.FullName)" "-Djava.io.tmpdir=$($testTemp.FullName)" `
  '-Dbeckenburg.review.morrowEntranceFinish=true' "-Dbeckenburg.experimental.morrowEntranceNormal=$arm" `
  -cp "$($driver.FullName);$archive" org.beckenburg.MorrowFloorNormalReview $out.FullName $backend 36
```

Set `$arm` to `true` for the relief capture and `$backend` to `software` for the software control. Set the entrance finish to `false` to check stock output. Use a distinct output folder for each JVM. `receipt.txt` separates raw color and depth hashes from the composed PNGs. `world-samples.csv` records matched projected-world RGB values for both flashlight positions.
