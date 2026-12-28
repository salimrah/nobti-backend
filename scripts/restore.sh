#!/usr/bin/env bash
# Runs on the server, next to docker-compose.prod.yml. Afterwards start the application with
# "scripts/release.sh deploy <tag>".
#
#   scripts/restore.sh files <file.tar.age> <private-key-file>     .env (if there is none), uploads, keys
#   scripts/restore.sh db <file.dump.age> <private-key-file>       the database
#   scripts/restore.sh db backups/before-<tag>.dump                a copy made by release.sh
#
# On a new server restore the files first: the database needs the passwords in .env.
# The replaced database is kept as noba_replaced; drop it when all is well.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077

die() { echo "ERROR: $*" >&2; exit 1; }
setting() { sed -n "s/^$1=//p" .env | tail -1; }
sql() { docker exec -i noba-postgres psql -qAt -v ON_ERROR_STOP=1 -U "$(setting DB_USER)" -d "$1" -c "$2"; }

kind=${1:-} file=${2:-} key=${3:-}
[ -f "$file" ] || { sed -n '5,8s/^# \{0,1\}//p' "$0"; exit 1; }
content() {
    case "$file" in
        *.age) age -d -i "$key" "$file" ;;
        *) cat "$file" ;;
    esac
}
case "$file" in *.age) [ -f "$key" ] || die "name the private key file" ;; esac
export COMPOSE_FILE=docker-compose.prod.yml
SECONDS=0

stop_application() { docker stop -t 60 noba-backend >/dev/null 2>&1 || true; }

restore_files() {
    if [ ! -f .env ]; then
        content | tar -xO env > .env.restored || die "could not read .env from $file"
        mv .env.restored .env
        echo "==> .env restored"
    fi
    stop_application
    content | docker compose run --rm -T files tar -x -C /backup keys media || die "the files were not restored"
}

restore_db() {
    [ -f .env ] || die "restore the files first: there is no .env"
    docker compose up -d --wait postgres
    [ -z "$(sql postgres "select 1 from pg_database where datname = 'noba_replaced'")" ] \
        || die "noba_replaced still exists from an earlier restore; drop it first"

    # The current database stays as it is until the backup has been read completely.
    sql postgres "drop database if exists noba_restoring"
    sql postgres "create database noba_restoring"
    content | docker exec -i noba-postgres \
        pg_restore -U "$(setting DB_USER)" -d noba_restoring --exit-on-error --no-owner \
        || die "the backup could not be read completely; nothing was replaced"

    stop_application
    sql postgres "select pg_terminate_backend(pid) from pg_stat_activity where datname = 'noba'" >/dev/null
    sql postgres "alter database noba rename to noba_replaced"
    sql postgres "alter database noba_restoring rename to noba"
    echo "==> $(sql noba "select count(*) from users") users, schema $(sql noba \
        "select version from flyway_schema_history where success order by installed_rank desc limit 1")"
}

case "$kind" in
    files) restore_files ;;
    db) restore_db ;;
    *) die "say what to restore: files or db" ;;
esac
echo "==> $kind restored in ${SECONDS} s. Start the application with: scripts/release.sh deploy <tag>"
