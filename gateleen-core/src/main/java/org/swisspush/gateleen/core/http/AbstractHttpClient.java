package org.swisspush.gateleen.core.http;

import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.MultiMap;
import io.vertx.core.Promise;
import io.vertx.core.Vertx;
import io.vertx.core.http.*;
import io.vertx.core.net.SSLOptions;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

import static io.vertx.core.Future.succeededFuture;

/**
 * Base class with empty method implementations.
 *
 * @author https://github.com/lbovet [Laurent Bovet]
 */
public abstract class AbstractHttpClient implements HttpClient {

    private final Vertx vertx;

    public AbstractHttpClient(Vertx vertx) {
        this.vertx = vertx;
    }

    protected abstract HttpClientRequest doRequest(HttpMethod method, String uri);

    public Future<Void> close() {
        return Future.succeededFuture();
    }

    @Override
    public Future<HttpClientRequest> request(RequestOptions requestOptions) {
        return Future.succeededFuture(doRequest(requestOptions.getMethod(), requestOptions.getURI()));
    }

    @Override
    public Future<Void> shutdown(Duration timeout) {
        return close();
    }
}
