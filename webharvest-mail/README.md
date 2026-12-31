# WebHarvest Mail Module

Email sending support for WebHarvest with explicit SMTP transport and authentication contracts.

## Features

- **Plain and encrypted SMTP**: Choose transport explicitly (`plain`, `starttls`, `tls`)
- **HTML and text bodies**: `type="text"` or `type="html"`
- **Host-scoped credentials**: Optional SMTP auth via opaque `smtp-credential-ref` (resolved by a host secret capability; see GitHub issue #424)
- **Fail-closed transport**: STARTTLS and implicit TLS requests fail when negotiation cannot complete
- **Hostname verification**: For `starttls` and `tls`, server certificates are verified against the configured `smtp-host` unless you explicitly opt out (see below)
- **Execution deadlines**: SMTP socket timeouts honor the owner-bound execution budget

## Plugin: `MailPlugin` (`<mail>`)

### Required attributes

| Attribute | Description |
|-----------|-------------|
| `smtp-host` | SMTP server hostname |
| `from` | Sender email address |
| `to` | Recipient email address |
| `subject` | Email subject |

### Optional attributes

| Attribute | Default | Description |
|-----------|---------|-------------|
| `smtp-port` | `25` | SMTP port (does **not** select transport mode) |
| `type` | `text` | `text` or `html` |
| `from-name` | — | Friendly sender display name |
| `smtp-transport` | `plain` | `plain`, `starttls`, or `tls` (implicit TLS / SMTPS). Default remains `plain` for compatibility (unauthenticated sends only). **Recommended** for production: `starttls` on port 587 or `tls` on port 465. The default transport mode is planned to change in the **next major** release when `smtp-auth` is not used. |
| `smtp-auth` | `false` | Enable SMTP authentication (requires `smtp-credential-ref`) |
| `smtp-credential-ref` | — | Opaque secret reference when `smtp-auth=true` |
| `smtp-trust-store-path` | — | Filesystem path to a truststore or PEM CA bundle used to validate the SMTP server certificate when `smtp-transport` is `starttls` or `tls`. Pair with `smtp-trust-store-type`. Hostname verification stays enabled. |
| `smtp-trust-store-type` | — | Truststore format: `PKCS12`, `JKS`, or `PEM` (CA bundle). Required when `smtp-trust-store-path` is set. |
| `smtp-trust-store-password` | — | Optional password for encrypted truststores. Never logged. |
| `smtp-certificate-pin-sha256` | — | 64-character hex SHA-256 pin of the server leaf certificate or its public key. May be combined with a trust store. Hostname verification stays enabled; the pin does not bypass hostname checks. |
| `smtp-trust-server-certificate` | `false` | **Deprecated (one release).** When `true`, disables SMTP server authentication for the configured `smtp-host` (any certificate accepted). Emits a **WARN** on every send and will be **rejected** in the next major release. Use `smtp-trust-store-path` or `smtp-certificate-pin-sha256` instead. Cannot be combined with `smtp-auth` for non-loopback hosts or with the explicit trust attributes above. |

### Policy highlights

- `smtp-auth=true` with `smtp-transport=plain` is allowed **only** when `smtp-host` is a loopback address (`127.0.0.1`, `::1`, `localhost`).
- Plaintext attribute `password` with any non-empty value is **rejected**.
- Legacy attributes `username`, `user`, `ssl`, `starttls`, and `tls` are accepted for **one release cycle** with WARN logs and migration guidance. When `smtp-transport` is omitted: `ssl=true` or `tls=true` maps to implicit TLS; `starttls=true` maps to STARTTLS. Contradictory legacy flags are rejected. `username` / `user` without `smtp-credential-ref` are warned and ignored.

## Examples

### Unauthenticated local SMTP (default transport)

```xml
<mail smtp-host="localhost"
      smtp-port="25"
      from="scraper@example.com"
      to="admin@example.com"
      subject="Scraping completed">
    Job finished.
</mail>
```

### STARTTLS submission (recommended for remote servers)

```xml
<mail smtp-host="smtp.example.com"
      smtp-port="587"
      smtp-transport="starttls"
      from="scraper@example.com"
      to="admin@example.com"
      subject="Report">
    Encrypted transport example.
</mail>
```

### Private CA or certificate pin (hostname verification stays on)

```xml
<mail smtp-host="localhost"
      smtp-port="465"
      smtp-transport="tls"
      smtp-trust-store-path="/etc/ssl/certs/private-smtp-trust.p12"
      smtp-trust-store-type="PKCS12"
      smtp-trust-store-password="opaque-or-from-secret-bridge"
      from="scraper@example.com"
      to="admin@example.com"
      subject="Pinned trust example">
    Trusts only CAs or anchors loaded from the configured store; hostname checks remain enabled.
</mail>
```

SHA-256 pin (hex, optional colon separators):

```xml
<mail smtp-host="smtp.lab.example"
      smtp-port="587"
      smtp-transport="starttls"
      smtp-certificate-pin-sha256="ab:cd…64 hex chars…"
      from="scraper@example.com"
      to="admin@example.com"
      subject="Certificate pin example"/>
```

Expired peer certificates are rejected during pin or PKIX validation even when the pin matches. Wrong pins, unknown CAs, or expired trust anchors surface as `SSLHandshakeException` or `CertPathValidatorException` in the causal chain.

### Authenticated SMTP (host resolves credential ref)

```xml
<mail smtp-host="smtp.example.com"
      smtp-port="587"
      smtp-transport="starttls"
      smtp-auth="true"
      smtp-credential-ref="vault://mail/smtp-credential"
      from="scraper@example.com"
      to="admin@example.com"
      subject="Authenticated send">
    Requires a runtime that implements {@link org.webharvest.plugin.mail.SmtpCredentialSupplier}.
</mail>
```

## Testing

```bash
mvn --batch-mode --no-transfer-progress -pl webharvest-mail -am test
```

Loopback integration tests use `LocalSmtpTestServer` with the `greenmail.p12` keystore from the test-scoped GreenMail dependency; they never contact public SMTP services.

## External-effect disposition

Closing the SMTP socket does not prove the server rejected the message. When the connection drops after DATA while the final reply is pending, the effect disposition remains **UNKNOWN** and the plugin does not retry automatically.

## License

Copyright (c) 2006-2026 the original author or authors. See LICENSE for details.