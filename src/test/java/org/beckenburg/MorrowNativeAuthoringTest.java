package org.beckenburg;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.beckenburg.editor.EditorAgentService;
import org.beckenburg.editor.EditorHistory;

/** Saved lightstation edits must exercise the shipped native gameplay path. */
public final class MorrowNativeAuthoringTest {
    private static final HouseMap.Site SITE = HouseMap.Site.MORROW;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void rejects(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException | UnsupportedOperationException expected) { return; }
        throw new AssertionError("Unsupported lightstation edit was accepted");
    }

    public static void main(String[] args) throws Exception {
        var home = Files.createTempDirectory("morrow-authoring-");
        String previous = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            var oldDocument = LevelAuthoringSession.path(SITE).resolveSibling("morrow.bscn");
            LevelAuthoringSession.saveProps(oldDocument, "beckenburg/morrow", List.of());
            byte[] oldBytes = Files.readAllBytes(oldDocument);
            var stock = new HouseMap(SITE);
            var session = new LevelAuthoringSession(SITE);
            var editor = new EditorAgentService<>(new LevelEditorAgent(session,
                () -> new HouseMap(SITE, session.level()), new SceneRenderer(), () -> {}),
                new EditorHistory<>(session, 8));
            check(LevelPlans.editableMission(SITE) && !LevelPlans.editableTemplate(SITE),
                "Open the actual lightstation through the editor");
            check(!editor.summary().operations().contains("resize-door"), "Advertise floor prop operations");
            rejects(() -> session.resizeDoor(1200, 2));
            check(stock.traversable(29.35, 0, 48.4), "Stock floor beside the foyer spawn is free");
            var placement = Map.of("mesh", "chair_mp_5", "room", "0", "x", "29.35", "y", "0",
                "z", "48.4", "scale", "0.8", "yawDegrees", "30");
            editor.transact(session.revision(), "place-prop", placement);
            String id = session.nodeId(0);
            var created = session.snapshot();
            rejects(() -> editor.transact(session.revision(), "place-prop", placement));
            rejects(() -> editor.transact(session.revision(), "move-prop",
                Map.of("id", id, "x", "28", "y", "0", "z", "48")));
            check(created.equals(session.snapshot()), "Rejected edits preserve state");
            check(new HouseMap(SITE).level().equals(stock.level()), "Unsaved chair stays in the editor");

            editor.undo(session.revision());
            check(session.level().equals(stock.level()), "Undo restores the shipped revision");
            editor.redo(session.revision());
            check(session.snapshot().equals(created), "Redo restores the chair identity");
            editor.save(session.revision());
            var loaded = new HouseMap(SITE);
            check(loaded.level().equals(session.level()) && new LevelAuthoringSession(SITE).snapshot().equals(created),
                "Normal mission load and fresh editor reopen use the saved revision");
            check(MorrowNativeLevel.sceneFor(loaded.level()) == MorrowNativeLevel.sceneFor(stock.level()),
                "The exact native collision and render scene stays authoritative");
            check(!loaded.traversable(29.35, 0, 48.4) && loaded.traversable(28, 0, 48),
                "The saved chair blocks movement and the foyer spawn stays clear");
            check(loaded.groundHeight(29.35, 48.4, 0) == stock.groundHeight(29.35, 48.4, 0),
                "Overlay collision leaves native floor support intact");
            check(HouseMap.forNetworkRevision(SITE, loaded.level().revision()).level().equals(loaded.level()),
                "An agreeing peer opens the saved gameplay revision");
            rejects(() -> HouseMap.forNetworkRevision(SITE, stock.level().revision()));
            check(java.util.Arrays.equals(oldBytes, Files.readAllBytes(oldDocument)), "Historical file bytes preserved");

            editor.transact(session.revision(), "remove-prop", Map.of("id", id));
            editor.save(session.revision());
            check(new HouseMap(SITE).level().equals(stock.level()), "Saving the removal restores the shipped revision");
            editor.recoverPrevious(session.revision());
            check(session.snapshot().equals(created) && new HouseMap(SITE).level().equals(loaded.level()),
                "Recovering the validated prior document restores the same native revision");
            Files.delete(session.documentPath());
            LevelAuthoringSession.saveProps(session.documentPath(), "beckenburg/morrow/obsolete", List.of());
            try {
                new LevelAuthoringSession(SITE);
                throw new AssertionError("An overlay from a different native revision was accepted");
            } catch (IOException expected) {
                check(expected.getMessage().contains("identity mismatch"), "Reject outdated source revision");
            }
            System.out.println("PASS Morrow Point native prop editing, recovery, and gameplay revision");
        } finally {
            System.setProperty("user.home", previous);
            try (var files = Files.walk(home)) {
                for (var file : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
            }
        }
    }
}
