#!/usr/bin/env python3
"""Exercise the installed STDIO MCP server without changing global client settings."""
import json
import os
from pathlib import Path
import queue
import subprocess
import tempfile
import threading
import time
import uuid

ROOT = Path(__file__).resolve().parent.parent
result = {}
messages = queue.Queue()
sequence = 0
process = None
probe = None


def request(method, params=None):
    global sequence
    sequence += 1
    identity = sequence
    payload = {"jsonrpc": "2.0", "id": identity, "method": method}
    if params is not None:
        payload["params"] = params
    process.stdin.write(json.dumps(payload) + "\n")
    process.stdin.flush()
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        try:
            response = messages.get(timeout=max(0.1, deadline - time.monotonic()))
        except queue.Empty:
            break
        if response.get("id") == identity:
            if "error" in response:
                raise RuntimeError(f"MCP {method}: {response['error']}")
            return response.get("result", {})
    raise TimeoutError(f"MCP {method} did not reply")


def explore(query):
    response = request("tools/call", {"name": "codegraph_explore", "arguments": {"query": query, "projectPath": str(ROOT)}})
    if response.get("isError"):
        raise RuntimeError("CodeGraph explore returned an error")
    return "\n".join(block.get("text", "") for block in response.get("content", []))


def wait_source(query, predicate):
    deadline = time.monotonic() + 20
    while time.monotonic() < deadline:
        content = explore(query)
        if predicate(content):
            return
        time.sleep(1)
    raise AssertionError(f"Source freshness check failed: {query}")


try:
    (ROOT / ".local").mkdir(exist_ok=True)
    with (ROOT / ".local/codegraph-mcp-stderr.log").open("w") as stderr:
        process = subprocess.Popen(["bash", "scripts/codegraph.sh", "mcp"], cwd=ROOT,
                                   stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=stderr, text=True)

        def read_responses():
            for line in process.stdout:
                try:
                    messages.put(json.loads(line))
                except json.JSONDecodeError:
                    continue

        threading.Thread(target=read_responses, daemon=True).start()
        info = request("initialize", {"protocolVersion": "2024-11-05", "capabilities": {},
                                     "clientInfo": {"name": "mmerp-phase0-verifier", "version": "1.0.0"}})
        result["server"] = info.get("serverInfo")
        process.stdin.write(json.dumps({"jsonrpc": "2.0", "method": "notifications/initialized"}) + "\n")
        process.stdin.flush()
        names = [tool["name"] for tool in request("tools/list").get("tools", [])]
        assert "codegraph_explore" in names, names
        result["tool_discovery"] = True
        assert "TechnicalRecordService" in explore("TechnicalRecordService")
        result["java_query"] = True
        assert "ErpPageShell" in explore("ErpPageShell.vue")
        result["vue_query"] = True

        fd, name = tempfile.mkstemp(prefix="codegraph-probe-", suffix=".ts", dir=ROOT / "scripts")
        os.close(fd)
        probe = Path(name)
        added_name = "phaseZeroGraphProbe_" + uuid.uuid4().hex
        changed_name = "phaseZeroGraphProbe_" + uuid.uuid4().hex
        probe.write_text("export function " + added_name + "() { return 1; }\n")
        wait_source(added_name, lambda text: "export function " + added_name in text)
        result["watch_add"] = True
        probe.write_text("export function " + changed_name + "() { return 2; }\n")
        wait_source(changed_name, lambda text: "export function " + changed_name in text)
        result["watch_modify"] = True
        moved = probe.with_name(probe.stem + "-moved.ts")
        probe.rename(moved)
        probe = moved
        wait_source(changed_name, lambda text: moved.name in text)
        result["watch_move"] = True
        probe.unlink()
        wait_source(changed_name, lambda text: "export function " + changed_name not in text)
        result["watch_delete"] = True
        result["passed"] = True
except Exception as error:
    result["passed"] = False
    result["failure"] = f"{type(error).__name__}: {error}"
finally:
    if probe and probe.exists():
        probe.unlink()
    if process:
        process.terminate()
        try:
            process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()
    (ROOT / ".local/codegraph-mcp-result.json").write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps(result, ensure_ascii=False))
if not result.get("passed"):
    raise SystemExit(1)
