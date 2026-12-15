# Documentation

Texas Hold'em poker in the browser, played with play chips: a Java/Spring Boot API, a React single-page app, and practice bots that learn from the hands people play.

Start with [Getting started](getting-started.md) to run it, then [Architecture](architecture.md) for how the pieces fit together.

| Document | What it covers |
|---|---|
| [Getting started](getting-started.md) | Requirements, running the stack, running parts from an IDE, test accounts, running every check |
| [Architecture](architecture.md) | Tech stack, the services, how a table runs across several backends, request and WebSocket flow, frontend structure |
| [Features and game rules](game-rules.md) | What a player can do (tables, practice, private tables, friends, chat, history, leaderboard, top-ups) and the poker rules the engine enforces |
| [API reference](api.md) | Every REST endpoint by area, the `/ws` WebSocket protocol, errors, and how the frontend types are generated |
| [Data model](data-model.md) | The Postgres tables, how they relate, and the migration rules |
| [Bots and the trained model](bots-and-training.md) | Bot difficulties and styles, nightly tuning, the trained model (head start, PPO self-play, ONNX, acceptance), the Train bot model workflow, and how admins pick a brain |
| [Security](security.md) | Sign-up and login, tokens, roles, locking and deleting accounts, secrets, what is logged |
| [Operations](operations.md) | Docker Compose services and volumes, configuration, CI and the other workflows, logs in Grafana/Loki, production settings and HTTPS, deploying, backups and restarts |
| [Alerts](alerts.md) | What alerts exist and where they go (email, Telegram, quiet hours), their settings, and what to do when each one fires |
| [Setting up the production server](vps-setup.md) | Step by step from a fresh Debian VPS to the app on HTTPS: SSH, firewall, Docker, DNS, backups, first deploy |
| [Reusable libraries](libraries.md) | The jars and npm packages other projects can use, how to add them, how to release them (`libs-v*` tags) and the one-time Maven Central and npm setup |
| [Contributing](contributing.md) | Branches, checks, pull requests, and the conventions the code follows |
| [Roadmap and known gaps](roadmap.md) | What is still to do, and what must change before real production |
| [Game engine plan](game-engine-plan.md) | The original design the engine and the multi-server tables were built from (kept as written) |

`CLAUDE.md` at the repository root is the short map of the code that coding assistants read; these documents are the longer version for people. When the two disagree, the code is right: fix the document.
