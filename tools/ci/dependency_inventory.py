#!/usr/bin/env python3
"""Discover and validate Maven reactor modules and their dependency inventory reports."""

from __future__ import annotations

import argparse
import re
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path, PurePosixPath
from typing import Iterable


class InventoryError(Exception):
    """Raised when the Maven reactor or its inventory is incomplete or unsafe."""


@dataclass(frozen=True)
class Module:
    path: str
    artifact_id: str
    pom: Path


def _local_name(tag: object) -> str:
    if not isinstance(tag, str):
        return ""
    return tag.rsplit("}", 1)[-1]


def _parse_xml(path: Path) -> ET.Element:
    try:
        raw = path.read_text(encoding="utf-8")
    except (OSError, UnicodeError) as exc:
        raise InventoryError(f"Cannot read XML file {path}: {exc}") from exc
    if re.search(r"<!\s*(?:DOCTYPE|ENTITY)\b", raw, flags=re.IGNORECASE):
        raise InventoryError(f"DOCTYPE and entity declarations are not allowed in {path}")
    try:
        return ET.fromstring(raw)
    except ET.ParseError as exc:
        raise InventoryError(f"Malformed XML in {path}: {exc}") from exc


def _direct_text(element: ET.Element, name: str, source: Path) -> str:
    matches = [child for child in element if _local_name(child.tag) == name]
    if len(matches) != 1:
        raise InventoryError(
            f"{source}: expected exactly one direct <{name}> element; found {len(matches)}"
        )
    value = (matches[0].text or "").strip()
    if not value or "${" in value:
        raise InventoryError(f"{source}: <{name}> must contain a resolved, non-empty value")
    return value


def _safe_module_path(value: str, root: Path) -> tuple[str, Path]:
    if not value or value != value.strip() or "\\" in value or "\x00" in value:
        raise InventoryError(f"Unsafe Maven module path: {value!r}")
    raw_parts = value.split("/")
    pure = PurePosixPath(value)
    if pure.is_absolute() or any(part in ("", ".", "..") for part in raw_parts):
        raise InventoryError(f"Unsafe Maven module path: {value!r}")
    if re.match(r"^[A-Za-z]:", value):
        raise InventoryError(f"Unsafe Maven module path: {value!r}")
    normalized = pure.as_posix()
    module_dir = root / Path(*pure.parts)
    try:
        resolved_root = root.resolve(strict=True)
        resolved_dir = module_dir.resolve(strict=True)
    except OSError as exc:
        raise InventoryError(f"Maven module directory does not exist: {value!r}: {exc}") from exc
    if not resolved_dir.is_relative_to(resolved_root) or resolved_dir == resolved_root:
        raise InventoryError(f"Maven module path escapes repository root: {value!r}")
    pom = module_dir / "pom.xml"
    if not pom.is_file():
        raise InventoryError(f"Missing module POM: {pom.relative_to(root)}")
    try:
        resolved_pom = pom.resolve(strict=True)
    except OSError as exc:
        raise InventoryError(f"Cannot resolve module POM {pom}: {exc}") from exc
    if not resolved_pom.is_relative_to(resolved_root):
        raise InventoryError(f"Module POM escapes repository root: {value!r}")
    return normalized, pom


def discover_modules(root: Path) -> list[Module]:
    root = root.resolve(strict=True)
    root_pom = root / "pom.xml"
    if not root_pom.is_file():
        raise InventoryError(f"Missing root Maven POM: {root_pom}")
    project = _parse_xml(root_pom)
    if _local_name(project.tag) != "project":
        raise InventoryError(f"{root_pom}: expected <project> root element")
    root_artifact_id = _direct_text(project, "artifactId", root_pom)

    module_sections = [child for child in project if _local_name(child.tag) == "modules"]
    if len(module_sections) != 1:
        raise InventoryError(
            f"{root_pom}: expected exactly one direct <modules> element; found {len(module_sections)}"
        )

    values: list[str] = []
    for element in module_sections[0]:
        if _local_name(element.tag) != "module":
            continue
        value = (element.text or "").strip()
        if not value:
            raise InventoryError(f"{root_pom}: empty <module> entry")
        values.append(value)
    if not values:
        raise InventoryError(f"{root_pom}: Maven reactor declares no modules")

    modules: list[Module] = []
    seen_paths: set[str] = set()
    seen_artifacts: dict[str, str] = {}
    for value in values:
        module_path, pom = _safe_module_path(value, root)
        if module_path in seen_paths:
            raise InventoryError(f"Duplicate Maven module path: {module_path}")
        seen_paths.add(module_path)

        module_project = _parse_xml(pom)
        if _local_name(module_project.tag) != "project":
            raise InventoryError(f"{pom}: expected <project> root element")
        artifact_id = _direct_text(module_project, "artifactId", pom)
        if artifact_id == root_artifact_id:
            raise InventoryError(
                f"Duplicate Maven artifactId {artifact_id!r}: root aggregator and {module_path}"
            )
        previous = seen_artifacts.get(artifact_id)
        if previous is not None:
            raise InventoryError(
                f"Duplicate Maven artifactId {artifact_id!r}: {previous} and {module_path}"
            )
        seen_artifacts[artifact_id] = module_path
        modules.append(Module(module_path, artifact_id, pom))
    return modules


