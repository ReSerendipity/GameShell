#!/usr/bin/env bash
set -euo pipefail

R="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SRC="$R/app/src/main/java/com/winlator/galgame/EngineDetector.java"
ENTRY="$R/tools/compat-matrix/CompatibilityMatrix.java"

if [[ "${1:-}" == "--help" ]]; then
    echo "usage: bash tools/run_compat_matrix.sh <game-dir> [game-dir ...]"
    echo "exit: 0=无 NOT_READY；1=存在 NOT_READY；2=参数错误"
    exit 0
fi
if [[ $# -eq 0 ]]; then
    echo "usage: bash tools/run_compat_matrix.sh <game-dir> [game-dir ...]" >&2
    exit 2
fi

JAVAC=""
JAVA=""
if command -v javac >/dev/null 2>&1 && command -v java >/dev/null 2>&1; then
    JAVAC="javac"
    JAVA="java"
elif [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/javac" ] && [ -x "$JAVA_HOME/bin/java" ]; then
    JAVAC="$JAVA_HOME/bin/javac"
    JAVA="$JAVA_HOME/bin/java"
fi
if [ -z "$JAVAC" ]; then
    echo "[run_compat_matrix] 未找到 javac/java（PATH 与 JAVA_HOME 都没有）" >&2
    exit 2
fi

TMP="$(mktemp -d "${TMPDIR:-/tmp}/gameshell-compat-matrix.XXXXXX")"
trap 'rm -rf "$TMP"' EXIT

"$JAVAC" -encoding UTF-8 -nowarn -d "$TMP" "$SRC" "$ENTRY"
"$JAVA" -Dfile.encoding=UTF-8 -cp "$TMP" CompatibilityMatrix "$@"
