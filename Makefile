SHELL := /bin/bash
.SHELLFLAGS := -eu -o pipefail -c
.DEFAULT_GOAL := help

CLUSTER := devops-poc
CONTEXT := kind-$(CLUSTER)
KUBECTL := kubectl --context $(CONTEXT)
APP_VERSION ?= 0.1.0
APP_IMAGE := devops-poc/demo-api:$(APP_VERSION)
APP_DIR := apps/demo-api
CI_COMPOSE := docker compose --env-file .local/ci/runtime.env -f ci/compose.yaml

.PHONY: help up cluster ui token status down app-test app-build app-deploy app-forward app-status app-logs ci-up ci-down ci-status ci-logs ci-credentials ci-build store-forward

help:
	@printf '%s\n' \
	  'make up      Create the cluster and install Headlamp' \
	  'make token   Print a short-lived Headlamp admin login token' \
	  'make status  Show nodes and pods' \
	  'make down    Delete the cluster and ALL data stored inside it' \
	  'make app-test     Run Spring Boot tests locally (Java 21 + Maven)' \
	  'make app-build    Build and test the application Docker image' \
	  'make app-deploy   Load the built image into kind and deploy it' \
	  'make app-forward  Serve the app at http://localhost:8081 (foreground)' \
	  'make app-status   Show application deployment, pods and service' \
	  'make app-logs     Follow application logs' \
	  'make ci-up        Start Jenkins, one agent, SonarQube and registry; refresh 24h deploy access' \
	  'make ci-build     Queue the Jenkins pipeline from GitHub main' \
	  'make ci-credentials  Show local Jenkins and SonarQube logins' \
	  'make ci-status    Show CI containers and environment deployments' \
	  'make ci-logs      Follow CI container logs' \
	  'make ci-down      Stop CI containers, keeping their data' \
	  'make store-forward  Serve the ecommerce app at http://localhost:8081 (foreground)'

up: cluster
	@$(MAKE) --no-print-directory ui

cluster:
	@command -v docker >/dev/null
	@command -v kind >/dev/null
	@command -v kubectl >/dev/null
	@docker info >/dev/null
	@clusters="$$(kind get clusters)"; \
	if printf '%s\n' "$$clusters" | grep -Fxq '$(CLUSTER)'; then \
	  printf '%s\n' 'Cluster already exists; keeping its current configuration.'; \
	  kind export kubeconfig --name $(CLUSTER); \
	else \
	  KIND_EXPERIMENTAL_PROVIDER=docker kind create cluster --config cluster/kind.yaml --wait 180s; \
	fi
	@$(KUBECTL) wait --for=condition=Ready nodes --all --timeout=180s

ui:
	@$(KUBECTL) apply -f cluster/headlamp.yaml
	@$(KUBECTL) -n headlamp rollout status deployment/headlamp --timeout=300s
	@printf '%s\n' 'Headlamp: http://localhost:8080' 'Run make token to generate a login token.'

token:
	@$(KUBECTL) -n headlamp create token headlamp-admin --duration=1h

status:
	@$(KUBECTL) get nodes -o wide
	@$(KUBECTL) get pods -A

down:
	kind delete cluster --name $(CLUSTER)

app-test:
	mvn -B -q -f $(APP_DIR)/pom.xml -Drevision=$(APP_VERSION) clean verify

app-build:
	docker build --build-arg APP_VERSION=$(APP_VERSION) -t $(APP_IMAGE) $(APP_DIR)

app-deploy:
	kind load docker-image $(APP_IMAGE) --name $(CLUSTER)
	$(KUBECTL) apply -f $(APP_DIR)/k8s/namespace.yaml
	$(KUBECTL) apply -f $(APP_DIR)/k8s/configmap.yaml -f $(APP_DIR)/k8s/service.yaml
	$(KUBECTL) patch --local -f $(APP_DIR)/k8s/deployment.yaml --type=strategic -p '{"spec":{"template":{"spec":{"containers":[{"name":"demo-api","image":"$(APP_IMAGE)"}]}}}}' -o yaml | $(KUBECTL) apply -f -
	$(KUBECTL) -n demo rollout status deployment/demo-api --timeout=300s

app-forward:
	$(KUBECTL) -n demo port-forward --address 127.0.0.1 service/demo-api 8081:80

app-status:
	$(KUBECTL) -n demo get deployments,pods,services -o wide

app-logs:
	$(KUBECTL) -n demo logs -f -l app=demo-api --all-containers=true --prefix --max-log-requests=5

ci-up:
	bash ci/up.sh

ci-build:
	python3 ci/bootstrap.py build

ci-credentials:
	@python3 ci/bootstrap.py credentials

ci-status:
	$(CI_COMPOSE) ps
	@for env in dev test pre-prod prod; do $(KUBECTL) -n $$env get deployments,statefulsets,pods,pvc,services; done

ci-logs:
	$(CI_COMPOSE) logs --tail=80 -f

ci-down:
	$(CI_COMPOSE) down

store-forward:
	$(KUBECTL) -n dev port-forward --address 127.0.0.1 service/store-web 8081:80
