# gateleen-delta

Use delta reads to synchronize a collection without downloading every item again. Writers opt in on each PUT. Each reader keeps its own last update ID for that collection.

## Follow two writes

Start the [playground](../README.md#run-the-playground). Use a fresh collection so existing untracked resources do not affect the result.

```sh
url=http://localhost:7012/playground/learn/editions
curl -i -X PUT -H 'Content-Type: application/json' -H 'X-Delta: auto' \
  -H 'X-Expire-After: 3600' -d '{"edition":1}' "$url/dune"
curl -i "$url/?delta=0"
```

Read the numeric `X-Delta` response header. Suppose it was `41`. Use **your** value below. A second read before any changes should give an empty list of changes. After the next PUT, the same query should include `dune` and return a newer update ID.

```sh
cursor=41
curl -i "$url/?delta=$cursor"
curl -i -X PUT -H 'Content-Type: application/json' -H 'X-Delta: auto' \
  -H 'X-Expire-After: 3600' -d '{"edition":2}' "$url/dune"
curl -i "$url/?delta=$cursor"
curl -sS "$url/dune"
```

Save the new cursor after processing the response. Another reader can continue from its own earlier value. To include the changed documents in one response, see [expansion](../gateleen-expansion/README_expansion.md) and [ExpandDeltaTest](../gateleen-test/src/test/java/org/swisspush/gateleen/expansion/ExpandDeltaTest.java).

## Interpret the response

| GET parameter | Meaning |
| --- | --- |
| No `delta` | Ordinary collection read without Gateleen delta tracking |
| `delta=0` | Initial list plus an update ID in `X-Delta` |
| `delta=41` | Names whose stored update IDs exceed 41, plus entries without usable metadata |

`X-Delta` holds the highest stored update ID among the collection's current items. Use it as the next `delta` value.

[DeltaHandler](src/main/java/org/swisspush/gateleen/delta/DeltaHandler.java) filters the **current** collection. A removed name is no longer in that list. Reconcile against a full listing when deletions matter. An untracked item can recur even when unchanged. Include `X-Delta: auto` on subsequent writes too.

Delta metadata is stored separately in Redis. A positive `X-Expire-After` in seconds lets it expire alongside the resource. Without an expiry header, the handler does not set a TTL on the metadata key. Check [resource expiry](../gateleen-core/README_core.md) and any routing header transformations when investigating repeated entries.

## Deployment choices

- The playground constructs the handler with `rejectLimitOffsetRequests=true`. Combining a local delta read with `limit` or `offset` returns 400. [OffsetTest](../gateleen-test/src/test/java/org/swisspush/gateleen/delta/OffsetTest.java) exercises a different configuration.
- For a backend implementing delta reads, set `deltaOnBackend` on the [routing rule](../gateleen-routing/README_routing.md). The `x-delta-backend` header also bypasses local GET processing. Gateleen sets it internally to avoid processing its own request twice.
- By default [ClusterSafeMget](../gateleen-core/src/main/java/org/swisspush/gateleen/core/redis/ClusterSafeMget.java) splits metadata reads by Redis Cluster hash slot. Keep that setting for a cluster. With standalone Redis, the eight-argument constructor's last flag `useClusterSafeMget=false` selects a single MGET.
