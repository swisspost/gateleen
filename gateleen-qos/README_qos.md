# gateleen-qos

[QoSHandler](src/main/java/org/swisspush/gateleen/qos/QoSHandler.java) uses response times to decide when to warn about or reject matching requests. For example, delay nonessential exports when the main resource store slows down. A rejected request gets **503 Service Unavailable** with an empty body before routing.

## Start with warnings

On a [local playground](../gateleen-playground/README_playground.md), inspect `GET /playground/server/admin/v1/qos` first. No QoS file ships in the static upload. Save any existing configuration before replacing it. Store the following example as `qos.json`.

```json
{
  "config": {
    "percentile": 75,
    "quorum": 100,
    "period": 5,
    "minSampleCount": 10,
    "minSentinelCount": 1
  },
  "sentinels": {
    "resource_storage": {"minLowestPercentileValueMs": 1}
  },
  "rules": {
    "/playground/learn/exports/.*": {"warn": 1.5}
  }
}
```

```sh
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @qos.json \
  http://localhost:7012/playground/server/admin/v1/qos
```

The sentinel key comes from `metricName` on the [storage rule](../gateleen-playground/src/main/resources/playground/server/admin/v1/routing/rules). Rule keys are regexes that must match the whole request URI, like routing rules. Exercise the storage route enough to create samples. Look for `metrics:name=gateleen.routing.resource_storage.duration` in JMX. The handler checks registered metrics every `period` seconds, five in this example. A missing MBean before traffic arrives is expected: the log shows `MBean ... for sentinel ... is not ready yet` and only ready sentinels with enough samples are evaluated.

## Read a decision

Suppose the lowest observed 75th percentile is 20 ms and the current value is 36 ms. The ratio is 1.8. With this single eligible sentinel, the warning threshold of 1.5 is met. To reject when latency doubles, change the rule value to `{"warn":1.5,"reject":2.0}`. Decisions are reevaluated each period. A sentinel keeps its lowest observed value when you PUT a new configuration with the same sentinel name. [QoSTest](../gateleen-test/src/test/java/org/swisspush/gateleen/qos/QoSTest.java) exercises the behavior without requiring a live slowdown.

| Setting | How to choose it |
| --- | --- |
| `percentile` | Choose 50, 75, 95, 98, 99 or 999. An individual sentinel can override it, for example `"sentinelA": {"percentile": 50}`. |
| `minLowestPercentileValueMs` | Optional lower bound for a sentinel's baseline in milliseconds |
| `minSampleCount` | Samples required before one sentinel counts |
| `minSentinelCount` | Eligible sentinels required for evaluation. Keep this within the number configured. |
| `quorum` | Percentage of eligible sentinels that must reach the threshold. Use a positive value up to 100. |
| `period` | Seconds between evaluations, at least one |
| `warn` (rule) | Ratio at which matching requests are logged as a warning and still routed |
| `reject` (rule) | Ratio at which matching requests get 503 until a later evaluation falls below it |

All five `config` fields are required. A PUT that fails the [schema](src/main/resources/gateleen_qos_schema_config), or defines rules without sentinels, is rejected with 400 and not stored. Restore the previous document or delete the example QoS resource if none existed. For configuration audits enable `qosHandler.enableResourceLogging(true)`, register a `RequestLoggingConsumer` and filter PUT on the QoS URI in [logging](../gateleen-logging/README_logging.md).

To integrate the handler, construct `new QoSHandler(vertx, storage, SERVER_ROOT + "/admin/v1/qos", props, PREFIX)` and pass it to [RunConfig](../gateleen-runconfig/README_runconfig.md), as the [playground server](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) and [AbstractTest](../gateleen-test/src/test/java/org/swisspush/gateleen/AbstractTest.java) do. The prefix is part of each sentinel's MBean name `metrics:name=<prefix>routing.<sentinel>.duration`.
