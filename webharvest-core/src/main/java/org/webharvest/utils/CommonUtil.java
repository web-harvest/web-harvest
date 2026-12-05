/*  Copyright (c) 2006-2025 the original author or authors.
    All rights reserved.

    Redistribution and use of this software in source and binary forms,
    with or without modification, are permitted provided that the following
    conditions are met:

    * Redistributions of source code must retain the above
      copyright notice, this list of conditions and the
      following disclaimer.

    * Redistributions in binary form must reproduce the above
      copyright notice, this list of conditions and the
      following disclaimer in the documentation and/or other
      materials provided with the distribution.

    * The name of Web-Harvest may not be used to endorse or promote
      products derived from this software without specific prior
      written permission.

    THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
    AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
    IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
    ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
    LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
    CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
    SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
    INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
    CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
    ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
    POSSIBILITY OF SUCH DAMAGE.

    You can contact Vladimir Nikic by sending e-mail to
    nikic_vladimir@yahoo.com. Please include the word "Web-Harvest" in the
    subject line.
*/
package org.webharvest.utils;

import net.sf.saxon.om.Item;
import net.sf.saxon.om.NodeInfo;
import net.sf.saxon.query.QueryResult;
import net.sf.saxon.trans.XPathException;
import net.sf.saxon.type.Type;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.webharvest.exception.VariableException;
import org.webharvest.runtime.variables.*;

import javax.xml.transform.OutputKeys;
import javax.xml.transform.stream.StreamResult;
import java.io.*;
import java.net.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Provides basic evaluation utilities for paths, values, XML, URLs and files.
 */
public class CommonUtil {

    private static final Pattern CHARSET_PARAMETER_PATTERN = Pattern.compile(
            "(?i)(?:^|;)\\s*charset\\s*=\\s*(?:\"([^\"]+)\"|'([^']+)'|([^;\\s]+))");

    private static final Properties DEFAULT_OUTPUT_PROPERTIES = new Properties();

    static {
        DEFAULT_OUTPUT_PROPERTIES.setProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        DEFAULT_OUTPUT_PROPERTIES.setProperty(OutputKeys.INDENT, "yes");
    }

    /**
     * Holds the two integer coordinates or bounds of a parsed pair.
     */
    public static class IntPair {

        /** First value in the pair. */
        public int x;

        /** Second value in the pair. */
        public int y;

        /** Creates a pair whose values are initially zero. */
        public IntPair() {
        }

        /**
         * Creates a pair with the supplied values.
         *
         * @param x first value
         * @param y second value
         */
        public IntPair(int x, int y) {
            this.x = x;
            this.y = y;
        }

        /**
         * Returns a readable representation of both values.
         *
         * @return the pair formatted as {@code x = <value>, y = <value>}
         */
        public String toString() {
            return "x = " + x + ", y = " + y;
        }

        /**
         * Parses a single integer or a separator-delimited pair into this instance.
         * Missing lower bounds default to {@code 1}; missing upper bounds use
         * {@code maxValue}. A single integer is assigned to both values.
         *
         * @param s integer or pair text to parse
         * @param separator character separating the two values
         * @param maxValue value used when the upper bound is omitted
         * @throws NumberFormatException if a non-empty bound is not an integer
         * @throws NullPointerException if {@code s} is {@code null}
         */
        public void defineFromString(String s, char separator, int maxValue) {
            int columnIndex = s.indexOf(separator);
            if (columnIndex == -1) {
                y = x = Integer.parseInt(s);
            } else {
                if (columnIndex == 0) {
                    x = 1;
                    String s2 = s.substring(1);
                    y = "".equals(s2) ? maxValue : Integer.parseInt(s2);
                } else if (columnIndex == s.length() - 1) {
                    x = Integer.parseInt(s.substring(0, s.length() - 1));
                    y = maxValue;
                } else {
                    String s1 = s.substring(0, columnIndex);
                    String s2 = s.substring(columnIndex + 1);
                    x = "".equals(s1) ? 1 : Integer.parseInt(s1);
                    y = "".equals(s2) ? maxValue : Integer.parseInt(s2);
                }
            }
        }
    }

