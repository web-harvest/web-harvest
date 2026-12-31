import unittest

from ci_impact import (
    CHECK_ORDER, classify_paths, parse_checks, resolve_event_revisions, valid_sha_pair,
)


class ChangeImpactPlannerTest(unittest.TestCase):
    def assertChecks(self, plan, *expected):
        for check in expected:
            self.assertIn(check, plan.checks, (check, plan))

    def test_core_change_selects_full_core_and_reactor_contracts(self):
        plan = classify_paths(["webharvest-core/src/main/java/example/Plugin.java"])
        self.assertEqual("core-quality", plan.tier)
        self.assertChecks(plan, "semantic-core", "java17", "ftp", "osv", "lockfile")

    def test_shared_api_spi_change_fails_safe_to_full_reactor(self):
        plan = classify_paths(["webharvest-core/src/main/java/org/webharvest/plugin/spi/PluginProvider.java"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_ftp_change_keeps_80_percent_coverage_and_core_contracts(self):
        plan = classify_paths(["webharvest-ftp/src/test/java/example/FtpTest.java"])
        self.assertEqual("module-quality", plan.tier)
        self.assertChecks(plan, "ftp", "java17")

    def test_database_change_keeps_h2_local_database_validation(self):
        plan = classify_paths(["webharvest-database/src/test/java/example/DatabaseTest.java"])
        self.assertChecks(plan, "database", "java17")

    def test_ide_change_selects_frontend_and_backend_quality_family(self):
        plan = classify_paths(["webharvest-ide/frontend/src/App.tsx"])
        self.assertEqual("ide-quality", plan.tier)
        self.assertChecks(plan, "ide", "database", "java17")

    def test_docs_only_does_not_select_unrelated_java_reactor(self):
        plan = classify_paths(["docs/guide.md", "README.md"])
        self.assertEqual("docs-only", plan.tier)
        self.assertChecks(plan, "docs")
        self.assertNotIn("java17", plan.checks)
        self.assertNotIn("workflow-validation", plan.checks)

    def test_agent_and_root_markdown_docs_do_not_fail_safe_to_full_reactor(self):
        plan = classify_paths([
            "AGENTS.md",
            "NAME_POLICY.md",
            "NOTICE",
            "OCTOBER_2025_RELEASE_NOTES.md",
            ".agent/project.yml",
            ".agents/skills/webharvest-agent/SKILL.md",
            ".cursor/commands/start-or-resume.md",
        ])
        self.assertEqual("docs-only", plan.tier)
        self.assertChecks(plan, "docs", "osv", "lockfile")
        self.assertNotIn("java17", plan.checks)

    def test_build_markdown_still_selects_full_reactor(self):
        plan = classify_paths(["BUILD_AND_TEST.md"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_root_build_change_selects_full_reactor(self):
        plan = classify_paths(["pom.xml"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_dependency_change_selects_inventory_logging_security_and_reactor(self):
        plan = classify_paths(["webharvest-core/pom.xml"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertChecks(plan, "dependency-inventory", "logging-audit", "osv", "java17")

    def test_workflow_only_change_requires_integrity_and_lockfile(self):
        plan = classify_paths([".github/workflows/example.yml"])
        self.assertEqual("workflow-integrity", plan.tier)
        self.assertChecks(plan, "workflow-validation", "lockfile", "osv")
        self.assertNotIn("java17", plan.checks)

    def test_workflow_and_ci_planner_changes_skip_full_reactor(self):
        plan = classify_paths([
            ".github/workflows/ci-impact-plan.yml",
            "tools/ci/ci_impact.py",
            "tools/ci/test_ci_impact.py",
        ])
        self.assertEqual("workflow-integrity", plan.tier)
        self.assertChecks(plan, "workflow-validation", "lockfile", "osv")
        self.assertNotIn("java17", plan.checks)
        self.assertNotIn("plugin-spi", plan.checks)

    def test_ci_maven_helper_scripts_still_fail_safe_to_full_reactor(self):
        plan = classify_paths(["tools/ci/check_javadoc_changes.sh"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_actions_lock_is_workflow_integrity_not_maven_dependency_change(self):
        plan = classify_paths([".github/workflows/actions.lock"])
        self.assertEqual("workflow-integrity", plan.tier)
        self.assertChecks(plan, "workflow-validation", "lockfile", "osv")
        self.assertNotIn("dependency-inventory", plan.checks)
        self.assertNotIn("logging-audit", plan.checks)

    def test_ide_frontend_shared_package_routes_to_frontend_validation(self):
        plan = classify_paths(["packages/visual-shared/src/index.ts"])
        self.assertChecks(plan, "ide", "database", "java17")

    def test_ide_backend_routes_to_database_lifecycle_and_full_reactor(self):
        plan = classify_paths(["webharvest-ide/src/main/java/example/IdeService.java"])
        self.assertChecks(plan, "database", "java17")
        self.assertNotIn("ide", plan.checks)

    def test_pull_request_template_is_classified_as_workflow_integrity(self):
        plan = classify_paths([".github/pull_request_template.md"])
        self.assertEqual("workflow-integrity", plan.tier)
        self.assertChecks(plan, "workflow-validation", "lockfile", "osv")

    def test_unclassified_github_path_fails_safe(self):
        plan = classify_paths([".github/custom-policy.txt"])
        self.assertEqual("full-reactor", plan.tier)

    def test_unknown_path_fails_safe(self):
        plan = classify_paths(["new-unmapped-component/source.txt"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_multiple_modules_select_full_matrix(self):
        plan = classify_paths([
            "webharvest-core/src/main/java/example/A.java",
            "webharvest-ftp/src/main/java/example/B.java",
        ])
        self.assertEqual("multi-module", plan.tier)
        self.assertChecks(plan, "java17", "semantic-core", "ftp")

    def test_webbrowser_and_zip_are_covered_by_full_java17_reactor(self):
        self.assertChecks(classify_paths(["webharvest-webbrowser/src/main/java/Browser.java"]), "java17")
        self.assertChecks(classify_paths(["webharvest-zip/src/main/java/Zip.java"]), "java17")

    def test_plugin_spi_module_selects_standalone_spi_and_reactor(self):
        plan = classify_paths(["webharvest-plugin-spi/src/main/java/example/SpiType.java"])
        self.assertEqual("module-quality", plan.tier)
        self.assertChecks(plan, "plugin-spi", "plugin-conformance", "java17")

    def test_plugin_conformance_module_selects_conformance_and_spi(self):
        plan = classify_paths([
            "webharvest-plugin-conformance/src/main/java/com/example/ExampleProvider.java",
        ])
        self.assertEqual("module-quality", plan.tier)
        self.assertChecks(plan, "plugin-conformance", "plugin-spi")

    def test_plugin_spi_api_contract_change_fails_safe_to_full_reactor(self):
        plan = classify_paths(["webharvest-plugin-spi/src/main/java/org/example/spi/PluginFactory.java"])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_missing_paths_fails_safe(self):
        plan = classify_paths([])
        self.assertEqual("full-reactor", plan.tier)
        self.assertEqual(CHECK_ORDER, plan.checks)

    def test_pull_request_uses_exact_base_and_head_three_dot_diff(self):
        self.assertEqual(("a" * 40, "b" * 40, "three-dot"),
                         resolve_event_revisions("pull_request", "a" * 40, "b" * 40))

    def test_merge_group_uses_merge_group_base_and_head_two_dot_diff(self):
        self.assertEqual(("c" * 40, "d" * 40, "two-dot"),
                         resolve_event_revisions("merge_group", group_base="c" * 40, group_head="d" * 40))

    def test_manual_dispatch_uses_explicit_revisions(self):
        self.assertEqual(("e" * 40, "f" * 40, "three-dot"),
                         resolve_event_revisions("workflow_dispatch", manual_base="e" * 40, manual_head="f" * 40))

    def test_unknown_event_has_no_implicit_parent_fallback(self):
        self.assertEqual(("", "", "invalid"), resolve_event_revisions("push"))

    def test_missing_or_malformed_sha_is_rejected(self):
        self.assertFalse(valid_sha_pair("", "a" * 40))
        self.assertFalse(valid_sha_pair("abc", "b" * 40))
        self.assertTrue(valid_sha_pair("a" * 40, "b" * 40))

    def test_malformed_machine_output_is_rejected(self):
        for raw in ("{", '["java17", 4]', '["not-a-real-check"]', "[]"):
            with self.subTest(raw=raw), self.assertRaises((ValueError, TypeError)):
                parse_checks(raw)

    def test_duplicate_machine_output_is_rejected(self):
        with self.assertRaises(ValueError):
            parse_checks('["java17", "java17"]')


if __name__ == "__main__":
    unittest.main()
