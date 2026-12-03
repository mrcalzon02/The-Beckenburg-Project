package org.beckenburg;

import java.util.List;
import org.beckenburg.LevelDefinition.Socket;

/** Host-owned, one-shot reception cue anchored to the signed Eight Pines register. */
final class PinesRegisterEncounter {
    private static final String DOCUMENT = "PINES_GUEST_REGISTER";
    private static final String COMPONENT = "Eight Pines guest register 01";
    private static final int RECEPTION = 4;
    static final int EARLIEST_TICK = 120, DWELL_TICKS = 15, TIMEOUT_TICKS = 250;
    private static final double MIN_DISTANCE = 1.43, MAX_DISTANCE = 2.25;
    private static final double AWAY_THRESHOLD = Math.cos(Math.toRadians(75));

    enum Phase { DISABLED, UNREAD, ARMED, PLAYED, CANCELLED }
    record Sound(int room, double x, double y, double z, LanSound.Cue cue) { }

    private final HouseMap map;
    private final Socket anchor;
    private Phase phase;
    private int readerSeat = -1, armedAt, lastTick, dwell;

    PinesRegisterEncounter(HouseMap map) {
        this.map = map;
        anchor = map.site() == HouseMap.Site.PINES && map.level().id().equals("wld-16")
                && map.nativeInvestigation() != null
                ? map.level().sockets().stream()
                        .filter(socket -> socket.type().equals("native_story") && socket.id().equals(COMPONENT)
                                && socket.style().equals(DOCUMENT) && socket.room() == RECEPTION)
                        .findFirst().orElse(null)
                : null;
        phase = anchor == null ? Phase.DISABLED : Phase.UNREAD;
    }

    Phase phase() { return phase; }

    /** Called with the target already resolved and accepted by normal host interaction. */
    void acceptedStory(int tick, InteractionFocus.Target target, LooseClutter.Observer reader) {
        if (phase != Phase.UNREAD || tick < EARLIEST_TICK || target.kind() != InteractionFocus.Kind.INTERFACE
                || !target.id().equals("STORY_" + DOCUMENT) || !supportedInReception(reader)) return;
        phase = Phase.ARMED;
        readerSeat = reader.seat();
        armedAt = lastTick = tick;
    }

    Sound advance(int tick, List<LooseClutter.Observer> connectedLivingWorldHunters) {
        if (phase != Phase.ARMED || tick <= lastTick) return null;
        if (tick != lastTick + 1) dwell = 0;
        lastTick = tick;

        var reader = connectedLivingWorldHunters.stream().filter(observer -> observer.seat() == readerSeat)
                .findFirst().orElse(null);
        if (reader == null || tick - armedAt > TIMEOUT_TICKS) {
            cancel();
            return null;
        }
        if (!supportedInReception(reader) || !lookingAway(reader)) {
            dwell = 0;
            return null;
        }
        if (++dwell < DWELL_TICKS) return null;

        phase = Phase.PLAYED;
        return new Sound(anchor.room(), anchor.x(), anchor.y(), anchor.z(), LanSound.Cue.PINES_REGISTER_RUSTLE);
    }

    void readerDisconnected(int seat) {
        if (phase == Phase.ARMED && seat == readerSeat) cancel();
    }

    void cancel() {
        if (phase == Phase.UNREAD || phase == Phase.ARMED) phase = Phase.CANCELLED;
    }

    private boolean supportedInReception(LooseClutter.Observer reader) {
        return reader.exposed() && map.roomAt(reader.x(), reader.y(), reader.z()) == anchor.room()
                && map.traversable(reader.x(), reader.y(), reader.z(),
                        HunterPosture.height(reader.eye() == HunterPosture.CROUCH_EYE));
    }

    private boolean lookingAway(LooseClutter.Observer reader) {
        double dx = anchor.x() - reader.x(), dz = anchor.z() - reader.z();
        double distance = Math.hypot(dx, dz);
        if (distance < MIN_DISTANCE || distance > MAX_DISTANCE) return false;
        double toward = (Math.sin(reader.yaw()) * dx + Math.cos(reader.yaw()) * dz) / distance;
        return toward < AWAY_THRESHOLD;
    }
}