    /**
     * Tests whether an object's string representation is null, empty or whitespace-only.
     *
     * @param o object to convert to a string
     * @return {@code true} when the converted value is blank; {@code false} otherwise
     */
    public static boolean isEmptyString(Object o) {
        return StringUtils.isBlank(ObjectUtils.toString(o));
    }

    /**
     * Returns an object's string representation, or a default when the object is null.
     *
     * @param value object to convert
     * @param defaultValue string returned when {@code value} is {@code null}
     * @return the converted value or {@code defaultValue}
     */
    public static String nvl(Object value, String defaultValue) {
        return ObjectUtils.toString(value, defaultValue);
    }

    /**
     * Normalizes Windows path separators to forward slashes.
     *
     * @param filePath path to normalize
     * @return the normalized path, or {@code null} when {@code filePath} is null
     */
    public static String adaptFilename(String filePath) {
        return filePath == null ? null : filePath.replace('\\', '/');
    }

    /**
     * Tests whether a string is null or has zero length.
     *
     * @param s string to test
     * @return {@code true} when {@code s} is null or empty; whitespace is not treated as empty
     */
    public static boolean isEmpty(String s) {
        return StringUtils.isEmpty(s);
    }

    /**
     * Checks if given string is valid XML identifier, i.e. it can be valid XML tag
     * or attribute name.
     *
     * @param name String to be checked
     * @return True if string is valid XML identifier, false otherwise.
     */
    public static boolean isValidXmlIdentifier(String name) {
        if (!isEmpty(name)) {
            if (Character.isJavaIdentifierStart(name.charAt(0))) {
                for (int i = 1; i < name.length(); i++) {
                    char ch = name.charAt(i);
                    if (!Character.isJavaIdentifierPart(ch) && ch != '-') {
                        return false;
                    }
                }
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if specified file path is absolute. Criteria for recogning absolute file paths is
     * that i starts with /, \, or X: where X is some letter.
     *
     * @param path file path to classify
     * @return {@code true} if the path is absolute; {@code false} otherwise
     */
    public static boolean isPathAbsolute(String path) {
        if (path == null) {
            return false;
        }

        path = adaptFilename(path);
        int len = path.length();

        return (len >= 1 && path.startsWith("/")) ||
                (len >= 2 && Character.isLetter(path.charAt(0)) && path.charAt(1) == ':');
    }

    /**
     * For the given working path and file path returns absolute file path.
     *
     * @param workingPath absolute or relative base directory
     * @param filePath path to resolve against {@code workingPath} when it is relative
     * @return absolute form of {@code filePath} according to {@code workingPath}
     */
    public static String getAbsoluteFilename(String workingPath, String filePath) {
        filePath = adaptFilename(filePath);

        // if file path is absolute, then return only filePath parameter
        if (isPathAbsolute(filePath)) {
            return filePath;
        } else {
            workingPath = adaptFilename(workingPath);
            if (workingPath.endsWith("/")) {
                workingPath = workingPath.substring(0, workingPath.length() - 1);
            }
            return workingPath + "/" + filePath;
        }
    }

    /**
     * Extracts the directory portion of a path after normalizing separators.
     *
     * @param path path whose directory portion is required
     * @return path prefix before the final separator
     */
    public static String getDirectoryFromPath(String path) {
        path = adaptFilename(path);
        int index = path.lastIndexOf("/");

        return path.substring(0, index);
    }

    /**
     * Extracts the final path component after either slash style.
     *
     * @param path path whose final component is required
     * @return text after the final slash or backslash, or the original path when no separator exists
     */
    public static String getFileFromPath(String path) {
        int i1 = path.lastIndexOf("/");
        int i2 = path.lastIndexOf("\\");
        if (i1 > i2) {
            return path.substring(i1 + 1);
        }
        return path.substring(i2 + 1);
    }

    private static AtomicReference<String> cachedBlankString = new AtomicReference<String>(StringUtils.repeat(" ", 128));

    /**
     * Helper method deciding about the indent for logger for currently
     * invoked processor.
     *
     * @deprecated Provides unnecessary complexity for logging facility.
     * @param length actually the currently invoked processor level
     * @return an empty string when {@code length} is less than one; otherwise four spaces
     *         per processor level before the current level
     */
    @Deprecated
    public static String indent(int length) {
        // FIXME rbala (moved code responsible for computation of indent for particular nested processor level from AbstractProcessor
        if (length < 1) {
            return "";
        }
        final int level = ((length - 1) * 4);

        String blankString;
        while ((blankString = cachedBlankString.get()).length() < level) {
            cachedBlankString.compareAndSet(blankString, StringUtils.repeat(" ", (blankString.length() * 3) / 2 + 1));
        }
        return blankString.substring(0, level);
    }

    /**
     * Encode URL parameter value.
     * 
     * Bug #55 Fix: '#' character is now properly encoded as %23.
     * 
     * Before: '#' was left unencoded, causing URL truncation at fragment separator
     * After: '#' is encoded as %23 in parameter values
     * 
     * @param value Parameter value to encode
     * @param charset Character encoding
     * @return Encoded parameter value
     * @throws UnsupportedEncodingException if charset is not supported
     */
    private static String encodeUrlParam(String value, String charset) throws UnsupportedEncodingException {
        if (value == null) {
            return "";
        }

        try {
            String decoded = URLDecoder.decode(value, charset);

            StringBuilder result = new StringBuilder();
            for (int i = 0; i < decoded.length(); i++) {
                char ch = decoded.charAt(i);
                // Bug #55 Fix: Encode '#' as %23 (was previously left unencoded)
                // '#' in parameter values must be encoded to prevent URL truncation
                result.append(URLEncoder.encode(String.valueOf(ch), charset));
            }

            return result.toString();
        } catch (IllegalArgumentException e) {
            return value;
        }
    }

    /**
     * Encodes URL query parameter values while preserving parameter names.
     * The URL is returned unchanged when it has no query; a null URL produces
     * an empty string. Parameters are separated by {@code &}; values are
     * decoded and re-encoded with the requested charset.
     *
     * @param url URL whose query values should be encoded
     * @param charset character encoding used for parameter values
     * @return URL with encoded query values
     * @throws VariableException if the requested charset is unsupported
     */
    public static String encodeUrl(String url, String charset) {
        if (url == null) {
            return "";
        }

        int index = url.indexOf("?");
        if (index >= 0) {
            try {
                StringBuilder result = new StringBuilder(url.substring(0, index + 1));
                String paramsPart = url.substring(index + 1);
                StringTokenizer tokenizer = new StringTokenizer(paramsPart, "&");
                while (tokenizer.hasMoreTokens()) {
                    String definition = tokenizer.nextToken();
                    int eqIndex = definition.indexOf("=");
                    if (eqIndex >= 0) {
                        String paramName = definition.substring(0, eqIndex);
                        String paramValue = definition.substring(eqIndex + 1);
                        result.append(paramName).append('=').append(encodeUrlParam(paramValue, charset)).append('&');
                    } else {
                        result.append(encodeUrlParam(definition, charset)).append('&');
                    }
                }

                return result.charAt(result.length() - 1) == '&'
                        ? result.substring(0, result.length() - 1)
                        : result.toString();

            } catch (UnsupportedEncodingException e) {
                throw new VariableException("Charset " + charset + " is not supported!", e);
            }
        }

        return url;
    }

    /**
     * Checks if specified string value represents boolean true value.
     *
     * @param value string value to inspect
     * @return {@code true} for {@code "1"}, {@code "true"} or {@code "yes"} (case-insensitive
     *         for words); {@code false} for all other values, including {@code null}
     */
    public static boolean isBooleanTrue(String value) {
        return value != null && ("1".equals(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value));

    }

    /**
     * Reads a boolean value from a string.
     *
     * @param value text to parse
     * @param defaultValue value returned when the text is not recognized
     * @return {@code true} for {@code "1"}, {@code "true"} or {@code "yes"} (case-insensitive
     *         for words); {@code false} for {@code "0"}, {@code "false"} or {@code "no"} (case-insensitive
     *         for words); otherwise {@code defaultValue}
     */
    public static Boolean getBooleanValue(String value, Boolean defaultValue) {
        if ("1".equals(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value)) {
            return true;
        } else if ("0".equals(value) || "false".equalsIgnoreCase(value) || "no".equalsIgnoreCase(value)) {
            return false;
        }

        return defaultValue;
    }

    /**
     * Reads an integer value from a string.
     *
     * @param value text to parse as a decimal integer
     * @param defaultValue value returned when parsing fails
     * @return parsed integer, or {@code defaultValue} when the input is not a valid integer
     */
    public static int getIntValue(String value, int defaultValue) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * Reads a double-precision value from a string.
     *
     * @param value text to parse as a double
     * @param defaultValue value returned when the input is null or cannot be parsed
     * @return parsed double, or {@code defaultValue} when parsing fails
     */
    public static double getDoubleValue(String value, double defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * Escapes XML metacharacters (&amp;, &apos;, &quot;, &lt;, &gt;) using
     * their corresponding XML entity references. Existing recognized entity
     * references are preserved.
     *
     * @param s text to escape
     * @return escaped text, or {@code null} when {@code s} is {@code null}
     */
    public static String escapeXml(String s) {
        if (s != null) {
            StringBuilder result = new StringBuilder(s);
            int index = 0;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '&') {
                    String sub = s.substring(i);
                    if (!sub.startsWith("&amp;") &&
                            !sub.startsWith("&apos;") &&
                            !sub.startsWith("&gt;") &&
                            !sub.startsWith("&lt;") &&
                            !sub.startsWith("&quot;")) {
                        result.replace(index, index + 1, "&amp;");
                        index += 5;
                    } else {
                        index++;
                    }
                } else if (ch == '\'') {
                    result.replace(index, index + 1, "&apos;");
                    index += 6;
                } else if (ch == '>') {
                    result.replace(index, index + 1, "&gt;");
                    index += 4;
                } else if (ch == '<') {
                    result.replace(index, index + 1, "&lt;");
                    index += 4;
                } else if (ch == '\"') {
                    result.replace(index, index + 1, "&quot;");
                    index += 6;
                } else {
                    index++;
                }
            }

            return result.toString();
        }

        return null;
    }

    /**
     * Serializes an XPath or XQuery result item using Saxon.
     * Document and element nodes are serialized with the default output
     * properties overridden by the supplied properties; other items use their
     * string value.
     *
     * @param item result item to serialize
     * @param outputProperties serialization properties applied to node items
     * @return serialized node or the item's string value
     * @throws XPathException if Saxon cannot serialize the node
     */
    public static String serializeItem(Item item, Properties outputProperties) throws XPathException {
        if (item instanceof NodeInfo) {
            int type = ((NodeInfo) item).getNodeKind();
            if (type == Type.DOCUMENT || type == Type.ELEMENT) {


                final Properties props = new Properties(DEFAULT_OUTPUT_PROPERTIES);
                props.putAll(outputProperties);

                StringWriter stringWriter = new java.io.StringWriter();
                QueryResult.serialize((NodeInfo) item, new StreamResult(stringWriter), props);
                stringWriter.flush();
                return stringWriter.toString().replaceAll(" xmlns=\"http\\://www.w3.org/1999/xhtml\"", "");
            }
        }

        return item.getStringValue();
    }

    /**
     * Reads a file into a string using the requested character encoding.
     * An empty file produces an empty string; files larger than the maximum
     * supported string buffer are rejected.
     *
     * @param file file to read
     * @param encoding character encoding name
     * @return file contents as a string
     * @throws IOException if the file is missing, too large or cannot be read
     */
    public static String readStringFromFile(File file, String encoding) throws IOException {
        if (!file.exists()) {
            throw new IOException("File doesn't exist!");
        }

        long fileLen = file.length();
        if (fileLen <= 0L) {
            if (file.exists()) {
                return ""; // empty file
            }
            return null; // all other file len problems
        }
        if (fileLen > Integer.MAX_VALUE) { // max String size
            throw new IOException("File too big for loading into a String!");
        }

        FileInputStream fis = null;
        InputStreamReader isr = null;
        BufferedReader brin = null;

        int length = (int) fileLen;
        char[] buf = null;
        int realSize = 0;
        try {
            fis = new FileInputStream(file);
            isr = new InputStreamReader(fis, encoding);
            brin = new BufferedReader(isr, 64 * 1024);
            buf = new char[length];
            int c;
            while ((c = brin.read()) != -1) {
                buf[realSize] = (char) c;
                realSize++;
            }
        } finally {
            if (brin != null) {
                brin.close();
                isr = null;
                fis = null;
            }
            if (isr != null) {
                isr.close();
                fis = null;
            }
            if (fis != null) {
                fis.close();
            }
        }
        return new String(buf, 0, realSize);
    }

    /**
     * Saves specified content to the file with specified charset.
     *
     * @param file destination file, created or truncated before writing
     * @param content text to write
     * @param charset character encoding name
     * @throws IOException if the file cannot be opened or written
     * @throws UnsupportedEncodingException if the requested charset is unsupported
     */
    public static void saveStringToFile(File file, String content, String charset) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            byte[] data = content.getBytes(charset);
            out.write(data);
            out.flush();
        }
    }

