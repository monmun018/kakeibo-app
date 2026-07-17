#!/usr/bin/env python3
"""Fail when a proposed Docker subnet overlaps an existing network."""

import argparse
import ipaddress
import sys


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("candidate")
    parser.add_argument("--ignore-name", action="append", default=[])
    args = parser.parse_args()

    candidate = ipaddress.ip_network(args.candidate, strict=False)
    ignored_names = set(args.ignore_name)
    overlaps: list[str] = []

    for raw_line in sys.stdin:
        line = raw_line.strip()
        if not line:
            continue

        try:
            name, subnet_text = line.split(maxsplit=1)
            subnet = ipaddress.ip_network(subnet_text, strict=False)
        except (ValueError, IndexError) as error:
            print(f"invalid Docker network entry: {line}: {error}", file=sys.stderr)
            return 2

        if name not in ignored_names and candidate.overlaps(subnet):
            overlaps.append(f"{name} {subnet}")

    if overlaps:
        print(
            f"subnet {candidate} overlaps existing Docker network(s): "
            + ", ".join(overlaps),
            file=sys.stderr,
        )
        return 1

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
