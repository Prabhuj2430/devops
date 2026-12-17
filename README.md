# Local Kubernetes POC

A Docker-backed Kubernetes playground using **kind**, with **Headlamp** as its
web UI, a Java Spring Boot API, and a local Jenkins CI/CD stack.

## Cluster

| Component | Configuration |
| --- | --- |
| Cluster / kubectl context | `devops-poc` / `kind-devops-poc` |
| Kubernetes | v1.36.4, pinned kind node image |
| Nodes | 1 control-plane + 2 workers, each a Docker container |
| Networking / storage | kindnet + kind's node-local default storage provisioner |
| UI | Headlamp v0.46.0 at http://localhost:8080 |

Docker must be running. The initial environment has 4 CPUs and about 8 GB RAM
allocated to Docker; all three nodes share those resources. Increase that
allocation before adding a substantial observability stack.

## Start

Prerequisites: Docker, `kubectl`, `kind` v0.33.0, and `make`. On macOS, if missing:

```sh
brew install kind kubectl
```

```sh
make up
make token
```

Open http://localhost:8080 and paste the token into Headlamp's token login.
On macOS, `make token | pbcopy` copies it without printing it.
Tokens are requested for one hour; generate a new one when login expires.
The login identity has **cluster-admin** permissions for this local POC.
Headlamp's own pod uses a separate, unprivileged service account.
Do not share tokens or commit them.

The API server and Docker's UI port mapping bind to `127.0.0.1`, not the LAN.
The UI uses HTTP and is intended only for trusted local development, not a
shared or production deployment. No ingress or port-forward process is needed.
Headlamp's NodePort is also reachable within Docker's cluster network.

`make up` selects `kind-devops-poc` as the current kubectl context. Re-running it
keeps an existing cluster and reapplies the UI manifest; it does not change an
existing cluster's topology or Kubernetes version.

## Use

```sh
make status
kubectl --context kind-devops-poc get nodes
kubectl --context kind-devops-poc get pods -A
```

Use the explicit context when deploying apps to avoid targeting another cluster.
There is no LoadBalancer integration or ingress controller yet.
CPU/memory charts require a metrics provider, which is intentionally deferred
to the observability stage.

## Stage 1: Spring Boot application and manual deployment

`apps/demo-api` uses Java 21, Spring Boot 3.5.16, and Maven. It has no database
or external dependencies at runtime. Two replicas run in the `demo` namespace,
with health probes, resource limits, a non-root container, and rolling updates.

Builds run the application tests inside a multi-stage Docker build, so host
Java/Maven installations are optional:

```sh
make app-build
make app-deploy
make app-forward
```

`app-deploy` requires an existing image from `app-build`; it loads that image
into the kind nodes without a registry. `app-forward` stays in the foreground
and binds only to localhost. In another terminal:

```sh
curl http://localhost:8081/api/hello
curl http://localhost:8081/actuator/health
curl http://localhost:8081/actuator/info
make app-status
```

The greeting includes the application version, environment, and pod hostname,
so you can see which release and replica answered. In Headlamp, select the
`demo` namespace and inspect Deployments, Pods, Services, and ConfigMaps.
Port-forwarding connects to one pod, not a load-balanced set of replicas;
restart it if that pod is replaced during a rollout.
If the port-forward is already running, use it rather than starting another.

With Java 21 and Maven installed, `make app-test` runs the same tests locally.
Configuration comes from `demo-api-config`; after changing its values, apply
the ConfigMap and restart the deployment to refresh the pods' environment.

### Manual release practice

Use a **new version for every code change**. The build argument sets both the
Maven application version and Docker tag:

```sh
make app-build APP_VERSION=0.1.1
make app-deploy APP_VERSION=0.1.1
kubectl --context kind-devops-poc -n demo rollout history deployment/demo-api
```

Reusing a tag with `IfNotPresent` can run an old cached image, and applying the
same image tag does not trigger a new rollout. Always pass the same version
to build and deploy. Old images remain on the nodes for rollback:

```sh
kubectl --context kind-devops-poc -n demo rollout undo deployment/demo-api
kubectl --context kind-devops-poc -n demo rollout status deployment/demo-api
```

Rollback requires a previous deployment revision. The first deployment has
nothing to roll back to.

## Stage 2: Jenkins CI/CD and environment promotion

Source: https://github.com/Prabhuj2430/devops, branch `main`.

```text
GitHub main -> Jenkins controller (0 executors)
                        |
                 Docker agent (1 executor)
                        |
  lint -> unit/API tests + coverage -> Sonar quality gate
                        |
               build + push image once
                        |
    dev + QA -> test + QA -> approval -> pre-prod + QA
                                            |
                                        approval
                                            |
                                      prod + QA
```

Jenkins, its one persistent inbound agent, SonarQube, PostgreSQL, and a private
local image registry run as Docker Compose containers, outside Kubernetes.
The controller does not build jobs. The agent has Java 21, Maven, Docker CLI,
Python, and kubectl. Jenkins polls GitHub roughly every two minutes after
the first pipeline run; local edits must be committed and pushed to `main`.
No public webhook or GitHub credential is needed for this public repository.

### Start and sign in

Prerequisites: the existing kind cluster, Docker Compose, Python 3, and a local
Unix Docker socket. Ports 8090, 9000, and 5001 must be free.

```sh
make ci-up
make ci-credentials
make ci-build
```

