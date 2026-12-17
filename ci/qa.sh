#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 2 ]]; then
  echo "Usage: bash ci/qa.sh <dev|test|pre-prod|prod> <release-version>" >&2
  exit 2
fi
environment=$1
version=$2
case "$environment" in dev|test|pre-prod|prod) ;; *) echo "Invalid environment: $environment" >&2; exit 2 ;; esac
[[ -n "$version" ]] || { echo "Release version must not be empty" >&2; exit 2; }

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
context=${KUBE_CONTEXT:-kind-devops-poc}
mkdir -p "$root/reports"
log="$root/reports/.qa-${environment}.$$.port-forward.log"
forward_pid=
cleanup() {
  if [[ -n "$forward_pid" ]]; then
    kill "$forward_pid" 2>/dev/null || true
    wait "$forward_pid" 2>/dev/null || true
  fi
  rm -f "$log"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

# Let kubectl bind a free loopback port atomically, avoiding a free-port lookup race.
kubectl --context "$context" --namespace "$environment" --request-timeout=30s \
  port-forward --address=127.0.0.1 --pod-running-timeout=60s \
  service/demo-api :80 >"$log" 2>&1 &
forward_pid=$!
python3 "$root/ci/qa_test.py" --environment "$environment" --version "$version" \
  --port-forward-log "$log" --port-forward-pid "$forward_pid" \
  --report "$root/reports/qa-${environment}.xml"
