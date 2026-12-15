# Contributing

## How work flows

1. **Plan first for larger features.** Write a short plan (and, for screens, a mockup) and agree on it before building. Small, clear changes can be built directly.
2. **One branch per pull request**, made from an up-to-date `master` and named after the work: `feature/<short-description>`, `fix/…`, `docs/…` or `chore/…`. Never reuse a branch for a later PR, and never commit to `master`.
3. **Build and run every check** that applies (below), then commit.
4. **Push** the branch. `auto-pr.yml` opens the pull request to `master`.
5. **Wait for CI.** `ci-ok` is the only required check. The owner reviews and merges on GitHub.

Large features are usually split into a short chain of PRs (for example the bots: hand log, tuning, admin tab, training environment, model training, model in the app), each reviewable on its own.

## Checks before a commit

| Changed | Run |
|---|---|
| Backend | `cd backend && ./mvnw test` with Docker running (otherwise database tests are skipped, and still exit 0) |
| Frontend | `npm run format:check && npm run lint && npm run typecheck && npm test && npm run build` (in Docker if there's no Node: see [Getting started](getting-started.md#run-the-checks)) |
| Backend endpoints or DTOs | Start the stack and run `npm run gen:api`; commit the regenerated types |
| The Java engine | `./mvnw -pl holdem-engine test -Dtest=ParityFixturesTest -Dparity.write=true`, then fix `training/holdem/` until its tests pass |
| Bot strategy | `BotStrengthSimulationTest` (Hard > Medium > Easy) |
| Training | `python -m pytest -q`, `ruff check .`, `ruff format --check .` in `training/` |
| Screens, nginx or infra | Start the stack and check in a real browser (Playwright), on a phone size and a desktop size |

## Conventions

### Backend

- Package by feature (`friends/`, `chat/`, …), each with its controller, service and DTOs. The engine stays free of Spring.
- Response DTOs are named `*Response`.
- Errors are RFC 9457 problem details, with field errors under `errors`: throw web-basics-starter's `InvalidFieldException`, `ConflictException`, `TooManyRequestsException` or `NoSuchElementException`, and map new game-specific exceptions in `web/ApiExceptionHandler`.
- New public endpoints must be added to `permitAll` in `config/SecurityConfig`; everything else needs a token.
- Use the injected `Clock` for anything time-based (never `Instant.now()`), so tests can move time (`MutableClock`).
- Chips are `long` / `BIGINT`; cards are two-character codes (`As`, `Td`).
- Schema changes are new Flyway migrations only (see [Data model](data-model.md#rules-for-migrations)).
- Logging: SLF4J, one line per event as `Thing happened: key=value ...`. Never log passwords, codes or tokens; mask emails with `LogValues`.
- API tests extend `support/ApiTestBase` (MockMvc, rolled back after each test; `RecordingEmailSender` captures codes).

### Frontend

- Mobile first; touch targets at least 44 px; real buttons and labelled fields.
- Use the design tokens (`frontend/packages/ui/theme.css`, the game's own in `src/index.css`), not raw colours.
- Keep `src/core/` free of React (it will be shared with the mobile app).
- Tests use Vitest and Testing Library; `src/test/helpers.tsx` has `renderApp(path, session)` with the real routes and a mocked `fetch`.

### Secrets and personal data

- Never commit secrets, `.env` files, real accounts or real email addresses. Use made-up ones in tests, docs and examples.

### Documentation

- `CLAUDE.md` is the short map of the code; `docs/` is the longer version. Update both when a change makes them wrong.
