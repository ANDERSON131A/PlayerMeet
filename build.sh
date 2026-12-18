#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build/classes build/test-classes
mkdir -p build/classes build/test-classes reports
if command -v javac >/dev/null; then compiler=(javac); else compiler=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
if command -v jar >/dev/null; then archiver=(jar); else archiver=(java -m jdk.jartool/sun.tools.jar.Main); fi
find src/main/java -name '*.java' | sort > build/main-sources.txt
find src/test/java -name '*.java' | sort > build/test-sources.txt
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -Xlint:all -d build/classes @build/main-sources.txt
"${compiler[@]}" -source 21 -target 21 -encoding UTF-8 -Xlint:all -cp build/classes -d build/test-classes @build/test-sources.txt
"${archiver[@]}" --create --file build/ancraft-bridge-core.jar -C build/classes .
java -ea -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.Regression | tee reports/regression.txt
java -ea -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.ScenarioRunner | tee reports/scenarios.txt
java -ea -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.DurabilityTest | tee reports/durability-tests.txt
java -ea -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.CustomizationTest | tee reports/customization-tests.txt
java -ea -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.SoakTest | tee reports/soak-tests.txt
java -ea -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.AsyncMutationTest | tee reports/async-tests.txt
java -cp build/ancraft-bridge-core.jar:build/test-classes one.ancraft.bridge.sitl.Demo | tee reports/demo.txt
