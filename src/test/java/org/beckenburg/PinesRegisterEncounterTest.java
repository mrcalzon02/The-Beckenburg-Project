package org.beckenburg;

import java.util.Arrays;
import java.util.List;
import org.beckenburg.LevelDefinition.Vec;

/** Exercises the signed reception position, host dwell state and the recorded cue. */
public final class PinesRegisterEncounterTest {
    private static final Vec REGISTER = new Vec(21.35, .934677, 46.10);
    private static final Vec READING = new Vec(20.38, 0, 46.10);
    private static final Vec RETREAT = new Vec(19.43, 0, 46.10);
    private static final int START = PinesRegisterEncounter.EARLIEST_TICK;
    private static final int DWELL = PinesRegisterEncounter.DWELL_TICKS;

    private static void check(boolean allowed, String detail) {
        if (!allowed) throw new AssertionError(detail);
    }

    private static LooseClutter.Observer look(int seat, Vec feet, Vec aim, double eye, boolean exposed) {
        double dx = aim.x() - feet.x(), dz = aim.z() - feet.z();
        return new LooseClutter.Observer(seat, feet.x(), feet.y(), feet.z(), Math.atan2(dx, dz),
                Math.atan2(aim.y() - feet.y() - eye, Math.hypot(dx, dz)), exposed, eye);
    }

    private static InteractionFocus.Target focus(HouseMap map, LooseClutter.Observer reader) {
        var target = InteractionFocus.pick(map, reader, List.of());
        check(target != null && target.kind() == InteractionFocus.Kind.INTERFACE
                && target.id().equals("STORY_PINES_GUEST_REGISTER"), "Native reception register must be readable");
        return target;
    }

    private static PinesRegisterEncounter armed(HouseMap map, InteractionFocus.Target target,
            LooseClutter.Observer reader) {
        var encounter = new PinesRegisterEncounter(map);
        encounter.acceptedStory(START, target, reader);
        check(encounter.phase() == PinesRegisterEncounter.Phase.ARMED, "Accepted native document must arm");
        return encounter;
    }

