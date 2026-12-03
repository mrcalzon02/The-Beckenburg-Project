# Map inspection viewport — 2026-12-01

Base: `1daedb6e436d221ab05d579f42c58e908d57a8b3`. Rebased onto the parallel contextual floor return and per-floor legend commit; preserve its Home shortcut.

- Expanded van and handheld views have separate client-only fit/zoom/pan states: clickable minus/percentage FIT/plus, Ctrl+wheel, +/- and 0, left-drag inside plot. Ordinary wheel and Page/arrow keys retain floor paging; Home returns to the contextual floor; van Up/Down retains probe scrolling. Reset to fit on new floor, site, or map opening. Physical in-world van texture retains full-floor fit without the zoom toolbar.
- Zoom range 1x–8x, cursor anchoring where bounds allow, constrained pan based on actual fitted content, and shared production projection for portals, collision footprints, labels and authorized equipment. Room label anchors use the visible intersection of the room and plot.
- Automated diagnostics cover viewport arithmetic, floor controls, zoom hitboxes, zoom projection/clip, both production views at three viewport sizes and desktop capture of both zoomed views. No new network messages, hidden locations or changes to physics, movement rates, or evidence authority.
- Isolated Java 17 viewport arithmetic check passed for anchor/pan/limit/reset logic before toolbar integration. Full game package, final integrated diagnostics and desktop review remain pending CI; no game or desktop runtime PASS claimed.
- Prior Prison west upper stair physical navigation defect remains independent and unaddressed.
