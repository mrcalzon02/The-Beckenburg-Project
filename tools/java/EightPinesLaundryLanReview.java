package org.beckenburg;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;
import org.beckenburg.NativeSchoolInteriorReview.Peer;

/** Exercises the fitted laundry and the full Eight Pines investigation over TCP. */
final class EightPinesLaundryLanReview {
    private static final HouseMap.Site SITE=HouseMap.Site.PINES;
    private static final String WASHER="Eight Pines laundry washer 01";
    private static final String REVISION="d420030207fa1263ef6184138a5668acd83b4fb4f3cf1a34a45b038ceaca6728-9397893568f4d284";
    private static final String TOWN_ROAD_REVISION="c313cf0ddfbe4e359d3396af7a7aaf9311b5df2af8daddc292bb7b70f3bf1c34-9397893568f4d284";
    private static final String TOWN_ROAD_COLLISION="9c4d25697726ff83993f03371caa10c37fa3fc712ab86c03d3a572b455c3893a";
    private static final GhostIdentity.Type SPIRIT=GhostIdentity.Type.SPIRIT;
    private static final int RECEPTION=4;
    private static final ManagerWaterFixture KITCHEN_SINK = new ManagerWaterFixture("Eight Pines manager kitchen sink",
            HauntedFixtures.Kind.SINK_KITCHEN, new Vec(12.435, .92, 42.45), new Vec(12.475, 1.13, 42.45));
    private static final ManagerWaterFixture BATH_BASIN = new ManagerWaterFixture("Eight Pines manager bath basin",
            HauntedFixtures.Kind.SINK_BATH, new Vec(10.53, .86, 40.491), new Vec(10.53, 1.07, 40.461));
    private static final String MANAGER_SIDE_TABLE = "Eight Pines manager side table 01";
    private static final double TABLETOP_Y = .6400001645088196;
    private static final StoryProp TRAVELLER_REGISTER = new StoryProp("manager_traveller_register",
            "PINES_MANAGER_TRAVELLER_REGISTER", LooseClutter.Kind.BOOK, 10.57, 49.405, .023, "late 2022");
    private static final StoryProp SHIFT_MUG = new StoryProp("manager_shift_mug", "PINES_MANAGER_SHIFT_MUG",
            LooseClutter.Kind.MUG, 10.815, 49.57, .057, "dried tea");

    private record ManagerWaterFixture(String component, HauntedFixtures.Kind kind, Vec anchor, Vec tap) { }
    private record StoryProp(String receipt, String placement, LooseClutter.Kind kind, double x, double z,
                             double centerAboveTable, String examineCue) { }

