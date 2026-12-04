/*
 * Copyright (c) 2006-2025 the original author or authors.
 *
 * Redistribution and use of this software in source and binary forms,
 * with or without modification, are permitted provided that the following
 * conditions are met:
 *
 * * Redistributions of source code must retain the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above
 *   copyright notice, this list of conditions and the
 *   following disclaimer in the documentation and/or other
 *   materials provided with the distribution.
 *
 * * The name of Web-Harvest may not be used to endorse or promote
 *   products derived from this software without specific prior
 *   written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.services;

import java.util.List;
import java.util.Map;

/**
 * Represents an HTTP response.
 * 
 * <h2>Bug #39 Fix (v2.2.0): Binary Content Support</h2>
 * <p>
 * Added {@link #getBodyAsBinary()} method to support binary content downloads
 * without String conversion corruption.
 * </p>
 * 
 * @author Robert Bala
 * @since 2.1.0-SNAPSHOT
 * @version 2.2.0
 */
public interface HttpResponse {
    
    /**
     * Gets the response status code.
     * 
     * @return the status code
     */
    int getStatusCode();
    
    /**
     * Gets the response body as a string.
     * Use this for text content (HTML, JSON, XML, etc.).
     * 
     * @return the response body as String
     */
    String getBody();
    
    /**
     * Gets the response body as binary data.
     * Use this for binary content (images, PDFs, videos, etc.) to avoid
     * String conversion corruption.
     * 
     * <p>Bug #39 Fix: Added to support binary downloads when server sends
     * wrong Content-Type or when handling images without file extensions.</p>
     * 
     * @return the response body as byte array
     * @since 2.2.0
     */
    byte[] getBodyAsBinary();
    
    /**
     * Gets the response headers.
     * 
     * @return the response headers
     */
    Map<String, String> getHeaders();
    
    /**
     * Gets a specific header value.
     * 
     * @param name the header name
     * @return the header value, or null if not present
     */
    String getHeader(String name);

    /**
     * Gets all values received for a response header.
     *
     * <p>The default implementation preserves compatibility with existing
     * implementations by returning the existing single value as a singleton
     * list. Implementations that retain repeated response fields should
     * override this method to return every value in received order.</p>
     *
     * @param name the header name; lookup is case-insensitive when supported by the implementation
     * @return header values, or an empty list when the header is absent
     * @since 2.3.1
     */
    default List<String> getHeaderValues(final String name) {
        String value = getHeader(name);
        return value == null ? List.of() : List.of(value);
    }
    
    /**
     * Gets the content type of the response.
     * 
     * @return the content type
     */
    String getContentType();
    
    /**
     * Gets the character encoding of the response.
     * 
     * @return the character encoding
     */
    String getCharset();
}