| UI | URL | Login |
| --- | --- | --- |
| Jenkins | http://localhost:8090/job/demo-api-cicd/ | `admin`, password from `make ci-credentials` |
| SonarQube | http://localhost:9000/dashboard?id=devops-poc-demo-api | `admin`, password from `make ci-credentials` |
| Headlamp | http://localhost:8080 | `make token` |

All published ports bind to localhost. Credentials are randomly generated,
persist under the ignored `.local/ci/` directory, and never belong in Git.
Jenkins stores the Sonar analysis token as a masked secret credential.
Keep `.local/ci/` together with the Docker volumes when restarting this POC.
Bootstrap provisions the controller's admin account, agent and pipeline job
on each controller startup; manage those settings in `ci/jenkins/init.groovy`.

`make ci-up` issues a namespace-scoped Kubernetes access token valid for
**24 hours**. Run it again before building after that period, or after
recreating the kind cluster. The agent is not given your admin kubeconfig.
The admin bootstrap configures kind's containerd registry mirror so node pulls
of `localhost:5001/demo-api` resolve to the registry container. Registry data
persists in a Docker volume.

### Pipeline gates and environments

| Stage | What blocks promotion |
| --- | --- |
| Lint | Maven Checkstyle violations, including test sources |
| Unit/API tests | Failing JUnit tests; JaCoCo line coverage below 80% |
| Sonar | Analysis failure, timeout, or failing quality gate |
| Build/publish | Docker build or registry push failure |
| Every deployment | Rollout failure or timeout |
| Every environment's QA | API identity/version, build info, probes, or exposure assertions fail |
| Pre-prod / prod | Explicit approval from the Jenkins `admin` account |

Sonar's `Local POC` gate requires overall coverage >=80%, no bugs or
vulnerabilities, and duplicated lines <=3%. The generated application launcher
is excluded from coverage in both Sonar and JaCoCo; application logic is not.
Test and coverage reports are available on the Jenkins build.
The automated QA is HTTP/API regression testing, not browser UI or load tests.

| Namespace | Replicas | Promotion |
| --- | --- | --- |
| `dev` | 1 | Automatic after quality gates |
| `test` | 1 | Automatic after dev QA |
| `pre-prod` | 1 | Manual approval, then automated QA |
| `prod` | 2 | Manual approval, then automated QA |

The pipeline creates versions such as `0.1.12-abcd1234`, pushes a unique image
tag, and deploys the **same registry digest** everywhere. It never rebuilds
between environments. A failed gate stops subsequent promotion; it does not
silently revert an environment. The original `demo` namespace remains intact
as the earlier manual playground.

On the Jenkins build page, choose **Proceed** at each approval stage. Until
approved, later environments intentionally have no new release (and are empty
on the first run). Approval waits expire after 60 minutes. A pipeline has a
four-hour overall timeout. Only one pipeline runs at a time.

Inspect an environment in Headlamp or with:

```sh
make ci-status
kubectl --context kind-devops-poc -n dev get pods
kubectl --context kind-devops-poc -n test port-forward --address 127.0.0.1 service/demo-api 8082:80
curl http://localhost:8082/api/hello
```

For a manual rollback after a prior release:

```sh
kubectl --context kind-devops-poc -n prod rollout history deployment/demo-api
kubectl --context kind-devops-poc -n prod rollout undo deployment/demo-api
kubectl --context kind-devops-poc -n prod rollout status deployment/demo-api
```

Old registry images are retained. Rollback needs an existing previous revision;
it cannot undo the initial deployment.

### Operations and local-only limitations

```sh
make ci-logs
make ci-down
make ci-up
```

Stopping CI keeps its volumes and deployed applications. `make down` still
deletes only the Kubernetes cluster; stop CI first if tearing everything down.
No automatic volume/image cleanup is performed.

The Docker VM initially has only 4 CPUs / 8 GB RAM. This stack is deliberately
serial and uses small replica counts; builds and Sonar analysis can be slow.
For comfortable expansion, allocate at least 6 CPUs / 12 GB RAM to Docker.
Sonar's Elasticsearch requires host `vm.max_map_count >= 524288`; the current
Colima VM satisfies this. If Sonar fails to start, inspect `make ci-logs`.

**Trusted local POC only:** the agent runs as root with the Docker socket,
which effectively grants control over the Docker host. Its namespace-limited
Kubernetes RBAC is not a security boundary against a malicious build with that
socket. Only run trusted code from your repository. The registry uses HTTP
without authentication on localhost/the Docker networks. Namespaces separate
resources, not networks: no NetworkPolicy isolation is configured.
Approval gates demonstrate workflow, not independent enterprise authorization;
the same local admin owns all environments.

Next stages can add dedicated credentials per environment, stronger isolation,
image vulnerability scanning/signing, and application observability.

## Lifecycle

The cluster and UI run in Docker, independently of this terminal. Keep the
Docker runtime running. If using Colima, start it with `colima start` before
using the cluster.

```sh
make down
make up
```

**`make down` deletes the cluster and all data stored inside its nodes,
including local persistent volumes.** It does not remove downloaded images.
Treat this as a disposable learning environment, not durable storage.
After editing `cluster/kind.yaml`, delete and recreate the cluster to apply the
new topology or port mappings.

If port 8080 is occupied, choose a free `hostPort` in `cluster/kind.yaml` before
creation and use that port in the browser.