    public static void main(String[] args) throws Exception {
        String mode = args.length > 1 ? args[1] : "";
        boolean ordinary = mode.equals("--ordinary");
        boolean fittedOrdinary = ordinary && args.length == 4;
        String signedSelector = switch (mode) {
            case "--north-ridge" -> PinesNativeLevel.NORTH_RIDGE_PROPERTY;
            case "--corner-returns" -> PinesNativeLevel.CORNER_RETURNS_PROPERTY;
            case "--west-arrival" -> PinesNativeLevel.WEST_ARRIVAL_PROPERTY;
            case "--town-road" -> PinesNativeLevel.TOWN_ROAD_PROPERTY;
            case "--guest-bath" -> PinesNativeLevel.GUEST_BATH_PROPERTY;
            case "--guest-bath-roster" -> PinesNativeLevel.GUEST_BATH_ROSTER_PROPERTY;
            case "--housekeeping" -> PinesNativeLevel.HOUSEKEEPING_PROPERTY;
            case "--manager-bath" -> PinesNativeLevel.MANAGER_BATH_PROPERTY;
            case "--manager-living" -> PinesNativeLevel.MANAGER_LIVING_PROPERTY;
            case "--heating-plant" -> PinesNativeLevel.HEATING_PLANT_PROPERTY;
            case "--manager-story" -> PinesNativeLevel.MANAGER_STORY_PROPERTY;
            default -> null;
        };
        boolean signed = signedSelector != null || fittedOrdinary;
        if (args.length < 1 || (signed ? args.length != 4 : args.length > 2))
            throw new IllegalArgumentException("EightPinesLaundryLanReview <receipt.tsv> "
                    + "[--ordinary [<revision> <collision-sha256>] | <roadhead-revision> "
                    + "| --north-ridge <revision> <collision-sha256> "
                    + "| --corner-returns <revision> <collision-sha256> | --west-arrival <revision> <collision-sha256> "
                    + "| --town-road <revision> <collision-sha256> | --guest-bath <revision> <collision-sha256> "
                    + "| --guest-bath-roster <revision> <collision-sha256> | --housekeeping <revision> <collision-sha256> "
                    + "| --manager-bath <revision> <collision-sha256> | --manager-living <revision> <collision-sha256> "
                    + "| --heating-plant <revision> <collision-sha256> | --manager-story <revision> <collision-sha256>]");
        boolean managerStory = fittedOrdinary || mode.equals("--manager-story");
        boolean heatingPlant = mode.equals("--heating-plant") || managerStory;
        boolean managerLiving = mode.equals("--manager-living") || heatingPlant;
        boolean managerBath = mode.equals("--manager-bath") || managerLiving;
        boolean housekeeping = mode.equals("--housekeeping") || managerBath;
        boolean guestBathRoster = mode.equals("--guest-bath-roster") || housekeeping;
        boolean guestBath = mode.equals("--guest-bath") || guestBathRoster;
        boolean townRoad = ordinary || mode.equals("--town-road") || guestBath;
        boolean fittedWestApproach = mode.equals("--west-arrival") || townRoad;
        String expected;
        String expectedCollision=null;
        if(ordinary) {
            require(System.getProperties().stringPropertyNames().stream().noneMatch(name->name.startsWith("beckenburg.review.")),
                    "Launch the ordinary investigation without review properties");
            require(SiteCatalog.playable(SITE),"Eight Pines is absent from ordinary site selection");
            expected=fittedOrdinary?args[2]:TOWN_ROAD_REVISION;
            expectedCollision=fittedOrdinary?args[3]:TOWN_ROAD_COLLISION;
        } else if (signedSelector != null) {
            require(Boolean.getBoolean(signedSelector), "Launch the named review with -D" + signedSelector + "=true");
            expected = args[2];
            expectedCollision = args[3];
        } else {
            boolean roadhead=args.length==2;
            String selector=roadhead?PinesNativeLevel.ROADHEAD_PROPERTY:PinesNativeLevel.LAUNDRY_PROPERTY;
            require(Boolean.getBoolean(selector),"Select the named Eight Pines scene in the Java launch");
            expected=roadhead?args[1]:REVISION;
        }
        if (signed) require(expected.matches("[0-9a-f]{64}-[0-9a-f]{16}") && expectedCollision.matches("[0-9a-f]{64}"),
                "Supply the signed review revision and collision SHA-256");
        var selected=new HouseMap(SITE);
        require(selected.level().revision().equals(expected),"Unexpected Eight Pines signed revision "+selected.level().revision());
        var replica=HouseMap.forNetworkRevision(SITE,expected);
        String collision=selected.nativeInvestigation().physics().sha256();
        if(expectedCollision!=null)require(expectedCollision.equals(collision)
                        &&expectedCollision.equals(replica.nativeInvestigation().physics().sha256()),
                "Eight Pines loaded the wrong collision source "+collision);
        String revisionKey=ordinary?"ordinary_revision":"named_revision";
        var report=new ArrayList<>(List.of("check\tresult",revisionKey+"\t"+expected,"collision_sha256\t"+collision));
        if (ordinary) report.add("review_selector\tnone");
        else if (signedSelector != null) report.add("review_selector\t" + signedSelector);
        var contract=new CustomContract(2,100,150,100,100,100,100,100,CustomContract.Sprint.LIMITED,100,true,true);
        try(var host=new LanHost("127.0.0.1",0,SPIRIT,contract,false,false,SITE);
            var hunter=new Peer(host,false,"Laundry investigator");
            var witness=new Peer(host,false,"Laundry witness");
            var ghost=new Peer(host,true,"Lodge spirit")) {
            var live=(HouseMap)NativeSchoolInteriorReview.field(host,"map");
            require(live.nativeInvestigation()==selected.nativeInvestigation(),"Host loaded another Eight Pines scene");
            for(var peer:List.of(hunter,witness,ghost)){
                peer.awaitExact("SITE|"+SITE+"|"+expected);
                peer.client.ready();
            }
            hunter.awaitExact("LOBBY|2|HUMAN|3|WAITING");
            hunter.client.start();
            hunter.await("INFO|mission started");
            hunter.client.view3D();
            hunter.awaitExact("ACCEPT|VIEW3D");
            witness.client.view3D();
            witness.awaitExact("ACCEPT|VIEW3D");
            var at=NativeSchoolInteriorReview.body(hunter.await("BODY|0|"));
            require(live.roomAt(at.x(),at.y(),at.z())==14,"Case did not start on the ordinary van cargo floor");
            for(int i=0;i<15;i++)at=NativeSchoolInteriorReview.step(hunter,0,0,-100);
            at=walk(hunter,at,new Vec(26,0,64.372));
            if (townRoad) at = reviewTownRoadGate(host, live, hunter, witness, at, report);
            at=walk(hunter,at,new Vec(26,0,57));
            if (fittedWestApproach) at = reviewWestArrival(live, hunter, at, report);
            if (ordinary || guestBath) at = reviewClosedReceptionJumps(host, live, hunter, witness, at, report);
            at=walk(hunter,at,new Vec(26,0,43),new Vec(26,0,31));
            if (guestBath) at = reviewGuestBathrooms(live, replica, hunter, witness, at, report, guestBathRoster);
            at=walk(hunter,at,new Vec(37.5,0,34),new Vec(37.5,0,43));
            at=NorthwatchDoorRuntime.open(live,replica,live.nativeInvestigation(),hunter,witness,at,1404);
            at=walk(hunter,at,new Vec(42.5,0,43),new Vec(43.7,0,42.38));
            require(live.roomAt(at.x(),at.y(),at.z())==10,"Authentic laundry route missed room 10");
            add(report,"served_laundry_route",(ordinary?"Ordinary":"Named")
                    +" map replicated to all three peers. Van, court, east walk and fitted laundry door passed.");
            var device=live.fixtures().nativeDevice(WASHER);
            require(device!=null&&device.equals(replica.fixtures().nativeDevice(WASHER)),"Washer fixture identity changed");
            if (fittedWestApproach)
                at = reviewWestArrivalPower(host, live, replica, hunter, witness, at, report, heatingPlant);
            for(boolean crouched:new boolean[]{false,true}){
                if(crouched){
                    hunter.client.crouch(true);
                    hunter.await("POSTURE|0|1|");
                }
                use(hunter,replica,at,crouched,device.id());
                observerState(witness,device.id(),true);
                require(live.fixtures().state(device.id()).active(),"Physical use left washer stopped");
                Thread.sleep(420);
                use(hunter,replica,at,crouched,device.id());
                observerState(witness,device.id(),false);
                require(!live.fixtures().state(device.id()).active(),"Physical use did not stop washer");
                Thread.sleep(420);
            }
            add(report,"washer_standing_and_crouched","Aimed at the new visible working face. Powered start and stop accepted in both postures and replicated to the witness.");
            hunter.client.crouch(false);
            hunter.await("POSTURE|0|0|");
            at=walk(hunter,at,new Vec(43.7,0,43.6),new Vec(44.31,0,43.99));
            require(live.roomAt(at.x(),at.y(),at.z())==10,"Folding approach missed the laundry");
            add(report,"folding_approach","Traversed from washer to open side of the supported folding table.");
            if (housekeeping) at = reviewHousekeepingShelf(live, hunter, witness, at, report);
            if (ordinary || signedSelector != null)
                completeCase(host,live,replica,hunter,witness,ghost,at,report,
                        managerBath,managerLiving,managerStory,fittedOrdinary);
        }
        Files.write(Path.of(args[0]),report);
    }

