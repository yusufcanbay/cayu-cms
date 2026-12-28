> English translation of [project_md/update-strategie.md](../../project_md/update-strategie.md). The German original is authoritative.

# CaYu – Update strategy

As of: 2 November 2026, last extended 23 December 2026 · implemented

## Goal

Every CaYu installation gets new versions **safely, without technical knowledge and without losing content**.
A school must never face the choice between "update with risk" and "old version with security holes".

## What already exists today

- `scripts/docker.sh update`: fetches the new code (`git pull`) and rebuilds on the server
- Database migration with Flyway at startup (so far only `V1__init.sql`; until the first version it is changed directly)
- Format versions for website templates (`TemplateFormat`) and the export, with migration steps
- Backup every night and on command (`backup`/`restore`)
- The website consists of finished files: it stays reachable even while the admin is restarting

## The five parts

### 1. Versions and ready-made packages

- Versions follow **Semantic Versioning**: `1.4.2` = major version . new features . bug fix
- For every version a **ready-made Docker image** in a public registry (GitHub or Codeberg), signed —
  the server no longer builds anything itself, it only downloads the finished image
- For every version a **changelog in plain language**: what is new, what do I have to do (usually: nothing)
- From version 0.1 on, `V1__init.sql` is never changed again; every change to the database is a new file
  (`V2__…`, `V3__…`)

**Merged (2026-12-18):** Before version 0.1, V1 to V13 were merged into one V1 (same tables, compared with `pg_dump`).
Existing databases keep everything: `docker.sh up`/`update` only rewrite Flyway's list (`merge_migrations`, only at exactly
V13), the way back restores the old list with the backup.

