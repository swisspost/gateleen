package org.swisspush.gateleen.routing;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.http.HttpClient;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import io.vertx.core.http.RequestOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Decorates an {@link HttpClient} to only effectively close the client
 * if there are no more requests in progress.
 */
public class DeferCloseHttpClient implements HttpClient {

    private static final long CLOSE_ANYWAY_AFTER_MS = 86_400_000;
    private static final Logger logger = LoggerFactory.getLogger(DeferCloseHttpClient.class);
    private final Vertx vertx;
    private final HttpClient delegate;
    private int countOfRequestsInProgress;
    private boolean doCloseWhenDone;

    public DeferCloseHttpClient(Vertx vertx, HttpClient delegate) {
        this.vertx = vertx;
        this.delegate = delegate;
    }

    @Override
    public Future<HttpClientRequest> request(RequestOptions options) {
        countOfRequestsInProgress++;
        return delegate.request(options)
                .map(this::wrapRequest)
                .onFailure(error -> onEndOfRequestResponseCycle());
    }

    private HttpClientRequest wrapRequest(HttpClientRequest request) {
        // One cycle per request. Tracking starts right away (not only when the caller asks for the
        // response), so a request reset before it was sent does not keep the client open.
        AtomicBoolean counted = new AtomicBoolean(true);
        trackResponse(request.response(), counted);
        return (HttpClientRequest) Proxy.newProxyInstance(
                HttpClientRequest.class.getClassLoader(),
                new Class<?>[]{HttpClientRequest.class},
                (proxy, method, args) -> {
                    Object result = invoke(request, method, args);
                    return result == request && HttpClientRequest.class.isAssignableFrom(method.getReturnType())
                            ? proxy
                            : result;
                });
    }

    /**
     * Ends the request/response cycle when the response was fully received (or failed), without
     * touching the response itself: the future {@link HttpClientResponse#end()} is independent of
     * the handlers or pipes the caller installs on the response.
     */
    private void trackResponse(Future<?> responseFuture, AtomicBoolean counted) {
        responseFuture.onComplete(result -> {
            if (result.succeeded() && result.result() instanceof HttpClientResponse) {
                ((HttpClientResponse) result.result()).end().onComplete(end -> finishCycle(counted));
            } else {
                finishCycle(counted);
            }
        });
    }

    private void finishCycle(AtomicBoolean counted) {
        if (counted.compareAndSet(true, false)) {
            onEndOfRequestResponseCycle();
        }
    }

    private Object invoke(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException exception) {
            throw exception.getCause();
        }
    }

    private void onEndOfRequestResponseCycle() {
        countOfRequestsInProgress--;
        logger.debug("Pending request count: {}", countOfRequestsInProgress);
        if (countOfRequestsInProgress == 0 && doCloseWhenDone) {
            doCloseWhenDone = false;
            delegate.close();
        }
    }

    @Override
    public Future<Void> close() {
        if (countOfRequestsInProgress > 0) {
            doCloseWhenDone = true;
            vertx.setTimer(CLOSE_ANYWAY_AFTER_MS, timerId -> {
                if (doCloseWhenDone) {
                    logger.warn("Request/response cycle still running after {} ms; closing client",
                            CLOSE_ANYWAY_AFTER_MS);
                    doCloseWhenDone = false;
                    delegate.close();
                }
            });
            return Future.succeededFuture();
        }
        return delegate.close();
    }

    @Override
    public Future<Void> shutdown(Duration timeout) {
        return close();
    }
}
