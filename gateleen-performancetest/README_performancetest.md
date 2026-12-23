# gateleen-performancetest

This directory contains legacy Scala and Gatling scenarios for storage, expansion, queues and hooks. For a runnable functional check today, use the [integration suite](../gateleen-test/README_test.md).

## Build status

The [parent build](../pom.xml) excludes this module from its default and release profiles. The [module POM](pom.xml) still references parent `1.1.9-SNAPSHOT` and uses Scala 2.11.6 and Gatling 2.1.6. The Gradle wrapper files have no accompanying build script defining Gatling or upload tasks.

To work on these scenarios, first resolve the legacy parent and compatible toolchain or update the module build. From the repository root, `mvn -f gateleen-performancetest/pom.xml test-compile` checks compilation without launching the simulation. A non-resolvable parent error means Maven has not reached Scala compilation yet.

## Prepare a dedicated target

Use a disposable server and Redis instance. These scenarios write and delete resources and expect an empty queue list. Prepare the [playground](../gateleen-playground/README_playground.md) and check the routes before running load. [Tasks.scala](src/test/scala/gatling/simulations/Tasks.scala) requests `expand=1` on both expansion paths. Configure `storageExpand: true` on the storage path before the catch-all rule to measure the two different implementations.

The module ships matching [server resources](src/server/resources/playground/server/admin/v1). Its [routing rules](src/server/resources/playground/server/admin/v1/routing/rules) already set `storageExpand: true` on the storage path. No upload task exists, so PUT each file to the same path under `/playground/server/admin/v1/` on the target. This replaces the playground's own rules. Save them first.

Once the build is compatible, the POM binds Gatling to the **test** phase. Its intended invocation is `mvn -f gateleen-performancetest/pom.xml test -DtargetHost=localhost -DtargetPort=7012`. Select `gatling.simulations.GateleenPerformanceTestSimulation`. The POM supplies `numberOfUsers` and `rampUpTime` to [Constants](src/test/scala/gatling/simulations/Constants.scala), but this simulation sets its injection rates directly in Scala. When launching a simulation without the POM, set all four system properties. Constants fails on any missing value.

## Read the load plan

[GateleenPerformanceTestSimulation](src/test/scala/gatling/simulations/GateleenPerformanceTestSimulation.scala) schedules the following start times relative to the beginning of the run. Rates are virtual users per second. A user can issue multiple requests.

| Start | Scenario | Work |
| --- | --- | --- |
| 0 min | `storageOperations` | 26 users/s for 60 s. Write, read, delete and verify 404. |
| 1 min | `prepareExpandResources` | One user writes 120 resources to each expansion collection. |
| 2 min | `regularExpand` | 35 users/s for 15 min. The gateway fetches each child separately. |
| 17 min | `storageExpand` | 26 users/s for 20 min. Storage resolves the children. |
| 37 min | `enqueueRequests` | 7 users/s for 2 min with 50 writes each, or 42,000 queued writes. Each write uses a new random queue. |
| 43 min | `checkQueuesEmpty` | One user checks that queues have drained. |

The expansion rates are 75% of a reference load of 42,000 requests in 15 minutes (about 47/s) and in 20 minutes (35/s). The scenarios were tuned on a 2-core Intel Xeon E5-4650L host at 2.6 GHz. Scale expectations to your hardware.

The POM directs results to `gateleen-performancetest/target/gatling-results`. The simulation asserts 100% successful requests and four response-time percentile limits of 500, 1000, 3000 and 6000 ms. These are assertions in the scenario. To interpret a failure, check the individual HTTP checks and the [scenario definitions](src/test/scala/gatling/simulations/Scenarios.scala) first.
