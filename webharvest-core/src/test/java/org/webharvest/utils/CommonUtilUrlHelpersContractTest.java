package org.webharvest.utils;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertThrows;

import org.testng.annotations.Test;
import org.webharvest.exception.VariableException;

/**
 * Public compatibility contracts for URL resolution and query-value encoding.
 *
 * <p>These tests characterize the current {@link CommonUtil} behavior without
 * changing production URL semantics or requiring external network access.</p>
 */
public class CommonUtilUrlHelpersContractTest {

    @Test
    public void fullUrlReturnsAbsoluteHttpLinksUnchanged() {
        String http = "http://cdn.example.com/a/../image.png?size=large#preview";
        String https = "https://cdn.example.com/assets/image.png";

        assertEquals(CommonUtil.fullUrl("http://example.com/page.html", http), http);
        assertEquals(CommonUtil.fullUrl("https://example.com/page.html", https), https);
    }

    @Test
    public void fullUrlResolvesRootRelativeLinksFromTheAuthorityRoot() {
        assertEquals(
                CommonUtil.fullUrl("https://example.com/catalog/pages/current.html", "/images/item.png"),
                "https://example.com/images/item.png");
    }

    @Test
    public void fullUrlPreservesQueryAndFragmentWhenNormalizingRelativePath() {
        assertEquals(
                CommonUtil.fullUrl("https://example.com/a/b/page.html", "../assets/app.css?v=1#top"),
                "https://example.com/a/assets/app.css?v=1#top");
    }

    @Test
    public void encodeUrlReturnsEmptyForNullAndLeavesNoQueryUrlsUnchanged() {
        assertEquals(CommonUtil.encodeUrl(null, "UTF-8"), "");
        assertEquals(CommonUtil.encodeUrl("https://example.com/path#section", "UTF-8"),
                "https://example.com/path#section");
        assertEquals(CommonUtil.encodeUrl("https://example.com/path", "NOT_A_REAL_CHARSET"),
                "https://example.com/path");
        assertEquals(CommonUtil.encodeUrl("https://example.com/path?", "UTF-8"),
                "https://example.com/path?");
    }

    @Test
    public void encodeUrlEncodesMultipleParameterValuesAndPreservesNames() {
        String input = "https://example.com/search"
                + "?query=hello%20world"
                + "&city=Za%C5%BC%C3%B3%C5%82%C4%87"
                + "&hash=a%23b"
                + "&literal=%252F";

        String expected = "https://example.com/search"
                + "?query=hello+world"
                + "&city=Za%C5%BC%C3%B3%C5%82%C4%87"
                + "&hash=a%23b"
                + "&literal=%252F";

        assertEquals(CommonUtil.encodeUrl(input, "UTF-8"), expected);
    }

    @Test
    public void encodeUrlPreservesBareParametersEmptyValuesAndAdditionalEquals() {
        assertEquals(
                CommonUtil.encodeUrl("https://example.com/search?flag&empty=&equation=a=b", "UTF-8"),
                "https://example.com/search?flag&empty=&equation=a%3Db");
    }

    @Test
    public void encodeUrlCollapsesRepeatedAndTrailingParameterDelimiters() {
        assertEquals(
                CommonUtil.encodeUrl("https://example.com/search?a=1&&b=two&", "UTF-8"),
                "https://example.com/search?a=1&b=two");
    }

    @Test
    public void encodeUrlLeavesMalformedPercentEscapesUnchanged() {
        assertEquals(
                CommonUtil.encodeUrl("https://example.com/search?value=%ZZ", "UTF-8"),
                "https://example.com/search?value=%ZZ");
    }

    @Test
    public void encodeUrlRejectsUnsupportedCharsetWhenAQueryValueNeedsEncoding() {
        assertThrows(VariableException.class,
                () -> CommonUtil.encodeUrl("https://example.com/search?value=one", "NOT_A_REAL_CHARSET"));
    }
}
