# Workflow-visible HTTP response metadata

**Status:** Design proposal only; not a stable public API or implementation authorization.
**Related issue:** [#573 — backward-compatible HTTP response metadata for workflows](https://github.com/web-harvest/web-harvest/issues/573).
**Related audit:** [#570 — acquisition capability audit](https://github.com/web-harvest/web-harvest/issues/570).
**Compatibility constraint:** Existing `<http>` workflows continue to receive the response body as their result unless they explicitly opt in to metadata.

## 1. Purpose

WebHarvest already receives HTTP response status and headers at the Java service boundary. The current `HttpPlugin` projects only the response body into the workflow result. This prevents a workflow from making a reliable decision based on HTTP 304, 404, 429 or response validators such as ETag and Last-Modified.

The smallest useful capability is to expose response metadata to a named workflow variable while leaving the existing body result unchanged.

This is a general HTTP capability. It must not depend on RSS, Atom, news aggregation, a scheduler or a particular host application.

## 2. Current implementation evidence

A source inspection of the current `HttpPlugin` and its nested `HttpPluginConfigurationSchema` confirms that:
- runtime execution reads `url`, `method`, `body` and `timeout`;
- the configuration schema currently declares only `url`, `method` and `body`, and its optional-attribute list omits the already-supported `timeout`;
- the class-level UI field annotations currently describe `url`, `method` and `body`.

This pre-existing schema/runtime drift must not be repeated for `response-var`. Any implementation must add it consistently to the schema's attribute definitions, optional attributes and validation, and decide explicitly whether/how it is exposed through IDE/plugin UI metadata. Add a schema-conformance test that compares accepted runtime attributes with the published plugin schema. The existing `timeout` mismatch should be tracked and corrected separately unless the same conformance change safely covers it.

The following behavior was verified on `main` during the #570 audit:

- `HttpResponse` exposes status code, body/text or binary body, response headers, case-insensitive single-header lookup, content type and charset.
- `HttpServiceImpl` returns HTTP response codes, including non-2xx responses, as response objects. It does not automatically retry HTTP 429.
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

The candidate attribute name is `response-var`, matching the earlier design discussion on issue #573. It remains subject to a final collision and XML/plugin-schema check before implementation.

### Candidate metadata value

A public immutable `HttpResponseMetadata` value should expose:

- integer status code;
- response header values, preserving repeated values where the underlying client provides them;
- content type;
- charset.

The body should not be duplicated in the metadata value. It remains the normal `<http>` result, preserving existing text/binary handling.

The workflow-facing value must not expose the private `HttpResponseImpl` implementation directly. It should be a documented public contract with defensive copies and immutable collections.

Response headers can contain sensitive values, including cookies and authentication challenges. Because the binding is explicitly opt-in:
- the metadata object may make received headers available to the workflow, subject to the selected header-value contract;
- the plugin must not automatically log or emit header values to metrics/events;
- the metadata object's `toString()` must be a safe summary (for example status and media type), not a serialization of header values;
- any diagnostics that include headers must redact sensitive fields such as `Set-Cookie`, `Set-Cookie2`, `WWW-Authenticate` and `Proxy-Authenticate`, plus any configured sensitive names.

The acceptance suite should assert that a metadata object's string representation does not reveal a fixture cookie value.

### Variable scope and collision behavior

The proposed binding uses the current execution scope, consistent with `DynamicScopeContext.setLocalVar` and the existing `<def>` semantics.

The implementation must document:
- whether an existing local binding with the same name is replaced;
- whether a parent-scope binding is shadowed;
- whether the value remains available after the HTTP processor completes;
- how invalid or empty variable names are rejected;
- what happens when the request fails before an HTTP response is received.

Avoid stale metadata. If the configured name already contains metadata from an earlier request in the same scope, a later transport failure must not leave that earlier response looking like the result of the current request. The preferred behavior is to place an `EmptyVariable` in the current scope before starting the request, then replace it with immutable metadata only after an HTTP response is received. A transport failure therefore leaves the response metadata binding empty. This behavior must be confirmed against the context's scope/exception semantics and covered by tests.

No implicit global variable names are permitted.

## 4. Header multiplicity and compatibility

The current `HttpResponse.getHeaders()` map is single-valued. HTTP permits repeated fields, and some important fields (for example Set-Cookie) cannot safely be represented as a simple map.

Two compatible paths should be evaluated:

1. Add an additive default method such as `getHeaderValues(String name)` to the public `HttpResponse` interface. Its default implementation returns an empty list or a singleton list based on the existing `getHeader(name)` method, preserving compatibility for third-party implementations. The Apache-backed implementation must override it and retain all values from the original Apache `Header[]` before any map projection. Keep the existing `getHeaders()` and `getHeader(name)` methods and their legacy single-value behavior unchanged.
2. Keep the existing service contract unchanged and explicitly limit V1 metadata to the current single-value map.

Prefer option 1. The metadata DTO should expose immutable `Map<String, List<String>>` header data (or an equivalent immutable lookup API), with case-insensitive name lookup. Preserve the existing `getHeaders()` and `getHeader(name)` methods for source and binary compatibility; do not silently change their legacy single-value semantics.

Header names are case-insensitive. The metadata contract must define normalized lookup behavior and retain raw values without parsing or rewriting them.

## 5. Conditional requests and external state ownership

The response metadata binding makes validators observable; it does not make WebHarvest a persistent polling service.

- The workflow or host may read ETag / Last-Modified and store them in its own state.
- A later execution may send If-None-Match / If-Modified-Since through the existing request-header mechanism.
- A 304 is a valid conditional response with no new representation body; the workflow can branch on its status if the selected expression mechanism supports the response metadata binding.
- Retry-After is exposed as a raw header value only. Parsing the HTTP-date and delta-seconds forms, waiting, retry budgets and retry policy are separate decisions.
- No automatic retries are introduced.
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

## 9. Decision gates

**GO for design**
- Preserve body-only default behavior.
- Evaluate the opt-in named response metadata binding.
- Prefer an immutable public metadata DTO over exposing private service implementation classes.
- Preserve repeated header values if the additive service contract permits it.
- Keep scheduling, persistence, retry policy and shared host coordination outside Core.

**HOLD**
- Public Java type and exact XML attribute name.
- Header multiplicity API and normalization rules.
- Template-language visibility in addition to script-engine visibility.
- Implementation, tests and public API release.

**STOP**
- Do not silently change the default `<http>` result type.
- Do not persist host state or add a scheduler to Core.
- Do not retry 429 automatically.
- Do not claim workflow-level status/header access before the opt-in contract and tests exist.

This document is a design proposal only. It does not authorize implementation or claim that any proposed API exists.
