# gateleen-hook

A **route** forwards matching traffic to another destination. A **listener** queues a copy while the original request continues. A path can have one route and multiple listeners with distinct IDs. For live browser updates, try the [TypeScript](../gateleen-hook-ts/README.md) or [AngularJS](../gateleen-hook-js/README_hook-js.md) demo first.

## Copy a write with a listener

Start the [playground](../gateleen-playground/README_playground.md). Register a listener on `/playground/learn/source` and write one child. Use separate source and destination paths to prevent a loop.

```sh
base=http://localhost:7012/playground
listener="$base/learn/source/_hooks/listeners/http/learn-copy"
curl -i -X PUT -H 'Content-Type: application/json' -H 'X-Expire-After: 300' \
  -d '{"destination":"/playground/learn/copies","methods":["PUT"],"type":"after"}' "$listener"
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Emma"}' "$base/learn/source/2"
curl -i "$base/learn/source/2"
curl -i "$base/learn/copies/2"
```

The original should be readable immediately. The copy can arrive later because delivery uses a [queue](../gateleen-queue/README_queue.md). Retry the last GET if necessary. `after` schedules the copy only after a 2xx result. The default `before` schedules it before the original completes.

To inspect and then remove the registration, use the same listener ID.

```sh
curl -sS "$base/server/hooks/v1/registrations/listeners?q=copies"
curl -i -X DELETE "$listener"
```

The copy already written remains in storage. A new PUT to the source should no longer update it.

## Route a request

Here a temporary route sends a GET through a local HTTP destination. Use an absolute HTTP or HTTPS URL including a path. This example reuses the source document created above.

```sh
route="$base/learn/alias/_hooks/route"
curl -i -X PUT -H 'Content-Type: application/json' -H 'X-Expire-After: 300' \
  -d '{"destination":"http://localhost:7012/playground/learn/source","methods":["GET"],"listable":true}' "$route"
curl -i "$base/learn/alias/2"
curl -sS "$base/server/hooks/v1/registrations/routes/?q=source"
curl -i -X DELETE "$route"
```

The GET targets `/playground/learn/source/2`. After removal the alias falls back to ordinary routing. See [RouteTest](../gateleen-test/src/test/java/org/swisspush/gateleen/hook/RouteTest.java) and [RouteListingTest](../gateleen-test/src/test/java/org/swisspush/gateleen/hook/RouteListingTest.java) for route matching and parent listings.

### Route with fullUrl

Both kinds of hook append the remaining request path by default. If the hook is on `/learn/alias` and the request ends in `/alias/2`, the destination receives the suffix `/2`. Set `fullUrl` to true to use the destination as given, for example when every notification should go to the same endpoint.

![Requests with and without suffix forwarding](docs/fullUrl.svg)

## Registration reference

The registration URI is `<path>/_hooks/route` for a route and `<path>/_hooks/listeners/http/<id>` for a listener. PUT the [hook definition](src/main/resources/gateleen_hooking_schema_hook) to the registration URI again to update or refresh it. DELETE that URI to remove it. A definition that fails the schema, for example with an unknown field, is rejected with 400. A listener destination inside the hooked subtree is also rejected. [HookHandler](src/main/java/org/swisspush/gateleen/hook/HookHandler.java) uses a default registration lifetime of **one hour** for both types. The `X-Expire-After` header on the registration sets its lifetime in seconds.

| Setting | Behavior |
| --- | --- |
| `destination` | Required. Use a local path for listener delivery or an absolute URL for the route above. |
| `methods` | Restrict matching to OPTIONS, GET, HEAD, POST, PUT, DELETE or PATCH. Omission leaves methods unrestricted. |
| `headersFilter` | Regex against request header entries in `name: value` form, for example `x-foo: (A\|B)` |
| `headers` | Apply [header functions](../gateleen-routing/README_routing.md). Use a null value to remove a header, `complete` to fill a missing value or `override` for an existing value. For example, `{"header":"X-Expire-After","value":"3600","mode":"complete"}` gives forwarded requests a storage lifetime. Do not combine with deprecated `staticHeaders`. |
| `fullUrl` | Default false. Controls suffix forwarding. |
| `collection`, `listable` | A route represents a collection by default. An omitted `listable` takes the `listableRoutes` argument of the HookHandler constructor. The playground passes false, so its routes are unlisted. Use `listable: true` to expose the route in its parent listing. |
| `translateStatus` | Map route response codes, for example `{"404":204}`. |
| `connectionPoolSize`, `maxWaitQueueSize`, `timeout` | Route defaults are 50 connections, an unbounded wait queue (-1) and 30 seconds. A zero wait queue rejects requests when the pool is full. |
| `proxyOptions` | Supply `host` and `port` for a route proxy. Supported types are HTTP, SOCKS4 and SOCKS5. |

### Listener delivery

Use `filter` for a subresource regex and `type` for before or after delivery. The queue defaults to `listener-hook-<id>` unless the processed headers supply `x-queue`. `queueExpireAfter` sets a default queued lifetime in seconds if `X-Queue-Expire-After` is absent. The legacy body field `expireAfter` is deprecated and ignored. Use a header function for `X-Expire-After` instead. Registration lifetime and queued lifetime are independent.

By default the complete request is queued. Add a `queueingStrategy` object to reduce traffic.

| Value | Effect |
| --- | --- |
| `{"type":"discardPayload"}` | Drop the body and reset a supplied content length to zero |
| `{"type":"reducedPropagation","intervalMs":60000}` | Coalesce changes over a one-minute interval and omit the payload. Consumers can fetch the latest state. Without `intervalMs` the default strategy is used. |

See [HookQueueingStrategiesTest](../gateleen-test/src/test/java/org/swisspush/gateleen/hook/HookQueueingStrategiesTest.java) and [ListenerTest](../gateleen-test/src/test/java/org/swisspush/gateleen/hook/ListenerTest.java). A custom application using reduced propagation needs a manager and expired-queue processing as wired in [Server](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java).

### Limit the listener queue

[HookHandler](src/main/java/org/swisspush/gateleen/hook/HookHandler.java) also reads a pair of header functions to apply a Redisques maximum entry count. For a dedicated test queue, add both entries to the definition's `headers` array. Use a narrowly scoped queue name pattern and a nonnegative integer string. Check the server log for configuration failures.

```json
{
  "destination": "/playground/learn/copies",
  "methods": ["PUT"],
  "headers": [
    {"header": "x-queue-config-name-pattern", "value": "^listener-hook-learn-copy$"},
    {"header": "x-queue-config-max-limit", "value": "100"}
  ]
}
```

## Search and monitor

The playground stores registrations under `/playground/server/hooks/v1/registrations/`. An application chooses this root with the `hookRootUri` argument of the HookHandler constructor. The `q` searches above match a case-sensitive substring of the **destination**. Supply only one nonempty `q` parameter. Empty or extra parameters produce 400. Results contain registration keys in `listeners` or `routes` arrays. No matches give an empty array.

Enable `hookHandler.enableResourceLogging(true)` and filter registration PUT paths in [logging](../gateleen-logging/README_logging.md) to track changes, for example `{"url": "/playground/.*/_hooks/.*", "method": "PUT"}`. These entries go over the event bus, so the application must also register a `RequestLoggingConsumer`. The playground does not. Call `setMeterRegistry` on the handler to expose `gateleen_listener_count` and `gateleen_routes_count` gauges.
