# Stage 1 acceptance traceability (Issue #11 matrix)

This document maps each acceptance item from [Issue #11](https://github.com/web-harvest/web-harvest/issues/11) to automated tests on current `main`, or records an explicit **GAP** / **DOCUMENTED LIMITATION**. It supports the maintainer GO evidence pack for [#812](https://github.com/web-harvest/web-harvest/issues/812). Governing product decisions: [Issue #1 maintainer team decision (2026-12-31)](https://github.com/web-harvest/web-harvest/issues/1#issuecomment-8258507660).

**Evidence branch:** `cursor/stage1-acceptance-traceability-08e2` (PR #821). **Independent security review (Tymon):** GO WITH CONDITIONS on traceability matrix — 49 rows (38 strong, 11 weak, 0 missing). Hard conditions S3/S5/S9 addressed in the follow-up commit on this branch.

**Architecture note (Issue #11 artifact #3):** `org.webharvest.semantic` package Javadoc ([`package-info.java`](../../webharvest-core/src/main/java/org/webharvest/semantic/package-info.java)), [STAGE1_CONTRACT.md](./STAGE1_CONTRACT.md), and [README.md](./README.md).

**Symbols:** **MAPPED** = automated test exists; **GAP** = no test (maintainer decision or follow-up); **LIMITATION** = intentional non-promise documented in contract/Javadoc.

---

## How to run

Prerequisite (local reactor): install SPI once:

```bash
mvn -pl webharvest-plugin-spi install -DskipTests
```

### Primary acceptance bundle (run for this traceability pass)

```bash
mvn -pl webharvest-core -Dtest='SemanticModelTest,SemanticModelLimitsAndInspectionTest,PluginDescriptorIndexTest,StructuralValidationTest,StructuralValidationAdversarialTest,SemanticXmlAnalyzerLexicalHandlerTest,SemanticXmlAnalyzerSecurityFeatureTest,Stage1AcceptanceTraceabilityGapTest' test
```

**Local result:** exit 0 for the primary bundle after security-review hardening (see PR #821 head SHA in CI section).

### Broader Stage 1 regression (optional)

```bash
mvn -pl webharvest-core -Dtest='org.webharvest.semantic.*Test,org.webharvest.semantic.internal.*Test' test
```

### CI reference

Verified on PR [#821](https://github.com/web-harvest/web-harvest/pull/821) (exact head SHA in PR description) — exemplar green run [53000622873](https://github.com/web-harvest/web-harvest/actions/runs/53000622873): **12 success, 14 skipped, 0 failed**. Security-hardening code: `828ce940` / `3bca9145` (run [52999203176](https://github.com/web-harvest/web-harvest/actions/runs/52999203176)). Initial traceability: `507bb7cc` / run `52993531313`.

---

## Summary counts

| Status | Count (matrix rows below) |
| --- | --- |
| MAPPED | 48 |
| GAP (process / follow-up) | 2 |
| DOCUMENTED LIMITATION | 3 |

**Traceability outcome:** 48/53 acceptance rows have direct automated mapping; remaining rows are explicit process gaps or documented contractual limits—not silent holes.

---

## API and independence

| # | Acceptance item | Test | Command (subset) | Status |
| --- | --- | --- | --- | --- |
| A1 | Load, inspect, validate without IDE / browser / gateway | All `webharvest-core` semantic tests; module has no `webharvest-ide` dependency | Primary bundle | **LIMITATION** — negative absence proven by module boundary, not a servlet-negative test |
| A2 | Public API: valid input | `SemanticModelTest#preservesOrderedMixedContentAndLexicalNodes` | Primary bundle | MAPPED |
| A3 | Public API: malformed input | `SemanticModelLimitsAndInspectionTest#malformedXml_reportsParseErrorAndNoDocument` | Primary bundle | MAPPED |
| A4 | Public API: origin handling | `SemanticModelTest#preservesOrderedMixedContentAndLexicalNodes`, `SourceOriginBranchContractTest#unknownFactoryAndEquality` | Primary + `SourceOriginBranchContractTest` | MAPPED |
| A5 | inspect and validateStructural share ordered representation | `StructuralValidationTest#inspectAndValidateStructuralShareSameDocumentInstance` | Primary bundle | MAPPED |
| A6 | Stable paths across repeated loads | `SemanticModelTest#createsDeterministicElementPaths` | Primary bundle | MAPPED |
| A7 | No `nanoTime` IDs | `SemanticModelTest#createsDeterministicElementPaths`; no `nanoTime` in `org.webharvest.semantic` production sources | Primary bundle + source | MAPPED |
| A8 | No `PluginConfigurationTree` as Stage 1 load/inspect authority | `SemanticModel#load` uses `SemanticXmlAnalyzer` only; PCT appears only in `GenerationBoundConfigLoader` (execution bridge) | Source inspection | **LIMITATION** — see package-info; no ArchUnit test |
| A9 | Retain original XML and origin on load | `SemanticModelTest#preservesOrderedMixedContentAndLexicalNodes`, `SemanticModelLimitsAndInspectionTest#nullInput_reportsInvalidInputAndNoDocument` | Primary bundle | MAPPED |

---

## Plugin resolution

| # | Acceptance item | Test | Command (subset) | Status |
| --- | --- | --- | --- | --- |
| P1 | Exact namespace + localName | `PluginDescriptorIndexTest#resolvesExactNamespaceAndLocalName` | Primary bundle | MAPPED |
| P2 | Unknown element | `PluginDescriptorIndexTest#unknownElementWithoutCandidates`, `StructuralValidationTest#unknownElementEmitsError` | Primary bundle | MAPPED |
| P3 | Wrong namespace ⇒ UNKNOWN + mismatch | `PluginDescriptorIndexTest#wrongNamespaceYieldsUnknownWithMismatchCandidates`, `StructuralValidationTest#namespaceMismatchEmitsUnknownPlusWarning` | Primary bundle | MAPPED |
| P4 | Explicit alias match | `PluginDescriptorIndexTest#coreDefaultsCanonicalizeLegacyAliasesAndEmptyNamespace`, `StructuralValidationAdversarialTest#explicitElementAlias_resolves_andRejectedNonAliasStaysUnknown` | Primary bundle | MAPPED |
| P5 | Non-alias rejection | `PluginDescriptorIndexTest#rejectedNonAliasNamespaceDoesNotMapToCore10` | Primary bundle | MAPPED |
| P6 | Duplicate descriptor ⇒ AMBIGUOUS | `PluginDescriptorIndexTest#duplicateDescriptorsAreAmbiguousNeverSilentPick`, `StructuralValidationTest#ambiguousElementViaSyntheticIndex` | Primary bundle | MAPPED |
| P7 | `database` vs `db` not conflated | `PluginDescriptorIndexTest#databaseVersusDbAreNotConflated`, `StructuralValidationAdversarialTest#explicitElementAlias_resolves_andRejectedNonAliasStaysUnknown` | Primary bundle | MAPPED |
| P8 | Known descriptor vs runtime availability | `PluginDescriptorIndexTest#resolvedButRuntimeUnavailableViaInjectablePredicate`, `StructuralValidationTest#runtimeUnavailableWarningWhenResolved` | Primary bundle | MAPPED |
| P9 | UNAVAILABLE_OPTIONAL with profile evidence | `PluginDescriptorIndexTest#unavailableOptionalOnlyWhenProfileMatchesAndClassAbsent`, `StructuralValidationAdversarialTest#unavailableOptional_emitsDiagnosticFromValidateStructural` | Primary bundle | MAPPED |
| P10 | Resolution deterministic | `PluginDescriptorIndexTest#resolveIsDeterministicAcrossRepeatedCalls` | Primary bundle | MAPPED |

---

## XML fidelity

| # | Acceptance item | Test | Command (subset) | Status |
| --- | --- | --- | --- | --- |
| F1 | Ordered siblings / nesting | `SemanticModelTest#preservesOrderedMixedContentAndLexicalNodes` | Primary bundle | MAPPED |
| F2 | Ordered attributes (parser order) | `SemanticModelTest#preservesOrderedMixedContentAndLexicalNodes` | Primary bundle | MAPPED |
| F3 | Whitespace preserved (no trim) | `SemanticModelLimitsAndInspectionTest#preservesExactElementTextWhitespaceWithoutTrimming` | Primary bundle | MAPPED |
| F4 | Mixed text/element sequence | `SemanticModelTest#preservesOrderedMixedContentAndLexicalNodes` | Primary bundle | MAPPED |
| F5 | CDATA | `SemanticModelLimitsAndInspectionTest#assertsCdataContentValue` | Primary bundle | MAPPED |
| F6 | Comments | `SemanticModelLimitsAndInspectionTest#assertsCommentContentValue`, `SemanticXmlAnalyzerResidualBranchContractTest#commentsAreRetainedOnSuccessfulLoad` | Primary + residual | MAPPED |
| F7 | Processing instructions | `SemanticXmlAnalyzerContentBoundaryBranchContractTest#preservesProcessingInstructionsAndCommentsAroundRootInSourceOrder` | `SemanticXmlAnalyzerContentBoundaryBranchContractTest` | MAPPED |
| F8 | Namespaces, prefixes, URIs | `SemanticModelTest#reportsNamespaceAwareNames`, `SemanticXmlAnalyzerHandlerResidualBranchContractTest#preservesPrefixedElementAndAttributeNames` | Primary + residual | MAPPED |
| F9 | Line/column on successful nodes | Implicit via SAX handler (`SemanticXmlAnalyzer`); element locations non-unknown on load | Source + fidelity tests | **LIMITATION** — attribute locations unavailable per package-info |
| F10 | Malformed XML location on diagnostic | `Stage1AcceptanceTraceabilityGapTest#malformedXml_reportsProviderLineAndColumnOnDiagnostic` | Primary bundle | MAPPED |
| F11 | Deterministic paths (repeated siblings) | `SemanticModelTest#createsDeterministicElementPaths` | Primary bundle | MAPPED |

---

## XML security and limits

| # | Acceptance item | Test | Command (subset) | Status |
| --- | --- | --- | --- | --- |
| S1 | DOCTYPE rejected, no partial graph | `SemanticModelTest#rejectsDoctypeAndDoesNotReturnPartialDocument` | Primary bundle | MAPPED |
| S2 | External general entity blocked | `SemanticModelTest#rejectsExternalEntityWithoutReadingIt` | Primary bundle | MAPPED |
| S3 | External parameter entities disabled | `SemanticModelTest#configuresAndVerifiesTheActiveSaxProviderSecurityFeatures`; `Stage1AcceptanceTraceabilityGapTest#rejectsInternalParameterEntityExpansionWithoutPartialDocument`, `#rejectsExternalParameterEntityWithoutPartialDocument` | Primary bundle | MAPPED |
| S4 | External DTD/schema access blocked | `SemanticModelTest#configuresAndVerifiesTheActiveSaxProviderSecurityFeatures` | Primary bundle | MAPPED |
| S5 | XInclude cannot load external content | `Stage1AcceptanceTraceabilityGapTest#productionSecureReaderDoesNotExpandXInclude` (production `newSecureReader()` + load path); factory fails closed if XInclude cannot be disabled (`SemanticXmlAnalyzer#newSecureReader`) | Primary bundle | MAPPED |
| S6 | Oversized input | `SemanticModelLimitsAndInspectionTest#inputSizeLimit_belowAtAndAboveBoundary` | Primary bundle | MAPPED |
| S7 | Excessive nesting | `SemanticModelLimitsAndInspectionTest` depth cases; `SemanticXmlAnalyzerHandlerResidualBranchContractTest#failsClosedWhenNestingDepthLimitIsExceeded` | Primary + residual | MAPPED |
| S8 | Element / attribute / text limits | `SemanticModelLimitsAndInspectionTest#elementCountLimit_*`, `#attributesPerElementLimit_*`, `#attributeValueSizeLimit_*`; handler branch tests | Primary + `SemanticXmlAnalyzer*BranchContractTest` | MAPPED |
| S9 | Security feature unavailable ⇒ fail-closed init | `SemanticXmlAnalyzerSecurityFeatureTest#loadFailsClosedWhenProviderDoesNotRetainSecureProcessingFeature` (mirrors `newSecureReader()` verification); lexical retention: `SemanticXmlAnalyzerLexicalHandlerTest` | Primary bundle + `SemanticXmlAnalyzerSecurityFeatureTest` | MAPPED |
| S10 | Security/limit/fatal ⇒ no partial graph | `SemanticModelLimitsAndInspectionTest#limitExceeded_neverReturnsPartialDocument`, `#malformedXml_reportsParseErrorAndNoDocument` | Primary bundle | MAPPED |

---

## Structural validation

| # | Acceptance item | Test | Command (subset) | Status |
| --- | --- | --- | --- | --- |
| V1 | Unknown / ambiguous diagnostics | `StructuralValidationTest#unknownElementEmitsError`, `#ambiguousElementViaSyntheticIndex`, `StructuralValidationAdversarialTest#validateStructural_emitsUnknownAndAmbiguousWithStableCodes` | Primary bundle | MAPPED |
| V2 | Required / unknown attributes | `StructuralValidationTest#requiredAndUnknownAttributesWithReliableSchema` | Primary bundle | MAPPED |
| V3 | Parent/child constraints | `StructuralValidationTest#allowedRequiredChildrenAndParentConstraints`, `#qualifiedChildAllowListRejectsSameLocalNameFromAnotherNamespace` | Primary bundle | MAPPED |
| V4 | Body/text constraints | `StructuralValidationTest#disallowedTextAndCdata`, `#bodyPermissionDoesNotAuthorizePluginChildren` | Primary bundle | MAPPED |
| V5 | Typed attribute constraints | `StructuralValidationTest#typedAttributeValuesAcceptValidFormsAndRejectInvalidForms` | Primary bundle | MAPPED |
| V6 | Metadata gaps emit limitations | `StructuralValidationTest#metadataLimitationWhenSchemaMissing`, `#emptyAllowedSubElementsEmitsChildPolicyLimitation`, `StructuralValidationAdversarialTest#metadataLimitation_whenReliableButNoClosedAttributeSet` | Primary bundle | MAPPED |
| V7 | Diagnostics deterministic + paths | `StructuralValidationTest#diagnosticsAreDeterministicAcrossTwoRuns`, `StructuralValidationAdversarialTest#adversarialDiagnostics_areDeterministicAcrossRepeatedRuns` | Primary bundle | MAPPED |
| V8 | Document/root constraints | `PluginDescriptorIndexTest#catalogRootPlacementSurvivesMissingSchemaAndIsValidated`, `GenerationBoundStructuralConfigRootParityTest#structuralConfigRootMatchesCatalogProjection` | Primary + `GenerationBoundStructuralConfigRootParityTest` | MAPPED |
| V9 | Catalog smoke (load + validate) | `StructuralValidationTest#catalogSmokeValidateStructuralDoesNotThrow` (asserts successful `<config/>` load) | Primary bundle | MAPPED |

---

## Issue #11 implementation artifacts (non-test)

| Artifact | Evidence on `main` | Status |
| --- | --- | --- |
| Production code in `webharvest-core` | `org.webharvest.semantic` package | MAPPED |
| Architecture note | `package-info.java`, [STAGE1_CONTRACT.md](./STAGE1_CONTRACT.md) | MAPPED |
| Independent reviewer report | Not produced in this traceability pass | **GAP** — #11 team protocol; blocks **GO**, not **GO WITH CONDITIONS** per maintainer decision on #1 |
| Full implementation report on #11 | This PR body + this document substitute for blocked issue comments (403) | **GAP** — maintainer must paste/acknowledge |

---

## Maintainer recommendation (Issue #11 / #812)

**Recommendation: GO WITH CONDITIONS**

Per [maintainer team decision on #1](https://github.com/web-harvest/web-harvest/issues/1#issuecomment-8258507660), **GO WITH CONDITIONS** is sufficient for Stage 1 closure; richer `inspect` (package 2) and qualified relationship population (package 4) are explicitly deferred until after v2.3.

**Conditions:**

1. **Independent review** — Issue #11 still requires a human independent reviewer who did not implement Stage 1; this traceability work does not satisfy that gate.
2. **Runtime availability** — Stage 1 continues to use the legacy namespace-unaware registry membership probe ([STAGE1_CONTRACT.md](./STAGE1_CONTRACT.md)); qualified admission is planned under #94 slice 3.
3. **Structural metadata** — Qualified child/parent allow-lists remain warning-and-skip until authoritative producers supply `QualifiedName` identities (contract § Qualified relationships).
4. **Default `SemanticModel()`** — Offline/catalog index path remains; execution tools must use generation-bound validation (maintainer decision #1).
5. **Process** — Paste this evidence (or PR link) onto #11; completing #812 does not close #11.

**STOP** is not recommended: automated coverage maps the acceptance matrix with explicit gaps/limitations; security and fidelity fail-closed behavior are tested on the semantic analyzer path.

---

## Related links

- [Stage 1 contract](./STAGE1_CONTRACT.md)
- [Semantic metadata README](./README.md)
- [Cross-application semantic architecture](../CROSS_APPLICATION_SEMANTIC_ARCHITECTURE.md)
- Parent: [Issue #11](https://github.com/web-harvest/web-harvest/issues/11), roadmap [Issue #1](https://github.com/web-harvest/web-harvest/issues/1)