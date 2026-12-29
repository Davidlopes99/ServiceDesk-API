"""Exercise the real workspace API under capped Linux containers."""
import argparse
import concurrent.futures
import http.client
import json
import statistics
import subprocess
import threading
import time
from pathlib import Path
from urllib.parse import urlsplit

parser = argparse.ArgumentParser()
parser.add_argument("--base", required=True)
parser.add_argument("--api-container", required=True)
parser.add_argument("--db-container", required=True)
parser.add_argument("--output", required=True)
parser.add_argument("--cleanup", action="store_true")
args = parser.parse_args()
base = urlsplit(args.base)
assert base.hostname == "127.0.0.1"
samples = []
stop = threading.Event()


def docker(*command):
    return subprocess.check_output(["docker", *command], text=True, timeout=20).strip()


def sample():
    values = docker("exec", args.api_container, "sh", "-c",
                    "cat /sys/fs/cgroup/memory.current /sys/fs/cgroup/memory.peak /sys/fs/cgroup/cpu.stat")
    lines = values.splitlines()
    cpu = dict(line.split() for line in lines[2:])
    db_metrics = docker("exec", args.db_container, "psql", "-XAt", "-U", "servicedesk",
                         "-d", "servicedesk_public_demo", "-c",
                         "select count(*), pg_database_size(current_database()) from pg_stat_activity where datname=current_database() and pid<>pg_backend_pid()")
    connections, database_bytes = map(int, db_metrics.split("|"))
    samples.append({"timestamp": time.monotonic(), "memory_bytes": int(lines[0]),
                    "peak_bytes": int(lines[1]), "cpu_usec": int(cpu["usage_usec"]),
                    "connections": connections, "database_bytes": database_bytes})


def monitor():
    while not stop.wait(2):
        sample()


class Visitor:
    def __init__(self):
        self.cookie = None
        self.csrf = None
        self.timings = []

    def request(self, method, path, body=None, status=200):
        conn = http.client.HTTPConnection(base.hostname, base.port, timeout=180)
        headers = {}
        if self.cookie:
            headers["Cookie"] = self.cookie
        if method == "POST" and self.csrf:
            headers[self.csrf["headerName"]] = self.csrf["token"]
        if body is not None:
            headers["Content-Type"] = "application/json"
        start = time.monotonic()
        try:
            conn.request(method, "/api/v1" + path, json.dumps(body) if body is not None else None, headers)
            result = conn.getresponse()
            for key, value in result.getheaders():
                if key.lower() == "set-cookie" and value.startswith("JSESSIONID="):
                    self.cookie = value.split(";", 1)[0]
            payload = result.read()
            self.timings.append({"path": path.split("?")[0], "ms": round((time.monotonic() - start) * 1000, 2),
                                 "status": result.status})
            assert result.status == status, (path, result.status, payload[:180])
            return json.loads(payload) if payload else None
        finally:
            conn.close()

    def token(self):
        self.csrf = self.request("GET", "/auth/csrf")

    def role(self, role):
        self.request("POST", "/demo/role", {"role": role})
        self.token()

    def start(self):
        self.token()
        self.request("POST", "/demo/start")
        self.token()
        assert self.request("GET", "/tickets")["totalItems"] == 4

    def workflow(self):
        ticket = self.request("POST", "/tickets", {
            "title": "Practice printer issue", "description": "The fictional office printer is unavailable.",
            "priority": "HIGH", "categoryId": "3f5a152d-60e1-4fb1-8ef9-3f206ab1082b"
        }, 201)["id"]
        self.role("ADMIN")
        tech = self.request("GET", "/administration/technicians")["items"][0]["id"]
        self.request("POST", f"/tickets/{ticket}/assignments", {"assigneeId": tech})
        self.role("TECHNICIAN")
        self.request("POST", f"/tickets/{ticket}/comments", {"body": "I checked the fictional issue."}, 201)
        self.request("POST", f"/tickets/{ticket}/transitions", {"targetStatus": "RESOLVED"})
        self.role("REQUESTER")
        self.request("POST", f"/tickets/{ticket}/transitions", {"targetStatus": "CLOSED"})
        assert self.request("GET", f"/tickets/{ticket}")["status"] == "CLOSED"
        assert self.request("GET", f"/tickets/{ticket}/history")["totalItems"] == 5
        return ticket


def parallel(function, visitors):
    with concurrent.futures.ThreadPoolExecutor(max_workers=len(visitors)) as pool:
        return list(pool.map(function, visitors))


