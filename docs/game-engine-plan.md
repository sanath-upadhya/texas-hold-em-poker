# Game engine plan

Dec 4, 2026 · Sanath

> This is the plan the game engine is being built from, copied from the shared planning doc. It is kept as written; where the code differs in a detail (for example the Valkey channel names), the code and `CLAUDE.md` are the reference.

## Summary

Build the engine as a pure Java state machine with no Spring, no database and no clock of its own, then run each table as a single-threaded "table actor" owned by exactly one backend server at a time. Ownership is a lease in Postgres with a fencing number, so a second server can never write to a table it lost. Every state change is appended to a per-hand event log in Postgres before anyone sees it, so a new owner can replay the hand after a crash.

Players connect over WebSocket to any server. A small message bus (Valkey, the open-source Redis) carries their commands to the owning server and the owner's events back out. Bots are just another source of commands, so the Practice tab drops in later without engine changes.

The work splits into four milestones: the pure engine, one server playing real hands, many servers with failover, then server-managed public tables on top.

## What exists today

The repo has the building blocks but no game logic, no table endpoints and no table screen yet (the lobby shows "No tables yet").

| Area | What is there | What the engine changes |
| --- | --- | --- |
| `model/` | `Card`, `Deck` (injected `Random`), `Player`, `Table`, `Hand`, `Pot`, `PlayerAction`, `BettingRound`, `EvaluatedHand` (result record only) | Keep `Card`, `Deck`, `HandRank`, `EvaluatedHand`. Replace the mutable `Player`/`Table`/`Hand`/`Pot` with immutable engine state records |
| Schema `V1` | `poker_tables`, `table_seats`, `chip_transactions`, `hands`, `hand_players`, `hand_actions`, `pots`, `pot_winners` | Keep as the finished-hand history. Add `table_leases` and `hand_events`. Seats need a bot option (today `user_id` must be a real user) |
| `logging/GameEventLog` | Log methods waiting for an engine | The table actor calls it on table open/close and hand start/finish |
| Infra | One backend, Postgres, nginx in front, Loki | Two or more backends behind nginx, plus Valkey |
| Dependencies | Spring MVC, JPA, Security (JWT) | Add `spring-boot-starter-websocket` and a Valkey client |

## Engine core

The engine is one function: `decide(state, command, now) -> (newState, events)`. It lives in a new `engine/` package with no Spring, no I/O and no threads, so the same code runs on any server, in unit tests, in replay after a crash, and later in bot simulations.

**State.** `TableState` is an immutable record: config (blinds, ante, seats, action clock), seats (player id, stack, sitting in or out, bot or human), button position, hand number, and the current `HandState` if a hand is running. `HandState` holds the shuffled deck, board, hole cards, each player's contribution this street and this hand, who is to act, the last full raise size, and the action deadline.

**Commands in, events out.** Commands are `SitDown`, `StandUp`, `SitOut`, `SitIn`, `StartHand`, `Act(fold, check, call, bet x, raise to x, all-in)` and `Timeout`. Events are facts such as `HandStarted`, `HoleCardsDealt`, `ActionTaken`, `StreetDealt`, `PotsAwarded`, `HandEnded`. An illegal command returns a rejection and changes nothing. The engine also exposes `legalActions(state, seat)` (call amount, min and max raise), which the UI and bots both use.

**Rules the engine must get right** (each gets its own tests):

- Blinds and antes, including heads-up (the button posts the small blind and acts first before the flop) and players who are short of the blind.
- Minimum raise equals the last full raise; an all-in that is smaller than a full raise does not reopen betting for players who already acted.
- Side pots built from each player's total contribution, folded chips stay in the pot, and an uncalled bet is returned.
- When all remaining players are all-in, the board runs out with no more betting.
- Showdown order (last aggressor shows first; later players show only if they beat or tie what was shown, else muck; everyone shows if anyone is all-in), split pots, and the odd chip to the first winner left of the button. After a hand, a player whose cards stayed hidden may show them until the next hand starts.
- Hand evaluator: best 5 of 7 cards, returning the existing `EvaluatedHand`. Checking all 21 five-card combinations is fast enough here; it is tested against the known counts of every hand category over all 2,598,960 five-card hands.

**Randomness and hidden cards.** The deck is shuffled with `SecureRandom` when the hand starts and the shuffled order is stored in the `HandStarted` event, so replay is exact. Events carry a visibility (everyone, one seat, or server only). The server sends each player a view with only their own hole cards; the deck order never leaves the server.

**Bots.** A bot is a seat flagged as a bot with a `BotPolicy` that takes the player's view and `legalActions` and returns an action. The table actor asks the policy after a short think delay and submits a normal `Act` command, so bots go through exactly the same rules as people.

