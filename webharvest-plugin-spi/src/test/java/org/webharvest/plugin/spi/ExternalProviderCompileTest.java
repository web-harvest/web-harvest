package org.webharvest.plugin.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.nio.file.Files;
import java.nio.file.Path;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

class ExternalProviderCompileTest {

    @Test
    void externalProviderCompilesAgainstOnlyTheSpiAndJdk() throws Exception {
        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "The Java 17 CI runtime must provide a compiler");

        Path source = Path.of("src/test/java/org/webharvest/plugin/spi/fixture/ExternalProviderFixture.java");
        Path output = Files.createTempDirectory("webharvest-spi-fixture");
        Path spiClasses = Path.of("target/classes").toAbsolutePath();

        int result = compiler.run(null, null, null,
                "--release", "17",
                "-classpath", spiClasses.toString(),
                "-d", output.toString(),
                source.toString());

        assertEquals(0, result, "External provider fixture must compile with only SPI classes and the JDK");
    }
}