    private static Vec reviewTownRoadGate(LanHost host, HouseMap map, Peer hunter, Peer witness,
                                          Vec at, List<String> report) throws Exception {
        var rampApron = new Vec(26, 0, 63.8);
        var eastFlank = new Vec(29, 0, 63.8);
        at = walk(hunter, at, rampApron, eastFlank, new Vec(29, 0, 72.8));
        double gateNearFace = 73.39;
        double standingStep = .31;
        String blocked = "REJECT|blocked by world collision";
        for (int attempt = 0; attempt < 5; attempt++) {
            Thread.sleep(125);
            hunter.client.step(0, 100);
            String response = hunter.awaitMatching(frame -> frame.equals("ACCEPT|STEP") || frame.equals(blocked)
                    || frame.equals("REJECT|movement rate exceeded"), "Town Road gate movement response", 5000);
            if (response.equals("ACCEPT|STEP")) {
                at = NativeSchoolInteriorReview.body(hunter.await("BODY|0|"));
                require(at.z() < gateNearFace, "Live movement crossed the Town Road gate " + at);
            }
            if (!response.equals(blocked)) continue;

            var stopped = host.devAdminSnapshot().hunters().get(0).body();
            require(Math.hypot(stopped.x() - at.x(), stopped.z() - at.z()) < .002,
                    "The rejected step moved the authoritative hunter toward Town Road");
            require(stopped.room() == 13 && stopped.z() > 72.55 && stopped.z() < gateNearFace
                            && map.traversable(stopped.x(), stopped.y(), stopped.z()),
                    "The gate must stop the hunter on owned, traversable approach terrain " + stopped);
            var attempted = new Vec(stopped.x(), stopped.y(), stopped.z() + standingStep);
            var blockers = map.nativeInvestigation().physics().diagnosticBodyBlockers(attempted,
                    HunterPosture.STANDING_HEIGHT, .22);
            require(blockers.stream().anyMatch(name -> name.startsWith("Eight Pines town gate ")),
                    "The blocked live step missed the authored Town Road gate " + attempted + " " + blockers);
            witness.awaitMatching(frame -> {
                if (!frame.startsWith("BODY|0|")) return false;
                var seen = NativeSchoolInteriorReview.body(frame);
                return Math.hypot(seen.x() - stopped.x(), seen.z() - stopped.z()) < .002;
            }, "replicated hunter at the Town Road gate", 5000);
            at = walk(hunter, at, eastFlank, rampApron);
            require(map.roomAt(at.x(), at.y(), at.z()) == 13, "Gate return missed the owned van apron " + at);
            add(report, "town_road_gate", "Walked the east van flank to the gate. The host blocked a step toward the road, "
                    + "the witness received the hunter on owned ground, and the hunter returned to the apron.");
            return at;
        }
        throw new AssertionError("Town Road gate did not block a step from the east van flank " + at);
    }

    private static Vec reviewWestArrival(HouseMap map, Peer hunter, Vec at, List<String> report) throws Exception {
        var drive = new Vec(26, 0, 57);
        var westTurn = new Vec(18, 0, 57);
        for (boolean crouched : new boolean[]{false, true}) {
            if (crouched) {
                hunter.client.crouch(true);
                hunter.await("POSTURE|0|1|");
            }
            at = walk(hunter, at, westTurn);
            require(map.roomAt(at.x(), at.y(), at.z()) == 13, "West arrival walk missed the owned turn " + at);
            at = walk(hunter, at, drive);
            require(map.roomAt(at.x(), at.y(), at.z()) == 13, "West arrival return missed the owned drive " + at);
        }
        hunter.client.crouch(false);
        hunter.await("POSTURE|0|0|");
        add(report, "west_arrival_approach", "Host-owned movement walked the X26/Z57 to X18/Z57 approach and returned in both postures before continuing to laundry.");
        return at;
    }

