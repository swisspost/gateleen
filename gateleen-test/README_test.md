# gateleen-test

This module runs HTTP integration tests and browser scenarios. Maven skips both suites in the default build. Select a profile in [pom.xml](pom.xml) to enable the corresponding Surefire execution.

> **Use isolated, disposable Redis on localhost port 6379.** [AbstractTest](src/test/java/org/swisspush/gateleen/AbstractTest.java) calls `flushAll()`, including during setup. Separate database numbers on the same server do not protect other data. Module tests can also clear Redis.

## Choose a suite

Run commands at the repository root. With the playground stopped, start isolated Redis and install the project once using `mvn install -PpublicRepos`. The test profiles build only this module and use the other artifacts from your local Maven repository.

| Profile | Server | Coverage |
| --- | --- | --- |
| `nonUiIntegrationTests` | Stop the playground. The fixture starts its own server on 3332 and uses 7014 and 7015. | Storage, routing, expansion, queues, delegates, hooks, profiles and other HTTP tests |
| `uiIntegrationTests` | Start the playground on 7012 and upload the sample data. | AngularJS and TypeScript browser scenarios plus [RuleUpdateTest](src/test/java/org/swisspush/gateleen/routing/RuleUpdateTest.java) |

### Run HTTP tests

```sh
mvn install -PnonUiIntegrationTests
```

To focus on one case, use `mvn test -PnonUiIntegrationTests -Dtest=CopyResourceTest`. Compare [CopyResourceTest](src/test/java/org/swisspush/gateleen/core/resource/CopyResourceTest.java) with the [copy walkthrough](../gateleen-core/README_core.md). The fixture builds its own routes and needs no static upload.

### Run browser tests

Start `java -jar gateleen-playground/target/playground.jar` in another terminal. Once it listens, upload the resources again, especially after the HTTP tests. Install Chrome and a matching ChromeDriver. Substitute the executable's absolute path below.

```sh
mvn deploy -PuploadStaticFiles
curl -i http://localhost:7012/playground/hooktest-ts.html
mvn install -PuiIntegrationTests -Dsel_chrome_driver=/usr/local/bin/chromedriver
```

Expect HTTP 200 for the page. Use a desktop or virtual display. To select one runner on Windows, use a quoted property.

```powershell
mvn test -PuiIntegrationTests -Dtest=HookTsTest "-Dsel_chrome_driver=C:\tools\chromedriver.exe"
```

[HookJsTest](src/test/java/org/swisspush/gateleen/hookjs/HookJsTest.java) and [HookTsTest](src/test/java/org/swisspush/gateleen/hookts/HookTsTest.java) use [hook-js.feature](src/test/resources/features/hook-js.feature) and [hook-ts.feature](src/test/resources/features/hook-ts.feature). Rebuild and upload after client changes.

## Diagnose failures

Check `gateleen-test/target/surefire-reports/` for the first failing assertion. If nothing ran, verify the profile and class selection. If the server cannot bind, check 7015, which both configurations use. If browser tests fail before connecting, check the driver path, display and both uploaded pages. See the [CI sequence](../.github/workflows/maven.yml) for a Linux example.
