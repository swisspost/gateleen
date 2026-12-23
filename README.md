# Gateleen

[![Java CI with Maven](https://github.com/swisspost/gateleen/actions/workflows/maven.yml/badge.svg?branch=master)](https://github.com/swisspost/gateleen/actions/workflows/maven.yml)
[![codecov](https://codecov.io/gh/swisspost/gateleen/branch/master/graph/badge.svg?token=tBKO08u1C8)](https://codecov.io/gh/swisspost/gateleen)
[![GitHub issues](https://img.shields.io/github/issues-raw/swisspost/gateleen.svg)](https://github.com/swisspost/gateleen/issues)
[![GitHub contributors](https://img.shields.io/github/contributors/swisspost/gateleen.svg)](https://github.com/swisspost/gateleen/graphs/contributors)
[![GitHub release](https://img.shields.io/github/release/swisspost/gateleen.svg)](https://github.com/swisspost/gateleen/releases/latest)
[![Maven Central](https://img.shields.io/maven-central/v/org.swisspush.gateleen/gateleen-core.svg)](https://central.sonatype.com/artifact/org.swisspush.gateleen/gateleen-core)

Gateleen is a Java toolkit for building JSON and REST gateways on Vert.x. A gateway can store resources in Redis, route requests to services, queue writes for later delivery and notify clients when data changes.

Start with the [playground](gateleen-playground/README_playground.md) to try the HTTP API. For an application of your own, see [how the handlers fit together](gateleen-runconfig/README_runconfig.md) and the [example server](gateleen-playground/src/main/java/org/swisspush/gateleen/playground/Server.java).

## Run the playground

Use JDK 11 and Maven as in [CI](.github/workflows/maven.yml). Check `java -version` and `mvn -version` to confirm Maven uses the intended JDK. The full build also uses Chrome for headless browser tests. The hook modules download their own Node and npm tools. Allow network access for the first build.

> **Use a disposable Redis server on localhost port 6379.** Several module tests and the integration test fixture call `FLUSHALL`. They can erase every database on that server, including data outside Gateleen. Stop any playground using it before running tests.

Run commands from the repository root. Shell examples use Bash and curl. PowerShell users can run the Maven and Java commands directly and use the PowerShell example below for HTTP.

1. Start an isolated Redis instance. Install it from your package manager, for example `apt-get install redis-server` or `brew install redis`, or see [Redis downloads](https://redis.io/downloads/). On Windows, run Redis in WSL or a container. Then run `redis-server` in a separate terminal on a disposable development machine. Check that `redis-cli ping` returns `PONG`.
2. Build the modules and install them in your local Maven repository. The `publicRepos` profile selects public download locations for the browser clients. Without it, the hook modules expect `nodeDownloadRoot` and `npmDownloadRoot` mirror URLs from your Maven settings.

   ```sh
   mvn install -PpublicRepos
   ```

3. Start the server and leave it running.

   ```sh
   java -jar gateleen-playground/target/playground.jar
   ```

4. In another terminal, check that the HTTP server responds. An empty store can return `404`. Then upload the example configuration, client libraries and pages. This replaces resources at the target, which defaults to localhost port 7012.

   ```sh
   curl -i http://localhost:7012/playground/
   mvn deploy -PuploadStaticFiles
   ```

5. Open the [playground home page](http://localhost:7012/playground/). Repeat the upload if you reset Redis or change the example files. Keep this demo on a private development machine. It exposes administration endpoints.

## Create and read your first collection

Store two books. Each PUT writes one JSON document. The path ending in a slash names their collection.

```sh
books=http://localhost:7012/playground/learn/books
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Dune"}' "$books/1"
curl -i -X PUT -H 'Content-Type: application/json' -d '{"title":"Emma"}' "$books/2"
curl -sS "$books/1"
curl -sS "$books/"
curl -sS "$books/?expand=1"
```

The first GET returns `{"title":"Dune"}`. The second lists the child names. The last fetches both documents in a single request using [expansion](gateleen-expansion/README_expansion.md). With only these two books, expect this structure, in either key order.

```json
{
  "books": {
    "1": { "title": "Dune" },
    "2": { "title": "Emma" }
  }
}
```

The same exercise in PowerShell uses the built-in REST client.

```powershell
$books = 'http://localhost:7012/playground/learn/books'
Invoke-RestMethod -Method Put -Uri "$books/1" -ContentType 'application/json' -Body '{"title":"Dune"}'
Invoke-RestMethod -Method Put -Uri "$books/2" -ContentType 'application/json' -Body '{"title":"Emma"}'
Invoke-RestMethod "$books/1"
Invoke-RestMethod "$books/"
Invoke-RestMethod "$books/?expand=1" | ConvertTo-Json -Depth 5
```

Try [copying a book](gateleen-core/README_core.md) or [requesting only changes](gateleen-delta/README_delta.md). When finished, remove your two documents with `curl -i -X DELETE "$books/1"` and `curl -i -X DELETE "$books/2"`, or use `Invoke-RestMethod -Method Delete -Uri "$books/1"` and repeat for book 2. Stop the server with Ctrl+C.

## What to try next

| If you want to… | Exercise | How to tell it worked |
| --- | --- | --- |
| Refresh an offline catalog | [Sync two editions](gateleen-delta/README_delta.md#follow-two-writes) | An unchanged collection gives no new names. A write advances the cursor. |
| Keep a second copy | [Register a listener](gateleen-hook/README_hook.md#copy-a-write-with-a-listener) | One PUT creates the source and an asynchronously delivered copy. |
| Reject an incomplete book | [Require a title](gateleen-validation/README_validation.md#require-a-book-title) | The empty object returns 400 and the titled book is stored. |
| Send work to a backend later | [Queue an update](gateleen-queue/README_queue.md#queue-a-book-update) | The PUT returns 202 and a later GET confirms delivery. |

Run the examples against an isolated playground. When a guide edits configuration, keep the saved document until you have restored it. If the server responds but a path is missing, check the [uploaded routes and troubleshooting steps](gateleen-playground/README_playground.md#troubleshooting).

## Find the right module

Each guide explains its prerequisites. The playground enables a selection of features. Some examples require an application to install a handler or supply a backend.

| Goal | Guides |
| --- | --- |
| Run a server or follow a request | [Playground](gateleen-playground/README_playground.md), [handler setup and order](gateleen-runconfig/README_runconfig.md), [core storage, copy and CORS](gateleen-core/README_core.md) |
| Choose a destination or change the request | [Routing and retries](gateleen-routing/README_routing.md), [delegates and transformations](gateleen-delegate/README_delegate.md), [merge responses](gateleen-merge/README_merge.md) |
| Fetch less data or make fewer calls | [Cache](gateleen-cache/README_cache.md), [delta](gateleen-delta/README_delta.md), [expansion and ZIP](gateleen-expansion/README_expansion.md), [packing writes](gateleen-packing/README_packing.md) |
| Deliver work asynchronously | [Queues and circuit breakers](gateleen-queue/README_queue.md), [schedules](gateleen-scheduler/README_scheduler.md), [Kafka](gateleen-kafka/README_kafka.md) |
| React to changes | [Hooks](gateleen-hook/README_hook.md), [TypeScript client](gateleen-hook-ts/README.md), [AngularJS client](gateleen-hook-js/README_hook-js.md) |
| Control access and input | [Security and media types](gateleen-security/README_security.md), [user and role profiles](gateleen-user/README_user.md), [JSON validation](gateleen-validation/README_validation.md), [quality of service](gateleen-qos/README_qos.md) |
| Observe and reproduce requests | [Logging](gateleen-logging/README_logging.md), [monitoring](gateleen-monitoring/README_monitoring.md), [player](gateleen-player/README_player.md) |
| Test a change | [Integration tests](gateleen-test/README_test.md), [Redis Lua test helper](gateleen-testhelper/README_testhelper.md), [performance tests](gateleen-performancetest/README_performancetest.md) |

## Follow a request

Header names are case insensitive. Some headers control processing while others are set by the gateway. See [RunConfig](gateleen-runconfig/src/main/java/org/swisspush/gateleen/runconfig/RunConfig.java) for the order in which handlers see them.

| Header | What to look for |
| --- | --- |
| `X-RP-Unique_ID` | Correlate logs for a request. RunConfig generates a value when absent. |
| `X-RP-Usr`, `X-RP-Grp`, `X-RP-Lang`, `X-On-Behalf-Of` | Identity, groups, language and delegated user context. See [profiles](gateleen-user/README_user.md) and [authorization](gateleen-security/README_security.md) before trusting inbound headers. |
| `X-Request-ID` | [RequestLoggerFactory](gateleen-core/src/main/java/org/swisspush/gateleen/core/http/RequestLoggerFactory.java) can include a caller-supplied ID alongside the proxy ID. |
| `X-Roles`, `X-RP-DeviceId`, `X-User-<field>` | Fallback roles, device context and selected profile values forwarded to a backend |
| `X-Expire-After` | Lifetime of a stored resource in seconds. |
| `X-Queue`, `X-Queue-Expire-After` | Select a queue and limit how long work stays eligible for delivery. |
| `X-Queue-Retry-<status>`, `X-Duplicate-Check`, `X-Static-Queue-Count` | Control [delivery retries, duplicate checks and splitting](gateleen-queue/README_queue.md). |
| `X-Route-Retry-<status>`, `X-Timeout` | Override [external forwarding](gateleen-routing/README_routing.md) within server limits. |
| `X-Delta` | Use `auto` to track PUTs. Read the numeric cursor from a delta GET response. |
| `X-Sync` | Ask the [event bus handler](gateleen-core/README_core.md) to wait for a reply. |
| `X-Packed` | Signals a [packed request](gateleen-packing/README_packing.md). |
| `X-Client-Timestamp`, `X-Submit-Timestamp` | Client timing. Queue intake can use the client timestamp to detect expired work. |
| `X-Server-Arrival-Timestamp`, `X-Server-Timestamp` | Server timing recorded for queued, delta and ordinary routed requests. |
| `X-AppId` | The playground groups [request counts per rule](gateleen-monitoring/README_monitoring.md) by this header. |

Internal requests can carry `X-Self-Request`, `X-Hooked`, `X-Originally-Queued`, `X-Delta-Backend`, `X-Valid`, `X-Hops` or `X-Skip-Request-Log`. These markers affect handling. Review which headers your gateway should accept from untrusted clients.

## Build and maintenance

- The [parent POM](pom.xml) lists module profiles and pins the Vert.x, Redisques and REST storage versions. To test one module and its dependencies on isolated Redis, use `mvn -pl gateleen-core -am test`.
- The default build skips the `gateleen-test` integration suites. [Run the non-UI suite with the playground stopped and the UI suite with it running](gateleen-test/README_test.md). The separate Gatling project is outside the default reactor.
- For connection pressure, check client pool sizes, concurrent connections and the process open-file limit. Each open HTTP connection holds a file handle, so larger HTTP client pools need more. Allow at least 16384 open files per process. On Linux, inspect `/proc/<pid>/limits` for the running JVM.
- Release pull requests to `master` come from `develop`. Preserve the merge commit. A squash merge makes the release build fail. See [branch checks](.github/workflows/branch-protection.yml), the [release workflow](.github/workflows/maven.yml) and [release script](maybe-release.sh).

[Apache License 2.0](LICENSE.txt)
