#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
unset ANCRAFT_DISCORD_TOKEN
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
current=paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar
previous=${1:-$current}
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=';';; *) sep=':';; esac
for step in seed verify; do
    jar=$current
    if [[ "$step" == seed ]]; then jar=$previous; fi
    test -f "$jar"
    echo "$step SHA256 $(sha256sum "$jar" | cut -d' ' -f1)"
    java -ea -cp "$jar${sep}paper/build/stubs${sep}paper/build/debug" one.ancraft.bridge.paper.UpgradeSmoke "$step" "$scratch"
done
