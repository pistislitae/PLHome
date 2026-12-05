#!/usr/bin/env python3
"""Run one shell command on a GitHub-hosted runner and print its log.

Dispatches .github/workflows/remote-shell.yml on the given ref, waits for the
run to finish, then prints the job log. Standard library only.

Token: the PLHOME_GH_TOKEN environment variable, or the file named by
PLHOME_GH_TOKEN_FILE (default ~/.cache/gh-token). The token is never printed.

Usage:
  python3 tools/agent/ci_shell.py "uname -m && nproc"
  python3 tools/agent/ci_shell.py --ref main --timeout 1200 "./gradlew test"
"""
import argparse
import json
import os
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone

REPO = os.environ.get("PLHOME_GH_REPO", "pistislitae/PLHome")
WORKFLOW = "remote-shell.yml"
API = "https://api.github.com"


def load_token() -> str:
    token = os.environ.get("PLHOME_GH_TOKEN", "").strip()
    if token:
        return token
    path = os.environ.get("PLHOME_GH_TOKEN_FILE", os.path.expanduser("~/.cache/gh-token"))
    with open(path, encoding="utf-8") as fh:
        return fh.read().strip()


def call(token: str, method: str, path: str, body=None, raw: bool = False):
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
            if raw:
                return payload.decode("utf-8", "replace")
            return json.loads(payload) if payload else None
    except urllib.error.HTTPError as err:
        detail = err.read().decode("utf-8", "replace")[:300]
        raise SystemExit(f"GitHub API {method} {path} failed: HTTP {err.code} {detail}")


class _NoRedirect(urllib.request.HTTPRedirectHandler):
    """Stop urllib from following redirects, so the token is never sent to the storage host."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def fetch_log(token: str, path: str) -> str:
    opener = urllib.request.build_opener(_NoRedirect)
    req = urllib.request.Request(API + path, headers={
        "Authorization": "Bearer " + token,
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
        "User-Agent": "plhome-agent",
    })
    try:
        with opener.open(req, timeout=60) as resp:
            return resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as err:
        if err.code not in (301, 302, 307, 308):
            raise SystemExit(f"GitHub API GET {path} failed: HTTP {err.code}")
        location = err.headers["Location"]
    # The redirect target is a signed URL; it must be fetched without the token.
    with urllib.request.urlopen(location, timeout=120) as resp:
        return resp.read().decode("utf-8", "replace")


def trim_log(text: str) -> str:
    """Keep only the command's own output: drop the runner's setup and post-job lines."""
    lines = [re.sub(r"^\d{4}-\d\d-\d\dT[\d:.]+Z ", "", line) for line in text.splitlines()]
    start = 0
    for i, line in enumerate(lines):
        if line.startswith("shell: "):
            start = i + 1
            while start < len(lines) and "##[endgroup]" not in lines[start]:
                start += 1
            start += 1
            break
    end = next((i for i, line in enumerate(lines) if line.startswith("Post job cleanup.")), len(lines))
    return "\n".join(lines[start:end])


def redact(text: str, token: str) -> str:
    text = text.replace(token, "[redacted]")
    return re.sub(r"(gh[pousr]_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,})", "[redacted]", text)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("command", help="bash command to run on the runner")
    parser.add_argument("--ref", default="main", help="branch to run the workflow on (default: main)")
    parser.add_argument("--timeout", type=int, default=1200, help="seconds to wait for the run (default: 1200)")
    args = parser.parse_args()

    token = load_token()
    dispatched_at = datetime.now(timezone.utc)
    call(token, "POST", f"/repos/{REPO}/actions/workflows/{WORKFLOW}/dispatches",
         {"ref": args.ref, "inputs": {"command": args.command}})

    run = None
    deadline = time.time() + 120
    while time.time() < deadline and run is None:
        time.sleep(4)
        runs = call(token, "GET", f"/repos/{REPO}/actions/workflows/{WORKFLOW}/runs?event=workflow_dispatch&per_page=10")
        for item in runs.get("workflow_runs", []):
            created = datetime.fromisoformat(item["created_at"].replace("Z", "+00:00"))
            if created >= dispatched_at.replace(microsecond=0):
                run = item
                break
    if run is None:
        raise SystemExit("dispatched, but no run appeared within 120 s")

    print(f"run {run['id']}: {run['html_url']}", file=sys.stderr)
    end = time.time() + args.timeout
    while run["status"] != "completed":
        if time.time() > end:
            raise SystemExit(f"run {run['id']} still {run['status']} after {args.timeout} s")
        time.sleep(10)
        run = call(token, "GET", f"/repos/{REPO}/actions/runs/{run['id']}")

    jobs = call(token, "GET", f"/repos/{REPO}/actions/runs/{run['id']}/jobs")["jobs"]
    for job in jobs:
        log = fetch_log(token, f"/repos/{REPO}/actions/jobs/{job['id']}/logs")
        print(redact(trim_log(log), token))

    print(f"conclusion: {run['conclusion']}", file=sys.stderr)
    return 0 if run["conclusion"] == "success" else 1


if __name__ == "__main__":
    sys.exit(main())
