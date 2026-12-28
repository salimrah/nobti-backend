#!/usr/bin/env bash
# Builds one release: the application and migration images, named after the commit, with the files the
# server needs. Prints the path of the archive.
#
# Usage: scripts/package-release.sh
#
# Then, on the server, in the directory that holds .env:
#   tar xzf noba-<tag>.tar.gz && scripts/release.sh deploy <tag>
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -n "$(git status --porcelain --untracked-files=no; git status --porcelain -- modules)" ]; then
    echo "ERROR: commit your changes first; a release is named after its commit" >&2
    exit 1
fi
tag=$(git rev-parse --short=12 HEAD)
archive="$PWD/target/noba-$tag.tar.gz"

{
    ./mvnw -B -q -DskipTests -Dspotbugs.skip=true -Djacoco.skip=true clean package
    # The server is amd64, a recent Mac is not.
    docker build --platform linux/amd64 -t "noba-backend:$tag" -f docker/Dockerfile .
    docker build --platform linux/amd64 -t "noba-backend-migration:$tag" -f docker/Dockerfile.migrate .

    files=$(mktemp -d)
    trap 'rm -rf "$files"' EXIT
    mkdir -p "$files/scripts" "$files/deploy" target
    cp docker/docker-compose.prod.yml docker/docker-compose.admin.yml "$files/"
    cp deploy/Caddyfile "$files/deploy/"
    cp scripts/release.sh scripts/smoke-test.sh scripts/backup.sh scripts/restore.sh scripts/check.sh "$files/scripts/"
    chmod +x "$files"/scripts/*.sh
    docker save "noba-backend:$tag" "noba-backend-migration:$tag" -o "$files/images-$tag.tar"
    COPYFILE_DISABLE=1 tar czf "$archive" -C "$files" \
        "images-$tag.tar" docker-compose.prod.yml docker-compose.admin.yml deploy scripts
} >&2

echo "$archive"
