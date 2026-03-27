from __future__ import annotations

import os
import sys


RESET = "\033[0m"
DIM = "\033[2m"
BLUE = "\033[34m"
CYAN = "\033[36m"
GREEN = "\033[32m"
YELLOW = "\033[33m"
RED = "\033[31m"
BOLD = "\033[1m"


def _supports_color() -> bool:
    if os.environ.get("NO_COLOR"):
        return False
    return sys.stdout.isatty()


def _format(message: str, *styles: str) -> str:
    if not _supports_color() or not styles:
        return message
    return "".join(styles) + message + RESET


def _label(label: str, message: str, *styles: str) -> str:
    return _format(f"[{label}] {message}", *styles)


def info(message: str) -> None:
    print(_label("INFO", message, CYAN))


def success(message: str) -> None:
    print(_label("OK", message, GREEN, BOLD))


def warn(message: str) -> None:
    print(_label("WARN", message, YELLOW, BOLD))


def error(message: str) -> None:
    print(_label("ERROR", message, RED, BOLD), file=sys.stderr)


def format_error(message: str) -> str:
    return _label("ERROR", message, RED, BOLD)


def step(message: str) -> None:
    print(_format(f"==> {message}", BOLD, BLUE))


def detail(message: str) -> None:
    print(_format(f"  {message}", DIM))


def item(message: str) -> None:
    print(_format(f"  - {message}", DIM))


def command(message: str) -> None:
    print(_format(f"$ {message}", CYAN, DIM))
