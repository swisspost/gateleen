package org.swisspush.gateleen.routing;

import io.vertx.core.Future;
import io.vertx.core.Vertx;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClientRequest;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Gateleen internal requests (e.g. from schedulers or delegates) often
 * have neither "Content-Length" nor "Transfer-Encoding: chunked" header.
 * So we have to wait for a body buffer to know if a body exists. Only
 * looking on the headers and/or the http-method is NOT sustainable to
 * answer this question.
 *
 * No matter what, we still MUST either {@link HttpClientRequest#setChunked(boolean)}
 * or "Content-Length" header to prevent vertx exceptions.
 *
 * Just always setting 'chunked' is incorrect, as GET, HEAD, OPTIONS, etc
 * requests sometimes DO NOT even have a body at all (nope, "no body" IS
 * NOT THE SAME as an "empty body").
 *
 * To solve this problem, this class wraps the outgoing stream of an
 * {@link HttpClientRequest} and tracks what happens on the body related
 * calls. Based on the observations there, it MAY call {@link HttpClientRequest#setChunked(boolean)}
 * to ensure correct state before data is being written to the decorated
 * request.
 */
public class AutomaticChunkedRequestTransfer extends AbstractChunkedTransfer<HttpClientRequest> {

    private final Vertx vertx;
    private final AtomicBoolean firstBuffer = new AtomicBoolean(true);

    AutomaticChunkedRequestTransfer(Vertx vertx, HttpClientRequest delegate, String dbgHint) {
        super(delegate, dbgHint);
        assert vertx != null : "vertx != null";
        this.vertx = vertx;
    }

    @Override
    protected void setDelegateChunked() {
        delegate.setChunked(true);
    }

    @Override
    protected boolean isDelegateChunked() {
        return delegate.isChunked();
    }

    @Override
    public Future<Void> write(Buffer data) {
        if (firstBuffer.getAndSet(false)) {
            enableChunkedTransfer();
        }
        return delegate.write(data).onFailure(ex -> {
            log.trace("write failed: {} {}", delegate.getMethod(), delegate.getURI(), ex);
            publishError(ex, null);
        });
    }

    @Override
    public Future<Void> end() {
        return delegate.end().onFailure(ex -> {
            log.trace("end failed: {} {}", delegate.getMethod(), delegate.getURI(), ex);
            publishError(ex, null);
        });
    }

    @Override
    public Future<Void> end(Buffer data) {
        return delegate.end(data).onFailure(ex -> {
            log.trace("end failed: {} {}", delegate.getMethod(), delegate.getURI(), ex);
            publishError(ex, null);
        });
    }
}
