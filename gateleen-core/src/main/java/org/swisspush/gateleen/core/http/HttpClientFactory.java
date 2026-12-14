package org.swisspush.gateleen.core.http;


import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientOptions;
import io.vertx.core.http.PoolOptions;
import org.slf4j.LoggerFactory;

import java.util.function.Function;


/**
 * Abstraction to create http clients.
 */
@FunctionalInterface
public interface HttpClientFactory extends Function<HttpClientOptions, HttpClient> {

    /**
     * @param opts
     *      Options to configure the http client.
     * @return
     *      The requested {@link HttpClient}.
     */
    HttpClient createHttpClient(HttpClientOptions opts);

    /**
     * Creates a http client with the given connection pool options. Factories which support pool
     * options must override this method: the default implementation ignores them (and warns),
     * which leaves the client with the Vert.x default pool size.
     *
     * @param opts
     *      Options to configure the http client.
     * @param poolOptions
     *      Options to configure the connection pool of the http client.
     * @return
     *      The requested {@link HttpClient}.
     */
    default HttpClient createHttpClient(HttpClientOptions opts, PoolOptions poolOptions) {
        LoggerFactory.getLogger(HttpClientFactory.class).warn(
                "{} does not override createHttpClient(HttpClientOptions, PoolOptions): the pool options are ignored",
                getClass().getName());
        return createHttpClient(opts);
    }


    default HttpClient apply(HttpClientOptions opts) {
        return createHttpClient(opts);
    }

    static HttpClientFactory of(Vertx vertx) {
        return new HttpClientFactory() {
            @Override
            public HttpClient createHttpClient(HttpClientOptions opts) {
                return vertx.createHttpClient(opts);
            }

            @Override
            public HttpClient createHttpClient(HttpClientOptions opts, PoolOptions poolOptions) {
                return vertx.createHttpClient(opts, poolOptions);
            }
        };
    }

}
