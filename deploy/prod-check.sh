#!/usr/bin/env bash
# Read-only health report: sessions may run it, it changes nothing. Run it from a checkout, without deploying it:
#   ssh -o BatchMode=yes deploy@<server> 'bash -s' < deploy/prod-check.sh
# Add a window as the first argument, for example: 'bash -s -- 6h'
set -uo pipefail

since="${1:-1h}"
cd ~/dementiahelper/deploy || exit 1
compose="docker compose -f compose.prod.yml"
# The site address from the running caddy container, so this file holds no domain and never reads .env.
site=$($compose exec -T caddy printenv SITE_ADDRESS </dev/null 2> /dev/null)

echo "== commit"
git -C ~/dementiahelper log -1 --format='%h %ad %s' --date=iso
echo "== services"
$compose ps --format 'table {{.Service}}\t{{.Status}}'
echo "== health"
if [ -n "$site" ]; then
  curl -s -o /dev/null -w 'site %{http_code}\n' "https://$site/"
  curl -s -w '\nhealth %{http_code}\n' "https://$site/actuator/health"
else
  echo "caddy isn't running"
fi
echo "== backend errors since $since"
logs="$($compose logs --since "$since" --no-log-prefix backend 2>&1)"
printf '%s\n' "$logs" | grep -c ' ERROR ' || true
printf '%s\n' "$logs" | grep ' ERROR ' | tail -5 | cut -c1-240

# Read-only queries. </dev/null keeps exec from eating the rest of this script on stdin.
q() { $compose exec -T postgres psql -U dementiahelper -d dementiahelper -X -q -c "begin read only;" -c "$1" -c "rollback;" </dev/null; }
# Counts, states and reasons only: no email addresses are printed.
echo "== migrations"
q "select max(version::int) as version, count(*) filter (where not success) as failed
     from flyway_schema_history where version is not null;"
echo "== resources by type and status"
q "select type, status, count(*) from resource group by type, status order by 1, 2;"
echo "== emails: overdue, stuck sending, failed in the last $since"
q "select count(*) filter (where status = 'PENDING' and next_attempt_at < now() - interval '5 minutes') as overdue,
          count(*) filter (where status = 'SENDING' and updated_at < now() - interval '15 minutes') as stuck_sending,
          count(*) filter (where status = 'FAILED' and updated_at > now() - interval '$since') as failed_recently
     from email_message;"
q "select updated_at::timestamp(0), attempts, status_reason, left(last_error, 160) as last_error from email_message
     where status = 'FAILED' order by updated_at desc limit 3;"
