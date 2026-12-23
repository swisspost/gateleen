# gateleen-cache

Reuse a JSON GET response for a short time. [CacheHandler](src/main/java/org/swisspush/gateleen/cache/CacheHandler.java) uses the **request URI, including its query string**, as the cache key. Headers such as user identity and language are outside that key. Choose resources that can safely share a response across callers of the same URI.

## See a cached value

Start the [playground](../gateleen-playground/README_playground.md). Run these requests within 60 seconds using a fresh path.

```sh
url=http://localhost:7012/playground/learn/cache/book
curl -i -X PUT -H 'Content-Type: application/json' -d '{"edition":1}' "$url"
curl -i -H 'Cache-Control: max-age=60' "$url"
curl -i -X PUT -H 'Content-Type: application/json' -d '{"edition":2}' "$url"
curl -i -H 'Cache-Control: max-age=60' "$url"
curl -i -H 'Cache-Control: no-cache' "$url"
```

The first eligible GET populates the cache. While the entry is live, the second eligible GET can still return edition 1. The final GET bypasses the cache and should show edition 2. Bypassing does not invalidate the cached entry. Repeat the cached read after expiry to fetch the updated value.

## Request behavior

- Use a GET with a simple `Cache-Control: max-age=N` value in seconds. An absent header, `no-cache` or `max-age=0` skips the handler. A recognized but unparsable max-age can return 400.
- On a miss, [DefaultCacheDataFetcher](src/main/java/org/swisspush/gateleen/cache/fetch/DefaultCacheDataFetcher.java) makes an internal GET accepting JSON. A 200 response with an explicit non-JSON Content-Type gives 415. Send `Content-Type: application/json` from your backend. A missing type is also accepted by this fetcher.
- A hit returns the cached body as JSON. The stored TTL controls expiry. A different max-age on a later hit does not establish a new version of the resource.
- To use a custom control header, configure the handler and fetcher consistently. The fetcher removes that header on the internal request.

## Administration

The playground passes `/playground/server/cache` as the `cacheAdminUri` constructor argument of CacheHandler. Inspect the cache before considering a clear.

```sh
admin=http://localhost:7012/playground/server/cache
curl -sS "$admin/count"
curl -sS "$admin/entries"
```

| Request relative to the admin URI | Example response | Effect |
| --- | --- | --- |
| GET `/count` | `{"count":1}` | Read the number of tracked entries |
| GET `/entries` | `{"entries":["/playground/learn/cache/book"]}` | List cache identifiers |
| POST `/clear` | `{"cleared":1}` | Remove **all** cached entries in the backing cache |

[RedisCacheStorage](src/main/java/org/swisspush/gateleen/cache/storage/RedisCacheStorage.java) periodically cleans up the index used by count and list. Set the interval with its `storageCleanupIntervalMs` constructor argument. The playground uses 20,000 ms. Individual values expire independently, so the index can briefly lag. See [CacheHandlerTest](src/test/java/org/swisspush/gateleen/cache/CacheHandlerTest.java), [RedisCacheStorageTest](src/test/java/org/swisspush/gateleen/cache/storage/RedisCacheStorageTest.java) and the [PlantUML sequence](doc/plantUML_diagrams.md).
