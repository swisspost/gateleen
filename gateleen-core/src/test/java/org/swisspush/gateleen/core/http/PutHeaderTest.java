package org.swisspush.gateleen.core.http;

import io.vertx.core.Vertx;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.unit.TestContext;
import io.vertx.ext.unit.junit.VertxUnitRunner;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.swisspush.gateleen.core.exception.GateleenExceptionFactory;

import java.util.List;

/**
 * Verifies that the gateleen implementations of {@code putHeader} replace existing values,
 * as specified by the Vert.x API, instead of appending to them.
 */
@RunWith(VertxUnitRunner.class)
public class PutHeaderTest {

    private Vertx vertx;
    private final GateleenExceptionFactory exceptionFactory = GateleenExceptionFactory.newGateleenThriftyExceptionFactory();

    @Before
    public void setUp() {
        vertx = Vertx.vertx();
    }

    @After
    public void tearDown(TestContext ctx) {
        vertx.close(ctx.asyncAssertSuccess());
    }

    @Test
    public void localHttpClientRequestPutHeaderWithValuesReplacesExistingValue(TestContext ctx) {
        LocalHttpClientRequest request = new LocalHttpClientRequest(HttpMethod.GET, "/some/uri", vertx,
                () -> routingContext -> { }, exceptionFactory, new LocalHttpServerResponse(vertx, exceptionFactory));

        request.putHeader("x-a", "old");
        request.putHeader("x-a", List.<String>of("1", "2"));
        request.putHeader("x-b", "old");
        request.putHeader((CharSequence) "x-b", List.<CharSequence>of("1", "2"));

        ctx.assertEquals(List.of("1", "2"), request.headers().getAll("x-a"));
        ctx.assertEquals(List.of("1", "2"), request.headers().getAll("x-b"));
    }

    @Test
    public void localHttpServerResponsePutHeaderWithValuesReplacesExistingValue(TestContext ctx) {
        LocalHttpServerResponse response = new LocalHttpServerResponse(vertx, exceptionFactory);

        response.putHeader("x-a", "old");
        response.putHeader("x-a", List.<String>of("1", "2"));
        response.putHeader("x-b", "old");
        response.putHeader((CharSequence) "x-b", List.<CharSequence>of("1", "2"));

        ctx.assertEquals(List.of("1", "2"), response.headers().getAll("x-a"));
        ctx.assertEquals(List.of("1", "2"), response.headers().getAll("x-b"));
    }

    @Test
    public void dummyHttpServerResponsePutHeaderReplacesExistingValue(TestContext ctx) {
        DummyHttpServerResponse response = new DummyHttpServerResponse();

        response.putHeader("x-a", "old");
        response.putHeader("x-a", "new");
        response.putHeader((CharSequence) "x-b", (CharSequence) "old");
        response.putHeader((CharSequence) "x-b", (CharSequence) "new");

        ctx.assertEquals(List.of("new"), response.headers().getAll("x-a"));
        ctx.assertEquals(List.of("new"), response.headers().getAll("x-b"));
    }
}
