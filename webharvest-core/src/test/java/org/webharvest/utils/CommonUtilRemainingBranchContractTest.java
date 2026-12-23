package org.webharvest.utils;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.mozilla.javascript.Context;
import org.mozilla.javascript.NativeJavaObject;
import org.mozilla.javascript.Scriptable;
import org.testng.annotations.Test;
import org.webharvest.runtime.ScraperContext;
import org.webharvest.runtime.variables.ListVariable;
import org.webharvest.runtime.variables.ScriptingVariable;
import org.webharvest.runtime.variables.Variable;

import com.sun.net.httpserver.HttpServer;

/**
 * Remaining reachable {@link CommonUtil} public contracts that existing
 * characterization tests do not yet exercise.
 *
 * <p>These tests record current behavior. They do not change production
 * utility semantics.</p>
 */
public class CommonUtilRemainingBranchContractTest {

    @Test
    public void readStringFromUrlHonorsQuotedAndSingleQuotedCharsetsAndFallsBackWhenCharsetIsInvalid()
            throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/quoted", exchange -> writeBody(
                exchange, "café".getBytes(StandardCharsets.ISO_8859_1),
                "text/plain; charset=\"ISO-8859-1\""));
        server.createContext("/single", exchange -> writeBody(
                exchange, "café".getBytes(StandardCharsets.ISO_8859_1),
                "text/plain; charset='ISO-8859-1'"));
        server.createContext("/invalid", exchange -> writeBody(
                exchange, "Zażółć".getBytes(StandardCharsets.UTF_8),
                "text/plain; charset=NOT_A_REAL_CHARSET"));
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            assertEquals(CommonUtil.readStringFromUrl(new URL(baseUrl + "/quoted")), "café");
            assertEquals(CommonUtil.readStringFromUrl(new URL(baseUrl + "/single")), "café");
            assertEquals(CommonUtil.readStringFromUrl(new URL(baseUrl + "/invalid")), "Zażółć");
        } finally {
            server.stop(0);
        }
    }

    @Test
    public void createVariableWrapsSystemUtilitiesAsAScriptingVariable() {
        SystemUtilities utilities = new SystemUtilities(new ScraperContext());
        Variable converted = CommonUtil.createVariable(utilities);
        assertTrue(converted instanceof ScriptingVariable);
        assertEquals(converted.getWrappedObject(), utilities);
    }

    @Test
    public void createVariableUnwrapsNativeJavaObjectValues() {
        Context context = Context.enter();
        try {
            Scriptable scope = context.initStandardObjects();
            List<String> values = Arrays.asList("alpha", "beta");
            NativeJavaObject wrapped = new NativeJavaObject(scope, values, List.class);

            Variable converted = CommonUtil.createVariable(wrapped);

            assertTrue(converted instanceof ListVariable,
                    "An unwrapped Java List must become a ListVariable");
            assertEquals(converted.toString(), "alpha\nbeta");
        } finally {
            Context.exit();
        }
    }

    @Test
    public void findValueInCollectionMatchesEqualButDistinctInstances() {
        List<String> values = Arrays.asList("alpha", "beta", "gamma");
        assertEquals(CommonUtil.findValueInCollection(values, new String("beta")), 1);
        assertEquals(CommonUtil.findValueInCollection(values, new String("missing")), -1);
    }

    @Test
    public void tokenizeCanRetainOrDropTrailingAndWhitespaceOnlyTokens() {
        assertEquals(
                CommonUtil.tokenize("a,", ",", false, true),
                new String[] {"a", ""});
        assertEquals(
                CommonUtil.tokenize("a,", ",", false, false),
                new String[] {"a"});
        assertEquals(
                CommonUtil.tokenize("a, ,b", ",", true, false),
                new String[] {"a", "b"});
        assertEquals(
                CommonUtil.tokenize("a, ,b", ",", true, true),
                new String[] {"a", "", "b"});
    }

    @Test
    public void fullUrlNormalizesParentSegmentsAfterSchemePrefixing() {
        assertEquals(
                CommonUtil.fullUrl("example.com/dir/page.html", "../file.txt"),
                "http://example.com/dir/file.txt");
    }

    private static void writeBody(
            com.sun.net.httpserver.HttpExchange exchange, byte[] body, String contentType)
            throws java.io.IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(200, body.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}
