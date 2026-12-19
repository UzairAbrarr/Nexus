#!/bin/bash
# Builds (skipping tests for speed) and starts NEXUS with assertions enabled. Open http://localhost:8080
set -e
cd "$(dirname "$0")"
mvn -q -DskipTests package
exec java -ea -jar target/nexus.jar "$@"
