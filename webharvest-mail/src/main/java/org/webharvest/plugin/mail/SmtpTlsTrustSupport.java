/*
 * Copyright (c) 2006-2026 the original author or authors.
 * All rights reserved.
 */
package org.webharvest.plugin.mail;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.webharvest.plugin.PluginConfiguration;
import org.webharvest.plugin.exceptions.PluginValidationException;

/**
 * Loads truststores / CA bundles and builds TLS socket factories for SMTP.
 */
final class SmtpTlsTrustSupport {

    private static final Pattern PIN_HEX = Pattern.compile("^[0-9a-f]{64}$");

    private SmtpTlsTrustSupport() {
    }

    static String normalizePinSha256(String raw) throws PluginValidationException {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(":", "");
        if (!PIN_HEX.matcher(normalized).matches()) {
            throw new PluginValidationException(
                    "smtp-certificate-pin-sha256 must be 64 hexadecimal characters (optional colon separators)");
        }
        return normalized;
    }

    static SmtpTlsTrustConfiguration resolveTrustConfiguration(PluginConfiguration configuration)
            throws PluginValidationException {
        boolean deprecatedTrust = SmtpMailSessionConfigurer.validateTrustServerCertificate(configuration);
        String storePath = trimToNull(configuration.getProperty(SmtpTlsTrustConfiguration.TRUST_STORE_PATH_ATT_NAME));
        String storeType = trimToNull(configuration.getProperty(SmtpTlsTrustConfiguration.TRUST_STORE_TYPE_ATT_NAME));
        String storePassword =
                configuration.getProperty(SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME);
        String pin = normalizePinSha256(
                configuration.getProperty(SmtpTlsTrustConfiguration.CERTIFICATE_PIN_SHA256_ATT_NAME));

        if (storePath != null && storeType == null) {
            throw new PluginValidationException(
                    "smtp-trust-store-type is required when smtp-trust-store-path is set "
                            + "(for example PKCS12, JKS, or PEM).");
        }
        if (storeType != null && storePath == null) {
            throw new PluginValidationException(
                    "smtp-trust-store-path is required when smtp-trust-store-type is set.");
        }
        if (storePassword != null && !storePassword.trim().isEmpty() && storePath == null) {
            throw new PluginValidationException(
                    "smtp-trust-store-password is only allowed with smtp-trust-store-path.");
        }
        if (deprecatedTrust && (storePath != null || pin != null)) {
            throw new PluginValidationException(
                    "smtp-trust-server-certificate cannot be combined with smtp-trust-store-* or "
                            + "smtp-certificate-pin-sha256; migrate to explicit trust attributes.");
        }

        return new SmtpTlsTrustConfiguration(deprecatedTrust, storePath, storeType, storePassword, pin);
    }

    static void validateTrustRequiresEncryptedTransport(
            SmtpTransportMode transportMode, SmtpTlsTrustConfiguration trustConfiguration)
            throws PluginValidationException {
        if (transportMode == SmtpTransportMode.PLAIN && trustConfiguration.hasExplicitTrust()) {
            throw new PluginValidationException(
                    "smtp-trust-store-* and smtp-certificate-pin-sha256 require "
                            + "smtp-transport=starttls or smtp-transport=tls.");
        }
    }

    static SSLSocketFactory createSocketFactory(
            SmtpTlsTrustConfiguration trustConfiguration, String resolvedTrustStorePath, char[] trustStorePassword)
            throws IOException, CertificateException {
        if (!trustConfiguration.hasExplicitTrust()) {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
        try {
            X509TrustManager delegate = buildDelegateTrustManager(
                    trustConfiguration, resolvedTrustStorePath, trustStorePassword);
            TrustManager[] trustManagers;
            if (trustConfiguration.hasCertificatePin()) {
                byte[] expectedPin = hexToBytes(trustConfiguration.certificatePinSha256Hex());
                trustManagers = new TrustManager[] {
                    new SmtpPinnedCertificateTrustManager(delegate, expectedPin, trustConfiguration.hasTrustStore())
                };
            } else {
                trustManagers = new TrustManager[] {delegate};
            }
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, trustManagers, null);
            return sslContext.getSocketFactory();
        } catch (NoSuchAlgorithmException e) {
            throw new CertificateException("TLS trust setup failed", e);
        } catch (CertificateException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to load SMTP TLS trust material from configured path", e);
        }
    }

