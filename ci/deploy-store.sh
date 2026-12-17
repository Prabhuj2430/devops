#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 3 ]]; then
  echo "Usage: bash ci/deploy-store.sh <dev|test|pre-prod|prod> <release-version> <images-json>" >&2
  exit 2
fi

environment=$1
version=$2
images=$3
case "$environment" in dev|test|pre-prod|prod) ;; *) echo "Invalid environment: $environment" >&2; exit 2 ;; esac
[[ -s "$images" ]] || { echo "Image manifest is missing: $images" >&2; exit 2; }

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
context=${KUBE_CONTEXT:-kind-devops-poc}
manifest=$(
  kubectl --context "$context" --request-timeout=30s \
    create --dry-run=client --validate=false --namespace "$environment" \
    -f "$root/cluster/store-workloads.yaml" -o json |
    python3 -c '
import json, pathlib, re, sys
environment, version = sys.argv[1:3]
images = json.loads(pathlib.Path(sys.argv[3]).read_text())
components = ("identity", "catalog", "cart", "checkout", "web")
required = {"store-" + component for component in components}
if set(images) != required:
    sys.exit("Image manifest must contain exactly: " + ", ".join(sorted(required)))
for name, image in images.items():
    if not re.fullmatch(r"localhost:5001/" + re.escape(name) + r"@sha256:[0-9a-f]{64}", image):
        sys.exit(f"Image for {name} must be pinned to its local registry SHA-256 digest")
decoder = json.JSONDecoder()
source = sys.stdin.read().strip()
items = []
while source:
    document, end = decoder.raw_decode(source)
    items.extend(document.get("items", []) if document.get("kind") == "List" else [document])
    source = source[end:].lstrip()
for item in items:
    item["metadata"]["namespace"] = environment
    if item["kind"] == "ConfigMap" and item["metadata"]["name"] == "store-config":
        item["data"]["APP_ENV"] = environment
        item["data"]["APP_VERSION"] = version
    if item["kind"] == "Deployment":
        name = item["metadata"]["name"]
        image_name = "store-web" if name == "store-web" else "store-" + name
        container = item["spec"]["template"]["spec"]["containers"][0]
        container["image"] = images[image_name]
        template = item["spec"]["template"]
        template.setdefault("metadata", {}).setdefault("annotations", {})[
            "devops-poc/release-version"] = version
print(json.dumps({"apiVersion":"v1", "kind":"List", "items":items}))
' "$environment" "$version" "$images"
)

printf '%s\n' "$manifest" |
  kubectl --context "$context" --namespace "$environment" \
    --request-timeout=30s apply -f -

for deployment in identity catalog cart checkout store-web; do
  if ! kubectl --context "$context" --namespace "$environment" \
      --request-timeout=30s rollout status "deployment/$deployment" --timeout=360s; then
    echo "Store rollout failed: environment=$environment deployment=$deployment version=$version" >&2
    kubectl --context "$context" --namespace "$environment" \
      get deployments,pods -o wide >&2 || true
    exit 1
  fi
done
