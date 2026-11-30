# Backup runner

The `backup` service in `compose.prod.yml`. Setup is in [docs/hosting.md](../../docs/hosting.md#backups); this covers
the scripts and the off-site copy.

Everything a backup writes is encrypted with [age](https://age-encryption.org) to the public key(s) in
`BACKUP_AGE_RECIPIENT`. The private key is only in Zach's password manager, so the server can write backups but never
read them, and anything that decrypts runs on Zach's own machine. There is no photo or file storage to back up: the
database is everything.

| Script | Where | What it does |
|---|---|---|
| `schedule.sh` | server | The container's main process. Runs `backup.sh` daily at `BACKUP_AT` (UTC), then `backup-check.sh` if the backup succeeded. |
| `backup.sh` | server | Refuses to run without a valid `BACKUP_AGE_RECIPIENT`. `pg_dump`, encrypted, to `postgres/dementiahelper-<time>.dump.age` with a plain row count per table (`.counts`); then the same off-site when it's set. Deletes nothing. |
| `backup-check.sh` | server | The newest dump is there, under 26 h old, starts with the age header and has its `.counts`; off-site holds the same. |
| `restore-test.sh` | your machine | Decrypts the newest dump (`AGE_IDENTITY`), restores it into a throwaway Postgres with PostGIS in the container, compares row counts with `.counts`, and fails if a table has fewer rows or a migration failed. |
| `decrypt-dump.sh` | your machine | Disaster recovery: decrypts the newest (or a named) dump to a mounted folder, for `scp` to the server. |

Pings, each `/start` then success or `/fail`: `BACKUP_HEALTHCHECK_URL` (daily), `BACKUP_CHECK_HEALTHCHECK_URL` (daily)
and, from your local `restore-test.env`, `RESTORE_TEST_HEALTHCHECK_URL` (monthly).

## Off-site copy

Off unless `OFFSITE_REMOTE` and `OFFSITE_PATH` are both set in `.env`. Setting only one fails the backup and pings
`/fail`, so a half-done setup doesn't pass for a working one. Any provider rclone supports works: `OFFSITE_REMOTE` is an
rclone [connection string](https://rclone.org/docs/#connection-strings) ending in `:`, and `OFFSITE_PATH` is the bucket
or folder under it. The scripts wrap it in an alias remote called `offsite:`, so log lines don't show the key.

The copy holds only encrypted files and uses `--immutable`: an object already there is never overwritten. Old dumps
pile up, so give the provider its own expiry rule for `postgres/`. Use an account that shares nothing with Cloudflare.

## Trying it

After Zach changes `.env`, he recreates the service and runs one backup and its check by hand:

```
docker compose -f compose.prod.yml --env-file .env up -d backup
docker compose -f compose.prod.yml run --rm backup bash -c "backup.sh && backup-check.sh"
```

Then the restore test on his machine ([docs/hosting.md](../../docs/hosting.md#restore-test)).
