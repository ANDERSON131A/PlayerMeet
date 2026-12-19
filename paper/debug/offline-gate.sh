#!/usr/bin/env bash
# Run from a full local checkout. No game server, remote Discord or live credentials.
set -euo pipefail
cd "$(dirname "$0")/../.."
unset ANCRAFT_DISCORD_TOKEN
export LC_ALL=C
case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) sep=';';; *) sep=':';; esac
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
report=paper/reports/offline-gate.txt
mkdir -p paper/reports
echo "Offline regression $(git rev-parse HEAD)" | tee "$report"
trap 'echo "FAIL offline gate at line $LINENO (exit $?)" | tee -a "$report" >&2' ERR
java -version 2>&1 | tee -a "$report"
./paper/build-offline.sh 2>&1 | tee "$scratch/suite.log"
grep '^RESULT:' "$scratch/suite.log" | tee -a "$report"
cp="paper/build/PlayerMeet-OFFLINE-CANDIDATE.jar${sep}paper/build/stubs${sep}paper/build/debug"
java -Dstdout.encoding=UTF-8 -ea -cp "$cp" one.ancraft.bridge.paper.ExtraAudit | tee -a "$report"
./paper/debug.sh script paper/debug/scenarios/sample.cli > "$scratch/sample.log"
# Compare player-visible state at all three timestamps, not just the CLI exit status.
tr -d '\r' < "$scratch/sample.log" > "$scratch/sample.txt"
awk '
  /^=== SAMPLE/ { print $3 }
  /^DISCORD (events|alerts) / { print $2, $3 }
' "$scratch/sample.txt" > "$scratch/counts.txt"
diff -u - "$scratch/counts.txt" <<'EXPECTED'
t=5000ms
events count=1
alerts count=3
t=60000ms
events count=1
alerts count=2
t=65000ms
events count=1
alerts count=0
EXPECTED
grep -Fq '小明 丨↣ 看我蓋的房子 [house.png]' "$scratch/sample.txt"
echo 'PASS sample: 3/2/0 alerts, one history, Chinese text and attachment' | tee -a "$report"

# Compile only pinned historical source trees, never historical build scripts or binary artifacts.
for rev in d4a6fe51fca709c1e5a83640b82583deaf6866a3 dbccabccab6bc1c369f8fda48c8f65ec6beee372 \
           b15449e0f2f53af2824ba81c9fda00323560a5b9 7577f715c4718762f618ba3e8134fd35e7c2a59a; do
    echo "Upgrade + rollback $rev" | tee -a "$report"
    mkdir "$scratch/$rev"
    git archive "$rev" src/main/java paper/offline-api/src paper/src/main | tar -x -C "$scratch/$rev"
    (
        cd "$scratch/$rev"
        find src/main/java paper/offline-api/src paper/src/main/java -name '*.java' | sort > sources.txt
        javac -proc:none --release 21 -encoding UTF-8 -d classes @sources.txt
        jar cf old.jar -C classes one -C paper/src/main/resources .
    )
    ./paper/debug/upgrade.sh "$scratch/$rev/old.jar" --rollback | tee -a "$report"
done
echo 'PASS offline gate' | tee -a "$report"
