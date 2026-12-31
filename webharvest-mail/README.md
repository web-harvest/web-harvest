# WebHarvest Mail Module

Email sending support for WebHarvest with explicit SMTP transport and authentication contracts.

## Features

- **Plain and encrypted SMTP**: Choose transport explicitly (`plain`, `starttls`, `tls`)
- **HTML and text bodies**: `type="text"` or `type="html"`
- **Host-scoped credentials**: Optional SMTP auth via opaque `smtp-credential-ref` (resolved by a host secret capability; see GitHub issue #424)
- **Fail-closed transport**: STARTTLS and implicit TLS requests fail when negotiation cannot complete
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
| `smtp-transport` | `plain` | `plain`, `starttls`, or `tls` (implicit TLS / SMTPS) |
| `smtp-auth` | `false` | Enable SMTP authentication |
| `smtp-credential-ref` | — | Opaque secret reference when `smtp-auth=true` |
| `smtp-trust-server-certificate` | `false` | When `true`, trust the configured `smtp-host` certificate for TLS/STARTTLS (use only with private CAs or local test servers) |

### Unsupported legacy attributes

Do not use plaintext `username`, `password`, `ssl`, or `starttls` attributes. They are rejected at validation.

## Examples

### Unauthenticated local SMTP

```xml
<mail smtp-host="localhost"
      smtp-port="25"
      from="scraper@example.com"
      to="admin@example.com"
      subject="Scraping completed">
    Job finished.
</mail>
```

### STARTTLS submission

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