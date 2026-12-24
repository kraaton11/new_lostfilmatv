#!/usr/bin/env bash
set -euo pipefail
script="$(dirname "$0")/pr-scope.sh"

check() {
    local expected=$1 actual
    shift
    actual=$(printf '%s\0' "$@" | bash "$script")
    [[ "$actual" == "$expected" ]] || {
        echo "Expected $expected for $*, got $actual" >&2
        exit 1
    }
}

check docs README.md docs/guide.md DEVELOPMENT.md AGENTS.md
check tests app/src/test/resources/example.html docs/guide.md
check tests app/src/androidTest/java/FocusTest.kt
check full app/src/test/java/Test.kt app/src/main/java/App.kt
check full .github/workflows/pull-request-checks.yml
check full gradle/libs.versions.toml
check full app/src/main/assets/help.md
check full $'app/src/main/java/App.kt\nREADME.md'
check full app/src/main/App.kt app/src/test/Test.kt README.md
[[ $(bash "$script" </dev/null) == full ]]
