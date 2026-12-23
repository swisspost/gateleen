# gateleen-delegate

A delegate turns one incoming request into a predefined sequence of HTTP requests. Use a fixed payload for a repeatable task, or transform the incoming JSON before forwarding it. Routes, [listeners](../gateleen-hook/README_hook.md) and [schedulers](../gateleen-scheduler/README_scheduler.md) can also call delegates.

## Publish a book summary

Start the [playground](../gateleen-playground/README_playground.md). Save this definition as `publish-book.json`. The pattern captures the last part of the execution URI as `$1`. The first request copies the title from the input and the second writes a receipt.

```json
{
  "methods": ["PUT"],
  "pattern": ".*/execution/([^/]+)",
  "requests": [
    {
      "method": "PUT",
      "uri": "/playground/learn/summaries/$1",
      "headers": [["Content-Type", "application/json"]],
      "transform": [{"operation": "shift", "spec": {"title": "title"}}]
    },
    {
      "method": "PUT",
      "uri": "/playground/learn/receipts/$1",
      "payload": {"published": true, "id": "$1"}
    }
  ]
}
```

```sh
base=http://localhost:7012/playground
task="$base/server/admin/v1/delegates/publish-book"
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @publish-book.json "$task/definition"
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Emma","pages":400}' "$task/execution/2"
curl -sS "$base/learn/summaries/2"
curl -sS "$base/learn/receipts/2"
```

Expect `{"title":"Emma"}` and `{"published":true,"id":"2"}`. The execution response comes from the last request reached. [Delegate](src/main/java/org/swisspush/gateleen/delegate/Delegate.java) advances after each 2xx response and stops at a failure. Earlier writes remain. A queued step can return 202 before its work finishes.

To remove the example definition run `curl -i -X DELETE "$task"`. This leaves the generated resources in place. The [integration tests](src/test/java/org/swisspush/gateleen/delegate/DelegateTest.java) use a different delegate root.

## Design a definition

Each delegate lives under the delegate root configured for the handler. PUT `<root><name>/definition` to register or replace it and DELETE `<root><name>` to remove it. Send any request to `<root><name>/execution/<path>` to run it. Its `methods` and `pattern` decide whether the steps run.

[DelegateHandler](src/main/java/org/swisspush/gateleen/delegate/DelegateHandler.java) validates a definition against the [schema](src/main/resources/gateleen_delegate_schema_delegates). Supply `methods`, a regex `pattern` matching the whole execution URI and a `requests` array. Each step has a `uri`, a `method` (GET, PUT, POST or DELETE) and **exactly one** body option.

| Option | Input and use |
| --- | --- |
| `payload` | Fixed JSON object with optional regex capture substitutions. A definition with only fixed payloads can ignore the execution body. |
| `transform` | Jolt specification applied to the execution JSON. The identity transform is `[{"operation":"shift","spec":{"@":""}}]`. |
| `transformWithMetadata` | Jolt specification over `urlParts`, `headers` and `payload`. Index 0 holds the whole URI, index 1 the first capture. Repeated header values are comma-joined. |

For example, this request step wraps the submitted document as a [Kafka](../gateleen-kafka/README_kafka.md) record with its ID as the key. It requires a configured producer.

```json
{
  "method": "POST",
  "uri": "/playground/server/streaming/books",
  "transformWithMetadata": [
    {
      "operation": "shift",
      "spec": {
        "urlParts": {"1": "records[0].key"},
        "payload": {"@": "records[0].value"}
      }
    }
  ]
}
```

Use `headers` for explicit pairs. The step then sends only those headers. Alternatively, `dynamicHeaders` starts with original headers and supports [header functions](../gateleen-routing/README_routing.md), such as `[{"header":"x-source","value":"library","mode":"complete"}]`. Only one header mechanism may be specified per step.

## Troubleshooting

- **400 on registration** — Check the selected body and header options and validate each [Jolt specification](https://github.com/bazaarvoice/jolt). The [Jolt demo](https://jolt-demo.appspot.com/) helps to try a specification against sample input.
- **400 on execution** — If any step uses a transformation, provide valid JSON. Check [TransformPayloadInputBuilder](src/main/java/org/swisspush/gateleen/delegate/TransformPayloadInputBuilder.java) when referring to metadata.
- **200 with no writes** — Check the method and pattern. An unmatched execution of a known delegate normally returns 200. Applications can supply `unmatchedDelegateStatusCode` when constructing the handler.
- To audit changes, enable `delegateHandler.enableResourceLogging(true)` and configure [logging](../gateleen-logging/README_logging.md) for PUT on `/playground/server/admin/v1/delegates/.*/definition`.
