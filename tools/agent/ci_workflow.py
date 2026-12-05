#!/usr/bin/env python3
"""Dispatch a workflow_dispatch workflow on a branch, wait for it, and report each step.

Use it to verify a branch on GitHub Actions before merging it into main.
Standard library only. The token is read the same way as ci_shell.py and is never printed.

Usage:
  python3 tools/agent/ci_workflow.py build.yml --ref my-branch
  python3 tools/agent/ci_workflow.py alpine.yml --ref main --input alpine_version=3.25.0

Exit code is 0 only when the run concludes with success.
"""
import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

REPO = os.environ.get("PLHOME_GH_REPO", "pistislitae/PLHome")
API = "https://api.github.com"


def load_token() -> str:
    token = os.environ.get("PLHOME_GH_TOKEN", "").strip()
    if token:
        return token
    path = os.environ.get("PLHOME_GH_TOKEN_FILE", os.path.expanduser("~/.cache/gh-token"))
    with open(path, encoding="utf-8") as fh:
        return fh.read().strip()


def call(token: str, method: str, path: str, body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(
        API + path,
        method=method,
        data=data,
        headers={
            "Authorization": "Bearer " + token,
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "plhome-agent",
            **({"Content-Type": "application/json"} if data is not None else {}),
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            payload = resp.read()
            return json.loads(payload) if payload else None
    except urllib.error.HTTPError as err:
        detail = err.read().decode("utf-8", "replace")[:300].replace(token, "[redacted]")
        raise SystemExit(f"GitHub API {method} {path} failed: HTTP {err.code} {detail}")


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """Stop urllib from following the log redirect, so the token never reaches the storage host."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def fetch_job_log(token: str, job_id: int) -> str:
    path = f"/repos/{REPO}/actions/jobs/{job_id}/logs"
    opener = urllib.request.build_opener(_NoRedirect)
    req = urllib.request.Request(API + path, headers={
        "Authorization": "Bearer " + token,
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "plhome-agent",
    })
    try:
        with opener.open(req, timeout=60) as resp:
            text = resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as err:
        if err.code not in (301, 302, 307, 308):
            return f"(log unavailable: HTTP {err.code})"
        with urllib.request.urlopen(err.headers["Location"], timeout=120) as resp:
            text = resp.read().decode("utf-8", "replace")
    return text.replace(token, "[redacted]")


def parse_inputs(pairs):
    inputs = {}
    for pair in pairs:
        if "=" not in pair:
            raise SystemExit(f"--input must be key=value, got: {pair}")
        key, value = pair.split("=", 1)
        inputs[key] = value
    return inputs


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("workflow", help="workflow file name, for example build.yml")
    parser.add_argument("--ref", default="main", help="branch or tag to run on (default: main)")
    parser.add_argument("--input", action="append", default=[], help="workflow input as key=value (repeatable)")
    parser.add_argument("--timeout", type=int, default=2400, help="seconds to wait for the run (default: 2400)")
    parser.add_argument("--log-lines", type=int, default=120, help="log lines to show for a failed job (default: 120)")
    args = parser.parse_args()

    token = load_token()
    dispatched_at = datetime.now(timezone.utc).replace(microsecond=0)
    body = {"ref": args.ref}
    inputs = parse_inputs(args.input)
    if inputs:
        body["inputs"] = inputs
    call(token, "POST", f"/repos/{REPO}/actions/workflows/{args.workflow}/dispatches", body)

    run = None
    deadline = time.time() + 120
    while time.time() < deadline and run is None:
        time.sleep(4)
        runs = call(token, "GET", f"/repos/{REPO}/actions/workflows/{args.workflow}/runs?event=workflow_dispatch&per_page=10")
        for item in runs.get("workflow_runs", []):
            created = datetime.fromisoformat(item["created_at"].replace("Z", "+00:00"))
            if created >= dispatched_at and item.get("head_branch") == args.ref:
                run = item
                break
    if run is None:
        raise SystemExit("dispatched, but no run appeared within 120 s")
    print(f"run {run['id']}: {run['html_url']}", file=sys.stderr)

    end = time.time() + args.timeout
    while run["status"] != "completed":
        if time.time() > end:
            raise SystemExit(f"run {run['id']} still {run['status']} after {args.timeout} s")
        time.sleep(15)
        run = call(token, "GET", f"/repos/{REPO}/actions/runs/{run['id']}")

    print(f"conclusion: {run['conclusion']}")
    failed = []
    for job in call(token, "GET", f"/repos/{REPO}/actions/runs/{run['id']}/jobs")["jobs"]:
        print(f"job {job['name']}: {job['conclusion']}")
        for step in job.get("steps", []):
            if step.get("conclusion") not in (None, "skipped"):
                print(f"  step {step['number']:>2} {step['name']}: {step['conclusion']}")
        if job.get("conclusion") == "failure":
            failed.append(job)
    for job in failed:
        log = fetch_job_log(token, job["id"]).splitlines()
        print(f"--- last {args.log_lines} lines of failed job '{job['name']}' ---")
        print("\n".join(line.split(" ", 1)[-1] for line in log[-args.log_lines:]))
    return 0 if run["conclusion"] == "success" else 1


if __name__ == "__main__":
    sys.exit(main())
