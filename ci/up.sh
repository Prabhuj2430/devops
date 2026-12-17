#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
context=kind-devops-poc
endpoint=$(docker context inspect --format '{{.Endpoints.docker.Host}}')
case "$endpoint" in
  unix://*) export DOCKER_SOCKET="${DOCKER_DAEMON_SOCKET:-/var/run/docker.sock}" ;;
  *) printf 'A local Unix Docker socket is required, got %s\n' "$endpoint" >&2; exit 1 ;;
esac
python3 ci/bootstrap.py secrets
compose=(docker compose --env-file .local/ci/runtime.env -f ci/compose.yaml)
kubectl --context "$context" apply -f cluster/environments.yaml -f cluster/jenkins-rbac.yaml
python3 ci/store-bootstrap.py
ca=$(kubectl config view --raw --minify --context "$context" -o jsonpath='{.clusters[0].cluster.certificate-authority-data}')
token=$(kubectl --context "$context" -n jenkins create token jenkins-deployer --duration=24h)
kubectl config --kubeconfig=.local/ci/kube/config set-cluster devops-poc \
  --server=https://devops-poc-control-plane:6443 >/dev/null
kubectl config --kubeconfig=.local/ci/kube/config unset clusters.devops-poc.certificate-authority >/dev/null
kubectl config --kubeconfig=.local/ci/kube/config set clusters.devops-poc.certificate-authority-data "$ca" >/dev/null
kubectl config --kubeconfig=.local/ci/kube/config set-credentials jenkins-deployer --token="$token" >/dev/null
kubectl config --kubeconfig=.local/ci/kube/config set-context "$context" --cluster=devops-poc --user=jenkins-deployer >/dev/null
kubectl config --kubeconfig=.local/ci/kube/config use-context "$context" >/dev/null
chmod 600 .local/ci/kube/config
unset token
for node in $(kind get nodes --name devops-poc); do
  docker exec "$node" mkdir -p /etc/containerd/certs.d/localhost:5001
  docker cp ci/registry-hosts.toml "$node:/etc/containerd/certs.d/localhost:5001/hosts.toml" >/dev/null
done
"${compose[@]}" up -d sonar-db sonar registry
sonar_token_before=$(shasum -a 256 .local/ci/sonar-token | cut -d ' ' -f 1)
python3 ci/bootstrap.py sonar
sonar_token_after=$(shasum -a 256 .local/ci/sonar-token | cut -d ' ' -f 1)
if [[ "$sonar_token_before" != "$sonar_token_after" ]] && [[ -n "$("${compose[@]}" ps -q jenkins)" ]]; then
  "${compose[@]}" up -d --force-recreate jenkins
fi
"${compose[@]}" up -d --build jenkins agent
"${compose[@]}" cp ci/jenkins/init.groovy jenkins:/var/jenkins_home/init.groovy.d/poc.groovy
"${compose[@]}" exec -u root -T jenkins chown jenkins:jenkins /var/jenkins_home/init.groovy.d/poc.groovy
"${compose[@]}" restart jenkins
python3 ci/bootstrap.py jenkins
printf '%s\n' 'CI stack ready. Run make ci-credentials for local logins, then make ci-build.'
