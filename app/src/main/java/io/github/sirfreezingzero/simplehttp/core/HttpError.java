package io.github.sirfreezingzero.simplehttp.core;

import java.io.IOException;

/** Ends a request with a status code and a short message that is safe to show. */
public final class HttpError extends IOException {
    public final int status;

    public HttpError(int status, String message) {
        super(message);
        this.status = status;
    }
}
