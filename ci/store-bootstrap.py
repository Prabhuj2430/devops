#!/usr/bin/env python3
"""Create persistent local database/JWT credentials for each store environment."""

import base64
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / ".local" / "ci" / "store-runtime.json"
CONTEXT = "kind-devops-poc"
ENVIRONMENTS = ("dev", "test", "pre-prod", "prod")


def install():
    STATE.parent.mkdir(parents=True, exist_ok=True)
    if STATE.exists():
        credentials = json.loads(STATE.read_text())
    else:
        credentials = {
            environment: {
                "DB_PASSWORD": secrets.token_urlsafe(40),
                "JWT_SECRET": secrets.token_urlsafe(48),
            }
            for environment in ENVIRONMENTS
        }
        STATE.write_text(json.dumps(credentials))
        STATE.chmod(0o600)

    for environment in ENVIRONMENTS:
        data = credentials[environment]
        encoded = {key: base64.b64encode(value.encode()).decode()
                   for key, value in data.items()}
        secret = {
            "apiVersion": "v1",
            "kind": "Secret",
            "metadata": {"name": "store-runtime", "namespace": environment},
            "type": "Opaque",
            "data": encoded,
        }
        subprocess.run(
            ["kubectl", "--context", CONTEXT, "--request-timeout=30s",
             "apply", "-f", "-"],
            input=json.dumps(secret),
            text=True,
            check=True,
        )
        subprocess.run(
            ["kubectl", "--context", CONTEXT, "--namespace", environment,
             "--request-timeout=30s", "apply", "-f",
             str(ROOT / "cluster" / "store-database.yaml")],
            check=True,
        )

    for environment in ENVIRONMENTS:
        subprocess.run(
            ["kubectl", "--context", CONTEXT, "--namespace", environment,
             "rollout", "status", "statefulset/store-db", "--timeout=180s"],
            check=True,
        )
    print("Store databases are ready with separate credentials per environment.")


if __name__ == "__main__":
    if len(sys.argv) != 1:
        sys.exit("Usage: python3 ci/store-bootstrap.py")
    install()