**Channels (2026-12-18, part 2 of #25):** `CAYU_CHANNEL` in `docker/.env`. `release` (new installations): `update` fetches the
newest released version (tag `v0.1.0` …) and switches to it, never back to an older one; `install.sh` installs the newest version
right away. `main` (demo, development, every installation from before): every new commit as before. Switch:
`scripts/docker.sh channel release|main`. Release: `scripts/release.sh 0.1.0` (image, then tag; a part in the CHANGELOG is needed).

**Automatic fixes (2026-12-21, part 3 of #25):** `scripts/docker.sh auto-update` runs every night at 4:15 (after the backup at
3:30, crontab; `install.sh` turns it on, `auto-update on|off`). Only in channel `release` and only fixes of the running version
(`0.1.0` → `0.1.2`, never `0.2.0`), with the whole safe process below. If a version does not work (not built, not
ready, not signed: ends with 3), it goes to `docker/update-failed` and is not tried again at night — `scripts/docker.sh update` by
hand still works. If it was not even tried (no network, files changed by hand), it comes again the next night. Log:
`backups/update.log`. If Codeberg does not answer at night, the run tries four times, 10 minutes apart (2026-12-28).

**One command at a time (2026-12-25):** `up`, `update`, `backup`, `restore`, `db-password`, `reset` and `fresh` exclude each other
(`flock` on `docker/command.lock`; the lock ends with the command, also when it breaks off). By hand there is a message, the
commands of the night wait for each other up to an hour, a wish from the admin stays until the next look. Check without Docker:
`scripts/docker-sh-test.sh`.

**Notice in the admin (2026-12-21, part 4 of #25):** After each update, each night and each `up`, `docker.sh`
(`publish_update_status`, channel `release` only) writes plain text files to `/srv/state/update/`: the running version, the
newest newer version, its CHANGELOG part (de + en), failed versions and when the list of versions was last fetched
(`docker/update-checked`; older than 27 hours: the admin no longer says "newest version"). core reads them (`UpdateState`) and shows under
Settings → "Version" what runs and what is new. An admin starts new features with "Update now" (passkey confirmation): core
only writes `/srv/state/update-wanted` and runs nothing itself; `docker.sh update-requested` looks every 5 minutes (crontab,
`update-requests on|off`, turned on by `install.sh`), checks the version once more and starts the safe update (Codeberg does not answer: the wish stays). `UpdateNotice`
mails to the address for warnings, once each: a version with new features and a failed update (noted in
`/srv/state/update-mailed`). A fix that worked gets no mail.

### 2. A safe update process

`scripts/docker.sh update` (and later automatically) always does the same:

1. Check whether there is a new version and show the changelog
2. **Back up automatically** (database and media) before anything is changed
3. Download and start the new image — the database migrates itself (Flyway), old content is converted
4. **Health check**: does CaYu start, is the admin reachable, can the website be generated?
5. If something fails: **automatically roll back** to the old image and the backup from step 2, with an understandable
   message

The public website stays reachable throughout (finished files).

**Built (06.11.2026):** `scripts/docker.sh update` locks the admin (file `update-running` in the website folder,
core: `UpdateLock` — viewing works, changing returns 503 `update.running`; after 30 minutes a leftover lock
no longer counts), backs up, remembers the running image as `cayu/core:previous`, builds the new version while the old one
keeps running, switches over and waits up to 3 minutes for "healthy" (database, folders, **generating the website** —
`BuildCheck`). Otherwise: code (`git reset`), image and data (`restore_data … keep-site`) are rolled back, the website stays
online the whole time, then the lock is released. `--no-pull` installs the state that is here. `scripts/update-test.sh` tries
both against the running Docker: a good update and a broken one (a failing database step, only for the test)
— content counted before and after, lock, website online, no half step. Ready-made images exist since
18.12.2026 (below). The update test from the *previous* version is `scripts/update-from-release-test.sh` (part 5).

**Extended (15.11.2026):** After the `git merge`, `update` continues with the new version of the script (`exec … update-merged`),
otherwise the old script would not know the new version's changes to itself. In addition, `update` first pulls the
latest images (`postgres:18`, `caddy:2` and the `FROM` images from `docker/Dockerfile`). Docker never pulls them by itself;
without this the security updates of PostgreSQL, Caddy and Java would never arrive. If there is no new code but there are new images,
the update still runs (same process, backup, rollback). The rollback only reverts core. PostgreSQL and Caddy
stay on the new image; patch versions within the same major version (18, 2) are compatible.
`up` and `update` warn on a server (`https://`) if the admin token is on (`scripts/docker.sh admin-token off`).

**Extended (26.11.2026):** core's secrets live in `docker/secrets/core.properties`. During the switch,
`docker.sh` copies them from `docker/.env` and removes them there only after a successful update: if the update rolls back,
the old version keeps reading them from `.env`.

**Extended (08.11.2026):** A failed build during `docker.sh up` is reported (previously the old state silently kept
running). During a "new version" („neue Fassung“), the generator builds the website in memory without writing it out — otherwise
the `BuildCheck` would have reported "build failed" after a restart and rolled back an update.

**Ready-made images — plan (08.11.2026), built on 18.12.2026, see the next paragraph:** (1) Codeberg's registry, (2) CI builds amd64 + arm64
for every version, tags `0.1.0` and `latest`, (3) `docker-compose.yml` pulls the image or builds itself (developers),
(4) `install.sh` and `docker.sh update` pull instead of build; the rollback is the old image. Benefit: installation and update
in seconds instead of minutes, small servers (1 GB) do not fail at the build, everyone has the same tested image. Try it out with
`scripts/install-test.sh`.

**Ready-made images built (18.12.2026, #17):** One image per commit instead of versions: `scripts/release.sh` builds on one's own
machine for amd64 and arm64 and stores it as `codeberg.org/cayu-cms/core:<commit>` (once before `docker login codeberg.org` with a
token "package: write"). `docker.sh up` and `update` fetch the image of the commit that is checked out; if there is none (not built
yet, files changed by hand, no network) they build themselves as before. Rollback, lock and backup stay the same. Admin GUI and Java
are built only once (`--platform=$BUILDPLATFORM`), only the last stage per processor. A version (`scripts/release.sh 0.1.0`) is a
second name on the same image. Another registry (GitLab, GitHub): `CAYU_IMAGE_REGISTRY` in `docker/.env` and when calling
`release.sh`. Test: `scripts/install-test.sh start --clone` (code from Codeberg with `.git`, as a real server). On `update`
the servers only check the base core runs on (Java), not the build images (Node, JDK). The build for `main` runs at GitHub
(below).

**Signed versions (22.12.2026, part 1 of #53):** Code, tags and images come from the same place. Whoever takes over the account there
could pass off a "version" of their own to every server. So `scripts/release.sh 0.3.0` signs the tag with an SSH key that never leaves
the computer of the release, and writes the checksum of the image into it. `docker.sh update` (channel `release`) checks this before
anything else (`scripts/release-signature.sh`, only with `git` and `ssh-keygen`):

- What counts are the keys the server **already has** (`scripts/release-keys` of the running version), not those of the new one.
- Wrong or missing signature: no update, nothing changed. Started at night or from the admin, the version goes on the list of failed
  ones and the usual mail is sent. The admin does not offer it.
- Exactly the image with the signed checksum is fetched. If there is none, the server builds from the signed code itself.
- The name of the version is part of the signed text: an old, real version under a new name is noticed.

Limits: the protection starts with the first signed version (the update to it is still done by the old script). The channel `main` and
the very first installation trust Codeberg as before.

*Creating the keys once* (both with a password, the password goes into the password manager):

```bash
ssh-keygen -t ed25519 -C cayu-release -f ~/.ssh/cayu-release
ssh-keygen -t ed25519 -C cayu-release-reserve -f ~/.ssh/cayu-release-reserve
```

Each `.pub` file gives one line in `scripts/release-keys`: `cayu-release namespaces="git" ssh-ed25519 AAAA…`. Then move the files
`cayu-release-reserve*` to a USB stick that does not stay at the computer, and delete them on the computer.

*Key lost or stolen:* create a new one, replace the old one in `scripts/release-keys` and release this version with the spare key
(`CAYU_RELEASE_KEY=…/cayu-release-reserve scripts/release.sh …`). If both are gone, the servers take no more updates; then
`scripts/release-keys` has to be replaced by hand once on each of them.

Test: `scripts/release-signature-test.sh` (a second, without Docker) tries everything someone could offer instead of a real version.

**Tests at GitHub (22.12.2026, part 2 of #53):** Development happens on Codeberg. Codeberg passes every push on to
`github.com/yusufcanbay/cayu-cms` (push mirror), where the tests run on other people's computers (`.github/workflows/`):

| When | What |
|---|---|
| every push to `main` | Java tests with coverage, tests of the admin, scripts, signature check. All green: ready-made image of the commit to Codeberg |
| every night | browser tests in a fresh installation (`scripts/e2e-fresh.sh`, runs the same at home). Beside it the update from the last version (`scripts/update-from-release-test.sh`) |
| every Monday | mutation tests. Also `scripts/java-image-check.sh`: red when there is a newer Java image than that of the last version — then a fix version is due |

On a failure GitHub sends a mail, the reports stay with the run for 14 days ("Artifacts"). Nothing is changed on GitHub: the next push
from Codeberg overwrites it.

*What GitHub may do:* put images on Codeberg (token with "package: write" only), nothing else. The signing key never goes there,
versions are still released only by a person on their own computer. Whoever takes over GitHub can give a wrong image to servers on
channel `main`, but not to those on `release`: they only take the image with the signed checksum.

*Setting it up once:*

1. Codeberg, project → Settings → Mirror settings: push mirror with the address `git@github.com:yusufcanbay/cayu-cms.git`, choose
   "SSH" as authentication (no name, no password), tick syncing after every commit. Then copy the public key Codeberg has created for it.
2. GitHub, project → Settings → Deploy keys → Add deploy key: paste this key, tick "Allow write access". It counts only for this
   project and does not expire. Then "Synchronize now" in Codeberg.
3. Codeberg, token for the images: Settings (of the account) → Applications, only "package: Read and write".
4. GitHub, project → Settings → Secrets and variables → Actions: secret `CODEBERG_TOKEN` (the one from step 3) and variable
   `CODEBERG_USER` (the user name at Codeberg). Without the variable only the tests run.

### 3. Old content stays valid

- **Page content gets its own format version** (like the templates): if a block changes (option
  renamed, field split), there is a migration step that converts all pages at startup — never silently
  dropping anything (see also the rule "migrate options")
  - **Built (04.11.2026):** Steps are in `ContentSteps.STEPS` (`renameType`, `removeType`, `renameField`,
    `removeField`, `convertField`); the content version is the number of steps + 1. After Flyway,
    `ContentMigration` converts all blocks (`page`, `page_revision`, `page_template`) — in one transaction; the version
    is stored in `content_format`; a database from a newer CaYu stops the startup. Afterwards it warns in the log about blocks
    of unknown type. Website templates carry `contentVersion` and are converted when read; the export carries it too
  - **Forgetting is impossible:** `ComponentCompatibilityTest` compares the blocks with `component-snapshot.json`;
    if a block or field disappears or its values change without a step, the test fails and suggests the
    step ("renamed? → renameType(…)"). It adds new things to the snapshot itself (commit them too)
- Export and template formats stay versioned; an older file can always be opened in a newer version
- After every update the website is regenerated once so that new styles and fixes arrive
- **From any version directly to the latest** — no need to install intermediate versions

### 4. Automatic updates and notification

- **Bug fixes and security updates** (`1.4.1` → `1.4.2`): optionally automatic at night, with backup and
  rollback as above — the normal case for schools without IT
- **New features and major versions**: only after confirmation by an admin
- In the admin: notice "New version available" with the changelog. The check is done by the server, not
  the visitors' browser; can be switched off, without counters and without an installation identifier (data protection)
- The server's operating system gets automatic security updates (`scripts/secure-server.sh`, offered by `install.sh`)

### 5. Tests and commitments

- **Update test before every version**: load a database of the previous version (with demo and school content), start the new
  version, run all browser tests. That way a broken migration is noticed before it hits a school
  - **Built (23.12.2026):** `scripts/update-from-release-test.sh` in a throwaway installation, every night at GitHub and by hand before
    every version. The last version starts once with the template "Schule" and once with the demo, then the real
    update runs, begun by the old script as on a server. Checked: every text and every id from the admin is still there, every page of
    the sitemap online (`e2e/support/inventory.mjs`; values are compared, not field names, so a field may be renamed). An update that
    fails must bring the old version back with all content. At the end all browser tests.
    From an older version: `scripts/update-from-release-test.sh v0.1.1`
- **Supported versions**: the latest version, and security fixes for the previous one for another [[X]] months
- For operating many websites (our hosting): **staged** — first our own test installations, then a
  small share, then all; with the daily check script (reachability, certificate, backup, errors in the log)

## Order

1. Before version 0.1: ~~format version for page content~~ (04.11.), ~~update process with backup, health check and
   rollback~~ (06.11.), ~~ready-made images in a registry~~ (18.12.), ~~update test from the previous version in the test run~~ (23.12.)
2. ~~With version 0.1: changelog, rule "V1 is no longer changed"~~ (18.12.)
3. Afterwards: ~~notice in the admin, automatic bug fixes~~ (21.12.), staged rollout in hosting

## Open questions

- A second place for the images in case Codeberg is down (#53)
- How long does an older version get security fixes?

Decided: images and versions live at Codeberg (18.12.2026); automatic bug fixes are on in new installations (21.12.2026,
`install.sh`).
