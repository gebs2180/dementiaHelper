#!/usr/bin/env bash
# Server-side backup check (docs/hosting.md, "Backups"). The server can't decrypt the backups (the private key isn't
# on it), so this checks what it can see, and the full restore test runs on Zach's own machine (restore-test.sh):
#   1. the newest dump exists, is under BACKUP_CHECK_MAX_AGE_HOURS old (default 26), starts with age's header, and
#      has its row-count file next to it
#   2. when the off-site copy is on, it holds the same newest dump (same size)
# schedule.sh runs it after every successful backup. On success it pings BACKUP_CHECK_HEALTHCHECK_URL, on failure
# <url>/fail. By hand: docker compose -f compose.prod.yml exec backup backup-check.sh
set -euo pipefail

: "${BACKUP_BUCKET:?}"
hc() { [[ -n "${BACKUP_CHECK_HEALTHCHECK_URL:-}" ]] && curl -fsS -m 10 --retry 3 "${BACKUP_CHECK_HEALTHCHECK_URL}$1" > /dev/null || true; }
fail() { echo "backup-check: $*" >&2; hc /fail; exit 1; }
max_age_hours="${BACKUP_CHECK_MAX_AGE_HOURS:-26}"
header='age-encryption.org/v1'

offsite=false
if [[ -n "${OFFSITE_REMOTE:-}" || -n "${OFFSITE_PATH:-}" ]]; then
  [[ -n "${OFFSITE_REMOTE:-}" && -n "${OFFSITE_PATH:-}" && "${OFFSITE_REMOTE}" == *: ]] \
    || fail "set both OFFSITE_REMOTE (an rclone remote ending in ':') and OFFSITE_PATH, or neither"
  export RCLONE_CONFIG_OFFSITE_TYPE=alias
  export RCLONE_CONFIG_OFFSITE_REMOTE="${OFFSITE_REMOTE}${OFFSITE_PATH}"
  offsite=true
fi

trap 'hc /fail' ERR
hc /start
failed=0
problem() { echo "backup-check: $*" >&2; failed=1; }

# 1. The newest dump.
latest=$(rclone lsf "backups:${BACKUP_BUCKET}/postgres" --include 'dementiahelper-*.dump.age' | sort | tail -n 1)
[[ -n "$latest" ]] || fail "no encrypted dumps in ${BACKUP_BUCKET}/postgres"
stamp=${latest#dementiahelper-}
stamp=${stamp%.dump.age}
taken=$(date -u -d "${stamp:0:4}-${stamp:4:2}-${stamp:6:2}T${stamp:9:2}:${stamp:11:2}:${stamp:13:2}Z" +%s)
age_hours=$(( ($(date -u +%s) - taken) / 3600 ))
echo "backup-check: newest dump ${latest}, ${age_hours}h old"
(( age_hours < max_age_hours )) || problem "newest dump is ${age_hours}h old (limit ${max_age_hours}h)"
first=$(rclone cat "backups:${BACKUP_BUCKET}/postgres/${latest}" --count ${#header})
[[ "$first" == "$header" ]] || problem "${latest} doesn't start with the age header, so it isn't encrypted"
rclone lsf "backups:${BACKUP_BUCKET}/postgres/dementiahelper-${stamp}.counts" | grep -q . \
  || problem "dementiahelper-${stamp}.counts is missing, so the restore test has nothing to compare against"

# 2. Off-site.
if $offsite; then
  primary_size=$(rclone lsf "backups:${BACKUP_BUCKET}/postgres/${latest}" --format s)
  offsite_size=$(rclone lsf "offsite:postgres/${latest}" --format s 2> /dev/null || true)
  [[ "$offsite_size" == "$primary_size" ]] \
    || problem "off-site copy of ${latest} is missing or a different size (${offsite_size:-none} vs ${primary_size})"
fi

if (( failed )); then fail "FAILED, see above"; fi
hc ""
echo "backup-check: OK"
