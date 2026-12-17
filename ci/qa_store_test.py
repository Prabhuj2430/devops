#!/usr/bin/env python3
"""Functional HTTP checks for the local storefront and mock checkout."""

import argparse
import json
import os
from pathlib import Path
import re
import socket
import time
import unittest
import urllib.error
import urllib.request
import uuid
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
            "classname": "storefront.qa",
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--environment", required=True, choices=["dev", "test", "pre-prod", "prod"])
    parser.add_argument("--version", required=True)
    parser.add_argument("--port-forward-log", required=True, type=Path)
    parser.add_argument("--port-forward-pid", required=True, type=int)
    parser.add_argument("--report", required=True, type=Path)
    args = parser.parse_args()
    http = urllib.request.build_opener(urllib.request.ProxyHandler({}))

    class StorefrontQA(unittest.TestCase):
        base_url = ""
        token = ""
        product = {}
        email = ""

        def open_response(self, request, timeout=5):
            last_error = None
            for attempt in range(5):
                try:
                    return http.open(request, timeout=timeout)
                except urllib.error.HTTPError as error:
                    if error.code not in (502, 503, 504) or attempt == 4:
                        raise
                    error.close()
                    last_error = error
                except (urllib.error.URLError, socket.timeout) as error:
                    if attempt == 4:
                        raise
                    last_error = error
                time.sleep(0.5)
            raise RuntimeError(f"Storefront request failed after transient errors: {last_error}")

        @classmethod
        def setUpClass(cls):
            deadline = time.monotonic() + 90
            last_error = "port-forward has not opened a local port"
            while time.monotonic() < deadline:
                try:
                    os.kill(args.port_forward_pid, 0)
                    log = args.port_forward_log.read_text()
                    match = re.search(r"Forwarding from 127\.0\.0\.1:(\d+)", log)
                    if match:
                        cls.base_url = f"http://127.0.0.1:{match.group(1)}"
                        with http.open(cls.base_url + "/health", timeout=3) as response:
                            if response.status == 200:
                                break
                except ProcessLookupError:
                    raise RuntimeError("kubectl port-forward exited:\n" + args.port_forward_log.read_text())
                except (OSError, ValueError) as error:
                    last_error = str(error)
                time.sleep(0.5)
            else:
                raise RuntimeError(f"Storefront did not become ready: {last_error}\n"
                                   + args.port_forward_log.read_text())

            with http.open(cls.base_url + "/", timeout=5) as response:
                cls.homepage = response.read().decode("utf-8")
            with http.open(cls.base_url + "/api/products", timeout=10) as response:
                products = json.load(response)
            if isinstance(products, dict):
                products = products.get("products", products.get("content", []))
            if not products:
                raise RuntimeError("Product catalog is empty")
            cls.product = products[0]
            cls.email = f"qa-{uuid.uuid4().hex}@example.test"
            request = urllib.request.Request(
                cls.base_url + "/api/auth/register",
                data=json.dumps({"email": cls.email, "password": "Poc-qa-Password-123!"}).encode(),
                headers={"Content-Type": "application/json"},
                method="POST",
            )
            with http.open(request, timeout=10) as response:
                account = json.load(response)
            cls.token = account["token"]
            if not cls.token or account.get("email") != cls.email:
                raise RuntimeError("Registration returned an unexpected account response")

        def request_json(self, path, method="GET", body=None, authenticated=True):
            headers = {"Accept": "application/json"}
            data = None
            if body is not None:
                data = json.dumps(body).encode()
                headers["Content-Type"] = "application/json"
            if authenticated:
                headers["Authorization"] = f"Bearer {self.token}"
            request = urllib.request.Request(
                self.base_url + path, data=data, headers=headers, method=method)
            with self.open_response(request, timeout=10) as response:
                payload = response.read()
                return response.status, json.loads(payload) if payload else {}

        def test_frontend_serves_storefront(self):
            self.assertIn("<html", self.homepage.lower())
            self.assertTrue("Northstar" in self.homepage or "Market" in self.homepage)

        def test_catalog_lists_products(self):
            self.assertTrue(self.product.get("id"))
            self.assertTrue(self.product.get("name"))
            self.assertGreater(float(self.product.get("price", 0)), 0)

        def test_login_register(self):
            status, account = self.request_json(
                "/api/auth/login", method="POST",
                body={"email": self.email, "password": "Poc-qa-Password-123!"},
                authenticated=False)
            self.assertEqual(status, 200)
            self.assertEqual(account.get("email"), self.email)
            self.assertTrue(account.get("token"))

        def test_cart_requires_authentication(self):
            request = urllib.request.Request(self.base_url + "/api/cart")
            with self.assertRaises(urllib.error.HTTPError) as error:
                self.open_response(request, timeout=5)
            self.assertIn(error.exception.code, (401, 403))
            error.exception.close()

        def test_checkout_and_orders_without_card_data(self):
            product_id = self.product["id"]
            status, _ = self.request_json("/api/cart/items", method="POST",
                                          body={"productId": product_id, "quantity": 1})
            self.assertEqual(status, 204)
            _, cart = self.request_json("/api/cart")
            self.assertEqual(len(cart["items"]), 1)
            self.assertGreater(float(cart["total"]), 0)
            status, order = self.request_json("/api/checkout", method="POST",
                                               body={"paymentMethod": "DEMO_APPROVED"})
            self.assertEqual(status, 201)
            self.assertEqual(order.get("status"), "PAID")
            self.assertGreater(float(order.get("total", 0)), 0)
            self.assertTrue(order.get("orderId"))
            _, remaining = self.request_json("/api/cart")
            self.assertEqual(remaining.get("items", []), [])
            _, orders = self.request_json("/api/orders")
            if isinstance(orders, dict):
                orders = orders.get("orders", [])
            self.assertTrue(any(str(item.get("orderId")) == str(order["orderId"])
                                for item in orders))

    started = time.monotonic()
    suite = unittest.defaultTestLoader.loadTestsFromTestCase(StorefrontQA)
    result = unittest.TextTestRunner(verbosity=2, resultclass=JUnitResult).run(suite)
    report = ET.Element("testsuite", {
        "name": f"storefront-{args.environment}",
        "tests": str(len(result.cases)),
        "failures": str(len(result.failures)),
        "errors": str(len(result.errors)),
        "skipped": str(len(result.skipped)),
        "time": f"{time.monotonic() - started:.3f}",
    })
    report.extend(result.cases)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(report).write(args.report, encoding="utf-8", xml_declaration=True)
    return 0 if result.wasSuccessful() else 1


if __name__ == "__main__":
    raise SystemExit(main())
