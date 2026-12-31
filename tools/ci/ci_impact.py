#!/usr/bin/env python3
"""Fail-closed, machine-readable CI impact classification for WebHarvest."""
from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
from dataclasses import dataclass
from pathlib import PurePosixPath

CHECK_ORDER = (
    "semantic-core", "plugin-spi", "plugin-conformance", "java17", "ftp", "database",
    "ide", "docs", "dependency-inventory", "logging-audit", "osv",
    "workflow-validation", "lockfile",
)
BASE_CHECKS = ("osv", "lockfile")
FULL_CHECKS = CHECK_ORDER
MODULE_PATHS = {
    "webharvest-core": "core",
    "webharvest-plugin-spi": "plugin-spi",
    "webharvest-plugin-conformance": "plugin-conformance",
    "webharvest-ftp": "ftp",
    "webharvest-database": "database", "webharvest-ide": "ide",
    "webharvest-webbrowser": "webbrowser", "webharvest-zip": "zip",
    "webharvest-cli": "cli", "webharvest-mail": "mail",
    "webharvest-selenium": "selenium", "webharvest-swing": "swing",
}
BUILD_FILES = {
    "pom.xml", ".mvn/extensions.xml", ".mvn/maven.config", ".mvn/jvm.config",
    "checkstyle.xml", "javadoc-checkstyle.xml", "spotbugs-include.xml",
    "pmd-ruleset.xml", "maven.config", "mvnw", "mvnw.cmd",
    "BUILD_AND_TEST.md", "CONTRIBUTING.md",
}
DEPENDENCY_NAMES = {
    "pom.xml", "pom.xml.versionsBackup", "dependency-reduced-pom.xml",
    "package-lock.json", "npm-shrinkwrap.json", "yarn.lock", "pnpm-lock.yaml",
}
WORKFLOW_PREFIXES = (".github/workflows/", ".github/actions/")
DOC_PREFIXES = ("docs/", ".agent/", ".agents/", ".cursor/")
ROOT_DOC_FILES = {"README.md", "CHANGELOG.md", "LICENSE", "AGENTS.md", "NOTICE"}
# Classifier and its unit tests do not change Maven bytecode; avoid a full reactor for CI-only edits.
CI_PLANNER_FILES = frozenset({"tools/ci/ci_impact.py", "tools/ci/test_ci_impact.py"})


def _is_docs_path(path: str) -> bool:
    if path.startswith(DOC_PREFIXES) or path in ROOT_DOC_FILES:
        return True
    pure = PurePosixPath(path)
    return len(pure.parts) == 1 and pure.suffix.lower() == ".md"


@dataclass(frozen=True)
class Plan:
    tier: str
    modules: tuple[str, ...]
    checks: tuple[str, ...]
    reason: str


def _ordered_checks(checks) -> tuple[str, ...]:
    selected = set(checks)
    return tuple(name for name in CHECK_ORDER if name in selected)


def _full_plan(reason: str, modules=()) -> Plan:
    return Plan("full-reactor", tuple(sorted(set(modules))), FULL_CHECKS, reason)


