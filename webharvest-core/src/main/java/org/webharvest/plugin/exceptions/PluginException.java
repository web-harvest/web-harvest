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
package org.webharvest.plugin.exceptions;

/**
 * Base checked exception for failures reported by plugin APIs.
 *
 * <p>Specialized plugin exceptions may add structured details while retaining
 * this common checked-exception type.</p>
 *
 * @author Robert Bala
 * @since 2.1.0
 */
public class PluginException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Creates a plugin failure with a detail message.
     *
     * @param message human-readable failure message; may be {@code null}
     */
    public PluginException(String message) {
        super(message);
    }

    /**
     * Creates a plugin failure with a detail message and underlying cause.
     *
     * @param message human-readable failure message; may be {@code null}
     * @param cause underlying cause; may be {@code null}
     */
    public PluginException(String message, Throwable cause) {
        super(message, cause);
    }

    /**
     * Creates a plugin failure with an underlying cause.
     *
     * @param cause underlying cause; may be {@code null}
     */
    public PluginException(Throwable cause) {
        super(cause);
    }
}


