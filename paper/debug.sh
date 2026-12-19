#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -f paper/build/debug/one/ancraft/bridge/paper/CommandSmoke.class || ! -f paper/build/debug/one/ancraft/bridge/paper/DebugCli.class || ! -f paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar ]]; then
  ./paper/build-offline.sh
fi
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=';';; *) sep=':';; esac
cp_candidate_full="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/stubs${sep}paper/build/debug"
cp_candidate="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/test"
cp_candidate_debug="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/debug"
export ANCRAFT_DISCORD_TOKEN=fixture-token
case "${1:-list}" in
  commands) unset ANCRAFT_DISCORD_TOKEN; java -Dstdout.encoding=UTF-8 -ea -cp "$cp_candidate_full" one.ancraft.bridge.paper.CommandSmoke;;
  unit) java -ea -cp "$cp_candidate" one.ancraft.bridge.paper.AdapterTest;;
  history) java -ea -cp "$cp_candidate_debug" one.ancraft.bridge.paper.HistoryRecoveryTest;;
  mutation-wire) java -ea -cp "$cp_candidate" one.ancraft.bridge.paper.MutationWireTest;;
  gateway-wire) java -ea -cp "$cp_candidate_debug" one.ancraft.bridge.paper.GatewayWireTest;;
  *) java -Dstdout.encoding=UTF-8 -ea -cp "$cp_candidate_full" one.ancraft.bridge.paper.DebugCli "$@";;
esac
