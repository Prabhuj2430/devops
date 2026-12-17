#!/usr/bin/env python3
"""Provision local CI credentials and SonarQube without logging secrets."""

import base64
import json
import os
from pathlib import Path
import secrets
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / ".local" / "ci"


def save(path, content):
    path.write_text(content)
    path.chmod(0o600)


def request(base, path, user, password, data=None):
    auth = base64.b64encode(f"{user}:{password}".encode()).decode()
    body = urllib.parse.urlencode(data).encode() if data is not None else None
    req = urllib.request.Request(base + path, data=body,
                                 headers={"Authorization": f"Basic {auth}"})
    with urllib.request.urlopen(req, timeout=30) as response:
        content = response.read()
        return json.loads(content) if content else {}


def initialize():
    STATE.mkdir(parents=True, exist_ok=True)
    STATE.chmod(0o700)
    (STATE / "kube").mkdir(exist_ok=True)
    path = STATE / "credentials.json"
    if path.exists():
        credentials = json.loads(path.read_text())
    else:
        credentials = {key: "Poc1!" + secrets.token_urlsafe(32) for key in
                       ("jenkins", "sonar", "database")}
        save(path, json.dumps(credentials))
    save(STATE / "runtime.env",
         f"DOCKER_SOCKET={os.environ['DOCKER_SOCKET']}\n"
         f"JENKINS_ADMIN_PASSWORD={credentials['jenkins']}\n"
         f"SONAR_DB_PASSWORD={credentials['database']}\n")
    (STATE / "sonar-token").touch(mode=0o600, exist_ok=True)
    (STATE / "sonar-token").chmod(0o644)


def sonar():
    credentials = json.loads((STATE / "credentials.json").read_text())
    url = "http://127.0.0.1:9000"
    for attempt in range(180):
        try:
            status = request(url, "/api/system/status", "admin", credentials["sonar"])
            if status["status"] == "UP":
                break
        except (urllib.error.URLError, TimeoutError):
            if attempt == 179:
                raise
        time.sleep(2)
    else:
        raise RuntimeError("SonarQube did not become ready in six minutes")
    valid = request(url, "/api/authentication/validate", "admin", credentials["sonar"])
    if not valid["valid"]:
        default = request(url, "/api/authentication/validate", "admin", "admin")
        if not default["valid"]:
            raise RuntimeError("SonarQube credentials do not match persisted state")
        request(url, "/api/users/change_password", "admin", "admin", {
            "login": "admin", "previousPassword": "admin",
            "password": credentials["sonar"]})
    def api(path, data=None):
        return request(url, path, "admin", credentials["sonar"], data)

    project = "devops-poc-store"
    if not api(f"/api/projects/search?projects={project}")["components"]:
        api("/api/projects/create", {"project": project, "name": "Demo API",
                                     "visibility": "private"})
    gate_name = "Local POC"
    gates = api("/api/qualitygates/list")["qualitygates"]
    if not any(gate["name"] == gate_name for gate in gates):
        api("/api/qualitygates/create", {"name": gate_name})
    conditions = api("/api/qualitygates/show?" +
                     urllib.parse.urlencode({"name": gate_name}))["conditions"]
    for metric, operator, threshold in (
            ("coverage", "LT", "80"),
            ("new_coverage", "LT", "80"),
            ("bugs", "GT", "0"),
            ("vulnerabilities", "GT", "0"),
            ("duplicated_lines_density", "GT", "3"),
            ("new_duplicated_lines_density", "GT", "3"),
            ("new_security_hotspots_reviewed", "LT", "100"),
            ("new_violations", "GT", "0"),
            ("new_reliability_rating", "GT", "1"),
            ("new_security_rating", "GT", "1"),
            ("new_maintainability_rating", "GT", "1")):
        condition = next((item for item in conditions if item["metric"] == metric), None)
        if condition is None:
            api("/api/qualitygates/create_condition", {
                "gateName": gate_name, "metric": metric,
                "op": operator, "error": threshold})
        elif condition["op"] != operator or condition.get("error") != threshold:
            api("/api/qualitygates/update_condition", {
                "id": condition["id"], "op": operator, "error": threshold})
    api("/api/qualitygates/select", {"projectKey": project, "gateName": gate_name})
    token_file = STATE / "sonar-token"
    existing = token_file.read_text().strip()
    scope_file = STATE / "sonar-token-project"
    scope_matches = scope_file.is_file() and scope_file.read_text().strip() == project
    if (not existing or not scope_matches
            or not request(url, "/api/authentication/validate", existing, "")["valid"]):
        token = api("/api/user_tokens/generate", {
            "name": f"jenkins-{int(time.time())}", "type": "PROJECT_ANALYSIS_TOKEN",
            "projectKey": project})["token"]
        save(token_file, token)
        token_file.chmod(0o644)
        save(scope_file, project)
    print("SonarQube project, analysis token and blocking quality gate are ready.")


def jenkins():
    credentials = json.loads((STATE / "credentials.json").read_text())
    for attempt in range(120):
        try:
            result = request("http://127.0.0.1:8090",
                             "/computer/docker-agent/api/json", "admin",
                             credentials["jenkins"])
            if not result["offline"]:
                print("Jenkins controller and single Docker agent are ready.")
                return
        except urllib.error.HTTPError as error:
            if error.code not in (401, 403, 404, 503):
                raise
        except (urllib.error.URLError, TimeoutError, ConnectionError):
            if attempt == 119:
                raise
        time.sleep(2)
    raise RuntimeError("Jenkins agent did not connect in four minutes; inspect ci-logs")


def trigger():
    credentials = json.loads((STATE / "credentials.json").read_text())
    base = "http://127.0.0.1:8090"
    auth = base64.b64encode(f"admin:{credentials['jenkins']}".encode()).decode()
    # A session cookie must accompany the crumb when using password authentication.
    import http.cookiejar
    opener = urllib.request.build_opener(
        urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    headers = {"Authorization": f"Basic {auth}"}
    req = urllib.request.Request(base + "/crumbIssuer/api/json", headers=headers)
    with opener.open(req, timeout=30) as response:
        crumb = json.load(response)
    headers[crumb["crumbRequestField"]] = crumb["crumb"]
    req = urllib.request.Request(base + "/job/store-cicd/build",
                                 data=b"", headers=headers)
    with opener.open(req, timeout=30) as response:
        print(f"Build queued: {response.headers['Location']}")


def show_credentials():
    credentials = json.loads((STATE / "credentials.json").read_text())
    print(f"Jenkins: http://localhost:8090  user: admin  password: {credentials['jenkins']}")
    print(f"SonarQube: http://localhost:9000  user: admin  password: {credentials['sonar']}")


if __name__ == "__main__":
    actions = {"secrets": initialize, "sonar": sonar, "jenkins": jenkins,
               "build": trigger, "credentials": show_credentials}
    if len(sys.argv) != 2 or sys.argv[1] not in actions:
        sys.exit("Usage: python3 ci/bootstrap.py secrets|sonar|jenkins|build|credentials")
    actions[sys.argv[1]]()
