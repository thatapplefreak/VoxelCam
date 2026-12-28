---
trigger: model_decision
description: "Load when modifying screenshot capture, BigScreenshot, CaptureMenu, CaptureMenuHud, CaptureMenuLabels, CaptureStatus, CaptureStatusHud, or related mixins (ScreenshotRecorderMixin, MinecraftClientMixin, HudMixin, KeyboardHandlerMixin, MouseHandlerMixin, KeyMappingAccessor)."
---

# Capture Pipeline, Capture Menu & Status HUD

## Plain Capture

- `ScreenshotRecorderMixin` injects at `HEAD` of `Screenshot.grab`, cancels vanilla saving, and delegates to `ScreenshotHandler` (named via `ScreenshotNamer`).
- PNG encoding runs on `Util.ioPool()`. `ScreenshotHandler`'s save latch (`beginSave`/`endSave`/`joinSave`, shared by plain, big, and burst captures) clears inside the IO task — never at the call site — and notices bounce back via `client.execute`.

## Big Screenshot (`BigScreenshot`, ADR-0004)

Invoked from the capture menu's **Big Screenshot** wedge; `/bigscreenshot <size>` (alias `/bs`) sets size (`Shift+F2` was removed in 2.4.0, ADR-0005). `BigScreenshot` is a two-frame state machine driven by two `MinecraftClientMixin` injections in `renderFrame(Z)V`: `HEAD` resizes the real window framebuffer/render target, and pre-`GpuSurface.blitFromTexture(...)` reads the finished frame back.

One zoomed-corner oversized frame is presented by design; it is not a bug. `BigScreenshot` stores size in a session static persisted and restored at startup by `VoxelCamConfig`.

### Load-bearing invariants

