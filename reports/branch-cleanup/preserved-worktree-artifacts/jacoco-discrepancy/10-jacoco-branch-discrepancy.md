# 10 — JaCoCo 2-branch discrepancy (3758 → 3756)

**Verdict:** Historical `3758/4697` (80.01%) is **not reproducible** from a clean Core `verify` on the same production/test Java tree. Clean reproductions at both the Gate C commit and the merge commit consistently yield **`3756/4697` (79.9659%)** and fail the 80% branch gate. The integration candidate is **not** eligible for another verification attempt that expects a pass without further work.

**Classification:** **E** (historical baseline inaccurate / not reproducible), with supporting **C** (different JaCoCo execution inputs — appended multi-session `.exec`) and secondary **D** (which `ScraperSessionImpl` illegal-state branches are hit varies across clean runs; bundle total stays 3756).

Not **A** (no production/test source regression). Not **B** for Core Java / JaCoCo-relevant POM (identical across compared tips).

Date: 2026-11-13  
Worktree for this report: `/Users/robertbala/src/web-harvest-option-b-integration-wt` @ `3859aac`  
Coordinator checkout preserved: `/Users/robertbala/src/web-harvest-git` on `2.2.x`  
No push. No production/test/JaCoCo config changes.

---

## 1. Source trees — proven identical for Core Java

### Historical campaign commit that produced `3758/4697`

| Item | Value |
|------|-------|
| Commit | `66caefdd7bcabd4092154c9500a104b76bd83cf9` |
| Message | `test(core): close Gate C JaCoCo branch gap to 80%` |
| Evidence summaries | `reports/stabilization/evidence/13-jacoco-final.summary.txt`, `03-core-quality.md` |
| Preserved XML | `web-harvest-stabilization-wt/webharvest-core/target/jacoco-report/jacoco.xml` → **3758/4697** |

Later docs-only commits (`19fc357` … `a3b2977`) did **not** change Core Java or JaCoCo-relevant POMs.

### Compared tips

| Label | Commit SHA | Full tree SHA | `webharvest-core/src/main/java` tree | `webharvest-core/src/test` tree | root `pom.xml` blob | `webharvest-core/pom.xml` blob |
|-------|------------|---------------|--------------------------------------|---------------------------------|---------------------|--------------------------------|
| Gate C tests (3758 claimed) | `66caefdd7bcabd4092154c9500a104b76bd83cf9` | `177f631bd49ebc5e495bf654e8a432046378f081` | `1892fd038bc81e874e97b463d3b96b799205d229` | `fea2557b19608b4a0ef1b14ca789b71f0785e2b2` | `fda0d601ce7f3eb279b7922bc2d517029eff336b` | `065c3e0cf6bdbb79309e8ca444b5a680aa3c25a3` |
| Campaign tip | `a3b2977b26e42cf69b792898211aab77c82a6284` | `bd1de0f855635b9a5ad8072c36513026b0093d3e` | *same* | *same* | *same* | *same* |
| Merge (integration verify) | `66343080f381eb6dc90c5054740e69bf7f3f6139` | `bd1de0f855635b9a5ad8072c36513026b0093d3e` | *same* | *same* | *same* | *same* |
| Local tip with reports | `3859aacd4392c02795451b6fd09077a363cd9010` | `d2276e30468b0c7e29658db70005cbc8e956d3bb` | *same* | *same* | *same* | *same* |

Proof artifacts:

- `evidence/jacoco-discrepancy/commits-trees.txt`
- Per-file blob hashes (296 production + 352 test Java files), identical for `66caefd` vs `6634308`:
  - `evidence/jacoco-discrepancy/prod-java-blob-hashes.txt` (sha256 `042c92bb…`)
  - `evidence/jacoco-discrepancy/test-java-blob-hashes.txt` (sha256 `32ae609d…`)

`a3b2977^{tree}` **equals** `6634308^{tree}` (`bd1de0f…`).  
`3859aac` differs only in docs/report files under the full tree; Core Java + both POMs above are unchanged.

---

## 2. JaCoCo execution data comparison

### Toolchain (same for historical and reproduction)

