package org.swisspush.gateleen.routing;

import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpMethod;
import io.vertx.core.http.HttpServer;
import io.vertx.core.http.RequestOptions;
import io.vertx.ext.unit.Async;
import io.vertx.ext.unit.TestContext;
import io.vertx.ext.unit.junit.VertxUnitRunner;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests for {@link DeferCloseHttpClient}.
 */
@RunWith(VertxUnitRunner.class)
public class DeferCloseHttpClientTest {

    private Vertx vertx;
    private HttpServer server;
    private HttpClient realClient;
    private final AtomicInteger closeCalls = new AtomicInteger();

    @Before
    public void setUp(TestContext context) {
        vertx = Vertx.vertx();
        Async async = context.async();
        server = vertx.createHttpServer().requestHandler(req -> req.response().end("hello"));
        server.listen(0).onComplete(context.asyncAssertSuccess(s -> async.complete()));
        async.awaitSuccess();
        HttpClient client = vertx.createHttpClient();
        realClient = (HttpClient) Proxy.newProxyInstance(
                HttpClient.class.getClassLoader(), new Class<?>[]{HttpClient.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        closeCalls.incrementAndGet();
                    }
                    try {
                        return method.invoke(client, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    @After
    public void tearDown(TestContext context) {
        vertx.close().onComplete(context.asyncAssertSuccess());
    }

    /**
     * Calling both response() and send() (as the Forwarder does) must not break the response
     * handling, and consuming the response with pipe() must end the request/response cycle.
     */
    @Test
    public void responseAndSendWithPipeCompleteCycleAndTriggerDeferredClose(TestContext context) {
        Async async = context.async();
        DeferCloseHttpClient client = new DeferCloseHttpClient(vertx, realClient);
        Buffer received = Buffer.buffer();

        client.request(new RequestOptions().setPort(server.actualPort()).setHost("localhost")
                        .setMethod(HttpMethod.GET).setURI("/"))
                .onComplete(context.asyncAssertSuccess(request -> {
                    request.response().onComplete(context.asyncAssertSuccess(response -> {
                        client.close(); // deferred, as the cycle is still in progress
                        context.assertEquals(0, closeCalls.get());
                        response.pipeTo(new BufferWriteStream(received)).onComplete(context.asyncAssertSuccess(v -> {
                            context.assertEquals("hello", received.toString());
                            vertx.setTimer(200, t -> {
                                context.assertEquals(1, closeCalls.get());
                                async.complete();
                            });
                        }));
                    }));
                    request.send();
                }));
        async.awaitSuccess(5000);
    }

    @Test
    public void requestResetBeforeResponseWasRequestedEndsCycle(TestContext context) {
        Async async = context.async();
        DeferCloseHttpClient client = new DeferCloseHttpClient(vertx, realClient);
        client.request(new RequestOptions().setPort(server.actualPort()).setHost("localhost")
                        .setMethod(HttpMethod.GET).setURI("/"))
                .onComplete(context.asyncAssertSuccess(request -> {
                    client.close(); // deferred, the request is in progress
                    context.assertEquals(0, closeCalls.get());
                    request.reset(0); // abandoned without ever asking for the response
                    vertx.setTimer(200, t -> {
                        context.assertEquals(1, closeCalls.get());
                        async.complete();
                    });
                }));
        async.awaitSuccess(5000);
    }

    @Test
    public void failedRequestEndsCycle(TestContext context) {
        Async async = context.async();
        DeferCloseHttpClient client = new DeferCloseHttpClient(vertx, realClient);
        client.request(new RequestOptions().setPort(1).setHost("localhost").setMethod(HttpMethod.GET).setURI("/"))
                .onComplete(result -> {
                    context.assertTrue(result.failed());
                    client.close();
                    context.assertEquals(1, closeCalls.get());
                    async.complete();
                });
        async.awaitSuccess(5000);
    }

    private static class BufferWriteStream implements io.vertx.core.streams.WriteStream<Buffer> {
        private final Buffer target;

        BufferWriteStream(Buffer target) {
            this.target = target;
        }

        @Override
        public io.vertx.core.streams.WriteStream<Buffer> exceptionHandler(io.vertx.core.Handler<Throwable> handler) {
            return this;
        }

        @Override
        public io.vertx.core.Future<Void> write(Buffer data) {
            target.appendBuffer(data);
            return io.vertx.core.Future.succeededFuture();
        }

        @Override
        public io.vertx.core.Future<Void> end() {
            return io.vertx.core.Future.succeededFuture();
        }

        @Override
        public io.vertx.core.streams.WriteStream<Buffer> setWriteQueueMaxSize(int maxSize) {
            return this;
        }

        @Override
        public boolean writeQueueFull() {
            return false;
        }

        @Override
        public io.vertx.core.streams.WriteStream<Buffer> drainHandler(io.vertx.core.Handler<Void> handler) {
            return this;
        }
    }
}
