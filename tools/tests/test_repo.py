import tempfile
import unittest
from pathlib import Path
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "src"))

from kakeibo_ops.repo import RepoRootError, resolve_repo_root


class ResolveRepoRootTest(unittest.TestCase):
    def test_resolves_root_from_nested_path(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp).resolve()
            (root / "docker-compose.prod.yml").write_text("services: {}\n")
            nested = root / "a" / "b"
            nested.mkdir(parents=True)
            self.assertEqual(resolve_repo_root(nested).resolve(), root)

    def test_raises_when_marker_missing(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(RepoRootError):
                resolve_repo_root(tmp)
