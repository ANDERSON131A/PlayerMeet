#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
unset ANCRAFT_DISCORD_TOKEN
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
current=paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar
previous=${1:-$current}
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
        # MSYS does not convert a POSIX path embedded in a semicolon-separated classpath.
        previous=$(cygpath -am "$previous")
        sep=';';;
    *) sep=':';;
esac
steps=(seed verify)
if [[ "${2:-}" == --rollback ]]; then steps+=(rollback); fi
for step in "${steps[@]}"; do
    jar=$current
    if [[ "$step" != verify ]]; then jar=$previous; fi
    test -f "$jar"
    echo "$step SHA256 $(sha256sum "$jar" | cut -d' ' -f1)"
    java -ea -cp "$jar${sep}paper/build/stubs${sep}paper/build/debug" one.ancraft.bridge.paper.UpgradeSmoke "$step" "$scratch"
done
