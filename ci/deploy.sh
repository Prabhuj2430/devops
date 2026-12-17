#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 3 ]]; then
  echo "Usage: bash ci/deploy.sh <dev|test|pre-prod|prod> <immutable-image> <release-version>" >&2
  exit 2
fi

environment=$1
image=$2
version=$3
case "$environment" in dev|test|pre-prod|prod) ;; *) echo "Invalid environment: $environment" >&2; exit 2 ;; esac
[[ -n "$version" ]] || { echo "Release version must not be empty" >&2; exit 2; }

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
context=${KUBE_CONTEXT:-kind-devops-poc}
kube=(kubectl --context "$context" --namespace "$environment" --request-timeout=30s)

# Client-side conversion preserves the application's probes, limits and security settings.
manifest=$(
  kubectl --context "$context" --request-timeout=30s create --dry-run=client --validate=false \
    -f "$root/apps/demo-api/k8s/deployment.yaml" \
    -f "$root/apps/demo-api/k8s/configmap.yaml" \
    -f "$root/apps/demo-api/k8s/service.yaml" -o json |
    python3 -c '
import json, re, sys
environment, image, version = sys.argv[1:]
if "@sha256:" in image:
    valid = re.fullmatch(r"[^\s@]+@sha256:[0-9a-f]{64}", image)
else:
    tail = image.rsplit("/", 1)[-1]
    tag = tail.rsplit(":", 1)[-1] if ":" in tail else ""
    valid = (re.fullmatch(r"[^\s@]+:[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}", image)
             and tag.lower() not in ("latest", "stable", "dev", "test", "pre-prod", "prod"))
if not valid:
    sys.exit("Image must have a unique immutable build tag (not a moving alias) or sha256 digest")
decoder = json.JSONDecoder()
source = sys.stdin.read().strip()
items = []
while source:
    document, end = decoder.raw_decode(source)
    items.extend(document["items"] if document.get("kind") == "List" else [document])
    source = source[end:].lstrip()
manifest = {"apiVersion": "v1", "kind": "List", "items": items}
for item in manifest["items"]:
    item["metadata"]["namespace"] = environment
    if item["kind"] == "ConfigMap":
        item["data"]["APP_ENV"] = environment
    elif item["kind"] == "Deployment":
        item["spec"]["replicas"] = 2 if environment == "prod" else 1
        template = item["spec"]["template"]
        template["metadata"].setdefault("annotations", {})["devops-poc/release-version"] = version
        container = next(c for c in template["spec"]["containers"] if c["name"] == "demo-api")
        container["image"] = image
        container["env"] = [e for e in container.get("env", []) if e["name"] != "APP_ENV"]
        container["env"].append({"name": "APP_ENV", "value": environment})
print(json.dumps(manifest))
' "$environment" "$image" "$version"
)

# Namespaces and their RBAC must already exist; the pipeline never creates them.
printf '%s\n' "$manifest" | "${kube[@]}" apply -f -
if ! "${kube[@]}" rollout status deployment/demo-api --timeout=360s; then
  echo "Rollout failed: environment=$environment image=$image version=$version context=$context" >&2
  "${kube[@]}" get deployment,replicaset,pods -l app=demo-api -o wide >&2 || true
  exit 1
fi
