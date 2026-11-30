#!/usr/bin/env bash
# One backup run (docs/hosting.md, "Backups"). Everything it writes is encrypted with age to the public key(s) in
# BACKUP_AGE_RECIPIENT; the private key is never on the server. Without a valid key it refuses to run and pings /fail.
#   1. pg_dump (custom format), checked with pg_restore --list, encrypted, to
#      backups:<bucket>/postgres/dementiahelper-<UTC timestamp>.dump.age, with a plain-text row count per table
#      (dementiahelper-<stamp>.counts: table names and numbers only) for the restore test to compare against
#   2. when OFFSITE_REMOTE and OFFSITE_PATH are set, the same encrypted dump and counts to a second provider in
#      another account (README.md)
# Nothing is deleted here: old dumps go by the bucket's lifecycle rule, and its lock rule stops anyone deleting a
# backup early, whoever holds this token.
# Run by hand: docker compose -f compose.prod.yml exec backup backup.sh
set -euo pipefail

: "${BACKUP_BUCKET:?}"
stamp=$(date -u +%Y%m%dT%H%M%SZ)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

hc() { [[ -n "${HEALTHCHECK_URL:-}" ]] && curl -fsS -m 10 --retry 3 "${HEALTHCHECK_URL}$1" > /dev/null || true; }

# shellcheck source=age-recipients.sh
if ! source "$(dirname "$0")/age-recipients.sh"; then
  hc /fail
  exit 1
fi

# The off-site copy is off unless both are set. Half a setting fails the run rather than quietly skipping the copy
# someone meant to turn on.
offsite=false
if [[ -n "${OFFSITE_REMOTE:-}" || -n "${OFFSITE_PATH:-}" ]]; then
  if [[ -z "${OFFSITE_REMOTE:-}" || -z "${OFFSITE_PATH:-}" || "${OFFSITE_REMOTE}" != *: ]]; then
    echo "backup: set both OFFSITE_REMOTE (an rclone remote ending in ':') and OFFSITE_PATH, or neither" >&2
    hc /fail
    exit 1
  fi
  # An alias remote, so log lines and errors name "offsite:" and not the connection string's key.
  export RCLONE_CONFIG_OFFSITE_TYPE=alias
  export RCLONE_CONFIG_OFFSITE_REMOTE="${OFFSITE_REMOTE}${OFFSITE_PATH}"
  offsite=true
fi

trap 'hc /fail; rm -rf "$work"' ERR
hc /start

dump="dementiahelper-${stamp}.dump.age"
counts="dementiahelper-${stamp}.counts"
echo "backup ${stamp}: dumping postgres"
# Counted just before the dump, so the restore test can compare. Rows written in between make the dump a little
# bigger than the counts, never smaller.
psql -tA -c "select string_agg(format('select %L || '' '' || count(*) from %I', table_name, table_name), ' union all ' order by table_name)
    from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE' and table_name <> 'spatial_ref_sys'" \
  | psql -tA > "$work/$counts"
pg_dump --format=custom --no-owner --file="$work/dementiahelper.dump"
pg_restore --list "$work/dementiahelper.dump" > /dev/null   # fails on a truncated or corrupt dump
age -e "${age_args[@]}" -o "$work/$dump" "$work/dementiahelper.dump"
size=$(du -h "$work/dementiahelper.dump" | cut -f1)
rm -f "$work/dementiahelper.dump"   # the plain dump never leaves this container
rclone copyto "$work/$dump" "backups:${BACKUP_BUCKET}/postgres/${dump}"
rclone copyto "$work/$counts" "backups:${BACKUP_BUCKET}/postgres/${counts}"

if $offsite; then
  # --immutable: an object already there is never overwritten, so a bad run can't replace a good copy.
  echo "backup ${stamp}: copying the dump off-site"
  rclone copyto "$work/$dump" "offsite:postgres/${dump}" --immutable
  rclone copyto "$work/$counts" "offsite:postgres/${counts}" --immutable
fi

hc ""
echo "backup ${stamp}: done (${size} dump, encrypted$($offsite && echo "; copied off-site"))"
