"""Run the workflow against a local disposable database with an existing smoke technician."""

import argparse
import http.cookiejar
import json
import os
import sys
from urllib.error import HTTPError
from urllib.parse import urlencode, urlparse
from urllib.request import HTTPCookieProcessor, Request, build_opener


class Session:
    def __init__(self, base):
        self.base = base
        self.client = build_opener(HTTPCookieProcessor(http.cookiejar.CookieJar()))
        self.csrf = {}

    def call(self, route, expected, data=None, method="GET", form=False):
        headers = self.csrf.copy() if method == "POST" else {}
        body = None
        if data is not None:
            headers["Content-Type"] = "application/x-www-form-urlencoded" if form else "application/json"
            body = (urlencode(data) if form else json.dumps(data)).encode()
        request = Request(self.base + route, data=body, headers=headers, method=method)
        try:
            response = self.client.open(request, timeout=15)
        except HTTPError as error:
            response = error
        with response:
            if response.code != expected:
                raise RuntimeError(f"{method} {route.split('?')[0]} expected {expected}, got {response.code}")
            raw = response.read()
            return json.loads(raw) if raw else None

    def token(self):
        result = self.call("/api/v1/auth/csrf", 200)
        self.csrf = {result["headerName"]: result["token"]}

    def login(self, email, password):
        self.token()
        self.call("/api/v1/auth/login", 204, {"email": email, "password": password}, "POST", form=True)
        self.token()


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def verify_saved(owner, ticket_id):
    route = "/api/v1/tickets/" + ticket_id
    require(owner.call(route, 200)["status"] == "CLOSED", "Closed state missing.")
    comments = owner.call(route + "/comments", 200)["items"]
    history = owner.call(route + "/history", 200)["items"]
    require(len(comments) == 1, "Expected one saved comment.")
    require([event["kind"] for event in history] ==
            ["CREATED", "ASSIGNED", "COMMENT_ADDED", "STATUS_CHANGED", "STATUS_CHANGED"], "History mismatch.")
    require(history[2]["commentId"] == comments[0]["id"], "History does not point to the saved comment.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default="http://127.0.0.1:8080")
    parser.add_argument("--ticket-id")
    args = parser.parse_args()
    require(urlparse(args.base).hostname in ("127.0.0.1", "localhost"), "Use a local disposable application.")
    password = os.environ["SERVICEDESK_SMOKE_PASSWORD"]
    requester_email = "smoke-requester@example.invalid"
    owner = Session(args.base.rstrip("/"))
    require(owner.call("/actuator/health", 200) == {"status": "UP"}, "Unexpected health output.")

    if args.ticket_id:
        owner.login(requester_email, password)
        verify_saved(owner, args.ticket_id)
        print("Persisted CLOSED state, comment and five events verified after restart.", file=sys.stderr)
        return

    owner.token()
    registration = {"displayName": "Smoke Requester", "email": requester_email, "password": password}
    owner.call("/api/v1/auth/register", 201, registration, "POST")
    requires_login = owner.call("/api/v1/auth/me", 401)
    require(requires_login["code"] == "AUTHENTICATION_REQUIRED", "Registration created an authenticated session.")
    owner.login(requester_email, password)

    categories = owner.call("/api/v1/categories", 200)
    category = next(item["id"] for item in categories if item["slug"] == "acesso")
    ticket = owner.call("/api/v1/tickets", 201, {
        "title": "Smoke access issue", "description": "Synthetic registration and ticket workflow.",
        "priority": "HIGH", "categoryId": category,
    }, "POST")
    result = owner.call("/api/v1/tickets?q=smoke&size=1&page=0", 200)
    require(result["totalItems"] == 1 and result["items"][0]["id"] == ticket["id"], "Search or paging mismatch.")
    require(not owner.call("/api/v1/tickets?q=smoke&size=1&page=1", 200)["items"], "Expected an empty page.")

    route = "/api/v1/tickets/" + ticket["id"]
    technician = Session(args.base.rstrip("/"))
    technician.login("smoke-technician@example.invalid", password)
    require(technician.call(route + "/assignments", 200, {}, "POST")["status"] == "IN_PROGRESS",
            "Assignment did not start work.")
    technician.call(route + "/comments", 201, {"body": "Access configuration checked."}, "POST")
    invalid = owner.call(route + "/transitions", 403, {"targetStatus": "RESOLVED"}, "POST")
    require(invalid["code"] == "ACCESS_DENIED", "Unexpected authorization response.")
    technician.call(route + "/transitions", 200, {"targetStatus": "RESOLVED"}, "POST")
    owner.call(route + "/transitions", 200, {"targetStatus": "CLOSED"}, "POST")
    conflict = owner.call(route + "/transitions", 409, {"targetStatus": "CLOSED"}, "POST")
    require(conflict["code"] == "TICKET_STATE_CONFLICT", "Expected a state conflict.")
    verify_saved(owner, ticket["id"])
    owner.call("/api/v1/auth/logout", 204, method="POST")
    owner.call("/api/v1/auth/me", 401)
    print("Health, registration, sessions, search, assignment, comment, transitions, history and logout verified.",
          file=sys.stderr)
    print(ticket["id"])


if __name__ == "__main__":
    main()
