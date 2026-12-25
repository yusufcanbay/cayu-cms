> English translation of [project_md/installation.md](../../project_md/installation.md). The German original is authoritative.

# Installation on Linux

This guide walks you through the installation step by step. There are two ways:

- **A. Try it out on your own Linux computer.** The website then runs at http://localhost:8480, only on this
  computer. This is the right way to start.
- **B. On a server with your own domain.** The website is then reachable on the internet, with HTTPS.

On Windows: first follow [Installation on Windows](installation-windows.md) (WSL 2 and Docker), then continue here.

Both ways need the same things: Linux, Docker and the code. CaYu runs entirely in Docker. You do not have to install
Java, Node or PostgreSQL yourself.

## What the computer needs

- Linux: Debian, Ubuntu, Fedora or similar. Tested with Debian 12/13 and Ubuntu 24.04.
- At least 4 GB of RAM, 8 GB is better. On the first start Docker builds the program itself, which needs
  memory. After that about 1 GB is enough.
- About 10 GB of free disk space.
- Internet on the first start: Docker downloads PostgreSQL, Caddy, Java and Node.
- The programs `git`, `curl` and `openssl`. Usually they are already there. If not:
  ```bash
  sudo apt install git curl openssl      # Debian, Ubuntu
  sudo dnf install git curl openssl      # Fedora
  ```

## Step 1: Install Docker

Check whether Docker is already there:

```bash
docker compose version
```

If a version appears (e.g. `Docker Compose version v2.…`), continue with step 2. Otherwise install Docker:

```bash
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER
```

The second command allows your user to use Docker without `sudo`. This only takes effect after **logging in again**.
So log out and back in once, or restart the computer. Then check:

```bash
docker run --rm hello-world
```

"Hello from Docker!" must appear.

## Step 2: Get the code

The code is public on Codeberg: https://codeberg.org/cayu-cms/cayu-cms

```bash
cd ~
git clone https://codeberg.org/cayu-cms/cayu-cms.git cayu
cd cayu
```

From now on, all commands run in the folder `~/cayu`.

Later, `scripts/docker.sh update` fetches new versions from Codeberg by itself (see below).

## A. Try it out on your own computer

### Start

```bash
scripts/docker.sh up
```

The first time this takes 5 to 15 minutes, because Docker builds the program. At the end you see:

```
CaYu CMS läuft: http://localhost:8480
```

Along the way the script creates what it needs:

- `docker/.env` with the settings. Mails are not really sent here, they only appear in the log.
- `docker/secrets/` with a random password for the database, a session key and an admin token for
  scripts (`core.properties`). You switch the token on or off with `scripts/docker.sh admin-token on|off`.

Neither belongs in Git; both stay on your computer.

### Sign in as the first admin

Signing in works with a passkey or, where that does not work, with a password and a code from an authenticator app.

1. Get the setup code:
   ```bash
   scripts/docker.sh setup-code
   ```
   A code of 16 characters appears.
2. Open http://localhost:8480/admin/ in the browser.
3. Enter the code and your name, then "Continue" („Weiter“).
4. "Set up passkey" („Passkey einrichten“) and confirm with fingerprint, device PIN, phone or security key.
   If that does not work (often the case on Linux): "Set up password and code" („Passwort und Code einrichten“), scan the
   QR code with an authenticator app on your phone (Google Authenticator, Microsoft Authenticator, FreeOTP …), then write
   down the recovery codes.

Passkeys on Linux: If the browser offers a QR code, it works with your phone (the computer needs Bluetooth).
If it only offers a security key, use password and code. More on this in `anleitung-anmeldung.md`.

### Load demo content (if you like)

```bash
scripts/docker.sh demo
```

This fills an **empty** website with a sample medical practice in German, English and Easy Language (every block once,
with video and map) and publishes it. Then have a look at http://localhost:8480/. If the website already has pages:
`scripts/docker.sh fresh` (asks first, deletes everything and loads the demo again).

### Important commands

```bash
scripts/docker.sh up          # start (or rebuild after a change)
scripts/docker.sh down        # stop, the data stays
scripts/docker.sh logs        # follow the core log (quit with Ctrl+C)
scripts/docker.sh backup      # backup to backups/
scripts/docker.sh reset       # stop and delete ALL data (asks first)
```

### If something does not work

| Message | What to do |
|---|---|
| `permission denied … docker.sock` | The user is not yet allowed to use Docker. Step 1: `usermod`, then log in again. |
| `port is already allocated` (8480 or 8443) | Another program is using the port. In `docker/.env` set e.g. `CAYU_HTTP_PORT=8580` **and** `CAYU_ORIGINS=http://localhost:8580`, otherwise the passkey will not work. Then `scripts/docker.sh up`. |
| `No space left on device` | Docker has run out of space. `docker system df` shows what uses space, `docker system prune` cleans up old leftovers. |
| `V1__init.sql hat sich geändert` | After a new version the database no longer matches (only until the first release). `scripts/docker.sh fresh` |
| The passkey dialog does not appear | The address must be exactly `http://localhost:8480`, not `127.0.0.1` or the computer's IP. |
| Build aborts with "Killed" | Not enough RAM. Close other programs or give it more memory. |

