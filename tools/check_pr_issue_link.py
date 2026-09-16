#!/usr/bin/env python3
"""Validate that a pull request explicitly closes a positive-numbered issue."""

import argparse
import json
import re
import sys
from pathlib import Path


# Match the GitHub closing keyword and a positive issue number as a standalone
# reference. The inline flag makes only the keyword case-insensitive.
CLOSES_ISSUE_PATTERN = re.compile(r"(?i)(?<!\w)closes\s+#([1-9][0-9]*)\b")
ISSUE_REFERENCE_FORMAT = "Closes #<positive-number>"


def parse_arguments() -> argparse.Namespace:
    """Parse the mutually exclusive pull-request body sources."""
    parser = argparse.ArgumentParser(
        description="Require a pull request body to close a positive-numbered issue."
    )
    source_group = parser.add_mutually_exclusive_group(required=True)
    source_group.add_argument("--body", help="Pull request body text.")
    source_group.add_argument(
        "--event",
        type=Path,
        help="GitHub event JSON file containing pull_request.body.",
    )
    return parser.parse_args()


def read_event_body(event_path: Path) -> str:
    """Read and validate the pull-request body from a GitHub event payload."""
    try:
        event = json.loads(event_path.read_text(encoding="utf-8"))
    except OSError as error:
        raise ValueError(f"cannot read event file '{event_path}': {error}") from error
    except json.JSONDecodeError as error:
        raise ValueError(f"event file '{event_path}' is not valid JSON: {error}") from error

    pull_request = event.get("pull_request") if isinstance(event, dict) else None
    body = pull_request.get("body") if isinstance(pull_request, dict) else None
    if body is not None and not isinstance(body, str):
        raise ValueError("event pull_request.body must be text or null")
    return body or ""


def validate_body(body: str) -> bool:
    """Return whether body contains at least one exact closing issue reference."""
    return CLOSES_ISSUE_PATTERN.search(body) is not None


def main() -> int:
    """Validate the selected source and report a useful failure to the caller."""
    arguments = parse_arguments()
    try:
        body = arguments.body if arguments.body is not None else read_event_body(arguments.event)
    except ValueError as error:
        print(f"ERROR: {error}", file=sys.stderr)
        return 1

    if not validate_body(body):
        print(
            f"ERROR: pull request body must contain at least one exact "
            f"case-insensitive '{ISSUE_REFERENCE_FORMAT}' reference.",
            file=sys.stderr,
        )
        return 1

    return 0


if __name__ == "__main__":
    sys.exit(main())
