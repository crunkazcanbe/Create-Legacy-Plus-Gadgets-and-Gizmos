#!/bin/sh
# Compile Create Legacy+ (branch pride HEAD, in a throwaway worktree so nobody's WIP leaks in) and pack its MCP-named
# classes + the Valkyrien Skies signature stubs into libs/ (compile only, never shipped).
set -e
OUT="$(cd "$(dirname "$0")/.." && pwd)/libs"; W=${TMPDIR:-/tmp}/cl-gizmos-wt
cd ~/mc-mods/create-legacy && rm -rf "$W" && git worktree add --detach -f "$W" pride
cd "$W" && chmod +x gradlew && JAVA_HOME=/usr/lib/jvm/java-8-openjdk ./gradlew compileJava compileVsapiJava -q
mkdir -p "$OUT"
(cd build/classes/java/main && jar cf "$OUT/create-legacy-plus-dev.jar" .)
(cd build/classes/java/vsapi && jar cf "$OUT/vsapi-stubs.jar" .)
cd ~/mc-mods/create-legacy && git worktree remove --force "$W"
