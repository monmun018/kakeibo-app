from __future__ import annotations

from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..ops.images import resolve_tag
from ..ops.release import write_release_env
from ..output import step, success


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("release", help="Render release artifacts")
    release_subparsers = parser.add_subparsers(dest="release_command", required=True)

    write_env_parser = release_subparsers.add_parser("write-env", help="Write a release env file with image refs")
    write_env_parser.add_argument("--tag")
    write_env_parser.add_argument("--output", required=True)
    write_env_parser.set_defaults(handler=handle_write_env)


def handle_write_env(args: Namespace) -> int:
    step("Rendering release env artifact")
    config = AppConfig.discover(getattr(args, "repo_root", None))
    tag = resolve_tag(config, args.tag)
    output = write_release_env(config, args.output, tag)
    success(f"Wrote release env to {output}")
    return 0
