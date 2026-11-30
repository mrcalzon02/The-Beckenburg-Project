# Blackthorn Manor native runtime review

`-Dbeckenburg.review.mansionNative=true` selects the measured Blackthorn Manor for ordinary Solo and LAN. Put the property before `-jar`. Default play and existing Manor editor saves use their legacy coordinate system.

The runtime mounts the [measured interior stair-landing export](../interior-stair-landing-pass/mansion/construction.md) and the [11 verified door fits](../blackthorn-fitted-door-pass/). The [source manifest](source-hashes.tsv) pins all packaged resource bytes. Fifty measured volumes retain 15 stable mission owners, with 39 volumes assigned to the search program and 11 context volumes excluded from mission ownership. The separate [context threshold checks](context-routes.tsv) record both sides of each of ten surveyed closures and show where the measured source blocks body, sight, and thrown-object transit. The garden spawn and Absolution keep their authored X/Z at `(14, 14)` and stand on actual surveyed terrain at Y `0.2055695503950119` m. The canonical van sits at `(28, 0, 71)` and faces `−π/2`.

The [archive receipt](receipt.json) records actual movement from the van to the foyer, the great stair and the three service flights in both directions while standing and crouching. All 15 spawn anchors, three rites and 11 doors passed their structural checks. Three local TCP peers joined the ordinary mission. The hunter exited the rotated cargo ramp, followed the forecourt, operated both the foyer and great-stair doors and produced an observed EMF reading. The [forecourt capture](../captures/mansion-runtime-review/blackthorn-native-arrival.png) is an unmodified software frame from the supported entry path. The standard Windows package repeated the review with identical native resources, case output, context checks and capture. Both kitchen texture entries match their authored source files byte for byte.

```powershell
python tools/build_mansion_runtime.py --check
python tools/verify_mansion_runtime.py --jar build/beckenburg-game.jar --output build/blackthorn-package-proof
```

Mounted electrical fixtures, refuge fittings, a settled full investigation, and the [kitchen material bake](../blackthorn-kitchen-floor-pass/) are separate review obligations before default promotion. The packaged electrical schedule remains empty at this checkpoint.
