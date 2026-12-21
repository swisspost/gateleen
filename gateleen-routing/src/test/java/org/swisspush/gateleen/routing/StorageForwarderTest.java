package org.swisspush.gateleen.routing;

import io.vertx.core.Handler;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.eventbus.DeliveryOptions;
import io.vertx.core.eventbus.EventBus;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.unit.Async;
import io.vertx.ext.unit.TestContext;
import io.vertx.ext.unit.junit.VertxUnitRunner;
import io.vertx.ext.web.Router;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.swisspush.gateleen.core.exception.GateleenExceptionFactory;
import org.swisspush.gateleen.core.util.Address;
import org.swisspush.gateleen.logging.LogAppenderRepository;
import org.swisspush.gateleen.logging.LoggingResource;
import org.swisspush.gateleen.logging.LoggingResourceManager;

import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@RunWith(VertxUnitRunner.class)
public class StorageForwarderTest {

    private static final String STORAGE = "test";

    private Vertx vertx;
    private HttpClient client;

    @Before
    public void setUp() {
        vertx = Vertx.vertx();
        client = vertx.createHttpClient();
    }

    @After
    public void tearDown(TestContext context) {
        vertx.close(context.asyncAssertSuccess());
    }

    @Test
    public void testStorageReplyAfterStorageTimeoutResultsIn500(TestContext context) {
        registerStorage(500);
        int expectedStatus = 500;
        sendRequest(context, 200, expectedStatus);
    }

    @Test
    public void testStorageReplyWithinStorageTimeoutResultsInStorageStatus(TestContext context) {
        registerStorage(200);
        sendRequest(context, 2000, 200);
    }

    @Test
    public void testConfiguredStorageTimeoutIsUsedAsSendTimeout(TestContext context) {
        Rule rule = storageRule();
        rule.setStorageTimeout(25000);
        context.assertEquals(25000L, captureSendTimeout(context, rule));
    }

    @Test
    public void testDefaultStorageTimeoutIs10Seconds(TestContext context) {
        context.assertEquals(10000L, captureSendTimeout(context, storageRule()));
    }

    private Rule storageRule() {
        Rule rule = new Rule();
        rule.setUrlPattern("/storage/.*");
        rule.setPath("/storage/");
        rule.setStorage(STORAGE);
        return rule;
    }

    private StorageForwarder newForwarder(EventBus eventBus, Rule rule) {
        LoggingResourceManager loggingResourceManager = mock(LoggingResourceManager.class);
        when(loggingResourceManager.getLoggingResource()).thenReturn(new LoggingResource());
        return new StorageForwarder(eventBus, rule, loggingResourceManager,
                mock(LogAppenderRepository.class), null, GateleenExceptionFactory.newGateleenThriftyExceptionFactory());
    }

    // Sends a request through a forwarder using a mocked event bus and returns the send timeout of the delivery options
    private long captureSendTimeout(TestContext context, Rule rule) {
        Async async = context.async();
        EventBus eventBus = mock(EventBus.class);
        AtomicReference<DeliveryOptions> captured = new AtomicReference<>();
        when(eventBus.request(anyString(), any(), any(DeliveryOptions.class), any(Handler.class))).thenAnswer(invocation -> {
            captured.set(invocation.getArgument(2));
            async.complete();
            return eventBus;
        });

        Router router = Router.router(vertx);
        router.route().handler(newForwarder(eventBus, rule)::handle);
        vertx.createHttpServer().requestHandler(router).listen(0)
                .compose(s -> client.request(HttpMethod.PUT, s.actualPort(), "localhost", "/storage/test")
                        .compose(request -> request.send(Buffer.buffer("payload"))));
        async.awaitSuccess(5000);
        return captured.get().getSendTimeout();
    }

    private void sendRequest(TestContext context, int storageTimeoutMs, int expectedStatus) {
        Async async = context.async();
        Rule rule = storageRule();
        rule.setStorageTimeout(storageTimeoutMs);

        StorageForwarder forwarder = newForwarder(vertx.eventBus(), rule);

        Router router = Router.router(vertx);
        router.route().handler(forwarder::handle);

        HttpServer server = vertx.createHttpServer().requestHandler(router);
        server.listen(0).compose(s -> client.request(HttpMethod.PUT, s.actualPort(), "localhost", "/storage/test")
                        .compose(request -> request.send(Buffer.buffer("payload")))
                        .map(response -> response.statusCode()))
                .onComplete(result -> {
                    if (result.failed()) {
                        context.fail(result.cause());
                    } else {
                        context.assertEquals(expectedStatus, result.result());
                    }
                    async.complete();
                });
        async.awaitSuccess(5000);
    }

    // Storage consumer replying with 200 after the given delay
    private void registerStorage(long replyDelayMs) {
        vertx.eventBus().<Buffer>consumer(Address.storageAddress() + "-" + STORAGE, message -> {
            Buffer header = Buffer.buffer(new JsonObject().put("statusCode", 200).put("statusMessage", "OK").encode());
            Buffer reply = Buffer.buffer();
            reply.setInt(0, header.length()).appendBuffer(header);
            vertx.setTimer(replyDelayMs, id -> message.reply(reply));
        });
    }
}