This way the website can only be opened on this computer. From another device on the Wi-Fi the website works, but
signing in does not: passkeys are bound to the address `localhost`. For access from anywhere, use way B.

## B. On a server with your own domain

Requirements in addition to the above:

- A server with a fixed IP address on which ports **80 and 443** are free (no other web server).
- A domain or subdomain (e.g. `test.example.de`) whose **DNS record (A, ideally also AAAA) points to this
  server**. Without this record there is no HTTPS certificate. Set the record beforehand; it sometimes takes an hour.
- For the form mails: the credentials of a mail server (SMTP). This can also be entered later in the admin.

Then, after steps 1 and 2:

```bash
scripts/install.sh
```

The script asks, one after another:

1. Install Docker, if it is missing.
2. The **domain** of the website. It checks right away whether the DNS record points to the server.
3. The **country** (e.g. `DE`) and the **time zone** (e.g. `Europe/Berlin`). This determines how phone numbers, addresses
   and dates look.
4. The **mail server** (SMTP server, port, user, password, sender). Leaving it empty is fine; set it later under
   Settings → Email sending („Einstellungen → E-Mail-Versand“). If the provider blocks the mail ports, the script suggests port 2525.
5. Whether the **server should be secured**: automatic security updates, SSH only with a key, fail2ban.
   Recommended: yes. SSH is only switched over if you yourself are currently logged in with an SSH key, so that you do
   not lock yourself out.

Then it builds and starts everything. Caddy fetches the HTTPS certificate from Let's Encrypt by itself. The script also
sets up a nightly backup (3:30 a.m., the latest 14 are kept).

The admin is then reachable from the internet, protected by passkeys. If you work with a VPN or in your own network
(intranet), you can limit it to private networks: `scripts/docker.sh admin-access off`.

Sign in as in A: `scripts/docker.sh setup-code`, then open `https://<your-domain>/admin/`.

### On the server later

```bash
scripts/docker.sh update                 # new version: locks the admin, backs up, builds, checks; if it fails, rolls back automatically
scripts/docker.sh backup                 # backup now
scripts/docker.sh admin-access on|off    # admin from anywhere / only from private networks
scripts/docker.sh db-password            # new password for the database
scripts/docker.sh recovery "Name"        # recovery link, if the only admin has lost their passkey
```

The login of the school or company (OpenID Connect) is entered by an admin in the admin (see
`anleitung-anmeldung.md`). To fix it for the installation, set `CAYU_OIDC_ISSUER`, `CAYU_OIDC_CLIENT_ID`,
`CAYU_OIDC_SECRET` and `CAYU_OIDC_NAME` in `docker/.env`; then it applies and is read-only in the admin.

### Several websites on one server

Several CaYu websites can run on one server, e.g. for two associations. Each one is its own installation in its own
folder, with its own database, media, backups and version. An update only affects that one. In front sits a shared
**entrance** (a Caddy in `../cayu-edge`): only it has ports 80 and 443, gets the HTTPS certificates for all domains and
sends each domain to its installation.

```bash
git clone https://codeberg.org/cayu-cms/cayu-cms.git /opt/cayu-school1
/opt/cayu-school1/scripts/install.sh        # "Should several CaYu websites run on this server?" → j
git clone https://codeberg.org/cayu-cms/cayu-cms.git /opt/cayu-club2
/opt/cayu-club2/scripts/install.sh          # finds the entrance and joins it by itself
```

Each domain needs its DNS record pointing to this server. Memory: about 2.5 GB per website (less with
`CAYU_CORE_MEMORY=1g` in `docker/.env`); two to three fit on 8 GB.

```bash
scripts/docker.sh edge list       # all websites at the entrance and their folder
scripts/docker.sh edge join       # a website that ran alone so far joins the entrance (set CAYU_INSTANCE in docker/.env first, see below)
scripts/docker.sh edge leave      # the last website alone again (ports 80 and 443)
scripts/docker.sh reset           # delete one website completely — its domain also leaves the entrance
```

A website that already runs alone (e.g. in `/opt/cayu`) is called `cayu` internally. If it gets a name of its own, it
starts with empty volumes. So, in this order (the website is offline for a few minutes):

```bash
scripts/docker.sh backup
scripts/docker.sh down                                    # under the old name — else it keeps the ports 80 and 443
echo "CAYU_INSTANCE='school1-de'" >> docker/.env
scripts/docker.sh edge join
scripts/docker.sh restore backups/cayu-….tar.gz           # the backup just made
scripts/docker.sh backup                                  # else "State of the server" says there is no backup yet
```

The old volumes (`cayu_db`, `cayu_media` …) stay as a way back until you delete them yourself.

The admin lock ("only from private networks") and the limits for sign-in and forms still see the visitor's address
behind the entrance, not the entrance's: each installation only believes `X-Forwarded-For` when the request comes from
the entrance's network.

Also keep the backups outside the server. On your own computer (not on the server):
`scripts/fetch-backups.sh root@<server>` fetches all that are still missing.

Do not forget: Docker itself is not updated automatically. Every now and then run `sudo apt update && sudo apt upgrade`.

## Feedback

Whatever did not work or was unclear, please send it to Yusuf with the exact message. Most hints are at the end
of `scripts/docker.sh logs` or in the output of `scripts/docker.sh up`.
