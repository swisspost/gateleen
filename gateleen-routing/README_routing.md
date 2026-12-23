# gateleen-routing

The Gateleen router chooses where a request goes. Use a storage rule to read or write a resource, a local path to invoke a different gateway endpoint, or an absolute URL to call a backend. See [RunConfig](../gateleen-runconfig/README_runconfig.md) for features that run before the router.

## Follow a rule on the playground

After [starting the playground](../README.md#run-the-playground), examine the rules, write a book, then read it through an alias.

```sh
base=http://localhost:7012/playground
rules="$base/server/admin/v1/routing/rules"
curl -fsS "$rules" -o rules-before.json
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Dune"}' "$base/learn/books/1"
curl -i "$base/server/storage/learn/books/1"
curl -i "$base/service/unavailable/demo"
```

Find `/playground/server/storage(.*)` in [the bundled rules](../gateleen-playground/src/main/resources/playground/server/admin/v1/routing/rules). The regex captures `/learn/books/1`. The path `/playground$1` resolves to the document you just wrote. The final GET exercises a separate local rule pointing to `/playground/server/return-with-status-code/503`. [CustomHttpResponseHandler](src/main/java/org/swisspush/gateleen/routing/CustomHttpResponseHandler.java) responds with 503, which is expected here. In your own application, create it with `new CustomHttpResponseHandler(rootPath)` and register it with `.customHttpResponseHandler(...)` on [RunConfig](../gateleen-runconfig/README_runconfig.md). The first segment after the root is the returned status, and the handler ignores any later segments. A missing or non-numeric code returns 400.

## Add a read-only alias

On a disposable playground, copy `rules-before.json` to `rules.json`. Insert the entry below **before** the final `/(.*)` fallback in the copy. Preserve all existing entries. The rules endpoint replaces the entire document on PUT.

```json
{
  "/playground/library/([0-9]+)": {
    "description": "Read a book by numeric ID",
    "methods": ["GET"],
    "metricName": "library_lookup",
    "path": "/playground/learn/books/$1",
    "storage": "main"
  }
}
```

```sh
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @rules.json "$rules"
curl -i -H 'x-appid: reader' "$base/library/1"
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @rules-before.json "$rules"
```

Expect the GET to return the same title. The last command restores the previous rules. Restricting a rule to GET lets other methods continue to later rules. Use [ACLs](../gateleen-security/README_security.md) to enforce permissions. For a 400, check the returned validation details, [rule schema](src/main/resources/gateleen_routing_schema_routing_rules) and [RuleFactory](src/main/java/org/swisspush/gateleen/routing/RuleFactory.java).

## Built-in diagnostic endpoints

[Router](src/main/java/org/swisspush/gateleen/routing/Router.java) registers three routes before the configured rules. These examples use the playground's default paths. An application can restrict them with [RouterBuilder](src/main/java/org/swisspush/gateleen/routing/RouterBuilder.java). For example, `.withDefaultRouteTypes(EnumSet.of(Router.DefaultRouteType.INFO))` enables only the info route. Use `.withDefaultRouteTypes(Collections.emptySet())` to disable all three.

### GET /playground/server/info

Read the JSON object supplied by the application. The [playground server](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) starts with an empty object, so a `200` with `{}` is expected.

```sh
base=http://localhost:7012/playground
curl -i "$base/server/info"
```

When building your own router, pass a non-null `JsonObject` to `withInfo(...)` if INFO is enabled. To publish a new version at runtime, call `router.updateInfo(new JsonObject().put("version", "2.0"))`. The next GET returns `{"version":"2.0"}`. This replaces the object with a copy. `updateInfo(null)` clears it. See [RouterTest](src/test/java/org/swisspush/gateleen/routing/RouterTest.java).

### GET /playground/debug

The pattern `/[^/]+/debug` matches one path segment followed by `/debug`. A `200` response contains plain text with `* Headers *` and `* System Properties *` sections. **Keep this route private.** It can reveal cookies, authorization headers and JVM settings. This check prints only the status and media type.

```sh
curl -sS -o /dev/null -w '%{http_code} %{content_type}\n' http://localhost:7012/playground/debug
```

### PUT /playground/server/simulator/.probe

Simulate a slow response without a backend. The registered Vert.x path is `/playground/server/simulator/.*`. The dot is literal and the final `*` is a wildcard. Use a suffix starting with a dot, such as `.probe`. A PUT to `/simulator/probe` below the server path can reach an ordinary storage rule instead.

```sh
curl -sS -X PUT -H 'Content-Type: application/json' \
  -d '{"delay":50,"size":32}' -o /dev/null \
  -w 'HTTP %{http_code}, %{size_download} bytes, %{time_total} s\n' \
  http://localhost:7012/playground/server/simulator/.probe
```

Use a positive integer `delay` in milliseconds and a small nonnegative integer `size` in bytes. Expect HTTP 200 and 32 zero bytes after approximately 50 ms plus request overhead. The handler allocates the response in memory. Invalid JSON or timer values can produce an empty 200 response and a `Simulator error` log entry, so check the byte count too.

## Choose a destination

| Rule fields | Where the request goes |
| --- | --- |
| `path` and `storage` | Directly to the named storage. `main` selects the playground's primary storage. |
| `path` only | Through the local HTTP client at the rewritten path. Avoid cycles and configure a hop limit. |
| `url` | To an HTTP or HTTPS backend. Include a path, even if only `/`. |
| No destination | A [null forwarder](src/main/java/org/swisspush/gateleen/routing/NullForwarder.java). See the uploaded `/null/(.*)` rule for discarding traffic after listeners run. |

Patterns are regexes. Place specific entries before general ones and use `$1`, `$2` and later capture references in target paths. A local path must start with `/`. Do not supply both `url` and `path`. A supplied `metricName` must be unique within the document.

The following example requires an application listening at `localhost:8080`. It accepts matching GETs with a preview header and sets or removes headers on the upstream request.

```json
{
  "/playground/preview/([0-9]+)": {
    "url": "http://localhost:8080/books/$1",
    "methods": ["GET"],
    "headersFilter": "x-preview: (yes|true)",
    "headers": [
      {"header": "x-source", "value": "library", "mode": "complete"},
      {"header": "x-preview", "value": null}
    ],
    "metricName": "book_preview",
    "timeout": 10
  }
}
```

### Matching and forwarding options

| Field | Use |
| --- | --- |
| `methods` | Omit to register for all methods. The explicit method switch installs GET, PUT, POST and DELETE. |
| `headersFilter` | A regex that must match one complete header entry in `name: value` form, for example `x-foo.*` (header present) or `x-foo: [0-9]{3}`. Requests without a matching header fall through to later rules. See [HeadersFilterForwardTest](../gateleen-test/src/test/java/org/swisspush/gateleen/routing/HeadersFilterForwardTest.java). |
| `headers` | [Header functions](../gateleen-core/src/main/java/org/swisspush/gateleen/core/http/HeaderFunctions.java) set a value by default. Null removes it. `complete` fills a missing value, `override` replaces an existing one. Use `{x-source}` inside another value to reference a header. Use one header mechanism per rule. `staticHeaders` is the legacy map form. |
| `profile` | Select [profile fields](../gateleen-user/README_user.md) to forward as `x-user-<field>` headers when profile resolution is configured. |
| `translateStatus` | Map backend status patterns to response codes. Retry selection uses the original status. |
| `metricName`, `logExpiry` | Name metrics for [monitoring](../gateleen-monitoring/README_monitoring.md) and configure log expiry in seconds (default 14400). |
| `timeout`, `connectionPoolSize`, `maxWaitQueueSize` | Defaults are 30 seconds, 50 connections before any configured multiplier and -1 for an unbounded wait queue. Zero wait slots reject new work when capacity is exhausted. |
| `keepAlive`, `keepAliveTimeout` | Connection reuse defaults to true. The idle keep-alive timeout uses seconds. |
| `proxyOptions` | Configure a proxy host, port and optional type and credentials. |
| `basicAuth`, `oAuthId` | Choose one authentication mechanism. Basic auth takes `username` and `password`. OAuth refers to the separate configuration below. |
| `expandOnBackend`, `storageExpand`, `deltaOnBackend` | Select backend [expansion](../gateleen-expansion/README_expansion.md), storage expansion or backend [delta](../gateleen-delta/README_delta.md) handling. |
| `description`, `doc` | Explain the rule and reference its specification. |

[DynamicHostForwardTest](../gateleen-test/src/test/java/org/swisspush/gateleen/routing/DynamicHostForwardTest.java) and [DynamicPortForwardTest](../gateleen-test/src/test/java/org/swisspush/gateleen/routing/DynamicPortForwardTest.java) cover capture references in backend hosts and ports. Limit matching to intended destinations. [RuleUpdateTest](../gateleen-test/src/test/java/org/swisspush/gateleen/routing/RuleUpdateTest.java) exercises live rule replacement.

## Routing configuration

Rules choose destinations. The separate `/playground/server/admin/v1/routing/config` document sets the hop limit and OAuth configurations. [Server](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) registers it with `Router.builder().withRoutingConfiguration(...)`. See the [configuration schema](src/main/resources/gateleen_routing_schema_config).

### Request hop validation

To enable a limit without OAuth, PUT `{"request.hops.limit":10}` as the complete configuration. Preserve existing `authConfigs` if present. The router increments `x-hops` on each traversal, starting at 1. Exceeding the configured limit returns 500 with `Request hops limit exceeded`. Inspect any local paths that route back to themselves. See [RequestHopValidationTest](../gateleen-test/src/test/java/org/swisspush/gateleen/routing/RequestHopValidationTest.java).

### OAuth2 authentication

An `oAuthId` such as `library-client` on a URL rule selects a named entry under `authConfigs`. Configure an OAuth provider on the builder. The following example uses placeholders. Supply deployment-specific values and keep secrets out of committed files.

```json
{
  "request.hops.limit": 10,
  "authConfigs": {
    "library-client": {
      "flowType": "CLIENT",
      "clientId": "replace-with-client-id",
      "clientSecret": "replace-at-deployment",
      "site": "https://identity.example.org",
      "tokenPath": "/oauth/token",
      "authPath": "/oauth/authorize",
      "scopes": ["books.read"],
      "supportedGrantTypes": ["client_credentials"]
    }
  }
}
```

For the meaning of the `authConfigs` fields, see the [Vert.x OAuth2 documentation](https://vertx.io/docs/vertx-auth-oauth2/java/). See [RouterConfigurationParser](src/main/java/org/swisspush/gateleen/routing/RouterConfigurationParser.java) and [DefaultOAuthProvider](src/main/java/org/swisspush/gateleen/routing/auth/DefaultOAuthProvider.java).

## Request retries

A forwarded request normally gets **one attempt**. [ForwarderRetryPolicy](src/main/java/org/swisspush/gateleen/routing/ForwarderRetryPolicy.java) selects the number of **additional** attempts. [Forwarder](src/main/java/org/swisspush/gateleen/routing/Forwarder.java) controls buffering, deadlines and execution. A setting of 2 allows at most three attempts. The attempts share one counter even if the response changes.

### Set a policy

Set these JVM properties before startup, using the prefix `org.swisspush.gateleen.routing.forwarder.`. Each forwarder snapshots its policy at construction.

| Property suffix | Default | Effect |
| --- | --- | --- |
| `maxRetries` | 5 | Cap additional attempts from both headers and static policy. Zero disables retries. Raising the cap alone enables none. |
| `retriesByStatus` | `{"upstreamFailure":0,"4xx":0,"5xx":0,"502":0}` | Replace the whole policy with a JSON object. |
| `retryExcludePattern` | None | Exclude matching rules from the static policy. Per-request headers still apply within the cap. |
| `maxRetryBodyBytes` | 1048576 | Maximum declared body length to buffer for replay. Zero permits only bodyless retries. |

For example, pass this as one quoted JVM argument before `-jar` in Bash.

```text
'-Dorg.swisspush.gateleen.routing.forwarder.retriesByStatus={"429":3,"5xx":2,"501":0,"upstreamFailure":2}'
```

Here 429 allows three retries, 501 allows none and other received 5xx responses allow two. A connection failure without an HTTP response uses `upstreamFailure` separately. A failed connection can end as 503. A static `502` or `5xx` entry only covers received responses.

Keys can be `upstreamFailure`, 400 through 599, `4xx` or `5xx`, case-insensitively. Use nonnegative integer counts up to 2147483647. Invalid entries are logged and skipped, so a skipped exact status leaves its class setting in effect. Malformed JSON is logged and disables the whole static policy. Invalid ceiling or buffer settings use their defaults. For migration from the removed `maxForwardAttempts` total of N, set `upstreamFailure` to N minus one and check the cap.

### Override one request

For an eligible request sent through a URL rule, add headers such as these.

```http
x-route-retry-4xx: 3
x-route-retry-404: 0
x-route-retry-5xx: 2
```

| Failure | Lookup order, highest priority first |
| --- | --- |
| Received 400–599 | Exact header, class header, exact configured status, configured class, zero |
| No upstream HTTP response | `x-route-retry-502`, `x-route-retry-5xx`, configured `upstreamFailure`, zero |

An invalid exact header is ignored and falls back to configuration without consulting the class header. A valid class header can override an exact static status. The effective count is capped in all cases. Header names are case-insensitive. Successful responses are returned immediately. Once the retries are used up, the final backend response, including its status, headers and body, is returned as usual. Counts do not specify delays.

### Exclusions and chains

`retryExcludePattern` is a case-insensitive full regex match against the rule pattern or the complete target template, including port, unresolved wildcards and capture references. It applies to both routing rules and hook routes. For example, `.*houston.*` matches a rule containing `houston`. Targets include port 80 or 443 even when omitted in the rule. A blank or invalid regex excludes nothing. Invalid patterns log a warning and matching exclusions log at DEBUG.

Local `path` rules, including local hook routes, pass retry headers along without retrying. Exclude the final external rule to affect the backend call. A `url` targeting the same server still counts as external. The external forwarder consumes retry headers before sending upstream. Static policies may apply again in another gateway. [Queue retries](../gateleen-queue/README_queue.md) can repeat the whole forwarding operation.

### Replay and deadlines

- Only GET, HEAD, PUT, DELETE, OPTIONS and TRACE are eligible. Routing buffers a body only when the effective policy permits a retry and the body fits the configured limit. A read failure returns 400. Larger or unknown-length bodies, including chunked uploads, stream without replay. Some callers such as hooks already supply a buffer. Dynamic hosts and ports resolve once per request.
- A positive rule timeout in seconds, or `x-timeout` override in milliseconds, becomes a shared deadline on retry-enabled buffered requests. Waiting for a connection, all attempts, draining rejected responses and streaming the final body consume it. Incoming data does not extend it. A nonpositive timeout disables the deadline while the retry cap still applies.
- A failed drain terminates forwarding with 502. After draining, the forwarder checks remaining time again. Look for `Insufficient retry budget after draining HTTP` or `Request-wide retry timeout`. Deadline expiry before response headers gives 502 or 504 while waiting for the pool. Once streaming has begun, the connection closes on expiry. Internal callers also observe the abort.
- Requests ineligible for retries retain per-phase pool and idle timeouts. A continuously progressing response can outlast an idle timeout. See [policy tests](src/test/java/org/swisspush/gateleen/routing/ForwarderRetryPolicyTest.java) and [forwarding tests](src/test/java/org/swisspush/gateleen/routing/ForwarderRetryTest.java).

### Translate response codes

A `translateStatus` rule can map backend statuses to client-facing codes, for example `{"404":204}`. The separate [StatusCodeTranslator](../gateleen-core/src/main/java/org/swisspush/gateleen/core/util/StatusCodeTranslator.java) helper, used by handlers such as resource copy, also supports exact and class headers such as `x-translate-status-404` and `x-translate-status-4xx`. Exact matches take precedence. The helper leaves 200 unchanged.

## Logging and metrics

For rule edits enable `withResourceLogging(true)` on the builder and configure a [PUT payload filter](../gateleen-logging/README_logging.md) for `/playground/server/admin/v1/routing/rules`. Protect any sensitive rule values. Retried exchanges share one request log, and a received response is still logged if the client disconnects or the deadline expires while it streams. The `org.swisspush.gateleen.routing.Forwarder` logger writes each retry at INFO as `Retrying request (attempt n) ...`. A retried request also produces one summary with method, target, retry count and final backend status, including the translated client status if different. The summary uses INFO for a status below 400 and ERROR otherwise. For example, `Request GET http://host:8080/path failed after 2 retries with HTTP 502: Bad upstream response: Connection was closed` includes the failure reason when no complete response arrived. For timeouts it replaces the generic timeout ERROR. Requests without retries produce no summary.

Use `RouterBuilder.withMeterRegistry` for Micrometer. `gateleen_forwarded_seconds` tracks duration by `metricName` and `type` (storage, local, external or null). Exported series can include count, sum, max and quantiles 0.75 and 0.95. `gateleen_forwarded_storage_writes_total` includes an `expires` tag. This timer and the `MonitoringHandler` request metrics also count requests that end without a backend response, such as pool-wait timeouts, connection failures, header-function errors and internal errors.

| Forwarder counter | Increment |
| --- | --- |
| `gateleen_forwarded_requests` | Once per forwarded request, including failures before a response |
| `gateleen_forwarded_retries` | Additional attempts actually made |
| `gateleen_forwarded_failures` | Once for a final status of 500 or higher |

[Outcome counters](src/main/java/org/swisspush/gateleen/routing/ForwarderOutcomeCounters.java) use `metricName` (fallback `no-metric-name`), `rule` (the rule's or hook route's URL pattern) and `target` tags. The target is the host and port template or local path template, with `unknown` for missing parts. Tags never contain request URLs or IDs, so the number of series is bounded by the configured rules and hook routes. Local routing may count both the rewritten and final hop.

Counters use the backend status before translation once the headers pass the transfer-encoding check. If Gateleen rejects the response or has no accepted response, it uses its own error status. Thus a 4xx is never counted as a failure. A later client disconnect, timeout or reset while streaming does not revise the recorded status. Header-function errors terminate with 400 and finalize metrics immediately.

Forwarders sharing tags reuse counters across reloads. Closing the last hook route using a counter removes that hook's meters. Routing rule counters persist. The three increments synchronize on the registry instance. To read the counters as a consistent set, for example as interval deltas, synchronize on the same instance. Keep that section short to avoid blocking event loops. See [ForwarderOutcomeCountersTest](src/test/java/org/swisspush/gateleen/routing/ForwarderOutcomeCountersTest.java).
