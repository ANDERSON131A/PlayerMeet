#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -f paper/build/debug/one/ancraft/bridge/paper/CommandSmoke.class || ! -f paper/build/debug/one/ancraft/bridge/paper/DebugCli.class || ! -f paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar ]]; then
  ./paper/build-offline.sh
fi
export ANCRAFT_DISCORD_TOKEN=fixture-token
case "${1:-list}" in
  commands) unset ANCRAFT_DISCORD_TOKEN; java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/stubs:paper/build/debug one.ancraft.bridge.paper.CommandSmoke;;
  unit) java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/test one.ancraft.bridge.paper.AdapterTest;;
  history) java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/debug one.ancraft.bridge.paper.HistoryRecoveryTest;;
  mutation-wire) java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/test one.ancraft.bridge.paper.MutationWireTest;;
  gateway-wire) java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/debug one.ancraft.bridge.paper.GatewayWireTest;;
  *) java -ea -cp paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar:paper/build/stubs:paper/build/debug one.ancraft.bridge.paper.DebugCli "$@";;
esac