def _effective_projects(source: Path) -> list[ET.Element]:
    root = _parse_xml(source)
    root_name = _local_name(root.tag)
    if root_name == "project":
        return [root]
    if root_name == "projects":
        projects = [child for child in root if _local_name(child.tag) == "project"]
        if not projects:
            raise InventoryError(f"Effective-POM report contains no projects: {source}")
        return projects
    raise InventoryError(
        f"Unexpected effective-POM report root element {root.tag!r} in {source}"
    )


def split_effective_poms(root: Path, source: Path) -> None:
    root = root.resolve(strict=True)
    source = source if source.is_absolute() else root / source
    if not source.is_file() or source.stat().st_size == 0:
        raise InventoryError(f"Missing or empty aggregate effective-POM report: {source}")
    modules = discover_modules(root)
    by_artifact = {module.artifact_id: module for module in modules}
    root_project = _parse_xml(root / "pom.xml")
    root_artifact_id = _direct_text(root_project, "artifactId", root / "pom.xml")
    root_reports = 0
    seen: set[str] = set()

    for project in _effective_projects(source):
        artifact_id = _direct_text(project, "artifactId", source)
        if artifact_id == root_artifact_id:
            root_reports += 1
            if root_reports > 1:
                raise InventoryError(
                    f"Duplicate effective-POM report for root aggregator artifactId: {root_artifact_id}"
                )
            continue
        module = by_artifact.get(artifact_id)
        if module is None:
            raise InventoryError(
                f"Effective-POM report contains an unreported/unknown reactor artifactId: {artifact_id}"
            )
        if artifact_id in seen:
            raise InventoryError(f"Duplicate effective-POM report for artifactId: {artifact_id}")
        output = root / module.path / "target" / "effective-pom.xml"
        output.parent.mkdir(parents=True, exist_ok=True)
        try:
            if not output.resolve().is_relative_to(root):
                raise InventoryError(f"Effective-POM output escapes repository root: {output}")
            ET.indent(project, space="  ")
            ET.ElementTree(project).write(
                output, encoding="utf-8", xml_declaration=True
            )
        except (OSError, ET.ParseError) as exc:
            raise InventoryError(f"Cannot write effective-POM report {output}: {exc}") from exc
        seen.add(artifact_id)

    missing = set(by_artifact) - seen
    if missing:
        details = sorted(f"{by_artifact[item].path} ({item})" for item in missing)
        raise InventoryError(f"Missing effective-POM reports for reactor modules: {details}")


def verify_reports(root: Path) -> None:
    root = root.resolve(strict=True)
    modules = discover_modules(root)
    expected: set[Path] = set()
    for module in modules:
        for filename in ("dependency-tree.txt", "effective-pom.xml"):
            report = root / module.path / "target" / filename
            expected.add(report)
            if not report.is_file() or report.stat().st_size == 0:
                raise InventoryError(
                    f"Missing or empty inventory report for {module.path} ({module.artifact_id}): "
                    f"{report.relative_to(root)}"
                )

    actual: set[Path] = set()
    for filename in ("dependency-tree.txt", "effective-pom.xml"):
        for report in root.rglob(filename):
            relative = report.relative_to(root)
            if ".git" in relative.parts:
                continue
            if len(relative.parts) >= 3 and relative.parts[-2] == "target":
                actual.add(report)
    unexpected = actual - expected
    missing = expected - actual
    if unexpected:
        raise InventoryError(
            "Inventory reports exist outside the discovered reactor modules: "
            + ", ".join(sorted(path.relative_to(root).as_posix() for path in unexpected))
        )
    if missing:
        raise InventoryError(
            "Discovered reactor modules have no corresponding reports: "
            + ", ".join(sorted(path.relative_to(root).as_posix() for path in missing))
        )
    print(
        f"Verified {len(modules)} discovered Maven modules: "
        f"{len(modules)} dependency trees and {len(modules)} effective POMs."
    )


def main(argv: Iterable[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("."))
    subparsers = parser.add_subparsers(dest="command", required=True)
    subparsers.add_parser("discover", help="validate reactor modules and print Maven -pl list")
    split_parser = subparsers.add_parser("split-effective-poms")
    split_parser.add_argument("--input", type=Path, default=Path("target/effective-poms.xml"))
    subparsers.add_parser("verify", help="fail unless every discovered module has both reports")
    args = parser.parse_args(argv)

    try:
        if args.command == "discover":
            modules = discover_modules(args.root)
            print(",".join(module.path for module in modules))
        elif args.command == "split-effective-poms":
            split_effective_poms(args.root, args.input)
            print("Split effective-POM reports using dynamically discovered artifactId/module identities.")
        elif args.command == "verify":
            verify_reports(args.root)
    except (InventoryError, OSError) as exc:
        print(f"::error::{exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
