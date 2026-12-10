# Setting up the production server

Step by step, from a freshly bought VPS to the app running on it. It follows what is in the repository today: `docker-compose.prod.yml`, the released images on GHCR, `scripts/deploy.sh`, the backup service and the OpenBao keys folder. The reasons behind each piece are in [Operations](operations.md).

At the end, players open **https://poker.sanathupadhya.com**: Caddy, in front of the app, gets a Let's Encrypt certificate by itself and renews it ([Operations › HTTPS](operations.md#https)). Already set up a server before HTTPS existed? Go to [Adding HTTPS to a running server](#14-adding-https-to-a-running-server).

Emails (registration and password reset codes) go out through **Brevo**'s SMTP relay, from `no-reply@poker.sanathupadhya.com` ([Operations › Email](operations.md#email)). Already running a server that sends to Mailpit? Go to [Switching a running server to real email](#15-switching-a-running-server-to-real-email).

**What isn't built yet**, and so isn't in these steps: alerts (see [step 16](#16-still-to-come-before-real-players)).

Commands are for **Debian 13 (trixie), minimal image**, as on a netcup VPS. On Ubuntu they're the same except `debian` becomes `ubuntu` in the Docker step. `you@mac$` means your own computer, `you@server$` the server as your normal user, and `root@server#` a root shell (`sudo -i`, or the first login as root).

## 0. Before you start

- **The server must be x86 (amd64), not Arm.** The released images are built for amd64 only. Step 1 checks it with `dpkg --print-architecture`, which must print `amd64` (netcup's ARM servers print `arm64` and can't run them).
- About 4 vCPU and 8 GB RAM: the containers' memory limits add up to about 6.4 GB.
- netcup sends the server's IP addresses and root password by email, and has the **Server Control Panel (SCP)** at [servercontrolpanel.de](https://www.servercontrolpanel.de/). The SCP's console (Screen / VNC) logs in even when SSH doesn't: your way back in if a step below locks you out.
- **An SSH key on your computer.** If you don't have one yet:
  ```bash
  you@mac$ ssh-keygen -t ed25519 -C "holdem server"   # Enter for the default path, then set a passphrase
  ```
- **A Backblaze B2 account** for the backups (step 7): the stack won't start without a backup destination.
- **A Brevo account** with the sending domain authenticated and an SMTP key (step 8).

Write down the server's **IPv4 address** (and IPv6, from the email or the SCP).

## 1. First login, your key, and a normal user

Copy your key to root (it asks once for the root password from netcup's email), then log in with the key:

```bash
you@mac$ ssh-copy-id root@SERVER_IP
you@mac$ ssh root@SERVER_IP
root@server# dpkg --print-architecture          # must print amd64
root@server# passwd                             # replace the emailed root password
root@server# apt update && apt full-upgrade -y
root@server# apt install -y sudo adduser ca-certificates curl git nano ufw unattended-upgrades apt-listchanges
root@server# adduser sanath                     # pick a strong password: sudo asks for it
root@server# usermod -aG sudo sanath
root@server# install -d -m 700 -o sanath -g sanath /home/sanath/.ssh
root@server# install -m 600 -o sanath -g sanath /root/.ssh/authorized_keys /home/sanath/.ssh/authorized_keys
root@server# reboot                             # if the upgrade installed a new kernel
```

Then, from your computer, check the new user works **before** going on:

```bash
you@mac$ ssh sanath@SERVER_IP
you@server$ sudo whoami        # prints: root
```

Optional, for shorter commands: add to `~/.ssh/config` on your computer

```
Host holdem
    HostName SERVER_IP
    User sanath
```

and use `ssh holdem` from now on.

## 2. Lock down SSH

Keys only, and no root login over SSH. Write `/etc/ssh/sshd_config.d/10-holdem.conf`:

```bash
you@server$ sudo nano /etc/ssh/sshd_config.d/10-holdem.conf
```

```
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
```

```bash
you@server$ sudo sshd -t && sudo systemctl restart ssh
```

**Keep this session open** and, in a second terminal, check that `ssh sanath@SERVER_IP` still gets in and `ssh root@SERVER_IP` is refused. Only then close the first one. If you're ever locked out, the SCP console still logs in, as root with the password you set in step 1.

## 3. Firewall

SSH, and 80 and 443 for the app (443 also over UDP, for HTTP/3; browsers fall back to TCP without it).

```bash
you@server$ sudo ufw default deny incoming
you@server$ sudo ufw default allow outgoing
you@server$ sudo ufw allow OpenSSH
you@server$ sudo ufw allow 80/tcp
you@server$ sudo ufw allow 443/tcp
you@server$ sudo ufw allow 443/udp
you@server$ sudo ufw enable            # answer y; your SSH session stays up
you@server$ sudo ufw status verbose
```

If the netcup SCP shows a **Firewall** section for your server, you can add the same rules there too (inbound TCP 22, 80, 443, UDP 443 and ICMP allowed, everything else dropped); it filters before traffic reaches the server. If it doesn't, ufw on its own is enough.

**Email out: netcup's "Mail Block" policy.** New netcup servers come with a firewall policy called **netcup Mail Block** that blocks SMTP in and out ([netcup: Firewall](https://www.netcup.com/en/helpcenter/documentation/server/firewall)). netcup only names outgoing port 25 ([netcup blog](https://www.netcup.com/en/blog/webhosting/new-netcup-firewall)), which the app doesn't use; the app sends to Brevo on port **587**. Check whether 587 gets out:

```bash
you@server$ timeout 5 bash -c '</dev/tcp/smtp-relay.brevo.com/587' && echo open || echo blocked
```

If it prints `blocked`, delete the policy: in the [SCP](https://www.servercontrolpanel.de/), pick the server, open **Firewall**, and click the trash can next to **netcup Mail Block**. Run the check again; it should print `open` within a minute or two. If it already prints `open`, leave the policy alone: it then only blocks port 25, which this server never needs.

Worth knowing: ports Docker publishes skip ufw. That is safe here because every port the production stack publishes is bound to `127.0.0.1` (Grafana `:3001`, OpenBao `:8200` and the app `:3000`), reached through SSH tunnels. Never change one of those to `0.0.0.0`. Caddy (HTTPS on 80 and 443) runs on the host's own network instead of publishing ports, so ufw does apply to it.

## 4. System basics

```bash
# Security updates install themselves every day
you@server$ sudo dpkg-reconfigure -plow unattended-upgrades     # answer Yes
you@server$ systemctl status unattended-upgrades --no-pager      # active (running)

# UTC, which the backups' schedule (BACKUP_AT) and the nightly bot tuning use
you@server$ sudo timedatectl set-timezone UTC

# Swap, as a cushion if memory runs short (the containers' limits leave ~1.5 GB for the rest).
# First check: if this prints a line, there's swap already and you can skip the next four commands.
you@server$ sudo swapon --show
you@server$ sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile
you@server$ sudo mkswap /swapfile && sudo swapon /swapfile
you@server$ echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
you@server$ free -h
```

Optional: `sudo apt install -y fail2ban` cuts down SSH login noise (with keys only, those attempts can't succeed anyway).

## 5. Docker

From Docker's own repository (Debian's `docker.io` package is older, and the Compose files need Compose 2.24.4 or later for `!reset`/`!override`). These are the steps from [docs.docker.com/engine/install/debian](https://docs.docker.com/engine/install/debian/); check them there in case they've changed:

```bash
you@server$ sudo install -m 0755 -d /etc/apt/keyrings
you@server$ sudo curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
you@server$ sudo chmod a+r /etc/apt/keyrings/docker.asc
you@server$ echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  | sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
you@server$ sudo apt update
you@server$ sudo apt install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
you@server$ sudo docker run --rm hello-world
you@server$ sudo docker compose version     # 2.24.4 or later
```

Docker starts on boot by itself. Unattended upgrades only install Debian's security updates; update Docker now and then with `sudo apt update && sudo apt upgrade`.

Everything below runs as root (`sudo -i`): the settings file and the OpenBao keys folder are root-only on purpose, so there's no need to add your user to the `docker` group (which would amount to root anyway).

## 6. DNS

Point `poker.sanathupadhya.com` at the server. Either at the domain's registrar, or with Cloudflare's free plan (add the site `sanathupadhya.com` to Cloudflare, then at the registrar replace the nameservers with the two Cloudflare gives you; it can take a few hours).

| Type | Name | Value | Cloudflare proxy |
|---|---|---|---|
| A | `poker` | the server's IPv4 | **DNS only** (grey cloud) |
| AAAA | `poker` | the server's IPv6, only if `ip -6 addr show scope global` on the server lists one | **DNS only** |

Check it from your computer: `dig +short poker.sanathupadhya.com` prints the server's address.

**Keep both records on DNS only (grey cloud).** The server gets its own certificate from Let's Encrypt, which checks over port 80 that the name points here, so DNS must be right before the first deploy (step 9). With Cloudflare's proxy (orange cloud) the server would only see Cloudflare's addresses, and the failed-login limit per address would count every player as one ([Security › Accounts](security.md#accounts)); the app isn't set up for that ([Operations › HTTPS](operations.md#https)).

## 7. The backup key and Backblaze B2

The production stack refuses to start without a backup key and destination. Details: [Operations › Backups](operations.md#backups).

**7a. The key pair, made on your own computer** (never on the server). The released backup image has `age-keygen` in it, so nothing needs installing (`--platform` because the image is amd64; on an Intel Mac it changes nothing):

```bash
you@mac$ docker run --rm --platform linux/amd64 --entrypoint age-keygen ghcr.io/sanath-upadhya/holdem-backup:master > holdem-backup-key.txt
you@mac$ grep 'public key' holdem-backup-key.txt     # the age1... value: BACKUP_AGE_RECIPIENT
```

Put `holdem-backup-key.txt` in your password manager (as a file or its text) and delete it from the disk. Without it no backup can ever be read. It never goes on the server except briefly for a restore.

**7b. The bucket.** In the Backblaze web console:

1. Make the account in the **EU Central** region (chosen when signing up; it can't be changed later), close to the server.
2. **Buckets › Create a Bucket**: a name that is unique across all of B2 (for example `holdem-backups-` plus a few random letters), **Private**, default encryption on if you like (the backups are already encrypted with your age key), Object Lock off.
3. On the new bucket, **Lifecycle Settings › Keep only the last version of the file**. The backup service deletes old backups itself (7 daily, 4 weekly, 6 monthly); this makes sure B2 doesn't keep hidden copies of them.
4. **Application Keys › Add a New Application Key**: name `holdem-server`, **Allow access to bucket(s)**: only that bucket, **Type of access**: Read and Write. Copy the **keyID** and **applicationKey** right away; the key is shown only once.

The rclone file with these two values is written on the server in step 8.

## 8. The code and the settings on the server

```bash
you@server$ sudo -i
root@server# git clone https://github.com/sanath-upadhya/texas-hold-em-poker.git /opt/holdem
root@server# install -d -m 700 -o root /etc/holdem /etc/holdem/openbao
```

**`/etc/holdem/rclone.conf`**, the B2 credentials (`infra/backup/rclone.conf.example` has other kinds of destination):

```bash
root@server# install -m 600 /dev/null /etc/holdem/rclone.conf
root@server# nano /etc/holdem/rclone.conf
```

```ini
[b2]
type = b2
account = THE-KEY-ID
key = THE-APPLICATION-KEY
hard_delete = true
```

**`/etc/holdem/holdem.env`**, the settings `scripts/deploy.sh` reads (settings, not secrets; the app's secrets are generated into OpenBao on the first start):

```bash
root@server# install -m 600 /dev/null /etc/holdem/holdem.env
root@server# nano /etc/holdem/holdem.env
```

```bash
PUBLIC_ORIGIN=https://poker.sanathupadhya.com
BACKUP_AGE_RECIPIENT=age1...the public key from 7a...
BACKUP_REMOTE=b2:YOUR-BUCKET-NAME/holdem
# BACKUP_AT=03:30          (UTC; the default)

# Email through Brevo's SMTP relay (STARTTLS on 587 is the default; the key is not in here)
MAIL_HOST=smtp-relay.brevo.com
MAIL_USERNAME=THE-LOGIN-FROM-BREVO
# MAIL_FROM=Texas Hold Em Poker <no-reply@poker.sanathupadhya.com>   (the default)
```

`MAIL_USERNAME` is the **Login** on Brevo's [SMTP & API › SMTP](https://app.brevo.com/settings/keys/smtp) page (it looks like `1a2b3c001@smtp-brevo.com`), not your Brevo sign-in email. The sender must be one Brevo has verified; `no-reply@poker.sanathupadhya.com` is.

**`/etc/holdem/mail/smtp-password`**, the Brevo **SMTP key** (the long `xsmtpsib-...` value, from your password manager). It's a secret, so it has its own root-only file instead of a line in `holdem.env`; only `openbao-init` reads it and hands it to the backends ([Operations › Email](operations.md#email)):

```bash
root@server# install -d -m 700 -o root /etc/holdem/mail
root@server# install -m 600 /dev/null /etc/holdem/mail/smtp-password
root@server# nano /etc/holdem/mail/smtp-password     # paste the key on one line, save (Ctrl+O, Enter, Ctrl+X)
```

Paste it with nano, not with `echo`, so it doesn't end up in the shell's history. The deploy script stops early if `MAIL_USERNAME` is set and this file is missing.

**A shortcut for root's shell**, so manual `docker compose` commands see the same settings as the deploy script. Add this to the end of `/root/.bashrc` (`nano /root/.bashrc`):

```bash
holdem() {
  cd /opt/holdem || return
  set -a; . /etc/holdem/holdem.env; set +a
  export COMPOSE_FILE=docker-compose.yml:docker-compose.prod.yml
  export HOLDEM_VERSION="sha-$(git rev-parse --short=7 HEAD)"
}
```

then `source /root/.bashrc`. From now on, type `holdem` first in any root shell before a `docker compose` command or a script from `scripts/`.

## 9. First deploy

```bash
root@server# cd /opt/holdem
root@server# ./scripts/deploy.sh
```

It checks out the newest `master` commit, pulls its released images, starts OpenBao, Postgres, Valkey and the log services, then the two backends, the frontend, the backup service and Caddy (HTTPS). It takes a few minutes the first time. The first start of OpenBao initialises it, generates every secret, revokes the root token and writes `unseal-key`, `init-role-id` and `init-secret-id` to `/etc/holdem/openbao`. "No backup service running yet (first deploy?)" is expected the first time.

If it stops with "No released images", the newest `master` commit's CI failed or is still running: check **Actions › Release images** on GitHub, or deploy the commit before it (`./scripts/deploy.sh <commit>`).

```bash
root@server# holdem && docker compose ps    # everything "running" or "healthy"; openbao-init "exited (0)"
```

Caddy asks Let's Encrypt for the certificate within a few seconds of starting. Check it, from your computer:

```bash
you@mac$ curl -sI https://poker.sanathupadhya.com | head -1             # HTTP/2 200
you@mac$ curl -sI http://poker.sanathupadhya.com | grep -i location     # https://poker.sanathupadhya.com/
```

If HTTPS doesn't answer, `docker compose logs caddy` on the server says why; almost always DNS doesn't point at the server yet (`dig +short poker.sanathupadhya.com`) or port 80 is closed (`ufw status`). Caddy keeps retrying by itself, so fixing the cause is enough. Don't recreate the `caddy-data` volume to retry: Let's Encrypt allows only 5 certificates per name per week.

## 10. Save the OpenBao unseal key off the server

```bash
root@server# cat /etc/holdem/openbao/unseal-key
```

Copy it into your password manager, next to the backup key. Without it a sealed OpenBao (after every reboot) can't be opened. Never paste it anywhere else. See [Operations › OpenBao keys](operations.md#openbao-keys).

## 11. Try it

Grafana is on the server's `127.0.0.1` only. Open an SSH tunnel to it from your computer:

```bash
you@mac$ ssh -N -L 3001:127.0.0.1:3001 sanath@SERVER_IP
```

and leave it running (it prints nothing). Then on your computer:

- **https://poker.sanathupadhya.com**: the app, with the padlock. Register your own account; the 6-digit code arrives by email within a few seconds (check the spam folder the first time). If it doesn't, see [step 15's checks](#if-no-email-arrives).
- **http://localhost:3001**: Grafana, user `admin`, password from `holdem && docker compose exec grafana cat /run/secrets/grafana/admin-password` on the server. The **Hold'em logs** dashboard should show every service.

Make your account an admin (on the server):

```bash
root@server# holdem && ./scripts/set-role.sh YOUR_USERNAME admin
```

Play a practice hand and a public table hand to check the tables work. In Admin › Bots, the trained model shows once the server has downloaded one (it checks GitHub at startup and every 6 hours).

## 12. Check the backups

```bash
root@server# holdem
root@server# docker compose exec backup backup.sh                          # makes one now
root@server# docker compose exec backup rclone lsf "$BACKUP_REMOTE/daily"  # it is in B2
```

The file also shows in the B2 console under the bucket. From then on one runs every night at 03:30 UTC, and the deploy script makes one before every deploy. Once, try a restore on your own computer's local stack with a downloaded backup and your key ([Operations › Restoring](operations.md#restoring)), so you know it works before you need it.

## 13. Day to day

**Deploy a new version** (after a PR is merged and its "Release images" run is green):

```bash
you@mac$ ssh holdem
you@server$ sudo -i
root@server# cd /opt/holdem && ./scripts/deploy.sh               # the newest master commit
root@server# cd /opt/holdem && ./scripts/deploy.sh 1a2b3c4       # a given commit, or going back
```

Or let the server do it from the app: install the deploy helper once (below), then use **Admin › Deploy › Deploy latest**.

```bash
root@server# cd /opt/holdem && cp infra/deploy-helper/holdem-deploy.service infra/deploy-helper/holdem-deploy.timer /etc/systemd/system/
root@server# systemctl daemon-reload && systemctl enable --now holdem-deploy.timer
root@server# journalctl -u holdem-deploy -n 20      # a check-in every minute, and each deploy's output
```

See [Operations › Deploy from Admin](operations.md#deploy-from-admin) for how it works.

**After every reboot** (a kernel update, or netcup restarting the host): Docker starts the containers, but OpenBao comes back sealed and the backends wait. Run the deploy script once with the commit that is already running:

```bash
root@server# cd /opt/holdem && ./scripts/deploy.sh "$(git rev-parse --short HEAD)"
```

Unattended upgrades don't reboot the server. A new kernel only takes effect after a reboot: when `grep linux-image /var/log/unattended-upgrades/unattended-upgrades.log` shows a recent one, reboot when it suits you (`sudo reboot`), then run the line above.

**Other things you may need** (all after `holdem` in a root shell):

| What | Command |
|---|---|
| What's running | `docker compose ps` |
| A service's recent output | `docker compose logs --tail 100 backend` |
| A token to look at the secrets in OpenBao (UI on `:8200` over an SSH tunnel, method Token) | `./scripts/openbao-token.sh` |
| Restore a backup | `./scripts/restore-backup.sh <file> <key file>` ([Operations › Restoring](operations.md#restoring)) |
| Free disk from old images | `docker image prune -a --filter until=720h` |
| Disk space | `df -h /` and `docker system df` |

## 14. Adding HTTPS to a running server

Only for a server set up with this guide before HTTPS was added (the app on `127.0.0.1:3000` only). After the HTTPS pull request is merged and its **Release images** run on GitHub is green:

1. DNS: the `poker` A (and AAAA) records point at the server, both **DNS only** (step 6). Check: `dig +short poker.sanathupadhya.com`.
2. Firewall: `sudo ufw status` lists 80/tcp and 443/tcp; add HTTP/3 with `sudo ufw allow 443/udp`.
3. `/etc/holdem/holdem.env` has `PUBLIC_ORIGIN=https://poker.sanathupadhya.com` (nothing else changes there).
4. Deploy, as root: `cd /opt/holdem && ./scripts/deploy.sh`. It ends by starting Caddy, which gets the certificate.
5. Check it as at the end of step 9, then open https://poker.sanathupadhya.com in a browser and play a hand (the table's live updates go over the same HTTPS connection).

The SSH tunnel for the app (`-L 3000:...`) isn't needed any more; keep the one for Grafana.

## 15. Switching a running server to real email

Only for a server set up with this guide before real email was added (emails caught by Mailpit, `MAIL_HOST=mailpit` in `holdem.env`). After the email pull request is merged and its **Release images** run on GitHub is green, as root. Do all of it in one go: from that version on the app refuses to send without STARTTLS, which Mailpit doesn't offer, so deploying it with the old Mailpit settings stops emails (add `MAIL_STARTTLS=false` to `holdem.env` if you ever need Mailpit on the server again).

1. **Firewall:** check that port 587 gets out, and delete netcup's Mail Block policy if it doesn't ([step 3](#3-firewall), the part about email).
2. **The SMTP key:** write `/etc/holdem/mail/smtp-password` as in [step 8](#8-the-code-and-the-settings-on-the-server).
3. **`/etc/holdem/holdem.env`** (`nano /etc/holdem/holdem.env`): delete the three lines `MAIL_HOST=mailpit`, `MAIL_PORT=1025` and `COMPOSE_PROFILES=local-mail`, and add
   ```bash
   MAIL_HOST=smtp-relay.brevo.com
   MAIL_USERNAME=THE-LOGIN-FROM-BREVO
   ```
4. **Deploy:** `cd /opt/holdem && ./scripts/deploy.sh`. `openbao-init`'s output (`docker compose logs openbao-init`) says "SMTP password handed to the backends."
5. **Remove Mailpit**, which nothing uses any more: `holdem && docker compose --profile local-mail rm -sf mailpit`. Drop `-L 8025:...` from your SSH tunnel.
6. **Try it:** on https://poker.sanathupadhya.com, log out, click **Forgot password?** and enter your own account's email. The code should arrive within a few seconds; you don't have to finish the reset.

### If no email arrives

- **The app's side:** `holdem && docker compose logs --since 10m backend backend-2 | grep -i -A3 'email failed'`. A timeout ("Couldn't connect to host") means port 587 is still blocked (step 1). "535 Authentication failed" means the login or the key is wrong: check `MAIL_USERNAME` against Brevo's SMTP page and the key file (one line, the whole key), then deploy again. If the backends don't start at all and say the SMTP password is empty, the key file is missing.
- **Brevo's side:** Brevo's **Transactional › Logs** (in the Brevo app) lists every email the server handed over and whether it was delivered, bounced or blocked.
- **In the spam folder:** open the email, then **Show original** (Gmail) or the full headers: `SPF`, `DKIM` and `DMARC` should all say `PASS`. A fail means a DNS record for `poker.sanathupadhya.com` is missing or proxied in Cloudflare (Brevo's records must be **DNS only**); Brevo's **Senders, Domains & Dedicated IPs › Domains** page shows which.

## 16. Still to come before real players

Each of these will be its own change in the repository, with its own steps; this page gets updated when they land.

- **Alerts and metrics.** Today nothing tells you when something breaks; check `docker compose ps` and Grafana now and then. The backup container turns unhealthy when the last good backup is over 26 hours old.
- **Terms, a privacy policy, and consent at sign-up.**

See [Roadmap › Before real production](roadmap.md#before-real-production) for the full list.
