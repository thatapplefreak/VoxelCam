# VoxelCam

VoxelCam is a **client-only Fabric mod** for **Minecraft 26.3** (Java 25, LGPLv3): an in-game screenshot manager with rename/delete, keyless sharing, burst capture + animation export, automatic moment capture, and big screenshots.

- **Pre-2.0 reference**: Version 2.0.0 was a ground-up port of a LiteLoader mod. The deleted 1.x implementation (`src/com/`) is preserved in git history: `git show 95c1b19:src/com/thatapplefreak/voxelcam/<path>`.
- **Domain truth**: Read `GLOSSARY.md` and relevant `docs/adr/` entries before changing behavior or naming concepts.

## Commands & Verification

Run tests first before and after code changes:

| Command | What it runs | Notes |
| --- | --- | --- |
| `./gradlew test` | JUnit 5 unit tests (`src/test/java`) | No live client; check reported test count, not only exit code (a broken classpath leaves it `NO-SOURCE`). |
| `./gradlew runClientGameTest` | Fabric client game tests (`src/gametest/java`) | **Not run by `./gradlew build` or `check`.** Must be invoked by name. |
| `./gradlew build` | Compile + jar (`build/libs/voxelcam-<version>.jar`) | Green `build` does **not** prove client game tests pass. CI invokes `test`, `runClientGameTest`, and `build` separately. |
| `./gradlew runClient` | Launches dev client with mod loaded | Use for manual checks or visual inspection when a game test cannot express a check. |
| `./gradlew vscode` | Regenerates `.vscode/launch.json` | Loom-owned; hand edits are overwritten. |

### Inspecting Minecraft 26.3 APIs

Minecraft 26.1+ is **unobfuscated** — there are no mappings (`Yarn` ended at `1.21.11+build.6`) and no `mappings` block in `build.gradle`. Verify any vanilla signature directly against the client jar with `javap -p` (omitting `-p` hides private members):

```bash
URL=$(curl -s https://piston-meta.mojang.com/mc/game/version_manifest_v2.json \
  | python3 -c "import json,sys;d=json.load(sys.stdin);print([v['url'] for v in d['versions'] if v['id']=='26.3'][0])")
curl -s "$(curl -s "$URL" | python3 -c "import json,sys;print(json.load(sys.stdin)['downloads']['client']['url'])")" -o mc.jar
javap -p -classpath mc.jar net.minecraft.client.gui.components.Button
```

## Source Layout

Loom's `splitEnvironmentSourceSets()` is enabled deliberately to match Fabric's 26.3 example mod layout (ADR-0010).

```text
src/main/resources/     fabric.mod.json, lang, textures   (no Java)
src/client/java/        all mod code (com.thatapplefreak.voxelcam.client.*)
src/client/resources/   voxelcam.mixins.json
src/test/java/          JUnit 5 unit tests (no live client)
src/gametest/java/      Fabric client game tests
src/gametest/resources/ test mod fabric.mod.json (id: voxelcam-gametest)
```

Expected consequences of keeping `src/main/java` absent (do not "fix" these):

- `compileJava` is `NO-SOURCE` and `build/classes/java/main` never exists; the launch warning *"Class path entries reference missing files"* is expected.
- The `test` source set extends `main`, so `build.gradle` explicitly adds the `client` output to its classpath.
- All mod packages live under `com.thatapplefreak.voxelcam.client.*` with no `common` package.

## Universal Conventions

