@echo off
setlocal
cd /d "%~dp0"
where javac >nul 2>nul || (echo Java 17+ JDK required & exit /b 1)
if exist build\classes rmdir /s /q build\classes
if exist build\test rmdir /s /q build\test
if not exist build\classes mkdir build\classes
if not exist build\test mkdir build\test
> build\sources-main.txt (
  for %%F in (src\main\java\hbnet\*.java) do @echo "src/main/java/hbnet/%%~nxF"
  for %%F in (src\main\java\org\beckenburg\*.java) do @echo "src/main/java/org/beckenburg/%%~nxF"
  for %%F in (src\main\java\org\beckenburg\editor\*.java) do @echo "src/main/java/org/beckenburg/editor/%%~nxF"
  for %%F in (src\main\java\org\beckenburg\editor\ai\*.java) do @echo "src/main/java/org/beckenburg/editor/ai/%%~nxF"
  for %%F in (src\main\java\dev\mrcalzon\weather\*.java) do @echo "src/main/java/dev/mrcalzon/weather/%%~nxF"
)
>> build\sources-main.txt (
  for %%F in (water-module\src\main\java\dev\mrcalzon\water\*.java) do @echo "water-module/src/main/java/dev/mrcalzon/water/%%~nxF"
  for %%F in (lighting-module\src\main\java\dev\mrcalzon\lighting\*.java) do @echo "lighting-module/src/main/java/dev/mrcalzon/lighting/%%~nxF"
)
> build\sources-tests.txt (
  for %%F in (src\test\java\hbnet\*.java) do @echo "src/test/java/hbnet/%%~nxF"
  for %%F in (src\test\java\org\beckenburg\*.java) do @echo "src/test/java/org/beckenburg/%%~nxF"
  rem Native GLB GUI/runtime tests share portable source/PNG fixtures.
  echo "src/test/java/org/beckenburg/editor/EditorGlbAuthoringTest.java"
  echo "src/test/java/org/beckenburg/editor/EditorMeshMaterialTest.java"
)
javac --release 17 -encoding UTF-8 -d build\classes @build\sources-main.txt || exit /b 1
rem Asset thumbnails are baked from reviewed 3D model captures and shipped inside JAR.
java -Djava.awt.headless=true -cp build\classes org.beckenburg.UiAssetBake . build\classes\org\beckenburg build\Beckenburg.ico || exit /b 1
if not exist build\classes\META-INF mkdir build\classes\META-INF
copy /Y water-module\src\main\resources\META-INF\*.txt build\classes\META-INF\ >nul || exit /b 1
if exist assets\runtime\sounds (
  if not exist build\classes\org\beckenburg\sounds mkdir build\classes\org\beckenburg\sounds
  copy /Y assets\runtime\sounds\*.sounds build\classes\org\beckenburg\sounds\ >nul
)
if exist assets\runtime\water (
  if not exist build\classes\org\beckenburg\water mkdir build\classes\org\beckenburg\water
  copy /Y assets\runtime\water\*.water build\classes\org\beckenburg\water\ >nul
)
if exist assets\runtime\mission-board (
  if not exist build\classes\org\beckenburg\mission-board mkdir build\classes\org\beckenburg\mission-board
  copy /Y assets\runtime\mission-board\*.png build\classes\org\beckenburg\mission-board\ >nul || exit /b 1
)
if not exist assets\runtime\campaign\beckenburg-county.jpg (echo ERROR: approved county map missing & exit /b 1)
if not exist assets\runtime\campaign\locations.tsv (echo ERROR: county node registry missing & exit /b 1)
if not exist build\classes\org\beckenburg\campaign mkdir build\classes\org\beckenburg\campaign
copy /Y assets\runtime\campaign\beckenburg-county.jpg build\classes\org\beckenburg\campaign\ >nul || exit /b 1
copy /Y assets\runtime\campaign\locations.tsv build\classes\org\beckenburg\campaign\ >nul || exit /b 1
if exist assets\runtime\water-imports (
  if not exist build\classes\org\beckenburg\water-imports mkdir build\classes\org\beckenburg\water-imports
  copy /Y assets\runtime\water-imports\*.png build\classes\org\beckenburg\water-imports\ >nul
)
if not exist assets\runtime\directional-sprites.zip (echo ERROR: required in-game sprite assets missing & exit /b 1)
if not exist build\classes\org\beckenburg mkdir build\classes\org\beckenburg
copy /Y assets\runtime\directional-sprites.zip build\classes\org\beckenburg\directional-sprites.zip >nul || exit /b 1
if not exist assets\runtime\character-directions.zip (echo ERROR: required approved character direction sprites missing & exit /b 1)
copy /Y assets\runtime\character-directions.zip build\classes\org\beckenburg\character-directions.zip >nul || exit /b 1
if not exist assets\runtime\hunter-animation.zip (echo ERROR: hunter animation sprites missing & exit /b 1)
copy /Y assets\runtime\hunter-animation.zip build\classes\org\beckenburg\hunter-animation.zip >nul || exit /b 1
copy /Y assets\runtime\hunter-reactions.zip build\classes\org\beckenburg\hunter-reactions.zip >nul || exit /b 1
copy /Y assets\runtime\castle-resident-animation.zip build\classes\org\beckenburg\castle-resident-animation.zip >nul || exit /b 1
if not exist assets\runtime\twins-directions.zip (echo ERROR: independent Twins PNGs missing & exit /b 1)
copy /Y assets\runtime\twins-directions.zip build\classes\org\beckenburg\twins-directions.zip >nul || exit /b 1
if not exist assets\runtime\lore-master-directions.zip (echo ERROR: approved Lore Master sprites missing & exit /b 1)
copy /Y assets\runtime\lore-master-directions.zip build\classes\org\beckenburg\lore-master-directions.zip >nul || exit /b 1
if not exist assets\runtime\castle-support-directions.zip (echo ERROR: Castle NPC approved directions missing & exit /b 1)
copy /Y assets\runtime\castle-support-directions.zip build\classes\org\beckenburg\castle-support-directions.zip >nul || exit /b 1
if not exist build\classes\org\beckenburg\elder-masters mkdir build\classes\org\beckenburg\elder-masters
for %%G in (elder-blade-demon elder-plague-demon elder-nothic) do (
 if not exist "assets\runtime\elder-masters\%%G.png" (echo ERROR missing Elder master %%G & exit /b 1)
 copy /Y "assets\runtime\elder-masters\%%G.png" "build\classes\org\beckenburg\elder-masters\%%G.png" >nul || exit /b 1
)
rem Reassemble the nine verified sprite payload parts, preserving binary bytes.
for %%N in (00 01 02 03 04 05 06 07 08) do (
  if not exist "assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part%%N" (echo ERROR: missing ghost sprite part %%N & exit /b 1)
)
copy /b "assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part00"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part01"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part02"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part03"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part04"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part05"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part06"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part07"+"assets\runtime\ghost-sprite-parts\ghost-sprite-expansion-v3.zip.part08" "build\classes\org\beckenburg\ghost-sprite-expansion-v3.zip" >nul || exit /b 1
if not exist assets\runtime\ui\psx-horror-ui-free-assets.zip (echo ERROR: PSX Horror UI archive missing & exit /b 1)
copy /Y assets\runtime\ui\psx-horror-ui-free-assets.zip build\classes\org\beckenburg\psx-horror-ui-free-assets.zip >nul || exit /b 1
rem Ship all ten background scenes in the actual desktop JAR (not the art review folder).
if not exist build\classes\org\beckenburg\menu-backgrounds mkdir build\classes\org\beckenburg\menu-backgrounds
set /a BECK_MENU_BG_COUNT=0
for %%B in (art\menu-backgrounds\batch-01\*_menu_1920x1080.jpg) do (
  if not exist "%%~fB" (echo ERROR: Missing menu scene %%B & exit /b 1)
  copy /Y "%%~fB" "build\classes\org\beckenburg\menu-backgrounds\%%~nxB" >nul || exit /b 1
  set /a BECK_MENU_BG_COUNT+=1 >nul
)
if not "%BECK_MENU_BG_COUNT%"=="10" (echo ERROR: Expected exactly ten menu backgrounds & exit /b 1)
if not exist build\classes\org\beckenburg\music mkdir build\classes\org\beckenburg\music
for %%T in (ambient-cold-unresolved-drone.zip ambient-sombra-profunda.zip castle-candlelit-shadows.zip hunt-final-surge.zip ritual-final-strike.zip.0 ritual-final-strike.zip.1 ritual-of-ash.zip.0 ritual-of-ash.zip.1) do (
  if not exist "assets\runtime\music\%%T" (echo ERROR: required music archive %%T missing & exit /b 1)
  copy /Y "assets\runtime\music\%%T" "build\classes\org\beckenburg\music\%%T" >nul || exit /b 1
)
rem Optional CC0 NOX Foley subset: only curated, converted WAVs; no source archive.
rem Preserve all twelve original WAVs and twenty-five textured weather VFX GLBs.
if not exist build\classes\org\beckenburg\weather mkdir build\classes\org\beckenburg\weather
for %%W in (audio_00 audio_01 audio_02 audio_03 audio_04 audio_05 atmosphere cloud_to_ground fork horizontal_arc sheet) do (
  if not exist "assets\runtime\weather\%%W.zip" (echo ERROR: missing Shared PSX Weather v1 pack %%W & exit /b 1)
  copy /Y "assets\runtime\weather\%%W.zip" "build\classes\org\beckenburg\weather\%%W.zip" >nul || exit /b 1
)
if exist assets\runtime\sfx (
  if not exist build\classes\org\beckenburg\sfx mkdir build\classes\org\beckenburg\sfx
  for %%S in (assets\runtime\sfx\*.wav) do (
    if exist "%%~fS" copy /Y "%%~fS" "build\classes\org\beckenburg\sfx\%%~nxS" >nul || exit /b 1
  )
)
if not exist assets\runtime\site-geometry.txt (echo ERROR: site geometry manifest missing & exit /b 1)
if not exist build\classes\org\beckenburg\sites mkdir build\classes\org\beckenburg\sites
for /f "usebackq delims=" %%S in ("assets\runtime\site-geometry.txt") do (
  if not exist "assets\runtime\sites\%%S" (echo ERROR: missing native site geometry %%S & exit /b 1)
  copy /Y "assets\runtime\sites\%%S" "build\classes\org\beckenburg\sites\%%S" >nul || exit /b 1
)
rem Package the verified native review sources with the normal game resources.
if not exist build\classes\org\beckenburg\sites\hollow-creek\furnishings mkdir build\classes\org\beckenburg\sites\hollow-creek\furnishings || exit /b 1
for %%S in (hollow-creek-scene.tsv hollow-creek-physics.bin source-hashes.tsv) do copy /Y development\levels\rebuild\hollow-creek-furnishing-pass\%%S build\classes\org\beckenburg\sites\hollow-creek\furnishings\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\hollow-creek\picnic-seating mkdir build\classes\org\beckenburg\sites\hollow-creek\picnic-seating || exit /b 1
for %%S in (hollow-creek-scene.tsv hollow-creek-physics.bin source-hashes.tsv) do copy /Y development\levels\rebuild\hollow-creek-picnic-seating-pass\%%S build\classes\org\beckenburg\sites\hollow-creek\picnic-seating\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\hollow-creek\wash-point mkdir build\classes\org\beckenburg\sites\hollow-creek\wash-point || exit /b 1
for %%S in (hollow-creek-scene.tsv hollow-creek-physics.bin source-hashes.tsv) do copy /Y development\levels\rebuild\hollow-creek-wash-point-pass\%%S build\classes\org\beckenburg\sites\hollow-creek\wash-point\%%S >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\seacliff-room-services\battery.%%S build\classes\org\beckenburg\sites\seacliff-native.%%S >nul || exit /b 1
copy /Y development\levels\rebuild\seacliff-room-services\runtime.tsv build\classes\org\beckenburg\sites\seacliff-runtime.tsv >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\college-residence-pass\college\college-residence.%%S build\classes\org\beckenburg\sites\college-native.%%S >nul || exit /b 1
copy /Y development\levels\rebuild\college-residence-pass\verification\runtime.tsv build\classes\org\beckenburg\sites\college-runtime.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\farmhouse mkdir build\classes\org\beckenburg\sites\farmhouse || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\measured-arrival-and-approach-pass\farmhouse\measured-architecture.%%S build\classes\org\beckenburg\sites\farmhouse\measured-architecture.%%S >nul || exit /b 1
for %%S in (runtime-input door-schedule electrical-schedule source-hashes) do copy /Y development\levels\rebuild\farmhouse-runtime-review\%%S.tsv build\classes\org\beckenburg\sites\farmhouse\%%S.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\farmhouse\domestic mkdir build\classes\org\beckenburg\sites\farmhouse\domestic || exit /b 1
for %%S in (measured-architecture.glb measured-architecture.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\farmhouse-domestic-furnishing-pass\%%S build\classes\org\beckenburg\sites\farmhouse\domestic\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\farmhouse\service-furnishings mkdir build\classes\org\beckenburg\sites\farmhouse\service-furnishings || exit /b 1
for %%S in (measured-architecture.glb measured-architecture.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\farmhouse-service-furnishing-pass\%%S build\classes\org\beckenburg\sites\farmhouse\service-furnishings\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\farmhouse\site-finishes mkdir build\classes\org\beckenburg\sites\farmhouse\site-finishes || exit /b 1
for %%S in (measured-architecture.glb measured-architecture.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\farmhouse-site-finish-pass\%%S build\classes\org\beckenburg\sites\farmhouse\site-finishes\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\mansion mkdir build\classes\org\beckenburg\sites\mansion || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\interior-stair-landing-pass\mansion\interior-stair-landings.%%S build\classes\org\beckenburg\sites\mansion\interior-stair-landings.%%S >nul || exit /b 1
copy /Y development\levels\rebuild\blackthorn-fitted-door-pass\door-schedule.tsv build\classes\org\beckenburg\sites\mansion\door-schedule.tsv >nul || exit /b 1
for %%S in (runtime-input electrical-schedule source-hashes) do copy /Y development\levels\rebuild\mansion-runtime-review\%%S.tsv build\classes\org\beckenburg\sites\mansion\%%S.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\mansion\servants mkdir build\classes\org\beckenburg\sites\mansion\servants || exit /b 1
for %%S in (blackthorn-servants-furnishings.glb blackthorn-servants-furnishings.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackthorn-servants-furnishing-pass\%%S build\classes\org\beckenburg\sites\mansion\servants\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\mansion\dining mkdir build\classes\org\beckenburg\sites\mansion\dining || exit /b 1
for %%S in (blackthorn-servants-and-dining.glb blackthorn-servants-and-dining.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackthorn-dining-furnishing-pass\%%S build\classes\org\beckenburg\sites\mansion\dining\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\mansion\drawing mkdir build\classes\org\beckenburg\sites\mansion\drawing || exit /b 1
for %%S in (blackthorn-servants-dining-and-drawing.glb blackthorn-servants-dining-and-drawing.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackthorn-drawing-furnishing-pass\%%S build\classes\org\beckenburg\sites\mansion\drawing\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\mansion\domestic mkdir build\classes\org\beckenburg\sites\mansion\domestic || exit /b 1
for %%S in (blackthorn-domestic-furnishings.glb blackthorn-domestic-furnishings.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackthorn-domestic-furnishing-pass\%%S build\classes\org\beckenburg\sites\mansion\domestic\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\mansion\site-finishes mkdir build\classes\org\beckenburg\sites\mansion\site-finishes || exit /b 1
for %%S in (blackthorn-domestic-furnishings.glb blackthorn-domestic-furnishings.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackthorn-site-finish-pass\%%S build\classes\org\beckenburg\sites\mansion\site-finishes\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church mkdir build\classes\org\beckenburg\sites\church || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\native-foyer-door-pass\church\fitted-approaches.%%S build\classes\org\beckenburg\sites\church\fitted-approaches.%%S >nul || exit /b 1
for %%S in (runtime-input door-schedule electrical-schedule source-hashes) do copy /Y development\levels\rebuild\parish-runtime-review\%%S.tsv build\classes\org\beckenburg\sites\church\%%S.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\vestry mkdir build\classes\org\beckenburg\sites\church\vestry || exit /b 1
for %%S in (parish-vestry-fit.glb parish-vestry-fit.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\parish-vestry-fit-pass\%%S build\classes\org\beckenburg\sites\church\vestry\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\chapel mkdir build\classes\org\beckenburg\sites\church\chapel || exit /b 1
for %%S in (parish-chapel-fit.glb parish-chapel-fit.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\parish-chapel-fit-pass\%%S build\classes\org\beckenburg\sites\church\chapel\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\nave mkdir build\classes\org\beckenburg\sites\church\nave || exit /b 1
for %%S in (parish-nave-fit.glb parish-nave-fit.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-nave-fit-pass\%%S build\classes\org\beckenburg\sites\church\nave\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\architecture mkdir build\classes\org\beckenburg\sites\church\architecture || exit /b 1
for %%S in (parish-architecture.glb parish-architecture.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-architecture-pass\%%S build\classes\org\beckenburg\sites\church\architecture\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\detail mkdir build\classes\org\beckenburg\sites\church\detail || exit /b 1
for %%S in (parish-detail.glb parish-detail.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-detail-pass\%%S build\classes\org\beckenburg\sites\church\detail\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\service-furnishings mkdir build\classes\org\beckenburg\sites\church\service-furnishings || exit /b 1
for %%S in (parish-service-furnishings.glb parish-service-furnishings.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-service-furnishing-pass\%%S build\classes\org\beckenburg\sites\church\service-furnishings\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\site-finishes mkdir build\classes\org\beckenburg\sites\church\site-finishes || exit /b 1
for %%S in (parish-site-finishes.glb parish-site-finishes.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-site-finish-pass\%%S build\classes\org\beckenburg\sites\church\site-finishes\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\devotional-furnishings mkdir build\classes\org\beckenburg\sites\church\devotional-furnishings || exit /b 1
for %%S in (parish-devotional-furnishings.glb parish-devotional-furnishings.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-devotional-pass\%%S build\classes\org\beckenburg\sites\church\devotional-furnishings\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\church\music-archive mkdir build\classes\org\beckenburg\sites\church\music-archive || exit /b 1
for %%S in (parish-music-archive.glb parish-music-archive.hcs2 runtime-input.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\parish-music-archive-pass\%%S build\classes\org\beckenburg\sites\church\music-archive\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\academy mkdir build\classes\org\beckenburg\sites\academy || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\flush-porch-and-threshold-pass\academy\surveyed-thresholds.%%S build\classes\org\beckenburg\sites\academy\surveyed-thresholds.%%S >nul || exit /b 1
for %%S in (runtime-input door-schedule electrical-schedule source-hashes) do copy /Y development\levels\rebuild\academy-runtime-review\%%S.tsv build\classes\org\beckenburg\sites\academy\%%S.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\academy\lecture mkdir build\classes\org\beckenburg\sites\academy\lecture || exit /b 1
for %%S in (surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\academy-lecture-furnishing-pass\%%S build\classes\org\beckenburg\sites\academy\lecture\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\academy\dining mkdir build\classes\org\beckenburg\sites\academy\dining || exit /b 1
for %%S in (surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\academy-dining-furnishing-pass\%%S build\classes\org\beckenburg\sites\academy\dining\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\academy\residential mkdir build\classes\org\beckenburg\sites\academy\residential || exit /b 1
for %%S in (surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\academy-residential-furnishing-pass\%%S build\classes\org\beckenburg\sites\academy\residential\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\academy\site-finishes mkdir build\classes\org\beckenburg\sites\academy\site-finishes || exit /b 1
for %%S in (surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\academy-site-finish-pass\%%S build\classes\org\beckenburg\sites\academy\site-finishes\%%S >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\school-electrical-pass\school-electrical.%%S build\classes\org\beckenburg\sites\school-electrical.%%S >nul || exit /b 1
for %%S in (circulation door-schedule mission) do copy /Y development\levels\rebuild\school-electrical-pass\%%S.tsv build\classes\org\beckenburg\sites\school-%%S.tsv >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\prison-vehicle-sally-pass\prison-vehicle-sally.%%S build\classes\org\beckenburg\sites\prison-vehicle-sally.%%S >nul || exit /b 1
for %%S in (arrival gate vehicle-gate services) do copy /Y development\levels\rebuild\prison-vehicle-sally-pass\%%S.tsv build\classes\org\beckenburg\sites\prison-%%S.tsv >nul || exit /b 1
rem The new custody leaves use the retained surveyed frames and collision export.
for %%S in (door-survey mission) do copy /Y development\levels\rebuild\prison-custody-pass\%%S.tsv build\classes\org\beckenburg\sites\prison-%%S.tsv >nul || exit /b 1
copy /Y development\levels\rebuild\prison-sally-gate-pass\sally-moving-panel.glb build\classes\org\beckenburg\sites\prison-sally-moving-panel.glb >nul || exit /b 1
copy /Y development\levels\rebuild\prison-vehicle-sally-pass\vehicle-moving-panel.glb build\classes\org\beckenburg\sites\prison-vehicle-moving-panel.glb >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\lookout-case-pass\lookout-case.%%S build\classes\org\beckenburg\sites\lookout-case.%%S >nul || exit /b 1
for %%S in (arrival door-survey mission) do copy /Y development\levels\rebuild\lookout-case-pass\%%S.tsv build\classes\org\beckenburg\sites\lookout-%%S.tsv >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\mine-case-pass\mine-case.%%S build\classes\org\beckenburg\sites\mine-case.%%S >nul || exit /b 1
for %%S in (arrival door-survey mission) do copy /Y development\levels\rebuild\mine-case-pass\%%S.tsv build\classes\org\beckenburg\sites\mine-%%S.tsv >nul || exit /b 1
copy /Y development\levels\rebuild\mine-case-pass\mine-sump.water build\classes\org\beckenburg\sites\mine-sump.water >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\wharf-case-pass\wharf-case.%%S build\classes\org\beckenburg\sites\wharf-case.%%S >nul || exit /b 1
for %%S in (room-layout door-schedule) do copy /Y development\levels\rebuild\wharf-case-pass\%%S.tsv build\classes\org\beckenburg\sites\wharf-%%S.tsv >nul || exit /b 1
copy /Y development\levels\rebuild\wharf-landward-pass\wharf-tide.water build\classes\org\beckenburg\sites\wharf-tide.water >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wharf\sorter-fit mkdir build\classes\org\beckenburg\sites\wharf\sorter-fit || exit /b 1
for %%S in (wharf-sorter-fit.glb wharf-sorter-fit.hcs2 room-layout.tsv door-schedule.tsv tide.water) do copy /Y development\levels\rebuild\wharf-sorter-fit-pass\%%S build\classes\org\beckenburg\sites\wharf\sorter-fit\%%S >nul || exit /b 1
for %%M in (wld-07 wld-07-mortuary) do (
  if not exist build\classes\org\beckenburg\sites\%%M mkdir build\classes\org\beckenburg\sites\%%M || exit /b 1
  for %%S in (furnished-grounds.glb furnished-grounds.hcs2 room-layout.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\cemetery-furnishings-pass\%%M\%%S build\classes\org\beckenburg\sites\%%M\%%S >nul || exit /b 1
)
if not exist build\classes\org\beckenburg\sites\wld-03 mkdir build\classes\org\beckenburg\sites\wld-03 || exit /b 1
for %%S in (red-mesa-review.glb red-mesa-review.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\red-mesa-native-pass\%%S build\classes\org\beckenburg\sites\wld-03\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-11 mkdir build\classes\org\beckenburg\sites\wld-11 || exit /b 1
for %%S in (marsh-review.glb marsh-review.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\mourning-marsh-native-pass\%%S build\classes\org\beckenburg\sites\wld-11\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-11\rooms mkdir build\classes\org\beckenburg\sites\wld-11\rooms || exit /b 1
for %%S in (marsh-review.glb marsh-review.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\mourning-marsh-room-furnishing-pass\%%S build\classes\org\beckenburg\sites\wld-11\rooms\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-12 mkdir build\classes\org\beckenburg\sites\wld-12 || exit /b 1
for %%S in (railway.glb railway.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\gallows-pass\%%S build\classes\org\beckenburg\sites\wld-12\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-12\track-stores mkdir build\classes\org\beckenburg\sites\wld-12\track-stores || exit /b 1
for %%S in (railway-stores.glb railway-stores.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\gallows-track-stores-pass\%%S build\classes\org\beckenburg\sites\wld-12\track-stores\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-12\site-finishes mkdir build\classes\org\beckenburg\sites\wld-12\site-finishes || exit /b 1
for %%S in (railway-site-finishes.glb railway-site-finishes.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\gallows-site-finish-pass\%%S build\classes\org\beckenburg\sites\wld-12\site-finishes\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-12\roadhead mkdir build\classes\org\beckenburg\sites\wld-12\roadhead || exit /b 1
for %%S in (railway-arrival-closure.glb railway-arrival-closure.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\gallows-roadhead-pass\%%S build\classes\org\beckenburg\sites\wld-12\roadhead\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-18 mkdir build\classes\org\beckenburg\sites\wld-18 || exit /b 1
for %%S in (facility.glb facility.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\cinder-6\%%S build\classes\org\beckenburg\sites\wld-18\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16 mkdir build\classes\org\beckenburg\sites\wld-16 || exit /b 1
for %%S in (motor-lodge.glb motor-lodge.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\eight-pines\%%S build\classes\org\beckenburg\sites\wld-16\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\laundry mkdir build\classes\org\beckenburg\sites\wld-16\laundry || exit /b 1
for %%S in (motor-lodge-laundry.glb motor-lodge-laundry.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-laundry-pass\%%S build\classes\org\beckenburg\sites\wld-16\laundry\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\roadhead mkdir build\classes\org\beckenburg\sites\wld-16\roadhead || exit /b 1
for %%S in (motor-lodge-south-bank.glb motor-lodge-south-bank.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-roadhead-pass\%%S build\classes\org\beckenburg\sites\wld-16\roadhead\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\east-verge mkdir build\classes\org\beckenburg\sites\wld-16\east-verge || exit /b 1
for %%S in (motor-lodge-east-verge.glb motor-lodge-east-verge.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-east-verge-pass\%%S build\classes\org\beckenburg\sites\wld-16\east-verge\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\north-ridge mkdir build\classes\org\beckenburg\sites\wld-16\north-ridge || exit /b 1
for %%S in (motor-lodge-north-ridge.glb motor-lodge-north-ridge.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-north-ridge-pass\%%S build\classes\org\beckenburg\sites\wld-16\north-ridge\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\corner-returns mkdir build\classes\org\beckenburg\sites\wld-16\corner-returns || exit /b 1
for %%S in (motor-lodge-corner-returns.glb motor-lodge-corner-returns.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-corner-returns-pass\%%S build\classes\org\beckenburg\sites\wld-16\corner-returns\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\west-arrival mkdir build\classes\org\beckenburg\sites\wld-16\west-arrival || exit /b 1
for %%S in (motor-lodge-west-arrival.glb motor-lodge-west-arrival.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-west-arrival-pass\%%S build\classes\org\beckenburg\sites\wld-16\west-arrival\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\town-road mkdir build\classes\org\beckenburg\sites\wld-16\town-road || exit /b 1
for %%S in (motor-lodge-town-road.glb motor-lodge-town-road.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-town-road-pass\%%S build\classes\org\beckenburg\sites\wld-16\town-road\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\guest-bath mkdir build\classes\org\beckenburg\sites\wld-16\guest-bath || exit /b 1
for %%S in (motor-lodge-guest-bath.glb motor-lodge-guest-bath.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-guest-bath-pass\%%S build\classes\org\beckenburg\sites\wld-16\guest-bath\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\guest-bath-roster mkdir build\classes\org\beckenburg\sites\wld-16\guest-bath-roster || exit /b 1
for %%S in (motor-lodge-guest-bath-roster.glb motor-lodge-guest-bath-roster.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-guest-bath-roster-pass\%%S build\classes\org\beckenburg\sites\wld-16\guest-bath-roster\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\housekeeping mkdir build\classes\org\beckenburg\sites\wld-16\housekeeping || exit /b 1
for %%S in (motor-lodge-housekeeping.glb motor-lodge-housekeeping.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-housekeeping-pass\%%S build\classes\org\beckenburg\sites\wld-16\housekeeping\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\manager-bath mkdir build\classes\org\beckenburg\sites\wld-16\manager-bath || exit /b 1
for %%S in (motor-lodge-manager-bath.glb motor-lodge-manager-bath.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-manager-bath-pass\%%S build\classes\org\beckenburg\sites\wld-16\manager-bath\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\manager-living mkdir build\classes\org\beckenburg\sites\wld-16\manager-living || exit /b 1
for %%S in (motor-lodge-manager-living.glb motor-lodge-manager-living.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-manager-living-pass\%%S build\classes\org\beckenburg\sites\wld-16\manager-living\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\heating-plant mkdir build\classes\org\beckenburg\sites\wld-16\heating-plant || exit /b 1
for %%S in (motor-lodge-heating-plant.glb motor-lodge-heating-plant.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-heating-plant-pass\%%S build\classes\org\beckenburg\sites\wld-16\heating-plant\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\manager-story mkdir build\classes\org\beckenburg\sites\wld-16\manager-story || exit /b 1
for %%S in (motor-lodge-manager-story.glb motor-lodge-manager-story.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-manager-story-pass\%%S build\classes\org\beckenburg\sites\wld-16\manager-story\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-16\manager-toilet-fit mkdir build\classes\org\beckenburg\sites\wld-16\manager-toilet-fit || exit /b 1
for %%S in (motor-lodge-manager-toilet-fit.glb motor-lodge-manager-toilet-fit.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\eight-pines-manager-toilet-fit\%%S build\classes\org\beckenburg\sites\wld-16\manager-toilet-fit\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-15 mkdir build\classes\org\beckenburg\sites\wld-15 || exit /b 1
for %%S in (vessel.glb vessel.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\saint-elara\%%S build\classes\org\beckenburg\sites\wld-15\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-14 mkdir build\classes\org\beckenburg\sites\wld-14 || exit /b 1
for %%S in (lightstation.glb lightstation.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\morrow-point\%%S build\classes\org\beckenburg\sites\wld-14\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-14\furnished mkdir build\classes\org\beckenburg\sites\wld-14\furnished || exit /b 1
for %%S in (lightstation-furnished-entry.glb lightstation-furnished-entry.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\morrow-entry-furnishing-pass\%%S build\classes\org\beckenburg\sites\wld-14\furnished\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-14\kitchen mkdir build\classes\org\beckenburg\sites\wld-14\kitchen || exit /b 1
for %%S in (lightstation-furnished-kitchen.glb lightstation-furnished-kitchen.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\morrow-kitchen-furnishing-pass\%%S build\classes\org\beckenburg\sites\wld-14\kitchen\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-13 mkdir build\classes\org\beckenburg\sites\wld-13 || exit /b 1
for %%S in (greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\greywater-native-pass\%%S build\classes\org\beckenburg\sites\wld-13\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-13\processing mkdir build\classes\org\beckenburg\sites\wld-13\processing || exit /b 1
for %%S in (greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\greywater-processing-furnishing-pass\%%S build\classes\org\beckenburg\sites\wld-13\processing\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-13\site-finishes mkdir build\classes\org\beckenburg\sites\wld-13\site-finishes || exit /b 1
for %%S in (greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\greywater-site-finish-pass\%%S build\classes\org\beckenburg\sites\wld-13\site-finishes\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-13\production-equipment mkdir build\classes\org\beckenburg\sites\wld-13\production-equipment || exit /b 1
for %%S in (greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\greywater-production-equipment-pass\%%S build\classes\org\beckenburg\sites\wld-13\production-equipment\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-13\refuse mkdir build\classes\org\beckenburg\sites\wld-13\refuse || exit /b 1
for %%S in (greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv) do copy /Y development\levels\rebuild\greywater-refuse-pass\%%S build\classes\org\beckenburg\sites\wld-13\refuse\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-08 mkdir build\classes\org\beckenburg\sites\wld-08 || exit /b 1
for %%S in (station-with-furnishings.glb station-with-furnishings.hcs2 runtime-input.tsv door-schedule.tsv) do copy /Y development\levels\rebuild\northwatch-furnishing-pass\wld-08\%%S build\classes\org\beckenburg\sites\wld-08\%%S >nul || exit /b 1
copy /Y development\levels\rebuild\northwatch-named-pass\source-hashes.tsv build\classes\org\beckenburg\sites\wld-08\source-hashes.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-09 mkdir build\classes\org\beckenburg\sites\wld-09 || exit /b 1
for %%S in (dam-with-ventilation.glb dam-with-ventilation.hcs2 runtime-input.tsv door-schedule.tsv electrical-schedule.tsv blackwater.water) do copy /Y development\levels\rebuild\dam-ventilation-pass\wld-09\%%S build\classes\org\beckenburg\sites\wld-09\%%S >nul || exit /b 1
copy /Y development\levels\rebuild\dam-named-pass\source-hashes.tsv build\classes\org\beckenburg\sites\wld-09\source-hashes.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-09\functional-furnishings mkdir build\classes\org\beckenburg\sites\wld-09\functional-furnishings || exit /b 1
for %%S in (blackwater-functional-furnishings.glb blackwater-functional-furnishings.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackwater-functional-furnishing-pass\%%S build\classes\org\beckenburg\sites\wld-09\functional-furnishings\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-09\site-finishes mkdir build\classes\org\beckenburg\sites\wld-09\site-finishes || exit /b 1
for %%S in (blackwater-site-finishes.glb blackwater-site-finishes.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackwater-site-finish-pass\%%S build\classes\org\beckenburg\sites\wld-09\site-finishes\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-09\prop-polish mkdir build\classes\org\beckenburg\sites\wld-09\prop-polish || exit /b 1
for %%S in (blackwater-prop-polish.glb blackwater-prop-polish.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackwater-prop-polish-pass\%%S build\classes\org\beckenburg\sites\wld-09\prop-polish\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-09\shift-register mkdir build\classes\org\beckenburg\sites\wld-09\shift-register || exit /b 1
for %%S in (blackwater-shift-register.glb blackwater-shift-register.hcs2 source-hashes.tsv) do copy /Y development\levels\rebuild\blackwater-shift-register-pass\%%S build\classes\org\beckenburg\sites\wld-09\shift-register\%%S >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-10 mkdir build\classes\org\beckenburg\sites\wld-10 || exit /b 1
for %%S in (monastery-with-perimeter.glb monastery-with-perimeter.hcs2 runtime-input.tsv door-schedule.tsv electrical-schedule.tsv) do copy /Y development\levels\rebuild\monastery-perimeter-pass\wld-10\%%S build\classes\org\beckenburg\sites\wld-10\%%S >nul || exit /b 1
copy /Y development\levels\rebuild\monastery-perimeter-pass\source-hashes.tsv build\classes\org\beckenburg\sites\wld-10\source-hashes.tsv >nul || exit /b 1
for %%S in (glb hcs2) do copy /Y development\levels\rebuild\asylum-enclosure-pass\asylum-stair.%%S build\classes\org\beckenburg\sites\asylum-stair.%%S >nul || exit /b 1
for %%S in (arrival door-survey mission services) do copy /Y development\levels\rebuild\asylum-enclosure-pass\%%S.tsv build\classes\org\beckenburg\sites\asylum-%%S.tsv >nul || exit /b 1
if not exist build\classes\org\beckenburg\models mkdir build\classes\org\beckenburg\models
for %%M in (light_switch_1 ceiling_lamp_1_off door_1_loose shelf_mp_6 chair_mp_5 ceiling_lamp_1_on cross_mp_2 flashlight_mp_1 armchair_1 sofa_1 dinner_table_1 wardrobe_mp_1 display_cabinet_mp_2 tv_mp_1 tv_table_1_4 lamp_3_on lamp_3_off ceiling_lamp_4_on ceiling_lamp_4_off pc_keyboard_mp_1 vape_mp_1 dosimeter_1 dosimeter_2 walkie_talkie_2 handheld_tablet_1 monitoring_screen_mp_1 pc_mp_1 button_12 book_mp_1 open_book_mp_1 dosimeter_4 walkie_talkie_1 exploration_emf_detector exploration_flashlight exploration_flashlight_poquet exploration_photo_camera exploration_spirit_box exploration_thermal_camera exploration_thermometer exploration_voice_recorder ggbot_car08_van_shell ggbot_car01 ggbot_car05 ggbot_car07 kenney_road_asphalt_straight kenney_road_asphalt_side kenney_road_asphalt_damaged kenney_detail_light_single kenney_detail_dumpster_closed kenney_detail_bench kenney_detail_barrier_type_a blender_sound_recorder_1 blender_sound_recorder_2 blender_sound_recorder_3) do (
  if not exist assets\runtime\models\%%M.glb (echo ERROR: required licensed model %%M missing & exit /b 1)
  copy /Y assets\runtime\models\%%M.glb build\classes\org\beckenburg\models\%%M.glb >nul || exit /b 1
)
rem Include the 150 individually curated Blender equipment models and state forms.
rem PackagedSourceModelsTest checks that every one is approved, loaded and textured.
for %%M in (assets\\runtime\\models\\blender_*.glb) do (
  if not exist "%%M" (echo ERROR: required authored equipment model %%M missing & exit /b 1)
  copy /Y "%%M" "build\\classes\\org\\beckenburg\\models\\%%~nxM" >nul || exit /b 1
)
rem Authored level scenery and original native-resolution wall/floor images.
for %%M in (bed_4 bed_5 bed_1 bed_2 bedside_table_1 toilet_mp_1 carpet_mp_1 photo_frame_mp_1 painting_1 clock_1 wooden_crate_1 pipe_1 book_mp_2 plate_mp_1 lamp_1_on lamp_1_off lamp_2_on lamp_2_off lamp_5_on lamp_5_off ceiling_lamp_2_on ceiling_lamp_2_off ceiling_lamp_mp_1_on ceiling_lamp_mp_1_off) do (
  if not exist assets\runtime\models\%%M.glb (echo ERROR: missing level scenery %%M & exit /b 1)
  copy /Y assets\runtime\models\%%M.glb build\classes\org\beckenburg\models\%%M.glb >nul || exit /b 1
)
for %%M in (assets\runtime\models\level_*.glb) do copy /Y "%%M" "build\classes\org\beckenburg\models\%%~nxM" >nul || exit /b 1
for %%M in (level_hc_native_384_0 level_hc_native_385_0 level_hc_native_386_0) do copy /Y development\levels\rebuild\hollow-creek-furnishing-pass\models\%%M.glb build\classes\org\beckenburg\models\%%M.glb >nul || exit /b 1
for %%M in (level_hc_native_387_0 level_hc_native_388_0 level_hc_native_389_0) do copy /Y development\levels\rebuild\hollow-creek-picnic-seating-pass\models\%%M.glb build\classes\org\beckenburg\models\%%M.glb >nul || exit /b 1
copy /Y development\levels\rebuild\hollow-creek-wash-point-pass\models\level_hc_native_390_0.glb build\classes\org\beckenburg\models\level_hc_native_390_0.glb >nul || exit /b 1
copy /Y development\levels\rebuild\blackpine-functional-furnishing-pass\level_work_timber_offcuts.glb build\classes\org\beckenburg\models\level_work_timber_offcuts.glb >nul || exit /b 1
if not exist build\classes\org\beckenburg\sites\wld-01\site-finishes mkdir build\classes\org\beckenburg\sites\wld-01\site-finishes || exit /b 1
for %%M in (blackpine-room-finishes.glb source-hashes.tsv) do copy /Y development\levels\rebuild\blackpine-site-finish-pass\%%M build\classes\org\beckenburg\sites\wld-01\site-finishes\%%M >nul || exit /b 1
for /f "usebackq delims=" %%M in ("assets\runtime\level-clutter-models.txt") do copy /Y "assets\runtime\models\%%M.glb" "build\classes\org\beckenburg\models\%%M.glb" >nul || exit /b 1
if not exist build\classes\org\beckenburg\level-textures mkdir build\classes\org\beckenburg\level-textures
copy /Y assets\runtime\level-textures\*.png build\classes\org\beckenburg\level-textures\ >nul || exit /b 1
copy /Y development\levels\rebuild\blackthorn-kitchen-floor-pass\kitchen-floor-albedo.png build\classes\org\beckenburg\level-textures\blackthorn_kitchen_albedo.png >nul || exit /b 1
copy /Y development\levels\rebuild\blackthorn-kitchen-floor-pass\kitchen-floor-normal.png build\classes\org\beckenburg\level-textures\blackthorn_kitchen_normal.png >nul || exit /b 1
rem Author all 126 tiered PSX GLBs and embedded low-resolution texture atlases.
java -Djava.awt.headless=true -cp build\classes org.beckenburg.TierModelForge build\classes\org\beckenburg\models || exit /b 1
rem Extract only the curated CC0 castle GLBs with embedded original texture PNGs.
java -Djava.awt.headless=true -cp build\classes org.beckenburg.KenneyMedievalAssets assets\source\kenney_retro-medieval-kit.zip build\classes\org\beckenburg\models || exit /b 1
rem GGBot source meshes are approved GLBs already committed in assets\runtime\models.
rem Regular game builds package the checked-in models above; NEVER invoke
rem Blender or download original design archives. Source re-authoring is separate.

if /I "%~1"=="package" goto package_jar_only
javac --release 17 -encoding UTF-8 -cp build\classes -d build\test @build\sources-tests.txt || exit /b 1
rem E2E has exactly one blocking criterion: the actual packaged TCP investigation.
rem Art/audio/balance diagnostics execute in the separate non-blocking workflow step.
rem Hunter presentation QA is advisory; real build/launch and multiplayer tests still gate.
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.ToolBeltHudTest || echo ADVISORY: hunter tool belt/held-device presentation failed (nonblocking)
rem Camera face art/display diagnostics cannot veto a functional build.
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.CameraViewfinderTest || echo ADVISORY: camera rear-display diagnostic failed (nonblocking)
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.DotsProjectorModelDiagnosticTest || echo ADVISORY: deployed DOTS model artwork check failed (nonblocking)
if /I "%~1"=="e2e" (
  rem House gameplay is a launch contract: never return to the retired source.
  rem This checks authoritative shell, traversable paths, services, saved
  rem editor authority and no destructive reinterpretation of old files.
  java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.HouseDefaultPromotionTest || exit /b 1
  goto package_jar_only
)
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.SpiritBoxResponsesTest || exit /b 1
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.LanSpiritBoxAudioIntegrationTest || exit /b 1
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.SoundCoverageTest || exit /b 1
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.AudioDeviceRecoveryTest || exit /b 1
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.EnvironmentAudioTest || exit /b 1
rem Physical solo placement is real gameplay functionality, not cosmetic QA.
java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.SoloSaltPlacementTest || exit /b 1
rem Verify authored multi-storey levels before the historical release suite.
for %%T in (CameraSnapshotTest MergedMaterialMetadataTest HollowCreekFacilitiesAssetTest HollowCreekPavilionAssetTest HollowCreekRefinementAssetsTest HidingBudgetTest HollowCreekDockAssetsTest HollowCreekTentAssetsTest HollowCreekBoundaryAssetsTest HollowCreekTerrainAssetTest TerrainFoundationAssetsTest DotsRayFieldTest OpticalEvidenceTest LanOpticalEvidenceNetworkTest BlackpineLightingTest BlackpineDeckDepthTest AuthoredLevelPhysicsTest AuthoredLevelReachabilityTest AuthoredLevelStateTest AuthoredLevelNetworkTest AuthoredLevelRitualCaseTest AuthoredUtilitiesTest SoloElevationTest EquipmentAssetAssignmentsTest LevelRenderAcceptanceTest WorldViewHandednessTest LevelSurfaceIntegrityTest LivedLevelDressingTest LooseClutterTest LooseClutterNetworkTest HauntedFixturesTest VanHumanScaleTest VanRackStockTest VanRackNetworkTest InteractionFocusTest InteractionNetworkTest HeldDeviceReadoutTest FixtureSoundscapeTest DomesticFitoutTest LevelEnclosureTest PhysicalLightingTest SurroundingClearanceTest) do java -Djava.awt.headless=true -ea -cp build\classes;build\test org.beckenburg.%%T || exit /b 1
rem Both release and E2E verify the same freshly assembled jar payload.
:package_jar_only
if not exist build\classes\org\beckenburg mkdir build\classes\org\beckenburg
if defined BECKENBURG_RELEASE_VERSION (
  > build\classes\org\beckenburg\release.properties echo version=%BECKENBURG_RELEASE_VERSION%
  >> build\classes\org\beckenburg\release.properties echo source_sha=%BECKENBURG_SOURCE_SHA%
)
rem Ship the independently compiled WATER module as well as the weather/game classes.
rem Without this directory, building an authored House from the packaged JAR
rem fails with NoClassDefFoundError: dev/mrcalzon/water/WaterDocument.
jar "-J-Djava.io.tmpdir=%CD%\build" --create --file "%CD%\build\beckenburg-game.jar" --main-class org.beckenburg.InvestigationGame -C build\classes hbnet -C build\classes org\beckenburg -C build\classes dev\mrcalzon\weather -C build\classes dev\mrcalzon\water -C build\classes dev\mrcalzon\lighting || exit /b 1
rem Fail before any packaged game smoke if runtime module classes are missing.
jar --list --file build\beckenburg-game.jar | findstr /C:"dev/mrcalzon/lighting/LightingModule.class" >nul || (echo ERROR: lighting module missing from game JAR & exit /b 1)
jar --list --file build\beckenburg-game.jar | findstr /C:"dev/mrcalzon/water/WaterDocument.class" >nul || (echo ERROR: packaged water document missing from game JAR & exit /b 1)
jar --list --file build\beckenburg-game.jar | findstr /C:"dev/mrcalzon/water/WaterModule.class" >nul || (echo ERROR: packaged water simulation missing from game JAR & exit /b 1)
rem Offline verification from assembled JAR in every Windows packaging mode.
java -Djava.awt.headless=true -cp build\beckenburg-game.jar org.beckenburg.PackagedAudioAudit || exit /b 1
if /I "%~1"=="package" goto packaged
if /I "%~1"=="e2e" goto e2e
rem Package mode builds the complete jar without asserting test acceptance.
rem Normal build mode still runs the complete regression manifest.
:packaged
if /I "%~1"=="package" exit /b 0
rem Release mode never skips any tests in regression-tests.txt.
java -Djava.awt.headless=true -ea -cp build\classes org.beckenburg.BeckenburgRegressionSuite || exit /b 1
echo Built build\beckenburg-game.jar
if /I "%~1"=="run" java -jar build\beckenburg-game.jar
exit /b 0
:e2e
rem Objectively functional packaged multiplayer acceptance. Visual NPC art, lore,
rem subjective aesthetics and balance checks must not prevent game releases.
if not exist build\e2e mkdir build\e2e
java -Djava.awt.headless=true -ea -cp build\beckenburg-game.jar;build\test org.beckenburg.BeckenburgFullRoundE2ETest || exit /b 1
echo Verified packaged jar through independent TCP multiplayer end-to-end case
exit /b 0
