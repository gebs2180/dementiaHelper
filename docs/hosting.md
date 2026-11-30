# Hosting plan

**Status: plan only.** Nothing is deployed. Zach runs every command that changes a server or an account; sessions
run only the read-only `deploy/prod-check.sh`.

dementiaHelper gets **its own Hetzner server, its own Auth0 tenant, its own database and its own R2 backup bucket**
(Zach, 2026-11-30). It shares only the accounts with the sibling projects: Hetzner, Cloudflare, Sentry, GHCR and
Resend. Never put one project's objects in another's tenant, bucket or server.

## What's in the repo

| File | What it is |
|---|---|
| `deploy/compose.prod.yml` | Postgres with PostGIS, the backend, Caddy (serving the PWA and proxying `/api`) and the backup runner. |
| `deploy/Caddyfile` | HTTPS, security headers and the Content-Security-Policy, the 1 MB API body limit, only `/actuator/health` reachable. `DeployConfigTest` checks it. |
| `deploy/.env.example` | Every setting, with comments. Copied to `.env` on the server (chmod 600) and filled in by Zach. |
| `deploy/deploy.sh` | Pulls one commit's images from GHCR, backs up the database, restarts and waits for health. `--build` builds on the server instead. |
| `deploy/prod-check.sh` | Read-only: health, migrations, resources by type and status, stuck or failed emails. Never reads `.env`. |
| `deploy/backup/` | The nightly encrypted backup to R2 and its check, plus the restore test that runs on Zach's machine ([README](../deploy/backup/README.md)). |
| `.github/workflows/images.yml` | After CI passes on `main`, builds `ghcr.io/gebs2180/dementiahelper-{backend,web,backup}`, tagged with the SHA and `main`, then scans them. |

The server holds no family data beyond what the directory publishes: no accounts for families, no location, no
uploads. The database is the only thing to back up.

## First deploy, step by step

### 1. Accounts

Personal accounts only. Existing: Hetzner, Cloudflare, Sentry, GHCR (GitHub) and Resend. New, free:
**healthchecks.io** checks `dementiahelper backup` (period 1 day, grace 2 hours), `dementiahelper backup check` (1 day,
2 hours) and `dementiahelper restore test` (30 days, 3 days); and an **UptimeRobot** monitor (step 8). In Sentry, a new
Spring Boot project `dementiahelper`.

### 2. Server

