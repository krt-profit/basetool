# Profit Basetool - squadron-management web app.
# Copyright (C) 2026 Lucas Greuloch
# SPDX-License-Identifier: GPL-3.0-only
"""Write a node_exporter textfile-collector file so a scrape never reads half of it."""

from __future__ import annotations

import contextlib
import os


class CollectorError(Exception):
    """A failure that should end a collector run with a message rather than a traceback."""


def write_atomically(target: str, content: str) -> None:
    """Write the exposition file via a sibling temporary file and an atomic rename.

    Args:
        target: the final path, conventionally ending in ``.prom``.
        content: the rendered exposition text.

    Raises:
        CollectorError: when the file cannot be written.
    """
    directory = os.path.dirname(os.path.abspath(target)) or "."
    tmp = os.path.join(directory, f".{os.path.basename(target)}.{os.getpid()}.tmp")
    try:
        with open(tmp, "w", encoding="ascii", newline="\n") as handle:
            handle.write(content)
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(tmp, target)
    except OSError as exc:
        with contextlib.suppress(OSError):
            os.unlink(tmp)
        raise CollectorError(f"cannot write {target}: {exc}") from exc
