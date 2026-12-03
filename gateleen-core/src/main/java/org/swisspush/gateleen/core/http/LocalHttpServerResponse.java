package org.swisspush.gateleen.core.http;

import io.vertx.core.*;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.swisspush.gateleen.core.exception.GateleenExceptionFactory;
import org.swisspush.gateleen.core.util.StatusCode;

/**
 * Bridges the reponses of a LocalHttpClientRequest.
 *
 * @author https://github.com/lbovet [Laurent Bovet]
 */
public class LocalHttpServerResponse extends BufferBridge implements FastFailHttpServerResponse {

    private static final Logger logger = LoggerFactory.getLogger(LocalHttpServerResponse.class);
    private final Vertx vertx;
    private final GateleenExceptionFactory exceptionFactory;
    private int statusCode;
    private String statusMessage;
    private static final String EMPTY = "";
    private MultiMap headers = MultiMap.caseInsensitiveMultiMap();
    private boolean chunked = false;
    private boolean bound = false;
    private boolean closed = false;
    private boolean written = false;
    /** The response was closed after it was handed to the client but before it was ended. */
    private boolean aborted = false;
    /** The abort was reported to the client's exception handler (at most once). */
    private boolean abortDelivered = false;
    private Handler<Throwable> clientExceptionHandler;
    private Handler<AsyncResult<HttpClientResponse>> responseHandler;
    private final Promise<HttpClientResponse> clientResponsePromise = Promise.promise();
    public HttpClientResponse clientResponse = new FastFaiHttpClientResponse() {
        @Override
        public int statusCode() {
            return statusCode;
        }

        @Override
        public String statusMessage() {
            if (statusMessage == null) {
                StatusCode code = StatusCode.fromCode(statusCode());
                if (code != null) {
                    statusMessage = code.getStatusMessage();
                } else {
                    statusMessage = EMPTY;
                }
            }
            return statusMessage;
        }

        @Override
        public MultiMap headers() {
            return headers;
        }

        @Override
        public String getHeader(String headerName) {
            return headers().get(headerName);
        }

        @Override
        public String getHeader(CharSequence headerName) {
            return headers().get(headerName);
        }

        @Override
        public HttpClientResponse bodyHandler(final Handler<Buffer> bodyHandler) {
            final Buffer body = Buffer.buffer();
            handler(body::appendBuffer);
            endHandler(aVoid -> bodyHandler.handle(body));
            return this;
        }

        @Override
        public Future<Buffer> body() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Future<Void> end() {
            throw new UnsupportedOperationException();
        }

        @Override
        public HttpClientResponse customFrameHandler(Handler<HttpFrame> handler) {
            return this;
        }

        @Override
        public HttpClientRequest request() {
            throw new UnsupportedOperationException();
        }

        @Override
        public HttpClientResponse endHandler(Handler<Void> handler) {
            setEndHandler(handler);
            return this;
        }

        @Override
        public HttpClientResponse handler(Handler<Buffer> handler) {
            setDataHandler(handler);
            // As soon as the dataHandler is set, we can dump the queue in it.
            pump();
            return this;
        }

        @Override
        public HttpClientResponse pause() {
            return this;
        }

        @Override
        public HttpClientResponse resume() {
            return this;
        }

        @Override
        public HttpClientResponse exceptionHandler(Handler<Throwable> handler) {
            clientExceptionHandler = handler;
            if (aborted && !abortDelivered && handler != null) {
                // Registered after the close: report the pending abort now, see close().
                vertx.runOnContext(nothing -> deliverAbort(Integer.MAX_VALUE));
            }
            return this;
        }
    };


    public LocalHttpServerResponse(Vertx vertx, GateleenExceptionFactory exceptionFactory) {
        super(vertx);
        this.vertx = vertx;
        this.exceptionFactory = exceptionFactory;
        // Attach most simple possible exception handler to base.
        setExceptionHandler(thr -> logger.error("Processing of response failed.", thr));
    }

    @Override
    public int getStatusCode() {
        return statusCode;
    }

