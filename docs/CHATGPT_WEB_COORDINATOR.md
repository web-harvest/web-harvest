# WebHarvest ChatGPT Web Coordinator

The supported operating surface is the ordinary ChatGPT browser conversation at https://chatgpt.com/.

Normal input:

```text
PROJECT_REF=https://github.com/web-harvest/web-harvest
```

Continue in the same conversation with short prompts such as `Kontynuuj`. Do not open Desktop, terminal, Codex CLI, Codex Cloud or separate Worker chats.

The current conversation is the sole Coordinator. It selects one bounded canonical Issue at a time, records the claim in GitHub, inspects source/tests, implements the change through a real write-capable GitHub integration, opens/updates the PR, reviews the complete diff and verifies the exact PR head through GitHub Actions.

The specialist perspectives in `AGENT_ROLES.md` (Core, IDE, CI/Build, Quality, Extensions, Documentation) are checklists applied within this one conversation. They are not independent AI agents.

## GitHub write capability

The ordinary ChatGPT GitHub app is read-only. This profile declares `github-mcp-write` as the repository-write provider. The Coordinator must verify that the active conversation actually exposes branch/file/commit/PR write operations. If only read/search functions are available, do a safe read-only audit and stop before claiming/editing. Do not paste credentials or tokens.

## Free-plan boundaries

The browser conversation is prompt-driven and cannot spawn separate Worker chats or continue executing while the user is away. Codex Cloud and ChatGPT Work event-triggered GitHub tasks are not included in this Free-plan workflow. GitHub Actions runs deterministic tests, static analysis, coverage and security checks; it is not an AI model runtime.

This design is intentionally single-agent. True background or parallel AI Workers would require a separately approved execution provider, permissions and billing model.
