package org.webharvest.runtime.registry;

import static org.testng.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.testng.annotations.Test;

/**
 * Regression guard against new production dispatch call sites that resolve plugins by XML local
 * name only via {@link org.webharvest.definition.CorePluginRegistry}.
 */
public class LocalNameOnlyPluginResolutionGuardTest {

    private static final Pattern FORBIDDEN = Pattern.compile(
            "CorePluginRegistry\\.getInstance\\(\\)\\.(getPluginClass|isPluginRegistered)\\s*\\(");

    private static final Set<String> ALLOWED_RELATIVE_PATHS = Set.of(
            "webharvest-core/src/main/java/org/webharvest/definition/CorePluginRegistry.java",
            "webharvest-core/src/main/java/org/webharvest/semantic/PluginDescriptorIndex.java",
            "webharvest-core/src/main/java/org/webharvest/plugin/scanner/PluginPackageScanner.java",
            "webharvest-ide/src/main/java/org/webharvest/server/validation/SchemaValidator.java",
            "webharvest-ide/src/main/java/org/webharvest/server/api/PluginMetadataServlet.java");

    @Test
    public void mainSources_doNotIntroduceCorePluginRegistryLocalNameResolution() throws IOException {
        Path repoRoot = locateRepoRoot();
        List<String> violations = new ArrayList<>();
        for (String moduleGlob : List.of("webharvest-core", "webharvest-guice", "webharvest-ide")) {
            Path mainJava = repoRoot.resolve(moduleGlob).resolve("src/main/java");
            if (!Files.isDirectory(mainJava)) {
                continue;
            }
            try (var paths = Files.walk(mainJava)) {
                paths.filter(path -> path.toString().endsWith(".java")).forEach(path -> {
                    String relative = repoRoot.relativize(path).toString().replace('\\', '/');
                    if (ALLOWED_RELATIVE_PATHS.contains(relative)) {
                        return;
                    }
                    try {
                        String source = Files.readString(path, StandardCharsets.UTF_8);
                        if (FORBIDDEN.matcher(source).find()) {
                            violations.add(relative);
                        }
                    } catch (IOException readFailure) {
                        violations.add(relative + " (unreadable: " + readFailure.getMessage() + ")");
                    }
                });
            }
        }
        if (!violations.isEmpty()) {
            fail(
                    "New local-name-only CorePluginRegistry resolution call sites found: "
                            + violations);
        }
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