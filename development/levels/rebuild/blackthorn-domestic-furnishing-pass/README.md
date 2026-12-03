# Blackthorn breakfast, ballroom, bedrooms, and archive

Set `-Dbeckenburg.review.mansionDomesticFurnishings=true` before `-jar` for the cumulative Blackthorn review in Solo or LAN.

The breakfast room has four chairs facing a shared table and serving crockery, with the sideboard facing its work aisle. Four ballroom sofas face the dance floor and sit clear of the hall and garden crossings. Two side tables are reachable between the sofa pairs. The chandelier sits against five measured ceiling bearings at 7.04 m. [Breakfast room](../captures/blackthorn-domestic-furnishing-pass/breakfast-fitted.png) · [Ballroom seating](../captures/blackthorn-domestic-furnishing-pass/ballroom-north-fitted.png) · [Chandelier](../captures/blackthorn-domestic-furnishing-pass/ballroom-ceiling-fitted.png)

The guest bedroom has a dressed double bed with clear access from both sides, a bedside drawer and a wardrobe opening into the room. Staff bedrooms A and B each have two beds. The estate archive has three reachable filing cabinets and a seated indexing desk. The exported model confirms that the new pillows sit against their headboards and the indexing chair faces the desk's knee opening. [Guest bedroom](../captures/blackthorn-domestic-furnishing-pass/guest-bedroom-fitted.png) · [Staff bedroom B](../captures/blackthorn-domestic-furnishing-pass/staff-bedroom-fitted.png) · [Archive](../captures/blackthorn-domestic-furnishing-pass/archive-fitted.png) · [Placement and readback evidence](placements.json)

The packet keeps 705 prior collision components and the room, door, and electrical schedules. The audit covers ten original links and fifteen work approaches in both directions and postures. It also checks the garden leaf in both states, the separate cabinet and bedside working faces, and 99 usable points on the clear ballroom floor. [Room and route checks](blackthorn-domestic-checks.tsv)

The standard Windows JAR `0b55395b07fbac2af56ba2cd1bf01259ed2f28bb2879a230a1648609a63c2e9a` mounted network revision `e6e77a1bb7000c5d6a92125d5bf2e47bec11a0d274547e1bb2ade8e212f462f0-6e2ecec40bd327dc`. The named source passed all eleven fitted leaves, fifteen supported spawns, and three rites. Three LAN peers shared the native scene, reached the breakfast table, observed ballroom EMF, and completed Banishment for 479 credits and 146 XP. [Packaged Solo and TCP case](case.tsv)

```powershell
blender --background --factory-startup --disable-autoexec --python-exit-code 6 --python tools/build_blackthorn_domestic_furnishings.py -- --output build/blackthorn-domestic-room-review/reproduction
```