| Item | Value |
|------|-------|
| JDK | OpenJDK **11.0.28** (Homebrew) |
| Maven | **3.9.11** |
| JaCoCo plugin / agent | **0.8.13** (`pom.xml` `jacoco-maven-plugin`) |
| Dest file | `${project.build.directory}/jacoco.exec` |
| Report dir | `${project.build.directory}/jacoco-report` |
| Append | **default `true`** (not overridden in POM) |
| Command | `mvn --batch-mode --no-transfer-progress -pl webharvest-core -am verify` (repro used `clean verify`) |

### Preserved `.exec` / XML

| Run | Path | `.exec` size | XML sessions | BRANCH covered/missed/total |
|-----|------|--------------|--------------|------------------------------|
| Historical campaign | `…/web-harvest-stabilization-wt/webharvest-core/target/` | **3 800 148** | **18** | **3758 / 939 / 4697** |
| Integration verify | `…/web-harvest-option-b-integration-wt/webharvest-core/target/` | **637 562** | **2** | **3756 / 941 / 4697** |

Class files for the two affected types are **byte-identical** across those worktrees (SHA-256 prefixes `e2427a19…` / `eeebd5f4…`).

Campaign `sessioninfo` timestamps span **2026-11-13 21:34–22:06** (many focused/partial runs + final verify). Integration has **exactly two** sessions (Surefire + Failsafe) at **22:51**.

That is the smoking gun for **C**: the campaign report was generated from an **appended** `jacoco.exec`, not a single clean verify.

Bundle counter excerpts: `evidence/jacoco-discrepancy/xml-excerpts.txt`.

---

## 3. Exact missing branches

Method-level diff (historical campaign XML vs integration XML) shows **exactly two** methods with BRANCH delta, net **−2 covered**:

### Branch 1 — XPath schema `startsWith("v:")` false side

| Field | Value |
|-------|-------|
| Class | `org.webharvest.plugin.core.XPathPlugin$XPathPluginConfigurationSchema` |
| Method | `validate(PluginConfiguration)V` (report line **502**) |
| Source | `XPathPlugin.java` **line 514**: `if (key.startsWith("v:"))` |
| Campaign | method BRANCH missed/covered **(1, 9)**; line 514 **mb=0, cb=2** |
| Integration | method BRANCH **(2, 8)**; line 514 **mb=1, cb=1** |
| Meaning | Campaign exercised **both** sides of `startsWith("v:")`. Integration exercised only **one** side (the `true` / `v:` hit). |

Responsible source:

```java
for (String key : configuration.getAllProperties().keySet()) {
    if (key.startsWith("v:")) {   // line 514 — 2 branches
        return;
    }
}
```

Committed Gate C tests (`GateCStabilizationResidualBatch2ContractTest`) call validate with:

- empty properties → loop never enters `startsWith`;
- only `v:doc` → `true` only;
- `v:doc` + blank `expression` → `DefaultPluginConfiguration` `HashMap` key order is stably **`[v:doc, expression]`** on this JDK, so `startsWith` returns on the first key and the **`false` side is never taken**.

Focused 3-test Jacoco probe confirmed line 514 remains **mb=1, cb=1**. Therefore the campaign’s coverage of the false side did **not** come from the committed suite alone; it required **extra prior execution data** in the appended `.exec`.

### Branch 2 — `markRunning` illegal status

| Field | Value |
|-------|-------|
| Class | `org.webharvest.runtime.session.ScraperSessionImpl` |
| Method | `markRunning(DynamicScopeContext)V` (report line **250**) |
| Source | `ScraperSessionImpl.java` **line 253**: `if (status != SessionStatus.PENDING)` |
| Campaign | method BRANCH **(1, 3)**; line 253 **mb=0, cb=2**; line 254 throw instructions **covered** |
| Integration | method BRANCH **(2, 2)**; line 253 **mb=1, cb=1**; line 254 throw **missed** |
| Meaning | Campaign hit the **non-PENDING** path (`IllegalStateException`). Integration did not. |

There is **no** committed unit test that intentionally calls `markRunning` from a non-`PENDING` state. Coverage of that branch is incidental / environment-order dependent (see §4).

Related (compensating) branch observed across clean runs, **not** part of the historical 3758↔3756 pair:

- `markCompleted` line **271** (`status != RUNNING`) flips between fully covered and half-covered across clean runs, often opposite to line 253, keeping the **bundle total at 3756**.

---

## 4. Reproduction (clean worktrees, repeated)

Worktrees (detached):