    private static Vec reviewGuestBathrooms(HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                            Vec at, List<String> report, boolean fullRoster) throws Exception {
        var doors = map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec).toList();
        int[] rooms = fullRoster ? new int[]{1, 2, 3, 4, 5, 6, 7, 8} : new int[]{2, 6};
        for (int roomNumber : rooms) {
            boolean east = roomNumber >= 5;
            int owner = east ? roomNumber : roomNumber - 1;
            String room = "room" + roomNumber;
            String bathroom = room + "-bath";
            String arcade = east ? "eastwalk" : "westwalk";
            var guestDoor = doors.stream().filter(spec -> spec.roomA().equals(room) && spec.roomB().equals(arcade))
                    .findFirst().orElseThrow().portal();
            var bathDoor = doors.stream().filter(spec -> spec.roomA().equals(room) && spec.roomB().equals(bathroom))
                    .findFirst().orElseThrow().portal();
            double approachX = bathDoor.x() + (east ? .48 : -.48);
            double thresholdX = bathDoor.x() + (east ? -.57 : .57);
            double aisleX = bathDoor.x() + (east ? -1.37 : 1.37);
            var court = new Vec(26, 0, guestDoor.z());
            var walkway = guestWingPoint(east, 14.4, guestDoor.z());
            var guestEntry = guestWingPoint(east, 11.95, guestDoor.z());
            var bedroom = new Vec(approachX, 0, guestDoor.z());
            var bathApproach = new Vec(approachX, 0, bathDoor.z() - .05);
            var bathThreshold = new Vec(thresholdX, 0, bathDoor.z() - .02);
            var bathTurn = new Vec(thresholdX, 0, bathDoor.z() - .38);
            var bathAisle = new Vec(aisleX, 0, bathDoor.z() - .37);
            at = walk(hunter, at, court, walkway);
            at = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), hunter, witness, at, guestDoor.id());
            require(room.equals(map.architecturalRoomAt(at.x(), at.y(), at.z())),
                    "Live guest entry missed " + room + " at " + at);
            at = walk(hunter, at, guestEntry, bedroom, bathApproach);
            openBathroom(map, replica, hunter, witness, at, bathThreshold, bathDoor);
            at = walk(hunter, at, bathThreshold, bathTurn, bathAisle);
            require(bathroom.equals(map.architecturalRoomAt(at.x(), at.y(), at.z()))
                            && map.roomAt(at.x(), at.y(), at.z()) == owner && map.traversable(at.x(), at.y(), at.z()),
                    "Live bath entry missed the supported child room " + bathroom + " at " + at);
            awaitOwnedBody(witness, replica, at, bathroom, owner);
            hunter.client.crouch(true);
            hunter.await("POSTURE|0|1|");
            witness.await("POSTURE|0|1|");
            at = walk(hunter, at, bathTurn, bathThreshold, bathApproach, bedroom, guestEntry, walkway);
            require(map.roomAt(at.x(), at.y(), at.z()) == 12, "Crouched bath exit missed the court walkway " + at);
            hunter.client.crouch(false);
            hunter.await("POSTURE|0|0|");
            add(report, bathroom, "Operated and crossed both real doors while standing, replicated the hunter inside "
                    + "the bathroom with its guest room ownership, and crouch-walked back to the court.");
            at = walk(hunter, at, court);
        }
        return walk(hunter, at, new Vec(26, 0, 31));
    }

    private static void awaitOwnedBody(Peer witness, HouseMap replica, Vec at, String room, int owner)
            throws Exception {
        witness.awaitMatching(frame -> {
            if (!frame.startsWith("BODY|0|")) return false;
            var seen = NativeSchoolInteriorReview.body(frame);
            return Math.hypot(seen.x() - at.x(), seen.z() - at.z()) < .002
                    && Math.abs(seen.y() - at.y()) < .002
                    && room.equals(replica.architecturalRoomAt(seen.x(), seen.y(), seen.z()))
                    && replica.roomAt(seen.x(), seen.y(), seen.z()) == owner;
        }, "replicated hunter at " + room, 5000);
    }

    private static void openBathroom(HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                     Vec at, Vec across, LevelDefinition.Portal portal) throws Exception {
        int id = portal.id();
        require(!map.doorOpen(id) && map.resolveMove(at, across.x(), across.z()) == null,
                "Closed bathroom leaf did not stop the standing approach " + id);
        double yaw = Math.atan2(portal.x() - at.x(), portal.z() - at.z());
        var eye = new LooseClutter.Observer(0, at.x(), at.y(), at.z(), yaw, -.10, true);
        var target = InteractionFocus.pick(map, eye, List.of());
        String doorId = Integer.toString(id);
        require(target != null && target.kind() == InteractionFocus.Kind.DOOR && target.id().equals(doorId),
                "Live bathroom aim missed leaf " + id + " at " + at + " / " + target);
        hunter.client.turn(Math.floorMod((int)Math.round(Math.toDegrees(yaw)), 360));
        hunter.client.interact(target, yaw, -.10);
        hunter.awaitExact("ACCEPT|INTERACT|" + target.name());
        var snapshot = witness.awaitMatching(frame -> frame.startsWith("DOORS|")
                        && List.of(frame.substring(6).split(",")).contains(doorId),
                "witness bathroom door snapshot for " + id, 5000);
        replica.applyDoorSnapshot(snapshot.substring(6));
        require(map.doorOpen(id) && replica.doorOpen(id), "Bathroom leaf open state was not replicated " + id);
    }

    private static Vec guestWingPoint(boolean east, double westX, double z) {
        return new Vec(east ? 52 - westX : westX, 0, z);
    }

    private static Vec reviewClosedReceptionJumps(LanHost host, HouseMap map, Peer hunter, Peer witness,
                                                   Vec at, List<String> report) throws Exception {
        var drive = new Vec(26, 0, 53);
        var apron = new Vec(18, 0, 53);
        at = walk(hunter, at, drive, apron);
        for (double startZ : new double[]{50.35, 50.40}) {
            require(!map.doorOpen(1401), "Reception door must be closed for the jamb jump");
            var expectedLaunch = new Vec(18.65, 0, startZ);
            double sprintDistance = .465;
            double directionLength = Math.hypot(100, 50);
            var beforeSprint = new Vec(expectedLaunch.x() + sprintDistance * 100 / directionLength, 0,
                    expectedLaunch.z() + sprintDistance * 50 / directionLength);
            at = walk(hunter, at, beforeSprint);
            positionForSprint(host, hunter, beforeSprint);

            Thread.sleep(150);
            hunter.client.step(-100, -50, true);
            hunter.client.jump();
            hunter.awaitExact("ACCEPT|STEP");
            var launch = NativeSchoolInteriorReview.body(hunter.await("BODY|0|"));
            require(Math.hypot(launch.x() - expectedLaunch.x(), launch.z() - expectedLaunch.z()) < .006,
                    "Sprint missed the recorded reception launch " + expectedLaunch + ", got " + launch);
            hunter.awaitExact("ACCEPT|JUMP");
            var takeoff = NativeSchoolInteriorReview.body(hunter.await("BODY|0|"));
            require(takeoff.y() - launch.y() > .6, "Reception jump did not lift off " + takeoff);

            String landedFrame;
            try {
                landedFrame = hunter.awaitMatching(frame -> {
                    if (!frame.startsWith("BODY|0|")) return false;
                    var feet = NativeSchoolInteriorReview.body(frame);
                    return Math.abs(feet.y() - launch.y()) < .04;
                }, "grounded reception jump from Z" + startZ, 2300);
            } catch (AssertionError timedOut) {
                var stopped = host.devAdminSnapshot().hunters().get(0).body();
                throw new AssertionError("Closed reception jump from " + launch + " did not land: " + stopped, timedOut);
            }
            var landed = NativeSchoolInteriorReview.body(landedFrame);
            var body = host.devAdminSnapshot().hunters().get(0).body();
            require(landed.x() < launch.x() - .45 && landed.z() < launch.z() - .08
                            && body.room() == 13 && map.roomAt(landed.x(), landed.y(), landed.z()) == 13
                            && Math.hypot(landed.x() - body.x(), landed.z() - body.z()) < .002
                            && Math.abs(landed.y() - body.y()) < .002
                            && map.traversable(landed.x(), landed.y(), landed.z(), HunterPosture.CROUCH_HEIGHT),
                    "Oblique reception jump did not land on supported exterior ground " + landed);
            witness.awaitExact(landedFrame);
            require(!map.doorOpen(1401), "Reception door opened during a closed-door jump");
            add(report, "reception_closed_jump_" + startZ, "Sprint-jumped to the closed south reception jamb from "
                    + launch + ". The host and witness received the same supported outdoor landing " + landed + ".");
            at = walk(hunter, landed, apron);
            hunter.client.crouch(false);
            hunter.await("POSTURE|0|0|");
        }
        return walk(hunter, at, drive);
    }

    private static void positionForSprint(LanHost host, Peer hunter, Vec target) throws Exception {
        var body = host.devAdminSnapshot().hunters().get(0).body();
        double dx = target.x() - body.x(), dz = target.z() - body.z();
        double distance = Math.hypot(dx, dz);
        if (distance < .002) return;
        // Two normal input steps can meet at either intersection of their equal-radius
        // circles. Use the intersection farther south so both steps stay on the apron.
        double step = .31;
        require(distance < 2 * step, "Could not position near the reception jump start");
        double offset = Math.copySign(Math.sqrt(step * step - distance * distance / 4), dx);
        var midpoint = new Vec(body.x() + dx / 2 - dz / distance * offset, 0,
                body.z() + dz / 2 + dx / distance * offset);
        var halfway = stepToward(hunter, body.x(), body.z(), midpoint);
        stepToward(hunter, halfway.x(), halfway.z(), target);
    }

    private static Vec stepToward(Peer hunter, double x, double z, Vec target) throws Exception {
        double dx = target.x() - x, dz = target.z() - z;
        double scale = 100 / Math.max(Math.abs(dx), Math.abs(dz));
        return NativeSchoolInteriorReview.step(hunter, 0, (int) Math.round(dx * scale), (int) Math.round(dz * scale));
    }

    private static Vec reviewWestArrivalPower(LanHost host, HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                             Vec at, List<String> report, boolean heatingPlant) throws Exception {
        var lights = (RoomLighting) NativeSchoolInteriorReview.field(host, "lights");
        String initial = (lights.sourceRunning() ? "source running" : "source stopped")
                + (lights.breaker() ? ", breaker closed" : ", breaker tripped");
        var generator = map.level().socket("generator", 11);
        var breaker = RoomLighting.breaker(map);
        require(generator != null && breaker.room() == 11, "Missing signed Eight Pines plant controls");
        at = walk(hunter, at, new Vec(43.7, 0, 43.6), new Vec(42.5, 0, 44.9));
        at = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), hunter, witness, at, 1403);
        at = walk(hunter, at, new Vec(42.5, 0, 48.95), new Vec(generator.x(), 0, generator.z() + 1.12));
        require(map.roomAt(at.x(), at.y(), at.z()) == 11, "Generator approach missed the plant floor");
        if (lights.sourceRunning()) {
            WharfPowerChecks.use(map, hunter, at, generator);
            witness.awaitExact("SOURCE|0");
            require(!lights.sourceRunning(), "Generator stop did not change the source state");
            Thread.sleep(420);
        }
        WharfPowerChecks.use(map, hunter, at, generator);
        witness.awaitExact("SOURCE|1");
        require(lights.sourceRunning(), "Generator start did not restore the source state");

        at = walk(hunter, at, new Vec(42.3, 0, 49.5), new Vec(breaker.x(), 0, breaker.z() - 1.12));
        if (lights.breaker()) {
            WharfPowerChecks.use(map, hunter, at, breaker);
            witness.awaitMatching(frame -> frame.startsWith("LIGHTS|") && frame.endsWith("|0"), "open breaker snapshot", 5000);
            require(!lights.breaker() && lights.sourceRunning(), "Breaker opening changed the generator state");
            Thread.sleep(420);
        }
        WharfPowerChecks.use(map, hunter, at, breaker);
        witness.awaitMatching(frame -> frame.startsWith("LIGHTS|") && frame.endsWith("|1"), "closed breaker snapshot", 5000);
        require(lights.supplied(), "Physical source and breaker did not restore mains power");
        var plantAisle = new Vec(42.5, 0, 48.4);
        at = walk(hunter, at, plantAisle);
        if (heatingPlant) at = reviewBoilerApproach(map, replica, hunter, witness, at, plantAisle, report);
        at = walk(hunter, at, new Vec(42.5, 0, 45.3), new Vec(42.5, 0, 43.6), new Vec(43.7, 0, 42.38));
        require(map.roomAt(at.x(), at.y(), at.z()) == 10, "Powered return missed the laundry");
        add(report, "west_arrival_plant_power", "Entered the plant through its live door (initially " + initial
                + "), operated the authored generator and breaker, and saw the replicated supply states before returning to the washer.");
        return at;
    }

    private static Vec reviewBoilerApproach(HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                            Vec at, Vec plantAisle, List<String> report) throws Exception {
        var crossAisle = new Vec(42.5, 0, 48.90);
        var operatingPosition = new Vec(41.0, 0, 48.90);
        for (boolean crouched : new boolean[]{false,true}) {
            if (crouched) {
                hunter.client.crouch(true);
                hunter.await("POSTURE|0|1|");
                witness.await("POSTURE|0|1|");
            }
            at = walk(hunter, at, crossAisle, operatingPosition);
            require(map.roomAt(at.x(),at.y(),at.z()) == 11 && HunterPosture.fits(map, at, crouched),
                    "Boiler approach missed the supported plant floor " + at);
            awaitOwnedBody(witness, replica, at, "plant", 11);
            at = walk(hunter, at, crossAisle, plantAisle);
            require(map.roomAt(at.x(),at.y(),at.z()) == 11, "Boiler return missed the plant aisle " + at);
        }
        hunter.client.crouch(false);
        hunter.await("POSTURE|0|0|");
        add(report, "heating_plant_boiler_approach", "Walked from the plant aisle to the boiler operating position "
                + "and returned in both postures, with the supported plant position replicated to the witness.");
        return at;
    }

    private static Vec reviewHousekeepingShelf(HouseMap map, Peer hunter, Peer witness, Vec at,
                                               List<String> report) throws Exception {
        var folding = new Vec(44.31, 0, 43.99);
        var approach = new Vec(44.30, 0, 44.88);
        for (boolean crouched : new boolean[]{false, true}) {
            if (crouched) {
                hunter.client.crouch(true);
                hunter.await("POSTURE|0|1|");
                witness.await("POSTURE|0|1|");
            }
            at = walk(hunter, at, approach);
            var reached = at;
            require(map.roomAt(reached.x(), reached.y(), reached.z()) == 10
                            && HunterPosture.fits(map, reached, crouched),
                    "Housekeeping shelf approach missed the supported laundry floor " + reached);
            witness.awaitMatching(frame -> {
                if (!frame.startsWith("BODY|0|")) return false;
                var seen = NativeSchoolInteriorReview.body(frame);
                return Math.hypot(seen.x() - reached.x(), seen.z() - reached.z()) < .002
                        && Math.abs(seen.y() - reached.y()) < .002;
            }, "replicated hunter at the linen shelf", 5000);
            at = walk(hunter, at, folding);
            require(map.roomAt(at.x(), at.y(), at.z()) == 10 && HunterPosture.fits(map, at, crouched),
                    "Housekeeping shelf return missed the folding approach " + at);
        }
        hunter.client.crouch(false);
        hunter.await("POSTURE|0|0|");
        add(report, "housekeeping_shelf_approach", "Walked from folding to the mounted linen shelf and returned "
                + "in both postures. The witness received both supported laundry positions.");
        return at;
    }

    private static void completeCase(LanHost host,HouseMap map,HouseMap replica,Peer hunter,Peer witness,Peer ghost,
                                     Vec at,List<String> report,boolean managerBath,boolean managerLiving,
                                     boolean managerStory,boolean managerToiletFit) throws Exception {
        at=walk(hunter,at,new Vec(43.7,0,43.6),new Vec(43.7,0,43),new Vec(37.5,0,43),
                new Vec(26,0,43),new Vec(26,0,53),new Vec(18,0,53));
        at=NorthwatchDoorRuntime.open(map,replica,map.nativeInvestigation(),hunter,witness,at,1401);
        at=walk(hunter,at,new Vec(18,0,46));
        require(map.roomAt(at.x(),at.y(),at.z())==RECEPTION,"Investigation route missed the reception floor");
        add(report,"reception_arrival","Returned through the fitted laundry doorway and operated the south reception leaf from the drive.");
        if (managerBath) at = reviewManagerBathroom(map, replica, hunter, witness, at, report,
                managerLiving, managerStory, managerToiletFit);

        ghost.client.viewGhost3D();
        ghost.awaitExact("ACCEPT|GVIEW3D");
        ghost.await("GPOSE|");
        var pose=((LanGhostSpatial)NativeSchoolInteriorReview.field(host,"ghostPose")).pose();
        require(pose.room()==RECEPTION&&map.traversable(pose.x(),pose.y(),pose.z()),"No supported Spirit spawn in reception");
        ghost.client.ghost(GhostDomain.Action.WHISPER,RECEPTION);
        ghost.await("ACCEPT|GHOST|WHISPER|");
        hunter.client.scan(LanCase.Tool.EMF);
        hunter.await("ACCEPT|SCAN|READING EMF in "+RECEPTION);
        var evidence=witness.awaitMatching(frame->frame.startsWith("CASEFILE|")&&frame.contains("|EMF|"),
                "reception EMF evidence",5000);
        var observation=LanEvidenceJournal.Entry.decode(evidence);
        require(observation.room()==RECEPTION&&observation.finding()==LanEvidenceJournal.Finding.OBSERVED,
                "The witness received no observed reception evidence");
        hunter.client.identify(SPIRIT);
        hunter.awaitExact("ACCEPT|IDENTIFY|ENTITY HYPOTHESIS RECORDED SPIRIT");
        witness.awaitExact("IDENTIFIED|SPIRIT|ABSOLUTION");
        hunter.client.ward();
        hunter.awaitExact("ACCEPT|WARD|ANCHOR WARD PREPARED");
        add(report,"reception_anchor","The supported Spirit produced observed EMF that replicated to the witness. The host accepted the hypothesis and anchor ward.");

        require(RitualSites.site(map,SPIRIT.rite()).near(new LanWorld.Body(at.x(),at.y(),at.z(),0,RECEPTION)),
                "The walked route missed the authored reception rite");
        hunter.client.absolve();
        hunter.await("ACCEPT|ABSOLVE|RITUAL STARTED");
        witness.awaitExact("RITUAL|STARTED|ABSOLUTION");
        int ticks=NativeSchoolInteriorReview.awaitRiteResult(host,hunter,LanCase.Outcome.ABSOLVED);
        witness.awaitExact("RESULT|ABSOLVED");
        ghost.awaitExact("RESULT|ABSOLVED");
        var investigatorPayout=payout(hunter);
        var witnessPayout=payout(witness);
        require(investigatorPayout.equals(witnessPayout),"The hunters received different case settlements");
        add(report,"reception_rite","All three peers received ABSOLVED after "+ticks+" configured host ticks. Investigator received "
                +investigatorPayout.credits()+" credits and "+investigatorPayout.xp()+" XP. Witness received "
                +witnessPayout.credits()+" credits and "+witnessPayout.xp()+" XP.");
    }

    private static Vec reviewManagerBathroom(HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                             Vec at, List<String> report, boolean managerLiving,
                                             boolean managerStory, boolean managerToiletFit) throws Exception {
        int owner = 9;
        var bathDoor = map.nativeInvestigation().doors().stream().map(NativeInvestigationDoor::spec)
                .filter(spec -> spec.portal().id() == 1422 && spec.roomA().equals("manager")
                        && spec.roomB().equals("manager-bath"))
                .findFirst().orElseThrow().portal();
        require(bathDoor.a() == owner && bathDoor.b() == owner, "Manager bathroom changed gameplay ownership");
        var office = new Vec(15.5, 0, 45);
        var managerEntry = new Vec(12.14, 0, 45);
        var landing = new Vec(9.5, 0, 45);
        var hall = new Vec(9.5, 0, 42.1);
        var approach = new Vec(9.5, 0, 41.07);
        var threshold = new Vec(10.53, 0, 41.07);
        var aisleTurn = new Vec(10.60, 0, 41.42);
        var aisle = new Vec(11.24, 0, 41.42);
        at = walk(hunter, at, office);
        at = NorthwatchDoorRuntime.open(map, replica, map.nativeInvestigation(), hunter, witness, at, 1402);
        at = walk(hunter, at, landing);
        if (managerLiving) {
            var kitchenTurn = new Vec(10.75, 0, 44.10);
            var cooktopAisle = new Vec(11.42, 0, 43.65);
            at = walk(hunter, at, kitchenTurn, cooktopAisle, new Vec(11.42, 0, 42.45));
            require("manager".equals(map.architecturalRoomAt(at.x(), at.y(), at.z())),
                    "Kitchen working position missed manager lodging " + at);
            reviewManagerWater(map, replica, hunter, witness, at, KITCHEN_SINK, report);
            at = walk(hunter, at, cooktopAisle, kitchenTurn, landing);
        }
        at = walk(hunter, at, hall, approach);
        require("manager".equals(map.architecturalRoomAt(at.x(), at.y(), at.z())),
                "Live manager entrance missed the lodging approach " + at);
        openBathroom(map, replica, hunter, witness, at, threshold, bathDoor);
        String openDoors = map.doorSnapshot();
        int openCount = openDoors.split(",").length;
        require(openCount >= 21 && openDoors.equals(replica.doorSnapshot()),
                "The witness did not retain the full open-door snapshot " + openDoors);
        add(report, "manager_bath_door_snapshot", "Host and witness retained all " + openCount
                + " open door IDs in the same " + openDoors.length() + "-character snapshot payload.");
        if (managerToiletFit) reviewManagerToiletFit(map, report);
        for (boolean crouched : new boolean[]{false,true}) {
            if (crouched) {
                hunter.client.crouch(true);
                hunter.await("POSTURE|0|1|");
                witness.await("POSTURE|0|1|");
            }
            at = walk(hunter, at, threshold);
            if (managerLiving && !crouched) {
                at = walk(hunter, at, new Vec(10.54, .004, 41.09));
                require("manager-bath".equals(map.architecturalRoomAt(at.x(), at.y(), at.z())),
                        "Basin working position missed the manager bathroom " + at);
                reviewManagerWater(map, replica, hunter, witness, at, BATH_BASIN, report);
            }
            at = walk(hunter, at, aisleTurn, aisle);
            require("manager-bath".equals(map.architecturalRoomAt(at.x(), at.y(), at.z()))
                            && map.roomAt(at.x(), at.y(), at.z()) == owner && HunterPosture.fits(map, at, crouched),
                    "Manager bath entry missed its supported owner 9 aisle " + at);
            awaitOwnedBody(witness, replica, at, "manager-bath", owner);
            at = walk(hunter, at, aisleTurn, threshold, approach);
            require("manager".equals(map.architecturalRoomAt(at.x(), at.y(), at.z()))
                            && map.roomAt(at.x(), at.y(), at.z()) == owner,
                    "Manager bath return missed the parent lodging " + at);
        }
        hunter.client.crouch(false);
        hunter.await("POSTURE|0|0|");
        at = walk(hunter, at, hall, landing);
        if (managerStory) at = reviewManagerStory(map, replica, hunter, witness, at, landing, report);
        at = walk(hunter, at, managerEntry, office, new Vec(18, 0, 46));
        require(map.roomAt(at.x(), at.y(), at.z()) == RECEPTION, "Manager bath return missed reception " + at);
        add(report, "manager_bath_routes", "Opened the fitted manager and bath doors. Entered the bathroom and "
                + "returned in both postures, with the witness receiving the child space under owner 9. Rejoined reception.");
        return at;
    }

    private static void reviewManagerToiletFit(HouseMap map, List<String> report) {
        var west = new Vec(10.79, .004, 41.35);
        var east = new Vec(11.68, .004, 41.35);
        var bowl = new Vec(11.35575, .004, 41.03);
        for (boolean crouched : new boolean[]{false, true}) {
            double height = HunterPosture.height(crouched);
            NativeSchoolInteriorReview.walk(map, List.of(west, east), height, "manager toilet aisle eastbound");
            NativeSchoolInteriorReview.walk(map, List.of(east, west), height, "manager toilet aisle westbound");
            require(!HunterPosture.fits(map, bowl, crouched), "The signed manager toilet bowl lost body collision");
        }
        add(report, "manager_toilet_fit", "Swept the widened aisle in the host's native collision in both directions "
                + "and both postures. The bowl still blocked a hunter body.");
    }

    private static Vec reviewManagerStory(HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                          Vec at, Vec landing, List<String> report) throws Exception {
        var sittingAisle = new Vec(10.85, 0, 47.8);
        var approach = new Vec(10.85, 0, 48.89);
        at = walk(hunter, at, sittingAisle, approach);
        require(HunterPosture.fits(map, at, false) && HunterPosture.fits(map, at, true),
                "No supported standing and crouched approach to the manager side table at " + at);
        awaitOwnedBody(witness, replica, at, "manager", 9);
        for (StoryProp prop : List.of(TRAVELLER_REGISTER, SHIFT_MUG)) {
            var seed = map.clutter().authoredItem(prop.placement());
            require(seed != null && seed.kind() == prop.kind() && seed.holder() == -1
                            && Math.hypot(seed.x() - prop.x(), seed.z() - prop.z()) < .002
                            && Math.abs(seed.y() - TABLETOP_Y - prop.centerAboveTable()) < .003,
                    "Expected exact supported story prop " + prop.placement() + " / " + seed);
            hunter.client.crouch(true);
            hunter.await("POSTURE|0|1|");
            witness.await("POSTURE|0|1|");
            var crouched = storyAim(at, seed, true);
            storyFocus(replica, crouched, seed.id());
            hunter.client.crouch(false);
            hunter.await("POSTURE|0|0|");
            witness.await("POSTURE|0|0|");

            var stood = storyAim(at, seed, false);
            var focused = storyFocus(replica, stood, seed.id());
            hunter.client.turn(Math.floorMod((int) Math.round(Math.toDegrees(stood.yaw())), 360));
            hunter.client.interact(focused, stood.yaw(), stood.pitch());
            hunter.awaitExact("ACCEPT|INTERACT|" + focused.name());
            awaitStoryProp(hunter, seed.id(), 0, null);
            var taken = awaitStoryProp(witness, seed.id(), 0, null);
            replica.clutter().acceptOne(taken);
            require(map.clutter().held(0) == seed.id() && replica.clutter().held(0) == seed.id()
                            && replica.clutter().hint(stood).contains(prop.examineCue())
                            && replica.clutter().authoredDescription(seed.id()) != null
                            && replica.clutter().authoredDescription(seed.id()).contains(prop.examineCue()),
                    "The replicated held prop did not resolve its signed examine cue " + prop.placement());

            int dropHeading = storyDropHeading(map, at, seed);
            hunter.client.turn(dropHeading);
            Thread.sleep(145);
            hunter.client.clutter("DROP", seed.id(), 0);
            hunter.awaitExact("ACCEPT|OBJECT");
            double restingHeight = TABLETOP_Y + prop.centerAboveTable();
            awaitStoryProp(hunter, seed.id(), -1, restingHeight);
            var settled = awaitStoryProp(witness, seed.id(), -1, restingHeight);
            replica.clutter().acceptOne(settled);
            var hostProp = map.clutter().authoredItem(prop.placement());
            var observed = replica.clutter().authoredItem(prop.placement());
            require(hostProp.holder() == -1 && observed.holder() == -1
                            && Math.hypot(hostProp.x() - observed.x(), hostProp.z() - observed.z()) < .002
                            && Math.abs(hostProp.y() - observed.y()) < .003
                            && storyTableBears(map, observed.x(), observed.z()),
                    "Host and witness did not retain the prop on its own tabletop " + observed);
            add(report, prop.receipt(), "Both postures could focus the authored mesh. Standing pickup resolved the signed "
                    + "examine cue and the supported tabletop setdown replicated to actor and witness at "
                    + new Vec(observed.x(), observed.y(), observed.z()) + ".");
        }
        return walk(hunter, at, sittingAisle, landing);
    }

    private static LooseClutter.Observer storyAim(Vec feet, LooseClutter.State item, boolean crouched) {
        double dx = item.x() - feet.x(), dz = item.z() - feet.z(), eye = HunterPosture.eye(crouched);
        double pitch = Math.atan2(item.y() - feet.y() - eye, Math.hypot(dx, dz));
        return new LooseClutter.Observer(0, feet.x(), feet.y(), feet.z(), Math.atan2(dx, dz), pitch, true, eye);
    }

    private static InteractionFocus.Target storyFocus(HouseMap map, LooseClutter.Observer aim, int id) {
        var target = InteractionFocus.pick(map, aim, List.of());
        require(target != null && target.kind() == InteractionFocus.Kind.CLUTTER && target.id().equals(Integer.toString(id)),
                "Aimed story prop missed its visible mesh " + id + " at " + aim + " / " + target);
        var soloTarget = map.clutter().aimed(aim);
        require(soloTarget != null && soloTarget.id() == id,
                "Solo prop aim disagreed with the exact rendered mesh " + id + " at " + aim + " / " + soloTarget);
        return target;
    }

    private static int storyDropHeading(HouseMap map, Vec feet, LooseClutter.State item) {
        int heading = -1;
        double best = .23;
        for (int degrees = 0; degrees < 360; degrees++) {
            double radians = Math.toRadians(degrees);
            double x = feet.x() + Math.sin(radians) * .62;
            double z = feet.z() + Math.cos(radians) * .62;
            double error = Math.hypot(x - item.x(), z - item.z());
            if (error < best && storyTableBears(map, x, z)) {
                best = error;
                heading = degrees;
            }
        }
        require(heading != -1, "No supported tabletop setdown near " + item + " from " + feet);
        return heading;
    }

    private static boolean storyTableBears(HouseMap map, double x, double z) {
        var physics = map.nativeInvestigation().physics();
        var bearing = physics.supportForLooseObject(x, z, TABLETOP_Y, .006);
        return bearing != null && MANAGER_SIDE_TABLE.equals(physics.componentName(physics.triangle(bearing.triangle()).component()));
    }

    private static String awaitStoryProp(Peer peer, int id, int holder, Double settledHeight) throws Exception {
        String prefix = "CLUTTER|" + id + ",";
        String frame = peer.awaitMatching(row -> {
            if (!row.startsWith(prefix)) return false;
            var fields = row.split(",");
            return fields.length == 8 && Integer.parseInt(fields[7]) == holder
                    && (settledHeight == null || Math.abs(Integer.parseInt(fields[3]) / 1000.0 - settledHeight) < .003);
        }, "story prop " + id + " holder " + holder + " at height " + settledHeight, 5000);
        return frame.substring("CLUTTER|".length());
    }

    private static void reviewManagerWater(HouseMap map, HouseMap replica, Peer hunter, Peer witness,
                                           Vec feet, ManagerWaterFixture sink, List<String> report) throws Exception {
        var fixture = map.fixtures().nativeDevice(sink.component());
        require(fixture != null && fixture.equals(replica.fixtures().nativeDevice(sink.component()))
                        && fixture.kind() == sink.kind() && fixture.room() == 9
                        && Math.abs(fixture.x() - sink.anchor().x()) < .00001
                        && Math.abs(fixture.y() - sink.anchor().y()) < .00001
                        && Math.abs(fixture.z() - sink.anchor().z()) < .00001
                        && !fixture.active() && fixture.water() == 0,
                "Expected the signed dry manager water fixture " + sink.component() + " / " + fixture);
        require(map.roomAt(feet.x(),feet.y(),feet.z()) == 9 && HunterPosture.fits(map, feet, false),
                "No supported standing approach to " + sink.component() + " at " + feet);
        var tip = sink.tap();
        double dx = tip.x() - feet.x(), dz = tip.z() - feet.z();
        double yaw = Math.atan2(dx, dz);
        double pitch = Math.atan2(tip.y() - feet.y() - HunterPosture.STANDING_EYE, Math.hypot(dx,dz));
        var eye = new LooseClutter.Observer(0, feet.x(), feet.y(), feet.z(), yaw, pitch, true);
        clickManagerWater(map, hunter, eye, fixture.id());
        var running = awaitManagerWater(replica, witness, fixture.id(), true, false);
        require(map.fixtures().state(fixture.id()).active(), "Host did not retain running water for " + sink.component());
        Thread.sleep(400);
        clickManagerWater(map, hunter, eye, fixture.id());
        var draining = awaitManagerWater(replica, witness, fixture.id(), false, false);
        var drained = awaitManagerWater(replica, witness, fixture.id(), false, true);
        var host = map.fixtures().state(fixture.id());
        require(!host.active() && host.water() == 0 && drained.water() == 0,
                "Manager water did not drain on host and witness " + sink.component());
        add(report, sink.kind() == HauntedFixtures.Kind.SINK_KITCHEN ? "manager_kitchen_sink" : "manager_bath_basin",
                "Aimed at the fitted tap, filled, shut off and drained. The witness received running water "
                        + running.water() + ", shutoff at " + draining.water() + " and a final level of 0 at " + sink.anchor() + ".");
    }

    private static void clickManagerWater(HouseMap map, Peer hunter, LooseClutter.Observer eye, int id)
            throws Exception {
        var target = InteractionFocus.pick(map, eye, List.of());
        require(target != null && target.kind() == InteractionFocus.Kind.FIXTURE && target.id().equals(Integer.toString(id)),
                "Aimed manager faucet missed fixture " + id + " at " + eye + " / " + target);
        hunter.client.turn(Math.floorMod((int)Math.round(Math.toDegrees(eye.yaw())), 360));
        hunter.client.interact(target, eye.yaw(), eye.pitch());
        hunter.awaitExact("ACCEPT|INTERACT|" + target.name());
    }

    private static HauntedFixtures.State awaitManagerWater(HouseMap replica, Peer witness, int id, boolean running,
                                                            boolean dry) throws Exception {
        String prefix = "FIXTURE|" + id + "|" + (running ? 1 : 0) + "|";
        var frame = witness.awaitMatching(row -> {
            if (!row.startsWith(prefix)) return false;
            int water = LanProtocol.integer(LanProtocol.parts(row).get(3), 0, 1000);
            return dry ? water == 0 : water >= (running ? 12 : 1);
        }, "manager fixture " + id + (running ? " running" : dry ? " drained" : " stopped with water left"), 5000);
        replica.fixtures().accept(LanProtocol.parts(frame));
        return replica.fixtures().state(id);
    }

    private static ContractRewards.Settlement payout(Peer hunter) throws Exception {
        var result=ContractRewards.Settlement.decode(hunter.await("PAYOUT|"));
        require(result.outcome()==LanCase.Outcome.ABSOLVED&&result.identified()&&result.victory()
                        &&result.credits()>0&&result.xp()>0,
                "The host did not deliver a winning hunter settlement");
        return result;
    }

    private static Vec walk(Peer mover,Vec at,Vec... waypoints) throws Exception {
        for(var end:waypoints) {
            try {
                at=CemeteryRefugeReview.walk(mover,0,at,end);
            } catch(AssertionError failed) {
                throw new AssertionError("Eight Pines route "+at+" -> "+end,failed);
            }
        }
        return at;
    }

    private static void use(Peer hunter,HouseMap model,Vec feet,boolean crouched,int id) throws Exception {
        double dx=43.700001-feet.x(), dz=41.27-feet.z();
        double yaw=Math.atan2(dx,dz),eye=HunterPosture.eye(crouched);
        double pitch=Math.atan2(.49-feet.y()-eye,Math.hypot(dx,dz));
        var observer=new LooseClutter.Observer(0,feet.x(),feet.y(),feet.z(),yaw,pitch,true,eye);
        var choice=InteractionFocus.pick(model,observer,List.of());
        require(choice!=null&&choice.kind()==InteractionFocus.Kind.FIXTURE&&choice.id().equals(Integer.toString(id)),
                "Client cannot focus actual working face "+observer+" got "+choice);
        hunter.client.interact(choice,yaw,pitch);
        hunter.awaitExact("ACCEPT|INTERACT|Washing machine");
    }

    private static void observerState(Peer peer,int id,boolean active) throws Exception {
        peer.await("FIXTURE|"+id+"|"+(active?1:0)+"|");
    }

    private static void add(List<String> report,String key,String description) {
        String row=key+"\tPASS "+description;
        report.add(row);
        System.out.println(row);
    }

    private static void require(boolean value,String message) {
        if(!value)throw new AssertionError(message);
    }
}
