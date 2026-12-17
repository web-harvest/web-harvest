#!/usr/bin/env python3
"""Enforce the existing Core JaCoCo thresholds against Core + migrated adapter tests."""

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

THRESHOLD = 0.80


def fail(message: str) -> None:
    print(f"::error::{message}", file=sys.stderr)
    raise SystemExit(1)


def main() -> None:
    if len(sys.argv) != 2:
        fail("Usage: check-core-coverage.py <jacoco-aggregate.xml>")

    report = Path(sys.argv[1])
    if not report.is_file() or report.stat().st_size == 0:
        fail(f"Missing aggregate JaCoCo report: {report}")

    try:
        root = ET.parse(report).getroot()
    except ET.ParseError as error:
        fail(f"Invalid aggregate JaCoCo XML {report}: {error}")

    groups = root.findall("group")
    core_groups = [
        group for group in groups
        if group.attrib.get("name", "").strip().lower() in {
            "webharvest core",
            "webharvest-core",
        }
        or group.attrib.get("name", "").strip().lower().startswith("webharvest core ")
    ]
    if len(core_groups) != 1:
        names = [group.attrib.get("name", "<unnamed>") for group in groups]
        fail(f"Expected exactly one WebHarvest Core report group; found {len(core_groups)}. "
             f"Available groups: {names}")

    counters = {
        counter.attrib.get("type"): counter
        for counter in core_groups[0].findall("counter")
    }
    failures = []
    for counter_type in ("INSTRUCTION", "BRANCH"):
        counter = counters.get(counter_type)
        if counter is None:
            fail(f"Core aggregate report is missing the {counter_type} counter")

        covered = int(counter.attrib.get("covered", "0"))
        missed = int(counter.attrib.get("missed", "0"))
        total = covered + missed
        if total == 0:
            fail(f"Core {counter_type} counter has no measured items")

        ratio = covered / total
        print(f"Core {counter_type} coverage: {ratio:.2%} ({covered}/{total}); "
              f"required: {THRESHOLD:.0%}")
        if ratio < THRESHOLD:
            failures.append(f"{counter_type} coverage {ratio:.2%} is below {THRESHOLD:.0%}")

    if failures:
        fail("Core aggregate JaCoCo gate failed: " + "; ".join(failures))

    print("Core aggregate JaCoCo gate passed. The 80% instruction and branch thresholds are unchanged.")


if __name__ == "__main__":
    main()