- `/Users/robertbala/src/web-harvest-jacoco-repro-66caefd` @ `66caefd`
- `/Users/robertbala/src/web-harvest-jacoco-repro-6634308` @ `6634308`

Command (both SHAs, twice each):

```bash
rm -rf webharvest-core/target target
mvn --batch-mode --no-transfer-progress -pl webharvest-core -am clean verify
```

| Commit | Run | Sessions | BRANCH | Gate | Notes on lines 514 / 253 / 271 |
|--------|-----|----------|--------|------|--------------------------------|
| `66caefd` | 1 | 2 | **3756/4697** | FAIL | 514: 1/1; 253: **0/2**; 271: 1/1 |
| `66caefd` | 2 | 2 | **3756/4697** | FAIL | 514: 1/1; 253: 1/1 |
| `6634308` | 1 | 2 | **3756/4697** | FAIL | 514: 1/1; 253: 1/1; 271: **0/2** |
| `6634308` | 2 | 2 | **3756/4697** | FAIL | 514: 1/1; 253: **0/2**; 271: 1/1 |

Logs: `/tmp/jacoco-repro-66caefd-r{1,2}.log`, `/tmp/jacoco-repro-6634308-r{1,2}.log`  
Summary: `evidence/jacoco-discrepancy/reproduction-summary.txt`

Observations:

1. **Never** reproduced `3758` under `clean verify`.
2. XPath line 514 **systematically** stays half-covered with the committed suite.
3. `ScraperSessionImpl` illegal-state branches **move between runs** (nondeterminism **D**) but the **bundle covered count remains 3756**.
4. Historical integration XML matches a clean 2-session profile; historical campaign XML does not (18 sessions, ~6× `.exec` size).

---

## 5. Cause classification

| Code | Applies? | Evidence |
|------|----------|----------|
| A Actual source/test regression | **No** | Identical `main/java` + `test` trees and POM blobs for Gate C → merge |
| B Different source tree / effective build config | **No** (for Core/JaCoCo) | Same trees/POMs; merge tree == campaign tip tree |
| C Different JaCoCo inputs | **Yes (supporting)** | Campaign `.exec` 18 sessions / 3.8 MB vs clean/integ 2 sessions / ~0.64 MB; default append |
| D Nondeterministic execution | **Yes (secondary)** | Lines 253/271 flip across clean runs; total stable at 3756 |
| E Historical baseline inaccurate / not reproducible | **Yes (primary)** | Clean `66caefd` cannot reach 3758; claimed 80.01% came from polluted exec |
| F Unexplained | **No** | Diff localized to two methods; mechanism identified |

**Two-branch delta explained:**

1. **+1 historical only:** `XPathPlugin.java:514` false branch — present in appended campaign exec; unreachable with committed tests given stable `HashMap` key order `[v:doc, expression]`.
2. **+1 historical only (in the camp↔integ pair):** `ScraperSessionImpl.java:253` non-`PENDING` branch — covered in campaign exec; absent in the integration run (and often absent in clean runs, with compensation on `markCompleted`).

---

## 6. Gate / eligibility

| Question | Answer |
|----------|--------|
| Is the 80% branch gate reproducibly met? | **No.** Clean verify → **3756/4697 = 79.9659%** (JaCoCo check reports **0.79 &lt; 0.80**). |
| Is the integration candidate eligible for another verification attempt expecting PASS? | **No**, not without changing tests/code or accepting a lowered threshold (both out of scope here). Same tree + clean verify will fail again. |
| Was integration STOP correct? | **Yes.** |

---

## Evidence index

| Artifact | Location |
|----------|----------|
| This report | `reports/stabilization/10-jacoco-branch-discrepancy.md` |
| Commit/tree table | `evidence/jacoco-discrepancy/commits-trees.txt` |
| Prod/test blob hashes | `evidence/jacoco-discrepancy/prod-java-blob-hashes.txt`, `test-java-blob-hashes.txt` |
| XML excerpts | `evidence/jacoco-discrepancy/xml-excerpts.txt` |
| Reproduction summary | `evidence/jacoco-discrepancy/reproduction-summary.txt` |
| Prior campaign parse | `evidence/13-jacoco-final.summary.txt` (`3758`) |
| Prior merge parse | `evidence/14-jacoco-merge.summary.txt` (`3756`) |
| Option B STOP report | `reports/stabilization/09-option-b-integration.md` |
