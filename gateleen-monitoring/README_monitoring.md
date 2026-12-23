# gateleen-monitoring

[MonitoringHandler](src/main/java/org/swisspush/gateleen/monitoring/MonitoringHandler.java) sends metrics over the Vert.x event bus to `org.swisspush.metrics-<instance ID>` (override `getMonitoringAddress()` to change it) for a consumer such as [mod-metrics](https://github.com/swisspush/mod-metrics). It can also store a record of which clients used a routing rule. Use [logging](../gateleen-logging/README_logging.md) when you need the contents of a specific request.

## Find traffic for a rule

The [playground](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) sets the grouping header to `x-appid` and the storage path to `/playground/server/monitoring/rpr`. After the [static upload](../gateleen-playground/README_playground.md), send a request through the `resource_storage` fallback rule.

```sh
base=http://localhost:7012/playground
curl -i -H 'x-appid: library' "$base/learn/books/1"
# Wait at least one sampling interval (60 seconds by default).
curl -sS "$base/server/monitoring/rpr/"
curl -sS "$base/server/monitoring/rpr/?expand=2"
```

The first monitoring read lists instance IDs. Each handler creates a random UUID at startup, so several Gateleen instances write separate records. Depth 1 lists names per instance and depth 2 includes their timestamp records. For example, look for a path like `<instance-uuid>/library.resource_storage`. The record contains a Unix timestamp in milliseconds. The count for the interval goes to the metrics system as `gateleen.rpr.library.resource_storage`.

## Configure an application

Supply `new MonitoringHandler(vertx, storage, "gateleen.", "/playground/server/monitoring/rpr")`. Every metric name starts with that prefix. Besides the per-rule metrics `routing.<metricName>` and `routing.<metricName>.duration`, the handler sends `requests.incoming`, `requests.localhost`, `requests.backends`, `requests.pending.count`, `queues.active.count`, `queues.enqueue`, `queues.dequeue`, `queues.last.size`, `hooks.listener.count` and `hooks.route.count`. Set JVM properties before construction and give each monitored rule a distinct [`metricName`](../gateleen-routing/README_routing.md). Rules without a metric name are skipped. Missing grouping values become `unknown`.

| System property | Default | Purpose |
| --- | --- | --- |
| `org.swisspush.request.rule.property` | Disabled until set | Request header used for grouping. Server.java explicitly sets `x-appid`. |
| `org.swisspush.request.rule.sampling` | 60000 ms | Interval for sending accumulated counts |
| `org.swisspush.request.rule.expiry` | 86400 s | Lifetime of each storage record |

[MonitoringTest](../gateleen-test/src/test/java/org/swisspush/gateleen/core/monitoring/MonitoringTest.java) demonstrates the separate JMX duration metric used by [QoS](../gateleen-qos/README_qos.md). The playground also starts [CustomRedisMonitor](src/main/java/org/swisspush/gateleen/monitoring/CustomRedisMonitor.java) and registers a [reset controller](src/main/java/org/swisspush/gateleen/monitoring/ResetMetricsController.java) for JMX.

## Batch metric messages

Pass `true` as the fifth constructor argument to combine buffered gauge values into one event bus message. The four-argument constructor leaves batching disabled.

```json
{
  "action": "batch",
  "metrics": [
    { "name": "gateleen.hooks.listener.count", "action": "set", "n": 2 },
    { "name": "gateleen.queues.last.size", "action": "set", "n": 14 }
  ]
}
```

Buffered values flush every five seconds. `requests.pending.count` travels separately as an `inc` or `dec` delta with `n` so instances can aggregate correctly. For `queues.last.size` only the most recent queue name in each interval is retained. Use the [queue API](../gateleen-queue/README_queue.md) to inspect a specific backlog.
