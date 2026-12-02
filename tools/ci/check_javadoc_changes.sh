#!/usr/bin/env bash
set -euo pipefail

repo_root="$(git rev-parse --show-toplevel)"
cd "$repo_root"

if [[ $# -ne 1 || -z "$1" ]]; then
    echo "Usage: bash tools/ci/check_javadoc_changes.sh <base-commit-or-ref>" >&2
    exit 2
fi

base_ref="$1"
if ! git rev-parse --verify "${base_ref}^{commit}" >/dev/null 2>&1; then
    git fetch --no-tags origin "$base_ref"
    base_ref="FETCH_HEAD"
fi

if ! git rev-parse --verify "${base_ref}^{commit}" >/dev/null 2>&1; then
    echo "Cannot resolve Javadoc comparison base: $1" >&2
    exit 2
fi

mapfile -t changed_sources < <(
    git diff --name-only --diff-filter=ACMR "$base_ref" HEAD |
        grep -E '^webharvest-[^/]+/src/main/java/.+\.java$' |
        sort -u || true
)

if [[ ${#changed_sources[@]} -eq 0 ]]; then
    echo "Javadoc API gate: no changed production Java sources; nothing to check."
    exit 0
fi

declare -A files_by_module=()
for source in "${changed_sources[@]}"; do
    module="${source%%/*}"
    relative_path="${source#"$module/src/main/java/"}"
    files_by_module["$module"]+="$relative_path"$'\n'
done

echo "Javadoc API gate: checking ${#changed_sources[@]} changed production source file(s)."

while IFS= read -r module; do
    [[ -n "$module" ]] || continue

    mapfile -t includes < <(
        printf '%s' "${files_by_module[$module]}" |
            sed '/^$/d' |
            sort -u
    )
    [[ ${#includes[@]} -gt 0 ]] || continue

    includes_csv="$(IFS=,; printf '%s' "${includes[*]}")"
    report="$repo_root/$module/target/javadoc-checkstyle-result.xml"

    echo
    echo "[$module] Strict Javadoc API checks:"
    printf '  %s\n' "${includes[@]}"

    mvn --batch-mode --no-transfer-progress \
        -f "$module/pom.xml" \
        -Dquality=true \
        "-Dcheckstyle.config.location=$repo_root/javadoc-checkstyle.xml" \
        "-Dcheckstyle.includes=$includes_csv" \
        -Dcheckstyle.violationSeverity=error \
        -Dcheckstyle.failOnViolation=true \
        "-Dcheckstyle.output.file=$report" \
        org.apache.maven.plugins:maven-checkstyle-plugin:3.3.1:check

    # Verify both the applied Checkstyle rules and the complete report scope.
    # Maven POM configuration can override command-line defaults; fail closed if
    # the dedicated Javadoc ruleset was not actually loaded.
    python3 - "$report" "$repo_root/$module/target/checkstyle-configuration.xml" "$module" "${includes[@]}" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

report = Path(sys.argv[1])
config = Path(sys.argv[2])
module = sys.argv[3]
expected = {f"{module}/src/main/java/{path}".replace("\\", "/") for path in sys.argv[4:]}

if not report.is_file():
    raise SystemExit(f"Javadoc Checkstyle report was not created: {report}")
if not config.is_file():
    raise SystemExit(
        f"Maven did not materialize the applied Checkstyle configuration: {config}"
    )

config_root = ET.parse(config).getroot()
module_names = {element.attrib.get("name") for element in config_root.iter("module")}
required_modules = {
    "MissingJavadocType", "JavadocType", "MissingJavadocMethod",
    "JavadocMethod", "JavadocVariable", "JavadocStyle",
}
missing_modules = required_modules - module_names
if missing_modules:
    raise SystemExit(
        "The strict Javadoc ruleset was not applied; missing modules: "
        + ", ".join(sorted(missing_modules))
    )
forbidden_modules = {"FinalParameters", "JavadocPackage"} & module_names
if forbidden_modules:
    raise SystemExit(
        "The changed-source Javadoc gate loaded unrelated repository rules: "
        + ", ".join(sorted(forbidden_modules))
    )

report_root = ET.parse(report).getroot()
actual = {
    element.attrib.get("name", "").replace("\\", "/")
    for element in report_root.findall("file")
}
def module_relative(name):
    marker = f"{module}/src/main/java/"
    index = name.find(marker)
    return name[index:] if index >= 0 else name

scanned = {module_relative(name) for name in actual}
if scanned != expected:
    missing = expected - scanned
    unexpected = scanned - expected
    raise SystemExit(
        "Javadoc Checkstyle source scope mismatch; "
        f"missing={sorted(missing)}, unexpected={sorted(unexpected)}"
    )

errors = [
    (file.attrib.get("name", ""), error.attrib.get("line", ""),
     error.attrib.get("message", ""), error.attrib.get("source", ""))
    for file in report_root.findall("file")
    for error in file.findall("error")
]
if errors:
    details = "\n".join(
        f"{name}:{line}: {message} [{source}]"
        for name, line, message, source in errors
    )
    raise SystemExit("Changed production API has Javadoc violations:\n" + details)

print(
    f"Verified strict Javadoc Checkstyle configuration and all "
    f"{len(expected)} changed production source file(s) in {module}; 0 violations."
)
PY
done < <(printf '%s\n' "${!files_by_module[@]}" | sort)

echo
echo "Javadoc API gate passed."
