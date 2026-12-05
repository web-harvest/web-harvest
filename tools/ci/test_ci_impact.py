import unittest

from ci_impact import classify_paths


class ChangeImpactPlannerTest(unittest.TestCase):
    def test_core_change_selects_full_core_contract(self):
        plan = classify_paths(["webharvest-core/src/main/java/example/Plugin.java"])
        self.assertEqual("core-quality", plan.tier)
        self.assertIn("jacoco", plan.checks)
        self.assertIn("groovy-jsr223", plan.checks)

    def test_ftp_change_keeps_coverage_gate(self):
        plan = classify_paths(["webharvest-ftp/src/test/java/example/FtpTest.java"])
        self.assertEqual("module-quality", plan.tier)
        self.assertIn("ftp-jacoco-80", plan.checks)

    def test_database_change_keeps_h2_local_db(self):
        plan = classify_paths(["webharvest-database/src/test/java/example/DatabaseTest.java"])
        self.assertIn("h2-local-db", plan.checks)

    def test_docs_only_does_not_select_java_reactor(self):
        plan = classify_paths(["docs/guide.md", "README.md"])
        self.assertEqual("docs-only", plan.tier)

    def test_workflow_only_selects_integrity(self):
        plan = classify_paths([".github/workflows/example.yml"])
        self.assertEqual("workflow-integrity", plan.tier)

    def test_root_build_change_selects_full_reactor(self):
        plan = classify_paths(["pom.xml"])
        self.assertEqual("full-reactor", plan.tier)

    def test_dependency_change_selects_security_and_sbom(self):
        plan = classify_paths(["webharvest-core/pom.xml"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertIn("sbom-osv", plan.checks)

    def test_multiple_modules_select_full_reactor(self):
        plan = classify_paths([
            "webharvest-core/src/main/java/A.java",
            "webharvest-ftp/src/main/java/B.java",
        ])
        self.assertEqual("full-reactor", plan.tier)

    def test_unknown_path_fails_safe(self):
        plan = classify_paths(["new-unmapped-component/source.txt"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertIn("Unclassified", plan.reason)

    def test_missing_paths_fails_safe(self):
        self.assertEqual("full-reactor", classify_paths([]).tier)


if __name__ == "__main__":
    unittest.main()
