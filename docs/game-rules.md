# Features and game rules

All play uses **play chips**, which have no money value. A new account gets 50,000.

## Kinds of tables

| | Public tables | Private tables | Practice tables |
|---|---|---|---|
| Who opens them | The server (`TableManager`) | A player (the host) | A player, for themselves |
| Who plays | Anyone | Members: people who joined with the invite link or accepted an invite | One person against 1–8 bots |
| Chips | Real balance | Real balance | Free practice chips (100 big blinds, free rebuy) |
| Saved to hand history | Yes | Yes (marked private) | Yes, under History › Practice, for 90 days (and anonymously for the bots to learn from) |
| Counts on the leaderboard | Yes | No | No |
| Chat | Yes | Yes | No |
| Speeds | Normal, Turbo | Normal, Turbo, Relaxed | Normal, Turbo, Relaxed |

### Public tables

- Three stake levels, set in `app.public-tables.levels` (`application.yml`):

  | Level | Seats | Blinds | Buy-in |
  |---|---|---|---|
  | Penny Lane (`micro`) | 6 | 1 / 2 | 40 – 200 |
  | Main Street (`low`) | 9 | 5 / 10 | 200 – 1,000 |
  | High Rollers (`high`) | 6 | 50 / 100 | 2,000 – 10,000 |

- Each level has tables at each clock speed. The table manager keeps each level's minimum open, opens another table when every table at a level has at most one free seat, and closes extra tables that have been empty for 10 minutes.
- **Play** deals you in: the table you already sit at, else a free seat at the busiest table with room, else a new table. It buys in with the level's maximum, or your whole balance if that is less.
- **Join** opens a table so you can pick your own seat and buy-in; a full table offers **Watch**.
- Leaving a table returns your stack to your balance.

### Clock speeds

| Speed | Per decision | Time bank | Where |
|---|---|---|---|
| Normal | 30 s | 45 s | All tables |
| Turbo | 15 s | 20 s | All tables |
| Relaxed | No clock | None | Private and practice tables |

When the decision time runs out, the player's time bank (shared across all their decisions) starts; when that is gone, they check if they can, otherwise fold. A player whose time runs out on two turns in a row is sat out (still checked or folded in that hand, then dealt out) until they press I'm back, so someone who closed the tab doesn't keep paying blinds. A table copies its speed's clock when it opens, so changing the settings only affects new tables. The lobby's Normal/Turbo switch is remembered on the device.

### Private tables

- A host picks the blinds of a public level, 2–9 seats and a speed, and shares the `/join/{inviteCode}` link. Making a new link revokes the old one.
- The host can also invite players by username. The invite dialog searches the host's friends first (showing whether each is online or playing), then other players. An invitee sees the invite in their lobby and accepts (becoming a member) or declines. Unanswered invites lapse after 24 hours; a table has at most 20 waiting.
- Only members see a private table; to anyone else it doesn't exist (404).
- One open private table per host. It closes after 30 minutes with nobody seated, or when the host closes it: the running hand finishes, everyone is cashed out, and the table closes.

### Practice tables

- One person against 1–8 bots, each with a difficulty (Easy, Medium, Hard, or "mix 'em up") and a style from cautious to aggressive. See [Bots](bots-and-training.md).
- Everyone starts with 100 big blinds of practice chips, and the player can rebuy for free. A bot that goes broke is replaced after the hand.
- The table closes when the player ends it, opens another, or does nothing for 10 minutes.
- **Coach** (on until the player turns it off; the switch is saved per player). On the player's turn it shows their chance of winning against the hands the bots likely hold (read from their betting, the way the Hard bots read it), the share of the pot a call needs, and a suggested move with the reason. After each move it says whether it was good, could be better, or costly (about how many chips it gave up on average). Practice tables only.

## Poker rules the engine enforces

The game is No-Limit Texas Hold'em. The engine (`engine/TableEngine`) is the single source of these rules, and its Python copy in `training/holdem/` must match it exactly.

