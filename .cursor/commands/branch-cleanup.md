# Task: Safely and comprehensively clean up WebHarvest branches — locally and on GitHub

## 0. Canonical policy (do not duplicate it)

The source of truth for branch lifecycle and mandatory branch reuse is:

- `AGENTS.md` — **Branch reuse** and **Mandatory session closeout**
- `docs/AGENT_WORKFLOW.md` — §8 (Branch and PR workflow) and §13 (closeout)

This command performs cleanup. It does not replace startup/reuse policy. Agents must reuse an existing matching branch instead of creating parallel `verifyN`, `rebased-final` or `main2` branches.

Apply the same hard constraints during cleanup:

- one bounded task = one branch = one PR, except for a documented dependency stack;
- never overwrite or delete a branch owned by another active session;
- never delete a branch with unverified unique work;
- delete an owned branch after merge only when it is not the base of another active PR;
- record branch ownership before creating or modifying a branch.

## 1. Goal and scope

Repository: `web-harvest/web-harvest`

Perform a comprehensive inventory and safe cleanup of:

- local branches;
- local remote-tracking references (`origin/*`);
- branches hosted on GitHub.

The goal is to remove only branches proven to be unnecessary, merged, or safely superseded, without losing valuable work or breaking dependencies.

**This is an execution task, not just an audit.** Remove branches that are positively classified as safe, verify each removal, and leave the repository in a clean, continuable state. If local repository access, worktree state, ownership or GitHub permissions are unavailable, do not claim that cleanup is complete; report the exact limitation and continue only with safe independent work.

The governing rule is:

> Never delete a reference unless you can demonstrate that doing so loses no unique work and breaks no dependency used by another branch, PR, worktree or active session.

Do not use SourceForge. GitHub `web-harvest/web-harvest` is the only source of truth for remote state.

## 2. Absolute safety rules

1. Never delete `main` or an active release line, especially `2.2.x`.
2. Preserve `master` as read-only when required by `CONTRIBUTING.md`.
3. Preserve `stabilization/comprehensive-cleanup-20261113` while its unique historical report remains relevant.
4. Preserve open-PR heads, open-PR base branches, documented PR stacks and branches used by active work.
5. Never delete a branch owned by another active session or referenced by an active worktree.
6. Never delete a branch containing unique commits that are not reachable from another verified, retained reference.
7. Do not delete a branch merely because it is old, stale, oddly named, apparently duplicated, or associated with a closed or merged PR.
8. Do not use `git reset --hard`, `git clean -fd`, force-push, history rewriting, `git branch -D`, or wildcard deletion.
9. Do not move branches merely to make them easier to delete.
10. Do not delete tags, releases, commits or PRs.
11. Do not create branches as cleanup backups or create new branches just to perform cleanup.
12. Do not change application code, build configuration or repository history as part of this task.
13. Do not delete anything when repository state, ownership, ancestry, PR dependencies or permissions are uncertain.
14. Every deletion must be explicit, recorded and verified.

A branch reference can be removed safely only when its commits remain reachable from retained references or the branch has no unique work. If a commit is unique, first establish its purpose and verified destination. Never assume that unique work can be abandoned.

## 3. Phase I — inventory and preservation

Inspect the local repository before any mutation:

- current branch and HEAD;
- working-tree and index status;
- all local branches and upstreams;
- all worktrees and the branch checked out in each;
- remote URLs and remote-tracking references;
- tags and release references (read-only).

Then inspect GitHub:

- enumerate all branches using pagination until no cursor remains;
- enumerate open, closed and merged PRs;
- record each PR's head and base branch, state, merge commit and current head SHA;
- identify PR stacks and branches that are bases of other open PRs;
- compare candidate branches with their base and retained branches;
- record unique commit counts and changed paths.

Do not use pruning as a substitute for inspection. Do not run `git fetch --prune` or delete remote-tracking references before the remote inventory is recorded.

Create a local inventory/report before any deletion. Do not create backup branches on GitHub.

## 4. Phase II — classify every branch

Assign exactly one classification to each candidate:

