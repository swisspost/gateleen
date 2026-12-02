package org.swisspush.gateleen.routing;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.Handler;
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
        return (HttpClientRequest) Proxy.newProxyInstance(
                HttpClientRequest.class.getClassLoader(),
                new Class<?>[]{HttpClientRequest.class},
                (proxy, method, args) -> {
                    Object result = invoke(request, method, args);
                    if (result instanceof Future<?> && isResponseFuture(method.getName())) {
                        Future<?> future = (Future<?>) result;
                        return future
                                .map(response -> wrapResponse((HttpClientResponse) response))
                                .onFailure(error -> onEndOfRequestResponseCycle());
                    }
                    return result == request && HttpClientRequest.class.isAssignableFrom(method.getReturnType())
                            ? proxy
                            : result;
                });
    }

    private HttpClientResponse wrapResponse(HttpClientResponse response) {
        AtomicBoolean counted = new AtomicBoolean(true);
        HttpClientResponse wrapped = (HttpClientResponse) Proxy.newProxyInstance(
                HttpClientResponse.class.getClassLoader(),
                new Class<?>[]{HttpClientResponse.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("endHandler".equals(name)) {
                        @SuppressWarnings("unchecked")
                        Handler<Void> handler = (Handler<Void>) args[0];
                        response.endHandler(event -> {
                            finishResponse(counted, handler, event);
                        });
                        return proxy;
                    }
                    if ("exceptionHandler".equals(name)) {
                        @SuppressWarnings("unchecked")
                        Handler<Throwable> handler = (Handler<Throwable>) args[0];
                        response.exceptionHandler(error -> {
                            if (counted.compareAndSet(true, false)) {
                                onEndOfRequestResponseCycle();
                            }
                            if (handler != null) {
                                handler.handle(error);
                            }
                        });
                        return proxy;
                    }
                    if ("bodyHandler".equals(name)) {
                        @SuppressWarnings("unchecked")
                        Handler<Buffer> handler = (Handler<Buffer>) args[0];
                        response.handler(handler);
                        response.endHandler(event -> finishResponse(counted, null, event));
                        return proxy;
                    }
                    Object result = invoke(response, method, args);
                    if (result instanceof Future<?> && "body".equals(name)) {
                        Future<?> future = (Future<?>) result;
                        return future.onComplete(event -> finishResponse(counted, null, null));
                    }
                    return result == response && HttpClientResponse.class.isAssignableFrom(method.getReturnType())
                            ? proxy
                            : result;
                });
        response.endHandler(event -> finishResponse(counted, null, event));
        response.exceptionHandler(error -> finishResponse(counted, null, null));
        return wrapped;
    }

    private void finishResponse(AtomicBoolean counted, Handler<Void> handler, Void event) {
        if (counted.compareAndSet(true, false)) {
            onEndOfRequestResponseCycle();
        }
        if (handler != null) {
            handler.handle(event);
        }
    }

    private boolean isResponseFuture(String methodName) {
        return "response".equals(methodName) || "send".equals(methodName) || "connect".equals(methodName);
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
