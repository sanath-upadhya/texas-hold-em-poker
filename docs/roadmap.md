# Roadmap and known gaps

As of 8 December 2026.

## Built

Accounts with emailed codes, forgot password and account deletion; profiles and avatars; the game engine with tables shared across backends; public tables by stake level with Normal and Turbo clocks; showdown choices; chip top-ups; practice tables against bots; private tables with invite links and invites by username; hand history; leaderboard; friends with online status and "appear offline"; table chat with mutes; guided tours of the main pages for new players; roles, the analytics dashboard and the admin console; bots that tune themselves nightly and a trained model pipeline; centralised logs; the footer and terms page.

## Still to do

| Item | Status |
|---|---|
| Mobile app (Capacitor wrapping the same app) | Later. Keep `frontend/src/core/` free of React so it can be reused |
| A trained bot model that passes acceptance | The Train bot model workflow is being run until a model wins at least 10 bb/100 against Hard both heads-up and six-handed ([Bots › Status](bots-and-training.md#status)) |
| Hand-history inputs for the model | Planned: about 12 more inputs on what happened earlier in the hand (feature version 2) |

## Before real production

The stack is built for running on one machine. A review on 6 December 2026 found these gaps before it should take real users. Done since: Swagger off in production, restart policies plus memory limits, a failed-login limit ([Security › Accounts](security.md#accounts)), nightly encrypted backups off the machine with a tested restore ([Operations › Backups](operations.md#backups)), released images with a deploy script ([Operations › Deploying](operations.md#deploying)), and no stored OpenBao root token, with the unseal key in a root-only host folder ([Operations › OpenBao keys](operations.md#openbao-keys)) ([Operations › Production settings](operations.md#production-settings)).

| Gap | Why it matters | What to do |
|---|---|---|
| Plain HTTP | Passwords and tokens travel unencrypted | TLS in front of nginx (for example a reverse proxy with Let's Encrypt), HSTS |
| Mail goes only to Mailpit | Nobody can register or reset a password | A real SMTP provider (`MAIL_*` settings, with STARTTLS and auth properties) and a real sender domain (SPF, DKIM) |
| OpenBao's unseal key is on the same machine (root-only folder; no root token is kept) | Root on the machine can read every secret | Auto-unseal with a cloud KMS, TLS on OpenBao |
| No metrics or alerts | Problems are found by players | Metrics (Actuator/Prometheus) and alerts on errors, health and disk |
| Terms page is a placeholder; no privacy policy or consent at sign-up | Required before taking real users' data | Write both and ask for consent at registration |
