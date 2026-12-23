# gateleen-kafka

Publish JSON records to Apache Kafka with HTTP POST. Gateleen only produces; consuming from Kafka is not implemented. Use a separate Kafka consumer to verify delivery. For HTTP-only practice, the [delegate walkthrough](../gateleen-delegate/README_delegate.md) shows how to prepare the record envelope.

## Send one record

Start the [playground](../gateleen-playground/README_playground.md). Use a development broker accessible to the server at `localhost:9092` and a writable topic named `books`. The [bundled topic configuration](../gateleen-playground/src/main/resources/playground/server/admin/v1/kafka/topicsConfig) sends every matching topic there. Start your consumer on `books` before sending the request.

```sh
base=http://localhost:7012/playground/server
curl -sS "$base/admin/v1/kafka/topicsConfig"
curl -i -X POST -H 'Content-Type: application/json' "$base/streaming/books" \
  -d '{"records":[{"key":"2","value":{"title":"Emma"},"headers":{"source":"library"}}]}'
```

Expect HTTP 200 after successful sends. The consumer should see key `2`, the JSON value `{"title":"Emma"}` and a `source` header. Gateleen sends the records individually. A failed multi-record request can leave some records published, so consider duplicate handling before retrying.

## Request contract

[KafkaTopicExtractor](src/main/java/org/swisspush/gateleen/kafka/KafkaTopicExtractor.java) removes the configured streaming prefix from the request URI. Supply a single topic name without an extra slash or query string. [KafkaProducerRecordBuilder](src/main/java/org/swisspush/gateleen/kafka/KafkaProducerRecordBuilder.java) parses the `records` array.

| Field | Type | Meaning |
| --- | --- | --- |
| `records` | Array | Provide one or more records for delivery |
| `value` | Required JSON object | Encoded as the Kafka message value |
| `key` | Optional string | Records with the same key go to the same partition. Without a key the producer's default partitioner spreads records. |
| `headers` | Optional object of string values | Kafka record headers, independent of the HTTP headers |

The playground connects [KafkaMessageValidator](src/main/java/org/swisspush/gateleen/kafka/KafkaMessageValidator.java) to the [validation resource](../gateleen-validation/README_validation.md). A matching rule for POST must provide `schema.location`. The validator checks each **value**, before sending the batch. Without a matching rule this schema check is skipped.

## Route topics to producers

The [server](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) builds [KafkaHandler](src/main/java/org/swisspush/gateleen/kafka/KafkaHandler.java) with `configResourceUri` set to `/playground/server/admin/v1/kafka/topicsConfig` and `streamingPath` set to `/playground/server/streaming/`. It calls `initialize()` and installs the handler in [RunConfig](../gateleen-runconfig/README_runconfig.md).

PUT a complete document to the configuration URI to change producers. Save the previous version first. The first topic regex, in document order, that matches the whole topic name wins. Put specific patterns before a catch-all. This example sends `library.books` to port 9092 and `books` to port 9093. Use reachable brokers in your own deployment.

```json
{
  "library[.].+": {
    "bootstrap.servers": "localhost:9092",
    "key.serializer": "org.apache.kafka.common.serialization.StringSerializer",
    "value.serializer": "org.apache.kafka.common.serialization.StringSerializer"
  },
  ".+": {
    "bootstrap.servers": "localhost:9093",
    "key.serializer": "org.apache.kafka.common.serialization.StringSerializer",
    "value.serializer": "org.apache.kafka.common.serialization.StringSerializer",
    "acks": "1"
  }
}
```

Each entry requires bootstrap servers and both serializer class names. `bootstrap.servers` is a `host1:port1,host2:port2` list used only for initial cluster discovery, so it need not name every broker. Serializers implement `org.apache.kafka.common.serialization.Serializer`. Additional [producer settings](https://kafka.apache.org/documentation/#producerconfigs) must be strings. A PUT that violates the [configuration schema](src/main/resources/gateleen_kafka_topic_configuration_schema) is rejected with 400 and not stored. `${name}` placeholders are resolved from the map passed to `KafkaHandlerBuilder.withProperties`.

### Updates and failures

| Situation | Runtime outcome |
| --- | --- |
| Resource missing at startup | `initialize()` logs a warning and completes. The handler stays uninitialized and publishes return 404 until a configuration is stored. |
| Malformed JSON or entry, unresolved placeholder (also when no properties map is set) or invalid regex | [KafkaConfigurationParser](src/main/java/org/swisspush/gateleen/kafka/KafkaConfigurationParser.java) rejects the entire set. At startup the handler remains uninitialized. During an update the existing rules and producers remain active. |
| Valid empty object `{}` | Close active producers and remain initialized with no topic mappings. |
| Producer creation fails after parsing | Old producers have been closed. Partially created replacements are closed too and the handler is left uninitialized. |

HTTP resource validation and applying a configuration are separate. A runtime failure can leave the stored document different from the active rules. Inspect logs and `isInitialized()`, then verify delivery. See [KafkaHandlerTest](src/test/java/org/swisspush/gateleen/kafka/KafkaHandlerTest.java), [parser tests](src/test/java/org/swisspush/gateleen/kafka/KafkaConfigurationParserTest.java) and [PlantUML sequences](doc/plantUML_diagrams.md).

## Diagnose a publish

| HTTP status | Check |
| --- | --- |
| 400 | Empty topic, invalid record shape or failed message validation |
| 404 | No matching active producer |
| 405 | Only POST is accepted on the streaming path |
| 500 | Producer, send or unexpected handler failure. Check broker connectivity and server logs. |

For Micrometer, call `setMeterRegistry` on [KafkaMessageSender](src/main/java/org/swisspush/gateleen/kafka/KafkaMessageSender.java) for `gateleen_kafka_send_success_messages_total` and `gateleen_kafka_send_fail_messages_total`. Set a registry on the validator for `gateleen_kafka_validation_fail_messages_total`. Each counter is tagged with `topic`. Send counters count individual records; the validation counter counts rejected requests. To accept plain JSON from a client, use the [transformWithMetadata example](../gateleen-delegate/README_delegate.md) to build the envelope from a path capture and request body.
