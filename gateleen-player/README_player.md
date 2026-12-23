# gateleen-player

Use [Player](src/main/java/org/swisspush/gateleen/player/player/Player.java) in test code to replay HTTP exchanges recorded by [logging](../gateleen-logging/README_logging.md). It is a test tool. Do not include it in a gateway deployment. The default client can perform real writes. Use synthetic data and a disposable target, or substitute a test client.

## Try a replay without a backend

From the repository root, run `mvn -pl gateleen-player test -Dtest=PlayerTest` after installing the project dependencies. [PlayerTest.testSimple](src/test/java/org/swisspush/gateleen/player/PlayerTest.java) filters [simple.log](src/test/resources/logs/simple.log) and prints matching requests through a stub client. The separate comparison test is ignored because it requires a server.

Here is a minimal variant for a test with that fixture on its classpath.

```java
Client stub = new Client() {
    @Override
    public ResponseEntity<JSONObject> exchange(RequestEntity<JSONObject> request) {
        System.out.println(request.getMethod() + " " + request.getUrl());
        return new ResponseEntity<>(HttpStatus.OK);
    }
};
new Player()
    .setInputLog("http://localhost:7012", "classpath:logs/simple.log")
    .setClient(stub)
    .play();
```

Use the imports from [PlayerTest](src/test/java/org/swisspush/gateleen/player/PlayerTest.java). [ResourceRequestLog](src/main/java/org/swisspush/gateleen/player/log/ResourceRequestLog.java) accepts Spring resource locations such as `classpath:` and `file:`. The log contains JSON exchanges, one per line. The first argument supplies the target URL prefix. Check the paths in the recording before switching to a live client.

## Compare a replay

1. Filter input using the third `setInputLog` argument or transform an iterable of [Exchange](src/main/java/org/swisspush/gateleen/player/exchange/Exchange.java) objects. [ReplaceStringTransformer](src/main/java/org/swisspush/gateleen/player/exchange/ReplaceStringTransformer.java) can replace environment-specific values.
2. Use `setTimingFunction` for playback timing and [ExchangeHandler](src/main/java/org/swisspush/gateleen/player/player/ExchangeHandler.java) for before and after checks. Returning false from `after` stops playback.
3. For server-side observations, supply `setOutputCollector` with a collector or a URL prefix, socket path and event bus address matching the logging destination. `setGracePeriod` allows late log entries to arrive, in milliseconds.
4. Inspect `getOutputLog()` and normalize volatile headers with [IgnoreHeadersTransformer](src/main/java/org/swisspush/gateleen/player/exchange/IgnoreHeadersTransformer.java) before comparing. See [CompareTest](src/test/java/org/swisspush/gateleen/player/CompareTest.java) for examples.
