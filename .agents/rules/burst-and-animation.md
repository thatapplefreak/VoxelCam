---
trigger: model_decision
description: "Load when modifying Burst, BurstFrame, PngEncoder, AnimatedPng, AnimatedWebp, FramePatch, AnimationPreview, SmallerShareCopy, ShareSizePopup, LateShare, PngTextChunk, Favorite, CaptureContext, ModProvenance, ShaderPack, or burst grouping in VoxelCamIO."
---

# Burst Capture, Animation Export & Embedded Metadata

## Burst Capture (`Burst`, `BurstFrame`, `PngEncoder`, ADR-0006)

- Captures 2–5 s (default 3 s, persisted as `burstSeconds`) at `Burst.FRAMES_PER_SECOND` (10 fps; 3 s = 30 slots spaced by `FRAME_INTERVAL_MILLIS`).
- `Burst.request()` reserves all slot filenames synchronously up front.
- `beforeBlit()` issues a frame on the first blit inside each slot's window (`dueSlot`), capped by `MAX_IN_FLIGHT` (each in-flight frame holds a full-resolution `NativeImage` until encoded on `Util.ioPool()`).
- **Skip, never catch up**: Slots missed while at `MAX_IN_FLIGHT` are skipped so frames never bunch; recorded timestamps preserve playback timing, and issue-order numbering keeps filenames contiguous.
- **No generation tag needed**: Late burst consumers only write to pre-reserved filenames.
- **Completion notice**: Waits in `frameCompleted` until every issued frame finishes (announcing on frame 0 would fire mid-burst due to IO pool races). An `abort` while later slots remain reports the burst was cut short (`completionNotice`) without guessing the cause (death, portal, and menu all fail the same gate) and stays short enough to fit the default window with the filename; skipped slots keep normal completion wording.
- **Burst PNG encoding**: Burst frames use `PngEncoder` (RGB when opaque, best of 5 PNG row filters, zlib level 6 — ~37% smaller than stb's `NativeImage.writeToFile`). Single captures still use vanilla's encoder.

### Grouping, Set as Key, Rename & Delete (`VoxelCamIO`)

- `VoxelCamIO` collapses burst groups by filename (one level deep) so search stays zero-I/O. The filmstrip orders frames by embedded `burstindex`.
- **Set as Key** (`VoxelCamIO.setAsKey`) swaps **bytes, not filenames**, with one exception (ADR-0006): each file's favorite flag is written back to its original path because the star belongs to the burst and is read from the key's path.
- **Rename / Delete**: Operate on the whole group (including `.webp` sidecars) with rollback.
- **One-level collapse guards**: Rename refuses both `VoxelCamIO.nameFoldsUnderAnotherScreenshot` (would hide a key frame under another shot, stranding its children) and `nameTakesInAnotherScreenshot` (would swallow an existing screenshot under the renamed file). `RenamePopup` enforces both.

## Animation Export (`AnimatedPng`, `AnimatedWebp`, `AnimationPreview`, ADR-0014)

- Writes `<key>_animation.png` (APNG) and `<key>_animation.webp` (lossless VP8L sidecar) beside the burst key via temp files, decoding one frame at a time on `Util.ioPool()` (`AnimatedPng.PixelDecoder` / `NativeImage`). Rejects frames with mismatched dimensions.
- **Order & timing**: Read strictly from `BurstFrame` tags, never filenames (Set as Key breaks filename order).
- **Patch encoding**: Frame 0 is full; subsequent frames are even-aligned `FramePatch` diffs (unchanged pixels transparent, RGBA `fdAT`, blend `OVER`, dispose `NONE`).
- **Tagging**: Tagged `voxelcam:animationframes`. Everything else in the mod treats the APNG as an ordinary frame-0 PNG. Set as Key and Export share one stacked column at the filmstrip's right end so Export costs zero filmstrip cells.
- **In-manager playback (`AnimationPreview`)**: `NativeImage` decodes only frame 0. `AnimatedPng.splitFrames` reconstructs each patch as standalone PNG bytes; the loader thread decodes and composites via `FramePatch.composite`, scales snapshots to ≤1024 px, and uploads one texture per frame. Only the selected animation is resident; the `ScreenshotImageCache` still (frame 0) renders seamlessly until frames land. APNGs using frame disposal remain stills.

### Animated WebP Sidecar (`AnimatedWebp`)

- Discord plays animated WebP but freezes APNG on frame 0. The WebP is a hidden sidecar (never listed in the manager): `AnimatedPng.webpBeside` keeps rename/delete (with rollback) and `SharePopup` in sync.
- Uses the same `FramePatch` diffs as APNG. Pure-Java lossless VP8L subset: subtract-green, per-16×16 predictor, hash-chain LZ77 (non-left/above distances encoded as `distance + 120`, skipping the 2D table), 1024-entry color cache, no meta prefix codes or color transforms (within 5–16% of libwebp, verified bit-exact against libwebp).
- **Test contract**: `AnimatedWebpTest` maintains a matching decoder for this exact subset — whenever you add a VP8L feature to `AnimatedWebp`, extend the test decoder in the same change.

### Discord Size Limit (`SmallerShareCopy`, `ShareSizePopup`, `LateShare`)

- When a shared WebP exceeds `SmallerShareCopy.DISCORD_LIMIT_BYTES`, **Save a copy** and **Get a share link** open `ShareSizePopup` (smaller copy recommended vs full resolution; Escape/Cancel aborts). **Reveal** and **Copy path** never prompt because they point at the file on disk.
- Re-renders from APNG composited frames, area-averaging down to a scale estimated from size (side ∝ √bytes, 15% headroom) and retrying smaller if still over. Saved to a temp folder as `<name>_discord.webp`, reused for subsequent sends, and deleted when `SharePopup` closes.
- **Lifecycle cleanup**: A screen replaced by death/disconnect receives `removed()` without `onClose()`. Hook cleanup on `removed()` too, excluding only the transition to its own `ShareSizePopup`. If `ShareSizePopup` itself is replaced, any generated temp copy stays until game exit. Late links/pending sends check `LateShare.popupStillOpen` before updating UI.

## Embedded PNG Metadata (`PngTextChunk`, ADR-0002)

All metadata (context, provenance, favorites, burst membership, moment tags) lives in `iTXt` chunks under `voxelcam:*` keywords, spliced after `NativeImage` writes the PNG.

### Load-bearing invariants

1. **Strip before inserting**: `PngTextChunk.embed` strips existing chunks with matching keywords before prepending new ones (`read` keeps the last value scanning forward, so prepending without stripping would freeze any toggled flag after one flip).
2. **Guard null keywords**: Skip foreign `iTXt` chunks with no keyword before calling `keys.contains(...)` (`Map.of` key sets throw on `null`).
3. **Single splice per capture**: Merge all capture tags into one splice.
4. **Preserve mtime on star toggle**: `Favorite.setStarred` is the only rewrite of an existing PNG and restores its `mtime` so date sorting does not move it.
5. **Privacy & optional mods**: `CaptureContext` records the server-list name and **never** the server address (ADR-0003). `ModProvenance` curates via denylist. `ShaderPack` reads Iris strictly via reflection (ADR-0009).
