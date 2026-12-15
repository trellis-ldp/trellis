#!/usr/bin/env python3
"""Summarize LDP conformance reports as Markdown.

usage: summarize.py <title> <report directory> [<baseline directory or URL>]

Each location holds {basic,direct,indirect}.jsonld EARL reports, as written by run.sh. If a baseline is given,
the summary lists every test whose outcome differs from it.
"""
import json
import sys
import urllib.request
from collections import Counter
from pathlib import Path

TYPES = ("basic", "direct", "indirect")
OUTCOMES = ("passed", "failed", "untested")


def value(node, key):
    """Get a value by local name: whether it is prefixed or an object depends on the JSON-LD context."""
    for name, item in node.items():
        if name.split(":")[-1] == key:
            return item.get("@id") if isinstance(item, dict) else item
    return None


def outcomes(location, container):
    """Map each test name to its outcome."""
    if location.startswith("https://"):
        with urllib.request.urlopen(f"{location}/{container}.jsonld", timeout=30) as response:
            graph = json.load(response)["@graph"]
    else:
        graph = json.loads((Path(location) / f"{container}.jsonld").read_text(encoding="utf-8"))["@graph"]

    nodes = {node["@id"]: node for node in graph if "@id" in node}
    results = {}
    for node in graph:
        test, result = value(node, "test"), value(node, "result")
        if test and result in nodes:
            results[test.split(":")[-1].split("#")[-1]] = value(nodes[result], "outcome").split(":")[-1]
    return results


def main():
    title, reports = sys.argv[1:3]
    baseline = sys.argv[3] if len(sys.argv) > 3 else None

    print(f"### {title}\n")
    print("| Container | Passed | Failed | Untested |\n|---|---|---|---|")
    results = {container: outcomes(reports, container) for container in TYPES}
    for container, tests in results.items():
        count = Counter(tests.values())
        print(f"| {container} | " + " | ".join(str(count[outcome]) for outcome in OUTCOMES) + " |")

    if baseline:
        try:
            changes = []
            for container, tests in results.items():
                previous = outcomes(baseline, container)
                changes += [(container, name, previous.get(name, "absent"), tests.get(name, "absent"))
                            for name in sorted(previous.keys() | tests.keys())
                            if previous.get(name) != tests.get(name)]
        except (OSError, ValueError, KeyError) as ex:
            print(f"\nUnable to compare with the latest release: {ex}")
            return
        if changes:
            print("\n**Changes from the latest release report**\n")
            print("| Container | Test | Release | Now |\n|---|---|---|---|")
            for change in changes:
                print("| " + " | ".join(change) + " |")
            for container, name, before, after in changes:
                if after == "failed":
                    print(f"::warning title=LDP conformance::{title}: {name} ({container}) was {before}, "
                          "now failed", file=sys.stderr)
        else:
            print("\nNo changes from the latest release report.")


if __name__ == "__main__":
    main()
