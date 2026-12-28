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
check docs README.md docs/screenshots/home.png docs/screenshots/series-catalog.png
check docs docs/screenshots/settings.png
check docs .github/scripts/pr-scope.sh .github/scripts/test-pr-scope.sh DEVELOPMENT.md
check tests .github/scripts/pr-scope.sh app/src/androidTest/java/FocusTest.kt
check full .github/scripts/pr-scope.sh app/src/main/java/App.kt
check full .github/scripts/test-pr-scope.sh .github/scripts/release-smoke.sh
check tests docs/screenshots/home.png app/src/test/java/HomeTest.kt
check full app/src/main/java/App.kt docs/screenshots/home.png
check full docs/screenshots/home.png app/src/main/res/drawable/home.png
check full docs/icons/lf_icon.png
check full docs/screenshots/script.sh
check tests app/src/test/resources/example.html docs/guide.md
check tests app/src/androidTest/java/FocusTest.kt
check full app/src/test/java/Test.kt app/src/main/java/App.kt
check docs .github/workflows/pull-request-checks.yml .github/scripts/pr-scope.sh DEVELOPMENT.md
check full .github/workflows/release.yml
check full .github/workflows/pull-request-checks.yml app/build.gradle.kts
check full gradle/libs.versions.toml
check full app/src/main/assets/help.md
check full $'app/src/main/java/App.kt\nREADME.md'
check full app/src/main/App.kt app/src/test/Test.kt README.md
[[ $(bash "$script" </dev/null) == full ]]

# Воспроизводим push из двух коммитов, чтобы проверить сравнение со всем диапазоном.
script=$(realpath "$script")
repo=$(mktemp -d)
trap 'rm -r "$repo"' EXIT
cd "$repo"
git init -q
git config user.name CI
git config user.email ci@example.invalid

commit_file() {
    mkdir -p "$(dirname "$1")"
    touch "$1"
    git add "$1"
    git commit -qm "$1"
}

check_event() {
    local actual
    actual=$(bash "$script" "$2" "$3" </dev/null)
    [[ "$actual" == "$1" ]] || {
        echo "Expected $1 for $2 from $3, got $actual" >&2
        exit 1
    }
}

commit_file README.md
base=$(git rev-parse HEAD)
commit_file docs/screenshots/home.png
commit_file docs/screenshots/settings.png
check_event docs push "$base"
check_event docs pull_request "$base"
check_event full workflow_dispatch "$base"
check_event full push ""
check_event full push 0000000000000000000000000000000000000000
check_event full push "$(git rev-parse HEAD)"
commit_file app/src/test/java/HomeTest.kt
check_event tests pull_request "$base"
check_event full push "$base"
commit_file app/src/main/java/App.kt
commit_file docs/screenshots/guide.png
check_event full push "$base"
