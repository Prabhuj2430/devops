#!/usr/bin/env python3
"""HTTP deployment checks and a dependency-free Jenkins JUnit report."""

import argparse
import json
import os
from pathlib import Path
import re
import time
import unittest
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET


class JUnitResult(unittest.TextTestResult):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, **kwargs)
        self.cases = []
        self.started = {}

    def startTest(self, test):
        self.started[test.id()] = time.monotonic()
        super().startTest(test)

    def record(self, test, outcome=None, detail=None):
        case = ET.Element("testcase", {
            "classname": "demo_api.qa",
            "name": test.id(),
            "time": f"{time.monotonic() - self.started.get(test.id(), time.monotonic()):.3f}",
        })
        if outcome:
            ET.SubElement(case, outcome).text = detail
        self.cases.append(case)

    def addSuccess(self, test):
        super().addSuccess(test)
        self.record(test)

    def addFailure(self, test, err):
        super().addFailure(test, err)
        self.record(test, "failure", self._exc_info_to_string(err, test))

    def addError(self, test, err):
        super().addError(test, err)
        self.record(test, "error", self._exc_info_to_string(err, test))

    def addSkip(self, test, reason):
        super().addSkip(test, reason)
        self.record(test, "skipped", reason)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--environment", required=True, choices=["dev", "test", "pre-prod", "prod"])
    parser.add_argument("--version", required=True)
    parser.add_argument("--port-forward-log", required=True, type=Path)
    parser.add_argument("--port-forward-pid", required=True, type=int)
    parser.add_argument("--report", required=True, type=Path)
    args = parser.parse_args()
    # Never use an inherited HTTP proxy for loopback QA traffic.
    http = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    class DeploymentQA(unittest.TestCase):
        base_url = ""

        @classmethod
        def setUpClass(cls):
            deadline = time.monotonic() + 75
            last_error = "port-forward has not opened a local port"
            while time.monotonic() < deadline:
                try:
                    os.kill(args.port_forward_pid, 0)
                    log = args.port_forward_log.read_text()
                    match = re.search(r"Forwarding from 127\.0\.0\.1:(\d+)", log)
                    if match:
                        cls.base_url = f"http://127.0.0.1:{match.group(1)}"
                        with http.open(cls.base_url + "/actuator/health/readiness", timeout=2) as response:
                            if response.status == 200 and json.load(response)["status"] == "UP":
                                return
                except ProcessLookupError:
                    raise RuntimeError("kubectl port-forward exited:\n" + args.port_forward_log.read_text())
                except (OSError, ValueError, KeyError) as error:
                    last_error = str(error)
                time.sleep(0.5)
            raise RuntimeError(f"Port-forward/readiness timed out: {last_error}\n"
                               + args.port_forward_log.read_text())

        def get_json(self, path):
            with http.open(self.base_url + path, timeout=5) as response:
                self.assertEqual(response.status, 200)
                media_type = response.headers.get_content_type()
                self.assertTrue(
                    media_type == "application/json"
                    or (media_type.startswith("application/") and media_type.endswith("+json")),
                    f"Expected a JSON response, got {media_type}",
                )
                return json.load(response)

        def assert_greeting(self, path):
            greeting = self.get_json(path)
            self.assertEqual(greeting["message"], "Hello from Spring Boot!")
            self.assertEqual(greeting["application"], "demo-api")
            self.assertEqual(greeting["environment"], args.environment)
            self.assertEqual(greeting["version"], args.version)
            self.assertTrue(greeting["hostname"])

        def test_root_greeting(self):
            self.assert_greeting("/")

        def test_api_greeting(self):
            self.assert_greeting("/api/hello")

        def test_build_info(self):
            self.assertEqual(self.get_json("/actuator/info")["build"]["version"], args.version)

        def test_health(self):
            self.assertEqual(self.get_json("/actuator/health")["status"], "UP")

        def test_liveness(self):
            self.assertEqual(self.get_json("/actuator/health/liveness")["status"], "UP")

        def test_readiness(self):
            self.assertEqual(self.get_json("/actuator/health/readiness")["status"], "UP")

        def test_environment_endpoint_hidden(self):
            with self.assertRaises(urllib.error.HTTPError) as error:
                http.open(self.base_url + "/actuator/env", timeout=5)
            self.assertEqual(error.exception.code, 404)
            error.exception.close()

    started = time.monotonic()
    result = unittest.TextTestRunner(verbosity=2, resultclass=JUnitResult).run(
        unittest.defaultTestLoader.loadTestsFromTestCase(DeploymentQA)
    )
    suite = ET.Element("testsuite", {
        "name": f"demo-api-{args.environment}",
        "tests": str(len(result.cases)),
        "failures": str(len(result.failures)),
        "errors": str(len(result.errors)),
        "skipped": str(len(result.skipped)),
        "time": f"{time.monotonic() - started:.3f}",
    })
    suite.extend(result.cases)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(suite).write(args.report, encoding="utf-8", xml_declaration=True)
    return 0 if result.wasSuccessful() else 1


if __name__ == "__main__":
    raise SystemExit(main())
