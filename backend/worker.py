#!/usr/bin/env python3
"""Private ROM Scout worker bridge for the /dumps queue.

Honest by design: this script does NOT pretend to dump/analyse. It claims
the next queued job and hands it to the real ROM Scout pipeline command
configured by the owner in the WORKER_COMMAND environment variable
(e.g. a wrapper around generic_pipeline.sh). If WORKER_COMMAND is not
set, it prints the next job and exits without changing its status, so
nothing is ever marked done that did not run.

Usage:
  WORKER_COMMAND="/path/to/rom-scout-run.sh" python3 worker.py --once
  WORKER_COMMAND="..." python3 worker.py --loop --interval 60

The command receives one argument: path to a JSON file with the job.
Exit code 0 -> job status "report-ready" (awaiting publish approval);
non-zero -> "failed" with the exit code recorded. Stage/percent detail
is the pipeline wrapper's job to write back into data/jobs.json.
"""
from __future__ import annotations

import argparse
import json
import os
import shlex
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import server  # noqa: E402  (reuses JobStore + config from env)


def claim_next() -> dict | None:
    for job in server.STORE.list():
        if job.get("status") == "queued-backend":
            return server.STORE.update(job["id"], status="downloading",
                                       percent=1)
    return None


def run_once() -> int:
    command = os.environ.get("WORKER_COMMAND", "").strip()
    queued = [j for j in server.STORE.list()
              if j.get("status") == "queued-backend"]
    if not queued:
        print("no queued jobs")
        return 0
    if not command:
        job = queued[0]
        print(f"next job {job['id']} {job.get('brand')}/{job.get('codename')} "
              f"{job.get('version')} action={job.get('action')}")
        print("WORKER_COMMAND is not set, so nothing was run and the job "
              "stays queued-backend. Set it to your ROM Scout pipeline "
              "wrapper (see README.md).")
        return 2
    job = claim_next()
    assert job is not None
    with tempfile.NamedTemporaryFile("w", suffix=".json",
                                     delete=False) as fh:
        json.dump(job, fh, indent=2)
        job_file = fh.name
    print(f"running {job['id']} via WORKER_COMMAND ...", flush=True)
    try:
        proc = subprocess.run(shlex.split(command) + [job_file],
                              check=False)
        code = proc.returncode
    except OSError as e:
        code = 127
        print(f"failed to start worker command: {e}")
    finally:
        os.unlink(job_file)
    if code == 0:
        server.STORE.update(job["id"], status="report-ready", percent=100)
        server.audit("job-report-ready", job=job["id"])
        print(f"{job['id']} report-ready (metadata publish still needs "
              "owner approval)")
    else:
        server.STORE.update(job["id"], status="failed",
                            error=f"worker command exited {code}")
        server.audit("job-failed", job=job["id"], exit_code=code)
        print(f"{job['id']} failed (exit {code})")
    return code


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--once", action="store_true",
                    help="process at most one job (default)")
    ap.add_argument("--loop", action="store_true",
                    help="keep polling the queue")
    ap.add_argument("--interval", type=int, default=60,
                    help="poll interval seconds for --loop")
    args = ap.parse_args()
    if not args.loop:
        return run_once()
    while True:
        run_once()
        time.sleep(max(5, args.interval))


if __name__ == "__main__":
    raise SystemExit(main())