**Safety checks.** After every command the engine asserts chip conservation (stacks plus pots always equal the chips bought in). Property tests play many thousands of random hands with random bots and check that invariant, that no card is dealt twice, and that every hand ends.

## Running on multiple backend servers

Recommended: one owner per table, many gateways. Each table is run by exactly one server at a time, in memory, on one thread. Every server also accepts WebSocket connections for any table and relays to the owner.

```mermaid
flowchart TB
    players["Players: browser, later the mobile app"]
    nginx["nginx spreads sockets across servers"]
    a["<b>Server A</b><br/>Gateway for its players<br/>Owns tables 1 and 2"]
    b["<b>Server B</b><br/>Gateway for its players<br/>Owns table 3"]
    c["<b>Server C</b><br/>Gateway for its players<br/>Takes over if A or B dies"]
    valkey["<b>Valkey: live messages only</b><br/>Per-table commands, read by the owner<br/>Per-table events, read by every gateway<br/>Losing it pauses updates, never chips"]
    pg["<b>Postgres: the source of truth</b><br/>table_leases: owner, epoch, expiry<br/>hand_events: every change, before broadcast<br/>Seats, chip balances, hand history"]
    players -- "WebSocket + login ticket" --> nginx
    nginx --> a & b & c
    a & b & c --> valkey & pg
```

A player on Server C at table 3 sends an action over Valkey to Server B, which applies it, saves it to Postgres, then publishes the result back to every gateway.

**Options considered.**

| Approach | How it works | Verdict |
| --- | --- | --- |
| Owner per table, any server is a gateway (recommended) | Lease in Postgres decides the owner; Valkey relays commands and events | Fast (in-memory), simple engine, clean failover; adds Valkey |
| Shared state in the database | Every action loads the table from Postgres, applies it, saves with optimistic locking, on whichever server got it | No owner to fail over, but action timers have no home, every action is a full round-trip, and conflicts on busy tables |
| Sticky routing to the owner | nginx hashes the table id so all players of a table hit the same server | No relay needed, but a player at two tables needs two sockets, and ownership still needs fencing when servers come and go |

**Table ownership.** A new `table_leases` row per table holds `owner_node`, `epoch` and `expires_at`. A server takes an unowned or expired lease with one conditional `UPDATE`, which also bumps `epoch`. The owner renews every 3 seconds; the lease expires after 10. Servers spread tables by claiming free ones up to a per-server limit, and hand some back on a graceful shutdown.

**Fencing.** Every write the owner makes to `hand_events` and the history tables includes its `epoch`, and the insert only succeeds if the lease row still has that epoch. A server that paused (long GC, network split) and lost its lease therefore cannot write; it notices the failed write, drops the table and closes its sockets for it.

**Rebalancing.** Each server writes a heartbeat row (`server_nodes`: node id, table count, last seen) every few seconds. Every 30 seconds a server compares its count with the average of the live servers. If it has more than 10% above average, it marks a few tables (at most 5 per round, quietest first) for handoff. A marked table finishes its current hand, starts no new one, saves its state and releases its lease. A server below average claims it, which takes a second or two. Players stay connected the whole time because their sockets go through gateways, not through the owner. A server only claims tables while it is below average, so tables don't bounce back and forth. Graceful shutdown uses the same handoff for all of its tables.

**Concurrency inside a server.** Each table actor has a mailbox and processes one command at a time on its own virtual thread (Java 21). The engine never needs locks. Timers (action clock, next hand delay, bot think time) are just scheduled `Timeout` or `StartHand` messages into the same mailbox, and each carries the hand number and action sequence so a stale timer is ignored.

**Persistence and recovery.** The actor appends each command's events to `hand_events (table_id, hand_no, seq, epoch, payload jsonb)` and commits before broadcasting. When the hand ends it writes the existing history tables (`hands`, `hand_players`, `hand_actions`, `pots`, `pot_winners`) and the new seat stacks in one transaction. A server that takes over a table loads the seats and replays the current hand's events through the same `decide` function, then resumes the action clock from the stored deadline. Players see a pause of up to about 10 seconds and no lost chips.

**Chips across servers.** A buy-in moves chips from `users.chip_balance` to the seat stack in one transaction with a `BUY_IN` row in `chip_transactions` (the existing `version` column guards concurrent edits). Cash-out does the reverse when a player stands up. During a hand, chips only move inside the table's state.

**Realtime path.** A player's WebSocket lands on any server through nginx. That server checks the JWT, subscribes to the Valkey channel `table:{id}:events`, and publishes the player's commands to `table:{id}:commands`, which only the owner listens to. The owner sends each event once; each gateway filters it into the per-player view before writing to the socket. All of this sits behind a `TableBus` interface, with an in-memory version for a single server and tests.