def stats(values):
    ordered = sorted(values)
    return {"count": len(ordered), "median_ms": round(statistics.median(ordered), 2),
            "p95_ms": ordered[max(0, (95 * len(ordered) + 99) // 100 - 1)], "max_ms": ordered[-1]}


memory_limit, cpu_limit = map(int, docker("inspect", "-f",
    "{{.HostConfig.Memory}} {{.HostConfig.NanoCpus}}", args.api_container).split())
assert memory_limit > 0 and cpu_limit > 0
output = {"stages": [], "samples": samples, "memory_limit_bytes": memory_limit,
          "cpu_limit_nanocpus": cpu_limit}
sample()
thread = threading.Thread(target=monitor, daemon=True)
thread.start()
try:
    visitors = []
    if args.cleanup:
        visitor = Visitor()
        visitor.start()
        start = time.monotonic()
        while True:
            schemas = int(docker("exec", args.db_container, "psql", "-XAt", "-U", "servicedesk", "-d",
                                 "servicedesk_public_demo", "-c",
                                 "select count(*) from pg_namespace where nspname ~ '^sd_ws_[0-9a-f]{32}$'"))
            if schemas == 0:
                break
            assert time.monotonic() - start < 120
            time.sleep(1)
        visitor.request("GET", "/tickets", status=401)
        output["cleanup_seconds"] = round(time.monotonic() - start, 2)
        print("Expiry, schema removal and 401 verified", flush=True)
    else:
        for count in (1, 5, 10, 20):
            added = [Visitor() for _ in range(count - len(visitors))]
            start = time.monotonic()
            first_sample = len(samples)
            parallel(lambda visitor: visitor.start(), added)
            tickets = parallel(lambda visitor: visitor.workflow(), added)
            visitors.extend(added)
            snapshots = {id(visitor): len(visitor.timings) for visitor in visitors}
            parallel(lambda visitor: visitor.request("GET", "/tickets?size=5"), visitors)
            summary_snap = {id(visitor): len(visitor.timings) for visitor in visitors}
            parallel(lambda visitor: visitor.request("GET", "/tickets/summary"), visitors)
            if len(visitors) > 1:
                visitors[0].request("GET", "/tickets/" + tickets[-1], status=404)
            sample()
            new_timings = [entry for visitor in added for entry in visitor.timings[:snapshots[id(visitor)]]]
            stage = {"visitors": count, "seconds": round(time.monotonic() - start, 2),
                     "start": stats([entry["ms"] for entry in new_timings if entry["path"] == "/demo/start"]),
                     "workflow": stats([entry["ms"] for entry in new_timings if entry["path"] != "/demo/start"]),
                     "concurrent_list": stats([visitor.timings[snapshots[id(visitor)]]["ms"] for visitor in visitors]),
                     "concurrent_summary": stats([visitor.timings[summary_snap[id(visitor)]]["ms"] for visitor in visitors]),
                     "max_memory_bytes": max(row["memory_bytes"] for row in samples[max(0, first_sample - 1):]),
                     "max_database_bytes": max(row["database_bytes"] for row in samples[max(0, first_sample - 1):]),
                     "max_connections": max(row["connections"] for row in samples[max(0, first_sample - 1):])}
            output["stages"].append(stage)
            print(json.dumps(stage), flush=True)
        excess = Visitor()
        excess.token()
        excess.request("POST", "/demo/start", status=429)
        output["extra_admission"] = "429"
        assert len({visitor.cookie for visitor in visitors}) == len(visitors)
finally:
    stop.set()
    thread.join(timeout=20)
    sample()
    output["samples"] = samples
    output["cgroup_peak_bytes"] = max(row["peak_bytes"] for row in samples)
    output["max_connections"] = max(row["connections"] for row in samples)
    elapsed = samples[-1]["timestamp"] - samples[0]["timestamp"]
    output["mean_cpu_cores"] = round((samples[-1]["cpu_usec"] - samples[0]["cpu_usec"]) / 1_000_000 / max(elapsed, 0.001), 4)
    output["oom_killed"] = docker("inspect", "-f", "{{.State.OOMKilled}}", args.api_container) == "true"
    Path(args.output).write_text(json.dumps(output, indent=2), encoding="utf-8")
    assert not output["oom_killed"]
    assert output["cgroup_peak_bytes"] < memory_limit
