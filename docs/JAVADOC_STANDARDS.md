# Java Javadoc standard

This standard applies to production Java source in every Maven module. Javadoc is part of the source-level API contract: it tells callers what a type or operation guarantees, what it may change, and how callers should handle its outcomes.

The historical [`AbstractRegistry`](../webharvest-core/src/main/java/org/webharvest/AbstractRegistry.java) is a useful example of the style to retain: a concise class-purpose description, links to related API types, and `{@inheritDoc}` on methods whose contract is already defined by an interface. Its generic type parameters now also have explicit descriptions.

## 1. Required documentation

Every public or protected production API element must have useful Javadoc:

- **Types:** one-sentence purpose, responsibility and relevant relationships to other API types. Explain generic type parameters with `@param <T>`. Use `@see` or `{@link ...}` when a related contract helps the reader.
- **Methods and constructors:** describe the observable contract, not a line-by-line account of the implementation. Document every parameter with `@param`; every non-void result with `@return`; and declared or contractually meaningful exceptions with `@throws`.
- **Fields and enum constants:** explain the meaning and valid interpretation of the value. Do not merely repeat the identifier.
- **Overrides and interface implementations:** use `{@inheritDoc}` when the inherited contract is complete and unchanged. Add prose when the implementation narrows, extends or otherwise qualifies that contract. Do not copy an interface contract into every implementation.

A comment that only repeats a method name, says “gets the value”, or lists a parameter without explaining its meaning is not sufficient.

## 2. What a useful contract should explain

Document the details that a caller cannot safely infer from a method signature:

- accepted values, units, defaults and normalization;
- null, empty, missing, duplicate and boundary-value behavior;
- ordering, matching and comparison rules;
- return values and whether returned collections or objects are mutable or live views;
- side effects, resource ownership, cleanup and failure behavior;
- thread-safety, confinement and lifecycle constraints, but only when verified;
- compatibility guarantees, deprecation and migration requirements.

Be precise. Do not promise thread safety, immutability, automatic cleanup, retries, atomicity or behavior that the code and tests do not establish. Describe current behavior separately from future design intentions.

## 3. Links, examples and markup

Use standard Javadoc tags:

- `{@code ...}` for identifiers, values, short expressions and XML/CLI tokens;
- `{@link Type}` or `{@link Type#method(...)}` for resolvable API references;
- `<pre>{@code ...}</pre>` for multiline Java, XML, command or configuration examples;
- `@since` when the API introduction version is known and useful;
- `@deprecated` with a reason and a replacement or migration path when one exists.

Escape HTML-sensitive characters in prose and examples, close HTML tags correctly, and use heading levels that follow the generated Javadoc page hierarchy. Links must resolve in the generated Javadoc. Do not invent types, methods, versions or replacement APIs to make documentation look complete.

The project does not require historical CVS/SVN tags such as `@version %I%, %G%` or an author tag on every type. Retain existing accurate attribution, copyright and license notices.

## 4. Private implementation details

Private methods and fields do not need routine Javadoc. Document a private implementation detail when it protects a non-obvious invariant, concurrency rule, security boundary, resource-lifecycle condition or algorithmic constraint that would otherwise be easy to break. Prefer a short inline comment at the invariant's point of use when that is clearer than API Javadoc.

Package-level `package-info.java` documentation is encouraged where a package has a coherent purpose or package-wide contract. It should explain the package, not repeat every class description. New public API packages should normally add it; existing package-documentation debt is tracked separately and is not bulk-rewritten as part of an unrelated change.

## 5. Enforcement

Two distinct Javadoc checks are used:

1. **Javadoc generation and doclint:** the Maven Javadoc plugin generates the eight module Javadoc JARs. Fatal doclint errors fail the build. Non-fatal doclet warnings remain visible and are tracked in [Issue #291](https://github.com/web-harvest/web-harvest/issues/291); `failOnWarnings` is not enabled until the existing warning baseline has been remediated and reviewed.
2. **Changed production API Checkstyle gate:** the Java 17 reactor workflow runs `tools/ci/check_javadoc_changes.sh` against the pull request base. The dedicated strict ruleset checks changed production Java files for public/protected type, method, constructor, field and enum documentation, required tags and Javadoc structure. A violation fails the pull request. The repository-wide Checkstyle report remains available for legacy diagnostics; this targeted gate does not turn unrelated historical style warnings into failures.

Run the same gate locally from the repository root:

```bash
git fetch origin main
bash tools/ci/check_javadoc_changes.sh origin/main
```

For a local branch based on a specific commit, pass that base SHA instead. The gate checks changed production Java files only; test sources, generated sources and untouched legacy files are not treated as newly introduced API changes.

A source change is not complete until its Javadoc gate and the normal module/reactor verification pass on the exact commit.
