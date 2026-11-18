from pathlib import Path
import re
import unittest

REPO_ROOT = Path(__file__).resolve().parents[2]
STANDARDS_DIR = REPO_ROOT / "docs" / "40_standards"
STANDARDS_README = STANDARDS_DIR / "README.md"
AGENTS_MD = REPO_ROOT / "AGENTS.md"
AGENT_RULES_MD = REPO_ROOT / "AGENT-RULES.md"

MARKDOWN_LINK_RE = re.compile(r"\[[^\]]+\]\(([^)]+)\)")
CODE_FENCE_RE = re.compile(r"```.*?```", re.DOTALL)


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


class StandardsDocsTests(unittest.TestCase):
    def test_all_standards_policies_are_indexed_without_orphans(self) -> None:
        policy_files = sorted(
            path.relative_to(STANDARDS_DIR).as_posix()
            for path in STANDARDS_DIR.rglob("*.md")
            if path != STANDARDS_README
        )
        self.assertGreater(len(policy_files), 0)

        readme_targets = {
            (STANDARDS_DIR / target).resolve()
            for target in extract_relative_targets(STANDARDS_README.read_text(encoding="utf-8"))
        }
        agents_targets = {
            (REPO_ROOT / target).resolve()
            for target in extract_relative_targets(AGENTS_MD.read_text(encoding="utf-8"))
        }

        for rel_policy in policy_files:
            abs_policy = (STANDARDS_DIR / rel_policy).resolve()
            self.assertIn(
                abs_policy,
                readme_targets,
                f"Orphan standards file not indexed in docs/40_standards/README.md: {rel_policy}",
            )
            self.assertIn(
                abs_policy,
                agents_targets,
                f"Standards file not linked from AGENTS.md: {rel_policy}",
            )

        self.assertIn(
            STANDARDS_README.resolve(),
            agents_targets,
            "AGENTS.md must link to docs/40_standards/README.md",
        )
        self.assertIn(
            AGENT_RULES_MD.resolve(),
            agents_targets,
            "AGENTS.md must link to AGENT-RULES.md",
        )

    def test_all_relative_links_in_standards_and_entry_docs_resolve(self) -> None:
        docs_to_check = [AGENTS_MD, AGENT_RULES_MD, *sorted(STANDARDS_DIR.rglob("*.md"))]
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
