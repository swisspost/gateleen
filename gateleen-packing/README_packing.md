# gateleen-packing

Send multiple HTTP operations in one envelope. [PackingHandler](src/main/java/org/swisspush/gateleen/packing/PackingHandler.java) validates the envelope and queues its contents for asynchronous delivery. A successful outer response does not confirm each write or return the results of packed GETs.

## Queue two writes

Start the [playground](../README.md#run-the-playground). Save this document as `batch.json`.

```json
{
  "requests": [
    {
      "uri": "/playground/learn/batch/1",
      "method": "PUT",
      "payload": {"title": "Dune"},
      "headers": [["Content-Type", "application/json"], ["x-queue", "learn-books"]]
    },
    {
      "uri": "/playground/learn/batch/2",
      "method": "PUT",
      "payload": {"title": "Emma"},
      "copy_original_headers": true
    }
  ]
}
```

```sh
base=http://localhost:7012/playground
curl -i -X PUT -H 'Content-Type: application/json' -H 'X-Packed: true' \
  --data-binary @batch.json "$base/learn/import"
curl -i "$base/learn/batch/?expand=1"
```

Expect 200 on acceptance. Repeat the GET after processing to see both documents. Place `x-queue` on individual operations. On the outer request it selects the [queue handler](../gateleen-queue/README_queue.md) before packing. Without a per-item queue name, items share one queue named by the handler's `queuePrefix` constructor argument plus a timestamp. The playground prefix is `packed-`.

## Envelope rules

Use PUT or POST. The **presence** of `X-Packed` triggers packing, even when its value is `false`. Omit the header to disable it. Unsupported methods, malformed data or schema failures return 400. See the [schema](src/main/resources/gateleen_packing_schema) and [PackingTest](../gateleen-test/src/test/java/org/swisspush/gateleen/packing/PackingTest.java).

- Each `requests` entry requires `uri` and `method`. Allowed methods are GET, PUT, POST and DELETE.
- Use `payload` for the body and `headers` for pairs of strings. Per-item values override copied headers.
- `copy_original_headers` defaults to false. When enabled, [the parser](src/main/java/org/swisspush/gateleen/packing/PackingRequestParser.java) removes the packing marker, unique ID and original content length. The configured group header always comes from the outer request.

## Expiry and metrics

The playground uses the constructor that enqueues expired requests. With `enqueueExpiredRequest=false`, items carrying `X-Client-Timestamp` can be dropped using `X-Queue-Expire-After` or the `X-Expire-After` fallback. If all items are dropped, the default is 202 and the `expiredRequestStatusCode` constructor argument can change it. If any are submitted, the response remains 200.

Call `setMeterRegistry` on the **PackingHandler** instance to collect `gateleen_packing_requests_success_total`, `gateleen_packing_requests_fail_total` and `gateleen_packing_requests_drop_total`. They count individual items that were enqueued, failed to enqueue or were dropped as expired.
