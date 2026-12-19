#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
./build.sh
mkdir -p paper/build/stubs paper/build/classes paper/build/test paper/reports
rm -rf paper/build/stubs paper/build/classes paper/build/test
mkdir -p paper/build/stubs paper/build/classes paper/build/test
if command -v javac >/dev/null; then compiler=(javac); else compiler=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
if command -v jar >/dev/null; then archiver=(jar); else archiver=(java -m jdk.jartool/sun.tools.jar.Main); fi
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=';';; *) sep=':';; esac
cp_compile="build/playermeet-core.jar${sep}paper/build/stubs"
cp_test_compile="build/playermeet-core.jar${sep}paper/build/classes"
cp_candidate="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/test"
cp_candidate_stubs="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/stubs"
cp_candidate_debug="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/debug"
cp_candidate_full="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/stubs${sep}paper/build/debug"
find paper/offline-api/src -name '*.java' | sort > paper/build/stubs.txt
find paper/src/main/java -name '*.java' | sort > paper/build/sources.txt
find paper/src/test/java -name '*.java' | sort > paper/build/tests.txt
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -d paper/build/stubs @paper/build/stubs.txt
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -Xlint:all -cp "$cp_compile" -d paper/build/classes @paper/build/sources.txt
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -cp "$cp_test_compile" -d paper/build/test @paper/build/tests.txt
"${archiver[@]}" --create --file paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar -C build/classes . -C paper/build/classes . -C paper/src/main/resources .
java -cp "$cp_candidate" one.ancraft.bridge.paper.AdapterTest | tee paper/reports/adapter-tests.txt
java -ea -cp "$cp_candidate" one.ancraft.bridge.paper.MutationWireTest | tee paper/reports/mutation-wire-tests.txt
java -ea -cp "$cp_candidate" one.ancraft.bridge.paper.CheckpointProcessTest | tee paper/reports/checkpoint-process-tests.txt
mkdir -p paper/build/debug
find paper/debug/src -name '*.java' | sort > paper/build/debug-sources.txt
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -Xlint:all -cp "$cp_candidate_stubs" -d paper/build/debug @paper/build/debug-sources.txt
ANCRAFT_DISCORD_TOKEN=fixture-token java -Dstdout.encoding=UTF-8 -ea -cp "$cp_candidate_full" one.ancraft.bridge.paper.DebugCli selftest | tee paper/reports/paper-fixture-tests.txt
java -ea -cp "$cp_candidate_debug" one.ancraft.bridge.paper.GatewayWireTest | tee paper/reports/gateway-wire-tests.txt
java -ea -cp "$cp_candidate_debug" one.ancraft.bridge.paper.HistoryRecoveryTest | tee paper/reports/history-tests.txt
env -u ANCRAFT_DISCORD_TOKEN java -Dstdout.encoding=UTF-8 -ea -cp "$cp_candidate_full" one.ancraft.bridge.paper.CommandSmoke | tee paper/reports/command-smoke.txt
env -u ANCRAFT_DISCORD_TOKEN java -ea -cp "$cp_candidate_full" one.ancraft.bridge.paper.StyleSmoke | tee paper/reports/style-smoke.txt
env -u ANCRAFT_DISCORD_TOKEN java -ea -cp "$cp_candidate_full" one.ancraft.bridge.paper.LinkSmoke | tee paper/reports/link-smoke.txt
./paper/debug/upgrade.sh | tee paper/reports/upgrade-smoke.txt
