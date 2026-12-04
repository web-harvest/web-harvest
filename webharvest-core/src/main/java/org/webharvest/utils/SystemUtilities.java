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

import org.webharvest.exception.BaseException;
import org.webharvest.exception.UserException;
import org.webharvest.runtime.DynamicScopeContext;
import org.webharvest.runtime.variables.NodeVariable;
import org.webharvest.runtime.variables.Variable;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * Collection of useful constants and functions that are available in each
 * scraper context.
 */
@SuppressWarnings({"UnusedDeclaration"})
public class SystemUtilities {

    /** Variable containing a line-feed character. */
    public static final Variable lf = new NodeVariable("\n");
    /** Variable containing a horizontal-tab character. */
    public static final Variable tab = new NodeVariable("\t");
    /** Variable containing a carriage-return character. */
    public static final Variable cr = new NodeVariable("\r");
    /** Variable containing a single space character. */
    public static final Variable space = new NodeVariable(" ");
    /** Variable containing a double-quote character. */
    public static final Variable quot = new NodeVariable("\"");
    /** Variable containing a single-quote character. */
    public static final Variable apos = new NodeVariable("\'");
    /** Variable containing a backspace character. */
    public static final Variable backspace = new NodeVariable("\b");

    private DynamicScopeContext context;

    /**
     * Creates utilities bound to the supplied scraper context.
     *
     * @param context context used for variable lookup and definition
     */
    public SystemUtilities(DynamicScopeContext context) {
        this.context = context;
    }

    /**
     * Reports whether the named variable is defined in the current scraper context.
     *
     * @param varName name of the variable to look up
     * @return {@code true} if the context contains a non-null variable with that name
     */
    public boolean isVariableDefined(String varName) {
        return context.getVar(varName) != null;
    }

    /**
     * Returns the variable stored under the given name in the scraper context.
     *
     * @param varName name of the variable to look up
     * @return the variable, or {@code null} if it is not defined
     */
    public Variable getVar(String varName) {
        return context.getVar(varName);
    }

    /**
     * Defines a variable in the scraper context, optionally replacing an existing value.
     *
     * @param varName name of the variable to define
     * @param varValue value to convert to a WebHarvest variable
     * @param overwrite {@code true} to replace an existing value; {@code false} to keep it
     */
    public void defineVariable(String varName, Object varValue, boolean overwrite) {
        if (overwrite || context.getVar(varName) == null) {
            context.setLocalVar(varName, CommonUtil.createVariable(varValue));
        }
    }

    /**
     * Defines or replaces a variable in the scraper context.
     *
     * @param varName name of the variable to define
     * @param varValue value to convert to a WebHarvest variable
     */
    public void defineVariable(String varName, Object varValue) {
        defineVariable(varName, varValue, true);
    }

    /**
     * Returns the current date and time formatted with a {@link SimpleDateFormat} pattern.
     *
     * @param format date/time pattern, converted to a string before formatting
     * @return current date and time formatted with the supplied pattern
     * @throws BaseException if {@code format} is {@code null}
     * @throws IllegalArgumentException if {@code format} is not a valid date/time pattern
     */
    public String datetime(Object format) {
        if (format != null) {
            SimpleDateFormat formatter = new SimpleDateFormat(format.toString());
            return formatter.format(new Date());
        }

        throw new BaseException("Cannot return datetime for null format!");
    }

    /**
     * Returns the current date formatted as {@code yyyyMMdd}.
     *
     * @return current date in year-month-day digits without separators
     */
    public String date() {
        return datetime("yyyyMMdd");
    }

    /**
     * Returns the current time formatted as {@code HHmmss}.
     *
     * @return current time in hours, minutes, and seconds without separators
     */
    public String time() {
        return datetime("HHmmss");
    }

    /**
     * Escapes XML metacharacters (&amp;, &apos;, &quot;, &lt;, &gt;) using
     * their corresponding XML entity references.
     *
     * @param s value to convert to text and escape
     * @return text with XML metacharacters replaced by entity references
     * @throws BaseException if {@code s} is {@code null}
     */
    public String escapeXml(Object s) {
        if (s != null) {
            return CommonUtil.escapeXml(s.toString());
        }

        throw new BaseException("Cannot escape XML for null argumant!");
    }

    /**
     * Resolves a link against the URL of the page that contains it.
     * The link may be absolute or relative, as commonly found in {@code a} and {@code img} elements.
     *
     * @param pageUrl URL of the page containing the link
     * @param link absolute or relative link to resolve
     * @return resolved absolute URL
     * @throws BaseException if {@code pageUrl} or {@code link} is {@code null}
     */
    public String fullUrl(Object pageUrl, Object link) {
        if (pageUrl != null && link != null) {
            return CommonUtil.fullUrl(pageUrl.toString(), link.toString());
        }

        throw new BaseException("Cannot make full url for null argumants!");
    }

    /**
     * Returns the final path component, using either slash style as a separator.
     * A path ending in a separator produces an empty string.
     *
     * @param path path from which to extract the filename
     * @return final path component, or the original path when it has no separator
     * @throws NullPointerException if {@code path} is {@code null}
     */
    public String getFilename(String path) {
        int index = Math.max(path.lastIndexOf("\\"), path.lastIndexOf("/"));
        if (index >= 0 && index < path.length() - 1) {
            return path.substring(index + 1);
        } else if (index >= 0 && index == path.length() - 1) {
            // Path ends with separator, return empty string
            return "";
        } else {
            return path;
        }
    }

    /**
     * Raises a user-level error with the supplied message.
     *
     * @param message message describing the error
     * @throws UserException always, with {@code message} as its detail
     */
    public void error(String message) {
        throw new UserException(message);
    }

    /**
     * Returns the number of records processed in the current context.
     * This is a placeholder implementation that returns 0.
     * In a real implementation, this would track the actual number of processed records.
     *
     * @return always {@code 0} in the current implementation
     */
    public int recordCount() {
        // For now, return 0 as a placeholder
        // In a real implementation, this would need to track processed records
        return 0;
    }

}