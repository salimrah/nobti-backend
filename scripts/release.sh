#!/usr/bin/env bash
# Runs on the server, next to .env and docker-compose.prod.yml.
#
#   scripts/release.sh deploy <tag>      migrate, start, test; returns to the running version on failure
#   scripts/release.sh rollback [tag]    start the previous (or given) version again
#
# A rollback changes the application, not the database, so migrations must also suit the version before
# them. A copy of the database is made before every migration, in backups/before-<tag>.dump.
set -euo pipefail
cd "$(dirname "$0")/.."

die() { echo "ERROR: $*" >&2; exit 1; }

setting() { sed -n "s/^$1=//p" .env | tail -1; }

save_settings() { # DOCKER_TAG DOCKER_TAG_PREVIOUS
    local new
    new=$(mktemp .env.XXXXXX) # readable by the owner only
    { grep -vE '^DOCKER_TAG(_PREVIOUS)?=' .env || true; } > "$new"
    [ -z "$(tail -c1 "$new")" ] || echo >> "$new"
    printf 'DOCKER_TAG=%s\nDOCKER_TAG_PREVIOUS=%s\n' "$1" "$2" >> "$new"
    mv "$new" .env
}

# The image tag of the running container; empty on a new server.
running_tag() { docker inspect -f '{{.Config.Image}}' noba-backend 2>/dev/null | sed 's/.*://' || true; }

require_image() {
    docker image inspect "$1" >/dev/null 2>&1 || docker pull "$1" || die "There is no image $1"
}

healthy() {
    local state
    for _ in $(seq 150); do
        state=$(docker inspect -f '{{.State.Health.Status}} {{.RestartCount}}' noba-backend 2>/dev/null || echo "none 0")
        case "$state" in
            "healthy "*) return 0 ;;
            *" "[3-9] | *" "[1-9][0-9]*) echo "The application keeps stopping" >&2; return 1 ;;
        esac
        sleep 2
    done
    echo "The application was not healthy in time" >&2
    return 1
}

# Through the reverse proxy, as clients do, but without depending on DNS.
answers() {
    local domain
    domain=$(setting API_DOMAIN)
    [ -n "$domain" ] || domain=$(setting APP_DOMAIN) domain=api.${domain:-nobti.ma}
    for _ in 1 2 3 4 5 6; do
        SMOKE_RESOLVE="$domain:443:127.0.0.1" scripts/smoke-test.sh "https://$domain" 10 && return 0
        sleep 5
    done
    return 1
}

refresh_proxy() {
    # Compose does not notice a changed Caddyfile.
    if docker exec noba-caddy cat /etc/caddy/Caddyfile 2>/dev/null | cmp -s - deploy/Caddyfile; then
        return 0
    fi
    docker restart noba-caddy >/dev/null
}

start() {
    echo "==> Starting $1"
    export DOCKER_TAG=$1
    docker compose up -d noba-backend && healthy && docker compose up -d && refresh_proxy && answers
}

deploy() {
    local tag=$1 before
    before=$(running_tag)

    if [ -f "images-$tag.tar" ]; then
        docker load -i "images-$tag.tar"
        rm "images-$tag.tar"
    fi
    require_image "$image:$tag"
    require_image "$image-migration:$tag"

    export DOCKER_TAG=$tag
    docker compose up -d --wait postgres redis

    echo "==> Copying the database"
    mkdir -p backups
    (umask 077; docker exec noba-postgres pg_dump -U "$(setting DB_USER)" -Fc noba > "backups/before-$tag.dump")
    ls -t backups/before-*.dump | tail -n +6 | while read -r old; do rm -- "$old"; done

    echo "==> Migrating"
    docker compose run --rm -T migration </dev/null \
        || die "The migration failed. The application was not changed (${before:-not running})."

    if start "$tag"; then
        if [ "$before" = "$tag" ]; then before=$(setting DOCKER_TAG_PREVIOUS); fi
        save_settings "$tag" "$before"
        echo "==> $tag is running"
        return
    fi
    docker logs --tail 40 noba-backend >&2 || true
    if [ -z "$before" ] || [ "$before" = "$tag" ]; then
        die "$tag does not work, and there is no other version to return to"
    fi
    echo "==> $tag does not work, returning to $before" >&2
    start "$before" || die "$before does not work either. The database copy is backups/before-$tag.dump"
    die "$tag was not released. $before is running again."
}

rollback() {
    local before tag=${1:-$(setting DOCKER_TAG_PREVIOUS)}
    before=$(running_tag)
    [ -n "$tag" ] || die "No previous version is known; name one"
    [ "$tag" != "$before" ] || die "$tag is already running"
    require_image "$image:$tag"
    start "$tag" || die "$tag does not work. To return: scripts/release.sh rollback $before"
    save_settings "$tag" "$before"
    echo "==> $tag is running again"
}

[ -f .env ] || die "Run this on the server: there is no .env in $PWD"
[ -n "$(setting DB_USER)" ] || die "DB_USER must be set in .env"
image=$(setting DOCKER_IMAGE)
image=${image:-noba-backend}
export COMPOSE_FILE=docker-compose.prod.yml
if [ -n "$(setting ADMIN_DOMAIN)" ]; then
    COMPOSE_FILE=$COMPOSE_FILE:docker-compose.admin.yml
fi

exec 9>.release.lock
flock -n 9 || die "Another release is running"

case "${1:-}" in
    deploy)
        [ -n "${2:-}" ] && [ "$2" != latest ] || die "Name the version to deploy, such as 1a2b3c4d5e6f"
        deploy "$2" ;;
    rollback) rollback "${2:-}" ;;
    *) sed -n '2,8s/^# \{0,1\}//p' "$0"; exit 1 ;;
esac
