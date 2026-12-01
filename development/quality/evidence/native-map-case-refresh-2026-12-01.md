# Native map case refresh — resumed 2026-12-01

Base: `cad0f82176d732062fd0095c98c8c9e0b3eb458d`. First replay [run 45942290712](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/45942290712), artifact [15174071087](https://github.com/mrcalzon02/The-Beckenburg-Project/actions/runs/45942290712/artifacts/15174071087). Archive SHA-256: `073fcc423431ea9472543d3c6d27b644c97f4d8530b3408c3f4170aca8602058` (Actions upload log). Packaged JAR SHA-256: `65096664ed868eebff618b8370ef5526a76eb85216b8a79cae76c4335f6b64f2`.

All six review programs compiled and all six packaged HCS2 entries matched their committed source bytes. None settled successfully in this run; preserve the failures, not an acceptance claim.

| Map | Last proved activity | First unresolved failure |
|---|---|---|
| Red Mesa | Both terrace flights, ward, three refuges | Result timeout after accepted absolution |
| Northwatch | Reached first fitted-door operation | Missing ACCEPT interaction for door 845; reason unestablished |
| Blackwater | Three refuges, switchbacks, ward, lower valve installation | Result timeout after accepted cleansing |
| Mourning Marsh | Levee stair, ward, three refuges | Result timeout after accepted absolution |
| Gallows | Van route, operating signal door, UV, ward, generator and breaker, refuge | Result timeout after accepted absolution |
| Greywater | Gallery stair, UV, ward, cold-store refuge | Generator restart did not restore full supply; actual breaker state not captured |

Four expired probes used 15-second result waits although current normal host rites require 1,050 ticks for absolution, 750 for cleansing and 900 for banishment at the ordinary 100 ms tick. The new shared helper reads actual configured ticks/host period and requires the real outcome on all three peers. No game timing change. Greywater's source restart assertion incorrectly conflated source and breaker; the latter may legitimately trip through GhostElectrical. New checks distinguish source, operate an already-tripped panel if needed, then physically verify an off/on cycle with the witness. This is a corrected diagnostic, not proof the historical Greywater failure was a haunt. Northwatch gets a bounded longer transaction wait and frame tail to reveal failures, not a geometry or network fix.

Partial receipts are preserved even on exception. All successful settlements still require exact runtime collision SHA-256, actual result and payout. All map completion, editor parity, construction and headed visual review remain open. Follow-up workflow is development-only; no installer release is requested for these probes.
