# Data model

All data lives in one PostgreSQL 16 database. The schema is created and changed only by Flyway migrations in `backend/app/src/main/resources/db/migration/` (`V1__initial_schema.sql` to `V39__coach_hints.sql` today). Hibernate only checks that the entities match (`ddl-auto: validate`).

## Rules for migrations

- Never edit a migration that has been merged: add a new `V<next>__<what>.sql`.
- Chips are `BIGINT`; times are `TIMESTAMPTZ`; user ids are UUIDs.
- Prefer `CHECK` constraints for allowed values, so bad data can't get in from scripts either.
- Update the JPA entity in `persistence/entity/` in the same change, or the backend refuses to start.

### Module migrations

A reusable feature module (for example `friends-starter`) keeps its
own migrations instead of adding to the app's list: scripts in
`<module>/src/main/resources/db/modules/<name>/` with their own numbering from `V1__`, and their own
history table `flyway_<name>_history`. The module declares `ModuleMigration.of("<name>")` as a bean,
and `module-migrations-starter` runs every module's scripts right after the app's own, before JPA
starts (it supplies Spring Boot's Flyway migration strategy). Keep them out of `db/migration/`: the
app's Flyway reads every folder under it.

- Module tables store user ids as plain UUIDs, with no foreign key to `users` (a module never
  assumes whose users table it runs next to; see `UserDirectory`).
- When a module takes over tables the app's own migrations already made (friendships, sign-up and reset codes, chat mutes),
  the module's `V1__` creates them for new projects, and this app sets
  `module-migrations.modules.<name>.baseline-version: 1`: on the first start the module's history
  starts at version 1, its `V1__` is skipped and the existing rows are left as they are; only later
  scripts run. Nothing else happens on the server, and `deploy.sh` backs up the database before every
  deploy anyway. The app's old migrations stay as they are (merged migrations are never edited).
- `module-migrations.modules.<name>.enabled: false` skips a module; `module-migrations.enabled: false`
  skips them all.

## Overview

```mermaid
erDiagram
    users ||--o{ chip_transactions : "balance changes"
    users ||--o{ table_seats : sits
    poker_tables ||--o{ table_seats : has
    poker_tables ||--o{ hands : "hands played"
    hands ||--o{ hand_players : "dealt in"
    hands ||--o{ hand_actions : actions
    hands ||--o{ pots : pots
    pots ||--o{ pot_winners : winners
    users ||--o{ hand_players : ""
    poker_tables ||--o| table_leases : "owned by a server"
    poker_tables ||--o{ table_commands : "running hand log"
    poker_tables ||--o{ private_table_members : members
    poker_tables ||--o{ private_table_invites : invites
    poker_tables ||--o{ chat_messages : "chat, room = table id"
    users ||--o{ friendships : ""
    users ||--o{ referrals : "inviter, invitee"
    users ||--o{ chat_mutes : ""
    users ||--o{ admin_actions : "admin, target"
    users ||--o| practice_tables : "practice table"
```

## Tables by area

### Accounts

| Table | What it holds |
|---|---|
| `users` | Username, email, BCrypt password hash, `chip_balance`, `avatar`, `role` (`PLAYER`, `ANALYTICS`, `ADMIN`), `last_top_up_at`, `last_seen_at`, `appear_offline_since`, `show_table_chat`, `coach_hints` (the practice coach switch), `tours_seen` (guided tours finished or closed), `invite_code` (the player's own invite link, made the first time they look at it; cleared when the account is deleted), `invite_code_paused_at` (paused after `app.invites.code-pause-sign-ups` sign-ups in a day; the link and any new code don't work until an admin unpauses it) and `invite_code_unpaused_at` (the next pause counts sign-ups from here), `last_login_ip_hash` + `last_login_ip_at` (keyed hash of the last login's address, for the invite bonus checks; cleared after 90 days), `terms_version` + `terms_accepted_at` (the Terms version agreed to, `legal/LegalTerms.VERSION`; NULL = never, asked once in the app), `locked_at`, `deleted_at`. A deleted account keeps its row with its name and email anonymised, so hand history and the leaderboard stay whole |
| `pending_registrations` | Sign-ups waiting for their emailed code (the code hashed, its expiry, wrong attempts, sends this hour) and `details` (JSON: the Terms version and time ticked on the form, invite codes, the sign-up address hash). Removed when verified or expired. Owned by auth-starter (module migration `auth`, baselined at 1 here; V40 moved the game's columns into `details`) |
| `password_resets` | Password reset codes, same shape, with `account_id` (no foreign key; removed on account deletion). Owned by auth-starter |
| `chip_transactions` | Every change to a balance: `DEPOSIT`, `BUY_IN`, `CASH_OUT`, `BONUS` (sign-up), `TOP_UP`, `ADJUSTMENT` (by an admin, with a `note`), with `balance_after` |

### Tables and play

| Table | What it holds |
|---|---|
| `poker_tables` | Every real table: blinds, ante, seats, buy-in range, `status` (`OPEN`, `CLOSED`), `stake_level` and `speed` for public tables, `action_timeout_ms` / `time_bank_ms` (NULL = the defaults), and for private tables `host_user_id`, `invite_code`, `close_requested_at`. `empty_since` drives closing empty tables |
| `table_seats` | Who sits where and with what stack (`ACTIVE` or `SITTING_OUT`). Chips at a table are here, not in `users.chip_balance` |
| `table_commands` | The running hand's commands, one row each, so a table can be rebuilt after a crash. Deleted in the same transaction that writes the finished hand |
| `private_table_members`, `private_table_invites` | Who may see a private table; invites by username (`sent_at`, `declined_at`; an invite lapses 24 h after it was sent, and an accepted one becomes a member row) |
| `practice_tables` | Which backend runs a player's practice table. The table itself is only in memory |

### Hand history

| Table | What it holds |
|---|---|
| `hands` | One row per finished public or private hand: table, hand number, button, blinds, board, start and end |
| `hand_players` | Each player dealt in: seat, starting stack, hole cards, how they finished, hand rank, `net_result`, `cards_shown` (other players see the cards only if this is true) |
| `hand_actions` | Every action in order, including antes, blinds and returned bets (`HandActionType`); `street_total` is the "raise to" amount |
| `pots`, `pot_winners` | Each pot and who won how much |

The leaderboard and analytics read these tables (with indexes added in V16 and V20).

### Running across servers

| Table | What it holds |
|---|---|
| `table_leases` | Which backend owns each table, until when, and its epoch (every write checks it) |
| `server_nodes` | Each running backend's heartbeat and `max_tables` |
| `cluster_roles` | Jobs held by one backend at a time (the table manager, the nightly bot tuner) |

### Social

| Table | What it holds |
|---|---|
| `friendships` | One row per pair of players, either way: `PENDING` or `ACCEPTED`. Declining, cancelling or removing deletes the row. Owned by `friends-starter` (history `flyway_friends_history`, baselined at 1 here because the app's V21 made it) |
| `referrals` | One row per account that signed up through an invite: `inviter_id`, `source` (`PERSONAL` = the inviter's own link or code, `TABLE` = their private table's link, with `private_table_id`), `created_at`. The invite bonus: `state` (`WAITING`, `PAID`, `HELD`, `NOT_PAID`, `EXPIRED`) with `reason`, `hands_counted`, `bonus_chips`, `decided_at`, `decided_by` (the admin who allowed or denied a held one; reason `DENIED` = refused), `signup_ip_hash` (keyed hash, cleared after 90 days), and whether the inviter dismissed the lobby notices (`joined_seen`, `paid_seen`). A deleted account's rows stay |
| `chat_messages` | Chat at public and private tables (`room` = the table's id), deleted after 7 days. Owned by `chat-starter` (history `flyway_chat_history`, baselined at 1 here: the app's V24 made it as `table_chat_messages` and V41 reshaped it) |
| `chat_mutes` | Who muted whom. Owned by `chat-starter` like `chat_messages` |

### Admin and bots

| Table | What it holds |
|---|---|
| `admin_actions` | The activity log: role changes, chip adjustments, locks, unlocks, deletions, bot changes, deploys asked for or cancelled, and invite decisions (`INVITE_ALLOW`, `INVITE_DENY` against the inviter, `INVITE_CODE_RESET`, `INVITE_CODE_UNPAUSE`), with the reason. Append-only: a database trigger refuses updates and deletes. `admin_id` NULL means `scripts/set-role.sh` |
| `bot_hands` | Finished practice hands as JSON (the person's seat is marked `human`, with no user id), for the bots to learn from. Deleted after 90 days |
| `practice_hand_history` | Each player's own practice hands for the Coach: `user_id`, `played_at`, `big_blind`, `net_result` and the same hand JSON as `bot_hands`. Deleted after `app.coach.practice-retention` (90 days) and with the account |
| `bot_param_sets` | Versions of each difficulty's tuned numbers (version 0 = the shipped Rules numbers) |
| `bot_tuning_runs` | The outcome of every tuning run, per difficulty |
| `bot_brain_settings` | The brain an admin picked per difficulty (no row = the default) |
| `bot_tuning_state` | Whether tuning is paused, and whether a run is going (`running_since`, `running_node`) |
| `bot_model_nodes` | Each backend's trained-model status, written every minute |
| `deploy_helper` | One row: the deploy helper's last check-in, what's live and the newest released commit (written by `scripts/deploy-helper.sh` on the server) |
| `deploy_changes` | The merges between the live commit and the newest release, rewritten at each check-in |
| `deploys` | Every deploy: asked for in Admin (`requested_by`) or run from the command line (NULL), its status, the step it reached and why it failed. At most one waits or runs at a time (a partial unique index) |

## Where chips live

A player's chips are always in exactly one place: their balance (`users.chip_balance`) or a seat (`table_seats.stack`). Buying in and cashing out move chips between the two in one transaction, with a `chip_transactions` row. During a hand, the chips in the pot are inside the table's state and come back to the seats when the hand ends. Practice chips are never in the database.
