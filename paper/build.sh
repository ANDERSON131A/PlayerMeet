#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
if ! command -v mvn >/dev/null; then
  echo "Install Maven 3.9+ and Java 25 JDK; official Paper API dependency is required." >&2
  exit 2
fi
if ! java -version 2>&1 | grep -q 'version "25'; then
  echo "Java 25 JDK required for Paper 26.x." >&2
  exit 2
fi
mvn -B -DskipTests clean package "$@"
echo "Built: $PWD/target/AncraftBridge.jar"
