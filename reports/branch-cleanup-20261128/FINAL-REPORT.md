# Branch cleanup — final report (historical snapshot, 2026-11-28)

This report records the 2026-11-28 cleanup only. The later 2026-12-01 audit and its 45 remote deletions are documented under `reports/branch-cleanup/`; do not treat these historical counts as current repository totals.

Date: 2026-11-28  
Repo: `web-harvest/web-harvest`  
Primary checkout: local `2.2.x` checkout (local filesystem path intentionally omitted), HEAD `1ad20f84e03206a5e1be2d7a93f0098684d43004`

## Summary metrics

| Metryka | Przed | Po | Różnica |
|---|---:|---:|---:|
| Lokalne branche | 29 | 12 | −17 |
| Zdalne branche (GitHub heads) | 224 | 77 | −147 |
| Branche scalonych PR pozostawione | 148* | 1 (`build/shaded-class-origin-audit` UNIQUE_WORK) | — |
| Branche zamkniętych niescalonych PR | 31 | 31 | 0 (świadomie) |
| Orphan branches | 11 | 11 | 0 (świadomie) |
| Branche chronione / release / worktree | 3+worktrees | bez zmian | 0 |
| Branche otwartych PR (heads) | 29 | 29 | 0 |

\*147 MERGED_SAFE + 1 UNIQUE_WORK z historią merged PR.

## Usunięcia

- **Lokalne usunięte:** 17 (tip był ancestorem `origin/main`; nie worktree; nie bieżący branch). Lista: `deleted-local.tsv`
- **Zdalne usunięte:** 147 (MERGED_SAFE: SHA = head ostatniego scalonego PR, nie open head/base, nie worktree). Lista: `deleted-remote.tsv`
- **Pominięte / lista B:** CLOSED_UNMERGED (31), ORPHAN (11), ACTIVE_PR (29), PR_BASE (2), PROTECTED (3), UNIQUE_WORK (1), lokalne z unikalnymi commitami vs `main`

## Potwierdzenia bezpieczeństwa

- `main` i `2.2.x` nienaruszone i obecne na GitHubie
- Wszystkie 29 otwartych PR zachowały head i base (brak missing refs)
- Stosy runtime (#372–380, #393–400) i powiązane bazy nietknięte
- Żaden usunięty branch nie wrócił na `ls-remote`
- Brak force push / reset / rewrite historii
- Working tree: nadal na `2.2.x`; tylko untracked (`.cursor/`, `reports/`, tmp…); bez stash/reset

## Lista B — zachowane (skrót powodów)

| Kategoria | Liczba | Powód |
|---|---:|---|
| ACTIVE_PR | 29 | head otwartego PR |
| PR_BASE | 2 | `runtime/scraping-aware-listener-snapshot-main`, `runtime/scraping-scope-failure-safe` |
| PROTECTED | 3 | `main`, `2.2.x`, worktree `stabilization/comprehensive-cleanup-20261113` |
| UNIQUE_WORK | 1 | `build/shaded-class-origin-audit` — SHA ≠ head merged PR #336 |
| CLOSED_UNMERGED | 31 | brak dowodu supersession → zachowane |
| ORPHAN | 11 | brak PR association → zachowane |
| Lokalne z unique commits | 5 | `ci/bootstrap`, `implementation/issue-63-…`, `maintenance/issue-77-…`, `project/public-launch-readiness`, `stabilization/ts-validation-25-26-27` (+ worktree/protected) |

Pełna klasyfikacja: `classification.tsv`

## Cursor prompts — naprawa

Dodano: `.cursor/commands/branch-cleanup.md`  
Wcześniej brakowało całego `.cursor/`, więc project commands nie mogły się pojawić.

## Zapobieganie ponownemu bałaganowi

1. **Włączyć** GitHub setting `Automatically delete head branches` (`delete_branch_on_merge` jest obecnie `false`).  
   Uwaga: przy stacked PR usuwanie head po merge bazy może psuć stos — merdżować od dołu stosu albo tymczasowo wyłączać dla stacków.
2. Model branchy: `main` + jawne release (`2.2.x`) + krótkotrwałe branche per PR.
3. Zasady agentów: nie tworzyć `verify2`/`verify3`/`rebased-final`/`main2`; kontynuować ten sam branch; po merge usuwać head jeśli nie jest bazą innej aktywnej pracy.
4. Nie zmieniono ustawień repozytorium w tej sesji (tylko rekomendacja).

## Artefakty

Katalog: `reports/branch-cleanup-20261128/`

- `list-a-merged-safe.tsv` / `list-a-enriched.tsv` / `list-a-local.tsv`
- `deleted-remote.tsv` / `deleted-local.tsv`
- `classification.tsv`
- `prs-open.tsv` / `prs-merged.tsv` / `prs-closed-unmerged.tsv`
- `github-branches.tsv` (przed) / `github-branches-after.tsv` (po)