**Why Valkey and not only Postgres.** Postgres `LISTEN/NOTIFY` could carry the messages and avoid a new service, but it holds a connection per listener and caps payloads at 8 KB. Valkey pub/sub is the standard tool for this and is one small container. Postgres stays the only source of truth; losing Valkey drops live updates for a moment but never chips or hands.

## Client protocol

REST handles everything that is not time-critical; one WebSocket per browser tab carries play for all of the player's tables.

| Channel | Messages |
| --- | --- |
| REST (existing JWT) | List tables, table details, sit down with a buy-in, stand up and cash out, hand history |
| WebSocket `/ws`, client to server | `subscribe {tableId, lastSeq}`, `act {tableId, commandId, handNo, seq, type, amount}`, `sitOut`, `sitIn`, `ping` |
| WebSocket, server to client | `snapshot` (the player's full view), `event {tableId, seq, ...}`, `rejected {commandId, reason}`, `pong` |

- **Sequence numbers.** Every event has a per-table `seq`. On (re)connect the client sends the last `seq` it saw; the server replies with the newer events, or a fresh `snapshot` if too much was missed.
- **Idempotent actions.** `commandId` is a client-made UUID. The owner remembers recent ids, so a retry after a dropped connection or a failover is applied at most once. `handNo` and `seq` make a stale click (meant for an earlier turn) fail with `rejected` instead of acting.
- **Auth.** The browser can't set an `Authorization` header on a WebSocket, so the client first gets a short-lived ticket over REST and passes it when connecting. Add `/ws` to `SecurityConfig` and make sure nginx forwards the upgrade headers.
- **Core stays React-free.** The socket client, reconnect logic and a reducer that turns events into a table view go in `frontend/src/core/table/`, so the planned Capacitor app reuses them.

## Milestones

Each milestone is its own PR (or a few), and each ends in something you can run.

```mermaid
flowchart TB
    m1["<b>1. Pure engine</b> (engine/ package only)<br/>Evaluator, betting rules, side pots, showdown<br/>Random-bot simulations, chip-conservation tests<br/>No Spring, no database, no UI"]
    m2["<b>2. One server plays</b> (single backend)<br/>Table actor, action clock, event log, hand history<br/>WebSocket and REST, buy-in, cash-out, simple bots<br/>Table screen in the app, Playwright test of a hand"]
    m3["<b>3. Many servers</b> (leases, relay, failover)<br/>Table leases with fencing, Valkey relay, gateways<br/>2 backends in Compose; busy servers hand off tables<br/>Kill a server mid-hand: hand resumes, chips intact"]
    m4["<b>4. Public tables</b> (thin layer on top)<br/>Server-managed tables at fixed stakes in the lobby<br/>Opens another table when the others fill up<br/>Private player-made tables later, same engine"]
    m1 -- "Gate: 100,000 simulated hands with no rule or chip errors" --> m2
    m2 -- "Gate: a person plays full hands against bots in Docker (Practice tab can start here)" --> m3
    m3 -- "Gate: the kill test passes in the CI docker-stack job" --> m4
```

Milestone 1 is pure Java and needs no design changes later. Milestone 2 already writes the event log and runs every table through the `TableBus` interface, so milestone 3 swaps in the leases and Valkey without touching the engine.

## Decisions

Sanath answered the open questions on 3 Dec 2026.

| Question | Decision | What it means for the build |
| --- | --- | --- |
| Message bus | Add Valkey | One Valkey container shared by all servers, as in the drawing above |
| Where servers run | Several Docker hosts | Each host runs the backend with its own node id (from an env var). One nginx in front lists every backend host; Postgres and Valkey run once and every host connects to them over the network |
| Action clock | 30 s per decision, 45 s time bank | Stored per table (`poker_tables.action_timeout_ms`, `time_bank_ms`). Public tables come in Normal (30 s + 45 s) and Turbo (15 s + 20 s) speeds, picked with a lobby switch |
| Scale | About 100 tables per server | Each server claims up to 100 table leases. To grow, start the backend on another Docker host and add it to nginx: it picks up free tables on its own. Postgres and Valkey become the limit only at many thousands of tables |
| Practice tables | In memory, free chips | Practice tables skip leases, `hand_events` and chip balances. They live on the player's own server and vanish on restart, so bots never need user rows in the database |

One caveat on adding hosts: existing tables stay where they are until a server restarts or hands some back, so a new host first fills up with new tables. Milestone 3 includes rebalancing (see "Rebalancing" above), so busy servers hand tables to the new host between hands.
