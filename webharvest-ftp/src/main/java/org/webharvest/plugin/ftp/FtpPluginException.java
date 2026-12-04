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
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISING OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 */

package org.webharvest.plugin.ftp;

import java.util.Objects;
import org.webharvest.plugin.exceptions.PluginException;

/**
 * Exception for FTP plugin operations.
 * 
 * @author Robert Bala
 * @since 2.1.0
 */
public class FtpPluginException extends PluginException {

    /** Preserves the serialized form of the legacy exception class. */
    private static final long serialVersionUID = 8430032180204508113L;

    /**
     * Describes what is known about the remote effect of an FTP upload.
     */
    public enum TransferDisposition {
        /** The upload command was not started. */
        NOT_STARTED,
        /** The upload command is currently in progress. */
        IN_PROGRESS,
        /**
         * The server returned a successful transfer-completion reply. This confirms
         * protocol completion, not any stronger storage durability guarantee.
         */
        CONFIRMED,
        /**
         * The server returned a negative transfer result. Partial remote content may
         * still exist; this value does not imply rollback or retry safety.
         */
        FAILED,
        /**
         * The transfer started but no conclusive completion result was observed.
         * The remote effect may or may not have been committed.
         */
        UNKNOWN
    }

    private final TransferDisposition transferDisposition;

    static TransferDisposition disposition(final boolean started, final boolean confirmed, final boolean failed) {
        if (confirmed) {
            return TransferDisposition.CONFIRMED;
        }
        if (failed) {
            return TransferDisposition.FAILED;
        }
        return started ? TransferDisposition.UNKNOWN : TransferDisposition.NOT_STARTED;
    }

    /**
     * Creates an FTP plugin exception with a detail message.
     *
     * @param message description of the FTP operation failure
     */
    public FtpPluginException(final String message) {
        super(message);
        this.transferDisposition = null;
    }

    /**
     * Creates an FTP plugin exception that wraps the original failure.
     *
     * @param cause underlying cause of the FTP operation failure
     */
    public FtpPluginException(final Throwable cause) {
        super(cause);
        this.transferDisposition = null;
    }

    /**
     * Creates an FTP plugin exception with a detail message and original cause.
     *
     * @param message description of the FTP operation failure
     * @param cause underlying cause of the FTP operation failure
     */
    public FtpPluginException(final String message, final Throwable cause) {
        super(message, cause);
        this.transferDisposition = null;
    }

    /**
     * Creates an FTP plugin exception with an explicit upload outcome.
     *
     * @param message description of the FTP operation failure
     * @param transferDisposition known or uncertain remote upload disposition
     * @param cause underlying transport or plugin failure, or {@code null}
     * @throws NullPointerException if {@code transferDisposition} is {@code null}
     */
    public FtpPluginException(final String message, final TransferDisposition disposition, final Throwable cause) {
        super(message, cause);
        this.transferDisposition = Objects.requireNonNull(transferDisposition, "transferDisposition");
    }

    /**
     * Returns the remote upload disposition when this exception describes an upload.
     *
     * @return the upload disposition, or {@code null} for legacy non-upload exceptions
     */
    public TransferDisposition getTransferDisposition() {
        return transferDisposition;
    }
}














