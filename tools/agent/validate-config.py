#!/usr/bin/env python3
"""Validate WebHarvest's single-Coordinator ChatGPT browser execution contract."""

from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def fail(message: str) -> None:
    print(f"ERROR: {message}", file=sys.stderr)
    raise SystemExit(1)


def require(path: str, pattern: str, label: str) -> None:
    content = (ROOT / path).read_text(encoding="utf-8")
    if not re.search(pattern, content, re.MULTILINE):
        fail(f"{path} is missing {label}")


def main() -> None:
    profile = (ROOT / ".agent" / "project.yml").read_text(encoding="utf-8")
    expected = (
        (r"^  provider: chatgpt-web$", "execution provider"),
        (r"^  execution_environment: browser-conversation$", "browser execution surface"),
        (r"^  delegation: none$", "disabled Worker delegation"),
        (r"^  max_parallel_workers: 0$", "zero Worker concurrency"),
        (r"^  worker_self_selection: false$", "disabled Worker self-selection"),
        (r"^  background_execution: false$", "disabled background execution"),
        (r"^  repository_write_provider: github-mcp-write$", "write-capable GitHub adapter"),
        (r"^  verification_provider: github-actions$", "GitHub Actions verifier"),
    )
    for pattern, label in expected:
        if not re.search(pattern, profile, re.MULTILINE):
            fail(f".agent/project.yml is missing {label}")

    selection = profile.split("work_selection:", 1)[-1].split("verification:", 1)[0]
    if not re.search(r"^  auto_select_worker_task: false$", selection, re.MULTILINE):
        fail("Worker self-selection must remain disabled")
    if not re.search(r"^  max_parallel_workers: 0$", selection, re.MULTILINE):
        fail("work_selection.max_parallel_workers must be zero")

    require("AGENTS.md", r"[Oo]ne persistent ordinary ChatGPT browser conversation", "browser-only Coordinator rule")
    require("docs/AGENT_SESSION_START.md", r"ordinary ChatGPT browser conversation", "browser session guide")
    require("docs/AGENT_COORDINATOR_MEMORY.md", r"Do not dispatch or create another Worker", "no-Worker memory policy")
    require("docs/AGENT_WORKFLOW.md", r"does not authorize Worker creation", "Coordinator-only dispatch semantics")

    obsolete = (
        ".codex/config.toml",
        "docs/CODEX_AGENT_SETUP.md",
        "tools/agent/create-worktree.sh",
        "tools/agent/test-create-worktree.sh",
    )
    for path in obsolete:
        if (ROOT / path).exists():
            fail(f"obsolete Desktop/CLI Worker artifact remains: {path}")

    print("WebHarvest browser Coordinator OK: one conversation, no Worker/background execution, GitHub write adapter declared, Actions verification.")


if __name__ == "__main__":
    main()
