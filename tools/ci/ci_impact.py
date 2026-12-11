#!/usr/bin/env python3
"""Conservative change-impact planner for WebHarvest pull-request validation.

This tool only reports the validation scope. Existing CI workflows remain the
source of pass/fail evidence until the repository's required checks are verified
and the planner is promoted to an enforcing gate.
"""
from __future__ import annotations

import argparse
import os
import subprocess
import sys
from dataclasses import dataclass
from pathlib import PurePosixPath


@dataclass(frozen=True)
class Plan:
    tier: str
    modules: tuple[str, ...]
    checks: tuple[str, ...]
    reason: str


MODULE_PATHS = {
    "webharvest-core": "core",
    "webharvest-ftp": "ftp",
    "webharvest-database": "database",
    "webharvest-webbrowser": "webbrowser",
    "webharvest-zip": "zip",
    "webharvest-ide": "ide",
    "webharvest-cli": "cli",
    "webharvest-mail": "mail",
    "webharvest-selenium": "selenium",
    "webharvest-swing": "swing",
}

BUILD_FILES = {
    "pom.xml",
    ".mvn/extensions.xml",
    ".mvn/maven.config",
    ".mvn/jvm.config",
    "checkstyle.xml",
    "javadoc-checkstyle.xml",
    "spotbugs-include.xml",
    "pmd-ruleset.xml",
    "maven.config",
    "mvnw",
    "mvnw.cmd",
    "BUILD_AND_TEST.md",
    "CONTRIBUTING.md",
}

DOC_PREFIXES = ("docs/",)
WORKFLOW_PREFIXES = (".github/workflows/", ".github/actions/")
DEPENDENCY_NAMES = {
    "pom.xml", "pom.xml.versionsBackup", "dependency-reduced-pom.xml",
    "package-lock.json", "npm-shrinkwrap.json", "yarn.lock", "pnpm-lock.yaml",
}


def classify_paths(paths: list[str]) -> Plan:
    normalized = sorted({p.replace("\\", "/").removeprefix("./") for p in paths if p})
    if not normalized:
        return Plan("full-reactor", (), ("full-reactor", "static-analysis", "security"), "No changed paths were available; fail safe.")

    modules: set[str] = set()
    unknown: list[str] = []
    docs_only = True
    workflows_only = True
    build_change = False
    dependency_change = False
    shared_contract = False

    for path in normalized:
        pure = PurePosixPath(path)
        parts = pure.parts
        if path in BUILD_FILES or path.startswith(".mvn/") or path.startswith("tools/ci/"):
            build_change = True
            docs_only = False
            workflows_only = False
            continue
        if pure.name in DEPENDENCY_NAMES or path.endswith((".lock", ".versions")):
            dependency_change = True
            docs_only = False
            workflows_only = False
            continue
        if path.startswith(WORKFLOW_PREFIXES) or path == ".github/dependabot.yml":
            docs_only = False
            continue
        if path.startswith(DOC_PREFIXES) or path in {"README.md", "CHANGELOG.md", "LICENSE"}:
            workflows_only = False
            continue

        docs_only = False
        workflows_only = False
        matched = False
        for root, module in MODULE_PATHS.items():
            if parts and parts[0] == root:
                modules.add(module)
                matched = True
                if module == "core" and any(token in path.lower() for token in ("/api/", "/spi/", "/runtime/", "/plugin/")):
                    shared_contract = True
                break
        if matched:
            continue
        if path.startswith(("tools/", "scripts/")):
            # Tooling can affect build/release behavior; do not silently narrow it.
            build_change = True
            continue
        unknown.append(path)

    if unknown:
        return Plan("full-reactor", tuple(sorted(modules)), ("full-reactor", "static-analysis", "security"), "Unclassified paths require broad validation: " + ", ".join(unknown))
    if build_change or dependency_change or shared_contract:
        checks = ["full-reactor", "static-analysis", "compatibility", "security"]
        if dependency_change:
            checks.append("sbom-osv")
        return Plan("full-reactor", tuple(sorted(modules)), tuple(checks), "Shared build, dependency, or runtime contract changes can affect multiple modules.")
    if workflows_only:
        return Plan("workflow-integrity", (), ("actionlint", "actions-lock"), "Workflow/action configuration only; existing test workflows are unchanged.")
    if docs_only:
        return Plan("docs-only", (), ("docs-verify", "links"), "Documentation-only changes do not require unrelated Java suites.")
    if len(modules) > 1:
        return Plan("full-reactor", tuple(sorted(modules)), ("full-reactor", "static-analysis", "compatibility", "security"), "Multiple production modules changed; validate cross-module integration.")
    if not modules:
        return Plan("full-reactor", (), ("full-reactor", "static-analysis", "security"), "No safe module classification was possible.")
    module = next(iter(modules))
    if module == "core":
        return Plan("core-quality", (module,), ("core-verify", "checkstyle", "jacoco", "contracts", "groovy-jsr223"), "Core changes require the complete Core quality contract.")
    if module == "ftp":
        return Plan("module-quality", (module,), ("ftp-verify", "ftp-jacoco-80", "core-contracts"), "FTP changes require module verification and the existing 80% instruction/branch coverage gate.")
    if module == "database":
        return Plan("module-quality", (module,), ("database-verify", "h2-local-db", "core-contracts"), "Database changes require module verification, including H2/local database integration.")
    return Plan("module-quality", (module,), (module + "-verify", "core-contracts"), "Single optional-module change; retain required shared Core/API contracts.")


