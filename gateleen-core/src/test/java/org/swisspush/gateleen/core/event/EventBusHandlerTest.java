package org.swisspush.gateleen.core.event;

import io.vertx.core.Vertx;
import io.vertx.core.http.HttpMethod;
import io.vertx.ext.unit.Async;
import io.vertx.ext.unit.TestContext;
import io.vertx.ext.unit.junit.VertxUnitRunner;
import io.vertx.ext.web.Router;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(VertxUnitRunner.class)
public class EventBusHandlerTest {

    private Vertx vertx;

    @Before
    public void setUp() {
        vertx = Vertx.vertx();
    }

    @After
    public void tearDown(TestContext context) {
        vertx.close().onComplete(context.asyncAssertSuccess());
    }

    @Test
    public void sockJsEndpointIsReachableBelowTheMountPath(TestContext context) {
        Async async = context.async();
        String sockPath = "/server/event/v1/sock/";
        EventBusHandler handler = new EventBusHandler(vertx, "/server/event/v1", sockPath,
                "event-", "/server/event/v1/channels/([^/]+)");
        Router router = Router.router(vertx);
        handler.install(router);

        vertx.createHttpServer().requestHandler(router).listen(0).onComplete(context.asyncAssertSuccess(server ->
                vertx.createHttpClient().request(HttpMethod.GET, server.actualPort(), "localhost", sockPath + "info")
                        .compose(req -> req.send())
                        .onComplete(context.asyncAssertSuccess(rsp -> {
                            context.assertEquals(200, rsp.statusCode());
                            async.complete();
                        }))));
    }
}
