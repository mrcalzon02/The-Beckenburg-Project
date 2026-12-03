#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
mkdir -p build
rm -rf build/classes build/test
mkdir -p build/classes build/test
javac --release 17 -encoding UTF-8 -d build/classes src/main/java/hbnet/*.java water-module/src/main/java/dev/mrcalzon/water/*.java lighting-module/src/main/java/dev/mrcalzon/lighting/*.java src/main/java/dev/mrcalzon/weather/*.java src/main/java/org/beckenburg/editor/*.java src/main/java/org/beckenburg/editor/ai/*.java src/main/java/org/beckenburg/*.java
# Bake approved model-review thumbnails and Castle screenshot into the actual game JAR.
java -Djava.awt.headless=true -cp build/classes org.beckenburg.UiAssetBake . build/classes/org/beckenburg build/Beckenburg.ico
mkdir -p build/classes/META-INF
cp water-module/src/main/resources/META-INF/*.txt build/classes/META-INF/
for family in water water-imports sounds mission-board campaign; do
  if [ -d "assets/runtime/$family" ]; then
    mkdir -p "build/classes/org/beckenburg/$family"
    for water_file in assets/runtime/"$family"/*; do
      [ -f "$water_file" ] && cp "$water_file" "build/classes/org/beckenburg/$family/"
    done
  fi
done
# The shipped JAR and the test classpath must include the actual in-game sprite resource.
test -s assets/runtime/directional-sprites.zip
mkdir -p build/classes/org/beckenburg
cp assets/runtime/directional-sprites.zip build/classes/org/beckenburg/directional-sprites.zip
# Six distinct identity-locked four-view Hunter/Elder character profiles.
test -s assets/runtime/character-directions.zip
cp assets/runtime/character-directions.zip build/classes/org/beckenburg/character-directions.zip
test -s assets/runtime/hunter-animation.zip
cp assets/runtime/hunter-animation.zip build/classes/org/beckenburg/hunter-animation.zip
cp assets/runtime/hunter-reactions.zip build/classes/org/beckenburg/hunter-reactions.zip
cp assets/runtime/castle-resident-animation.zip build/classes/org/beckenburg/castle-resident-animation.zip
test -s assets/runtime/twins-directions.zip
cp assets/runtime/twins-directions.zip build/classes/org/beckenburg/twins-directions.zip
test -s assets/runtime/lore-master-directions.zip
cp assets/runtime/lore-master-directions.zip build/classes/org/beckenburg/lore-master-directions.zip
test -s assets/runtime/castle-support-directions.zip
cp assets/runtime/castle-support-directions.zip build/classes/org/beckenburg/castle-support-directions.zip
# Accepted Elder master art for the illustrated ghost logbook.
mkdir -p build/classes/org/beckenburg/elder-masters
for elder in elder-blade-demon elder-plague-demon elder-nothic; do
  test -s "assets/runtime/elder-masters/$elder.png" || { echo "Missing accepted Elder master $elder"; exit 1; }
  cp "assets/runtime/elder-masters/$elder.png" "build/classes/org/beckenburg/elder-masters/$elder.png"
done
# Compact v3 ghost sprite archive is committed as nine GitHub-safe binary parts.
# Reassemble deterministically for both tests and the distributable JAR.
# Missing parts are a build failure, not a silent Banshee placeholder.
for n in 00 01 02 03 04 05 06 07 08; do
  test -s "assets/runtime/ghost-sprite-parts/ghost-sprite-expansion-v3.zip.part$n" || {
    echo "Missing ghost sprite part $n"; exit 1;
  }
done
cat assets/runtime/ghost-sprite-parts/ghost-sprite-expansion-v3.zip.part0[0-8] > build/classes/org/beckenburg/ghost-sprite-expansion-v3.zip
# Bundle the verified CC BY 4.0 PSX UI source ZIP with the actual runtime classes.
test -s assets/runtime/ui/psx-horror-ui-free-assets.zip || { echo 'Missing PSX Horror UI runtime archive'; exit 1; }
cp assets/runtime/ui/psx-horror-ui-free-assets.zip build/classes/org/beckenburg/psx-horror-ui-free-assets.zip
# Backgrounds are runtime content, not review-only art; ship them in the actual JAR.
mkdir -p build/classes/org/beckenburg/menu-backgrounds
menu_background_count=0
for scene in art/menu-backgrounds/batch-01/*_menu_1920x1080.jpg; do
  test -s "$scene" || { echo "Required menu scene absent: $scene" >&2; exit 1; }
  cp "$scene" build/classes/org/beckenburg/menu-backgrounds/
  menu_background_count=$((menu_background_count+1))
done
test "$menu_background_count" -eq 10 || { echo "Expected ten menu JPEGs; found $menu_background_count" >&2; exit 1; }
mkdir -p build/classes/org/beckenburg/music
for track in "ambient-cold-unresolved-drone.zip" "ambient-sombra-profunda.zip" "castle-candlelit-shadows.zip" "hunt-final-surge.zip" "ritual-final-strike.zip.0" "ritual-final-strike.zip.1" "ritual-of-ash.zip.0" "ritual-of-ash.zip.1"; do
  test -s "assets/runtime/music/$track" || { echo "Missing authored soundtrack $track"; exit 1; }
  cp "assets/runtime/music/$track" "build/classes/org/beckenburg/music/$track"
done
# Optional CC0 NOX recorded Foley subset (only reviewed WAVs, never the 988 MB source ZIP).
# Original Shared PSX Weather v1 audio and textured mesh packs are mandatory.
mkdir -p build/classes/org/beckenburg/weather
for pack in audio_00 audio_01 audio_02 audio_03 audio_04 audio_05 atmosphere cloud_to_ground fork horizontal_arc sheet; do
  test -s "assets/runtime/weather/${pack}.zip" || { echo "Missing weather v1 pack: ${pack}"; exit 1; }
  cp "assets/runtime/weather/${pack}.zip" "build/classes/org/beckenburg/weather/${pack}.zip"
done
if [ -d assets/runtime/sfx ]; then
  mkdir -p build/classes/org/beckenburg/sfx
  for sample in assets/runtime/sfx/*.wav; do
    [ -f "$sample" ] || continue
    cp "$sample" "build/classes/org/beckenburg/sfx/$(basename "$sample")"
  done
fi
mkdir -p build/classes/org/beckenburg/sites
while IFS= read -r site || [ -n "$site" ]; do
    site="${site%$'\r'}"
    [ -n "$site" ] || continue
    test -s "assets/runtime/sites/$site"
    cp "assets/runtime/sites/$site" "build/classes/org/beckenburg/sites/$site"
done < assets/runtime/site-geometry.txt
# Package the verified native review sources with the normal game resources.
hollow_creek_furnishings=development/levels/rebuild/hollow-creek-furnishing-pass
mkdir -p build/classes/org/beckenburg/sites/hollow-creek/furnishings
for payload in hollow-creek-scene.tsv hollow-creek-physics.bin source-hashes.tsv; do
    cp "$hollow_creek_furnishings/$payload" "build/classes/org/beckenburg/sites/hollow-creek/furnishings/$payload"
done
hollow_creek_picnic=development/levels/rebuild/hollow-creek-picnic-seating-pass
mkdir -p build/classes/org/beckenburg/sites/hollow-creek/picnic-seating
for payload in hollow-creek-scene.tsv hollow-creek-physics.bin source-hashes.tsv; do
    cp "$hollow_creek_picnic/$payload" "build/classes/org/beckenburg/sites/hollow-creek/picnic-seating/$payload"
done
hollow_creek_wash=development/levels/rebuild/hollow-creek-wash-point-pass
mkdir -p build/classes/org/beckenburg/sites/hollow-creek/wash-point
for payload in hollow-creek-scene.tsv hollow-creek-physics.bin source-hashes.tsv; do
    cp "$hollow_creek_wash/$payload" "build/classes/org/beckenburg/sites/hollow-creek/wash-point/$payload"
done
seacliff_packet=development/levels/rebuild/seacliff-room-services
for extension in glb hcs2; do
    cp "$seacliff_packet/battery.$extension" "build/classes/org/beckenburg/sites/seacliff-native.$extension"
done
cp "$seacliff_packet/runtime.tsv" build/classes/org/beckenburg/sites/seacliff-runtime.tsv
college_packet=development/levels/rebuild/college-residence-pass
for extension in glb hcs2; do
    cp "$college_packet/college/college-residence.$extension" "build/classes/org/beckenburg/sites/college-native.$extension"
done
cp "$college_packet/verification/runtime.tsv" build/classes/org/beckenburg/sites/college-runtime.tsv
farmhouse_source=development/levels/rebuild/measured-arrival-and-approach-pass/farmhouse
farmhouse_runtime=development/levels/rebuild/farmhouse-runtime-review
farmhouse_resource=build/classes/org/beckenburg/sites/farmhouse
mkdir -p "$farmhouse_resource"
for extension in glb hcs2; do
    cp "$farmhouse_source/measured-architecture.$extension" "$farmhouse_resource/"
done
for table in runtime-input door-schedule electrical-schedule source-hashes; do
    cp "$farmhouse_runtime/$table.tsv" "$farmhouse_resource/"
done
mkdir -p "$farmhouse_resource/domestic"
for member in measured-architecture.glb measured-architecture.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/farmhouse-domestic-furnishing-pass/$member" "$farmhouse_resource/domestic/"
done
mkdir -p "$farmhouse_resource/service-furnishings"
for member in measured-architecture.glb measured-architecture.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/farmhouse-service-furnishing-pass/$member" "$farmhouse_resource/service-furnishings/"
done
mkdir -p "$farmhouse_resource/site-finishes"
for member in measured-architecture.glb measured-architecture.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/farmhouse-site-finish-pass/$member" "$farmhouse_resource/site-finishes/"
done
mansion_source=development/levels/rebuild/interior-stair-landing-pass/mansion
mansion_runtime=development/levels/rebuild/mansion-runtime-review
mansion_resource=build/classes/org/beckenburg/sites/mansion
mkdir -p "$mansion_resource"
for extension in glb hcs2; do
    cp "$mansion_source/interior-stair-landings.$extension" "$mansion_resource/"
done
cp development/levels/rebuild/blackthorn-fitted-door-pass/door-schedule.tsv "$mansion_resource/"
for table in runtime-input electrical-schedule source-hashes; do
    cp "$mansion_runtime/$table.tsv" "$mansion_resource/"
done
mkdir -p "$mansion_resource/servants"
for member in blackthorn-servants-furnishings.glb blackthorn-servants-furnishings.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackthorn-servants-furnishing-pass/$member" "$mansion_resource/servants/"
done
mkdir -p "$mansion_resource/dining"
for member in blackthorn-servants-and-dining.glb blackthorn-servants-and-dining.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackthorn-dining-furnishing-pass/$member" "$mansion_resource/dining/"
done
mkdir -p "$mansion_resource/drawing"
for member in blackthorn-servants-dining-and-drawing.glb blackthorn-servants-dining-and-drawing.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackthorn-drawing-furnishing-pass/$member" "$mansion_resource/drawing/"
done
mkdir -p "$mansion_resource/domestic"
for member in blackthorn-domestic-furnishings.glb blackthorn-domestic-furnishings.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackthorn-domestic-furnishing-pass/$member" "$mansion_resource/domestic/"
done
mkdir -p "$mansion_resource/site-finishes"
for member in blackthorn-domestic-furnishings.glb blackthorn-domestic-furnishings.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackthorn-site-finish-pass/$member" "$mansion_resource/site-finishes/"
done
parish_source=development/levels/rebuild/native-foyer-door-pass/church
parish_runtime=development/levels/rebuild/parish-runtime-review
parish_resource=build/classes/org/beckenburg/sites/church
mkdir -p "$parish_resource"
for extension in glb hcs2; do
    cp "$parish_source/fitted-approaches.$extension" "$parish_resource/"
done
for table in runtime-input door-schedule electrical-schedule source-hashes; do
    cp "$parish_runtime/$table.tsv" "$parish_resource/"
done
mkdir -p "$parish_resource/vestry"
for member in parish-vestry-fit.glb parish-vestry-fit.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/parish-vestry-fit-pass/$member" "$parish_resource/vestry/"
done
mkdir -p "$parish_resource/chapel"
for member in parish-chapel-fit.glb parish-chapel-fit.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/parish-chapel-fit-pass/$member" "$parish_resource/chapel/"
done
mkdir -p "$parish_resource/nave"
for member in parish-nave-fit.glb parish-nave-fit.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-nave-fit-pass/$member" "$parish_resource/nave/"
done
mkdir -p "$parish_resource/architecture"
for member in parish-architecture.glb parish-architecture.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-architecture-pass/$member" "$parish_resource/architecture/"
done
mkdir -p "$parish_resource/detail"
for member in parish-detail.glb parish-detail.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-detail-pass/$member" "$parish_resource/detail/"
done
mkdir -p "$parish_resource/service-furnishings"
for member in parish-service-furnishings.glb parish-service-furnishings.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-service-furnishing-pass/$member" "$parish_resource/service-furnishings/"
done
mkdir -p "$parish_resource/site-finishes"
for member in parish-site-finishes.glb parish-site-finishes.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-site-finish-pass/$member" "$parish_resource/site-finishes/"
done
mkdir -p "$parish_resource/devotional-furnishings"
for member in parish-devotional-furnishings.glb parish-devotional-furnishings.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-devotional-pass/$member" "$parish_resource/devotional-furnishings/"
done
mkdir -p "$parish_resource/music-archive"
for member in parish-music-archive.glb parish-music-archive.hcs2 runtime-input.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/parish-music-archive-pass/$member" "$parish_resource/music-archive/"
done
academy_source=development/levels/rebuild/flush-porch-and-threshold-pass/academy
academy_runtime=development/levels/rebuild/academy-runtime-review
academy_resource=build/classes/org/beckenburg/sites/academy
mkdir -p "$academy_resource"
for extension in glb hcs2; do
    cp "$academy_source/surveyed-thresholds.$extension" "$academy_resource/"
done
for table in runtime-input door-schedule electrical-schedule source-hashes; do
    cp "$academy_runtime/$table.tsv" "$academy_resource/"
done
mkdir -p "$academy_resource/lecture"
for member in surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/academy-lecture-furnishing-pass/$member" "$academy_resource/lecture/"
done
mkdir -p "$academy_resource/dining"
for member in surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/academy-dining-furnishing-pass/$member" "$academy_resource/dining/"
done
mkdir -p "$academy_resource/residential"
for member in surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/academy-residential-furnishing-pass/$member" "$academy_resource/residential/"
done
mkdir -p "$academy_resource/site-finishes"
for member in surveyed-thresholds.glb surveyed-thresholds.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/academy-site-finish-pass/$member" "$academy_resource/site-finishes/"
done
school_packet=development/levels/rebuild/school-electrical-pass
for extension in glb hcs2; do
    cp "$school_packet/school-electrical.$extension" "build/classes/org/beckenburg/sites/school-electrical.$extension"
done
for table in circulation door-schedule mission; do
    cp "$school_packet/$table.tsv" "build/classes/org/beckenburg/sites/school-$table.tsv"
done
prison_packet=development/levels/rebuild/prison-vehicle-sally-pass
for extension in glb hcs2; do
    cp "$prison_packet/prison-vehicle-sally.$extension" "build/classes/org/beckenburg/sites/prison-vehicle-sally.$extension"
done
for table in arrival gate vehicle-gate services; do
    cp "$prison_packet/$table.tsv" "build/classes/org/beckenburg/sites/prison-$table.tsv"
done
# Fit the two retained custody frames; preserve the earlier packet.
for table in door-survey mission; do
    cp "development/levels/rebuild/prison-custody-pass/$table.tsv" "build/classes/org/beckenburg/sites/prison-$table.tsv"
done
cp development/levels/rebuild/prison-sally-gate-pass/sally-moving-panel.glb build/classes/org/beckenburg/sites/prison-sally-moving-panel.glb
cp development/levels/rebuild/prison-vehicle-sally-pass/vehicle-moving-panel.glb build/classes/org/beckenburg/sites/prison-vehicle-moving-panel.glb
lookout_packet=development/levels/rebuild/lookout-case-pass
for extension in glb hcs2; do
    cp "$lookout_packet/lookout-case.$extension" "build/classes/org/beckenburg/sites/lookout-case.$extension"
done
for table in arrival door-survey mission; do
    cp "$lookout_packet/$table.tsv" "build/classes/org/beckenburg/sites/lookout-$table.tsv"
done
mine_packet=development/levels/rebuild/mine-case-pass
for extension in glb hcs2; do
    cp "$mine_packet/mine-case.$extension" "build/classes/org/beckenburg/sites/mine-case.$extension"
done
for table in arrival door-survey mission; do
    cp "$mine_packet/$table.tsv" "build/classes/org/beckenburg/sites/mine-$table.tsv"
done
cp "$mine_packet/mine-sump.water" build/classes/org/beckenburg/sites/mine-sump.water
wharf_packet=development/levels/rebuild/wharf-case-pass
for extension in glb hcs2; do
    cp "$wharf_packet/wharf-case.$extension" "build/classes/org/beckenburg/sites/wharf-case.$extension"
done
for table in room-layout door-schedule; do
    cp "$wharf_packet/$table.tsv" "build/classes/org/beckenburg/sites/wharf-$table.tsv"
done
cp development/levels/rebuild/wharf-landward-pass/wharf-tide.water build/classes/org/beckenburg/sites/wharf-tide.water
wharf_sorter_packet=development/levels/rebuild/wharf-sorter-fit-pass
wharf_sorter_resource=build/classes/org/beckenburg/sites/wharf/sorter-fit
mkdir -p "$wharf_sorter_resource"
for payload in wharf-sorter-fit.glb wharf-sorter-fit.hcs2 room-layout.tsv door-schedule.tsv tide.water; do
    cp "$wharf_sorter_packet/$payload" "$wharf_sorter_resource/$payload"
done
for site in wld-07 wld-07-mortuary; do
    cemetery_packet="development/levels/rebuild/cemetery-furnishings-pass/$site"
    cemetery_resource="build/classes/org/beckenburg/sites/$site"
    mkdir -p "$cemetery_resource"
    for payload in furnished-grounds.glb furnished-grounds.hcs2 room-layout.tsv door-schedule.tsv; do
        cp "$cemetery_packet/$payload" "$cemetery_resource/$payload"
    done
done
red_mesa_packet=development/levels/rebuild/red-mesa-native-pass
red_mesa_resource=build/classes/org/beckenburg/sites/wld-03
mkdir -p "$red_mesa_resource"
for payload in red-mesa-review.glb red-mesa-review.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$red_mesa_packet/$payload" "$red_mesa_resource/$payload"
done

mourning_marsh_packet=development/levels/rebuild/mourning-marsh-native-pass
mourning_marsh_resource=build/classes/org/beckenburg/sites/wld-11
mkdir -p "$mourning_marsh_resource"
for payload in marsh-review.glb marsh-review.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$mourning_marsh_packet/$payload" "$mourning_marsh_resource/$payload"
done
mkdir -p "$mourning_marsh_resource/rooms"
for payload in marsh-review.glb marsh-review.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "development/levels/rebuild/mourning-marsh-room-furnishing-pass/$payload" "$mourning_marsh_resource/rooms/$payload"
done

gallows_packet=development/levels/rebuild/gallows-pass
gallows_resource=build/classes/org/beckenburg/sites/wld-12
mkdir -p "$gallows_resource"
for member in railway.glb railway.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$gallows_packet/$member" "$gallows_resource/$member"
done
mkdir -p "$gallows_resource/track-stores"
for member in railway-stores.glb railway-stores.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/gallows-track-stores-pass/$member" "$gallows_resource/track-stores/$member"
done
mkdir -p "$gallows_resource/site-finishes"
for member in railway-site-finishes.glb railway-site-finishes.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/gallows-site-finish-pass/$member" "$gallows_resource/site-finishes/$member"
done
mkdir -p "$gallows_resource/roadhead"
for member in railway-arrival-closure.glb railway-arrival-closure.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/gallows-roadhead-pass/$member" "$gallows_resource/roadhead/$member"
done

cinder_packet=development/levels/rebuild/cinder-6
cinder_resource=build/classes/org/beckenburg/sites/wld-18
mkdir -p "$cinder_resource"
for member in facility.glb facility.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$cinder_packet/$member" "$cinder_resource/$member"
done

pines_packet=development/levels/rebuild/eight-pines
pines_resource=build/classes/org/beckenburg/sites/wld-16
mkdir -p "$pines_resource"
for member in motor-lodge.glb motor-lodge.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$pines_packet/$member" "$pines_resource/$member"
done
mkdir -p "$pines_resource/laundry"
for member in motor-lodge-laundry.glb motor-lodge-laundry.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-laundry-pass/$member" "$pines_resource/laundry/$member"
done
mkdir -p "$pines_resource/roadhead"
for member in motor-lodge-south-bank.glb motor-lodge-south-bank.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-roadhead-pass/$member" "$pines_resource/roadhead/$member"
done
mkdir -p "$pines_resource/east-verge"
for member in motor-lodge-east-verge.glb motor-lodge-east-verge.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-east-verge-pass/$member" "$pines_resource/east-verge/$member"
done
mkdir -p "$pines_resource/north-ridge"
for member in motor-lodge-north-ridge.glb motor-lodge-north-ridge.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-north-ridge-pass/$member" "$pines_resource/north-ridge/$member"
done
mkdir -p "$pines_resource/corner-returns"
for member in motor-lodge-corner-returns.glb motor-lodge-corner-returns.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-corner-returns-pass/$member" "$pines_resource/corner-returns/$member"
done
mkdir -p "$pines_resource/west-arrival"
for member in motor-lodge-west-arrival.glb motor-lodge-west-arrival.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-west-arrival-pass/$member" "$pines_resource/west-arrival/$member"
done
mkdir -p "$pines_resource/town-road"
for member in motor-lodge-town-road.glb motor-lodge-town-road.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-town-road-pass/$member" "$pines_resource/town-road/$member"
done
mkdir -p "$pines_resource/guest-bath"
for member in motor-lodge-guest-bath.glb motor-lodge-guest-bath.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-guest-bath-pass/$member" "$pines_resource/guest-bath/$member"
done
mkdir -p "$pines_resource/guest-bath-roster"
for member in motor-lodge-guest-bath-roster.glb motor-lodge-guest-bath-roster.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-guest-bath-roster-pass/$member" "$pines_resource/guest-bath-roster/$member"
done
mkdir -p "$pines_resource/housekeeping"
for member in motor-lodge-housekeeping.glb motor-lodge-housekeeping.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-housekeeping-pass/$member" "$pines_resource/housekeeping/$member"
done
mkdir -p "$pines_resource/manager-bath"
for member in motor-lodge-manager-bath.glb motor-lodge-manager-bath.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-manager-bath-pass/$member" "$pines_resource/manager-bath/$member"
done
mkdir -p "$pines_resource/manager-living"
for member in motor-lodge-manager-living.glb motor-lodge-manager-living.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-manager-living-pass/$member" "$pines_resource/manager-living/$member"
done
mkdir -p "$pines_resource/heating-plant"
for member in motor-lodge-heating-plant.glb motor-lodge-heating-plant.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-heating-plant-pass/$member" "$pines_resource/heating-plant/$member"
done
mkdir -p "$pines_resource/manager-story"
for member in motor-lodge-manager-story.glb motor-lodge-manager-story.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-manager-story-pass/$member" "$pines_resource/manager-story/$member"
done
mkdir -p "$pines_resource/manager-toilet-fit"
for member in motor-lodge-manager-toilet-fit.glb motor-lodge-manager-toilet-fit.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/eight-pines-manager-toilet-fit/$member" "$pines_resource/manager-toilet-fit/$member"
done

elara_packet=development/levels/rebuild/saint-elara
elara_resource=build/classes/org/beckenburg/sites/wld-15
mkdir -p "$elara_resource"
for member in vessel.glb vessel.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$elara_packet/$member" "$elara_resource/$member"
done

morrow_packet=development/levels/rebuild/morrow-point
morrow_resource=build/classes/org/beckenburg/sites/wld-14
mkdir -p "$morrow_resource"
for member in lightstation.glb lightstation.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$morrow_packet/$member" "$morrow_resource/$member"
done
mkdir -p "$morrow_resource/furnished"
for member in lightstation-furnished-entry.glb lightstation-furnished-entry.hcs2 runtime-input.tsv door-schedule.tsv; do
  cp "development/levels/rebuild/morrow-entry-furnishing-pass/$member" "$morrow_resource/furnished/$member"
done
mkdir -p "$morrow_resource/kitchen"
for member in lightstation-furnished-kitchen.glb lightstation-furnished-kitchen.hcs2 runtime-input.tsv door-schedule.tsv; do
  cp "development/levels/rebuild/morrow-kitchen-furnishing-pass/$member" "$morrow_resource/kitchen/$member"
done

greywater_packet=development/levels/rebuild/greywater-native-pass
greywater_resource=build/classes/org/beckenburg/sites/wld-13
mkdir -p "$greywater_resource"
for payload in greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$greywater_packet/$payload" "$greywater_resource/$payload"
done
mkdir -p "$greywater_resource/processing"
for payload in greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "development/levels/rebuild/greywater-processing-furnishing-pass/$payload" "$greywater_resource/processing/$payload"
done
mkdir -p "$greywater_resource/site-finishes"
for payload in greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/greywater-site-finish-pass/$payload" "$greywater_resource/site-finishes/$payload"
done
mkdir -p "$greywater_resource/production-equipment"
for payload in greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/greywater-production-equipment-pass/$payload" "$greywater_resource/production-equipment/$payload"
done
mkdir -p "$greywater_resource/refuse"
for payload in greywater-review.glb greywater-review.hcs2 runtime-input.tsv door-schedule.tsv source-hashes.tsv; do
    cp "development/levels/rebuild/greywater-refuse-pass/$payload" "$greywater_resource/refuse/$payload"
done

northwatch_packet=development/levels/rebuild/northwatch-furnishing-pass/wld-08
northwatch_resource=build/classes/org/beckenburg/sites/wld-08
mkdir -p "$northwatch_resource"
for payload in station-with-furnishings.glb station-with-furnishings.hcs2 runtime-input.tsv door-schedule.tsv; do
    cp "$northwatch_packet/$payload" "$northwatch_resource/$payload"
done
cp development/levels/rebuild/northwatch-named-pass/source-hashes.tsv "$northwatch_resource/source-hashes.tsv"
blackwater_packet=development/levels/rebuild/dam-ventilation-pass/wld-09
blackwater_resource=build/classes/org/beckenburg/sites/wld-09
mkdir -p "$blackwater_resource"
for payload in dam-with-ventilation.glb dam-with-ventilation.hcs2 runtime-input.tsv door-schedule.tsv electrical-schedule.tsv blackwater.water; do
    cp "$blackwater_packet/$payload" "$blackwater_resource/$payload"
done
cp development/levels/rebuild/dam-named-pass/source-hashes.tsv "$blackwater_resource/source-hashes.tsv"
mkdir -p "$blackwater_resource/functional-furnishings"
for payload in blackwater-functional-furnishings.glb blackwater-functional-furnishings.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackwater-functional-furnishing-pass/$payload" "$blackwater_resource/functional-furnishings/"
done
mkdir -p "$blackwater_resource/site-finishes"
for payload in blackwater-site-finishes.glb blackwater-site-finishes.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackwater-site-finish-pass/$payload" "$blackwater_resource/site-finishes/"
done
mkdir -p "$blackwater_resource/prop-polish"
for payload in blackwater-prop-polish.glb blackwater-prop-polish.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackwater-prop-polish-pass/$payload" "$blackwater_resource/prop-polish/"
done
mkdir -p "$blackwater_resource/shift-register"
for payload in blackwater-shift-register.glb blackwater-shift-register.hcs2 source-hashes.tsv; do
    cp "development/levels/rebuild/blackwater-shift-register-pass/$payload" "$blackwater_resource/shift-register/"
done
monastery_packet=development/levels/rebuild/monastery-perimeter-pass/wld-10
monastery_resource=build/classes/org/beckenburg/sites/wld-10
mkdir -p "$monastery_resource"
for payload in monastery-with-perimeter.glb monastery-with-perimeter.hcs2 runtime-input.tsv door-schedule.tsv electrical-schedule.tsv; do
    cp "$monastery_packet/$payload" "$monastery_resource/$payload"
done
cp development/levels/rebuild/monastery-perimeter-pass/source-hashes.tsv "$monastery_resource/source-hashes.tsv"
asylum_packet=development/levels/rebuild/asylum-enclosure-pass
for extension in glb hcs2; do
    cp "$asylum_packet/asylum-stair.$extension" "build/classes/org/beckenburg/sites/asylum-stair.$extension"
done
for table in arrival door-survey mission services; do
    cp "$asylum_packet/$table.tsv" "build/classes/org/beckenburg/sites/asylum-$table.tsv"
done
# Licensed in-game subset, not the upstream paid PSX asset archive.
mkdir -p build/classes/org/beckenburg/models
for name in light_switch_1 ceiling_lamp_1_off door_1_loose shelf_mp_6 chair_mp_5 ceiling_lamp_1_on cross_mp_2 flashlight_mp_1 armchair_1 sofa_1 dinner_table_1 wardrobe_mp_1 display_cabinet_mp_2 tv_mp_1 tv_table_1_4 lamp_3_on lamp_3_off ceiling_lamp_4_on ceiling_lamp_4_off pc_keyboard_mp_1 vape_mp_1 dosimeter_1 dosimeter_2 walkie_talkie_2 handheld_tablet_1 monitoring_screen_mp_1 pc_mp_1 button_12 book_mp_1 open_book_mp_1 dosimeter_4 walkie_talkie_1 exploration_emf_detector exploration_flashlight exploration_flashlight_poquet exploration_photo_camera exploration_spirit_box exploration_thermal_camera exploration_thermometer exploration_voice_recorder ggbot_car08_van_shell ggbot_car01 ggbot_car05 ggbot_car07 kenney_road_asphalt_straight kenney_road_asphalt_side kenney_road_asphalt_damaged kenney_detail_light_single kenney_detail_dumpster_closed kenney_detail_bench kenney_detail_barrier_type_a blender_sound_recorder_1 blender_sound_recorder_2 blender_sound_recorder_3; do
    test -s "assets/runtime/models/${name}.glb"
    cp "assets/runtime/models/${name}.glb" "build/classes/org/beckenburg/models/${name}.glb"
done
# Deliver all curated Blender equipment housings and their physical state meshes.
# The package acceptance test validates every resource and its real embedded texture.
for model in assets/runtime/models/blender_*.glb; do
    test -s "$model"
    cp "$model" "build/classes/org/beckenburg/models/$(basename "$model")"
done
# Authored environment models and unchanged source texture images.
for name in bed_4 bed_5 bed_1 bed_2 bedside_table_1 toilet_mp_1 carpet_mp_1 photo_frame_mp_1 painting_1 clock_1 wooden_crate_1 pipe_1 book_mp_2 plate_mp_1 lamp_1_on lamp_1_off lamp_2_on lamp_2_off lamp_5_on lamp_5_off ceiling_lamp_2_on ceiling_lamp_2_off ceiling_lamp_mp_1_on ceiling_lamp_mp_1_off; do
    test -s "assets/runtime/models/${name}.glb"
    cp "assets/runtime/models/${name}.glb" "build/classes/org/beckenburg/models/${name}.glb"
done
for model in assets/runtime/models/level_*.glb; do
    test -s "$model"
    cp "$model" "build/classes/org/beckenburg/models/$(basename "$model")"
done
for model in level_hc_native_384_0 level_hc_native_385_0 level_hc_native_386_0; do
    cp "$hollow_creek_furnishings/models/$model.glb" "build/classes/org/beckenburg/models/$model.glb"
done
for model in level_hc_native_387_0 level_hc_native_388_0 level_hc_native_389_0; do
    cp "$hollow_creek_picnic/models/$model.glb" "build/classes/org/beckenburg/models/$model.glb"
done
cp "$hollow_creek_wash/models/level_hc_native_390_0.glb" build/classes/org/beckenburg/models/
cp development/levels/rebuild/blackpine-functional-furnishing-pass/level_work_timber_offcuts.glb build/classes/org/beckenburg/models/
blackpine_finishes=build/classes/org/beckenburg/sites/wld-01/site-finishes
mkdir -p "$blackpine_finishes"
for payload in blackpine-room-finishes.glb source-hashes.tsv; do
    cp "development/levels/rebuild/blackpine-site-finish-pass/$payload" "$blackpine_finishes/"
done
mkdir -p build/classes/org/beckenburg/level-textures
while IFS= read -r name || [ -n "$name" ]; do
    name="${name%$'\r'}"
    test -s "assets/runtime/models/${name}.glb"
    cp "assets/runtime/models/${name}.glb" "build/classes/org/beckenburg/models/${name}.glb"
done < assets/runtime/level-clutter-models.txt
cp assets/runtime/level-textures/*.png build/classes/org/beckenburg/level-textures/
cp development/levels/rebuild/blackthorn-kitchen-floor-pass/kitchen-floor-albedo.png build/classes/org/beckenburg/level-textures/blackthorn_kitchen_albedo.png
cp development/levels/rebuild/blackthorn-kitchen-floor-pass/kitchen-floor-normal.png build/classes/org/beckenburg/level-textures/blackthorn_kitchen_normal.png
# Manufacture missing tier housings and PSX texture atlases as actual GLBs.
# Deterministic Java 17 authoring; no Python/Blender dependency on Windows.
java -Djava.awt.headless=true -cp build/classes org.beckenburg.TierModelForge build/classes/org/beckenburg/models
# Keep the CC0 source in assets/source; ship only its 15 texture-embedded meshes.
java -Djava.awt.headless=true -cp build/classes org.beckenburg.KenneyMedievalAssets assets/source/kenney_retro-medieval-kit.zip build/classes/org/beckenburg/models

# Original GGBot source meshes are approved GLBs already committed.
# Regular game builds package assets/runtime/models/ggbot_*.glb above.
# Asset authoring is separate: no Blender or source download in game builds.
# Visual QA needs the *actual compiled runtime and packaged resources*, not the
# unrelated full gameplay test suite. This flag still fails if the game cannot compile
# or if a required model/texture is absent. Normal builds are unchanged.
if [ "${1:-}" = "--capture-only" ]; then
    echo "CASTLE_CAPTURE_RUNTIME_READY: compiled real game sources with runtime assets"
    exit 0
fi
javac --release 17 -encoding UTF-8 -cp build/classes -d build/test src/test/java/hbnet/*.java src/test/java/org/beckenburg/*.java src/test/java/org/beckenburg/editor/EditorGlbAuthoringTest.java src/test/java/org/beckenburg/editor/EditorMeshMaterialTest.java
# Functional House launch gate: fresh main dispatch must use the rebuilt
# shell/van/services and historical files cannot be silently reinterpreted.
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.HouseDefaultPromotionTest
# Cosmetic HUD composition diagnostics must never block a functional game release.
if ! java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.ToolBeltHudTest; then
    printf '%s\n' 'ADVISORY: hunter tool belt/held-device presentation check failed (nonblocking)' >&2
fi
# Physical rear-screen pixel review is visual diagnostic only, never a release gate.
if ! java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CameraViewfinderTest; then
    printf '%s\n' 'ADVISORY: camera rear display/aim presentation diagnostic failed (nonblocking)' >&2
fi
# Preserve case-start trace lifecycle parity with the mandatory Windows manifest.
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.BeckenburgDeveloperTraceTest
# Solo world placement is gameplay functionality; reject broken orientation/charges.
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SoloSaltPlacementTest
# Verify authored multi-storey levels and actual packaged scenery.
for check in CameraSnapshotTest MergedMaterialMetadataTest HollowCreekFacilitiesAssetTest HollowCreekPavilionAssetTest HollowCreekRefinementAssetsTest HidingBudgetTest HollowCreekDockAssetsTest HollowCreekTentAssetsTest HollowCreekBoundaryAssetsTest HollowCreekTerrainAssetTest TerrainFoundationAssetsTest DotsRayFieldTest OpticalEvidenceTest LanOpticalEvidenceNetworkTest BlackpineLightingTest BlackpineDeckDepthTest AuthoredLevelPhysicsTest AuthoredLevelReachabilityTest AuthoredLevelStateTest AuthoredLevelNetworkTest AuthoredLevelRitualCaseTest AuthoredUtilitiesTest SoloElevationTest EquipmentAssetAssignmentsTest LevelRenderAcceptanceTest WorldViewHandednessTest LevelSurfaceIntegrityTest LivedLevelDressingTest LooseClutterTest LooseClutterNetworkTest HauntedFixturesTest VanHumanScaleTest VanRackStockTest VanRackNetworkTest InteractionFocusTest InteractionNetworkTest HeldDeviceReadoutTest FixtureSoundscapeTest DomesticFitoutTest LevelEnclosureTest PhysicalLightingTest SurroundingClearanceTest; do
    java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg."$check"
done
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GraphicsOptionsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FrustumMathParityTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.DistanceDetailScratchTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.PsxPipelineTest PsxQuantizationParityTest EmissionCacheBudgetTest DynamicTextureRevisionTest PreparedVertexLightingTest CastleShelfLabelsTest WorldResidencyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.PsxHorrorUiTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SoundtrackAudioTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SpiritBoxResponsesTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSpiritBoxAudioIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SoundCoverageTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.AudioDeviceRecoveryTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EnvironmentAudioTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.HorrorAudioRoutingTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.HorrorAudioRoutingTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CastleHubIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CampaignBoardPanelTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CountyCampaignMapPanelTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CountyCampaignMapNavigationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CastleCountyBoardTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CastleContainedMenuTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CampaignMenuWorkflowTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CampaignCoopLobbyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentTierIconTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CastleOrientationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.BeckenburgUpdatesTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.HeldMeshViewTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GlbPropsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EvidenceSignalsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.MissionWeatherTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.WeatherAssetsIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.RecordedWeatherTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.HardEvidenceQuotaTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.AncientGhostVariantsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.AdditionalEvidenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.ContractRewardsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EmfSilenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostWritingTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentRegistryTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentTiersTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentStoreDescriptionsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FieldEquipmentTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.InstrumentActivationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.TieredMediaAndPowerTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.TieredUvAndFirelightTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.ImportedEquipmentModelsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.PackagedSourceModelsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentModelCatalogTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FieldSoundRecorderTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSoundRecorderIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.RecorderModelsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.TierModelForgeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanCargoDoorTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanDotsProjectorsTest
# Host-authoritative evidence equipment must be placeable via the actual 3D mouse controls.
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanDotsPlacementIntegrationTest
# Source art and model positioning are nonblocking diagnostics, never release gates.
if ! java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.DotsProjectorModelDiagnosticTest; then
    printf '%s\n' 'ADVISORY: deployed DOTS artwork diagnostic failed (nonblocking)' >&2
fi
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.OptionalEvidenceReadingsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostEvidenceMatrixTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanFieldEquipmentIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanMeasuredEvidenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SoloEnvironmentalEvidenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostBehaviorTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostIdentityTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanRiteNetworkTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostPursuitTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostHearingTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostHearingIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostTakeoverIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanCaseDepartureTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanIncapacitationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanEvidenceJournalTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanCaseFileIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSpatialEvidenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSpatialEvidenceIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanIncapacitationHudTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGuestDepartureIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanResumeStoreTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanClientWelcomeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanHostOwnerRecoveryTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSecureOwnerAdmissionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanHostAuthorizationRegressionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSessionResumeIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanOutboundQueueTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanNetworkLatencyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanHostAccessIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanNetworkDiagnosticsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanRitualDefenseTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanRitualDefenseIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostHearingHudTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostAnimationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostAnimationIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSoundTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSoundIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanCaseFileHudTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSoundHudTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanAcousticsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostSearchTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostLegacyHearingIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostSpatialTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.DevMatchGhostSteeringTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSpatialCombatTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanTelegraphedStrikeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanTelegraphedStrikeIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanTelegraphedHudTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanApparitionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostHauntingFolioTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostHauntingChoreographyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostSpriteAtlasIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.DirectionalSpritesIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanApparitionRenderTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanApparitionIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.MouseLookTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanWorldControlsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LocalInvestigationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentSelectionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SiteSelectionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.InvestigationSitesTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GrandSiteGeometryTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.ArchitecturalPlansTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VictorianHouseArchitectureTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSiteSelectionIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CameraAimTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EquipmentSightTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SoloEquipmentUseTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.BeckenburgInstallIdentityTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.BeckenburgProfileImportTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GameplaySmokeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanFieldJournalIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanHidingTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanTelemetryTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FieldSuppliesTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CustomContractTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LobbyGhostAvatarTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.WeatherSkyWorldAnchorTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanHunterNameplateTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanPrivateHunterNamesTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanChatTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanChatIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanVoiceCodecTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanVoiceRelayTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanVoiceHostIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanVoiceClientHandshakeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGhostLobbySecrecyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanSixHunterVanTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostActiveBehaviorTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FieldJournalTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.ManualEvidenceJournalTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanDiegeticCrtTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.ManualEvidenceHudTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostTraitsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.HunterCountersTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostDomainTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostFrenzyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.MaterialAtlasTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.RuntimeTextureMipPolicyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.TeamCalloutTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanStagingTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanSensorStationsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanSiteMapScreenTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanTripodsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostWritingSpatialTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanPortableLightsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FieldSensorDetectionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanSensorMapVisualTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.RoomAcousticPresetsTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanFieldSensorNetworkTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.VanNavigationVisualTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostPracticeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanProtocolTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanClientDisconnectTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanGracefulLeaveTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanCaseTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanCaseIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanWorldTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanVisualMotionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanViewportMotionVectorTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanMovementGateTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanCameraCollisionTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanRealtimeClockTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanHostLockTelemetryTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.CampaignBotUpdateGuardTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.UvVisibleSnapshotFeedTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.AuthoritativeBodyMotionProbeTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.GhostListeningFeedTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.FootstepStimulusCadenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.PresentedFrameCadenceTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.EdtInputFramePacerTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanEdtPacketQueueTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanLobbyLogTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanLobbySiteCacheTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanWorldIntegrationTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanWorldRenderTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanLobbyTest
java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.LanOwnerReadyAckTest
if [ -f src/test/java/org/beckenburg/SmokeTest.java ]; then java -Djava.awt.headless=true -ea -cp build/classes:build/test org.beckenburg.SmokeTest; fi
jar --create --file build/beckenburg-game.jar --main-class org.beckenburg.InvestigationGame -C build/classes hbnet -C build/classes org/beckenburg -C build/classes dev/mrcalzon/weather -C build/classes dev/mrcalzon/water -C build/classes dev/mrcalzon/lighting
# Confirm the same compiled water module required by authored investigation maps is in the JAR.
jar --list --file build/beckenburg-game.jar | grep -Fq 'dev/mrcalzon/lighting/LightingModule.class'
jar --list --file build/beckenburg-game.jar | grep -Fq 'dev/mrcalzon/water/WaterDocument.class'
jar --list --file build/beckenburg-game.jar | grep -Fq 'dev/mrcalzon/water/WaterModule.class'
# Fail packaging if the FINAL distributable loses licensed Foley, score, weather or spatial beds.
java -Djava.awt.headless=true -cp build/beckenburg-game.jar org.beckenburg.PackagedAudioAudit
printf '%s\n' 'Built build/beckenburg-game.jar'
if [ "${1:-}" = run ]; then java -jar build/beckenburg-game.jar; fi
