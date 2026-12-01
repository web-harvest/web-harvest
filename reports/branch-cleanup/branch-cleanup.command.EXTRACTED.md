# Zadanie: bezpieczne i kompleksowe porządkowanie branchy WebHarvest — lokalnie i na GitHub

## 0. Kanoniczna polityka (nie duplikować)

Źródło prawdy dla cyklu życia branchy i obowiązkowego reuse:

- `AGENTS.md` — sekcje **Branch reuse** i **Mandatory session closeout**
- `docs/AGENT_WORKFLOW.md` — §8 (Branch and PR workflow) oraz §13 (closeout)

Ta komenda **wykonuje porządkowanie**. Nie zastępuje polityki startup/reuse: agent musi już przy starcie sesji reuse’ować istniejący branch zamiast mnożyć `verifyN` / `rebased-final` / `main2`.

Przy cleanup obowiązują te same twarde ograniczenia co w polityce:

- jeden bounded task = jeden branch = jeden PR (stos PR tylko przy udokumentowanej zależności),
- nie usuwać ani nie nadpisywać branchy innych aktywnych sesji,
- nie usuwać branchy z niezweryfikowaną unikalną pracą,
- własny branch po merge wolno usunąć tylko gdy nie jest bazą innego aktywnego PR.

## 1. Cel i zakres

Repozytorium: `web-harvest/web-harvest`

Wykonaj kompleksowe uporządkowanie branchy:
- lokalnych (local branches),
- zdalnych (`origin/*`),
- istniejących na GitHubie.

Celem jest usunięcie branchy rzeczywiście niepotrzebnych, nieaktualnych, scalonych lub zastąpionych innymi zmianami, bez utraty jakiejkolwiek wartościowej pracy.

**To jest zadanie wykonawcze, a nie tylko audyt.** Masz doprowadzić do rzeczywistego usunięcia bezpiecznie zakwalifikowanych branchy, zweryfikować wynik i pozostawić repozytorium w uporządkowanym stanie.

Obowiązuje nadrzędna zasada:

> Nie usuwaj niczego, jeśli nie potrafisz wykazać, że usunięcie nie spowoduje utraty unikalnej pracy ani nie naruszy zależności innych branchy, PR lub aktywnych prac.

Nie używaj SourceForge. GitHub `web-harvest/web-harvest` jest jedynym źródłem prawdy dla stanu zdalnego.

## 2. Bezwzględne zasady bezpieczeństwa

1. **Nie usuwaj `main` ani żadnej aktywnej linii release**, w szczególności `2.2.x`.
2. Nie usuwaj branchy będących:
   - headem otwartego PR,
   - base branchem otwartego PR,
   - częścią stosu otwartych PR,
   - podstawą innych aktywnych zmian,
   - źródłem unikalnych commitów, których nie ma w żadnym bezpiecznym, zachowanym branchu,
   - branchem innej aktywnej sesji (worktree / niezamknięta praca).
3. Nie usuwaj branchy tylko dlatego, że:
   - są stare,
   - nie były ostatnio aktualizowane,
   - mają nietypową nazwę,
   - wyglądają na duplikaty,
   - ich PR został zamknięty,
   - ich PR został scalony.
4. Nie wykonuj `git reset --hard`, `git clean -fd`, force push ani przepisywania historii.
5. Nie przesuwaj branchy tylko po to, aby ułatwić ich usunięcie.
6. Nie usuwaj tagów, release'ów, commitów ani PR.
7. Nie twórz nowych branchy w celu wykonania porządkowania.
8. Nie zmieniaj kodu aplikacji, konfiguracji buildów ani historii repozytorium.
9. Nie wykonuj usunięcia, jeżeli nie masz pewności co do stanu repozytorium lub uprawnień.
10. Każde usunięcie musi być jawne, odnotowane i zweryfikowane.

**Ważne:** usunięcie referencji brancha nie powinno oznaczać utraty commitów, które są osiągalne z innych zachowanych referencji. Jeśli commit jest unikalny, najpierw ustal jego znaczenie i miejsce docelowe. Nie zakładaj, że można go bezpiecznie porzucić.

## 3. Faza I — inwentaryzacja i zabezpieczenie

Najpierw sprawdź lokalny stan, worktrees, remote tracking, potem pobierz pełny stan GitHub z paginacją. Zachowaj raport lokalnie. Nie twórz backup branchy na GitHubie.

## 4–6. Klasyfikacja i listy A/B

Klasyfikuj: PROTECTED, ACTIVE_PR, PR_BASE, ACTIVE_STACK, MERGED_SAFE, CLOSED_SUPERSEDED, CLOSED_UNMERGED, DUPLICATE, ORPHAN, UNIQUE_WORK, UNKNOWN.

Lista A — tylko w pełni bezpieczne do usunięcia. Lista B — zachować / wymaga analizy. Nie usuwaj z listy B.

## 7. Wykonanie

Usuń wyłącznie listę A po ponownej weryfikacji SHA / PR / worktree. Bez force push, bez wildcardów. Zweryfikuj po każdym usunięciu.

## 8–12. Specjalne przypadki, zapobieganie, weryfikacja, STOP

Ponownie zweryfikuj historyczne kandydatury. Nie ruszaj stosów runtime/plugin (PR #372–380, #393–400). Przygotuj rekomendacje (w tym auto-delete head branches). Raport przed/po. STOP przy niepewności.

Zapobieganie mnożeniu branchy nie należy do tej komendy — egzekwuj reuse przy starcie sesji zgodnie z `AGENTS.md` i `docs/AGENT_WORKFLOW.md` §8.
