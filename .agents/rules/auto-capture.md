---
trigger: model_decision
description: "Load when modifying automatic moment capture: AutoCapture, MomentTrigger, MomentTag, ArrivalWatch, BossBarSignal, BossBarTracker, ToastManagerMixin, AdvancementToastAccessor, or BossHealthOverlayMixin."
---

# Automatic Moment Capture (`AutoCapture`, ADR-0007, ADR-0008)

Four vanilla-visible signals arm a single plain-size screenshot: advancement toast, boss kill, player death, and first arrival in a dimension. All four ship **on** by default (individually toggleable; ADR-0007).

- `AutoCapture` dispatches; `MomentTrigger` is the enum iterated by both dispatcher and `GuiAutoCaptureSettings` (never hardcode trigger names individually); `MomentTag` writes `voxelcam:trigger` and `voxelcam:momentsubject`.
- Every trigger follows the same 3-step pipeline: notice signal → check policy gate → arm next frame.
- `ScreenshotHandler.captureMoment` refuses **silently** (unlike `captureNow`, which posts a busy notice). `MomentTag` passes as a separate fourth nullable parameter to `saveCapturedImage`/`write`/`embedMetadata` rather than merging with `BurstFrame`, because `BurstFrame` carries behavior (completion accounting, notice suppression) while `MomentTag` carries only tags and a notice key.

## Trigger Hooks

- **Advancement (`ToastManagerMixin`)**: Injects at `HEAD` of `addToast`, filters `instanceof AdvancementToast`, reads holder via `AdvancementToastAccessor` (private field, no getter). Uses the toast rather than `ClientAdvancements` because vanilla already filtered completed progress, toast display flags, and non-reset packets (preventing a login-time screenshot storm) and works for any content mod with no adapter.
- **Boss kill (`BossHealthOverlayMixin` → `BossBarSignal` → `BossBarTracker`)**:
  - Injects at **`HEAD` of `update` (not `TAIL`)**: vanilla removes the boss entry while processing the removal packet, destroying the pre-removal progress needed to judge whether it was a kill. `BossBarTracker` tracks its own copy deliberately (and holds zero Minecraft types so it stays unit-testable).
  - Dispatches via public `ClientboundBossEventPacket.Handler` (no accessor/reflection).
  - Two kill rules (clock = level game time in server ticks):
    1. **Ender Dragon**: bar reaches empty and is removed 200 ticks later → a bar that *changed* to empty within `DEFEATED_WINDOW_TICKS` (400, measured from the last change, not the first low reading) counts as a kill. The 400-tick window excludes won raids (removed 600 ticks after emptying; leaving/entering raid range inside the window is a known gap documented on `DEFEATED_WINDOW_TICKS`).
    2. **Wither**: stops updating its bar at the killing blow (`customServerAiStep` stops on dying mobs), leaving non-zero health on removal → detected by a dying mob with the bar's name still present in the client level (`ServerEntity.removePairing` removes the bar before the entity).
- **Death & new dimension**: Plain client state watched in `AutoCapture.tick` (no mixins).

## Load-Bearing Invariants

1. **Drop rather than defer (ADR-0008)**: A late shot of an inventory screen is worse than no shot. Hold a pending capture **only** for self-clearing obstructions (`LevelLoadingScreen` or `ScreenKind.ARRIVING`). Drop it for player-caused obstructions (any other screen, held capture menu) or missing level/player. Because `CaptureMenu` is not a `Screen`, check it explicitly in both `shouldArm` (refuse from key-down) and `gateFor` (drop if menu armed over a pending moment).
2. **Pause pending countdown under `LevelLoadingScreen`**: Loading screens are bounded by their own completion; counting frames against them races chunk loading and silently drops cold portal shots. Disconnects clear state via `forgetSession()`.
3. **Wait for dimension arrivals to settle (`ArrivalWatch`)**:
   - Vanilla closes `LevelLoadingScreen` as soon as the player's own section loads, leaving fog, empty End sky, or full portal overlay on frame 1.
   - Applies to dimension changes (not initial world join) for either the new-dimension trigger or an accompanying advancement armed before the view settles.
   - `ArrivalWatch` holds `ScreenKind.ARRIVING` until visible-section count stays unchanged for `STEADY_TICKS` (10) **and** portal overlay returns to zero. Do **not** replace with `expectedChunks()` (never empties at RD 5; empties at 1/3 drawn at RD 16) or `hasRenderedAllSections()` (returns true with nothing drawn).
   - Ignore tick 1 after screen close (renderer can still describe the previous level).
   - Drop if the player moves more than `WANDER_BLOCKS` (8) or if the view fails to settle within `TIMEOUT_TICKS` (600).
4. **`DEATH` waits for `DeathScreen` (and intentionally skips `immediate_respawn`)**:
   - `AutoCapture.tick` runs at `END_CLIENT_TICK`, while `DeathScreen` opens later via server packet `handlePlayerCombatKill`. `DEATH` inverts two gate rows: no screen = `WAIT`, `DeathScreen` = `CAPTURE` (world remains visible behind `DeathScreen`).
   - Under `immediate_respawn`, `LocalPlayer.shouldShowDeathScreen()` is `false` and `gateFor` drops immediately (`deathScreenComing == false`). Do not "fix" this to shoot the pre-respawn frame — it lacks the death overlay and would be latency-dependent/intermittent.
5. **Global cooldown charged at arm time and refunded on drop**: One automatic capture per cooldown window regardless of trigger (prevents advancement cascades from creating five files). Charging at arm time lets the first trigger win; refunding on drop avoids wasting the window on an aborted shot. Always clamp cooldown on config read (never trust a hand-edited `0`).
