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

    # A successful run must have actually inspected every requested source file.
    # This avoids a false green caused by an incorrectly interpreted include pattern.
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
scanned = {
    element.attrib.get("name", "").replace("\\", "/")
    for element in root.findall("file")
}
missing = {
    path for path in expected
    if not any(name.endswith(path) for name in scanned)
}
if missing:
    raise SystemExit(
        "Javadoc Checkstyle did not scan all changed source files: "
        + ", ".join(sorted(missing))
    )

print(f"Verified Checkstyle scanned all {len(expected)} changed source file(s) in {module}.")
PY
done < <(printf '%s\n' "${!files_by_module[@]}" | sort)

echo
echo "Javadoc API gate passed."