def classify_paths(paths: list[str]) -> Plan:
    normalized = sorted({p.replace("\\", "/").removeprefix("./") for p in paths if p})
    if not normalized:
        return _full_plan("No changed paths were available; fail safe to the full validation matrix.")

    modules: set[str] = set()
    unknown: list[str] = []
    docs_change = workflow_change = build_change = dependency_change = shared_contract = False
    ci_planner_change = ide_frontend_change = False

    for path in normalized:
        pure = PurePosixPath(path)
        parts = pure.parts
        if path in BUILD_FILES or path.startswith(".mvn/"):
            build_change = True
        elif path.startswith("tools/ci/"):
            if path in CI_PLANNER_FILES:
                ci_planner_change = True
            else:
                build_change = True
        if pure.name in DEPENDENCY_NAMES or (pure.name.endswith(".lock") and path != ".github/workflows/actions.lock") or path.endswith(".versions"):
            dependency_change = True
        if path.startswith(WORKFLOW_PREFIXES) or path in {".github/dependabot.yml", ".github/pull_request_template.md"}:
            workflow_change = True
        if _is_docs_path(path):
            docs_change = True

        matched = False
        if path.startswith("packages/visual-shared/"):
            modules.add("ide")
            ide_frontend_change = True
            matched = True
        for root, module in MODULE_PATHS.items():
            if parts and parts[0] == root:
                modules.add(module)
                matched = True
                lowered = path.lower()
                if module in {"core", "plugin-spi"} and any(
                    token in lowered for token in ("/api/", "/spi/", "/runtime/", "/plugin/")
                ):
                    shared_contract = True
                if module == "ide" and path.startswith((
                    "webharvest-ide/frontend/",
                    "webharvest-ide/src/main/resources/webapp/",
                )):
                    ide_frontend_change = True
                break

        if matched or path in BUILD_FILES or path.startswith((".mvn/", "tools/ci/")):
            continue
        if path.startswith(WORKFLOW_PREFIXES) or path in {".github/dependabot.yml", ".github/pull_request_template.md"}:
            continue
        if _is_docs_path(path):
            continue
        unknown.append(path)

    if unknown:
        return _full_plan("Unclassified paths require broad validation: " + ", ".join(unknown), modules)
    if build_change or dependency_change or shared_contract:
        return _full_plan("Shared build, dependency, tooling, or runtime/API contract changes can affect multiple modules.", modules)

    checks = set(BASE_CHECKS)
    if workflow_change:
        checks.update(("workflow-validation", "lockfile"))
    if docs_change:
        checks.add("docs")

    if len(modules) > 1:
        checks.add("java17")
        if "core" in modules:
            checks.update(("semantic-core", "ftp"))
        if "plugin-spi" in modules:
            checks.update(("plugin-spi", "plugin-conformance"))
        if "plugin-conformance" in modules:
            checks.add("plugin-conformance")
        if "ftp" in modules:
            checks.add("ftp")
        if "database" in modules or "ide" in modules:
            checks.add("database")
        if "ide" in modules and ide_frontend_change:
            checks.add("ide")
        if docs_change:
            checks.add("docs")
        return Plan("multi-module", tuple(sorted(modules)), _ordered_checks(checks),
                    "Multiple modules changed; run the full reactor and each affected module-specific validation family.")

    if modules:
        module = next(iter(modules))
        if module == "core":
            checks.update(("semantic-core", "java17", "ftp"))
            tier = "core-quality"
        elif module == "plugin-spi":
            checks.update(("plugin-spi", "plugin-conformance", "java17"))
            tier = "module-quality"
        elif module == "plugin-conformance":
            checks.update(("plugin-conformance", "plugin-spi"))
            tier = "module-quality"
        elif module == "ftp":
            checks.update(("ftp", "java17"))
            tier = "module-quality"
        elif module == "database":
            checks.update(("database", "java17"))
            tier = "module-quality"
        elif module == "ide":
            checks.update(("database", "java17"))
            if ide_frontend_change:
                checks.add("ide")
                tier = "ide-quality"
            else:
                tier = "module-quality"
        else:
            # Java 17 full reactor includes WebBrowser, ZIP, CLI, Mail, Selenium and Swing.
            checks.add("java17")
            tier = "module-quality"
        return Plan(tier, tuple(sorted(modules)), _ordered_checks(checks),
                    "Run the affected module family and its shared Core contracts.")

    if workflow_change:
        return Plan("workflow-integrity", (), _ordered_checks(checks),
                    "Workflow/action configuration changes require workflow validation, lockfile verification and OSV.")
    if ci_planner_change:
        return Plan("ci-planner", (), _ordered_checks(checks),
                    "CI path classifier changes are covered by planner unit tests and baseline integrity gates.")
    if docs_change:
        return Plan("docs-only", (), _ordered_checks(checks),
                    "Documentation-only changes require the documentation build and baseline security/integrity gates.")
    return _full_plan("No safe module classification was possible.")


def resolve_event_revisions(event_name: str, pr_base: str = "", pr_head: str = "",
                            group_base: str = "", group_head: str = "",
                            manual_base: str = "", manual_head: str = "") -> tuple[str, str, str]:
    if event_name == "pull_request":
        return pr_base, pr_head, "three-dot"
    if event_name == "merge_group":
        return group_base, group_head, "two-dot"
    if event_name == "workflow_dispatch":
        return manual_base, manual_head, "three-dot"
    return "", "", "invalid"