    /**
     * Reads the complete contents of a file into a byte array.
     *
     * @param file file to read
     * @return all file bytes in their original order
     * @throws IOException if the file cannot be opened, is too large or cannot be read completely
     */
    public static byte[] readBytesFromFile(File file) throws IOException {
        try (FileInputStream fileinputstream = new FileInputStream(file)) {
            long l = file.length();

            if (l > Integer.MAX_VALUE) {
                throw new IOException("File too big for loading into a byte array!");
            }

            byte byteArray[] = new byte[(int) l];

            int i = 0;

            for (int j; (i < byteArray.length) && (j = fileinputstream.read(byteArray, i, byteArray.length - i)) >= 0; i += j) {
            }

            if (i < byteArray.length) {
                throw new IOException("Could not completely read the file " + file.getName());
            }
            return byteArray;
        }
    }

    /**
     * Checks if specified link is full URL.
     *
     * @param link link value to classify
     * @return {@code true} if the link is an absolute URL; {@code false} otherwise
     */
    public static boolean isFullUrl(String link) {
        if (link == null) {
            return false;
        }
        try {
            new URL(link);
            return true;
        } catch (MalformedURLException e) {
            return false;
        }
    }

    /**
     * Creates full URL from page URL and relative link.
     * Handles relative links, absolute paths, query parameters, and parent directory references.
     * Links can be full URLs, absolute paths, or relative paths as found in A or IMG tags.
     * 
     * <h4>Bug #7 Fix (v2.2.0): Parent Directory Normalization</h4>
     * <p>
     * <strong>Issue:</strong> Parent directory references ("..") were not normalized,
     * resulting in URLs like {@code http://example.com/foo/../bar.htm}.
     * Some servers (IIS) don't handle ".." in URLs and close connections.
     * </p>
     * <p>
     * <strong>Fix:</strong> Normalize path by resolving ".." and "." segments,
     * similar to how browsers handle relative URLs.
     * </p>
     * 
     * @param pageUrl Base page URL
     * @param link Relative or absolute link
     * @return Normalized full URL
     * @since 1.0
     */
    public static String fullUrl(String pageUrl, String link) {
        if (isFullUrl(link)) {
            return link;
        } else if (link != null && link.startsWith("?")) {
            int qindex = pageUrl.indexOf('?');
            int len = pageUrl.length();
            if (qindex < 0) {
                return pageUrl + link;
            } else if (qindex == len - 1) {
                return pageUrl.substring(0, len - 1) + link;
            } else {
                return pageUrl + "&" + link.substring(1);
            }
        }

        boolean isLinkAbsolute = link.startsWith("/");

        if (!isFullUrl(pageUrl)) {
            pageUrl = "http://" + pageUrl;
        }

        int slashIndex = isLinkAbsolute ? pageUrl.indexOf("/", 8) : pageUrl.lastIndexOf("/");
        if (slashIndex <= 8) {
            pageUrl += "/";
        } else {
            pageUrl = pageUrl.substring(0, slashIndex + 1);
        }

        String fullUrl = isLinkAbsolute ? pageUrl + link.substring(1) : pageUrl + link;
        
        // Bug #7 Fix: Normalize path (resolve ".." and ".")
        return normalizePath(fullUrl);
    }
    
