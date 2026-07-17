#!/usr/bin/env python3
"""Render a sandboxed Jenkins Pipeline job config from a Jenkinsfile."""

import argparse
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def render(jenkinsfile: Path) -> ET.ElementTree:
    pipeline = jenkinsfile.read_text(encoding="utf-8")
    root = ET.Element("flow-definition")
    ET.SubElement(root, "actions")
    ET.SubElement(root, "description").text = (
        "Manual production control for the Kakeibo Prometheus, node_exporter, "
        "and Grafana stack."
    )
    ET.SubElement(root, "keepDependencies").text = "false"
    properties = ET.SubElement(root, "properties")
    ET.SubElement(
        properties,
        "org.jenkinsci.plugins.workflow.job.properties.DisableConcurrentBuildsJobProperty",
    )
    definition = ET.SubElement(
        root,
        "definition",
        {"class": "org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition"},
    )
    ET.SubElement(definition, "script").text = pipeline
    ET.SubElement(definition, "sandbox").text = "true"
    ET.SubElement(root, "triggers")
    ET.SubElement(root, "disabled").text = "false"
    return ET.ElementTree(root)


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("jenkinsfile", type=Path)
    args = parser.parse_args()
    tree = render(args.jenkinsfile)
    ET.indent(tree, space="  ")
    tree.write(sys.stdout.buffer, encoding="utf-8", xml_declaration=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
