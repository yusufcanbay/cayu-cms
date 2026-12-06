> English translation of [project_md/db-passwort.md](../../project_md/db-passwort.md). The German original is authoritative.

# Database password and other secrets (as of 26.11.2026)

## How it is now

- The password is random (40 hex characters). `scripts/docker.sh` creates it on the first start.
- It is stored as a file in `docker/secrets/`, no longer in `docker/.env`:
  - `db_password` is read by PostgreSQL (`POSTGRES_PASSWORD_FILE`), but only on the first start, when the database is created.
  - `db.properties` is read by core (`QUARKUS_CONFIG_LOCATIONS=/run/secrets/db.properties`).
- The folder has permissions 700 (owner only). The files in it have 644, because the containers read them as their own users
  (postgres 999, core 1001).
- Why no longer in `.env`: environment variables are shown by `docker inspect`, and they appear in `/proc/*/environ`.
- `docker/secrets/` is listed in `.gitignore` and in `Dockerfile.dockerignore`. It is also not in the
  backups (like `.env`): a new server gets its own password.
- The database is not reachable from outside. Only Caddy opens ports; PostgreSQL runs only in the internal Docker network.

## Migrating existing installations

On the first call of `docker.sh` (any command), if `docker/secrets/db_password` is missing:

1. If `CAYU_DB_PASSWORD` is in `docker/.env`, the value moves into the files and the line disappears from `.env`.
   The database keeps its password.
2. Otherwise, if the volume `cayu_db` already exists: `cayu` (the old default password of the local environment).
3. Otherwise: a new random password.

## Changing the password

`scripts/docker.sh db-password`:

1. Set the new password in the database via `ALTER USER cayu PASSWORD …`.
2. Rewrite the files.
3. Recreate core (`--force-recreate`): otherwise a mounted file keeps its old content.
4. If core does not become ready, the old password comes back, in the database and in the files.

PostgreSQL does not need a restart for this.

Note: Changing only the file has no effect on a database that already exists. Always use `db-password`.

## Viewing the password, looking into the database

On the server in `/opt/cayu`:

```bash
cat docker/secrets/db_password; echo     # the password (the file has no line ending, hence "; echo")
cat docker/secrets/db.properties         # the same, as core reads it
```

`echo docker/secrets/db_password` only shows the file name, not the content.

You can get into the database even without a password (inside the container, local access without a password is allowed):

```bash
docker compose -f docker/docker-compose.yml exec db psql -U cayu cayu
```

Never paste the password anywhere (chat, mail, notes). If it happened anyway: `scripts/docker.sh db-password` sets a new one.

## ⚠ Still open / do not forget

- [x] **Demo server once by hand** (done 15.11.: on 8741c24, then `db-password`): `scripts/docker.sh update` there still runs with the old script, which does not know
      the migration. The update would fail and roll back automatically. Therefore: fetch the new state (git bundle)
      and then `scripts/docker.sh up`. Afterwards check whether `docker/secrets/` exists and whether `CAYU_DB_PASSWORD` is gone from `.env`.
- [x] **Test the rollback of `db-password`** (done 15.11.): A copy of the script wrote a wrong password. core failed
      ("password authentication failed"), the old password came back in the database and files, core was ready again.
- [x] **Update script for the future** (done 15.11.): after the `git merge`, `update` continues with the new version
      (`exec "$0" update-merged …`). Applies from the update that starts from this version.
- [x] `update-test.sh` now checks "website online" via `robots.txt` (done 15.11.). The file is in every
      published version, even if the home page is a draft.
- [ ] Residual risk (deliberately left as is): whoever is root on the server can read the file. In the PostgreSQL container,
      `POSTGRES_PASSWORD` stays in the process environment after startup (the official image does it that way).
      An external secret manager (Vault) is too much for one installation per server.

## Tested on 15.11.2026

- Locally: migration from `.env` (same password, line gone, `.env` with permissions 600) and `db-password` twice
  in a row. Afterwards the admin responds.
- `docker inspect` of core and db no longer shows a password.
- Linux (Docker in Docker, folder owned by root): fresh installation with random password, then `db-password`. Works.
- `scripts/update-test.sh`: good update, broken update with rollback and lock green (except the 404 above).
- Fixed along the way: `tr < /dev/urandom | head` ended the script without a message because of `pipefail`. Now `openssl rand -hex`.

## core's other secrets (since 26.11.2026)

Session key, admin token and SMTP password are stored as a file in the same way: `docker/secrets/core.properties`.

```
CAYU_SESSION_KEY=…      keeps people signed in and encrypts stored passwords (mail, AI, TOTP)
CAYU_ADMIN_TOKEN=…      for scripts (demo content, E2E tests); empty = off
CAYU_SMTP_PASSWORD=…    the password of the installation's mail server
```

- Locally, `scripts/docker.sh` creates the file on the first start (new key, new token).
  On a server, `scripts/install.sh` writes it (the token stays off).
- Older installations had the values in `docker/.env`. On the first call of `docker.sh` they are copied into the file;
  nobody is signed out. They disappear from `.env` only once core is ready with the file (after `up` or a
  successful `update`). If an update rolls back, the old version keeps reading them from `.env`.
- **Admin token on and off** (no more editing `.env` by hand):
  ```bash
  scripts/docker.sh admin-token on    # new token, shown once
  scripts/docker.sh admin-token off   # off again — on a server always, once the work is done
  ```
- **Never change or lose the session key:** everyone would be signed out, and the encrypted stored
  passwords (mail server in the admin, AI key, app codes for password sign-in) could no longer be read. When moving to
  a new server, take `docker/secrets/` along, otherwise these have to be entered again.