- **Blinds and antes.** Heads-up, the button posts the small blind and acts first before the flop. A player short of a blind posts what they have; the amount to call is still the full big blind. The button moves to the next player dealt in each hand (no dead button).
- **Betting.** Actions are fold, check, call, bet, raise and all-in. The minimum raise is the size of the last full bet or raise (at least the big blind). An all-in for less than a full raise does not reopen betting for players who already acted.
- **Pots.** Side pots are built from what each player put in over the hand; folded chips stay in the pot; any part of a bet nobody matched is returned first.
- **Run-out.** When at most one player can still bet, the remaining cards are dealt with no more betting.
- **Showdown.** The last bettor or raiser on the river shows first (or the first player left of the button if nobody bet). Each next player shows only if their hand beats or ties the best shown so far for a pot they can win; otherwise they muck and their cards stay hidden. If anyone is all-in, every hand is shown. Odd chips of a split pot go to the winners closest to the left of the button.
- **Show after the hand.** A player whose cards stayed hidden (won without a showdown, or mucked) may show them until the next hand starts.
- **Hand ranking.** Best five of seven cards, from high card to straight flush (the ace plays low in A-2-3-4-5).
- **Fairness.** The deck is shuffled with `SecureRandom` on the server. Each player only ever receives their own hole cards; the deck order never leaves the server. The engine checks after every command that no chips were created or lost.

Between hands there is a 4-second pause. Players can sit out (they keep their seat and are dealt out) and sit back in. A player whose clock runs out twice in a row is sat out. A player with no page of the site open for 5 minutes (a closed tab) is sat out, folded for on their turn, and stood up after the hand, with their chips back in their balance.

## Around the tables

- **Chip top-ups.** A player with under 1,000 chips in all (balance plus chips at tables) can top back up to 10,000, once per 24 hours from the last top-up. The lobby and the busted-at-a-table screen offer it.
- **Hand history.** Every public or private hand a player was dealt into, newest first, with a replay of each action and their stats. Other players' cards show only if they were shown at the table. Deleted accounts appear as "Deleted player".
- **Coach.** The Coach tab shows a player's style (tight or loose, aggressive or passive), the numbers winning players watch (hands played, raised and re-raised, aggression after the flop, c-bets, showdowns) against their usual winning ranges, hands played from each seat, up to three things to work on with example hands, real vs practice side by side and a 12-week graph. It reads real-table hands, practice hands or both, over 30 days, 90 days or all time, needs about 30 hands, and only the player sees it. At practice tables the Coach also gives live hints (a switch in the table header).
- **Leaderboard.** Top 50 by net chips won in public-table hands, this week (from Monday 00:00 UTC), this month or all time, with your own line. Ties go to more hands won, then name.
- **Friends.** Send a request by username, accept or decline, cancel, or remove a friend. Friends show as online (seen in the last 2 minutes), playing (seated at a table or practising, and seen in the last 2 minutes, so a closed tab goes offline even while still seated or a practice table is still open), or last seen. "Appear offline" on the profile hides your status from friends.
- **Table chat.** Seated players write, everyone watching reads. Up to 200 characters; at most 5 messages per 10 seconds; swear words are masked; messages are deleted after 7 days. Mute a player from their name or the profile (they aren't told). Chat can be turned off on the profile.
- **Invite friends.** Every player has an invite link and code on their profile (New link replaces it). Someone who signs up through it, or through a private table's link, or types the code on the sign-up form, becomes the inviter's friend at once (a friend request instead if either already has the most friends). Opening someone's link while signed in offers Add as a friend.
- **Invite bonus.** The inviter gets 2,000 chips once the new player has played 5 hands at public or private tables within 30 days (hands with the inviter don't count), at most 10 a month (UTC calendar months). Nothing is paid for the inviter's own email under another spelling (dots, `+tags`); a sign-up from the inviter's last login address, or 3 invite sign-ups from one address in 24 hours, is held for an admin, who allows it (paid once the hands are played) or denies it in Admin › Invites. A personal code that brings 20 sign-ups in a day is paused (its link stops working) until an admin unpauses it. The lobby tells the inviter who joined and when a bonus is paid; the profile's Invite friends card shows each invite's progress.
- **Profile.** Pick one of 16 preset avatars, change password, manage friends, invites and chat, delete the account.
- **Guided tour.** Right after sign-up the lobby offers a short tour ("Take a quick tour?") that points at one thing at a time: the chip balance, table speed, Play, joining a table, private tables, the tabs and the profile. It starts by itself once per account (accounts from before the tour don't get it by itself). The table, practice, profile, history and leaderboard pages have tours too. The table tour is offered the first time at a table, while not in a hand (at a practice table, from the start), and steps aside while it's your turn on the clock. The ? button at the top of a page (from tablet width up; at tables on every screen) and the profile's Help card start a tour again.
- **Leaving mid-hand.** The browser's back button asks "Leave the table?", and closing the tab during a hand warns first.
