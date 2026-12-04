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

package org.webharvest.exception;

import java.util.Objects;

import org.webharvest.plugin.ExternalEffectDisposition;
import org.webharvest.plugin.ExternalEffectDispositionAware;

/**
 * Exception raised by the file-write plugin when execution fails and the
 * target effect can be described by a shared external-effect disposition.
 *
 * <p>The disposition describes publication or appending of the requested
 * target contents. Parent-directory creation and temporary staging files are
 * separate filesystem effects and are not represented by this value.</p>
 */
public class FileEffectException extends FileException implements ExternalEffectDispositionAware {

    private static final long serialVersionUID = 1L;

    private final ExternalEffectDisposition externalEffectDisposition;

    /**
     * Creates a file write exception with its best-known target-content outcome.
     *
     * @param message detail message describing the file-write execution failure
     * @param disposition best-known outcome of the target-content operation
     * @param cause underlying I/O or plugin failure
     * @throws NullPointerException if {@code disposition} is {@code null}
     */
    public FileEffectException(String message, ExternalEffectDisposition disposition, Throwable cause) {
        super(message, cause);
        this.externalEffectDisposition = Objects.requireNonNull(disposition, "disposition");
    }

    /**
     * Returns the best-known outcome of the target-content operation.
     *
     * @return the external-effect disposition; never {@code null}
     */
    @Override
    public ExternalEffectDisposition getExternalEffectDisposition() {
        return externalEffectDisposition;
    }
}
