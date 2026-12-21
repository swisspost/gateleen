package org.swisspush.gateleen.routing.auth;

import io.vertx.core.Vertx;
import io.vertx.core.http.HttpServer;
import io.vertx.core.json.JsonObject;
import io.vertx.ext.auth.oauth2.OAuth2FlowType;
import io.vertx.ext.unit.Async;
import io.vertx.ext.unit.TestContext;
import io.vertx.ext.unit.junit.VertxUnitRunner;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.swisspush.gateleen.routing.RouterConfiguration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tests for the {@link DefaultOAuthProvider} class against a local token endpoint
 */
@RunWith(VertxUnitRunner.class)
public class DefaultOAuthProviderTest {

    private static final String TOKEN_PATH = "/oauth/token";
    private static final OAuthId OAUTH_ID = OAuthId.of("some-oauth-id");

    private Vertx vertx;
    private HttpServer tokenServer;
    private final AtomicInteger tokenRequests = new AtomicInteger();
    private volatile String lastTokenRequestBody;

    @Before
    public void setUp(TestContext context) {
        vertx = Vertx.vertx();
        tokenServer = vertx.createHttpServer().requestHandler(request -> {
            if (!TOKEN_PATH.equals(request.path())) {
                request.response().setStatusCode(404).end();
                return;
            }
            request.body().onSuccess(body -> {
                tokenRequests.incrementAndGet();
                lastTokenRequestBody = body.toString();
                request.response()
                        .putHeader("Content-Type", "application/json")
                        .end(new JsonObject()
                                .put("access_token", "token-" + tokenRequests.get())
                                .put("token_type", "Bearer")
                                .put("expires_in", 3600)
                                .encode());
            });
        });
        tokenServer.listen(0).onComplete(context.asyncAssertSuccess());
    }

    @After
    public void tearDown(TestContext context) {
        vertx.close().onComplete(context.asyncAssertSuccess());
    }

    @Test
    public void testRequestAccessTokenWithClientFlow(TestContext context) {
        Async async = context.async();
        DefaultOAuthProvider provider = new DefaultOAuthProvider(vertx);
        provider.updateRouterConfiguration(routerConfiguration(null));

        provider.requestAccessToken(OAUTH_ID).onComplete(context.asyncAssertSuccess(token -> {
            context.assertEquals("token-1", token);
            context.assertEquals(1, tokenRequests.get());
            context.assertTrue(lastTokenRequestBody.contains("grant_type=client_credentials"), lastTokenRequestBody);
            context.assertTrue(lastTokenRequestBody.contains("scope=scope1"), lastTokenRequestBody);

            provider.requestAccessToken(OAUTH_ID).onComplete(context.asyncAssertSuccess(cachedToken -> {
                context.assertEquals("token-1", cachedToken);
                context.assertEquals(1, tokenRequests.get(), "cached token should be reused");
                async.complete();
            }));
        }));
    }

    @Test
    public void testRequestAccessTokenWithExplicitSupportedGrantTypes(TestContext context) {
        DefaultOAuthProvider provider = new DefaultOAuthProvider(vertx);
        provider.updateRouterConfiguration(routerConfiguration(List.of("client_credentials")));

        provider.requestAccessToken(OAUTH_ID).onComplete(context.asyncAssertSuccess(token -> {
            context.assertEquals("token-1", token);
            context.assertTrue(lastTokenRequestBody.contains("grant_type=client_credentials"), lastTokenRequestBody);
        }));
    }

    private Optional<RouterConfiguration> routerConfiguration(List<String> supportedGrantTypes) {
        OAuthConfiguration configuration = new OAuthConfiguration(OAuth2FlowType.CLIENT, "my-client", "my-secret",
                "http://localhost:" + tokenServer.actualPort(), TOKEN_PATH, "/oauth/authorize",
                List.of("scope1"), supportedGrantTypes);
        return Optional.of(new RouterConfiguration(20, Map.of(OAUTH_ID, configuration)));
    }
}