    static boolean certificateMatchesPin(X509Certificate certificate, byte[] expectedPinSha256)
            throws CertificateException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] certificateDigest = digest.digest(certificate.getEncoded());
            if (MessageDigest.isEqual(certificateDigest, expectedPinSha256)) {
                return true;
            }
            digest.reset();
            byte[] publicKeyDigest = digest.digest(certificate.getPublicKey().getEncoded());
            return MessageDigest.isEqual(publicKeyDigest, expectedPinSha256);
        } catch (NoSuchAlgorithmException e) {
            throw new CertificateException("SHA-256 not available for certificate pin verification", e);
        }
    }

    private static X509TrustManager buildDelegateTrustManager(
            SmtpTlsTrustConfiguration trustConfiguration,
            String resolvedTrustStorePath,
            char[] trustStorePassword) throws Exception {
        if (!trustConfiguration.hasTrustStore()) {
            return platformTrustManager();
        }
        KeyStore trustStore = loadTrustStore(
                trustConfiguration.trustStoreType(), resolvedTrustStorePath, trustStorePassword);
        TrustManagerFactory factory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(trustStore);
        for (TrustManager trustManager : factory.getTrustManagers()) {
            if (trustManager instanceof X509TrustManager x509TrustManager) {
                return x509TrustManager;
            }
        }
        throw new CertificateException("No X509TrustManager for SMTP trust store");
    }

    private static X509TrustManager platformTrustManager() throws Exception {
        TrustManagerFactory factory =
                TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        for (TrustManager trustManager : factory.getTrustManagers()) {
            if (trustManager instanceof X509TrustManager x509TrustManager) {
                return x509TrustManager;
            }
        }
        throw new CertificateException("No platform X509TrustManager available");
    }

    private static KeyStore loadTrustStore(String storeType, String path, char[] password) throws Exception {
        String normalizedType = storeType.trim().toUpperCase(Locale.ROOT);
        if ("PEM".equals(normalizedType)) {
            return loadPemTrustAnchors(Path.of(path));
        }
        KeyStore keyStore = KeyStore.getInstance(normalizedType);
        try (InputStream inputStream = new BufferedInputStream(Files.newInputStream(Path.of(path)))) {
            char[] storePassword = password == null ? null : password;
            keyStore.load(inputStream, storePassword);
        }
        return keyStore;
    }

    private static KeyStore loadPemTrustAnchors(Path pemFile) throws Exception {
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        CertificateFactory certificateFactory = CertificateFactory.getInstance("X.509");
        try (InputStream inputStream = new BufferedInputStream(Files.newInputStream(pemFile))) {
            Collection<? extends Certificate> certificates = certificateFactory.generateCertificates(inputStream);
            int index = 0;
            for (Certificate certificate : certificates) {
                keyStore.setCertificateEntry("pem-anchor-" + index++, certificate);
            }
        }
        if (keyStore.size() == 0) {
            throw new CertificateException("PEM trust file contains no X.509 certificates: " + pemFile);
        }
        return keyStore;
    }

    private static byte[] hexToBytes(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            int offset = i * 2;
            bytes[i] = (byte) Integer.parseInt(hex.substring(offset, offset + 2), 16);
        }
        return bytes;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    static char[] resolveTrustStorePassword(String rawPassword) {
        if (rawPassword == null || rawPassword.trim().isEmpty()) {
            return null;
        }
        return rawPassword.toCharArray();
    }

    static List<String> supportedOptionalTrustAttributes() {
        List<String> names = new ArrayList<>();
        names.add(SmtpTlsTrustConfiguration.TRUST_STORE_PATH_ATT_NAME);
        names.add(SmtpTlsTrustConfiguration.TRUST_STORE_TYPE_ATT_NAME);
        names.add(SmtpTlsTrustConfiguration.TRUST_STORE_PASSWORD_ATT_NAME);
        names.add(SmtpTlsTrustConfiguration.CERTIFICATE_PIN_SHA256_ATT_NAME);
        return names;
    }
}