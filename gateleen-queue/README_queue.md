# gateleen-queue

Accept work quickly and deliver it later through [vertx-redisques](https://github.com/swisspush/vertx-redisques). [QueuingHandler](src/main/java/org/swisspush/gateleen/queue/queuing/QueuingHandler.java) handles incoming requests, [QueueClient](src/main/java/org/swisspush/gateleen/queue/queuing/QueueClient.java) submits work and [QueueProcessor](src/main/java/org/swisspush/gateleen/queue/queuing/QueueProcessor.java) delivers it back through the gateway. A **202 Accepted** response tells you about intake. Check the destination to confirm delivery.

Start by [queueing a book update](#queue-a-book-update), then [pause and resume delivery](#pause-and-resume-a-queue). For application code, see [QueueClient](#submit-work-from-java). For a stalled route, [inspect the circuit over HTTP](#inspect-and-close-circuits) or [query the local event bus](#circuit-breaker-event-bus-api).

## Queue a book update

Use the [running playground](../gateleen-playground/README_playground.md). Choose a fresh destination so an old value cannot look like a successful update.

```sh
base=http://localhost:7012/playground
curl -i -X PUT -H 'Content-Type: application/json' \
  -H 'X-Queue: learn-books' -H 'X-Queue-Expire-After: 120' \
  -d '{"title":"Emma"}' "$base/learn/queued/2"
curl -i "$base/learn/queued/2"
curl -sS "$base/server/queuing/queues/"
```

Expect 202 for the PUT. The GET may initially return 404. Retry until you see the document. A fast queue may already be empty when you list it. If delivery stalls, inspect **Go to Queues**, **Go to Locks** and **Go to Circuit Breaker** on the [home page](http://localhost:7012/playground/).

[RunConfig](../gateleen-runconfig/README_runconfig.md) selects this path for a non-GET request with a nonblank `X-Queue`. The handler removes this header and adds `X-Originally-Queued: true` so delivery does not immediately requeue itself. A plain GET with `X-Queue` bypasses direct queueing. For multiple writes in one HTTP call see [packing](../gateleen-packing/README_packing.md).

## Pause and resume a queue

A lock holds pending work while the queue continues to accept writes. Use a fresh queue on a disposable playground. The [uploaded rules](../gateleen-playground/src/main/resources/playground/server/admin/v1/routing/rules) proxy both `/playground/server/queuing/` and `/playground/server/redisques/` to Redisques on port 7015. The paths below use the first prefix.

### Hold one write

```sh
base=http://localhost:7012/playground
api="$base/server/queuing"
name="learn-lock-$(date +%s)"
lock="$api/locks/$name"
book="$base/learn/held/$name"

curl -i -X PUT -H 'X-RP-Usr: demo' "$lock"
curl -i "$lock"
curl -sS "$api/locks/"
curl -i -X PUT -H 'Content-Type: application/json' -H "X-Queue: $name" \
  -d '{"title":"Emma"}' "$book"
curl -sS "$api/queues/"
curl -i "$book"
```

Expect 200 for both lock requests. The lock list should include your queue in `locks`. The book PUT should return 202. While the lock is present, the queue should appear in `queues` and the new book should still return 404.

### Release the write

Run these commands in the same shell. If you stop halfway through the exercise, release the lock you created with the first command.

```sh
curl -i -X DELETE "$lock"
curl -i "$lock"
curl -i "$book"
```

Expect 200 for DELETE, then 404 with `No such lock` for the lock lookup. Delivery is asynchronous. Retry the book GET until it returns `{"title":"Emma"}`, then remove the test book with `curl -i -X DELETE "$book"`. See [QueueTest.testQueueLock](../gateleen-test/src/test/java/org/swisspush/gateleen/queue/QueueTest.java).

### Lock API

| Method and path under `/playground/server/queuing` | Request and result |
| --- | --- |
| GET `/locks/` | List locked queues, for example `{"locks":["learn-books"]}`. |
| GET `/locks/<queue>` | Read lock metadata as JSON. An absent lock returns 404. |
| PUT `/locks/<queue>` | Create a lock with an empty request body. Redisques reads the requester from `X-RP-Usr` by default. Success returns 200. |
| DELETE `/locks/<queue>` | Release one lock. Pending items remain eligible for delivery. Success returns 200. |
| POST `/locks` | Lock several queues with a JSON body such as `{"locks":["learn-a","learn-b"]}`. Success returns 200 with `OK`. An empty list gives 400. |
| POST `/locks?bulkDelete=true` | Release the named locks with the same JSON body. Success returns 200 with a count such as `{"deleted":2}`. |
| DELETE `/locks` | **Releases all locks** on this Redisques instance. This can resume unrelated queues. The response reports the `deleted` count. |

Use the exact queue name, including any [splitter suffix](#queue-splitter). The playground [disables queue name decoding](../gateleen-runconfig/src/main/java/org/swisspush/gateleen/runconfig/RunConfig.java). Inspect the [circuit breaker](#queue-circuit-breaker) before releasing an automatic lock. A failing route can cause the queue to lock again.

## Submit work from Java

Use [QueueClient](src/main/java/org/swisspush/gateleen/queue/queuing/QueueClient.java) with a Vert.x instance connected to Redisques and a running [QueueProcessor](src/main/java/org/swisspush/gateleen/queue/queuing/QueueProcessor.java). Import `org.swisspush.gateleen.queue.queuing.QueueClient`, Gateleen's [HttpRequest](../gateleen-core/src/main/java/org/swisspush/gateleen/core/http/HttpRequest.java) from `org.swisspush.gateleen.core.http`, and the Vert.x types `io.vertx.core.http.HttpMethod`, `io.vertx.core.MultiMap` and `io.vertx.core.json.JsonObject`. The optional monitoring handler can be `null`. Pass the queue name as a separate argument and omit `X-Queue` from the stored request to avoid queueing the delivery again.

```java
QueueClient queues = new QueueClient(vertx, monitoringHandler);
HttpRequest write = new HttpRequest(
    HttpMethod.PUT, "/playground/learn/queued/3",
    MultiMap.caseInsensitiveMultiMap().add("Content-Type", "application/json"),
    new JsonObject().put("title", "Dune").toBuffer().getBytes());

queues.enqueueFuture(write, "learn-java")
    .onSuccess(ignored -> System.out.println("Accepted by Redisques"))
    .onFailure(error -> System.err.println(error.getMessage()));
```

After acceptance, GET `/playground/learn/queued/3` to confirm delivery. To hold the write instead, replace the `enqueueFuture` call with the following. Choose a dedicated queue and release it when the destination is ready.

```java
String heldQueue = "learn-java-held";
queues.lockedEnqueue(write, heldQueue, "demo", accepted -> {
    if (accepted) {
        System.out.println("Write queued and held");
    } else {
        System.err.println("Check the queue and lock before retrying");
    }
});
```

After the callback reports success, run `queues.deleteLock(heldQueue).onFailure(Throwable::printStackTrace)` or DELETE `/playground/server/queuing/locks/learn-java-held`. Unlocking permits delivery. **Deleting queue items discards pending work.**

| Method | Completion and failure behavior |
| --- | --- |
| `enqueueFuture(HttpRequest, String queue)` | Returns `Future<Void>`. An `ok` reply completes it and an error reply fails it with the Redisques message. The current implementation reads the reply without checking for event bus failure, so a missing reply can leave the future pending. |
| `lockedEnqueue(HttpRequest, String queue, String lockRequestedBy, Handler<Boolean>)` | Sends a single operation to lock and enqueue. The callback receives true on an `ok` reply and false on an error reply or event bus failure. |
| `deleteLock(String queue)` | Returns `Future<Void>`. Fails on a failed event bus request or a non-`ok` reply. |
| `deleteAllQueueItems(String queue, boolean unlock)` | Returns `Future<Void>`. Pass `false` to retain an existing lock, or `true` to request its removal too. Any reply completes the future, even an error reply. A failed event bus request fails it. Verify the queue contents separately. |

For example, `queues.deleteAllQueueItems(heldQueue, false)` discards **every** pending item in the example queue while keeping it locked. Use this only when you intend to abandon the writes. See [QueueClientTest](src/test/java/org/swisspush/gateleen/queue/queuing/QueueClientTest.java) for reply handling.

## Choose retry, expiry and duplicate behavior

| Header | Example | Effect |
| --- | --- | --- |
| `X-Queue` | `learn-books` | Select a logical queue |
| `X-Queue-Retry-404` | `0` | Stop retrying an HTTP 404 and remove the item |
| `X-Queue-Retry-4xx` | `0` | Apply that policy to the 4xx class unless an exact header applies |
| `X-Queue-Expire-After` | `120` | Queue lifetime in seconds, taking precedence over `X-Expire-After` |
| `X-Client-Timestamp` | `2026-01-15T10:00:00Z` | Original send time for optional pre-enqueue expiry checks |
| `X-Duplicate-Check` | `60` | Use a Redis duplicate check with a 60-second lifetime |

### Queue retry configuration

The processor treats 2xx and 409 as complete. For other HTTP statuses [QueueRetryUtil](src/main/java/org/swisspush/gateleen/queue/queuing/QueueRetryUtil.java) reads the exact status header before the class header. **Only 0 stops retrying.** A nonzero number does not impose a retry count. Missing or invalid values leave retrying enabled. Pending failures can block later work in that queue.

A retrying [HTTP forwarder](../gateleen-routing/README_routing.md#request-retries) consumes its own attempts before reporting a result to the queue. For example, two extra forwarding retries can produce three backend calls per delivery attempt. Design writes to tolerate repeated delivery.

### Dropping expired requests

- With `enqueueExpiredRequest=false`, direct and packed requests can be dropped **before** enqueueing. [ExpiryCheckHandler](../gateleen-core/src/main/java/org/swisspush/gateleen/core/util/ExpiryCheckHandler.java) compares elapsed time with the queue lifetime or the resource lifetime fallback. For example, `X-Client-Timestamp: 2026-01-15T10:00:00Z` with `X-Queue-Expire-After: 60` expires at 10:01:00Z. An absent or unparseable client timestamp skips this early check. Both handlers use the public static `QueuingHandler.isRequestExpired(MultiMap headers)`. The playground uses the constructors that enqueue by default.
- Direct early drops default to 202. Change this with the `QueuingHandler` constructor that takes a `RequestQueue`, `enqueueExpiredRequest` and `expiredRequestStatusCode`. The `MonitoringHandler` overload with a status code always enqueues expired requests, so its code is never used. [Packed items](../gateleen-packing/README_packing.md) are checked individually and only the expired ones are dropped.
- During processing, each item is checked against its stored `queueTimestamp`. An expired item is skipped. Use [ResourceQueueExpiryTest](../gateleen-test/src/test/java/org/swisspush/gateleen/queue/expiry/ResourceQueueExpiryTest.java) to distinguish queue lifetime from [storage lifetime](../gateleen-core/README_core.md).

[DuplicateCheckHandler](src/main/java/org/swisspush/gateleen/queue/duplicate/DuplicateCheckHandler.java) uses the request URI and body to build its Redis key. A duplicate detected during the configured interval also receives 202 without another enqueue. Requests that differ only in headers can share that key.

## Queue splitter

Split independent work into subqueues when one queue cannot drain fast enough. Separate subqueues can progress concurrently, so avoid splitting requests that require one global order. [QueueSplitterImpl](src/main/java/org/swisspush/gateleen/queue/queuing/splitter/QueueSplitterImpl.java) selects a configured match before considering a header-driven split. [NoOpQueueSplitter](src/main/java/org/swisspush/gateleen/queue/queuing/splitter/NoOpQueueSplitter.java) leaves names unchanged.

### Static and request-based rules

The playground uploads [queueSplitters](../gateleen-playground/src/main/resources/playground/server/admin/v1/queueSplitters) to `/playground/server/admin/v1/queueSplitters`. PUT a complete document matching the [schema](src/main/resources/gateleen_queue_splitter_configuration_schema) to change it. Each key is a regex that must match the whole queue name. Each rule needs `postfixFromStatic` or `postfixFromRequest` and may add `postfixDelimiter` and a free-text `description`. This example shows two independent rules.

```json
{
  "learn-static": {"postfixFromStatic": ["A", "B"]},
  "learn-user-[a-z]+": {
    "postfixDelimiter": "_",
    "postfixFromRequest": {
      "url": ".*/books/([^/]+)",
      "header": "x-rp-deviceid"
    }
  }
}
```

- [Static splitting](src/main/java/org/swisspush/gateleen/queue/queuing/splitter/executors/QueueSplitExecutorFromStaticList.java) cycles through `learn-static-A` and `learn-static-B`. The default delimiter is `-`.
- [Request splitting](src/main/java/org/swisspush/gateleen/queue/queuing/splitter/executors/QueueSplitExecutorFromRequest.java) appends URL capture groups in order, followed by the header if present. Queue `learn-user-demo`, path `/playground/books/2` and device ID `desk` give `learn-user-demo_2_desk`. Either source may be configured alone.
- With no matching configured rule, `X-Static-Queue-Count: 3` creates a round-robin split with suffixes `-Q1` to `-Q3`. Counts below two disable that dynamic split. The handler caches the choice per queue and expires it after 24 hours without access. See [QueueSplitterImplTest](src/test/java/org/swisspush/gateleen/queue/queuing/splitter/QueueSplitterImplTest.java).

## Redisques batch delivery

[QueueProcessorTest](src/test/java/org/swisspush/gateleen/queue/queuing/QueueProcessorTest.java) demonstrates the internal event bus format. This feature combines items **at dequeue time**. For incoming HTTP batching use `X-Packed` instead.

Each queue item is a serialized JSON string. The message's `payload` is itself the encoded array of those strings. The following Vert.x example constructs a batch of two items with identical destinations. The Base64 value decodes to `{"key":"value"}`.

```java
String item = new JsonObject()
    .put("method", "PUT")
    .put("uri", "/playground/learn/batch")
    .put("headers", new JsonArray())
    .put("payload", "eyJrZXkiOiJ2YWx1ZSJ9")
    .put("queueTimestamp", System.currentTimeMillis())
    .encode();
JsonObject batch = new JsonObject()
    .put("batchQueue", true)
    .put("queue", "learn-batch")
    .put("payload", new JsonArray().add(item).add(item).encode());
```

The processor removes expired items first. If none remain it acknowledges the message without making an HTTP request. Otherwise it uses the first remaining item's method, URI and headers, removes the original Content-Length and combines the decoded **JSON objects** into the following HTTP body. If any decoded payload is not a JSON object, the whole message gets an error reply and no request is sent. Keep request metadata consistent across a batch.

```json
[{"key":"value"},{"key":"value"}]
```

## Queue circuit breaker

The circuit breaker can suspend delivery to a failing route while other queues progress. [Rule mapping](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/util/QueueCircuitBreakerRulePatternToCircuitMapping.java) derives a circuit identifier from the routing rule pattern. The queue name and the circuit identifier are different. Inspect the API to find the relevant identifier.

```mermaid
stateDiagram-v2
    [*] --> CLOSED
    CLOSED --> OPEN: Minimum samples and error threshold reached
    OPEN --> HALF_OPEN: Periodic check
    HALF_OPEN --> CLOSED: Sample succeeds
    HALF_OPEN --> OPEN: Sample fails
```

| State | What happens to queued work |
| --- | --- |
| CLOSED | Delivery proceeds. Statistics can be updated after each processed request. |
| OPEN | The processor returns an error to Redisques without calling the target. Affected queues are locked. |
| HALF_OPEN | Each `unlockSampleQueues` run releases one sample queue per half-open circuit, the one unlocked least recently. Success closes the circuit and failure reopens it. |

Closing a circuit, whether by a successful sample or the API, sets its `failRatio` to 0, clears its success and failure statistics and schedules all its locked queues for release. The `unlockQueues` task then releases **one queue per run**, so 100 queues at a 10000 ms interval take about 17 minutes.

### Configuration and recovery

The [playground configuration](../gateleen-playground/src/main/resources/playground/server/admin/v1/circuitbreaker) under `/playground/server/admin/v1/circuitbreaker` enables checks, statistics and all three recovery tasks. The [schema](src/main/resources/gateleen_queue_schema_circuitBreakerConfiguration) requires a complete document. Each task object contains `enabled` and `interval` in milliseconds. In your own server, choose the configuration URI when you create the manager and pass it to `QueueCircuitBreakerImpl`.

```java
new QueueCircuitBreakerConfigurationResourceManager(vertx, storage, SERVER_ROOT + "/admin/v1/circuitbreaker");
```

| Property | Library default | Playground | Meaning |
| --- | --- | --- | --- |
| `circuitCheckEnabled` | false | true | Check the circuit before delivery |
| `statisticsUpdateEnabled` | false | true | Record processing results |
| `errorThresholdPercentage` | 90 | 99 | Failure percentage required to open |
| `entriesMaxAgeMS` | 86400000 | 43200000 | Age limit for observations |
| `minQueueSampleCount` | 100 | 4 | Minimum samples for opening |
| `maxQueueSampleCount` | 5000 | 2500 | Limit on retained samples, applied separately to successes and failures |
| `openToHalfOpen` | off, 120000 | on, 120000 | Move open circuits to half-open |
| `unlockSampleQueues` | off, 120000 | on, 120000 | Release recovery samples |
| `unlockQueues` | off, 10000 | on, 10000 | Gradually release queues after closure |

With four distinct recent failures and no successes, the playground's sample count and 99% threshold are both met. Repeated attempts with the same request ID do not necessarily add distinct samples. The implementation uses `x-rp-unique_id` or falls back to the URI. Size the window for the expected rate of distinct requests and the backlog you can tolerate. See [statistics updates](src/main/resources/circuitbreaker_update.lua) and [recovery tasks](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/impl/QueueCircuitBreakerImpl.java).

For example, suppose a server fails at about 10000 active queues and normally has 2000. If a backend fed by 600 requests per minute goes down, the server has about 13 minutes. A reasonable configuration would be:

- `entriesMaxAgeMS` of 300000 (5 minutes), about half of that survival time.
- `maxQueueSampleCount` of 4000, which exceeds the distinct requests expected for one route within the window.
- `errorThresholdPercentage` of 80 to make the breaker less aggressive.

### Inspect and close circuits

The [circuit API](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/api/QueueCircuitBreakerHttpRequestHandler.java) listens on port 7013 in the playground. The [routing rules](../gateleen-playground/src/main/resources/playground/server/admin/v1/routing/rules) forward the following requests through port 7012. First list the circuits and use a **top-level key** from the JSON response as `<id>`. A new playground can return `{}`.

```sh
circuits=http://localhost:7012/playground/server/queuecircuitbreaker/circuit
curl -sS "$circuits/_all"
```

| Method and suffix | Result |
| --- | --- |
| GET `/_all` | JSON object keyed by circuit ID. Each entry can include `status` and `infos`. |
| GET `/<id>` | One circuit's `status` and `info`. `info` can contain `failRatio`, `circuit` (the routing rule pattern) and `metricName`, depending on the stored statistics. |
| GET `/<id>/status` | A single status, for example `{"status":"closed"}`. Other states are `open` and `half_open`. |
| PUT `/<id>/status` | Close one circuit with `{"status":"closed"}`. Success returns 200 with an empty body. |
| PUT `/_all/status` | Close **all** circuits with the same body. This affects unrelated queues too. |
| GET `/_all/status` | Returns 405. Use GET `/_all` to inspect all states. |

The direct listener also accepts `GET http://localhost:7013/playground/server/queuecircuitbreaker/circuit` without a suffix. Use `/_all` through port 7012 because the proxy rule requires a slash after `circuit`.

Check that the backend has recovered before requesting closure. An invalid status body returns 400 and a request to set `open` or `half_open` returns 403. Read failures reported by storage can produce 404. [Redis storage](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/impl/RedisQueueCircuitBreakerStorage.java) treats missing state as `closed`, so a status lookup alone cannot establish that a circuit exists. A failed event bus request gives 500.

### Circuit breaker event bus API

Constructing [QueueCircuitBreakerHttpRequestHandler](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/api/QueueCircuitBreakerHttpRequestHandler.java) registers a **local** consumer at `gateleen.queue-circuit-breaker.http-request-api`. Send a Vert.x request on the same instance. Use [QueueCircuitBreakerAPI](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/api/QueueCircuitBreakerAPI.java) to build the JSON message. Both classes are in `org.swisspush.gateleen.queue.queuing.circuitbreaker.api`.

```java
String address = QueueCircuitBreakerHttpRequestHandler.HTTP_REQUEST_API_ADDRESS;
vertx.eventBus().<JsonObject>request(address, QueueCircuitBreakerAPI.buildGetAllCircuitsOperation())
    .onSuccess(message -> {
        JsonObject reply = message.body();
        if ("ok".equals(reply.getString("status"))) {
            System.out.println(reply.getJsonObject("value").fieldNames());
        } else {
            System.err.println(reply.getString("message"));
        }
    })
    .onFailure(error -> System.err.println(error.getMessage()));
```

The example prints known circuit IDs. Use one of those IDs for `id` below. Operations with an ID send it in `payload.circuit`. The two operations that affect all circuits omit `payload`.

| Operation | Builder on `QueueCircuitBreakerAPI` | Successful reply |
| --- | --- | --- |
| `getAllCircuits` | `buildGetAllCircuitsOperation()` | `value` contains the same object as GET `/_all` |
| `getCircuitInformation` | `buildGetCircuitInformationOperation(id)` | `value` contains `status` and `info` |
| `getCircuitStatus` | `buildGetCircuitStatusOperation(id)` | `value.status` is the circuit state |
| `closeCircuit` | `buildCloseCircuitOperation(id)` | `{"status":"ok"}` |
| `closeAllCircuits` | `buildCloseAllCircuitsOperation()` | `{"status":"ok"}` after requesting closure for every circuit |

For example, `buildGetCircuitStatusOperation("example-id")` produces this request. Replace `example-id` with a real ID.

```json
{"operation":"getCircuitStatus","payload":{"circuit":"example-id"}}
```

A successful reply for a closed circuit is `{"status":"ok","value":{"status":"closed"}}`. The outer `status` describes the request. The inner `status` describes the circuit. Unsupported operations and storage errors return `{"status":"error","message":"..."}` through the success callback. A timeout or missing consumer goes to `onFailure`. See [event bus tests](src/test/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/api/QueueCircuitBreakerHttpRequestHandlerTest.java).

### Metrics and auditing

[QueueCircuitBreakerMetricsCollector](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/monitoring/QueueCircuitBreakerMetricsCollector.java) exports `gateleen_circuitbreaker_status` (0 closed, 1 half-open, 2 open) and `gateleen_circuitbreaker_failratio` (percentage), tagged by the routing rule's `metricName`. Set `metricName` on the routing rules to tell circuits apart. The constructor interval is in seconds.

```java
new QueueCircuitBreakerMetricsCollector(
    vertx, lock, queueCircuitBreakerStorage, meterRegistry, exceptionFactory, 10);
```

For configuration changes, enable `enableResourceLogging(true)` on [QueueCircuitBreakerConfigurationResourceManager](src/main/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/configuration/QueueCircuitBreakerConfigurationResourceManager.java) and add a [logging](../gateleen-logging/README_logging.md) filter for PUT on `/playground/server/admin/v1/circuitbreaker`.
