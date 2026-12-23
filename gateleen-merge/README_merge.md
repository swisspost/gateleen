# gateleen-merge

Expose one read path over multiple collections. [MergeHandler](src/main/java/org/swisspush/gateleen/merge/MergeHandler.java) discovers the sources from a parent collection, requests the matching path in each source and combines the results.

## Try the integration example

The [test server](../gateleen-test/src/test/java/org/swisspush/gateleen/AbstractTest.java) includes this handler. The stock playground omits it. With the playground stopped, the reactor installed and **disposable Redis** running, use `mvn test -PnonUiIntegrationTests -Dtest=TestMergeHandler` at the repository root. [The fixture clears Redis](../gateleen-test/README_test.md).

In an application, register `.mergeHandler(mergeHandler)` on [RunConfig](../gateleen-runconfig/README_runconfig.md) after creating the handler. Requests reach merge after expansion and delta, before final routing. Insert a rule like this before the storage fallback, preserving your other routes.

```json
{
  "/playground/server/data/(.*)": {
    "path": "/data/$1",
    "headers": [
      {"header": "x-merge-collections", "value": "/playground/server/masterdata/parent/"}
    ]
  }
}
```

The header identifies the parent to list. Its children can be storage collections or routed paths. The rewritten path is appended under each child. Only GET requests carrying the header are merged; other methods pass through to the router unchanged. Keep the public collection name aligned with the rewritten path so expansion can find the expected JSON field.

## Follow a lookup

Suppose the parent lists `north/` and `south/`. North contains `data/books/122` and south contains `data/books/123`.

| GET under `/playground/server/` | Expected result |
| --- | --- |
| `data/books/` | Combined listing such as `{"books":["122","123"]}` |
| `data/books/122` | Book 122 from north, even though south returns 404 |
| `data/books/999` | 404 when no source has the book |

Avoid using the same name for a resource in one source and a collection in another. This ambiguity produces 500. [TestMergeHandler](../gateleen-test/src/test/java/org/swisspush/gateleen/merge/TestMergeHandler.java) covers direct, collection, expanded and dynamically routed reads.
