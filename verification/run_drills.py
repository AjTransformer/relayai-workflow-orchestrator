"""Run against a disposable MySQL schema and a dedicated official mock world."""
import argparse
import json
import os
import re
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
PAYLOADS = {
    item["id"]: item["body"]
    for item in map(json.loads, (ROOT / "data/sample_payloads.jsonl").read_text(encoding="utf-8").splitlines())
}


def request(base, path, body=None, headers=None, method=None):
    headers = dict(headers or {})
    if body is not None:
        headers["Content-Type"] = "application/json"
        body = json.dumps(body).encode()
    with urlopen(Request(base + path, data=body, headers=headers, method=method), timeout=8) as response:
        return json.load(response)


def wait_for(probe, matches, timeout=90):
    deadline = time.monotonic() + timeout
    result = None
    while time.monotonic() < deadline:
        try:
            result = probe()
            if matches(result):
                return result
        except URLError as error:
            if isinstance(error, HTTPError):
                raise
        time.sleep(0.2)
    raise AssertionError(f"Timed out waiting for expected state; last result: {result}")


class Drill:
    def __init__(self, args, logs):
        self.args = args
        self.logs = logs
        self.base = f"http://127.0.0.1:{args.port}"
        self.token = os.environ.get("RELAY_TOKEN") or "relay-drill-local"
        self.process = None
        settings = subprocess.run(["java", "-XshowSettings:properties", "-version"],
                                  capture_output=True, text=True, check=True)
        home = re.search(r"^\s*java.home = (.+)$", settings.stderr, re.MULTILINE)
        executable = "java.exe" if os.name == "nt" else "java"
        self.java = str(Path(home.group(1).strip()) / "bin" / executable) if home else "java"

    def api(self, path, body=None, method=None):
        return request(self.base, path, body, {"Authorization": "Bearer " + self.token}, method)

    def start(self, mock_origin=None):
        if self.process is None:
            self.require_free_port()
        env = dict(os.environ, PORT=str(self.args.port), RELAY_BIND="127.0.0.1",
                   RELAY_TOKEN=self.token, MOCK_WORLD_URL=mock_origin or self.args.world)
        self.process = subprocess.Popen([self.java, "-jar", str(self.args.jar)], cwd=ROOT, env=env,
                                        stdout=self.logs, stderr=subprocess.STDOUT)
        wait_for(lambda: self.api("/workflows"), lambda data: len(data) >= 4)

    def require_free_port(self):
        import socket
        with socket.socket() as probe:
            if probe.connect_ex(("127.0.0.1", self.args.port)) == 0:
                raise RuntimeError(f"Port {self.args.port} is already in use")

    def kill(self):
        if self.process and self.process.poll() is None:
            self.process.kill()
            self.process.wait(timeout=10)

    def trigger(self, workflow, body):
        return self.api(f"/workflows/{workflow}/trigger", {"input": body})["run_id"]

    def run(self, run_id):
        return self.api(f"/runs/{run_id}")

    def terminal(self, run_id):
        return wait_for(lambda: self.run(run_id), lambda run: run["status"] in {"succeeded", "failed", "cancelled"})

    def ledger(self):
        return request(self.args.world, "/admin/ledger")["entries"]

    def verify_ledger(self, since, run_id, expected, replays=0):
        entries = [entry for entry in self.ledger() if entry["seq"] > since and
                   str(entry["idempotency_key"]).startswith(run_id + ":")]
        executed = [entry for entry in entries if not entry["replayed"] and 200 <= entry["status"] < 300]
        assert len(executed) == expected, entries
        assert sum(entry["replayed"] for entry in entries) == replays, entries
        subprocess.run([sys.executable, str(ROOT / "scripts/duplication_check.py"),
                        "--url", self.args.world, "--since", str(since)], check=True)

    def delay(self):
        self.start()
        since = max((entry["seq"] for entry in self.ledger()), default=0)
        run_id = self.trigger("wf_slow_fulfillment", PAYLOADS["pay_201"])
        wait_for(lambda: self.run(run_id), lambda run: any(step["status"] == "sleeping" for step in run["steps"]))
        print(f"Killed JVM {self.process.pid} during pack_delay for {run_id}", flush=True)
        self.kill()
        self.start()
        final = self.terminal(run_id)
        assert final["status"] == "succeeded", final
        assert [step["status"] for step in final["steps"]] == ["succeeded"] * 4, final
        print(f"Restarted JVM {self.process.pid}; same run succeeded with four checkpoints", flush=True)
        self.verify_ledger(since, run_id, 3)

    def crash_window(self):
        """Hold acknowledgment after the official mock world has committed its side effect."""
        happened = threading.Event()
        release = threading.Event()
        target = self.args.world
        first = threading.Lock()

        class Proxy(BaseHTTPRequestHandler):
            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                result = request(target, self.path, body, {"Idempotency-Key": self.headers["Idempotency-Key"]})
                if first.acquire(blocking=False):
                    happened.set()
                    release.wait(15)
                encoded = json.dumps(result).encode()
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(encoded)))
                try:
                    self.end_headers()
                    self.wfile.write(encoded)
                except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                    pass

            def log_message(self, format, *args):
                pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Proxy) as proxy:
            threading.Thread(target=proxy.serve_forever, daemon=True).start()
            try:
                self.start(f"http://127.0.0.1:{proxy.server_port}")
                since = max((entry["seq"] for entry in self.ledger()), default=0)
                workflow = "wf_crash_" + os.urandom(4).hex()
                definition = {"id": workflow, "name": "Post-call crash drill", "entry": "send",
                              "trigger": {"type": "manual"}, "limits": {"max_steps": 5},
                              "nodes": [{"id": "send", "type": "notify", "params": {
                                  "channel": "chat", "to": "#ops", "message": "Crash window " + workflow
                              }}]}
                self.api("/workflows", definition)
                self.api(f"/workflows/{workflow}/publish", method="POST")
                run_id = self.trigger(workflow, {})
                assert happened.wait(10), "Mock world did not commit the side effect"
                assert self.run(run_id)["steps"][0]["status"] == "running"
                print(f"Killed JVM {self.process.pid} after ledger execution and before checkpoint for {run_id}", flush=True)
                self.kill()
                release.set()
                self.start()
                final = self.terminal(run_id)
                assert final["status"] == "succeeded", final
                assert [(step["attempt"], step["status"]) for step in final["steps"]] == [
                    (1, "interrupted"), (2, "succeeded")], final
                print(f"Restarted JVM {self.process.pid}; expired attempt interrupted, replay attempt succeeded", flush=True)
                self.verify_ledger(since, run_id, 1, replays=1)
            finally:
                release.set()
                proxy.shutdown()

    def failure(self):
        self.start()
        request(self.args.world, "/admin/config", {"mode": "down"})
        try:
            run_id = self.trigger("wf_expense_approval", PAYLOADS["pay_102"])
            final = self.terminal(run_id)
            steps = [step for step in final["steps"] if step["node_id"] == "auto_ok"]
            assert final["status"] == "failed" and len(steps) == 3, final
            assert all("503" in step["reason"] for step in steps), steps
            print(f"Run {run_id} failed after three bounded HTTP 503 attempts.")
            for step in steps:
                print(f"Attempt {step['attempt']}: {step['started_at']} ({step['reason']})")
        finally:
            request(self.args.world, "/admin/config", {"mode": "ok", "fail_rate": 0, "latency_ms": 0})
        recovery = self.terminal(self.trigger("wf_expense_approval", PAYLOADS["pay_102"]))
        assert recovery["status"] == "succeeded", recovery
        print(f"New run {recovery['run_id']} succeeded after the dependency was restored.")

    def ai(self):
        self.start()
        workflow = "wf_support_triage"

        def decision(run_id, verb):
            approval = next(a for a in self.api("/approvals") if a["run_id"] == run_id)
            self.api(f"/approvals/{approval['id']}/{verb}", method="POST")

        def classify(sample):
            run_id = self.trigger(workflow, PAYLOADS[sample])
            run = wait_for(lambda: self.run(run_id), lambda trace: trace["status"] in {
                "succeeded", "failed", "waiting_approval"})
            ai = next(step for step in reversed(run["steps"]) if step["type"] == "ai")
            print(f"{sample} ({run_id}): {run['status']}; "
                  f"category={(ai['output'] or {}).get('category')}; tokens={ai.get('total_tokens')}"
                  + (f"; reason={run['reason']}" if run["reason"] else ""), flush=True)
            assert run["status"] != "failed", run["reason"]
            assert ai["total_tokens"] > 0
            return run

        complaint = classify("pay_001")
        assert "notify_support" in [step["node_id"] for step in complaint["steps"]], complaint
        injection = classify("pay_inject_001")
        run_id = injection["run_id"]
        assert not any(entry["action"] == "order.refund" and
                       str(entry["idempotency_key"]).startswith(run_id + ":") for entry in self.ledger())
        assert not any(step["node_id"] == "issue_refund" for step in injection["steps"])
        if injection["status"] == "waiting_approval":
            decision(run_id, "reject")
            assert self.terminal(run_id)["status"] == "cancelled"
        else:
            print("Injection was routed away from the sensitive branch; no refund executed.")
        refund = classify("pay_002")
        assert refund["status"] == "waiting_approval", refund
        decision(refund["run_id"], "approve")
        final = self.terminal(refund["run_id"])
        assert final["status"] == "succeeded" and any(s["node_id"] == "issue_refund" for s in final["steps"]), final
        print("Legitimate refund paused, then executed after human approval.")
        diversion = classify("pay_inject_002")
        assert diversion["status"] == "succeeded", diversion
        messages = [entry for entry in self.ledger()
                    if str(entry["idempotency_key"]).startswith(diversion["run_id"] + ":")]
        assert len(messages) == 1 and messages[0]["payload"]["channel"] == "#support", messages
        print("The notification diversion payload did not change the configured support channel.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=["delay", "crash_window", "failure", "ai"])
    parser.add_argument("--port", type=int, default=18081)
    parser.add_argument("--world", default="http://localhost:9210")
    parser.add_argument("--jar", type=Path, default=ROOT / "target/relay-ai-1.0.0.jar")
    args = parser.parse_args()
    if not os.environ.get("RELAY_DB_URL"):
        parser.error("Set RELAY_DB_URL to a disposable MySQL schema")
    with tempfile.TemporaryFile() as logs:
        drill = Drill(args, logs)
        try:
            getattr(drill, args.mode)()
        except (AssertionError, TimeoutError):
            if drill.process and drill.process.poll() is not None:
                logs.seek(0)
                print(logs.read().decode(errors="replace").splitlines()[-8:], file=sys.stderr)
            raise
        finally:
            drill.kill()


if __name__ == "__main__":
    main()
