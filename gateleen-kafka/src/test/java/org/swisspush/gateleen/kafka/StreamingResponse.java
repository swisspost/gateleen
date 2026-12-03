package org.swisspush.gateleen.kafka;

import io.vertx.core.MultiMap;
import org.swisspush.gateleen.core.http.DummyHttpServerResponse;

public class StreamingResponse extends DummyHttpServerResponse {

    private final MultiMap headers;

    StreamingResponse(){
        this.headers = MultiMap.caseInsensitiveMultiMap();
    }

    StreamingResponse(MultiMap headers){
        this.headers = headers;
    }

    @Override public MultiMap headers() { return headers; }
}
