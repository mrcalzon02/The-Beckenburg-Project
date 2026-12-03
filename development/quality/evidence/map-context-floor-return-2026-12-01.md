# Contextual floor return and public legend — 2026-12-01

Base: `94617f6822c8d1499b73555d35934ae4547d99c8`.

The preceding map-floor commit already implements paging, public installation markers, and cached static obstruction footprints. This iteration adds a shared, clickable header shortcut to the hunter's physical floor (YOU) or the van's floor (VAN); Home performs the same action in the existing solo/LAN panel. If floor ownership is unresolved, NEAR returns to the nearest browse page without inventing a position marker. The title reserves the shortcut's space and the ordinary floor controls remain unchanged. The legend explains the entry symbol even without authored sockets, and prioritizes only installation types present on the displayed floor. It identifies the handheld position dot.

The existing site-plan production review exercises all floor-control hitboxes at 320x240, 640x400 and 1280x720. This revision additionally checks contextual return targets and disjoint hitboxes. Build, run, desktop capture, and multiplayer proof remain subject to CI results. Existing obstruction authority, collision, and hidden evidence rules are unchanged.