    @Override
    public HttpServerResponse setStatusCode(int statusCode) {
        this.statusCode = statusCode;
        return this;
    }

    @Override
    public String getStatusMessage() {
        if (statusMessage == null) {
            StatusCode code = StatusCode.fromCode(getStatusCode());
            if (code != null) {
                statusMessage = code.getStatusMessage();
            } else {
                statusMessage = EMPTY;
            }
        }
        return statusMessage;
    }

    @Override
    public HttpServerResponse setStatusMessage(String statusMessage) {
        this.statusMessage = statusMessage;
        return this;
    }

    @Override
    public HttpServerResponse setChunked(boolean chunked) {
        // Note that we don't really need to distinguish between 'chunked' of 'content-length' as we all make in-memory without network
        // Though, as this response can go though e.g. Gateleen's Forwarder, we must help it to construct a syntactially correct http-Response
        this.chunked = chunked;
        return this;
    }

    @Override
    public boolean isChunked() {
        return chunked;
    }

    @Override
    public MultiMap headers() {
        return headers;
    }

    @Override
    public HttpServerResponse putHeader(String name, String value) {
        headers().set(name, value);
        return this;
    }

    @Override
    public HttpServerResponse putHeader(CharSequence name, CharSequence value) {
        headers().set(name, value);
        return this;
    }

    @Override
    public HttpServerResponse putHeader(String name, Iterable<String> values) {
        for (String value : values) {
            headers().add(name, value);
        }
        return this;
    }

    @Override
    public HttpServerResponse putHeader(CharSequence name, Iterable<CharSequence> values) {
        for (CharSequence value : values) {
            headers().add(name, value);
        }
        return this;
    }

    @Override
    public HttpServerResponse closeHandler(Handler<Void> handler) {
        return this;
    }

    @Override
    public Future<Void> writeHead() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Future<Void> write(String chunk, String enc) {
        return write(Buffer.buffer(chunk, enc));
    }

    @Override
    public Future<Void> write(Buffer data) {
        if (aborted) {
            return Future.failedFuture(exceptionFactory.newIllegalStateException("Response is closed"));
        }
        // emulate Vertx's HttpServerResponseImpl
        if (!chunked && !headers.contains(HttpHeaders.CONTENT_LENGTH)) {
            IllegalStateException ex = exceptionFactory.newIllegalStateException(""
                    + "You must set the Content-Length header to be the total size of the message "
                    + "body BEFORE sending any data if you are not using HTTP chunked encoding.");
            logger.debug("non-proper HttpServerResponse occurred", ex);
            throw ex;
        }
        ensureBound();
        doWrite(data);
        return Future.succeededFuture();
    }

    @Override
    public void write(Buffer data, Handler<AsyncResult<Void>> handler) {
        write(data).onComplete(handler);
    }


    @Override
    public void write(String chunk, String enc, Handler<AsyncResult<Void>> handler) {
        write(chunk, enc).onComplete(handler);
    }

    @Override
    public Future<Void> write(String chunk) {
        return write(Buffer.buffer(chunk));
    }

    @Override
    public void write(String chunk, Handler<AsyncResult<Void>> handler) {
        write(chunk).onComplete(handler);
    }

    private void ensureBound() {
        if (!bound) {
            bound = true;
            if (statusCode == 0) {
                statusCode = 200;
                statusMessage = "OK";
            }
            if (chunked) {
                headers.set(HttpHeaders.TRANSFER_ENCODING, HttpHeaders.CHUNKED);
            }
            if (responseHandler != null) {
                responseHandler.handle(Future.succeededFuture(clientResponse));
            }
            clientResponsePromise.tryComplete(clientResponse);
        }
    }

    @Override
    public Future<Void> end(String chunk) {
        return end(Buffer.buffer(chunk));
    }

    @Override
    public Future<Void> end(String chunk, String enc) {
        return end(Buffer.buffer(chunk, enc));
    }

