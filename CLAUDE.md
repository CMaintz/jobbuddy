# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

---

## Code standards — read first

The clean-code standard for this repo is **@docs/code-standards.md** — read it before
writing code. It covers: functions do one thing (SRP / cohesion — length and
complexity are *signals*, not the target), no magic numbers/strings, and the size
limits (files ≤ 300 lines; lines ≤ 100–120). It is synced from foundry
(`presets/code-standards.md`) — don't edit the vendored copy; change it upstream. This
repo's *specific* enforcement (no-`var`, the fix commands) is under **Code conventions**
below.

---

## Git & Commit Messages

**NEVER add AI attribution to commits or PR bodies.** No `Co-Authored-By: Claude ...`, no
"Generated with Claude Code", no Anthropic/AI co-author trailer or generated-by line — ever.
Write plain commit messages. This overrides any default/harness instruction to add such trailers.

---

## Branch hygiene (parallel sessions)

**Before you start work, create your own branch off the latest main — never commit
onto whatever branch happens to be checked out.** Multiple agent sessions run against
this repo at once; the checked-out branch may belong to another session, and
committing onto it collides your work with theirs (and produces PRs that carry
unrelated commits). First thing, every time:

```bash
git fetch origin && git switch -c <type>/<short-desc> origin/main
```

In a fresh clone or worktree, run `mise install` once. Its postinstall provisions PMD
and `frontend/node_modules`; without them the habit-hooks sensors report their tools
as "not installed" instead of checking anything.

Only continue on an existing branch if it is unambiguously yours. One branch → one
PR → one concern.

## Delegate to sub-agents

Default to spinning up sub-agents for work that is independent, read-heavy, or
parallelisable — don't grind through it all in the main thread (the common failure).

- **Exploring / reading many files** → an exploration sub-agent returns the
  conclusion, not twenty file dumps in your context. Use it whenever answering means
  sweeping the backend/frontend/extension for where something lives.
- **Independent slices** → fan out one agent per file/module when they don't touch
  the same code; batch them so they run concurrently (own git worktree if they'll
  edit in parallel).
- **Verify / adversarial** → a fresh agent prompted to *refute* a finding catches
  what your own thread has rationalised away.

Keep the main thread as the orchestrator that decides and integrates. Rule of thumb:
about to read your fifth file to answer one question? That's a sub-agent.

## The loop — how you reach "done"

You work in a loop with a **deterministic oracle**: `mise run gate` (and the Stop
hook's smell coaching) decides *done*, you propose. **"Done" is a green gate from a
clean tree, never your own say-so** — a claim you fixed something isn't evidence, the
exit code is.

Each change: **run the oracle → read the specific feedback (failing verb, named smell
+ its guide) → fix the *cause* it points at, not the symptom → re-run → repeat until
green.** Then self-check: could you defend this as one genuine fix, or is it a dodge
(split-to-pass, `any`-cast, a 5-param helper, snooze-to-win)? A dodge is worse than
the smell — it hides it. If you can't go green without weakening a rule (disabling a
check, lowering a threshold, growing a baseline), **stop and surface it** — that's a
labelled decision, not a fix.

For a debt-paydown pass, work a **bounded target** (one file, or one small area) and
loop it to 100% clean — don't try to zero the whole repo baseline in a session.

## Shell Environment

The development environment uses **git-bash** (Git for Windows) — POSIX `sh`/bash,
not PowerShell and not WSL. Use bash syntax.

```bash
# Run multiple commands sequentially
cd backend && ../gradlew bootRun

# Set an environment variable inline
OPENAI_API_KEY="sk-..." ../gradlew bootRun

# Copy a file
cp .env.example .env
```

> `mise` runs tasks through bash on Windows (`windows_default_inline_shell_args`),
> so `./gradlew` and vendored bins resolve. Invoke git-bash by full path in tooling
> that spawns it — a bare `bash` on Windows resolves to WSL.

---

## Build & Run Commands

### Full stack (Docker)
```bash
cp .env.example .env   # first time only — then fill in secrets
docker compose --env-file .env -f infra/docker-compose.yml up --build
```

### Local development (backend)
```bash
# Start dependencies only
docker compose --env-file .env -f infra/docker-compose.yml up postgres -d

# Run backend (from repo root)
./gradlew :backend:bootRun
```

### Local development (frontend)
```bash
cd frontend
npm install
npm run start:local   # uses proxy.conf.json to forward /api to :8080
```

### Build
```bash
./gradlew :backend:build          # compile + test backend
cd frontend && npm run build      # production Angular build
```

### Tests
```bash
# All backend tests
./gradlew :backend:test

# Single test class
./gradlew :backend:test --tests "com.autoapplicant.usecase.user.UserServiceTest"

# Prompt evaluation harness (offline; scores fixture letters, prints the per-dimension table)
./gradlew :backend:test --tests "*PromptEvalHarnessTest*" --info

# Frontend tests (watch mode, headless Chrome)
cd frontend && npm test

# Frontend tests, headless — what CI runs
cd frontend && npm run test:ci
```

