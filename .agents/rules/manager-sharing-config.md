---
trigger: model_decision
description: "Load when modifying GuiScreenShotManager, ScreenshotListWidget, ScreenshotMetadata, ScreenshotImageCache, CaptionFit, FilmstripLayout, LabelFit, RenamePopup, DeletePopup, SharePopup, NativeShare, CatboxUploader, MultipartBody, PhotoButton, VoxelCamConfig, GuiSettings, GuiAutoCaptureSettings, or VoxelCamModMenu."
---

# Manager UI, Sharing, Title Button & Config

## Screenshot Manager UI (`GuiScreenShotManager`, `ScreenshotListWidget`)

`GuiScreenShotManager` coordinates `ScreenshotListWidget` (left), preview (right), and bottom actions; `VoxelCamIO` owns file listing, selection, rename, and delete.

### Load-bearing invariants

1. **Route all GUI metadata and file mutations through `ScreenshotMetadata`**:
   - Nothing else in the GUI calls `Favorite` or `PngDimensions` directly (only `VoxelCamIO.isSelectedFavorite` stays uncached so game tests verify on-disk state).
   - Popups **must** rename/delete through `ScreenshotMetadata.renameSelectedAndForget` / `deleteSelectedAndForget` so every source/destination path (including burst frames) is evicted. Calling `VoxelCamIO.rename`/`delete` directly leaves stale stars, sizes, and dimensions on reused paths.
2. **Bound full-size previews in `ScreenshotImageCache` (not at call sites)**:
   - `MAX_FULL_SIZE` entries stay resident with LRU eviction (`get` updates recency so the active preview is never evicted). Thumbnails stay uncapped (viewport-bounded). `LOADED` is the sole handle on registered texture IDs — dropping a caller reference strands GPU textures.
3. **Decode off-thread, upload on render thread, and discard stale decodes**:
   - `GuiScreenShotManager.render()` calls `ScreenshotImageCache.uploadPending()` first.
   - `IN_FLIGHT` maps keys to claim numbers plus cache `generation`; `dispositionOf` is checked twice (before queueing on loader thread, before uploading on render thread) so un-cancellable stale decodes never register orphaned textures in `TextureManager`.
4. **Popup return, focus, and selection**:
   - Popups return via `client.setScreenAndShow(parent)`. The manager overrides `repositionElements()` → `rebuildWidgets()` to pick up renames/deletes on return.
   - Override `setInitialFocus()` to call `setInitialFocus(list)` (never `setFocused(list)` — an unfocused row sits outside the focus path, survives `clearFocus()`, and desyncs arrow movement from the highlight). Keep an active search field and cursor across rebuilds. Verified by `ManagerFocusTest`.
   - The manager's `selected` field is stale after popup edits: resolve through `VoxelCamIO.selectionFor` in `init()` and `refreshFiles()`. `VoxelCamIO.delete(listed)` picks the neighbor from the manager's filtered rows (important under favorites-only filter). The manager constructor calls `VoxelCamIO.forgetSelection()` so a fresh open lands on the newest screenshot, while popup returns reuse the same manager instance.
5. **Claim `F2` from vanilla global keys**:
   - `KeyboardHandler.keyPress` offers presses to `Minecraft.handleGlobalKeyPress` before `Screen.keyPressed`. `MinecraftClientMixin` returns `false` at `HEAD` when `GuiScreenShotManager.claimsFromGlobalKeys` claims `F2`. Verified by `RenameShortcutTest` pressing the real key.

### Layout, truncation & filmstrip

