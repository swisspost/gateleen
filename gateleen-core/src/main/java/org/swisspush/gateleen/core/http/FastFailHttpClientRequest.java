package org.swisspush.gateleen.core.http;

import io.vertx.codegen.annotations.Nullable;
import io.vertx.core.AsyncResult;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.*;
import io.vertx.core.net.HostAndPort;

public interface FastFailHttpClientRequest extends HttpClientRequest {

    String msg = "Do override this method to mock expected behaviour.";

    default HttpClientRequest exceptionHandler(Handler<Throwable> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setWriteQueueMaxSize(int maxSize) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest authority(HostAndPort authority) {
        throw new UnsupportedOperationException(msg);
    }

    default HostAndPort authority() {
        throw new UnsupportedOperationException(msg);
    }

    default boolean writeQueueFull() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest drainHandler(Handler<Void> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest handler(Handler<HttpClientResponse> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest pause() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest resume() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest fetch(long amount) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest endHandler(Handler<Void> endHandler) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setFollowRedirects(boolean followRedirects) {
        throw new UnsupportedOperationException(msg);
    }

    default boolean isFollowRedirects() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setMaxRedirects(int maxRedirects) {
        throw new UnsupportedOperationException(msg);
    }

    default int getMaxRedirects() {
        throw new UnsupportedOperationException(msg);
    }

    default int maxRedirectBufferSize() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest maxRedirectBufferSize(int size) {
        throw new UnsupportedOperationException(msg);
    }

    default int numberOfRedirections() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setChunked(boolean chunked) {
        throw new UnsupportedOperationException(msg);
    }

    default boolean isChunked() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpMethod method() {
        throw new UnsupportedOperationException(msg);
    }

    default String getRawMethod() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpMethod getMethod() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setMethod(HttpMethod method) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setRawMethod(String method) {
        throw new UnsupportedOperationException(msg);
    }

    default String absoluteURI() {
        throw new UnsupportedOperationException(msg);
    }

    default String getURI() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setURI(String uri) {
        throw new UnsupportedOperationException(msg);
    }

    default String uri() {
        throw new UnsupportedOperationException(msg);
    }

    default String path() {
        throw new UnsupportedOperationException(msg);
    }

    default String query() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setHost(String host) {
        throw new UnsupportedOperationException(msg);
    }

    default String getHost() {
        throw new UnsupportedOperationException(msg);
    }

    default MultiMap headers() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest putHeader(String name, String value) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest putHeader(CharSequence name, CharSequence value) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest putHeader(String name, Iterable<String> values) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest putHeader(CharSequence name, Iterable<CharSequence> values) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest traceOperation(String operation) {
        throw new UnsupportedOperationException(msg);
    }

    default String traceOperation() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpVersion version() {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> write(Buffer data) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> write(String data) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> write(String data, String encoding) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest continueHandler(@Nullable Handler<Void> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest earlyHintsHandler(Handler<MultiMap> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest redirectHandler(java.util.function.Function<HttpClientResponse, Future<HttpClientRequest>> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> sendHead() {
        throw new UnsupportedOperationException(msg);
    }

    default Future<HttpClientResponse> connect() {
        throw new UnsupportedOperationException(msg);
    }

    default Future<HttpClientResponse> response() {
        throw new UnsupportedOperationException(msg);
    }

    default Future<HttpClientResponse> send(ClientForm form) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest setTimeout(long timeoutMs) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest idleTimeout(long timeoutMs) {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest pushHandler(Handler<HttpClientRequest> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> reset(long code) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> reset() {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> reset(long code, Throwable cause) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Boolean> cancel() {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> end(String data) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> end(String data, String encoding) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> end(Buffer data) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> end() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpConnection connection() {
        throw new UnsupportedOperationException(msg);
    }

    default HttpClientRequest connectionHandler(@Nullable Handler<HttpConnection> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default Future<Void> writeCustomFrame(int type, int flags, Buffer payload) {
        throw new UnsupportedOperationException(msg);
    }

    default StreamPriority getStreamPriority() {
        throw new UnsupportedOperationException(msg);
    }

    default void end(String s, Handler<AsyncResult<Void>> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default void end(String s, String s1, Handler<AsyncResult<Void>> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default void end(Buffer buffer, Handler<AsyncResult<Void>> handler) {
        throw new UnsupportedOperationException(msg);
    }

    default void end(Handler<AsyncResult<Void>> handler) {
        throw new UnsupportedOperationException(msg);
    }
}
