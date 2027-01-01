# A timelapse skips an interval rather than stopping

A timelapse is a run the player started, lasting minutes. When a frame cannot be taken —
a screen is open, the capture menu is held, another save is in flight — that interval is
skipped and the run continues. The skipped frame is counted and reported at the end.

This is a third policy, distinct from the two already recorded:

- A **big screenshot** refuses, because resizing under a screen freezes the game (ADR-0004).
- An **automatic capture** drops, because the moment is gone (ADR-0008).
- A **timelapse** skips and keeps running. Opening the inventory for ten seconds should not
  cancel a five-minute run, and should not produce ten frames of the inventory either.

A skipped interval is not retried. The interval is the schedule; a late frame would land at
the wrong time. That inverts the burst rule that a missed slot is skipped only because the
encode cap was full, and never caught up for the same reason.

Timelapse frames are user-initiated. They are not blocked by the automatic-capture cooldown
and they do not charge it. A running timelapse does not suppress automatic capture for the
whole run: a five-minute recording should still catch a death or a boss. The two paths share
the one-save slot, so a collision skips the timelapse interval or drops the moment, the same
way any other busy save does.

The run is session-only. Nothing about a run in progress is written to `voxelcam.json`.
Leaving the world clears it. The interval and count the capture menu starts with are
preferences, saved like burst length, and are not the run.

Where the frames are written is ADR-0016: one folder per run, so the manager's main list
is not filled with them.
