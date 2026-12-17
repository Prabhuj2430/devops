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

## Storefront: three-tier ecommerce POC

The GitHub/Jenkins release deploys `apps/store-services` and `apps/store-web`.
`apps/demo-api` and its `demo` namespace are retained as the earlier manual
learning example; the ecommerce pipeline no longer builds or promotes it.

| Tier | Workload | Responsibility |
| --- | --- | --- |
| Web | React + TypeScript storefront served by Nginx | Product browsing, account forms, cart, order history and checkout UI |
| API | `identity`, `catalog`, `cart`, `checkout` Spring Boot services | Authentication, product catalog, cart ownership, orders and simulated payments |
| Data | PostgreSQL StatefulSet in each environment | Persistent local data; service-owned `identity`, `catalog`, `cart`, and `orders` schemas |

Cart and checkout share the `security` module for JWT validation while defining
their own protected routes.

Nginx serves the frontend and reverse-proxies same-origin `/api/*` requests
to the relevant Kubernetes service. Login and protected operations use
short-lived signed bearer tokens; passwords are stored as BCrypt hashes.
Database passwords and signing keys are random, unique per environment and
kept in ignored `.local/ci/` state / Kubernetes Secrets, never in Git.

Checkout accepts demo approval/decline only. **It does not collect card
details or contact a payment provider.** This is a local learning example,
not a real shop or production-ready authentication/payment system.

Start the app by running the CI pipeline; it provisions the PostgreSQL
StatefulSets and deploys a single digest-pinned release to `dev` and `test`.
After approving the pre-prod and prod gates, all environments have an
independent database, application services, and frontend. PostgreSQL uses
the kind default local-path StorageClass (1 GiB per environment).

```sh
kubectl --context kind-devops-poc -n dev port-forward --address 127.0.0.1 service/store-web 8081:80
```

Open http://localhost:8081. In Headlamp, select an environment namespace
(`dev`, `test`, `pre-prod`, or `prod`) to inspect its web, microservice, and
database workloads. Logs are available with:

```sh
kubectl --context kind-devops-poc -n dev logs -l app=checkout --all-containers=true
kubectl --context kind-devops-poc -n dev get pods,pvc,services
```

Database schemas are isolated by service and database by environment, but the
local services share one PostgreSQL server/role per environment to keep this
POC small. This is not a hardened per-service database boundary.

## Jenkins CI/CD and environment promotion

Source: https://github.com/Prabhuj2430/devops, branch `main`.

```text
GitHub main -> Jenkins controller (0 executors)
                        |
                 Docker agent (1 executor)
                        |
  lint -> Java + web tests / coverage -> Sonar quality gate
                        |
          build + push 5 images once by release
                        |
    dev + checkout QA -> test + QA -> approval -> pre-prod + QA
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
| Jenkins | http://localhost:8090/job/store-cicd/ | `admin`, password from `make ci-credentials` |
| SonarQube | http://localhost:9000/dashboard?id=devops-poc-store | `admin`, password from `make ci-credentials` |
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
of `localhost:5001/store-*` resolve to the registry container. Registry data
persists in a Docker volume.

### Pipeline gates and environments

| Stage | What blocks promotion |
| --- | --- |
| Lint | Maven Checkstyle or ESLint violations |
| Unit/API tests | Failing Java or frontend tests; JaCoCo line coverage below 80% |
| Sonar | Analysis failure, timeout, or failing quality gate |
| Build/publish | Docker build or registry push failure |
| Every deployment | Rollout failure or timeout |
| Every environment's QA | API identity/version, build info, probes, or exposure assertions fail |
| Pre-prod / prod | Explicit approval from the Jenkins `admin` account |

Sonar's `Local POC` gate requires overall and new-code coverage >=80%, no bugs
or vulnerabilities, no new violations, A-rated new code reliability/security/
maintainability, reviewed new security hotspots, and duplicated lines <=3%.
Test and coverage reports are available on the Jenkins build.
The automated QA is HTTP/API regression testing, not browser UI or load tests.

| Namespace | Replicas | Promotion |
| --- | --- | --- |
| `dev` | 1 | Automatic after quality gates |
| `test` | 1 | Automatic after dev QA |
| `pre-prod` | 1 | Manual approval, then automated QA |
| `prod` | 1 | Manual approval, then automated QA |

The pipeline creates versions such as `0.2.12-abcd1234`, pushes unique image
tags for the frontend and four services, then deploys the **same five image
digests** everywhere. It never rebuilds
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
kubectl --context kind-devops-poc -n test port-forward --address 127.0.0.1 service/store-web 8082:80
curl http://localhost:8082/api/products
```

For a manual rollback after a prior release:

```sh
kubectl --context kind-devops-poc -n prod rollout history deployment/store-web
kubectl --context kind-devops-poc -n prod rollout undo deployment/store-web
kubectl --context kind-devops-poc -n prod rollout status deployment/store-web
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
