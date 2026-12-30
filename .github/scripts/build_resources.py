#
# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
#
# SPDX-License-Identifier: GPL-3.0-only
"""Stream numeric resource observations for the protected cache build."""

from __future__ import annotations

import shutil
import time
from pathlib import Path

INTERVAL_SECONDS = 60
UNKNOWN = -1
MAX_COUNTER_DIGITS = 20
KIB = 1024


def counters(path: Path, keys: set[str]) -> dict[str, int]:
    """Read selected decimal counters, retaining the sentinel for unavailable values."""
    values = dict.fromkeys(keys, UNKNOWN)
    try:
        lines = path.read_text(encoding="ascii").splitlines()
    except (OSError, UnicodeError):
        return values
    for line in lines:
        fields = line.split()
        if len(fields) < 2 or (key := fields[0].removesuffix(":")) not in keys:
            continue
        if fields[1].isdecimal() and len(fields[1]) <= MAX_COUNTER_DIGITS:
            values[key] = int(fields[1])
    return values


def sample(elapsed: int, proc: Path = Path("/proc")) -> str:
    """Return one sample without paths, process details or raw kernel records."""
    memory = counters(proc / "meminfo", {"MemAvailable", "SwapFree"})
    vm = counters(proc / "vmstat", {"oom_kill"})
    try:
        free = shutil.disk_usage(".").free // KIB
    except OSError:
        free = UNKNOWN
    return (
        f"elapsed_s={elapsed} available_kib={memory['MemAvailable']} "
        f"swap_free_kib={memory['SwapFree']} disk_free_kib={free} oom_kill={vm['oom_kill']}"
    )


if __name__ == "__main__":
    start = time.monotonic()
    while True:
        print(sample(int(time.monotonic() - start)), flush=True)
        time.sleep(INTERVAL_SECONDS)
