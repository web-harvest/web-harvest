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

## Developer Certificate of Origin

DCO 1.1 applies only to contributions submitted after the pull request that adds this requirement is merged. It is not retroactive.

After that merge date, each commit in this pull request should include:

```text
Signed-off-by: Full Name <email>
```

`Signed-off-by` certifies the contribution under DCO 1.1. For AI-assisted work, the human who reviewed the contribution and submits it signs off. A model, bot or other tool is not the signer.

The complete original DCO 1.1 text from https://developercertificate.org/ follows. It is reproduced without modification:

```text
Developer Certificate of Origin
Version 1.1

Copyright (C) 2004, 2006 The Linux Foundation and its contributors.

Everyone is permitted to copy and distribute verbatim copies of this
license document, but changing it is not allowed.


Developer's Certificate of Origin 1.1

By making a contribution to this project, I certify that:

(a) The contribution was created in whole or in part by me and I
    have the right to submit it under the open source license
    indicated in the file; or

(b) The contribution is based upon previous work that, to the best
    of my knowledge, is covered under an appropriate open source
    license and I have the right under that license to submit that
    work with modifications, whether created in whole or in part
    by me, under the same open source license (unless I am
    permitted to submit under a different license), as indicated
    in the file; or

(c) The contribution was provided directly to me by some other
    person who certified (a), (b) or (c) and I have not modified
    it.

(d) I understand and agree that this project and the contribution
    are public and that a record of the contribution (including all
    personal information I submit with it, including my sign-off) is
    maintained indefinitely and may be redistributed consistent with
    this project or the open source license(s) involved.
```

## Exact head SHA
