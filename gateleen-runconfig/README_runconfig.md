# gateleen-runconfig

[RunConfig](src/main/java/org/swisspush/gateleen/runconfig/RunConfig.java) assembles a Vert.x request handler from the components your application supplies. Use it to trace a request or choose which features to expose.

## Wire a handler

See [Server.java](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) for a complete application. It deploys dependencies, creates storage and routing clients, initializes resource managers and installs a Vert.x Web route. This smaller excerpt assumes initialized dependencies.

```java
RunConfig config = RunConfig.with()
    .corsHandler(new CORSHandler())
    .authorizer(authorizer)
    .expansionHandler(expansionHandler)
    .deltaHandler(deltaHandler)
    .build(vertx, redisProvider, Server.class, router, monitoringHandler);

io.vertx.ext.web.Router web = io.vertx.ext.web.Router.router(vertx);
web.route().handler(config.buildRoutingContextHandler());
vertx.createHttpServer().requestHandler(web).listen(7012);
```

Here `router` is the Gateleen router. `web` is the Vert.x Web router. Monitoring runs on every request. Supply a monitoring handler even when omitting optional features. Install the event bus bridge, if used, before the catch-all route.

## Trace a request

A handler that claims a request can end processing early. The order comes from `buildRoutingContextHandler()`, independent of builder call order.

1. Add `x-rp-unique_id` if missing and record the incoming request. Run QoS, CORS (including OPTIONS), content-type checks and authorization.
2. Handle the special `/playground/server/cleanup` queue cleanup path and check for [queueing](../gateleen-queue/README_queue.md). Queued requests take this branch before packed requests.
3. Try packing, cache, resource copy, hooks, event bus and Kafka. Then check whether the validation handler should process the request.
4. Handle configuration updates for logging, general resources, validation, scheduling and circuit breakers. Then try property changes, ZIP extraction, delegates and custom status responses.
5. Check user and role profiles, ZIP download, expansion, delta and merge. Remaining requests go to the [router](../gateleen-routing/README_routing.md).

For example, a GET with both `expand` and `delta` enters expansion first. To debug the combined result, start with [ExpandDeltaTest](../gateleen-test/src/test/java/org/swisspush/gateleen/expansion/ExpandDeltaTest.java). If a GET never reaches a rule, check whether an earlier handler owns that URI.

## Dependencies and overrides

- `buildRedisProps(host, port[, enableTls])` creates a map with `redis.*` keys. `subMap` keeps matching keys and converts integer strings to integers. Other values remain unchanged. Supply a Boolean for `redis.enableTls` where the server casts it to Boolean.
- `deployModules` starts Redisques, REST storage and metrics in sequence and reports success through the callback. Their builders use separate defaults. Changing only the client properties does not retarget these modules.
- `buildUserProfileConfiguration()` defines [profile fields and role matching](../gateleen-user/README_user.md). When supplied, the property handler registers the router and scheduler manager for refresh.
- Compare [playground wiring](../gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java) with [integration test wiring](../gateleen-test/src/test/java/org/swisspush/gateleen/AbstractTest.java) before copying an endpoint. Both use `RunConfig`, but each application chooses its handlers, ports and paths.