def changed_paths(base: str, head: str) -> list[str]:
    if not base or not head:
        raise ValueError("Both base and head commit SHAs are required.")
    result = subprocess.run(
        ["git", "diff", "--name-only", "-z", f"{base}...{head}"],
        check=True, capture_output=True,
    )
    return [entry.decode("utf-8", errors="replace") for entry in result.stdout.split(b"\0") if entry]


def write_outputs(plan: Plan, paths: list[str], base: str, head: str) -> None:
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    output = os.environ.get("GITHUB_OUTPUT")
    lines = [
        "## CI change-impact plan",
        "",
        f"- **Base SHA:** `{base or 'unavailable'}`",
        f"- **Head SHA:** `{head or 'unavailable'}`",
        f"- **Changed paths:** {len(paths)}",
        f"- **Validation tier:** `{plan.tier}`",
        f"- **Affected modules:** {', '.join(plan.modules) if plan.modules else 'none identified'}",
        f"- **Planned checks:** {', '.join(plan.checks)}",
        f"- **Reason:** {plan.reason}",
        "",
        "This is a planning report only. Existing validation workflows remain authoritative; no checks are skipped or replaced by this planner.",
        "",
        "### Changed paths",
        *([f"- `{path}`" for path in paths] if paths else ["- unavailable"]),
    ]
    rendered = "\n".join(lines) + "\n"
    if summary:
        with open(summary, "a", encoding="utf-8") as stream:
            stream.write(rendered)
    if output:
        with open(output, "a", encoding="utf-8") as stream:
            stream.write(f"tier={plan.tier}\n")
            stream.write(f"modules={','.join(plan.modules)}\n")
            stream.write(f"checks={','.join(plan.checks)}\n")
            stream.write(f"changed_count={len(paths)}\n")
            stream.write(f"full_reactor={'true' if plan.tier == 'full-reactor' else 'false'}\n")
    print(rendered, end="")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", default=os.environ.get("BASE_SHA", ""))
    parser.add_argument("--head", default=os.environ.get("HEAD_SHA", ""))
    args = parser.parse_args()
    try:
        paths = changed_paths(args.base, args.head)
        plan = classify_paths(paths)
    except (ValueError, subprocess.CalledProcessError) as error:
        print(f"::warning::Could not calculate the diff ({error}); selecting full reactor.", file=sys.stderr)
        paths = []
        plan = Plan("full-reactor", (), ("full-reactor", "static-analysis", "security"), "Diff calculation failed; fail safe.")
    write_outputs(plan, paths, args.base, args.head)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
