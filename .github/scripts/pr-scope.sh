#!/usr/bin/env bash
# Читаем весь git diff -z, чтобы не прервать конвейер при pipefail.
set -euo pipefail

# Без аргументов классифицируем список путей из stdin.
if (( $# )); then
    event=$1
    base=${2:-}
    scope=full
    if [[ "$event" == pull_request || "$event" == push ]] &&
        [[ "$base" =~ ^[0-9a-f]{40}$ ]] && git cat-file -e "$base^{commit}" 2>/dev/null; then
        # При переименовании учитываем и старый, и новый путь.
        scope=$(git diff --no-renames --name-only -z "$base" HEAD | bash "$0")
        # Сокращённый набор для тестовых файлов разрешён только на PR.
        if [[ "$event" == push && "$scope" == tests ]]; then scope=full; fi
    fi
    echo "$scope"
    exit 0
fi

scope=
while IFS= read -r -d '' path; do
    case "$path" in
        .github/workflows/pull-request-checks.yml|.github/scripts/pr-scope.sh|.github/scripts/test-pr-scope.sh) scope=${scope:-docs} ;;
        README.md|DEVELOPMENT.md|AGENTS.md|docs/*.md|docs/screenshots/*.png) scope=${scope:-docs} ;;
        app/src/test/*|app/src/androidTest/*)
            if [[ "$scope" != full ]]; then scope=tests; fi ;;
        *) scope=full ;;
    esac
done
echo "${scope:-full}"
