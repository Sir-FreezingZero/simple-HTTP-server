package io.github.sirfreezingzero.simplehttp;

import io.github.sirfreezingzero.simplehttp.core.Auth;
import io.github.sirfreezingzero.simplehttp.core.HttpServer;
import io.github.sirfreezingzero.simplehttp.core.Names;
import io.github.sirfreezingzero.simplehttp.core.Options;
import io.github.sirfreezingzero.simplehttp.core.SiteHandler;
import io.github.sirfreezingzero.simplehttp.core.Store;

import java.io.IOException;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** One page or site, served to this phone only. */
final class WebSession {
    private static final String OFFLINE = "default-src 'self' 'unsafe-inline' 'unsafe-eval' data: blob:; form-action 'self'; base-uri 'self'";

    final String name;
    private final List<HttpServer> servers = new ArrayList<>();
    private final SiteHandler handler;
    private final Auth auth = new Auth();
    private final List<String> path;

    /** @param host the site's private name under .localhost; it also gives the site its usual port */
    WebSession(Store store, String name, String host, List<String> path, boolean internet, Consumer<List<String>> onMissing) throws IOException {
        this.name = name;
        this.path = path;
        Options o = new Options();
        o.local = true;
        o.hidden = true;
        o.title = "Site";
        o.pagePolicy = internet ? null : OFFLINE;
        handler = new SiteHandler(store, o, auth, host, false, onMissing);
        int usual = 20000 + (host.hashCode() & 0x7fffffff) % 12000;
        for (int i = 0; servers.isEmpty(); i++) {
            try {
                bind(i == 0 ? usual : 20000 + (int) (Math.random() * 12000));
            } catch (IOException taken) {
                close();
                servers.clear();
                if (i == 8) throw taken;
            }
        }
    }

    /** Browsers may use either loopback address for .localhost, so hold both: otherwise another app could take one. */
    private void bind(int port) throws IOException {
        listen("127.0.0.1", port);
        if (NetworkInterface.getByInetAddress(InetAddress.getByName("::1")) != null) listen("::1", port);
        handler.bound(port);
    }

    private void listen(String address, int port) throws IOException {
        HttpServer s = new HttpServer(InetAddress.getByName(address), port, null, handler, ServerService.LOG, "page");
        s.start();
        servers.add(s);
    }

    String origin() {
        return handler.origin();
    }

    /** A link that works once, for one minute. */
    String link() {
        return origin() + Names.href(path, false) + "?shs-open=" + auth.newLink();
    }

    void close() {
        for (HttpServer s : servers) s.close();
    }
}
