# gateleen-testhelper

[AbstractLuaScriptTest](src/main/java/org/swisspush/gateleen/testhelper/AbstractLuaScriptTest.java) is a JUnit 4 base class for testing Lua against Redis with Jedis. Consumers include the [core lock tests](../gateleen-core/src/test/java/org/swisspush/gateleen/core/lock/lua/ReleaseLockLuaScriptTests.java), [hook timers](../gateleen-hook/src/test/java/org/swisspush/gateleen/hook/reducedpropagation/lua/StartQueueTimerLuaScriptTests.java) and [queue circuit breaker](../gateleen-queue/src/test/java/org/swisspush/gateleen/queue/queuing/circuitbreaker/lua/QueueCircuitBreakerUpdateStatsLuaScriptTests.java).

> **Use disposable Redis on localhost port 6379.** The class checks connectivity with `flushAll()` and repeats it before and after each test. This deletes every database on the instance.

## Add a script test

Add `org.swisspush.gateleen:gateleen-testhelper` as a test dependency at the same version as the consuming module. Put the script on the module's resource classpath. For example, if `src/test/resources/echo.lua` contains `return ARGV[1]`, this test checks that Jedis receives the argument back.

```java
import java.util.Collections;
import org.junit.Test;
import org.swisspush.gateleen.testhelper.AbstractLuaScriptTest;
import static org.junit.Assert.assertEquals;

public class EchoScriptTest extends AbstractLuaScriptTest {
    @Test
    public void returnsArgument() {
        Object result = jedis.eval(readScript("echo.lua"),
            Collections.emptyList(), Collections.singletonList("hello"));
        assertEquals("hello", result);
    }
}
```

Use `readScript(name, true)` to omit lines containing `redis.LOG_NOTICE,`. The fixture opens a new `jedis` connection before each test and closes it afterwards. A connection failure during the class check triggers a JUnit assumption, so check the skipped count.

## Run an existing example

After the [initial build](../README.md#run-the-playground), stop the playground and keep your disposable Redis running. From the repository root run `mvn -pl gateleen-core test -Dtest=ReleaseLockLuaScriptTests`. Inspect the tests for expired locks and wrong ownership tokens alongside [lock_release.lua](../gateleen-core/src/main/resources/lock_release.lua).
