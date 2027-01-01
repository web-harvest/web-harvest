package org.webharvest.runtime.registry;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.AccessTarget.CodeUnitCallTarget;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.testng.annotations.Test;
import org.webharvest.definition.CorePluginRegistry;

/**
 * Architecture guard: production code must not introduce new
 * {@link CorePluginRegistry} local-name-only plugin resolution call sites.
 *
 * <h2>Documented legacy allowlist</h2>
 * <ul>
 *   <li>{@link CorePluginRegistry} — deprecated registry surface itself</li>
 *   <li>{@code org.webharvest.semantic.PluginDescriptorIndex} (+ nested probes) — Stage 1
 *       runtime availability membership probe (namespace-unaware by design)</li>
 *   <li>{@code org.webharvest.plugin.scanner.PluginPackageScanner} — legacy classpath scanner
 *       mutating the built-in registry</li>
 *   <li>{@code org.webharvest.server.validation.SchemaValidator} — IDE validation fallback</li>
 *   <li>{@code org.webharvest.server.api.PluginMetadataServlet} — IDE metadata fallback</li>
 * </ul>
 */
public class LocalNameOnlyPluginResolutionArchTest {

    private static final Set<String> ALLOWED_CALLER_TYPE_NAMES = Set.of(
            CorePluginRegistry.class.getName(),
            "org.webharvest.semantic.PluginDescriptorIndex",
            "org.webharvest.plugin.scanner.PluginPackageScanner",
            "org.webharvest.server.validation.SchemaValidator",
            "org.webharvest.server.api.PluginMetadataServlet");

    private static final String PLUGIN_DESCRIPTOR_INDEX_PREFIX =
            "org.webharvest.semantic.PluginDescriptorIndex$";

    private static final List<String> MODULES_WITH_MAIN = List.of(
            "webharvest-core",
            "webharvest-guice",
            "webharvest-ide",
            "webharvest-cli",
            "webharvest-database",
            "webharvest-ftp",
            "webharvest-mail",
            "webharvest-webbrowser",
            "webharvest-zip",
            "webharvest-plugin-spi",
            "webharvest-plugin-conformance");

    @Test
    public void productionCode_mustNotCallCorePluginRegistryLocalNameMethods() {
        ArchRule rule = noClasses().should(notInvokeCorePluginRegistryLocalNameMethods());
        rule.check(importProductionClassesFromAllModules());
    }

    private static com.tngtech.archunit.core.domain.JavaClasses importProductionClassesFromAllModules() {
        Path repoRoot = locateRepoRoot();
        List<Path> classDirectories = new ArrayList<>();
        for (String module : MODULES_WITH_MAIN) {
            Path classes = repoRoot.resolve(module).resolve("target/classes");
            if (Files.isDirectory(classes)) {
                classDirectories.add(classes);
            }
        }
        ClassFileImporter importer =
                new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS);
        if (classDirectories.isEmpty()) {
            return importer.importPackages("org.webharvest");
        }
        return importer.importPaths(classDirectories);
    }

    private static ArchCondition<JavaClass> notInvokeCorePluginRegistryLocalNameMethods() {
        return new ArchCondition<>("not call CorePluginRegistry local-name-only methods") {
            @Override
            public void check(JavaClass javaClass, ConditionEvents events) {
                if (isAllowlistedCaller(javaClass)) {
                    return;
                }
                for (JavaMethod method : javaClass.getMethods()) {
                    for (JavaMethodCall call : method.getMethodCallsFromSelf()) {
                        if (isForbiddenLocalNameRegistryCall(call)) {
                            String message =
                                    javaClass.getName()
                                            + "."
                                            + method.getName()
                                            + " calls "
                                            + describeCall(call);
                            events.add(SimpleConditionEvent.violated(javaClass, message));
                        }
                    }
                }
            }
        };
    }

    private static boolean isAllowlistedCaller(JavaClass javaClass) {
        String name = javaClass.getName();
        if (ALLOWED_CALLER_TYPE_NAMES.contains(name)) {
            return true;
        }
        return name.startsWith(PLUGIN_DESCRIPTOR_INDEX_PREFIX);
    }

    private static boolean isForbiddenLocalNameRegistryCall(JavaMethodCall call) {
        if (!(call.getTarget() instanceof CodeUnitCallTarget)) {
            return false;
        }
        CodeUnitCallTarget target = (CodeUnitCallTarget) call.getTarget();
        JavaClass owner = target.getOwner();
        if (owner == null || !owner.isAssignableTo(CorePluginRegistry.class)) {
            return false;
        }
        if (target.getParameterTypes().size() != 1) {
            return false;
        }
        String methodName = target.getName();
        return "getPluginClass".equals(methodName) || "isPluginRegistered".equals(methodName);
    }

    private static String describeCall(JavaMethodCall call) {
        CodeUnitCallTarget target = (CodeUnitCallTarget) call.getTarget();
        return target.getOwner().getName() + "#" + target.getName() + "(String)";
    }

    private static Path locateRepoRoot() {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        if (Files.isDirectory(cwd.resolve("webharvest-core"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.isDirectory(parent.resolve("webharvest-core"))) {
            return parent;
        }
        throw new IllegalStateException(
                "Cannot locate repository root from " + cwd.toString().toLowerCase(Locale.ROOT));
    }
}