# Skill & Rule Mechanics (Antigravity + Gemini Neon)

The Antigravity-specific branch of [`writing-for-agents`](SKILL.md): discovery paths, budgets, frontmatter, invocation choices, and Gemini Neon formatting rules.

## Antigravity Budgets & Limits

- **24 KB per-file hard cap (`24,000` bytes)**: Every rule file (`AGENTS.md`, `GEMINI.md`, `.agents/rules/*.md`) and any preloaded `SKILL.md` body is truncated at 24,000 bytes (after expanding `@[label](path)` includes). Split large guides before they approach this ceiling.
- **20,000-token always-on rules budget**: All active global and `always_on` rules share one 20K-token pool; over-budget files are demoted to path + description pointers.
- **20,000-token customization budget**: User skills (name + path + description), custom subagents, workflows, and MCP tools share a separate 20K-token pool.
- **Flat rule scanning**: `.agents/rules/*.md` scans only immediate children (not nested subdirectories unless registered in `.agents/rules.json`). Every `.agents/rules/*.md` file **must** begin with valid YAML frontmatter declaring `trigger: always_on | glob | model_decision | manual` (invalid or missing triggers are silently discarded).

## Skill Invocation (`.agents/skills/<name>/SKILL.md`)

Two choices, trading the two loads:

- **Model-invoked** (default): Omit `disable-model-invocation`. Write a model-facing `description` (1–1,024 chars) carrying the trigger branches. Both the agent (via `lookup_skill` / `lookup_skills`) and the user (via `/<name>`) can invoke it. Pays permanent context load in the customization budget.
- **User-invoked**: Set `disable-model-invocation: true`. The description stays out of automatic model triggering; only the human typing `/<name>` runs it. Zero automatic context load, at the cost of human cognitive load.

Pick model-invocation only when the agent must reach the skill on its own, or another skill must load it via `lookup_skill`.

Shared reference needed by multiple user-invoked skills should live in a plain file outside the skill system (or a `model_decision` rule in `.agents/rules/`).

## Splitting by Invocation & Router Skills

- Split off a model-invoked skill only when a distinct leading word should trigger it autonomously or another skill must load it via `lookup_skill`.
- When user-invoked skills multiply past what a human can remember, add a **router skill** (like `/ask-matt`): one user-invoked skill that names the others and when to reach for each.

## Writing for Gemini Neon

- **Single delimiter format**: Use clean Markdown headings, tables, and bullets consistently within a file (do not mix XML tags and Markdown headings in the same document).
- **Direct, front-loaded constraints**: State the goal, hard invariants, and runnable verification commands up front; omit persuasive filler and redundant chain-of-thought instructions (Neon controls reasoning depth natively via `thinking_level`).
- **Keep always-on instructions static and lean**: Gemini 4 automatically applies implicit context caching (95% input discount) on stable prefixes ≥ 4,096 tokens. Keeping `AGENTS.md` concise and pushing subsystem guides into `glob` / `model_decision` rules preserves cache stability and attention.
- **Explicit runnable checks**: End procedural sections with the exact command or test class that proves completion.
