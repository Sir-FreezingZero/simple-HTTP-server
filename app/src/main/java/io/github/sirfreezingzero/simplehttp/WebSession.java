package io.github.sirfreezingzero.simplehttp;

import io.github.sirfreezingzero.simplehttp.core.Auth;
import io.github.sirfreezingzero.simplehttp.core.HttpServer;
import io.github.sirfreezingzero.simplehttp.core.Names;
import io.github.sirfreezingzero.simplehttp.core.Options;
import io.github.sirfreezingzero.simplehttp.core.SiteHandler;
import io.github.sirfreezingzero.simplehttp.core.Store;

import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.util.List;
import java.util.function.Consumer;

/** One page or site, served to this phone only. */
final class WebSession {
    static final String HOST = "127.0.0.1";
    private static final String OFFLINE = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:; form-action 'self'; base-uri 'self'";

    private final HttpServer server;
    private final SiteHandler handler;
    private final Auth auth = new Auth();
    private final List<String> path;

    /** @param key identifies the site, so it keeps its port and with it its saved data */
    WebSession(Store store, String key, List<String> path, boolean internet, Consumer<List<String>> onMissing) throws IOException {
        this.path = path;
        Options o = new Options();
        o.local = true;
        o.hidden = true;
        o.title = "Site";
        o.pagePolicy = internet ? null : OFFLINE;
        handler = new SiteHandler(store, o, auth, HOST, false, onMissing);
        InetAddress here = InetAddress.getByName(HOST);
        HttpServer s = new HttpServer(here, 20000 + (key.hashCode() & 0x7fffffff) % 12000, null, handler, ServerService.LOG, "web");
        try {
            s.start();
        } catch (BindException taken) {
            s.close();
            s = new HttpServer(here, 0, null, handler, ServerService.LOG, "web");
            s.start();
        }
        server = s;
        handler.bound(s.port());
    }

    String origin() {
        return handler.origin();
    }

    /** A link that works once, for one minute. */
    String link() {
        return origin() + Names.href(path, false) + "?shs-open=" + auth.newLink();
    }

    void close() {
        server.close();
    }
}
