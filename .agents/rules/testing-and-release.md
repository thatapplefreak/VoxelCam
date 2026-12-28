---
trigger: model_decision
description: "Load when writing or running JUnit unit tests, Fabric client game tests, checking graphics backends (OpenGL/Vulkan), debugging visually with runClient, or running the pre-release verification checklist."
---

# Testing Patterns & Pre-Release Verification

## Automated Test Suites

Run both suites explicitly — `./gradlew build` runs `test` (via `check`) but **never** runs `runClientGameTest`:

1. **`./gradlew test`** (`src/test/java`): Plain JUnit 5 over Minecraft-free logic (`net.minecraft.util.Util.OS` loads outside the game). Verify the reported test count is non-zero, not just exit code 0 (missing client classpath wiring makes it `NO-SOURCE`).
2. **`./gradlew runClientGameTest`** (`src/gametest/java`): Launches a real client covering title/pause buttons, manager rendering/focus/shortcuts, plain + 2× big + burst captures, share popup, rename dialog focus/failure/selection, settings screen/config persistence, capture status HUD pixel checks, and automatic moment captures.

### Client Game Test Wiring & Constraints

- **Separate API version**: `fabric-client-gametest-api-v1` is not bundled in `fabric-api` and is pinned separately in `gradle.properties` as `client_gametest_version`. Read its build suffix (e.g., `+131f8d475d`) from the pinned `fabric_version` POM rather than guessing.
- **No `Checkbox` clicks**: `clickScreenButton` matches only `Button` and `CycleButton` — `Checkbox` passes the `AbstractButton` filter and is silently skipped. Use `CycleButton` for toggleable settings (`GuiAutoCaptureSettings`) so the matcher finds it by plain translation key while the label shows live state (`Death: ON`). Plain `Button`s with formatted substitutions (e.g., big-screenshot size button in `SettingsScreenTest`) are equally unclickable by key.
- **Package-private seams over mocking**: Extract package-private seams instead of mocking Minecraft:
  - `CatboxUploader.upload(File, URI)` (tested against loopback `com.sun.net.httpserver`, which also reproduces HTTP-200 refusals)
  - `NativeShare.copyTo` / `targetPath` / `revealCommand` / `openFolderCommand` (`NativeShareTest` runs harmless commands with known exit codes; `copyPath` is tested end-to-end via real clipboard in `SharePopupTest`)
  - `ScreenshotHandler.writeOrDiscard`, `BigScreenshot.deferRestore` / `beginReadback` / `completeReadback`
  - `ScreenshotImageCache.dispositionOf` / `isLoading`
  - `VoxelCamIO.nameCollides` / `selectionFor`, `FilmstripLayout`
  - `AutoCapture.gateFor(ScreenKind, ...)` / `shouldArm` / `markVisited` / `arrivingKind`, `ArrivalWatch`, `BossBarTracker` (flattens `Component` → `String` and passes game time + dying flag as primitives), `VoxelCamConfig.snapshot`
- **Visual inspection fallback**: When a check cannot be automated, temporarily add a tick counter in `VoxelCamClient` that calls `client.setScreenAndShow(...)` and `Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), img -> img.writeToFile(file))`, run `./gradlew runClient`, inspect the PNG, and remove the scaffolding before finishing. Prefer adding a game test whenever feasible.

## Pre-Release Verification Checklist

### 1. Test both graphics backends (OpenGL & Vulkan)

Minecraft 26.3 chooses its backend automatically (`preferredGraphicsBackend` in `options.txt` is wiped by `deleteGameTestRunDir`). Because `BigScreenshot` readback correctness depends on GPU timing, test the alternate backend via launch args in the `clientGameTest` block:

```groovy
programArgs "--graphicsBackend", "vulkan"
```

Confirm the log prints `Graphics backend forced to vulkan by launch argument` (MoltenVK on macOS) and all game tests pass on both backends.

### 2. Verify Java 25 bytecode class version

Run `javap -v` on classes inside the release jar (`build/libs/voxelcam-<version>.jar`) and confirm **major version 69** (Java 25).

### 3. Manual in-game checks (intentionally outside automated tests)

Verify these by hand before cutting a release:

- **SDL Save-As dialog**: Async callback path, cancel vs error status, and malloc/free-in-callback lifecycle (leaks are silent; unreachable by tests).
- **Cursor visibility after Capture Menu**: Hold `F2`, release, then open inventory — confirm the cursor is visible (`SDL_HideCursor` is global and vanilla never clears it).
- **File manager reveal & fallback**: Real `open -R` / `explorer.exe /select,` and `NativeShare.openFolder` fallback.
- **Live upload result branch**: `SharePopup` catbox upload UI flow (no injectable endpoint on the popup; `SharePopupTest` presses only "Copy file path").
- **Automatic capture triggers in real play**:
  - **Advancement**: Earn one in-game (`MomentCaptureTest` invokes `AutoCapture.fire` directly, so `ToastManagerMixin`'s `instanceof AdvancementToast` branch is only verified live, though mixin resolution is checked by `defaultRequire: 1`).
  - **Death**: Die normally and watch the capture timing (`DEATH_PENDING_TIMEOUT_FRAMES` was chosen without measurement and fails silently).
  - **Portal arrival & boss kill**: Walk through portals and defeat a boss (Ender Dragon and raid packet sequences are unit-tested only in `BossBarTrackerTest`; `MomentCaptureTest` stages Wither, `/kill` with/without `immediate_respawn`, and 3 arrivals at render distances 5 and 12).

### 4. Modrinth AI disclosures (release blocker)

Modrinth previously unlisted VoxelCam for a missing AI disclosure (#67). `release.yml` cannot read or update this project setting. Before publishing a GitHub release:

1. Confirm `AI_DISCLOSURE.md` and `README.md` (AI disclosure section) match all AI usage in the release.
2. Confirm **Modrinth → Project Settings → Disclosures** matches `AI_DISCLOSURE.md` word for word.
