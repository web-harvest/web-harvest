# Workflow-visible HTTP response metadata

**Status:** V1 implementation in progress on `feat/http-response-metadata`; this document records the accepted contract for issue #573.
**Related issue:** [#573 — backward-compatible HTTP response metadata for workflows](https://github.com/web-harvest/web-harvest/issues/573).
**Related audit:** [#570 — acquisition capability audit](https://github.com/web-harvest/web-harvest/issues/570).
**Compatibility constraint:** Existing `<http>` workflows continue to receive the response body as their result unless they explicitly opt in to metadata.

## 1. Purpose

WebHarvest already receives HTTP response status and headers at the Java service boundary. The current `HttpPlugin` projects only the response body into the workflow result. This prevents a workflow from making a reliable decision based on HTTP 304, 404, 429 or response validators such as ETag and Last-Modified.

The smallest useful capability is to expose response metadata to a named workflow variable while leaving the existing body result unchanged.

This is a general HTTP capability. It must not depend on RSS, Atom, news aggregation, a scheduler or a particular host application.

## 2. Pre-implementation baseline evidence

A source inspection of the current `HttpPlugin` and its nested `HttpPluginConfigurationSchema` confirms that:
- runtime execution reads `url`, `method`, `body` and `timeout`;
- the configuration schema currently declares only `url`, `method` and `body`, and its optional-attribute list omits the already-supported `timeout`;
- the class-level UI field annotations currently describe `url`, `method` and `body`.

This pre-existing schema/runtime drift must not be repeated for `response-var`. Any implementation must add it consistently to the schema's attribute definitions, optional attributes and validation, and decide explicitly whether/how it is exposed through IDE/plugin UI metadata. Add a schema-conformance test that compares accepted runtime attributes with the published plugin schema. The existing `timeout` mismatch should be tracked and corrected separately unless the same conformance change safely covers it.

The following behavior was verified on `main` during the #570 audit:

- `HttpResponse` exposes status code, body/text or binary body, response headers, case-insensitive single-header lookup, content type and charset.
- `HttpServiceImpl` returns HTTP response codes, including non-2xx responses, as response objects. However, the pre-implementation `HttpClientBuilder` relied on Apache HttpClient 5.6.5's default retry strategy, which retries 429 and 503 responses once and honors `Retry-After`; the earlier #570 note claiming no automatic 429 retry was incorrect. The feature branch now calls `disableAutomaticRetries()` explicitly so retries remain host/workflow policy. See [Apache's default retry strategy](https://hc.apache.org/httpcomponents-client-5.6.x/5.6.5/httpclient5/apidocs/org/apache/hc/client5/http/impl/DefaultHttpRequestRetryStrategy.html).
- `HttpPlugin` returns the body projection only. Status and headers are not currently bound to workflow variables.
- Request headers are configurable, so a workflow can manually send `If-None-Match` or `If-Modified-Since`. It cannot currently read the returned validators through the `<http>` result and persist them for a later host-managed execution.
- A 304 response therefore looks like an empty body to an ordinary workflow; the status is lost at the workflow boundary.
- Response headers are currently represented as `Map<String, String>`; repeated values with the same header name are not preserved by the implementation.
- `HttpServiceImpl.executeRequest()` receives the complete Apache `Header[]`, but currently copies it into a `HashMap<String, String>` with `put`; repeated values are therefore discarded before the `HttpResponse` reaches `HttpPlugin`.
- `HttpResponseImpl.getHeaders()` returns its internal map directly; the current service response object is not an immutable public workflow value.
- `JSRScriptEngineAdapter` currently unwraps every `Variable` via `getWrappedObject()`. The historical `ScriptingVariable` marker is not required for this adapter's conversion path.
- Redirects are followed by the HTTP client, but final effective URI and redirect history are not exposed by the current response contract.

These are current implementation facts, not claims about a proposed implementation.

## 3. Candidate workflow contract

Preferred candidate: an optional named response metadata binding.

Example concept:

```xml
<http url="${resourceUrl}" response-var="responseMeta">
    <http-header name="If-None-Match">${etag}</http-header>
</http>
```

When `response-var` is absent, behavior remains exactly as it is today: `<http>` returns the body as a text or binary variable.

When `response-var` is present:

1. The HTTP request executes normally.
2. The normal body result remains the plugin's primary result.
3. An immutable public metadata value is bound under the configured variable name in the current workflow scope.
4. The value is available to script processors through the existing variable conversion contract (`getWrappedObject()`). The current JSR script adapter unwraps every `Variable` through that method, not only `ScriptingVariable` instances; a metadata DTO therefore needs an explicit immutable wrapper contract, not reliance on the historical subclass marker alone.
5. The plugin does not automatically retry, persist validators or schedule another execution.

The selected V1 attribute is `response-var`. It is a literal, non-blank output variable name; surrounding whitespace is trimmed and the attribute is not template-evaluated.

### Candidate metadata value

A public immutable `org.webharvest.plugin.services.HttpResponseMetadata` value exposes:

- integer status code via `getStatusCode()`;
- response header values via `getHeaders()` and case-insensitive `getHeaderValues(name)`, preserving repeated values in received order;
- content type via `getContentType()`;
- charset via `getCharset()`.

The body should not be duplicated in the metadata value. It remains the normal `<http>` result, preserving existing text/binary handling.

The workflow-facing value does not expose the private `HttpResponseImpl` implementation. `HttpResponseMetadata.from(HttpResponse)` creates defensive copies and immutable map/list views. The plugin binds it in a `ScriptingVariable`; the JSR adapter unwraps the wrapper through `getWrappedObject()` for script evaluation.

Response headers can contain sensitive values, including cookies and authentication challenges. Because the binding is explicitly opt-in:
- the metadata object may make received headers available to the workflow, subject to the selected header-value contract;
- the plugin must not automatically log or emit header values to metrics/events;
- the metadata object's `toString()` must be a safe summary (for example status and media type), not a serialization of header values;
- any diagnostics that include headers must redact sensitive fields such as `Set-Cookie`, `Set-Cookie2`, `WWW-Authenticate` and `Proxy-Authenticate`, plus any configured sensitive names.

The acceptance suite should assert that a metadata object's string representation does not reveal a fixture cookie value.

### Variable scope and collision behavior

The proposed binding uses the current execution scope, consistent with `DynamicScopeContext.setLocalVar` and the existing `<def>` semantics.

The binding uses `DynamicScopeContext.setLocalVar` in the current execution scope. In `ScraperContext`, setting a name already present in an outer frame shadows that value for the active frame; redefining the same name in the current frame replaces its current value. The outer value is restored when the frame is popped.

The plugin evaluates request inputs before clearing the output name, so a `response-var` that happens to match an input variable does not erase that input before URL/body/header templating. Immediately before dispatch it sets the output name to `EmptyVariable.INSTANCE`, then replaces it with `ScriptingVariable(HttpResponseMetadata)` only after an HTTP response is received. A transport/provider failure therefore leaves the current-scope binding empty, not stale. Blank names are rejected before dispatch. No implicit global variable names are created.

## 4. Header multiplicity and compatibility

The current `HttpResponse.getHeaders()` map is single-valued. HTTP permits repeated fields, and some important fields (for example Set-Cookie) cannot safely be represented as a simple map.

V1 uses an additive default `HttpResponse.getHeaderValues(String name)` method. Its default implementation returns an empty or singleton list from the existing `getHeader(name)` method, preserving compatibility for third-party implementations. The Apache-backed implementation overrides it and retains every value from the original Apache `Header[]` before the legacy map projection. Existing `getHeaders()` and `getHeader(name)` methods and their single-value semantics remain unchanged.

`HttpResponseMetadata` exposes immutable `Map<String, List<String>>` header data and case-insensitive `getHeaderValues(name)` lookup. Header names retain their received casing; raw values are not parsed or rewritten.

Header names are case-insensitive. The metadata contract must define normalized lookup behavior and retain raw values without parsing or rewriting them.

## 5. Conditional requests and external state ownership

The response metadata binding makes validators observable; it does not make WebHarvest a persistent polling service.

- The workflow or host may read ETag / Last-Modified and store them in its own state.
- A later execution may send If-None-Match / If-Modified-Since through the existing request-header mechanism.
- A 304 is a valid conditional response with no new representation body; the workflow can branch on its status if the selected expression mechanism supports the response metadata binding.
- Retry-After is exposed as a raw header value only. Parsing the HTTP-date and delta-seconds forms, waiting, retry budgets and retry policy are separate decisions.
- Automatic retry/recovery is explicitly disabled in the shared Apache client; neither 429/503 response retries nor I/O retries are hidden inside Core.
- No validator persistence, scheduler, daemon, persistent job manager, cross-runtime per-origin coordinator or push ingress is introduced into Core.

## 6. Alternative designs considered

### A. Optional named response metadata binding — preferred

`<http response-var="responseMeta">`

Advantages:
- leaves the body result unchanged;
- is opt-in and additive;
- avoids changing `Variable.toString()`, `toBinary()`, emptiness or iteration semantics;
- supports script access to a typed immutable metadata object.

Risks:
- the public metadata DTO and script visibility contract must be designed carefully;
- local-scope overwrite/shadowing behavior must be explicit;
- a script-facing object is not automatically a template-friendly scalar.

### B. Explicit response output mode

`<http output="response">`

This would return a new response variable/wrapper. It creates a larger semantic surface: the contract must define what `toString()`, `toBinary()`, `getWrappedObject()`, iteration and emptiness mean for a value containing both body and metadata. It is not preferred for the first compatible step.

### C. Separate status/header output attributes

Attributes such as `status-var` and `headers-var` are simple for scalar values but grow into a collection of plugin-specific output attributes and still need a structured header representation. Keep this as a fallback only if a typed response metadata binding cannot fit the existing SPI.

## 7. Deterministic acceptance tests

Use the existing loopback `HttpServer` test pattern. No public Internet dependency is allowed.

- 200 with ETag and Last-Modified: body result unchanged; metadata contains status and validators.
- Conditional request with If-None-Match: server returns 304; body is empty and status remains visible.
- Conditional request with If-Modified-Since: status and relevant header visibility are verified.
- 429 with Retry-After delta-seconds: raw header is visible; no automatic retry occurs.
- 429 with Retry-After HTTP-date: raw header is visible; no automatic retry occurs.
- 404 and 500: status and body are observable without changing current service-layer semantics.
- Repeated response headers: the Apache-backed `HttpResponse.getHeaderValues(name)` and workflow metadata DTO preserve all values, while legacy `getHeader(name)` and `getHeaders()` retain their existing single-value behavior.
- Sensitive response header fixture: metadata can be read explicitly by the workflow, but automatic diagnostics and `toString()` do not disclose the cookie/authentication value.
- Redirect: final response metadata is visible; no final-URI guarantee is made unless that capability is separately implemented.
- Binary response: metadata is available and the original binary body result remains byte-for-byte unchanged.
- Cancellation during an in-flight request: existing interruption and resource-ownership behavior remains intact.
- No `response-var`: existing body-only workflow behavior remains unchanged.
- Reused metadata variable followed by a transport failure: stale prior response metadata is not visible as the current request's result.

## 8. Non-goals

- RSS, Atom, sitemap or robots.txt parsing.
- Automatic retries, retry loops or Retry-After waiting.
- Persistent ETag / Last-Modified storage.
- Scheduler, daemon, REST server, persistent job manager or control plane.
- Shared per-origin rate limiting or cross-runtime coordination.
- Redirect history or final URI unless separately specified and tested.
- Browser impersonation, proxy rotation, fingerprint spoofing or anti-bot evasion.
- News aggregation, event clustering, ranking or user personalization.

## 9. V1 implementation decisions and status

**Accepted contract**
- `response-var` is the opt-in output variable; absent means body-only behavior.
- The public DTO is `HttpResponseMetadata` in `org.webharvest.plugin.services`.
- `HttpResponse.getHeaderValues(name)` is additive/defaulted; the Apache implementation preserves repeated values.
- The DTO is immutable, uses case-insensitive header lookup, and has a value-safe `toString()`.
- `ScraperContext.setLocalVar` provides current-frame shadowing/redefinition; the output is cleared before dispatch and populated only after a response arrives.
- Plugin schema, validation and UI metadata advertise `timeout` and `response-var`; method validation uses the same supported-method set as runtime dispatch.
- The body remains the primary `<http>` result. Automatic retry/recovery is disabled in Core; any retry policy remains outside Core with the workflow/host.

**Implementation branch status**
- Implemented: response DTO, compatible header-values API, Apache repeated-header preservation, workflow binding, empty-on-failure semantics, schema/UI alignment and loopback/unit/script tests.
- Verification: exact-head Java 17 reactor, Core tests, Javadoc, JaCoCo and SBOM checks are pending CI for the implementation PR.

**Non-negotiable constraints**
- Do not silently change the default `<http>` result type.
- Do not persist host state or add a scheduler to Core.
- Do not retry 429 automatically.
- Do not log response header values or expose them through `toString()`.
