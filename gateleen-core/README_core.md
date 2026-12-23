# gateleen-core

Core provides HTTP utilities, in-process requests, Redis locks, resource storage, configuration observers and logging helpers shared by other modules. The [playground](../gateleen-playground/README_playground.md) connects [EventBusResourceStorage](src/main/java/org/swisspush/gateleen/core/storage/EventBusResourceStorage.java) to the main REST storage address. See [ResourceStorage](src/main/java/org/swisspush/gateleen/core/storage/ResourceStorage.java) for the Java operations and [HttpResourceStorage](src/main/java/org/swisspush/gateleen/core/storage/HttpResourceStorage.java) for the HTTP adapter.

## Copy a document and let the copy expire

Use the [running playground](../README.md#run-the-playground). Create one document, copy it and read the result.

```sh
base=http://localhost:7012/playground
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Dune"}' "$base/learn/books/1"
curl -i -H 'Content-Type: application/json' "$base/server/v1/copy" \
  -d '{"source":"/playground/learn/books/1","destination":"/playground/learn/preview/1","staticHeaders":{"x-expire-after":"30"}}'
curl -i "$base/learn/preview/1"
```

Expect 200 and the same book at the destination. After 30 seconds, repeat the last GET. The preview should return 404 while the original remains available. [CopyResourceHandler](src/main/java/org/swisspush/gateleen/core/resource/CopyResourceHandler.java) expects individual resources. Collection paths ending in `/` produce 400 and a missing source produces 404. See [CopyResourceTest](../gateleen-test/src/test/java/org/swisspush/gateleen/core/resource/CopyResourceTest.java) for inherited and static headers.

| `X-Expire-After` on PUT | Result |
| --- | --- |
| Omitted or `-1` | No expiry |
| `0` | Immediately expired |
| Positive integer | Lifetime in seconds |
| Fractional or nonnumeric | 400, as exercised by [ExpirationTest](../gateleen-test/src/test/java/org/swisspush/gateleen/core/storage/ExpirationTest.java) |

A GET needs no expiry header. For expiry of pending work, use [queue expiry](../gateleen-queue/README_queue.md).

## Cross-origin requests

[CORSHandler](src/main/java/org/swisspush/gateleen/core/cors/CORSHandler.java) responds to OPTIONS and can add CORS headers. To try it locally, place `-Dorg.swisspush.gateleen.addcorsheaders=true` before `-jar` when starting the playground. Send an `Origin` header and inspect `Access-Control-Allow-Origin`. The handler reflects the supplied origin and allows credentials. Review that behavior before exposing the server. See [CORSTest](../gateleen-test/src/test/java/org/swisspush/gateleen/core/cors/CORSTest.java).

## Send an event to a Vert.x consumer

[EventBusHandler](src/main/java/org/swisspush/gateleen/core/event/EventBusHandler.java) maps `/playground/server/event/v1/channels/learn` to the event bus address `event/channels/learn`. For example, start a consumer in the application, then publish this request.

```sh
curl -i -H 'Content-Type: application/json' -d '{"title":"Emma"}' \
  http://localhost:7012/playground/server/event/v1/channels/learn
```

The default POST publishes a message with URI, method, header pairs and payload and returns 202. The payload is a JSON object for `application/json`, a string for `text/*` and a Base64 string otherwise. A reply uses the same structure without the URI. The response does not confirm that a consumer received the event. GET or `X-Sync: true` uses request/reply with a 20-second timeout. A failed request/reply returns 504. For a working browser consumer, use the [hook demo](../gateleen-hook-ts/README.md).

## Change a property at runtime

In a custom application, [PropertyHandler](src/main/java/org/swisspush/gateleen/core/property/PropertyHandler.java) maps a PUT body field to a property in a shared map. Configure the handler on the [RunConfig](../gateleen-runconfig/README_runconfig.md) builder. The stock playground leaves this optional handler out.

```java
PropertyHandler properties = new PropertyHandler("/playground/server", props);
properties.addProperty("/settings/library", "branch", "library.branch");
```

A PUT to `/playground/server/settings/library` with `{"branch":"east"}` updates `library.branch` and refreshes registered components. An unrecognized field can still return 200 without changing the property. See [PropertyHandlerTest](../gateleen-test/src/test/java/org/swisspush/gateleen/core/property/PropertyHandlerTest.java).

## Log a request handled before routing

Create a [RequestLoggingConsumer](../gateleen-logging/src/main/java/org/swisspush/gateleen/logging/RequestLoggingConsumer.java) once during initialization with the same manager and appender repository used by [logging](../gateleen-logging/README_logging.md). A custom handler can then send the status and payload via [RequestLogger](src/main/java/org/swisspush/gateleen/core/logging/RequestLogger.java).

```java
new RequestLoggingConsumer(vertx, loggingResourceManager, logAppenderRepository);
// In the handler, when the status and body are known
RequestLogger.logRequest(vertx.eventBus(), request, status, buffer);
```

For code that sends a second request through the gateway, see [LocalHttpClient](src/main/java/org/swisspush/gateleen/core/http/LocalHttpClient.java) and the routing context in [Server](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java). Ensure the new URI or headers prevent the same handler from triggering indefinitely.