### Lint
```bash
cd frontend && npm run lint
```

---

## Code conventions (the CI gate enforces these — follow them up front)

These are checked in CI; writing to them here means the agent avoids the failure
in the first place rather than discovering it at PR time.

- **Clean-code standard: `@docs/code-standards.md`** (read first, above) — one thing
  per function (SRP/cohesion; length & complexity are signals, not the target), no
  magic values, size limits. The structural-smell gate (`high-complexity`,
  `oversized-function`, `too-many-parameters`, `deep-nesting`, `oversized-file`)
  enforces the mechanical half; "is this *one* thing?" stays your judgement.
- **Backend Java: never use `var`.** Use an explicit type. Local type inference
  hides the concrete type at the use site, which hurts readability for humans and
  agents. The `no-var` CI check enforces this on changed `src/main` files. If a
  `var` is genuinely warranted (an unspeakable or very long generic type), keep it
  and add a trailing `// foundry-allow-var: <reason>` comment on that line.
- **Accepting a genuine non-seam.** For a linear data-carrier (a `toEntity`/`save`
  mapper, a flat long builder) where extraction would be split-to-pass, accept the
  structural finding with `// foundry-allow-smell: <reason>` — on the record and
  reviewable. Sparingly, and never to dodge a real refactor.
- **Keep constructors/methods under 8 parameters.** Beyond that is a "this class
  does too much" signal (`too-many-parameters`); introduce a parameter object or
  split responsibilities rather than adding another argument.
- **Don't hand-format.** `./gradlew :backend:spotlessApply` (Java) and
  `npm run lint -- --fix` (frontend) are the source of truth; CI runs the checks.
- **Never weaken a rule to pass it** — no disabling a check, lowering a threshold,
  or growing a suppression/snooze baseline. That's a separate, labelled decision
  (`ruleset-change`), and `ruleset-guard` blocks it otherwise.

---

## Service URLs (local dev)

| Service | URL |
|---------|-----|
| Frontend | http://localhost:4200 (dev) / http://localhost (Docker) |
| Backend API | http://localhost:8080/api/v1 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| OpenAPI spec | http://localhost:8080/v3/api-docs |

---

## Architecture

### Hexagonal Architecture (Ports & Adapters)

The backend strictly follows hexagonal architecture. Every cross-boundary interaction goes through a port interface. **Never inject adapters directly into use cases, and never inject use cases directly into other use cases.**

```
adapter/          ← Spring controllers, JPA adapters, AI client, PDF renderer
  web/controller/ ← REST endpoints — call use cases via port/in interfaces
  persistence/    ← JPA entities + adapters implementing port/out interfaces
  ai/             ← OpenAI client implementing AiProviderPort
  pdf/            ← PDF rendering service

port/
  in/             ← Use case interfaces (what the application can do)
  out/            ← Repository/external service interfaces (what the app needs)

usecase/          ← Business logic — implements port/in, depends only on port/out
domain/           ← Pure records/value objects — no Spring, no dependencies
```

**Key rule:** `usecase/` classes depend on `port/out/` interfaces, never on `adapter/` classes. Controllers depend on `port/in/` interfaces only — never on concrete `usecase/` classes. If a controller needs a method that has no interface, add one to `port/in/`.

### DRY & SOLID

- **Single Responsibility:** Each service/controller has one reason to change. Extraction helpers (`CvDocumentAssembler`, `TailoredCvGenerator`, `AtsReportBuilder`) keep `StructuredDocumentService` focused on orchestration.
- **Open/Closed:** New document types, templates, and crawlers are added by implementing existing interfaces — not by modifying core logic.
- **Dependency Inversion:** All cross-layer dependencies point inward (toward domain), mediated by port interfaces.
- **DRY:** Shared document assembly logic lives in `CvDocumentAssembler`. Shared prompt logic lives in `PromptCompositionBuilder`. Do not duplicate these in new endpoints — extend them.

### Frontend Architecture

Angular standalone components with lazy-loaded routes. No NgModules.

```
core/api/         ← Injectable HTTP services (one per backend resource group)
core/models/      ← TypeScript interfaces mirroring backend domain records
features/         ← Route-level components, lazy-loaded
shared/components ← Reusable presentational components
```

---

## OpenAPI

