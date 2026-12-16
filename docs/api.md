# API reference

The backend serves a JSON REST API under `/api` and one WebSocket at `/ws`. This page lists every endpoint and what it is for. For exact request and response shapes, use the Swagger UI at http://localhost:8080/swagger-ui.html (machine-readable at `/v3/api-docs`). The root [README](../README.md#api) has worked examples for registration, login and the profile.

## Conventions

- **Authentication.** Every endpoint needs `Authorization: Bearer <accessToken>` except those marked *public*. Tokens come from login or registration and last 4 hours.
- **Roles.** `/api/analytics/**` needs the Analytics or Admin role; `/api/admin/**` needs Admin. Others get `403`.
- **Errors** are [RFC 9457](https://www.rfc-editor.org/rfc/rfc9457) problem details: `status`, `detail`, field errors under `errors` (keyed by field), and extra fields where useful, such as `attemptsRemaining` or `retryAfterSeconds`. A `500` includes `requestId`, which matches the `X-Request-Id` header and the logs.
- **Money** is whole chips (`long`). **Cards** are two-character codes: rank `23456789TJQKA` and suit `cdhs`, for example `As`, `Td`.
- **Times** are ISO-8601 instants in UTC.
- Practice tables use **negative table ids** (minus the `practice_tables` row id), so they never clash with real tables.
- Response DTOs are named `*Response`, and every field is marked required in the OpenAPI document, so the generated TypeScript types have no optional fields that are really always there.

## Auth (`/api/auth`, public)

| Method and path | What it does |
|---|---|
| `POST /register` | Step 1 of sign-up: `username` (3–32 letters, digits or `_`), `email`, `password` (8–72 characters), `acceptTerms` (must be `true`: 18 or older and agrees to the Terms and Privacy policy; the version is stored with the account); optional `inviteCode` (a player's own invite code, `400` on `inviteCode` if it doesn't work) and `tableInviteCode` (the private table link the visitor came from; ignored if it no longer works). Emails a 6-digit code; `202` with `registrationId` |
| `POST /register/verify` | Step 2: `registrationId` and `code`. Creates the account (50,000 chips, random avatar) and logs in; `201` with the token and user. With an invite that still works, records who invited them and makes the two friends |
| `POST /register/resend` | A new code (at most one per 60 s and 5 per hour per address) |
| `POST /login` | `login` (username or email) and `password` (a keyed hash of the address is kept 90 days for the invite bonus checks); `401` for any wrong combination, `403` if the account is locked, `429` with `retryAfterSeconds` after 10 failures for the account or 30 from the address in 15 minutes |
| `POST /password-reset` | Emails a reset code. Unknown addresses get the same answer and no email |
| `POST /password-reset/confirm` | Code and new password |
| `POST /password-reset/resend` | A new reset code, same limits as registration |

Codes last 10 minutes and allow 5 wrong tries.

## The signed-in player (`/api/users/me`)

| Method and path | What it does |
|---|---|
| `GET /me` | The profile: username, email, chip balance, avatar, role, chat and appear-offline settings |
| `PUT /me/avatar` | Pick one of the preset avatars (`Avatar` enum) |
| `PUT /me/password` | `currentPassword` and `newPassword` |
| `PUT /me/appear-offline` | Hide or show online status to friends |
| `PUT /me/table-chat` | Show or hide table chat |
| `PUT /me/tours/{tour}` | Remember that a guided tour (`lobby`, `table`, `practice`, `profile`, `history`, `leaderboard`) was finished or closed; `toursSeen` on the profile lists them. 404 for another id |
| `PUT /me/terms` | Agree to the current Terms and Privacy policy; `termsAccepted` on the profile turns true (false = the app asks first) |
| `POST /me/delete` | Delete the account (needs `password`). The row is anonymised and kept so history stays whole |
| `GET /me/top-up`, `POST /me/top-up` | Whether a free top-up is available (and when the next one is), and take it |

## Tables (`/api/tables`)

| Method and path | What it does |
|---|---|
| `GET /` | Tables you can see: public ones and private ones you are a member of |
| `GET /speeds` | The clock speeds (Normal, Turbo) |
| `GET /levels` | Public stake levels with their tables |
| `POST /levels/{levelId}/play?speed=turbo` | Deal me in at this level (see [Play](game-rules.md#public-tables)) |
| `GET /{tableId}` | The table as you see it: seats, stacks, board, your own cards, legal actions, clock |
| `POST /{tableId}/seats` | Sit down: `seat` and `buyIn` |
| `DELETE /{tableId}/seats/me` | Stand up; your stack goes back to your balance |
| `POST /{tableId}/sit-out`, `POST /{tableId}/sit-in` | Sit out or back in |
| `POST /{tableId}/actions` | Act: `type` (`FOLD`, `CHECK`, `CALL`, `BET`, `RAISE`, `ALL_IN`) and `amount` (the "raise to" total for bets and raises) |
| `POST /{tableId}/show-cards` | Show your hidden cards after the hand |
| `POST /socket-ticket` | A one-time ticket for `/ws`, valid 30 seconds |

These work on every backend; the request is forwarded to the table's owner and times out after 5 s.

## Practice (`/api/practice`)

| Method and path | What it does |
|---|---|
| `GET /options` | Levels, speeds, difficulties and the most bots |
| `GET /` | Your current practice table, if any |
| `POST /` | Start one: `levelId`, `speed`, and `bots` (each with a difficulty and style) |
| `DELETE /` | End it |
| `POST /rebuy` | Free rebuy |
| `PUT /coach` | Turn the coach on or off (`on`), saved for the player and applied to their practice table at once; returns `on` and the table's state (null without a table) |

At a practice table the state's `coach` (for its player only) has `on`, `hint` on their turn (`winPercent`, `neededPercent`, `move` + `amount`, `reason`, `made`, `draw`, `startingTopPercent`, `reads` = what each bot that bet likely holds) and `note` on their last move (`played`, `suggested`, `verdict` GOOD / COULD_BE_BETTER / COSTLY, `cost` in chips) until their next move. The app words them.

Play then goes through `/api/tables/{id}` and `/ws` like any table, for its player only.

## Private tables (`/api/private-tables`)

| Method and path | What it does |
|---|---|
| `GET /options` | Levels, seat range and speeds to choose from |
| `GET /`, `POST /` | Your private tables; open one (`name`, `levelId`, `seats`, `speed`) |
| `GET /{tableId}` | One table (members only) |
| `POST /{tableId}/invite-code` | A new invite link (the old one stops working) |
| `POST /{tableId}/close` | Close it after the running hand (host only) |
| `GET /invites/{code}`, `POST /invites/{code}/join` | See a table from its link; join it |
| `GET /{tableId}/players?q=`, `GET /{tableId}/friends` | Host: search players to invite; your friends with their table status |
| `GET /{tableId}/invites`, `POST /{tableId}/invites`, `DELETE /{tableId}/invites/{inviteId}` | Host: list, send and cancel invites by username |
| `GET /invitations` | Invites you received, with `pollSeconds` |
| `POST /invitations/{inviteId}/accept`, `/decline` | Answer an invite |

## Friends (`/api/friends`)

| Method and path | What it does |
|---|---|
| `GET /` | Friends (with `online`, `lastSeenAt` and `activity`: `kind` `PUBLIC` with the table as `placeId`/`placeName`, `PRIVATE` or `PRACTICE`), requests received and sent, `pollSeconds` |
| `GET /search?q=` | Players by name (2+ letters), each with your relation to them |
| `POST /requests` | Send a request by username (asking someone who asked you makes you friends) |
| `POST /requests/{id}/accept`, `/decline`; `DELETE /requests/{id}` | Answer or cancel a request |
| `DELETE /{username}` | Remove a friend |

## Invites

| Method and path | What it does |
|---|---|
| `GET /api/invite-codes/{code}` (*public*) | Who an invite code is from, for the sign-up page: `username`, `avatar`, and `tableName` for a private table's code. Any case, spaces and dashes are fine; `404` if it doesn't work |
| `GET /api/invites` | Your invite `code` (made the first time; the link is `/invite/{code}`) and `joined`: who signed up through your invites, newest first (`username` null for a deleted account, `fromTable` for your private table's link, `bonus` = `WAITING` with `handsPlayed`, `PAID` with `bonusChips`, `HELD`, `NOT_PAID` with `reason`, or `EXPIRED`), plus the rules (`bonusChips`, 0 = off; `handsNeeded`, `monthlyCap`), `paidThisMonth`, `earnedChips`, and `paused` (the code brought too many sign-ups at once; its link doesn't work until an admin unpauses it) |
| `GET /api/invites/notices`, `POST /api/invites/notices/dismiss` | The lobby's notices for an inviter (`JOINED`, `PAID` with `chips`) until dismissed |
| `POST /api/invites/code` | A new invite code; links with the old one stop working |

## Chat mutes (`/api/chat/mutes`)

`GET /` (your muted players), `GET /search?q=`, `PUT /{username}` (mute), `DELETE /{username}` (unmute). Chat itself goes over `/ws`.

## History, leaderboard, analytics

| Method and path | What it does |
|---|---|
| `GET /api/hands?source=real\|practice&before=&size=` | Hands you were dealt into, newest first, paged by `before`. `real` (default) = public and private tables; `practice` = your own practice hands (last 90 days), with negative ids and `practice: true` |
| `GET /api/hands/stats` | Your totals (real hands) |
| `GET /api/hands/{handId}` | One hand with every action; `404` if you weren't dealt in. A negative id is one of your practice hands: bots are named by difficulty ("Hard bot"), their cards show only at showdown, and the pot is worked out from the chips |
| `GET /api/coach?source=real\|practice\|both&period=30\|90\|all` | The Coach (defaults `real`, `90`): style, numbers (VPIP, PFR, 3-bet, aggression, c-bet, fold to c-bet, went to showdown, won at showdown) with their winning ranges and sample sizes, hands played by seat, up to three leaks (codes, the frontend has the words) with example hands, strengths, real vs practice side by side, and a 12-week trend. Below `minHands` (30) most fields are empty. Cached a minute per player |
| `GET /api/leaderboard?period=week\|month\|all` | Top 50 and your own line (`you`) |
| `GET /api/analytics/summary?days=7\|30\|90&tz=<IANA zone>` | Analytics role: sign-ups (and `inviteSignUps` per day), active players, hands, deletions, per day in the viewer's zone, `invites` (sign-ups from invites, bonuses paid and their chips, not paid, held now), and who is playing now |

## Admin (`/api/admin`, Admin role)

| Method and path | What it does |
|---|---|
| `GET /staff` | Everyone above Player |
| `GET /users?q=&filter=all\|staff\|locked&page=` | Search players (emails masked) |
| `GET /users/{username}` | A player's page |
| `PUT /users/{username or email}/role` | Change a role (`role`, optional `reason`) |
| `POST /users/{username}/chips` | Add or remove chips (signed `amount`, required `reason`; at most 1,000,000, never below 0) |
| `POST /users/{username}/lock`, `/unlock` | Lock (required `reason`) or unlock an account |
| `POST /users/{username}/delete` | Delete an account (`reason` and `confirmUsername`) |
| `GET /actions?before=&size=` | The activity log |
| `GET /bots` | Bots overview: each difficulty's brain and goal, this week's results, last tuning run, the model on each server |
| `PUT /bots/brains` | Pick a brain (`RULES`, `TUNED`, `MODEL`) for some difficulties |
| `PUT /bots/tuning` | Pause or resume nightly tuning |
| `POST /bots/tuning/run` | Run tuning now (`409` if paused, off or already running) |
| `GET /bots/{difficulty}/history` | Tuned versions, newest first |
| `POST /bots/{difficulty}/rollback` | Make a new version with an older version's numbers |
| `GET /deploy` | What's live, the newest released version and the merges between them, the deploy helper's last check-in, the deploy waiting or running (with its step) and the latest 10 deploys |
| `POST /deploy` | Deploy latest (optional `note`): asks the server's deploy helper to deploy the newest release (`409` if the helper isn't checking in, the site is up to date, or a deploy is waiting or running) |
| `POST /deploy/cancel` | Cancel the deploy that's waiting (`409` once the server started it) |
| `GET /invites` | Admin › Invites: `held` bonuses (oldest first: inviter, player, `reason` `SAME_IP`/`MANY_FROM_IP`, hands so far, `self` = your own invite), this month's `topInviters` (sign-ups, bonuses paid, chips), `pausedCodes`, and the rules |
| `POST /invites/{id}/allow` | Let a held bonus through (optional `reason`): paid now if the player already has the hands (the monthly cap still applies), else it waits for them; expired if the 30 days are over. Returns the new `state` and the updated tab. `404` no such invite, `409` not held or your own |
| `POST /invites/{id}/deny` | Refuse a held bonus (required `reason`); not paid, reason `DENIED`. Same errors |
| `GET /users/{username}/invites` | A player's invites: `code`, `pausedAt`, `invitedBy`, who they invited with each bonus (and `decidedBy`), this month's count and chips earned |
| `POST /users/{username}/invite-code/reset`, `/unpause` | A new invite code for the player (a paused one stays paused), or let a paused code work again (optional `reason`; `409` if it isn't paused or it's your own) |

An admin can't change, adjust, lock or delete their own account, decide their own invite bonus or unpause their own code, or remove the last active admin. Every change is written to the append-only activity log.

## Other public endpoints

- `GET /actuator/health` (and `/liveness`, `/readiness`): health checks. From outside, nginx serves it as `GET /health` (for UptimeRobot); nothing else under `/actuator` is forwarded.
- `GET /swagger-ui.html`, `GET /v3/api-docs`: API docs.

## WebSocket `/ws`

Open `/ws?ticket=<ticket>` with a ticket from `POST /api/tables/socket-ticket`. One socket can watch several tables. All messages are JSON with a `type`.

From the app:

| Message | What it does |
|---|---|
| `{"type":"subscribe","tableId":7}` / `"unsubscribe"` | Start or stop watching a table |
| `{"type":"act","tableId":7,"commandId":"<uuid>","action":"RAISE","amount":40}` | Act at the table |
| `{"type":"sitOut","tableId":7}` / `"sitIn"` | Sit out or back in |
| `{"type":"chat","tableId":7,"commandId":"<uuid>","text":"nice hand"}` | Send a chat message (seated players at public or private tables) |
| `{"type":"ping"}` | Keep alive; answered with `pong` |

From the server:

| Message | When |
|---|---|
| `{"type":"state","tableId":7,"state":{…},"events":[…]}` | After subscribing and after every change: the whole table as this player sees it, plus what just happened |
| `{"type":"chatHistory","tableId":7,"maxLength":200,"messages":[…]}` | After subscribing (latest 50 messages from the last 2 hours) |
| `{"type":"chat","tableId":7,"message":{…}}` | A new chat message |
| `{"type":"error","tableId":7,"commandId":"…","message":"…"}` | A command was refused |

The app reconnects with a fresh ticket when the connection drops. A locked or deleted account's socket is closed on its next message.

## Frontend API types

`frontend/src/core/api/` holds types generated from `/v3/api-docs`. After changing an endpoint or DTO, start the stack and run `npm run gen:api` (see [Getting started](getting-started.md#run-the-checks)), then commit the result with the backend change.
