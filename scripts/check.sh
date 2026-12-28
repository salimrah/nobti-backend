#!/usr/bin/env bash
# Runs on the server every 5 minutes. Reports to ALERT_URL in .env, which is a check at Healthchecks.io or
# a compatible service:
#   all is well    GET  $ALERT_URL
#   problems       POST $ALERT_URL/fail, with one line per problem
# The service also sends an alert when the reports stop, so a dead server is noticed as well.
#
#   scripts/check.sh         check and report
#   scripts/check.sh test    send a test alert
set -uo pipefail
cd "$(dirname "$0")/.."
umask 077

# Long enough for a restart, which takes 2 to 3 minutes, not to count as an outage.
patience=${CHECK_PATIENCE:-240}
certificate_days=${CHECK_CERTIFICATE_DAYS:-7}

setting() { sed -n "s/^$1=//p" .env | tail -1; }
problem() { problems+="- $*"$'\n'; }
quick() { timeout 20 "$@" 2>/dev/null; }

report() { # [problems]
    local send=(curl -fsS -m 15 --retry 3 -o /dev/null)
    if [ -n "${1:-}" ]; then
        "${send[@]}" --data-raw "$1" "$url/fail"
    else
        "${send[@]}" "$url"
    fi || { echo "$(date -u +%FT%TZ) ERROR: could not report to ALERT_URL" >&2; exit 1; }
}

api_answers() {
    local end=$((SECONDS + patience))
    until quick curl -fsS -m 10 -o /dev/null --resolve "$domain:443:127.0.0.1" "https://$domain/readyz"; do
        [ $SECONDS -lt $end ] || return 1
        sleep 10
    done
}

check_containers() {
    local name names="noba-backend noba-postgres noba-redis noba-caddy"
    [ -z "$(setting ADMIN_DOMAIN)" ] || names+=" nobti-admin"
    for name in $names; do
        [ "$(quick docker inspect -f '{{.State.Status}}' "$name")" = running ] || problem "$name is not running"
    done
    REDISCLI_AUTH=$(setting REDIS_PASSWORD) quick docker exec -e REDISCLI_AUTH noba-redis redis-cli ping \
        | grep -q PONG || problem "Redis does not answer; the application continues without it"

    # The count starts at 0 with every release.
    local restarts started
    read -r restarts started < <(quick docker inspect -f '{{.RestartCount}} {{.State.StartedAt}}' noba-backend)
    if [ "${restarts:-0}" -gt 0 ] && [ $(($(date +%s) - $(date -d "$started" +%s))) -lt 600 ]; then
        problem "The application stopped and was started again ($restarts times since the release)"
    fi
}

check_application() {
    local errors tasks failed waiting
    errors=$(quick docker logs --since 5m noba-backend | grep -c '"level":"ERROR"')
    [ "$errors" -lt 5 ] || problem "$errors errors in the application log in 5 minutes"

    if tasks=$(quick docker exec noba-postgres psql -qAt -F ' ' -U "$(setting DB_USER)" -d noba -c "
        select count(*) filter (where next_attempt_at is null and created_at > now() - interval '3 hours'),
               count(*) filter (where next_attempt_at < now() - interval '15 minutes') from event_task"); then
        read -r failed waiting <<< "$tasks"
        [ "$failed" = 0 ] || problem "$failed background tasks (emails, messages, points) failed for good; see event_task"
        [ "$waiting" = 0 ] || problem "$waiting background tasks have been waiting for more than 15 minutes"
    else
        problem "The database does not answer"
    fi
}

check_server() {
    local used
    used=$(df --output=pcent . | tail -1 | tr -dc 0-9)
    [ "$used" -lt 85 ] || problem "The disk is $used% full"

    quick openssl s_client -connect 127.0.0.1:443 -servername "$domain" </dev/null \
        | openssl x509 -noout -checkend $((certificate_days * 86400)) >/dev/null 2>&1 \
        || problem "The certificate of $domain expires within $certificate_days days"
}

check_backup() { # kind, minutes
    [ -n "$(find "backups/.$1.stored" -mmin "-$2" 2>/dev/null)" ] \
        || problem "No backup of the $3 in the last $(($2 / 60)) hours; see backups/backup.log"
}

[ -f .env ] || { echo "ERROR: there is no .env in $PWD" >&2; exit 1; }
url=$(setting ALERT_URL)
[ -n "$url" ] || { echo "ERROR: set ALERT_URL in .env" >&2; exit 1; }
domain=$(setting API_DOMAIN)
[ -n "$domain" ] || domain=$(setting APP_DOMAIN) domain=api.${domain:-nobti.ma}

if [ "${1:-}" = test ]; then
    report "- This is a test alert from $domain"
    echo "Test alert sent. The next check ends it."
    exit
fi

mkdir -p backups
exec 9>backups/.check.lock
flock -n 9 || exit 0
# A release stops the application on purpose and tests it itself.
releasing() { ! flock -n .release.lock true; }
releasing && exit 0

problems=
api_answers || problem "The API does not answer"
check_containers
check_application
check_server
check_backup db 130 database
check_backup files 1560 "uploads and settings"

releasing && exit 0
[ -z "$problems" ] || printf '%s problems:\n%s' "$(date -u +%FT%TZ)" "$problems"
report "$problems"