1. **Never restore while a readback is in flight (on either path)**:
   - `copyTextureToBuffer` issues `glReadPixels` immediately but completes in a `queueFencedTask` on the next frame. Calling `RenderTarget.resize` → `destroyBuffers()` closes the texture mid-read.
   - Success path: restore **inside the readback consumer** (runs during `executePendingTasks()` before next frame's clear).
   - `beforeBlit` failure path: never restore on the spot (`getColorTextureView()` is on the stack and `blitFromTexture` does not check `isClosed()`). Set `RESTORE_PENDING` so the next frame's `HEAD` restores it.
   - `STALE_FRAMES` applies **only to `CAPTURING`**. `AWAITING_READBACK` has no frame budget — only the consumer knows the GPU is done.
2. **Generation-tag every readback**: Only a consumer whose generation matches the active capture may complete it and restore the window; otherwise a late fenced task can end a newer capture and restore an unsaved size.
3. **Clamp texture dimensions yourself**: Clamp to `RenderSystem.getDevice().getDeviceInfo().limits().maxTextureSize()`. `RenderTarget.createBuffers` throws above it, and the window's target does not override `resize` with a forgiving search.
4. **Refuse overlapping requests and guard snapshot/restore**:
   - Refuse a request while another big capture or any save (`ScreenshotHandler` counter, including burst/plain) is in flight; `beforeBlit` joins the save counter without a cap.
   - Snapshot the original window size **only** on `REQUESTED → CAPTURING` so a duplicate request cannot overwrite the snapshot with oversized dimensions.
   - Restore only while the window still matches the applied capture size (`owesRestore`). If vanilla resized or toggled fullscreen mid-capture, skip both readback and restore.
5. **Check the `currentScreen == null && world != null` gate twice**:
   - Resizing triggers `Screen.resize` → `rebuildWidgets`, and without a world there is no HUD to explain a multi-second stall.
   - `request()` runs in `RenderSystem.pollEvents()` while `beginCapture()` runs a tick later at `renderFrame` `HEAD`; a screen opening or disconnect between them requires checking the gate in both places.

## Capture Menu (`CaptureMenu`, `CaptureMenuHud`, `CaptureMenuLabels`, ADR-0005)

`F2` reaches all capture modes. `CaptureMenu` is a renderer-free state machine ticked on `END_CLIENT_TICK`: releasing before `HOLD_THRESHOLD_TICKS` takes a plain screenshot; holding longer opens the radial dial; releasing fires the aimed wedge.

`CaptureMenuHud` draws from `HudMixin` at `TAIL` of `Hud.extractRenderState` (ahead of `CaptureStatusHud`) using a coarse grid of filled rectangles (the extractor's only primitive). It moved off Fabric `HudElement` in 2.5.0 because `HudElement` is skipped when the HUD is hidden (`F1`). The HUD also recomputes aim from the live cursor every frame, so an undrawn menu cannot be aimed, hand-written aim does not survive the next frame, and tests must move the real cursor (`moveCursor` moves the raw cursor while aim is GUI-scaled, so clearing the dead zone may not clear the outer ring).

### Load-bearing invariants

1. **Read the key press from every route simultaneously**: Because VoxelCam's binding and vanilla's screenshot key share `F2` (and vanilla's key map gives the press to only one), `CaptureMenu` checks mapping clicks, mapping down-state, and raw platform state (`InputConstants.isKeyDown` via `KeyMappingAccessor`), with idempotent arming. Release is any tick where armed and key is up (catches sub-tick taps). Verified by `CaptureMenuTest` pressing the real key.
2. **Suppress `ScreenshotRecorderMixin` only while the capture binding is held or menu is armed**: Swallowing all `Screenshot.grab` calls breaks other callers. Resolve the bound key dynamically rather than hardcoding `F2`, so rebinding the menu preserves vanilla `F2`.
3. **Fire the chosen mode at the next frame's pre-blit, not at release**: At release, the framebuffer still contains the dial.
4. **Default un-aimed holds inside `DEAD_ZONE` to plain screenshot**: Prevents a pixel of cursor drift at the center from selecting whichever wedge sits below.
5. **Swallow Escape and mouse input while open, and hide (don't disable) the cursor**:
   - `KeyboardHandlerMixin` swallows `Escape` while open (otherwise the pause screen opens on cancel) and latches cancel until key-up so the next tick does not reopen the dial.
   - Hide the cursor via `SDL_HideCursor()` (do not disable it, which routes deltas to mouse-look), and **always** restore it via `CaptureMenu.restoreCursor` (`SDL_ShowCursor()`), because `SDL_HideCursor` is a global flag vanilla never clears.
   - `MouseHandlerMixin` drops clicks and scroll wheel while open (otherwise vanilla treats clicks as focus regain, re-grabs/re-centers the mouse, triggers the button binding, and scrolls the hotbar).

### Outer ring & label pulling

- `CaptureMenu.OPTION_RADIUS` exposes `Burst.DIAL_OPTIONS` (all four lengths: 2–5 s) and `BigScreenshotSize.DIAL_OPTIONS` (five sizes; eight would collide at 15° spacing). `subOptionForAngle` clamps at wedge edges instead of wrapping.
- Below ~290 GUI px height (e.g., 854×480 = 240 GUI px), bottom labels overlap the hotbar/hearts row. `CaptureMenuLabels.plate` pulls overlapping labels inward along their ray, and `CaptureMenuLabels.optionRadii` lowers only that option's selection radius to where its label starts (passed to `setAimOffset` and drawn at that arc radius each frame). Radius only decreases, preserving all existing aim vectors.

## Capture Status HUD (`CaptureStatus`, `CaptureStatusHud`, ADR-0013)

Replaces chat feedback with a top-left status notice (`captureStatusHud` in `voxelcam.json` can disable it completely).

- **Event-driven completions**: Completions are **posted** (`CaptureStatus.post`), never polled, because the save counter drops to zero on `Util.ioPool()` between frames. Only an `Error` in `ScreenshotHandler.write` posts nothing.
- **Ambient "Saving screenshot…" spinner**: Derived from `ScreenshotHandler` save count **and** `Burst.isBusy()` (the counter touches zero between burst frames). Held for at least `BUSY_MIN_SHOW_MILLIS` (preventing flicker on quick shots; ended early by the result notice) and capped at `BUSY_MAX_MILLIS` (so a lost `AWAITING_READBACK` consumer cannot stick it on forever). Spinner uses 8 brightness-animated filled rectangles.

### Load-bearing invariants

1. **Hide the HUD on every captured frame**: `CaptureStatus.beforeFrame()` runs **last** in `voxelcam$beforeFrame` and blanks the HUD whenever any path will read back the frame (`BigScreenshot.isCapturing()`, `CaptureMenu.capturesThisFrame()`, `Burst.isBusy()`, `AutoCapture.capturesThisFrame()` — only the actual capture frame, not every pending arrival frame). Any new capture path **must** register its condition here. Verified pixel-by-pixel by `CaptureStatusHudTest`.
2. **Draw from `HudMixin` at `TAIL` of `Hud.extractRenderState`**, not a Fabric `HudElement`, so notices survive `F1` (the `LevelLoadingScreen` early return does not hit `TAIL`).