- `PROTECTED` — main, release, read-only or explicitly preserved branch;
- `ACTIVE_PR` — head of an open PR;
- `PR_BASE` — base of an open PR;
- `ACTIVE_STACK` — part of a documented or still-used PR stack;
- `MERGED_SAFE` — all commits are reachable from the verified retained target, with no active dependency;
- `CLOSED_SUPERSEDED` — work is demonstrably represented by a retained canonical branch/PR;
- `CLOSED_UNMERGED` — closed without merge; requires unique-work and ownership review;
- `DUPLICATE` — content/commit equivalence is proven, not inferred from the branch name;
- `ORPHAN` — no PR or active dependency is found, and ownership/unique-work checks are complete;
- `UNIQUE_WORK` — contains commits or content not preserved elsewhere;
- `UNKNOWN` — evidence or ownership is insufficient.

A matching filename, similar PR title, stale timestamp or branch naming pattern is not proof of duplication or supersession. Compare actual content, commit ancestry and changed paths.

## 5. Phase III — deletion candidates

Maintain two explicit lists:

**List A — safe to delete**

A branch may enter List A only when all of the following are true:

- ownership is known and belongs to the cleanup task/session, or deletion is otherwise explicitly authorized;
- no open PR uses it as head or base;
- no active PR stack or worktree depends on it;
- no unique commit/content would be lost;
- the verified canonical destination is identified;
- the exact current SHA has been rechecked immediately before deletion.

**List B — preserve / investigate**

Put every protected, active, unique or uncertain branch here. Do not delete List B.

Do not promote a branch from List B to List A merely to meet a cleanup target or reduce branch count.

## 6. Phase IV — execute carefully

For local branches:

- delete only explicitly approved List A branches;
- use `git branch -d <branch>` only;
- if Git refuses because the branch is not fully merged, stop and investigate; never force deletion;
- do not delete the currently checked-out branch or a branch used by any worktree.

For GitHub branches:

- use an explicit per-branch allowlist containing branch name and verified SHA;
- re-check open PR heads/bases, ancestry, ownership and current SHA immediately before each deletion;
- delete one branch at a time and verify the result before continuing;
- never use wildcard or bulk deletion;
- if the branch changed after classification, stop and reclassify it.

Do not delete remote branches owned by another session, even if they look stale or redundant.

## 7. Current repository-specific preservation notes

As of 2026-11-28, preserve these until their stated conditions are met:

- `main`, `2.2.x`, and read-only `master`;
- `stabilization/comprehensive-cleanup-20261113` for its unique historical report;
- PR #403 `maintenance/runtime-lifecycle-integration` and every branch still used by its active dependency stack;
- runtime/plugin lifecycle PR stack #372–#400 until the consolidated #403 merge and post-merge verification establish which intermediate heads are superseded;
- PR #423 and #426 heads while their reviews are open;
- `architecture/plugin-registry-generation-design` until its unique commits, document equivalence and ownership/worktree state are fully resolved.

In particular, never delete `verify2`, `verify3`, `rebased-final`, `main2` or similar branches by name alone. They are prohibited as new naming patterns, not automatic deletion candidates. Classify each existing reference using the full evidence procedure.

## 8. Phase V — verify and report

After each deletion, verify that:

- the exact branch reference is gone;
- no open PR or retained branch was affected;
- no unique commit became unreachable from retained references;
- local worktrees and the working tree remain intact.

Produce a before/after report with:

- branch counts and exact inventories;
- deleted branches with SHA, classification evidence and deletion result;
- retained branches and their classification;
- unresolved ownership/unique-work questions;
- open PRs and dependency stacks;
- local worktree and working-tree status;
- any actions not performed because access or evidence was unavailable.

Do not report a branch as deleted until the remote/local reference has been checked after deletion.

## 9. Stop conditions

Stop destructive work immediately if:

- branch ownership is unknown;
- an open PR, worktree or active session may depend on the branch;
- a candidate has unique commits or unexplained file changes;
- ancestry or destination cannot be proven;
- a local deletion is refused by Git;
- GitHub returns an unexpected SHA/state or a permission error;
- the working tree contains uncommitted changes that could be affected.

Record the blocker and continue only with non-destructive inspection.

## 10. Prevention

Branch proliferation prevention belongs to startup/reuse policy, not this cleanup command. Enforce reuse before creating a branch, as specified by `AGENTS.md` and `docs/AGENT_WORKFLOW.md` §8. Keep implementation, test, CI-fix and rebase iterations on the same owned branch.
