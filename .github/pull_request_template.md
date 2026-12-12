## Issue relationship

Choose one primary tracking issue and use the correct relationship:

- `Closes #123` — this PR completes **all** acceptance criteria of the issue. GitHub will close it when the PR is merged into the default branch.
- `Part of #123` — this PR is one bounded increment. The issue must remain open; list the remaining work in the issue or PR.
- `Related to #123` — supporting/dependent context only. Explain the relationship and identify the primary implementation issue.

Every non-trivial PR must have a primary tracking issue. Create the issue before opening the PR if one does not exist. Do not use `Closes` for partial work, umbrella issues, or issues with unfinished acceptance criteria. For partial work, add a progress comment to the issue with the PR link, exact head SHA, evidence, and remaining acceptance criteria. Use the Development sidebar to add a manual issue link when a non-closing relationship should appear in GitHub's linked-issues view.

## Gate alignment

- Workstream (implementation / quality / security / release engineering / documentation / website):
- Release impact and dependency:
- Is this required for the current release candidate? Why / why not?

## Problem and evidence

## Scope and non-goals

## Implementation

## Compatibility / security risks

## Verification

List exact commands and workflow checks actually run, with results. State what was not run, skipped, pending, or environment-limited.

## Technical self-review

Summarize the diff/call-site/compatibility/security review performed and findings resolved. A self-review is not an independent review.

## Exact head SHA
