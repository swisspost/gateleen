# gateleen-playground

The playground connects [Gateleen handlers](../gateleen-runconfig/README_runconfig.md) to Redis and serves a small browser for exploring resources. Follow the [build, upload and first collection](../README.md#run-the-playground) with a disposable Redis instance.

## Explore the running example

Open [the home page](http://localhost:7012/playground/) and choose **Go to Resources**. Browse `storage` to see data under `/playground`. The [routing rules](src/main/resources/playground/server/admin/v1/routing/rules) map `/playground/server/storage(.*)` to `/playground$1` in the main store.

After creating the two books in the root guide, compare these reads. Both should return the same book. The final request demonstrates a deliberate failure without taking down a service.

```sh
base=http://localhost:7012/playground
curl -i "$base/learn/books/1"
curl -i "$base/server/storage/learn/books/1"
curl -i "$base/service/unavailable/demo"
```

Expect `503` for the third request. The demo rule routes it to [CustomHttpResponseHandler](../gateleen-routing/src/main/java/org/swisspush/gateleen/routing/CustomHttpResponseHandler.java). If the alias returns 404, check the uploaded rules.

## Check the server and queues

| Task | Where to start |
| --- | --- |
| Read server info, check debug output or time a simulated response | [Built-in diagnostic endpoints](../gateleen-routing/README_routing.md#built-in-diagnostic-endpoints) |
| Pause a test queue, inspect the lock and resume delivery | [Queue locks](../gateleen-queue/README_queue.md#pause-and-resume-a-queue) and [Java client](../gateleen-queue/README_queue.md#submit-work-from-java) |
| Investigate a route that stopped delivering | [Circuit breaker HTTP API](../gateleen-queue/README_queue.md#inspect-and-close-circuits) and [local event bus API](../gateleen-queue/README_queue.md#circuit-breaker-event-bus-api) |

## Where configuration lives

The upload profile copies [these resources](src/main/resources/playground/server/admin/v1) to `/playground/server/admin/v1/`. Read a resource before editing it. A PUT replaces the document, so preserve unrelated entries and rule order.

```sh
curl -sS http://localhost:7012/playground/server/admin/v1/routing/rules
```

| Relative path | What to explore |
| --- | --- |
| [routing/rules](src/main/resources/playground/server/admin/v1/routing/rules) | Page aliases, service routes, the discard route and the final storage fallback |
| [hookconfig](src/main/resources/playground/server/admin/v1/hookconfig) | Event bus settings for the [JavaScript](../gateleen-hook-js/README_hook-js.md) and [TypeScript](../gateleen-hook-ts/README.md) demos |
| [validation](src/main/resources/playground/server/admin/v1/validation), [contentTypeConstraints](src/main/resources/playground/server/admin/v1/contentTypeConstraints) | JSON rules and permitted request media types |
| [logging](src/main/resources/playground/server/admin/v1/logging), [schedulers](src/main/resources/playground/server/admin/v1/schedulers) | Request logging and periodic cleanup |
| [queueSplitters](src/main/resources/playground/server/admin/v1/queueSplitters), [circuitbreaker](src/main/resources/playground/server/admin/v1/circuitbreaker) | Queue naming and delivery failure handling |
| [kafka/topicsConfig](src/main/resources/playground/server/admin/v1/kafka/topicsConfig) | Example topics. Actual delivery requires a reachable broker. |

[Server.java](src/main/java/org/swisspush/gateleen/playground/Server.java) also registers endpoints without example files, including `routing/config`, `qos` and `delegates/`. The [integration fixture](../gateleen-test/src/test/java/org/swisspush/gateleen/AbstractTest.java) includes additional merge and property handlers.

## Troubleshooting

- **Connection refused** — Check the Java process, Redis on `localhost:6379` and port conflicts. The public server uses 7012, the circuit breaker uses 7013 and Redisques uses 7015. Port 8989 is only used for the router's default storage rule, which applies when no valid routing rules are stored.
- **Empty page or 404** — Use the trailing slash in `/playground/`. Wait for the listener before running `mvn deploy -PuploadStaticFiles` from the repository root. Check `/playground/server/pages/index.html` directly. The startup log's `/gateleen/` URL is stale.
- **Upload cannot resolve WebJars** — Complete `mvn install -PpublicRepos` before starting the playground. To change the upload destination, pass `-DtargetHost=... -DtargetPort=...`. These properties change the uploader only.
- **415 on a write** — Declare `Content-Type: application/json` for JSON. See [media type checks](../gateleen-security/README_security.md).
- **Clustering** — The JAR creates a standalone Vert.x instance in `Server.main` and ignores command-line flags such as `-cluster`. To share the event bus with your own verticles, change the bootstrap to `Vertx.clusteredVertx(options, handler)`, deploy the verticles on that instance and add a cluster manager dependency with its configuration on the classpath.

For Redis overrides, [Server](src/main/java/org/swisspush/gateleen/playground/Server.java) reads `config.properties` under the directory specified by `-Dorg.swisspush.config.dir=...`. Check [RunConfig](../gateleen-runconfig/README_runconfig.md) before changing hosts. Storage and queue modules build separate configuration.
