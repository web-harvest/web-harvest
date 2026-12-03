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

changed_files="$(git diff --name-only --diff-filter=ACMR "$base_ref" HEAD)"
changed_sources=()
while IFS= read -r path; do
    [[ "$path" =~ ^webharvest-[^/]+/src/main/java/.+\.java$ ]] || continue
    changed_sources+=("$path")
done <<< "$changed_files"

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

    # Prove that the strict Javadoc rules reject incomplete API documentation.
    # The repository-wide Checkstyle rules are warning-level; this probe must fail
    # at error severity, otherwise the strict configuration is not active.
    probe_dir="$repo_root/$module/src/main/java/__javadoc_gate_probe__"
    probe_report="$repo_root/$module/target/javadoc-gate-probe.xml"
    probe_log="$repo_root/$module/target/javadoc-gate-probe.log"
    if [[ -e "$probe_dir" ]]; then
        echo "Refusing to overwrite existing Javadoc probe directory: $probe_dir" >&2
        exit 1
    fi
    mkdir -p "$probe_dir" "$repo_root/$module/target"
    trap 'rm -rf "$probe_dir"' EXIT

    cat > "$probe_dir/JavadocGateMissingTypeProbe.java" <<'JAVA'
package __javadoc_gate_probe__;

public final class JavadocGateMissingTypeProbe {
}
JAVA
    cat > "$probe_dir/JavadocGateMissingTagsProbe.java" <<'JAVA'
package __javadoc_gate_probe__;

/** Probe the strict method-tag contract. */
public final class JavadocGateMissingTagsProbe {

    /** Returns the supplied value. */
    public String echo(String input) {
        return input;
    }
}
JAVA

    probe_includes="__javadoc_gate_probe__/JavadocGateMissingTypeProbe.java,__javadoc_gate_probe__/JavadocGateMissingTagsProbe.java"
    if mvn --batch-mode --no-transfer-progress \
        -f "$module/pom.xml" \
        -Dquality=true \
        -Dcheckstyle.skip=false \
        -Dide.quality.tools.skip=false \
        "-Dcheckstyle.config.location=$repo_root/javadoc-checkstyle.xml" \
        "-Dcheckstyle.includes=$probe_includes" \
        -Dcheckstyle.violationSeverity=error \
        -Dcheckstyle.failOnViolation=true \
        "-Dcheckstyle.output.file=$probe_report" \
        org.apache.maven.plugins:maven-checkstyle-plugin:3.3.1:check >"$probe_log" 2>&1; then
        cat "$probe_log"
        echo "Strict Javadoc Checkstyle accepted deliberately incomplete API documentation." >&2
        exit 1
    fi

    if [[ ! -s "$probe_report" ]]; then
        echo "Strict Javadoc negative probe failed before producing its Checkstyle report; Maven output follows:" >&2
        cat "$probe_log" >&2
        exit 1
    fi

    rm -rf "$probe_dir"
    trap - EXIT

    python3 - "$probe_report" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

report = Path(sys.argv[1])
if not report.is_file():
    raise SystemExit(f"Strict Javadoc negative-probe report missing: {report}")

root = ET.parse(report).getroot()
files = root.findall("file")
java_files = [
    file for file in files
    if Path(file.attrib.get("name", "")).suffix == ".java"
]
names = {Path(file.attrib.get("name", "")).name for file in java_files}
expected = {
    "JavadocGateMissingTypeProbe.java",
    "JavadocGateMissingTagsProbe.java",
}
if names != expected:
    raise SystemExit(
        f"Javadoc negative probe scanned wrong files: expected={sorted(expected)}, actual={sorted(names)}"
    )

errors = [
    (Path(file.attrib.get("name", "")).name,
     error.attrib.get("severity", ""),
     error.attrib.get("source", ""),
     error.attrib.get("message", ""))
    for file in java_files
    for error in file.findall("error")
]
if any(severity != "error" for _, severity, _, _ in errors):
    raise SystemExit(f"Strict Javadoc rules did not emit error-level findings: {errors}")

sources = {source.rsplit(".", 1)[-1] for _, _, source, _ in errors}
required = {"MissingJavadocTypeCheck", "JavadocMethodCheck"}
if not required.issubset(sources):
    raise SystemExit(
        "Strict Javadoc negative probe did not exercise the expected rules: "
        + ", ".join(sorted(required - sources))
    )

print(
    "Strict Javadoc negative probe passed: missing type Javadoc and incomplete "
    "method tags were rejected at error severity."
)
PY

    mvn --batch-mode --no-transfer-progress \
        -f "$module/pom.xml" \
        -Dquality=true \
        -Dcheckstyle.skip=false \
        -Dide.quality.tools.skip=false \
        "-Dcheckstyle.config.location=$repo_root/javadoc-checkstyle.xml" \
        "-Dcheckstyle.includes=$includes_csv" \
        -Dcheckstyle.violationSeverity=error \
        -Dcheckstyle.failOnViolation=true \
        "-Dcheckstyle.output.file=$report" \
        org.apache.maven.plugins:maven-checkstyle-plugin:3.3.1:check

    # Verify that Checkstyle scanned exactly the changed production sources
    # and accepted them under the strict, error-severity Javadoc ruleset.
    python3 - "$report" "$module" "${includes[@]}" <<'PY'
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

report = Path(sys.argv[1])
module = sys.argv[2]
expected = {f"{module}/src/main/java/{path}".replace("\\", "/") for path in sys.argv[3:]}
if not report.is_file():
    raise SystemExit(f"Javadoc Checkstyle report was not created: {report}")

root = ET.parse(report).getroot()
actual = {
    element.attrib.get("name", "").replace("\\", "/")
    for element in root.findall("file")
    if Path(element.attrib.get("name", "")).suffix == ".java"
}
def module_relative(name):
    marker = f"{module}/src/main/java/"
    index = name.find(marker)
    return name[index:] if index >= 0 else name

scanned = {module_relative(name) for name in actual}
if scanned != expected:
    raise SystemExit(
        "Javadoc Checkstyle source scope mismatch; "
        f"missing={sorted(expected - scanned)}, unexpected={sorted(scanned - expected)}"
    )

errors = [
    (file.attrib.get("name", ""), error.attrib.get("line", ""),
     error.attrib.get("severity", ""), error.attrib.get("message", ""),
     error.attrib.get("source", ""))
    for file in root.findall("file")
    for error in file.findall("error")
]
if errors:
    details = "\n".join(
        f"{name}:{line}: {severity}: {message} [{source}]"
        for name, line, severity, message, source in errors
    )
    raise SystemExit("Changed production API has Javadoc violations:\\n" + details)

print(
    f"Verified strict Javadoc checks scanned all {len(expected)} changed "
    f"production source file(s) in {module}; 0 violations."
)
PY
done < <(printf '%s\n' "${!files_by_module[@]}" | sort)

echo
echo "Javadoc API gate passed."
