#!/usr/bin/env bash
# Читаем весь git diff -z, чтобы не прервать конвейер при pipefail.
set -euo pipefail
scope=
while IFS= read -r -d '' path; do
    case "$path" in
        .github/scripts/pr-scope.sh|.github/scripts/test-pr-scope.sh) scope=${scope:-docs} ;;
        README.md|DEVELOPMENT.md|AGENTS.md|docs/*.md|docs/screenshots/*.png) scope=${scope:-docs} ;;
        app/src/test/*|app/src/androidTest/*)
            if [[ "$scope" != full ]]; then scope=tests; fi ;;
        *) scope=full ;;
    esac
done
echo "${scope:-full}"
