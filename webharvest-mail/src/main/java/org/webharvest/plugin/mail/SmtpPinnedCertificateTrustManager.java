/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.net.Socket;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Arrays;

import javax.net.ssl.SSLEngine;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Enforces an optional SHA-256 pin after PKIX trust (or instead of PKIX for pin-only mode).
 */
final class SmtpPinnedCertificateTrustManager extends X509ExtendedTrustManager {

    private final X509ExtendedTrustManager delegate;
    private final byte[] expectedPinSha256;
    private final boolean requireDelegateTrust;

    SmtpPinnedCertificateTrustManager(
            X509TrustManager delegate, byte[] expectedPinSha256, boolean requireDelegateTrust) {
        this.delegate = wrap(delegate);
        this.expectedPinSha256 = expectedPinSha256.clone();
        this.requireDelegateTrust = requireDelegateTrust;
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        delegate.checkClientTrusted(chain, authType);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        if (chain == null || chain.length == 0) {
            throw new CertificateException("No peer certificate chain presented for SMTP TLS pin check");
        }
        if (requireDelegateTrust) {
            delegate.checkServerTrusted(chain, authType);
        }
        if (!SmtpTlsTrustSupport.certificateMatchesPin(chain[0], expectedPinSha256)) {
            throw new CertificateException("SMTP server certificate does not match smtp-certificate-pin-sha256");
        }
        chain[0].checkValidity();
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return delegate.getAcceptedIssuers();
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
            throws CertificateException {
        delegate.checkClientTrusted(chain, authType, socket);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
            throws CertificateException {
        checkServerTrusted(chain, authType);
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
            throws CertificateException {
        delegate.checkClientTrusted(chain, authType, engine);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
            throws CertificateException {
        checkServerTrusted(chain, authType);
    }

    private static X509ExtendedTrustManager wrap(X509TrustManager delegate) {
        if (delegate instanceof X509ExtendedTrustManager extended) {
            return extended;
        }
        return new X509ExtendedTrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                delegate.checkClientTrusted(chain, authType);
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                delegate.checkServerTrusted(chain, authType);
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return delegate.getAcceptedIssuers();
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket)
                    throws CertificateException {
                delegate.checkClientTrusted(chain, authType);
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket)
                    throws CertificateException {
                delegate.checkServerTrusted(chain, authType);
            }

            @Override
            public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                    throws CertificateException {
                delegate.checkClientTrusted(chain, authType);
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                    throws CertificateException {
                delegate.checkServerTrusted(chain, authType);
            }
        };
    }

    @Override
    public String toString() {
        return "SmtpPinnedCertificateTrustManager{pin="
                + Arrays.toString(expectedPinSha256)
                + ", requireDelegateTrust="
                + requireDelegateTrust
                + '}';
    }
}