def valid_sha_pair(base: str, head: str) -> bool:
    return bool(re.fullmatch(r"[0-9a-fA-F]{40}", base or "") and
                re.fullmatch(r"[0-9a-fA-F]{40}", head or ""))


def changed_paths(base: str, head: str, diff_mode: str) -> list[str]:
    if not valid_sha_pair(base, head):
        raise ValueError("Both base and head must be full 40-character commit SHAs.")
    if diff_mode == "three-dot":
        revision = f"{base}...{head}"
    elif diff_mode == "two-dot":
        revision = f"{base}..{head}"
    else:
        raise ValueError(f"Unsupported diff mode: {diff_mode}")
    result = subprocess.run(["git", "diff", "--name-only", "-z", revision],
                            check=True, capture_output=True)
    return [entry.decode("utf-8", errors="replace")
            for entry in result.stdout.split(b"\0") if entry]


def parse_checks(raw: str) -> list[str]:
    value = json.loads(raw)
    if not isinstance(value, list) or not value:
        raise ValueError("Planner checks must be a non-empty JSON array.")
    if any(not isinstance(item, str) for item in value):
        raise ValueError("Planner checks must contain only strings.")
    if len(value) != len(set(value)):
        raise ValueError("Planner checks contain duplicates.")
    unknown = set(value) - set(CHECK_ORDER)
    if unknown:
        raise ValueError("Planner emitted unknown checks: " + ", ".join(sorted(unknown)))
    return value


def write_outputs(plan: Plan, paths: list[str], base: str, head: str,
                  input_valid: bool, fail_safe: bool) -> None:
    output = os.environ.get("GITHUB_OUTPUT")
    if output:
        with open(output, "a", encoding="utf-8") as stream:
            for key, value in (
                ("tier", plan.tier), ("base_sha", base), ("head_sha", head),
                ("input_valid", "true" if input_valid else "false"),
                ("fail_safe", "true" if fail_safe else "false"),
                ("checks", json.dumps(list(plan.checks), separators=(",", ":"))),
                ("modules", json.dumps(list(plan.modules), separators=(",", ":"))),
                ("changed_paths", json.dumps(paths, separators=(",", ":"))),
            ):
                stream.write(f"{key}={value}\n")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    lines = [
        "## CI change-impact classification", "",
        f"- **Event diff:** `{base or 'missing'}` → `{head or 'missing'}`",
        f"- **Validation tier:** `{plan.tier}`",
        f"- **Affected modules:** {', '.join(plan.modules) if plan.modules else 'none identified'}",
        f"- **Selected reusable validations:** {', '.join(plan.checks)}",
        f"- **Input/revision validity:** {'valid' if input_valid else 'INVALID — full matrix selected and gate will fail closed'}",
        f"- **Fail-safe fallback:** {'yes' if fail_safe else 'no'}",
        f"- **Reason:** {plan.reason}", "", "### Changed paths",
        *([f"- `{path}`" for path in paths] if paths else ["- unavailable; full validation selected"]),
    ]
    rendered = "\n".join(lines) + "\n"
    if summary:
        with open(summary, "a", encoding="utf-8") as stream:
            stream.write(rendered)
    print(rendered, end="")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--event", required=True)
    parser.add_argument("--base", default="")
    parser.add_argument("--head", default="")
    parser.add_argument("--diff-mode", default="invalid")
    args = parser.parse_args()
    input_valid = (args.event in {"pull_request", "merge_group", "workflow_dispatch"}
                   and valid_sha_pair(args.base, args.head)
                   and args.diff_mode in {"three-dot", "two-dot"})
    fail_safe = False
    paths: list[str] = []
    if not input_valid:
        plan = _full_plan("Missing/malformed event revisions or unknown event state; full validation selected.")
        fail_safe = True
    else:
        try:
            paths = changed_paths(args.base, args.head, args.diff_mode)
            plan = classify_paths(paths)
            if plan.tier == "full-reactor" and not paths:
                fail_safe = True
        except (ValueError, subprocess.CalledProcessError, OSError) as error:
            plan = _full_plan(f"Diff calculation failed ({error}); full validation selected.")
            fail_safe = True
            input_valid = False
    parse_checks(json.dumps(list(plan.checks)))
    write_outputs(plan, paths, args.base, args.head, input_valid, fail_safe)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
