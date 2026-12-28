---
trigger: glob
globs: "src/client/java/**/*.java, src/gametest/java/**/*.java, build.gradle, gradle.properties"
description: "Minecraft 26.3, Java 25, SDL, renderpearl, and retained-mode GUI API traps for VoxelCam mod and gametest code."
---

# Minecraft 26.3 & Environment API Traps

Verify unfamiliar signatures against the unobfuscated 26.3 client jar with `javap -p` rather than guessing from class names.

## Java 25 & Build Target

- **Target Java 25 (class version 69)**: `options.release` and `fabric.mod.json`'s `depends.java` stay at `25` (Minecraft 26.1+ bundles Java 25). A jar compiled for the wrong class version runs in dev (Loom inherits `JAVA_HOME`) but is rejected by Fabric Loader on stock installs. Verify release jars with `javap -v`.
- **Gradle JDK mismatch**: Newer JDKs can run Gradle, but older ones fail with `error: release version N not supported`. In VS Code, this is usually the Java extension's bundled JDK pinned in gitignored `.vscode/settings.json` via `java.import.gradle.java.home`.
- **No mappings**: `compileOnly` is used directly for optional mod APIs like Mod Menu (`VoxelCamModMenu`); there is no Loom `modCompileOnly` remapping step in 26.3.

## Rendering & GPU (`com.mojang.renderpearl`)

- **Renderpearl package move (26.3)**: `GpuSurface`, `CommandEncoder`, `GpuDevice`, `GpuBuffer`, and `GpuTextureView` live in `com.mojang.renderpearl.api.*`, with Vulkan support (`com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface`) alongside OpenGL. `RenderSystem`, `NativeImage`, `Window`, and `RenderTarget` remain in `com.mojang.blaze3d`.
- **Pre-blit injection descriptor**:
  `Lcom/mojang/renderpearl/api/device/GpuSurface;blitFromTexture(Lcom/mojang/renderpearl/api/commands/CommandEncoder;Lcom/mojang/renderpearl/api/textures/GpuTextureView;)V`
  No mod source imports `renderpearl` types; keep the dependency confined to this `@At` target string.
- **Frame lifecycle (26.2–26.3)**: `runTick` handles ticks; `renderFrame(Z)V` runs `extract` → `executePendingTasks` → `GameRenderer.render()` (no-arg in 26.3; `GameRenderer.update(DeltaTracker)` runs earlier) → `getColorTextureView` → `blitFromTexture`. `RenderTarget.blitToScreen` no longer exists.
- **Main render target vs swapchain**: Use `Minecraft.gameRenderer.mainRenderTarget()` (there is no `Minecraft.getMainRenderTarget()`). `Minecraft.windowSurface()` is the swapchain surface, not the render target.
- **Framebuffer resize**: Call `Window.setWidth`/`setHeight` (which set `framebufferWidth`/`Height`), then call **both** `GameRenderer.resize` and `Minecraft.framebufferSizeChanged()`. On 26.x, `framebufferSizeChanged()` only recalculates GUI scale and does not resize the main render target; `resizeGui` is GUI-only and is not a substitute.

## SDL Input & Native Dialogs (GLFW Removed in 26.3)

- **No GLFW**: `org.lwjgl:lwjgl-glfw` is gone. Never import `org.lwjgl.glfw.*`.
  - Key codes and actions come from `InputConstants` (`KEY_DELETE`, `KEY_BACKSPACE`, `KEY_F2`, `KEY_LEFT`, `KEY_RIGHT`, `KEY_RETURN`, `KEY_NUMPADENTER`, `KEY_ESCAPE`, `PRESS`, `RELEASE`, `REPEAT`).
  - `InputConstants.Type.KEYSYM` is now `Type.KEYBOARD` (`SCANCODE` is gone).
  - `InputConstants.isKeyDown` no longer takes a `Window` argument.
  - `Window.handle()` returns an SDL window pointer; raw platform access uses `org.lwjgl.sdl.*` (e.g., `SDLMouse.SDL_HideCursor()` / `SDL_ShowCursor()`).
- **Async Save-As dialog (`SDLDialog.SDL_ShowSaveFileDialog`)**: `lwjgl-tinyfd` was removed with GLFW. SDL's dialog invokes its callback asynchronously on an undocumented thread:
  1. **Never allocate dialog arguments on `MemoryStack`**: stack frames are gone before the callback fires and SDL does not copy filters. `malloc` the filter struct, its strings, and the default location, and free them — plus the callback itself — **inside the callback**.
  2. **Cancel vs failure**: A non-null **empty** file list is a user cancel; a `null` list is an error. Keep these distinct so cancels do not report failure on `SharePopup`.
  3. **Window caption**: `SDL_ShowSaveFileDialog` accepts no title (shows OS default caption); a custom title requires `SDL_ShowFileDialogWithProperties`.

## Utility & Retained-Mode GUI Changes

- **`Util` / `Util.OS`**: `net.minecraft.util.Util.OS` is telemetry-only; behavior methods like `openFile(File)` are gone. Use `NativeShare.openFolder` / `openFolderCommand`.
- **`DisplayInfo`**: Uses record-style accessor `title()`, not `getTitle()`.
- **Current screen**: Read `Minecraft.gui.screen()` (there is no `Minecraft.screen` field or getter).
- **Retained-mode GUI (26.x+)**: Widgets extract render state instead of drawing directly:
  - `Screen.extractRenderState(GuiGraphicsExtractor, ...)` (not `render`)
  - `Button.extractContents`, list entries `extractContent`
  - Draw primitives: `text`, `centeredText`, `blit`, `fill` (extraction still runs on the render thread, so `ScreenshotImageCache.uploadPending()` remains safe there).
- **Custom buttons**: `AbstractButton.extractWidgetRenderState` is `final` and does not paint the button plate. Custom buttons must call `extractDefaultSprite(context)` inside `extractContents`.
- **Single blur per frame**: Never call `extractBackground()` inside `Screen.extractRenderState()`; `Screen.extractRenderStateWithTooltipAndSubtitles` already calls it, and repeating it throws `"Can only blur once per frame"`.
- **Initial text-field focus**: Override the no-arg `setInitialFocus()` hook rather than calling `setInitialFocus(field)` from `init()`. Both `Screen.init(int, int)` and `rebuildWidgets()` invoke `setInitialFocus()` *after* `init()`; calling both turns the override into a no-op (`AbstractWidget.nextFocusPath` returns `null` for an already-focused widget) and causes keyboard navigation to tab off the field.
