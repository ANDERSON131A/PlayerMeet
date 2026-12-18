#!/usr/bin/env bash
# Only run in a disposable directory, with explicit EULA consent. No production server path or token.
set -euo pipefail
cd "$(dirname "$0")/../.."
if [[ "${1:-}" != --accept-eula ]]; then
  echo 'Purpur smoke requires explicit Minecraft EULA acceptance (--accept-eula)' >&2
  exit 2
fi
unset ANCRAFT_DISCORD_TOKEN
test -s paper/target/PlayerMeet.jar
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
base=https://api.purpurmc.org/v2/purpur/26.1.2/2591
curl --proto '=https' --proto-redir '=https' -fsSL --max-time 180 --retry 2 "$base/download" -o "$tmp/purpur.jar"
# Check the build fingerprint published by the Purpur API. Transport is HTTPS.
echo "dcb329eabfabbf621c6eede675c1eae6  $tmp/purpur.jar" | md5sum --check -
sha256sum "$tmp/purpur.jar" paper/target/PlayerMeet.jar
if command -v python3 >/dev/null; then py=(python3); else py=(python); fi
"${py[@]}" paper/debug/real-server-smoke.py --server-jar "$tmp/purpur.jar" --plugin-jar paper/target/PlayerMeet.jar --accept-eula --timeout 300