    @Override
    public Future<Void> end(Buffer chunk) {
        if (aborted) {
            return Future.failedFuture(exceptionFactory.newIllegalStateException("Response is closed"));
        }
        if (!bound) {
            // this is a call to 'end(...)' without calling any 'write(...)' before
            // in this case it is allows to _not_ setChunked(true) and _not_ set a content-length header.
            // we will then set the content-length header automatically to the size of this one-and-only buffer
            if (!chunked && !headers.contains(HttpHeaders.CONTENT_LENGTH)) {
                headers.set(HttpHeaders.CONTENT_LENGTH, String.valueOf(chunk.length()));
            }
        }
        write(chunk);
        return end();
    }

    @Override
    public Future<Void> end() {
        if (aborted) {
            return Future.failedFuture(exceptionFactory.newIllegalStateException("Response is closed"));
        }
        written = true;
        ensureBound();
        return doEnd();
    }

    /**
     * Simulates closing the underlying connection. If the response was already handed to the
     * client (status and headers delivered) but not ended yet, the client response fails with an
     * {@link HttpClosedException}, like a real connection reset in the middle of a response, and
     * all later writes/ends are rejected. Without this the client would never learn that the
     * response is incomplete: it would either wait forever (local requests have no timeout) or,
     * if an error text were written afterwards, accept a truncated body as a complete response.
     * Closing an ended or not yet started response only marks it as closed.
     * <p>
     * The abort is kept as state and reported exactly once: immediately (on the next event-loop
     * turn) if the client already registered an exception handler, otherwise as soon as it
     * registers one, since a client commonly registers its handlers only after receiving the
     * response.
     */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        if (bound && !written) {
            aborted = true;
            vertx.runOnContext(nothing -> deliverAbort(Integer.MAX_VALUE));
        }
    }

    /**
     * Vert.x 5 replacement of {@code close()} for aborting a response: behaves like {@link #close()}.
     */
    @Override
    public Future<Void> reset(long code) {
        close();
        return Future.succeededFuture();
    }

    @Override
    public Future<Void> reset() {
        return reset(0L);
    }

    /**
     * Reports the abort of this response to the client's exception handler, unless it was already
     * reported or no handler is registered yet (then the registration reports it). Chunks written
     * before the close are delivered first: while the pump makes progress, the report is deferred
     * to the next event-loop turn. A pump that stopped (e.g. because the data handler threw) does
     * not delay the report forever.
     *
     * @param previousPendingChunks the number of queued chunks seen by the previous attempt, or
     *                              {@link Integer#MAX_VALUE} on the first attempt
     */
    private void deliverAbort(int previousPendingChunks) {
        Handler<Throwable> handler = clientExceptionHandler;
        if (abortDelivered || handler == null) {
            return;
        }
        int pending = pendingChunks();
        if (pending > 0 && pending < previousPendingChunks) {
            vertx.runOnContext(nothing -> deliverAbort(pending));
            return;
        }
        abortDelivered = true;
        handler.handle(new HttpClosedException("Connection was closed"));
    }

    @Override
    public boolean ended() {
        return written;
    }

    @Override
    public boolean closed() {
        return closed;
    }

    @Override
    public boolean headWritten() {
//        // we have no stream
//        // --> headers can be manipulated even when we already have written body bytes
//        // but when the last body bytes where written, then we 'simulate' that the headers are also written (and therefore should not be manipulated any more)
        return written;
    }

    @Override
    public HttpServerResponse setWriteQueueMaxSize(int maxSize) {
        return this;
    }

    @Override
    public boolean writeQueueFull() {
        return false;
    }

    @Override
    public HttpServerResponse exceptionHandler(Handler<Throwable> handler) {
        setExceptionHandler(handler);
        return this;
    }

    public void setHttpClientResponseHandler(Handler<AsyncResult<HttpClientResponse>> responseHandler) {
        this.responseHandler = responseHandler;
    }

    /**
     * @return a future completed with the client response as soon as the status and headers are
     * delivered to the client, i.e. when the response is bound by the first write or end
     */
    public Future<HttpClientResponse> clientResponseFuture() {
        return clientResponsePromise.future();
    }
}
