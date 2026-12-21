package org.swisspush.gateleen.core.storage;

import io.vertx.core.Handler;
import io.vertx.core.MultiMap;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.swisspush.gateleen.core.exception.GateleenExceptionFactory;
import org.swisspush.gateleen.core.util.HttpHeaderUtil;
import org.swisspush.gateleen.core.util.StatusCode;

import static org.swisspush.gateleen.core.exception.GateleenExceptionFactory.newGateleenThriftyExceptionFactory;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Gives programmatic access to the resource storage.
 *
 * @author https://github.com/lbovet [Laurent Bovet]
 */
public class HttpResourceStorage implements ResourceStorage {

    private final GateleenExceptionFactory exceptionFactory;
    private HttpClient client;
    private String host;
    private int port;

    private Logger log = LoggerFactory.getLogger(HttpResourceStorage.class);

    private static final long TIMEOUT = 30000;

    public HttpResourceStorage(Vertx vertx) {
        this(vertx, newGateleenThriftyExceptionFactory(), "localhost", 8989);
    }

    public HttpResourceStorage(
        Vertx vertx,
        GateleenExceptionFactory exceptionFactory,
        String host,
        int port
    ) {
        this.exceptionFactory = exceptionFactory;
        this.host = host;
        this.port = port;
        this.client = vertx.createHttpClient(new HttpClientOptions()
                .setDefaultHost(host)
                .setDefaultPort(port)
                .setReuseAddress(true)
                .setKeepAlive(true), new PoolOptions().setHttp1MaxSize(500));
    }

    @Override
    public void get(final String path, final Handler<Buffer> bodyHandler) {
        log.debug("Reading {}", path);
        client.request(HttpMethod.GET, path).onComplete(asyncResult -> {
            if (asyncResult.failed()) {
                log.warn("Failed request to {}", path, exceptionFactory.newException(asyncResult.cause()));
                return;
            }
            HttpClientRequest request = asyncResult.result();

            AtomicBoolean completed = new AtomicBoolean();
            // Vert.x 5 reports a request failure both to the exception handler and the send future
            final Handler<Buffer> handlerOnce = body -> {
                if (completed.compareAndSet(false, true)) {
                    bodyHandler.handle(body);
                }
            };

            request.exceptionHandler(ex -> {
                log.error("Storage request error", exceptionFactory.newException(ex));
                handlerOnce.handle(null);
            });
            request.idleTimeout(TIMEOUT);
            request.send().onComplete(event -> {
                if (event.failed()) {
                    log.error("Reading {} failed", path, exceptionFactory.newException(event.cause()));
                    handlerOnce.handle(null);
                    return;
                }
                HttpClientResponse response = event.result();
                response.exceptionHandler(ex -> {
                    log.error("Reading {} failed", path, exceptionFactory.newException(ex));
                    handlerOnce.handle(null);
                });
                if (response.statusCode() == StatusCode.OK.getStatusCode()) {
                    response.bodyHandler(handlerOnce);
                } else {
                    log.debug("Got status code other than 200. Status code = {}, status message is '{}'.",
                            response.statusCode(), response.statusMessage());
                    handlerOnce.handle(null);
                }
            });
        });
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    @Override
    public void put(final String uri, MultiMap headers, Buffer buffer, final Handler<Integer> doneHandler) {
        client.request(HttpMethod.PUT, uri).onComplete(asyncResult -> {
            if (asyncResult.failed()) {
                log.warn("Failed request to {}", uri, exceptionFactory.newException(asyncResult.cause()));
                return;
            }
            HttpClientRequest request = asyncResult.result();

            request.exceptionHandler(exception -> {
                log.error("Putting {} failed: {}", uri, exception.getMessage());
                doneHandler.handle(StatusCode.INTERNAL_SERVER_ERROR.getStatusCode());
            });

            if (headers != null) {
                // headers from the original request (containing x-expire-after time)
                HttpHeaderUtil.mergeHeaders(request.headers(), headers, uri);
            }

            request.idleTimeout(TIMEOUT);
            request.putHeader("Content-Length", "" + buffer.length());
            request.send(buffer).onComplete(asyncRespnose -> {
                if (asyncRespnose.failed()) {
                    log.error("TODO error handling", exceptionFactory.newException(request.getURI(), asyncRespnose.cause()));
                    return;
                }
                HttpClientResponse response = asyncRespnose.result();
                response.exceptionHandler( ex -> {
                    log.error("Exception on response to PUT {}", uri, exceptionFactory.newException(ex));
                    doneHandler.handle(StatusCode.INTERNAL_SERVER_ERROR.getStatusCode());
                });
                response.endHandler(nothing -> doneHandler.handle(response.statusCode()));
            });
        });
    }

    @Override
    public void put(final String uri, final Buffer buffer, final Handler<Integer> doneHandler) {
        put(uri, null, buffer, doneHandler);
    }

    @Override
    public void delete(final String uri, final Handler<Integer> doneHandler) {
        client.request(HttpMethod.DELETE, uri).onComplete(asyncResult -> {
            if (asyncResult.failed()) {
                log.warn("Failed request to {}", uri, exceptionFactory.newException(asyncResult.cause()));
                return;
            }
            HttpClientRequest request = asyncResult.result();

            request.exceptionHandler( ex -> {
                log.warn("Deleting {} failed", uri, exceptionFactory.newException(ex));
                doneHandler.handle(StatusCode.INTERNAL_SERVER_ERROR.getStatusCode());
            });
            request.idleTimeout(TIMEOUT);
            request.send().onComplete(asyncRespnose -> {
                if( asyncRespnose.failed() ){
                    log.error("TODO error handling", exceptionFactory.newException(
                        request.getURI(), asyncRespnose.cause()));
                    return;
                }
                HttpClientResponse response = asyncRespnose.result();
                response.exceptionHandler(ex -> {
                    log.error("Exception on response to DELETE from {}", uri,
                        exceptionFactory.newException(ex));
                    doneHandler.handle(StatusCode.INTERNAL_SERVER_ERROR.getStatusCode());
                });
                response.endHandler(event -> doneHandler.handle(response.statusCode()));
            });
        });
    }
}
