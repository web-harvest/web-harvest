"""Standard-library tests for dynamic Maven dependency inventory discovery."""

from __future__ import annotations

import tempfile
import unittest
from pathlib import Path

from dependency_inventory import (
    InventoryError,
    discover_modules,
    split_effective_poms,
    verify_reports,
)


class DependencyInventoryTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)

    def tearDown(self) -> None:
        self.temp.cleanup()

    def write(self, relative: str, content: str) -> Path:
        path = self.root / relative
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content, encoding="utf-8")
        return path

    def add_module(self, path: str, artifact_id: str | None = None) -> None:
        artifact_id = artifact_id or path.replace("/", "-")
        self.write(
            f"{path}/pom.xml",
            f"<project><modelVersion>4.0.0</modelVersion><artifactId>{artifact_id}</artifactId></project>",
        )

    def set_modules(self, paths: list[str]) -> None:
        entries = "".join(f"<module>{path}</module>" for path in paths)
        self.write("pom.xml", f"<project><artifactId>root-aggregator</artifactId><modules>{entries}</modules></project>")

    def fixture(self, count: int = 9) -> list[str]:
        paths = [f"module-{index:02d}" for index in range(1, count + 1)]
        for path in paths:
            self.add_module(path)
        self.set_modules(paths)
        return paths

    def test_discovers_nine_module_reactor(self) -> None:
        paths = self.fixture(9)
        modules = discover_modules(self.root)
        self.assertEqual(paths, [module.path for module in modules])
        self.assertEqual(9, len({module.artifact_id for module in modules}))

    def test_discovers_ten_module_reactor_including_guice(self) -> None:
        paths = self.fixture(9)
        self.add_module("webharvest-guice", "webharvest-guice")
        paths.append("webharvest-guice")
        self.set_modules(paths)
        modules = discover_modules(self.root)
        self.assertEqual(10, len(modules))
        self.assertEqual("webharvest-guice", modules[-1].artifact_id)

    def test_added_and_removed_modules_are_reflected_without_inventory_edits(self) -> None:
        paths = self.fixture(9)
        self.add_module("new-module")
        paths.append("new-module")
        self.set_modules(paths)
        self.assertEqual(10, len(discover_modules(self.root)))

        paths.remove("module-03")
        (self.root / "module-03" / "pom.xml").unlink()
        self.set_modules(paths)
        self.assertEqual(paths, [module.path for module in discover_modules(self.root)])

    def test_duplicate_module_entries_are_rejected(self) -> None:
        self.add_module("module-a")
        self.set_modules(["module-a", "module-a"])
        with self.assertRaisesRegex(InventoryError, "Duplicate Maven module path"):
            discover_modules(self.root)

    def test_duplicate_artifact_ids_are_rejected(self) -> None:
        self.add_module("module-a", "same-artifact")
        self.add_module("module-b", "same-artifact")
        self.set_modules(["module-a", "module-b"])
        with self.assertRaisesRegex(InventoryError, "Duplicate Maven artifactId"):
            discover_modules(self.root)

    def test_module_cannot_reuse_root_aggregator_artifact_id(self) -> None:
        self.add_module("module-a", "root-aggregator")
        self.set_modules(["module-a"])
        with self.assertRaisesRegex(InventoryError, "root aggregator"):
            discover_modules(self.root)

    def test_missing_module_pom_is_rejected(self) -> None:
        self.write("pom.xml", "<project><artifactId>root-aggregator</artifactId><modules><module>missing</module></modules></project>")
        with self.assertRaisesRegex(InventoryError, "does not exist|Missing module POM"):
            discover_modules(self.root)

    def test_invalid_root_pom_is_rejected(self) -> None:
        self.write("pom.xml", "<project><modules>")
        with self.assertRaisesRegex(InventoryError, "Malformed XML"):
            discover_modules(self.root)

    def test_invalid_module_pom_is_rejected(self) -> None:
        self.write("module-a/pom.xml", "<project>")
        self.set_modules(["module-a"])
        with self.assertRaisesRegex(InventoryError, "Malformed XML"):
            discover_modules(self.root)

    def test_unsafe_module_paths_are_rejected(self) -> None:
        self.write("pom.xml", "<project><artifactId>root-aggregator</artifactId><modules><module>../outside</module></modules></project>")
        with self.assertRaisesRegex(InventoryError, "Unsafe Maven module path"):
            discover_modules(self.root)

    def test_module_pom_must_have_one_resolved_artifact_id(self) -> None:
        unresolved = "$" + "{artifact.name}"
        self.write(
            "module-a/pom.xml",
            f"<project><artifactId>{unresolved}</artifactId></project>",
        )
        self.set_modules(["module-a"])
        with self.assertRaisesRegex(InventoryError, "resolved, non-empty"):
            discover_modules(self.root)

    def test_effective_poms_are_split_by_discovered_artifact_id_not_directory_name(self) -> None:
        self.add_module("docs", "webharvest-docs")
        self.set_modules(["docs"])
        self.write(
            "target/effective-poms.xml",
            "<projects><project><artifactId>root-aggregator</artifactId></project>"
            "<project><artifactId>webharvest-docs</artifactId></project></projects>",
        )
        split_effective_poms(self.root, Path("target/effective-poms.xml"))
        self.assertTrue((self.root / "docs/target/effective-pom.xml").is_file())

    def test_missing_effective_pom_report_is_rejected(self) -> None:
        self.add_module("module-a", "module-a")
        self.set_modules(["module-a"])
        self.write("target/effective-poms.xml", "<projects></projects>")
        with self.assertRaisesRegex(InventoryError, "contains no projects|Missing effective-POM reports"):
            split_effective_poms(self.root, Path("target/effective-poms.xml"))

    def test_duplicate_effective_pom_reports_are_rejected(self) -> None:
        self.add_module("module-a", "module-a")
        self.set_modules(["module-a"])
        self.write(
            "target/effective-poms.xml",
            "<projects><project><artifactId>module-a</artifactId></project>"
            "<project><artifactId>module-a</artifactId></project></projects>",
        )
        with self.assertRaisesRegex(InventoryError, "Duplicate effective-POM"):
            split_effective_poms(self.root, Path("target/effective-poms.xml"))

    def test_unknown_effective_pom_artifact_is_rejected(self) -> None:
        self.add_module("module-a", "module-a")
        self.set_modules(["module-a"])
        self.write(
            "target/effective-poms.xml",
            "<projects><project><artifactId>not-in-reactor</artifactId></project></projects>",
        )
        with self.assertRaisesRegex(InventoryError, "unknown reactor artifactId"):
            split_effective_poms(self.root, Path("target/effective-poms.xml"))

    def test_missing_or_empty_dependency_and_effective_reports_are_rejected(self) -> None:
        self.add_module("module-a", "module-a")
        self.set_modules(["module-a"])
        (self.root / "module-a/target").mkdir()
        (self.root / "module-a/target/dependency-tree.txt").write_text("tree", encoding="utf-8")
        (self.root / "module-a/target/effective-pom.xml").write_text("", encoding="utf-8")
        with self.assertRaisesRegex(InventoryError, "Missing or empty inventory report"):
            verify_reports(self.root)

    def test_unexpected_report_outside_reactor_is_rejected(self) -> None:
        self.add_module("module-a", "module-a")
        self.set_modules(["module-a"])
        target = self.root / "module-a/target"
        target.mkdir()
        (target / "dependency-tree.txt").write_text("tree", encoding="utf-8")
        (target / "effective-pom.xml").write_text("<project/>", encoding="utf-8")
        extra = self.root / "not-a-reactor-module/target"
        extra.mkdir(parents=True)
        (extra / "dependency-tree.txt").write_text("stale", encoding="utf-8")
        with self.assertRaisesRegex(InventoryError, "outside the discovered reactor"):
            verify_reports(self.root)

    def test_complete_reports_pass_for_all_discovered_modules(self) -> None:
        paths = self.fixture(10)
        for path in paths:
            target = self.root / path / "target"
            target.mkdir()
            (target / "dependency-tree.txt").write_text("tree", encoding="utf-8")
            (target / "effective-pom.xml").write_text("<project/>", encoding="utf-8")
        verify_reports(self.root)


if __name__ == "__main__":
    unittest.main()
