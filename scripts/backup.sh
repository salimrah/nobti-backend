#!/usr/bin/env bash
# Runs on the server. Encrypts a backup and stores it outside the server.
#
#   scripts/backup.sh db       the database; run it every hour
#   scripts/backup.sh files    uploads, signing keys and .env; run it every night
#
# Settings in .env:
#   BACKUP_PUBLIC_KEY   age1...: made by "age-keygen". Keep the private key away from the server; without
#                       it no backup can be read.
#   BACKUP_TARGET       gs://bucket, or a directory such as another disk
#
# .env is part of the backup because the database cannot be read without SECURITY_PII_SECRET_B64
# and SECURITY_HASH_SECRET_B64.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
export PATH="$PATH:/snap/bin" # cron does not have gcloud otherwise

die() { echo "$(date -u +%FT%TZ) ERROR: $*" >&2; exit 1; }
setting() { sed -n "s/^$1=//p" .env | tail -1; }

[ -f .env ] || die "there is no .env in $PWD"
key=$(setting BACKUP_PUBLIC_KEY)
target=$(setting BACKUP_TARGET)
[ -n "$key" ] && [ -n "$target" ] || die "set BACKUP_PUBLIC_KEY and BACKUP_TARGET in .env"
command -v age >/dev/null || die "age is not installed (apt install age)"

content() {
    case "$1" in
        db) docker exec noba-postgres pg_dump -U "$(setting DB_USER)" -Fc noba ;;
        files) COMPOSE_FILE=docker-compose.prod.yml docker compose run --rm -T files \
                   tar -c -C /backup env keys media </dev/null ;;
    esac
}

kind=${1:-}
case "$kind" in
    db) suffix=dump ;;
    files) suffix=tar ;;
    *) sed -n '2,5s/^# \{0,1\}//p' "$0"; exit 1 ;;
esac

mkdir -p backups
exec 9>"backups/.$kind.lock"
flock -n 9 || die "the previous $kind backup is still running"

file=$(mktemp "backups/.$kind.XXXXXX")
trap 'rm -f "$file"' EXIT
name="$kind/$(date -u +%Y-%m-%dT%H%M%SZ).$suffix.age"

content "$kind" | age -r "$key" -o "$file" || die "the $kind backup failed"

case "$target" in
    gs://*) gcloud storage cp --quiet "$file" "$target/$name" || die "could not store $name" ;;
    *) mkdir -p "$target/$kind" && cp "$file" "$target/$name.part" && mv "$target/$name.part" "$target/$name" \
           || die "could not store $name" ;;
esac
touch "backups/.$kind.stored" # scripts/check.sh looks at its age
echo "$(date -u +%FT%TZ) stored $target/$name ($(wc -c < "$file" | tr -d ' ') bytes)"