    public static void main(String[] args) {
        var map = new HouseMap(HouseMap.Site.PINES);
        var beforeClutter = map.clutter().states();
        var beforeFixtures = map.fixtures().states();
        var beforeSockets = map.level().sockets();
        var reader = look(0, READING, REGISTER, HunterPosture.STANDING_EYE, true);
        var target = focus(map, reader);
        var crouchedReader = look(0, READING, new Vec(REGISTER.x(), .920, REGISTER.z()),
                HunterPosture.CROUCH_EYE, true);
        armed(map, focus(map, crouchedReader), crouchedReader);
        var away = look(0, RETREAT, new Vec(18, 0, 46.10), HunterPosture.STANDING_EYE, true);
        var watching = look(0, RETREAT, REGISTER, HunterPosture.STANDING_EYE, true);
        var witness = look(1, RETREAT, new Vec(18, 0, 46.10), HunterPosture.STANDING_EYE, true);

        var encounter = new PinesRegisterEncounter(map);
        encounter.acceptedStory(START - 1, target, reader);
        var anotherDocument = new InteractionFocus.Target(InteractionFocus.Kind.INTERFACE, "STORY_HISTORY", "History", 1);
        encounter.acceptedStory(START, anotherDocument, reader);
        encounter.acceptedStory(START, target, look(0, READING, REGISTER, HunterPosture.STANDING_EYE, false));
        encounter.acceptedStory(START, target, look(0, new Vec(20.38, .6, 46.10), REGISTER,
                HunterPosture.STANDING_EYE, true));
        check(encounter.phase() == PinesRegisterEncounter.Phase.UNREAD,
                "Early, unrelated, hidden and unsupported interactions leave the visit eligible");
        encounter.acceptedStory(START, target, reader);
        for (int offset = 1; offset < DWELL; offset++) {
            check(encounter.advance(START + offset, List.of(watching, witness)) == null,
                    "Another witness cannot complete the reader's dwell");
        }
        for (int offset = DWELL; offset < 2 * DWELL - 1; offset++) {
            check(encounter.advance(START + offset, List.of(away, witness)) == null, "Dwell completed early");
        }
        int interruptedAt = START + 2 * DWELL - 1;
        check(encounter.advance(interruptedAt, List.of(watching, witness)) == null, "Looking back interrupts dwell");
        for (int offset = 1; offset < DWELL; offset++) {
            check(encounter.advance(interruptedAt + offset, List.of(away, witness)) == null, "Dwell did not reset");
        }
        int playedAt = interruptedAt + DWELL;
        var sound = encounter.advance(playedAt, List.of(away, witness));
        check(sound != null && sound.room() == 4 && new Vec(sound.x(), sound.y(), sound.z()).equals(REGISTER)
                && sound.cue() == LanSound.Cue.PINES_REGISTER_RUSTLE, "Cue uses the signed register position");
        check(encounter.advance(playedAt, List.of(away)) == null, "Duplicate host tick repeated the sound");
        encounter.acceptedStory(playedAt + 1, target, reader);
        check(encounter.advance(playedAt + DWELL + 1, List.of(away)) == null
                && encounter.phase() == PinesRegisterEncounter.Phase.PLAYED, "Returning readers cannot replay the cue");

        var disconnected = armed(map, target, reader);
        disconnected.readerDisconnected(1);
        check(disconnected.phase() == PinesRegisterEncounter.Phase.ARMED, "A witness departure is unrelated");
        disconnected.readerDisconnected(0);
        check(disconnected.advance(START + 1, List.of(away, witness)) == null
                && disconnected.phase() == PinesRegisterEncounter.Phase.CANCELLED,
                "Reader reconnecting to the same seat cannot resume the encounter");
        var expired = armed(map, target, reader);
        check(expired.advance(START + PinesRegisterEncounter.TIMEOUT_TICKS + 1, List.of(away)) == null
                && expired.phase() == PinesRegisterEncounter.Phase.CANCELLED, "Late retreat cannot play the cue");
        var ended = armed(map, target, reader);
        ended.cancel();
        check(ended.advance(START + 1, List.of(away)) == null && ended.phase() == PinesRegisterEncounter.Phase.CANCELLED,
                "The mission end aborts a pending cue");
        check(new PinesRegisterEncounter(map).phase() == PinesRegisterEncounter.Phase.UNREAD, "Fresh host resets the encounter");
        check(beforeClutter.equals(map.clutter().states()) && beforeFixtures.equals(map.fixtures().states())
                && beforeSockets.equals(map.level().sockets()), "Encounter must leave the authored world alone");

        var listener = new LanWorld.Body(RETREAT.x(), RETREAT.y(), RETREAT.z(), 270, 4);
        var projected = LanSound.project(map, listener, sound.room(), sound.x(), sound.y(), sound.z(), sound.cue(), playedAt);
        check(projected != null && LanSound.decode(projected.frame()).equals(projected)
                && projected.cue().tier() == LanSound.Tier.AMBIENT
                && projected.cue().caption().equals("PAPER RUSTLES AT THE RECEPTION DESK"),
                "The positional ambient cue carries a readable caption");
        var courtyard = new Vec(17.89, 0, 41.32);
        var outside = new LanWorld.Body(courtyard.x(), courtyard.y(), courtyard.z(), 0,
                map.roomAt(courtyard.x(), courtyard.y(), courtyard.z()));
        check(outside.room() >= 0 && outside.room() != sound.room(), "Courtyard control is outside reception");
        for (String door : List.of("", "1400")) {
            map.applyDoorSnapshot(door);
            check(LanSound.project(map, outside, sound.room(), sound.x(), sound.y(), sound.z(), sound.cue(), playedAt) == null,
                    "Reception cue carried into the courtyard with door snapshot " + door);
        }
        map.applyDoorSnapshot("");
        var book = new LanSound.CueEvent(LanSound.Cue.BOOK, projected.pan(), projected.volume(), playedAt);
        byte[] recorded = RecordedSfx.render(projected, 100);
        check(RecordedSfx.isPackaged(projected.cue()) && recorded != null
                && Arrays.equals(recorded, RecordedSfx.render(book, 100)), "Cue must reuse the packaged owned book recording");
        check(LanAudio.synthesize(projected).length == LanAudio.synthesize(book).length,
                "Missing recording has a procedural rustle fallback");
        System.out.println("PASS signed register focus in both postures, reader-only dwell, cancellation, reset, caption, courtyard attenuation and owned audio");
    }
}
