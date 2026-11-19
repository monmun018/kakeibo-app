from pathlib import Path
import re
import unittest

REPO_ROOT = Path(__file__).resolve().parents[2]
KNOWLEDGE_DIR = REPO_ROOT / "knowledge"
KNOWLEDGE_README = KNOWLEDGE_DIR / "README.md"
KNOWLEDGE_SIDEBAR = KNOWLEDGE_DIR / "_Sidebar.md"

MARKDOWN_LINK_RE = re.compile(r"\[[^\]]+\]\(([^)]+)\)")
CODE_FENCE_RE = re.compile(r"```.*?```", re.DOTALL)
FRONTMATTER_RE = re.compile(r"\A---\n(.*?)\n---\n", re.DOTALL)

VALID_CATEGORIES = {"architecture", "feature", "operations", "reference"}
VALID_STATUSES = {"canonical", "partial", "beta"}
REQUIRED_FRONTMATTER_KEYS = ("title", "category", "status", "last_verified")


def extract_relative_targets(markdown_text: str) -> list[str]:
    stripped = CODE_FENCE_RE.sub("", markdown_text)
    targets: list[str] = []
    for raw_target in MARKDOWN_LINK_RE.findall(stripped):
        target = raw_target.strip()
        if (
            not target
            or target.startswith("#")
            or target.startswith("http://")
            or target.startswith("https://")
            or target.startswith("mailto:")
        ):
            continue
        path_part = target.split("#", 1)[0]
        if path_part:
            targets.append(path_part)
    return targets


def parse_frontmatter_scalars(markdown_text: str) -> dict[str, str]:
    match = FRONTMATTER_RE.match(markdown_text)
    if not match:
        return {}
    scalars: dict[str, str] = {}
    for line in match.group(1).splitlines():
        if not line or line.startswith(" ") or line.startswith("-"):
            continue
        if ":" in line:
            key, value = line.split(":", 1)
            scalars[key.strip()] = value.strip()
    return scalars


class KnowledgeDocsTests(unittest.TestCase):
    def test_all_knowledge_pages_have_valid_frontmatter_and_are_indexed(self) -> None:
        self.assertTrue(KNOWLEDGE_README.exists(), "knowledge/README.md must exist")
        self.assertTrue(KNOWLEDGE_SIDEBAR.exists(), "knowledge/_Sidebar.md must exist")

        page_files = sorted(
            path
            for path in KNOWLEDGE_DIR.rglob("*.md")
            if path not in {KNOWLEDGE_README, KNOWLEDGE_SIDEBAR}
        )
        self.assertGreater(len(page_files), 0)

        readme_targets = {
            (KNOWLEDGE_DIR / target).resolve()
            for target in extract_relative_targets(KNOWLEDGE_README.read_text(encoding="utf-8"))
        }
        sidebar_targets = {
            (KNOWLEDGE_DIR / target).resolve()
            for target in extract_relative_targets(KNOWLEDGE_SIDEBAR.read_text(encoding="utf-8"))
        }

        for page_path in page_files:
            rel_path = page_path.relative_to(KNOWLEDGE_DIR).as_posix()
            text = page_path.read_text(encoding="utf-8")
            fm = parse_frontmatter_scalars(text)

            for key in REQUIRED_FRONTMATTER_KEYS:
                self.assertIn(
                    key,
                    fm,
                    f"Missing required frontmatter key '{key}' in knowledge/{rel_path}",
                )
                self.assertTrue(
                    fm[key],
                    f"Empty frontmatter key '{key}' in knowledge/{rel_path}",
                )

            self.assertIn(
                fm["category"],
                VALID_CATEGORIES,
                f"Invalid category '{fm['category']}' in knowledge/{rel_path}",
            )
            self.assertIn(
                fm["status"],
                VALID_STATUSES,
                f"Invalid status '{fm['status']}' in knowledge/{rel_path}",
            )

            resolved = page_path.resolve()
            self.assertIn(
                resolved,
                readme_targets,
                f"Orphan knowledge page not indexed in knowledge/README.md: {rel_path}",
            )
            self.assertIn(
                resolved,
                sidebar_targets,
                f"Orphan knowledge page not indexed in knowledge/_Sidebar.md: {rel_path}",
            )

    def test_all_relative_links_in_knowledge_resolve(self) -> None:
        docs_to_check = sorted(KNOWLEDGE_DIR.rglob("*.md"))
        for doc_path in docs_to_check:
            text = doc_path.read_text(encoding="utf-8")
            for target in extract_relative_targets(text):
                resolved = (doc_path.parent / target).resolve()
                self.assertTrue(
                    resolved.exists(),
                    f"Broken link in {doc_path.relative_to(REPO_ROOT)}: {target} -> {resolved}",
                )


if __name__ == "__main__":
    unittest.main()