1. Hetzner: a new project `dementiahelper`, then a **CX23** server, Ubuntu 24.04, Zach's SSH key, IPv4 on. A firewall
   allowing inbound TCP 22 (from Zach's IP if possible), TCP 80, TCP 443 and UDP 443.
2. DNS for **trailmarkcare.org** (Cloudflare): an **A** record to the server, **DNS only**, so Caddy gets the
   certificate. Before then, `<ip-with-dashes>.sslip.io` works.
3. Set up the box: unattended upgrades, Docker Engine with the compose plugin, a `deploy` user in the `docker` group
   with Zach's key, password SSH off, and 2 GB of swap (for the `--build` fallback).

### 3. R2 backup bucket

1. R2 → bucket `dementiahelper-backup`, private.
2. Bucket lock rule: prefix `postgres/`, retention 30 days. Lifecycle rule: delete `postgres/` objects 35 days after
   upload.
3. Account API tokens, each limited to this bucket: `dementiahelper-backup-write` (Object Read & Write, for the
   server's `.env`) and `dementiahelper-backup-restore` (Object Read, for Zach's local `restore-test.env` only).

#### Backup encryption key

On Zach's machine, never the server: `age-keygen -o dementiahelper-backup.key`. The `AGE-SECRET-KEY-1...` line goes in
the password manager (note `dementiaHelper backup key`) and the file is deleted. **Lose it and every backup is
unreadable**, so keep a second copy somewhere safe. The public `age1...` key is `BACKUP_AGE_RECIPIENT` in `.env`.
Without it `backup.sh` refuses to run; there is no unencrypted fallback.

### 4. Auth0

Full steps, the Action code and troubleshooting are in [auth.md](auth.md). In short, a tenant in its own Auth0 account (not a sibling project's):

1. **API**: identifier `https://api.trailmarkcare.org` (a name; it doesn't have to resolve), offline access on.
2. **SPA**: callback `http://localhost:5173/admin` (dev) or `https://<site address>/admin` (prod); logout and web
   origins the same without `/admin`;
   refresh-token rotation on; authorized on the API.
3. **Roles** `ADMIN` and `REVIEWER`. No families sign in, so there is no sign-up flow: disable sign-ups and add admin and
   reviewer users by hand.
4. **Post-login Action** that adds the user's roles to the access token as `https://trailmarkcare.org/roles`, and
   `https://trailmarkcare.org/mfa: true` when the login used MFA. In the prod tenant, require MFA for ADMIN.
5. The backend gets the issuer and audience from `.env`. The web image gets the domain, SPA client ID and audience
   from the **repository variables** `AUTH0_DOMAIN`, `AUTH0_SPA_CLIENT_ID` and `AUTH0_AUDIENCE` (GitHub → Settings →
   Secrets and variables → Actions → Variables). They aren't secrets: the browser sees them.

### 5. Configure and start

As `deploy` on the server: clone the repo to `~/dementiahelper`, copy `deploy/.env.example` to `deploy/.env`
(chmod 600) and fill it in, `docker login ghcr.io -u gebs2180` with a classic token that has only `read:packages`,
then `bash ~/dementiahelper/deploy/deploy.sh`. Keep a copy of `.env` and the GHCR token in the password manager, never
in chat or the repo.

### 6. Smoke test

1. `https://<site address>/actuator/health` shows `{"status":"UP"}` with a valid certificate.
2. The home page loads on a phone, with the help bar, and installs as a PWA.
3. Signing in at `/admin` as an ADMIN asks for MFA and shows the roles.
4. A session can then run `deploy/prod-check.sh` over SSH for a read-only report.

### 7. Backups

The `backup` service dumps the database daily at `BACKUP_AT` (UTC), encrypts it, and uploads it to
`postgres/dementiahelper-<time>.dump.age` with a plain row count per table. `backup-check.sh` then checks the newest
dump on the server. Run both once by hand after the first deploy
(`docker compose -f compose.prod.yml run --rm backup bash -c "backup.sh && backup-check.sh"`).

#### Restore test

Monthly, and before any risky migration, on Zach's machine with Docker Desktop. A `restore-test.env` outside the repo
holds the read-only restore token:

```
BACKUP_BUCKET=dementiahelper-backup
RCLONE_CONFIG_BACKUPS_TYPE=s3
RCLONE_CONFIG_BACKUPS_PROVIDER=Cloudflare
RCLONE_CONFIG_BACKUPS_ENDPOINT=https://<account-id>.r2.cloudflarestorage.com
RCLONE_CONFIG_BACKUPS_ACCESS_KEY_ID=<dementiahelper-backup-restore key id>
RCLONE_CONFIG_BACKUPS_SECRET_ACCESS_KEY=<dementiahelper-backup-restore secret>
RCLONE_CONFIG_BACKUPS_NO_CHECK_BUCKET=true
RESTORE_TEST_HEALTHCHECK_URL=<the "dementiahelper restore test" ping URL>
```

Then, with the private key copied from the password manager:

```powershell
$env:AGE_IDENTITY = Get-Clipboard; Set-Clipboard -Value ' '
docker run --rm -e AGE_IDENTITY --env-file $HOME\dementiahelper\restore-test.env ghcr.io/gebs2180/dementiahelper-backup:main restore-test.sh
Remove-Item Env:AGE_IDENTITY
```

It restores the newest dump into a throwaway Postgres, compares row counts and migrations, and ends with
`restore-test: OK` or `FAILED`.

### 8. Errors and uptime

- **Sentry**: unhandled exceptions and `ERROR` log lines; no request bodies, headers, cookies or IPs.
- **UptimeRobot**: `https://<site address>/actuator/health` every 5 minutes.
- **healthchecks.io**: the backup, its check, and the monthly restore test.

## Day to day

- **Deploy:** after the Images run for a merge finishes,
  `nohup bash ~/dementiahelper/deploy/deploy.sh > ~/deploy.log 2>&1 & tail -f ~/deploy.log`.
- **Roll back:** the same with a SHA from `~/deploy-history`. Migrations don't roll back; the script refuses to go back
  past one without `--force`.
- **Read-only check:** `bash ~/dementiahelper/deploy/prod-check.sh`.

## GitHub settings (Zach)

- Settings → General → **Allow auto-merge**.
- Branch protection (or a ruleset) on `main`: require a pull request and the status checks **`backend`** and **`web`**.
- The repository variables in step 4, before the first Images run.