- Content splits on the golden ratio (`preview : list = φ : 1`) with `MIN_LIST_WIDTH` floor below ~430 GUI px (~80 px row text at 854×480).
- `CaptionFit` drops whole facts lowest-rank first (leaving `…`) and truncates inside free text only (name, advancement title). Details rank: animation → moment → location → dimensions → size → file name; capture time outranks date; dimensions outrank size.
- Below ~362 GUI px, `FilmstripLayout.actionWidth` narrows the Set as Key / Export column so one cell fits; buttons switch to `.short` keys via `LabelFit.keyFor` (Rename, Set as key, Export animation, search hint — Delete and Share are left to vanilla's button scroll). Cells paint after widgets, so cell count is never forced up to 1. Arithmetic lives in Minecraft-free `FilmstripLayout` (`FilmstripLayoutTest`).
- `filmstripCells` is cached across frames to avoid listing the folder every extraction; call `forgetFilmstripCells()` whenever the folder is re-listed and after Set as Key.

## Keyless Sharing (`SharePopup`, `NativeShare`, `CatboxUploader`, `MultipartBody`, ADR-0001)

Four credential-free targets:

- `NativeShare.saveCopy`: Async SDL Save-As dialog on calling thread; file copy on `Util.ioPool()` (see `.agents/rules/mc26-api-traps.md` for malloc/free and cancel-vs-error rules).
- `NativeShare.revealInFileManager`: `open -R` / `explorer /select,`, falling back to `NativeShare.openFolder`.
- `NativeShare.copyPath`: Vanilla clipboard (**text only**).
- `CatboxUploader`: Keyless `catbox.moe` upload. Refusals arrive as **HTTP 200** with an error body — validate success by requiring an `https://` prefix.
  - **Streaming without heap buffering**: `MultipartBody.streamFile` builds framing halves spliced around the file via `BodyPublishers.concat(ofByteArray, ofFile, ofByteArray)` (`ofFile` checks existence eagerly). Keep unused `MultipartBody.addFile` intact — it is the byte-for-byte test oracle for `MultipartBodyTest.streamedFramingSplicesBackIntoTheBufferedBody`.
  - **Timeouts & size limit**: Timeout scales with file size (`CatboxUploader.timeoutFor`, because catbox responds only after receiving the full body). Files over 200 MB fail eagerly with `TooLargeException` (the one failure `SharePopup` explains with a reason).

## Title-Screen & Pause-Screen Button (`PhotoButton`)

- `VoxelCamClient` registers `ScreenEvents.AFTER_INIT` and adds `PhotoButton` via `Screens.getWidgets(screen).add(...)`.
- Locates vanilla's centered icon-button row (friends, language, accessibility) **by shape at runtime** (square, `PhotoButton.SIZE`) because those button classes are non-public.
- Shifts existing buttons left by half a slot and places `PhotoButton` at the right end using the row's measured pitch so the group stays centered (`TitleScreenButtonTest`). Falls back past the bottom full-width row for menu-replacing mods.

## Configuration & Settings (`VoxelCamConfig`, `GuiSettings`, `GuiAutoCaptureSettings`, `VoxelCamModMenu`)

Persists 10 settings to `FabricLoader.getConfigDir()/voxelcam.json` (Gson): burst seconds, big-screenshot size, sort mode, favorites-only, 4 per-trigger booleans + `autoCaptureCooldownSeconds`, and `captureStatusHud`.

- **Single source of truth**: Only 3 settings mirror session statics (`Burst.getSeconds()`, `BigScreenshot.getSize()`, `SortMode.current()`). The other 7 live solely on `VoxelCamConfig.current()`, with `MomentTrigger` lambdas pointing straight at flat fields so JSON stays readable and iteration stays uniform.
- **`saveCurrent()` / `snapshot()` trap**: `saveCurrent()` constructs a fresh `VoxelCamConfig` and copies non-static fields via package-private `snapshot()`. Missing a field silently overwrites it with its default on every save (and `roundTripsThroughDisk` will not catch it). **Rule**: Every new config field requires a line in `snapshot()` AND an assertion in `snapshotKeepsTheSettingsThatHaveNoSessionStatic`.
- **Defaults as field initializers**: Keep defaults as Java field initializers so older `voxelcam.json` files lacking new keys retain defaults instead of Gson zero/`false`.
- **Sequenced atomic saves**: `saveCurrent()` runs on `Util.ioPool()` with a calling-thread sequence number; `saveIfNewest` locks, drops stale snapshots, and atomically replaces `voxelcam.json` via `voxelcam.json.tmp`.
- **Keep unit-test setters Loader-free**: `Burst.setSeconds`, `BigScreenshot.setSize`, and `SortMode.setCurrent` deliberately do **not** call `VoxelCamConfig.saveCurrent()` (avoids touching `FabricLoader` in unit tests). Call `saveCurrent()` explicitly at player-facing mutation sites (capture menu ring, `BigScreenshotCommand`, manager sort/favorites toggles). `load()` on startup does not write back.
- **Settings UI**: `GuiSettings` (manager gear button or optional `VoxelCamModMenu`) lays out rows block-centered on `height / 2` without scrolling (with an "Automatic capture…" row opening `GuiAutoCaptureSettings`). Room for ~3 more rows at smallest scaled height; `SettingsScreenTest` resizes to 320×240 and fails if any widget overflows off-screen.
