#!/usr/bin/env bash
# Локальные проверки без токена и сетевых запросов.
set -euo pipefail
script="$(dirname "$0")/verified-pr.sh"

export GITHUB_EVENT_NAME=push GITHUB_REF=refs/heads/main GITHUB_REPOSITORY=example/repo
export GITHUB_SHA=merge BEFORE_SHA=base
export head=0123456789012345678901234567890123456789
export parents="merge base $head"
export tree=abcdef1234567890123456789012345678901234
export report="debug-unit-test-coverage-$tree"

git() {
    case "$*" in
        'rev-list --parents -n 1 HEAD') echo "$parents" ;;
        'rev-parse HEAD^{tree}') echo "$tree" ;;
        *) return 1 ;;
    esac
}

gh() {
    case "$*" in
        "api repos/example/repo/actions/workflows/pull-request-checks.yml/runs?event=pull_request&head_sha=$head&per_page=1")
            echo '{"workflow_runs":[]}' | jq --arg sha "$head" --arg repo "${repo:-example/repo}" \
                --arg result "${result:-success}" '.workflow_runs += [{
                    id: 42, event: "pull_request", head_sha: $sha,
                    head_repository: {full_name: $repo}, status: "completed", conclusion: $result
                }]'
            ;;
        'api repos/example/repo/actions/runs/42/artifacts')
            [[ "${offline:-no}" == no ]] || return 1
            jq -n --arg name "$report" --argjson expired "${expired:-false}" \
                '{artifacts: [{name: $name, expired: $expired}]}'
            ;;
        *) return 1 ;;
    esac
}
export -f git gh

[[ "$(bash "$script")" == 42 ]]
for change in GITHUB_EVENT_NAME=workflow_dispatch GITHUB_REF=refs/heads/other \
    'parents=merge base' BEFORE_SHA=other repo=other/repo result=failure result=cancelled \
    report=debug-unit-test-coverage tree=changed expired=true offline=yes; do
    if env "$change" bash "$script"; then
        echo "Unexpected reuse for $change" >&2
        exit 1
    fi
done
echo 'PR verification checks passed'
