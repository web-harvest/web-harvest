package org.webharvest.cli;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** End-to-end proof that the CLI uses plain-Java CoreRuntime composition. */
public class WebHarvestCLIPlainJavaExecutionTest {

    @Test
    public void executesXmlWorkflowWithInitialVariablesAndSelectedWorkingDirectory() throws Exception {
        Path root = Files.createTempDirectory("webharvest-cli-plain-java");
        Path workingDirectory = Files.createDirectory(root.resolve("work"));
        Path config = root.resolve("cli.xml");
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<config xmlns=\"http://org.webharvest/schema/2.1/core\">"
                + "<file path=\"cli-result.txt\" action=\"write\">"
                + "<get var=\"greeting\"/>"
                + "</file></config>";
        Files.write(config, xml.getBytes(StandardCharsets.UTF_8));

        int exitCode = WebHarvestCLI.run(new String[] {
            "config=" + config,
            "workdir=" + workingDirectory,
            "vars=greeting=plain-java-cli"
        });

        assertEquals("CLI should report successful completion", 0, exitCode);
        Path output = workingDirectory.resolve("cli-result.txt");
        assertTrue("Relative output must be written under the selected workdir", Files.isRegularFile(output));
        assertEquals("plain-java-cli", new String(Files.readAllBytes(output), StandardCharsets.UTF_8));
    }
}