- **Indentation**: Tabs for all source and build files.
- **Comments**: Explain *why* (a constraint, vanilla quirk, or rejected alternative), never what the line mechanically does.
- **No chat output**: Capture feedback goes to `CaptureStatus.post(kind, key, args...)` (ADR-0013); screen errors belong on that screen (`RenamePopup` stays open on refusal; delete refusal writes to the manager's details line via `reportDeleteResult`).
- **Translations**: Add every new player-facing string to **both** `src/main/resources/assets/voxelcam/lang/en_us.json` and `en_pt.json`.
- **Locale safety**: Pass `Locale.ROOT` explicitly for all machine-parsed or machine-written strings (case folding `"IMAX"` fails under `tr`; bare `SimpleDateFormat` emits non-ASCII digits or non-Gregorian years that break `\d` regexes). Only player-facing display formatting uses the system locale.
- **Terminology**: Use `GLOSSARY.md` terms in issues, test names, and UI strings (e.g., "big screenshot", never "oversized screenshot").
- **AI disclosures**: Any change affecting AI-generated code, text, translations, or assets must update `AI_DISCLOSURE.md` and the `README.md` AI section in the same commit, and match Modrinth Project Settings → Disclosures before release.

## Known Dead Ends

- **`voxelcam.json` exists and is load-bearing**: Do not assume "no config file exists" (true only in 2.0.0–2.3.0). Since 2.4.0, `VoxelCamConfig` persists capture, manager, HUD, and automatic-capture settings. `gradle.properties` remains build-time only.
- **No data generation**: `configureDataGeneration()` was removed in 2.2.0; all assets are hand-written. Do not re-add it.
- **`fabricApi { configureTests { ... } }` is load-bearing**: It creates the `gametest` source set and `runClientGameTest`. Tune the `clientGameTest` run config only in a **separate** `loom` block placed *after* `configureTests` (naming it inside the earlier `loom` block fails with a duplicate-name error).

## Subsystem Rules

Detailed invariants live in `.agents/rules/` and load automatically by file pattern or task topic:

| Rule file | Trigger | Scope |
| --- | --- | --- |
| `.agents/rules/mc26-api-traps.md` | `glob` (`src/**/*.java`, Gradle files) | Java 25, unobfuscated 26.3, SDL, `renderpearl`, retained-mode GUI, `setInitialFocus` |
| `.agents/rules/capture-and-hud.md` | `model_decision` | `BigScreenshot` state machine, `CaptureMenu` + dial labels, `CaptureStatus` HUD |
| `.agents/rules/burst-and-animation.md` | `model_decision` | `Burst`, `PngEncoder`, `AnimatedPng`, `AnimatedWebp`, `SmallerShareCopy`, PNG `iTXt` metadata |
| `.agents/rules/auto-capture.md` | `model_decision` | `AutoCapture`, `MomentTrigger`, `BossBarTracker`, `ArrivalWatch`, death/cooldown invariants |
| `.agents/rules/manager-sharing-config.md` | `model_decision` | `GuiScreenShotManager`, caches, popups, `SharePopup`/`CatboxUploader`, `PhotoButton`, `VoxelCamConfig` |
| `.agents/rules/testing-and-release.md` | `model_decision` | Test seams, gametest quirks, Vulkan/OpenGL checks, manual pre-release checklist |

## Agent Skills

`.agents/skills/` vendors pristine upstream [`mattpocock/skills`](https://github.com/mattpocock/skills) (`a4351dd`, v1.3.2, MIT) so they stay unmodified and easy to refresh. When running them in Antigravity, apply this mapping:

- **Skill calls**: `"Call the Skill tool with X"` → `lookup_skill` (or `lookup_skills` when loading two skills together, e.g., `grilling` and `domain-modeling`).
- **Subagents**: Fresh-context subagent steps → `invoke_subagent` (`self` for writes, `research` for read-only; use `workspace: "share"`/`"branch"` where supported locally, or `/swarm` when coordinating parallel workers).
- **Commands & rules**: `/clear` → start a new chat (`/new` in CLI); built-in `/grill-me` takes precedence over the vendored `grill-me` skill (use `/grilling` or `/grill-with-docs` for the round-based frontier interview). When skills reference `CLAUDE.md` or coding standards (`/code-review`, `/retro`, `/setup-matt-pocock-skills`), target `AGENTS.md` and `.agents/rules/*.md` (respecting the 24 KB per-file cap and `glob`/`model_decision` triggers).

### Issue tracker

Issues live in GitHub Issues on `thatapplefreak/VoxelCam`. See `docs/agents/issue-tracker.md`.

### Triage labels

Five default triage roles (`needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`). See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: root `GLOSSARY.md` and `docs/adr/`, maintained via `/domain-modeling`. See `docs/agents/domain.md`. Read ADRs before modifying anything they govern — several record decisions that look like mistakes until you know the constraint.
