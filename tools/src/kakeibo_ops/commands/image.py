from __future__ import annotations

from argparse import ArgumentParser, Namespace, _SubParsersAction

from ..config import AppConfig
from ..ops.images import build_images, publish_images, push_images, resolve_tag


def register(subparsers: _SubParsersAction[ArgumentParser]) -> None:
    parser = subparsers.add_parser("image", help="Build and push OCI images")
    image_subparsers = parser.add_subparsers(dest="image_command", required=True)

    build_parser = image_subparsers.add_parser("build", help="Build one or more service images")
    build_parser.add_argument("--tag")
    build_parser.add_argument("--dry-run", action="store_true")
    build_parser.add_argument("--stream-build-logs", action="store_true")
    build_parser.add_argument("services", nargs="*")
    build_parser.set_defaults(handler=handle_build)

    push_parser = image_subparsers.add_parser("push", help="Push one or more service images")
    push_parser.add_argument("--tag")
    push_parser.add_argument("--dry-run", action="store_true")
    push_parser.add_argument("--stream-build-logs", action="store_true")
    push_parser.add_argument("services", nargs="*")
    push_parser.set_defaults(handler=handle_push)

    publish_parser = image_subparsers.add_parser("publish", help="Build and push one or more service images")
    publish_parser.add_argument("--tag")
    publish_parser.add_argument("--dry-run", action="store_true")
    publish_parser.add_argument("--stream-build-logs", action="store_true")
    publish_parser.add_argument("services", nargs="*")
    publish_parser.set_defaults(handler=handle_publish)


def _config(args: Namespace) -> AppConfig:
    return AppConfig.discover(getattr(args, "repo_root", None))


def handle_build(args: Namespace) -> int:
    config = _config(args)
    tag = resolve_tag(config, args.tag)
    build_images(config, tag=tag, services=args.services, dry_run=args.dry_run, stream_logs=args.stream_build_logs)
    return 0


def handle_push(args: Namespace) -> int:
    config = _config(args)
    tag = resolve_tag(config, args.tag)
    push_images(config, tag=tag, services=args.services, dry_run=args.dry_run, stream_logs=args.stream_build_logs)
    return 0


def handle_publish(args: Namespace) -> int:
    config = _config(args)
    tag = resolve_tag(config, args.tag)
    publish_images(config, tag=tag, services=args.services, dry_run=args.dry_run, stream_logs=args.stream_build_logs)
    return 0
