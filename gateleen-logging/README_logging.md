# gateleen-logging

Capture selected HTTP exchanges for debugging or [replay](../gateleen-player/README_player.md). [LoggingResourceManager](src/main/java/org/swisspush/gateleen/logging/LoggingResourceManager.java) owns the configuration at `/playground/server/admin/v1/logging`. The [playground defaults](../gateleen-playground/src/main/resources/playground/server/admin/v1/logging) select no headers or payloads.

## Record one local request

Use a disposable [playground](../gateleen-playground/README_playground.md) and synthetic data. For a file destination start the JAR with a writable directory. Include the trailing slash because the appender concatenates the directory and file name.

```sh
mkdir -p logs
java -Dorg.swisspush.logging.dir=logs/ -jar gateleen-playground/target/playground.jar
```

After the static upload, save this as `logging.json`. The example selects PUTs to just one collection and records only a correlation header.

```json
{
  "headers": ["x-rp-unique_id"],
  "payload": {
    "destinations": [
      {"name": "books", "type": "file", "file": "books.log"}
    ],
    "filters": [
      {"url": "/playground/learn/books/[^/]+", "method": "PUT", "destination": "books"}
    ]
  }
}
```

From another terminal, save the old document and exercise the filter.

```sh
base=http://localhost:7012/playground
config="$base/server/admin/v1/logging"
curl -fsS "$config" -o logging-before.json
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @logging.json "$config"
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Emma"}' "$base/learn/books/2"
curl -sS "$base/learn/books/2"
```

Inspect `logs/books.log` relative to the server working directory. Each entry is a JSON line with `url`, `method`, `statusCode`, `statusMessage`, `request` and `response`. The last two contain `headers` and, for `application/json` content only, `body`. The GET should not match this filter. Restore the configuration with `curl -i -X PUT -H 'Content-Type: application/json' --data-binary @logging-before.json "$config"`.

## Select headers and payloads

- Omitted `headers` logs all headers, including potentially sensitive ones. Use `[]` for none or an explicit list. This controls recorded headers independently of payload selection.
- [LoggingHandler](src/main/java/org/swisspush/gateleen/logging/LoggingHandler.java) processes filters in order. Put specific entries before broad ones. Every property in one filter must match. `url` and `method` are full regex matches. An additional header key compares its value case-insensitively. A missing or mismatched header can stop further matching.
- Use the **string** `"true"` for `reject`. The handler checks the URL first and a rejection stops evaluation. Use a narrow URL for exclusions. A request carrying `x-skip-request-log` skips logging.
- A filter without `destination` uses the key `default`. Each destination needs `name` and a `type` of `file` or `eventBus`. A file destination needs `file`. An event bus destination needs `address` and can include `metadata` for delivery headers. Its `transmission` defaults to `publish`, which reaches all consumers. `send` selects one.

For example, add this object to `payload.destinations` and set the chosen filter's `destination` to `events`.

```json
{
  "name": "events",
  "type": "eventBus",
  "address": "event/learn-books",
  "metadata": "demo",
  "transmission": "publish"
}
```

See the [schema](src/main/resources/gateleen_logging_schema_logging), [LoggingHandlerTest](src/test/java/org/swisspush/gateleen/logging/LoggingHandlerTest.java) and [RequestPropertyFilterTest](src/test/java/org/swisspush/gateleen/logging/RequestPropertyFilterTest.java).

## Log configuration updates and custom handlers

Route requests for the configuration URI through `loggingResourceManager.handleLoggingResource(request)`. It validates a PUT against the schema and returns 400 with details on failure. A DELETE clears the active filters.

For forwarded requests, construct `LoggingHandler(loggingResourceManager, logAppenderRepository, request, vertx.eventBus())`, append request and response payloads and call `log()`. For handlers that finish before forwarding, register the [local consumer](src/main/java/org/swisspush/gateleen/logging/RequestLoggingConsumer.java) once in the application.

```java
new RequestLoggingConsumer(vertx, loggingResourceManager, logAppenderRepository);
```

Enable `enableResourceLogging(true)` on the relevant component, then include its URI and method in a payload filter. For example, match `/playground/server/admin/v1/schedulers` and `PUT` for schedule changes. [RequestLogger](../gateleen-core/src/main/java/org/swisspush/gateleen/core/logging/RequestLogger.java) sends these entries over the event bus. A component's logging flag alone does not install the consumer.