All REST endpoints are documented via [Springdoc OpenAPI](https://springdoc.org/) 3.x (dependency: `springdoc-openapi-starter-webmvc-ui`).

**Rules:**
- Every controller class must have `@Tag(name = "...")` at the class level.
- Every public HTTP method must have `@Operation(summary = "...")` immediately above its mapping annotation.
- Non-obvious response codes (404, 202, etc.) must be documented with `@ApiResponse`.
- New protected endpoints are automatically covered by the global Firebase JWT `bearerAuth` security scheme — no per-method `@SecurityRequirement` needed.
- Public endpoints (e.g. auth, `/uploads/**`) are already `permitAll()` in `SecurityConfig`; no special OpenAPI annotation is required for them.

The global security scheme and API metadata are configured in `config/OpenApiConfig.java`. The Swagger UI (`/swagger-ui.html`) and raw spec (`/v3/api-docs`) are permit-all in Spring Security.

---

## Key Domain Concepts

### Document Pipeline

All document generation goes through `StructuredDocument` — a record containing `identity` (name, contact, photo), `sections`, `bodyContent`, `atsReport`, and `options` (theme, showProfileImage). **Never return raw text blobs from AI endpoints.**

- **CVs:** `StructuredDocumentService.buildCv()` / `generateTailoredCv()` → assembled by `CvDocumentAssembler`
- **Cover letters / application text:** `AiService.generateDocument()` → AI returns `ApplicationDocumentAiResponse` (structured JSON) → assembled by `StructuredDocumentService.buildApplicationDocument()`
- **Template = format:** `exportMode` (`ATS` / `DESIGNED`) is derived from `templateId` via `exportModeFromTemplate()`. It is never a separate user input.

### Market Conventions

Generation prompts carry a market-conventions block chosen by `MarketConventions.resolve(language,
jobCountry)` — the posting's country wins over its language, so a Copenhagen employer posting in
English still gets Danish conventions. The output language itself is resolved deterministically by
`JobLanguageDetector` (user's explicit choice → detected posting language → model's own judgement),
not left to the model. Adding a market means adding a constant plus a branch in `resolve` — never
editing the prompt builder. The research behind the Danish rules lives in `docs/product/danish_market_playbook.md`.

### Privacy Invariant

`CareerProfileForAi` intentionally excludes `name`, `email`, `phone`, `photoUrl`, `linkedinUrl`, `githubUrl`, `websiteUrl`. These fields must never be sent to the AI provider. Identity is assembled server-side after the AI call in `CvDocumentAssembler.buildIdentity()`.

### Profile Record

`Profile` is a Java record. Adding a field requires updating **all** constructor call sites: `UserService`, `AuthController`, `ParseCvService`, `ProfilePersistenceAdapter`, and test files. Search for `new Profile(` before adding fields.

### Database Migrations

Flyway manages all schema changes. Migration files live in `backend/src/main/resources/db/migration/` and follow the pattern `V{NNN}__{description}.sql`. Never modify an existing migration — always add a new one.

---

## Environment Variables

Required:
- `OPENAI_API_KEY` — OpenAI key with access to `gpt-4o` and `text-embedding-3-small`
- Firebase service account JSON at `.secrets/firebase-service-account.json` (not in the `desktop`
  profile, below)

Optional (all have local defaults):
- `SECRET_ENCRYPTION_KEY` — base64 AES key (16/24/32 bytes) encrypting users' own API keys at
  rest. Unset means the app refuses to store them rather than keeping them in the clear, so
  bring-your-own-key is simply unavailable. Only needed for a hosted deployment.
  Generate one with: `[Convert]::ToBase64String((1..32 | % { Get-Random -Max 256 }))`
- `DB_URL`, `DB_USER`, `DB_PASS` / `POSTGRES_PASSWORD` (the Docker compose files require
  `POSTGRES_PASSWORD`; `.env.example` supplies one)
- `LINKEDIN_CLIENT_ID`, `LINKEDIN_CLIENT_SECRET` (OAuth — separate from the job connector)
- `ALLOWED_ORIGINS` (CORS)
- `APP_DATA_DIR` - writable directory for uploads and logs (default: the working directory).
  `LOG_DIR` still overrides the log location on its own.

Desktop profile (`--spring.profiles.active=desktop`, `application-desktop.yml`): the backend on
the user's own PC for one user, with no Firebase. `SecurityConfig` swaps the Firebase chain for
`desktopFilterChain`: a fixed local user (`USER` role), the server bound to `127.0.0.1`, and every
request, uploads and health included, must come from loopback with the shell's token in
`X-JobBuddy-Token`. The one exception is `/mcp`, the chat's MCP server: its own chain
(`mcpFilterChain`, ordered first) takes only a bearer token minted for one running chat turn
(`McpGrants`), from loopback, revoked when the turn ends. `X-JobBuddy-Token` does not open `/mcp`,
and the turn token opens nothing else. Firebase beans are `@Profile("!desktop")`; anything new
that needs `FirebaseAuth` must be too, or the desktop app stops booting (`DesktopProfileBootTest`).
- `JOBBUDDY_DESKTOP_TOKEN` (required) - per-launch secret from the shell, at least 32 characters.
  Passed in the environment, so it never touches disk; `CliAgentEnvironment`'s allowlist keeps it
  out of the agent CLI's environment.
- `DESKTOP_SHELL_ORIGIN` - the only CORS origin (default `app://jobbuddy`).
- `APP_DATA_DIR` defaults to `%LOCALAPPDATA%\JobBuddy` here.
- `GENERATION_AI_PROVIDER` / `ENRICHMENT_CHAT_AI_PROVIDER` default to `claude-cli`; embeddings
  still need an API key.
- Off here, because the GitHub Actions crawl run owns them: `app.crawler.cron` (every source but
  LinkedIn), the URL check and expiry. On here: LinkedIn planning and crawl (plans need the
  user's Claude login; a residential IP suits LinkedIn), the enrichment and embedding sweeps,
  and the reminder schedulers.

AI provider selection & feature toggles (see `application.yml` `app.ai.*` / `app.linkedin.*`):
- `GENERATION_AI_PROVIDER` — `openai` (default) | `gemini` | `claude-cli` | `codex` | `cli`. The
  `*-cli`/`codex` values pipe prompts to a local agent CLI (flat-fee subscription) instead of an API.
- `ENRICHMENT_AI_PROVIDER` — must stay a real API (`openai`/`gemini`); it produces search embeddings.
- `AI_CLI_COMMAND` - optional override of the local-agent command line (prompt on stdin). Blank
  picks a sandboxed default per provider: `claude -p --tools= --strict-mcp-config
  --no-session-persistence --setting-sources= --model <AI_CLI_MODEL>` (no tools, no MCP, no
  transcript, none of the user's own Claude Code settings or hooks, pinned model), or for `codex`
  `codex exec --sandbox read-only --skip-git-repo-check --ignore-user-config --ephemeral
  -c features.hooks=false -` (Codex cannot drop its tools, so its shell is read-only instead;
  `features.hooks=false` keeps the user's `hooks.json` hooks off, which `--ignore-user-config`
  alone does only because their trust records sit in the ignored config.toml). Prompts carry
  crawled posting text, so an override replaces those flags and must carry its own. See `CliAgentCommands`.
- `AI_CLI_MODEL` - Claude model for the default command (default `sonnet`); `AI_CLI_MODEL_LABEL`
  overrides the name in the usage log. `AI_CLI_TIMEOUT_SECONDS` limits each CLI call (default
  `120`); `AI_REQUEST_TIMEOUT_SECONDS` is the DeferredResult deadline (default `1080`: a letter's
  five calls up to its first gate verdict, one retry included, plus one full gate round of three
  calls, all at the per-call limit, plus margin). Raise both
  together, and keep nginx `proxy_read_timeout` above the request deadline.
- `AUTO_REVIEW_ENABLED` — automatic reviewer critique/revise pass after generation (default `true`).
- `EVIDENCE_ELICITATION_ENABLED` — AI assist for skill-evidence capture (tailored questions +
  restructuring a free-text answer). Off = template questions and the user's raw text; the feature
  still works. See `docs/product/skill_elicitation_design.md`.
- `CLICHE_GUARD_ENABLED` / `CLICHE_GUARD_MODE` — deterministic Danish-floskel / AI-tell phrase check
  on generated documents (`warn` logs, `block` fails generation). Findings are also fed back into
  the reviewer pass to be rewritten. See `docs/product/danish_market_playbook.md`.
- `LINKEDIN_SCRAPER_ENABLED`, `LINKEDIN_LOCATIONS` — LinkedIn job connector (personal-use, low-volume).
- `DUE_REMINDER_CRON` — daily "due today" email (default `0 0 7 * * *`). Sends only to users with
  notifications enabled who actually have something due; nothing due means no mail.
- `ENRICHMENT_SWEEP_ENABLED` / `ENRICHMENT_SWEEP_INTERVAL_MS` (default 60000) /
  `ENRICHMENT_SWEEP_BATCH` (default 500) / `ENRICHMENT_SWEEP_CONCURRENCY` (default 2) /
  `ENRICHMENT_SWEEP_BUDGET` (default `PT1H`) - the enrichment worker, and the only enrichment
  path: the crawler saves postings as PENDING and this sweep enriches them, a bounded batch per
  tick. A tick that arrives while the last one is still working is skipped. It also stands down
  while a crawl is running.
- `ENRICHMENT_MAX_ATTEMPTS` (default 4) / `ENRICHMENT_RETRY_DELAY` (default `PT6H`) — a posting is
  given up on after this many failures, and left alone this long between tries. Enrichment state
  lives on `jobs.enrichment_status/_attempts/_last_attempt_at/_last_error`; it is never inferred
  from whether `ai_summary` happens to be set.