    /**
     * Normalizes URL path by resolving ".." (parent) and "." (current) directory references.
     * 
     * Bug #7 Fix: This prevents URLs like "http://example.com/foo/../bar.htm"
     * which cause problems with IIS servers.
     * 
     * @param url URL to normalize
     * @return Normalized URL with ".." and "." resolved
     * @since 2.2.0
     */
    private static String normalizePath(String url) {
        if (url == null || !url.contains("/")) {
            return url;
        }
        
        // Quick check: if no ".." or "." in URL, return as-is (performance optimization)
        if (!url.contains("..") && !url.contains("./")) {
            return url;
        }
        
        // Split URL into protocol+host and path
        int protocolEnd = url.indexOf("://");
        if (protocolEnd < 0) {
            return url; // Not a valid URL, return as-is
        }
        
        int pathStart = url.indexOf("/", protocolEnd + 3);
        if (pathStart < 0) {
            return url; // No path, just domain
        }
        
        String baseUrl = url.substring(0, pathStart);
        String path = url.substring(pathStart);
        
        // Split path into segments
        String[] segments = path.split("/");
        java.util.List<String> normalizedSegments = new java.util.ArrayList<>();
        
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment)) {
                // Skip empty segments and current directory references
                continue;
            } else if ("..".equals(segment)) {
                // Parent directory: remove last segment (if exists)
                if (!normalizedSegments.isEmpty()) {
                    normalizedSegments.remove(normalizedSegments.size() - 1);
                }
                // If normalizedSegments is empty, we're at root - ignore ".."
            } else {
                // Normal segment: add to result
                normalizedSegments.add(segment);
            }
        }
        
        // Rebuild path
        if (normalizedSegments.isEmpty()) {
            return baseUrl + "/";
        }
        
        StringBuilder normalizedPath = new StringBuilder(baseUrl);
        for (String segment : normalizedSegments) {
            normalizedPath.append("/").append(segment);
        }
        
        return normalizedPath.toString();
    }

    /**
     * Creates appropriate Variable instance from given value.
     * Handles various types including JavaScript NativeJavaObject.
     * For collections and arrays ListVariable instance is returned,
     * for null it is an EmptyVariable, and for others it is NodeVariable
     * that wraps specified object.
     * 
     * <h4>Bug #29 Fix (v2.2.0): NativeJavaObject Support</h4>
     * <p>
     * <strong>Issue:</strong> Script processor with JavaScript returns NativeJavaObject,
     * but createVariable didn't unwrap it, causing it to be stored as-is in NodeVariable.
     * </p>
     * <p>
     * <strong>Fix:</strong> Detect NativeJavaObject and unwrap to underlying Java object
     * before creating NodeVariable.
     * </p>
     * 
     * @param value Object to convert to Variable
     * @return Appropriate Variable instance
     * @since 1.0
     */
    public static Variable createVariable(Object value) {
        if (value instanceof Variable) {
            return (EmptyVariable.INSTANCE == value || ((Variable) value).isEmpty())
                    ? EmptyVariable.INSTANCE
                    : (Variable) value;
        } else if (value == null || value instanceof String && StringUtils.isEmpty((String) value)) {
            return EmptyVariable.INSTANCE;
        } else if (value instanceof Collection) {
            return new ListVariable((Collection) value);
        } else if (value instanceof Object[]) {
            return new ListVariable(Arrays.asList((Object[]) value));
        } else if (value instanceof SystemUtilities) {
            return new ScriptingVariable(value);
        } else if (value.getClass().getName().equals("org.mozilla.javascript.NativeJavaObject")) {
            // Bug #29 Fix: Handle NativeJavaObject from JavaScript/Rhino
            // Use reflection to avoid compile-time dependency on Rhino
            try {
                Object unwrapped = value.getClass().getMethod("unwrap").invoke(value);
                // Recursively call createVariable to handle the unwrapped object correctly
                // (e.g., if unwrapped is a List, it should create ListVariable)
                return createVariable(unwrapped);
            } catch (Exception e) {
                // If unwrap fails, fall back to wrapping as-is
                return new NodeVariable(value);
            }
        } else {
            return new NodeVariable(value);
        }
    }

    /**
     * Reads the response body from a URL using its declared charset or UTF-8 fallback.
     *
     * @param url URL to open and read
     * @return response body as a string
     * @throws IOException if the connection cannot be opened or the response cannot be read
     */
    public static String readStringFromUrl(URL url) throws IOException {
        URLConnection connection = url.openConnection();
        Charset charset = resolveCharset(connection.getContentType());
        StringBuilder buffer = new StringBuilder();

        try (BufferedReader in = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), charset))) {
            char[] chars = new char[4096];
            int count;
            while ((count = in.read(chars)) != -1) {
                buffer.append(chars, 0, count);
            }
        }

        return buffer.toString();
    }

    private static Charset resolveCharset(String contentType) {
        if (contentType != null) {
            Matcher matcher = CHARSET_PARAMETER_PATTERN.matcher(contentType);
            if (matcher.find()) {
                String charsetName = matcher.group(1);
                if (charsetName == null) {
                    charsetName = matcher.group(2);
                }
                if (charsetName == null) {
                    charsetName = matcher.group(3);
                }
                try {
                    return Charset.forName(charsetName.trim());
                } catch (IllegalArgumentException ignored) {
                    // An invalid or unsupported declaration uses the deterministic UTF-8 fallback.
                }
            }
        }
        return StandardCharsets.UTF_8;
    }

    /**
     * Counts number of specified characters in give text.
     *
     * @param text Text to be parsed
     * @param ch   Character to be counted
     * @param from Text offset
     * @param to   Text end
     * @return Number of character occurences in given text.
     */
    public static int countChars(String text, char ch, int from, int to) {
        int textLen = text.length();
        if (from < 0) {
            from = 0;
        }
        if (to >= textLen) {
            to = textLen - 1;
        }

        int count = 0;
        for (int i = from; i <= to; i++) {
            if (text.charAt(i) == ch) {
                count++;
            }
        }

        return count;
    }

    /**
     * Checks whether a string exists in the given array using the requested case comparison.
     *
     * <p>When {@code caseSensitive} is {@code true}, entries are compared using
     * {@link String#equals(Object)}. When it is {@code false}, entries are compared using
     * {@link String#equalsIgnoreCase(String)}, which performs locale-independent,
     * case-insensitive comparison.</p>
     *
     * <p>A {@code null} array or search string returns {@code false}; {@code null} array
     * entries never match.</p>
     *
     * @param array         array of strings to search
     * @param s             string to look for in the array
     * @param caseSensitive {@code true} for exact, case-sensitive matching;
     *                      {@code false} to ignore case
     * @return {@code true} if a non-null array entry matches according to
     *         {@code caseSensitive}; {@code false} otherwise
     */
    public static boolean existsInStringArray(String[] array, String s, boolean caseSensitive) {
        if (s != null && array != null) {
            for (String e : array) {
                if (caseSensitive ? s.equals(e) : s.equalsIgnoreCase(e)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Tokenize given string for specified delimiter(s).
     *
     * @param s          String to be tokenized
     * @param delimiters Delimiter character(s)
     * @return Array of token strings
     */
    public static String[] tokenize(String s, String delimiters) {
        if (s == null) {
            return new String[]{};
        }

        StringTokenizer tokenizer = new StringTokenizer(s, delimiters);
        String result[] = new String[tokenizer.countTokens()];
        int index = 0;
        while (tokenizer.hasMoreTokens()) {
            result[index++] = tokenizer.nextToken();
        }

        return result;
    }

    /**
     * Splits a string using any character in the delimiter set.
     * Optionally trims tokens and retains empty tokens produced by consecutive
     * delimiters or a trailing delimiter. A leading delimiter does not create
     * a leading empty token. A null input string produces an empty array.
     *
     * @param s string to split
     * @param delimiters characters treated as delimiters
     * @param trimTokens whether to trim each non-empty token
     * @param allowEmptyTokens whether to retain empty tokens between or after delimiters
     * @return tokens in their original order
     */
    public static String[] tokenize(String s, String delimiters, boolean trimTokens, boolean allowEmptyTokens) {
        if (s == null) {
            return new String[]{};
        }

        StringTokenizer tokenizer = new StringTokenizer(s, delimiters, true);
        List<String> tokenList = new LinkedList<String>();
        boolean lastWasSeparator = false;
        while (tokenizer.hasMoreTokens()) {
            String token = tokenizer.nextToken();
            boolean isSeparator = delimiters.indexOf(token) >= 0;
            if (trimTokens) {
                token = token.trim();
            }
            if (isSeparator) {
                if (lastWasSeparator && allowEmptyTokens) {
                    tokenList.add("");
                }
            } else if (!"".equals(token) || allowEmptyTokens) {
                tokenList.add(token);
            }
            lastWasSeparator = isSeparator;
        }
        if (lastWasSeparator && allowEmptyTokens) {
            tokenList.add("");
        }

        return tokenList.toArray(new String[tokenList.size()]);
    }

    /**
     * For the given string creates valid identifier name. All invalid characters
     * are transformed to underscores, and valid characters are preserved.
     *
     * @param value String to be transformed to valid identifier
     * @return Valid identifier name made of specified string.
     */
    public static String getValidIdentifier(String value) {
        if (value == null) {
            return "_";
        }
        StringBuilder validIdentifier = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if ((i == 0 && !Character.isJavaIdentifierStart(ch)) || !Character.isJavaIdentifierPart(ch)) {
                ch = '_';
            }
            validIdentifier.append(ch);
        }
        return validIdentifier.length() == 0 ? "_" : validIdentifier.toString();
    }

    /**
     * Searches a collection for the first element equal to the requested value.
     *
     * @param c     Collection to be searched
     * @param value Object searched for
     * @return First index in collection of object found, or -1 if collection doesn't contain it
     */
    public static int findValueInCollection(Collection c, Object value) {
        Iterator iterator = c.iterator();
        int index = 0;
        while (iterator.hasNext()) {
            Object curr = iterator.next();
            if (value == curr || (value != null && curr != null && value.equals(curr))) {
                return index;
            }
            index++;
        }
        return -1;
    }

}
