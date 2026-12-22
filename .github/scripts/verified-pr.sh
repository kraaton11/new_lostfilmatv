#!/usr/bin/env bash
# Выводим только номер успешного запуска. Любая неопределённость требует полных проверок.
set -euo pipefail

[[ "$GITHUB_EVENT_NAME" == push && "$GITHUB_REF" == refs/heads/main ]]
read -r commit base head extra <<< "$(git rev-list --parents -n 1 HEAD)"
[[ "$commit" == "$GITHUB_SHA" && "$base" == "$BEFORE_SHA" && -z "$extra" ]]
[[ "$head" =~ ^[a-f0-9]{40}$ ]]
tree=$(git rev-parse 'HEAD^{tree}')

# head_sha в Actions указывает на ветку PR, а checkout проверяет результат слияния.
# Поэтому дополнительно сверяем дерево с именем отчёта Kover из того же запуска.
api="repos/$GITHUB_REPOSITORY/actions"
run=$(gh api "$api/workflows/pull-request-checks.yml/runs?event=pull_request&head_sha=$head&per_page=1" |
    jq -er --arg repo "$GITHUB_REPOSITORY" --arg head "$head" '
        .workflow_runs[0] |
        select(.event == "pull_request" and .head_sha == $head and
               .head_repository.full_name == $repo and .status == "completed" and
               .conclusion == "success") | .id')
[[ "$run" =~ ^[0-9]+$ ]]
gh api "$api/runs/$run/artifacts" |
    jq -e --arg name "debug-unit-test-coverage-$tree" '
        any(.artifacts[]; .name == $name and .expired == false)' >/dev/null
echo "$run"
