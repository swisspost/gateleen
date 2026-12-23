# gateleen-scheduler

Run recurring HTTP work through [Gateleen queues](../gateleen-queue/README_queue.md). [Scheduler](src/main/java/org/swisspush/gateleen/scheduler/Scheduler.java) uses Redis to coordinate execution and publishes to `scheduler-<name>`. A scheduled time is the time to enqueue work. Delivery can happen later.

## Schedule a local write

Start the [playground](../gateleen-playground/README_playground.md). Its [bundled schedule](../gateleen-playground/src/main/resources/playground/server/admin/v1/schedulers) periodically requests storage cleanup. On a disposable instance, save the current document before temporarily replacing it.

```sh
base=http://localhost:7012/playground
jobs="$base/server/admin/v1/schedulers"
curl -fsS "$jobs" -o jobs-before.json
```

Save this as `jobs.json`. At second zero of each minute, it writes a marker.

```json
{
  "schedulers": {
    "learn-marker": {
      "cronExpression": "0 * * * * ?",
      "requests": [
        {
          "uri": "/playground/learn/marker",
          "method": "PUT",
          "headers": [["Content-Type", "application/json"]],
          "payload": {"ran": true}
        }
      ]
    }
  }
}
```

```sh
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @jobs.json "$jobs"
# Wait for the next minute boundary and queue delivery.
curl -i "$base/learn/marker"
curl -i -X PUT -H 'Content-Type: application/json' --data-binary @jobs-before.json "$jobs"
```

Expect `{"ran":true}`. Restoring the saved document removes the example schedule. If the marker is missing, inspect the queue, the cron expression and [SchedulerTest](../gateleen-test/src/test/java/org/swisspush/gateleen/scheduler/SchedulerTest.java).

## Configuration details

- The [schema](src/main/resources/gateleen_scheduler_schema_schedulers) requires a `schedulers` object. Each named job needs a Quartz cron expression with seconds and a `requests` array. Each request has a URI and GET, PUT, POST or DELETE method.
- `randomOffset` chooses a delay between zero and the configured number of seconds when the scheduler is created. Use it to spread jobs over time.
- `executeOnStartup` defaults to false. [SchedulerFactory](src/main/java/org/swisspush/gateleen/scheduler/SchedulerFactory.java) also uses this value as the default for reloads. The schema currently spells `executeOnReload` with a trailing space while the parser expects none. Avoid relying on a separate reload override until those agree.
- Next execution times are derived from the last run and persisted, so a job spanning a daylight saving change can skip executions. Put `dst.observe` = `true` in the properties map passed to [SchedulerResourceManager](src/main/java/org/swisspush/gateleen/scheduler/SchedulerResourceManager.java) (off by default; the playground enables it). It then checks every minute and reschedules all jobs when the DST state changes, realigning the persisted times.
- To record schedule edits enable `schedulerResourceManager.enableResourceLogging(true)`, register a `RequestLoggingConsumer` and add a PUT filter for the configuration URI to [logging](../gateleen-logging/README_logging.md).
