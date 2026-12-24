package io.github.sirfreezingzero.simplehttp.core;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.security.cert.X509Certificate;

public class ServerTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private final Options opt = new Options();
    private final Auth auth = new Auth();
    private final AccessLog log = new AccessLog();
    private final List<List<String>> missing = new ArrayList<>();
    private File root;
    private DiskStore store;
    private HttpServer server;
    private String host;
    /** Sent with every request once open() has signed in. */
    private String session = "";
    private static final Tls.Vault OPEN_VAULT = new Tls.Vault() {
        @Override public byte[] seal(byte[] b) {
            return b.clone();
        }

        @Override public byte[] open(byte[] b) {
            return b.clone();
        }
    };

    @Before public void setUp() throws IOException {
        File outer = tmp.newFolder("outer");
        write(new File(outer, "secret.txt"), "TOP SECRET");
        root = new File(outer, "share");
        assertTrue(root.mkdir());
        write(new File(root, "a.txt"), "0123456789");
        write(new File(root, "page.html"), "<script>alert(1)</script>");
        write(new File(root, ".hidden"), "h");
        File sub = new File(root, "sub dir");
        assertTrue(sub.mkdir());
        write(new File(sub, "índex.txt"), "utf");
        store = new DiskStore(root);
        opt.password = "correct horse";
        opt.title = "share";
    }

    @After public void tearDown() {
        if (server != null) server.close();
    }

    private static void write(File f, String s) throws IOException {
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));
    }

    private void start() throws IOException {
        start(null);
    }

    private void start(SSLContext tls) throws IOException {
        SiteHandler h = new SiteHandler(store, opt, auth, "127.0.0.1", tls != null, missing::add);
        server = new HttpServer(InetAddress.getByName("127.0.0.1"), 0, tls, h, log, "S");
        server.start();
        h.bound(server.port());
        host = "127.0.0.1:" + server.port();
    }

    private static final class Reply {
        int status;
        String head;
        byte[] body;

        String text() {
            return new String(body, StandardCharsets.UTF_8);
        }

        String header(String name) {
            Matcher m = Pattern.compile("(?im)^" + Pattern.quote(name) + ": (.*?)\r?$").matcher(head);
            return m.find() ? m.group(1) : null;
        }
    }

    private static byte[] all(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        try {
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
        } catch (IOException e) {
            if (b.size() == 0) throw e;
        }
        return b.toByteArray();
    }

    private static Reply parse(byte[] raw) {
        String s = new String(raw, StandardCharsets.ISO_8859_1);
        int end = s.indexOf("\r\n\r\n");
        Reply r = new Reply();
        r.head = s.substring(0, end);
        r.status = Integer.parseInt(s.substring(9, 12));
        r.body = Arrays.copyOfRange(raw, end + 4, raw.length);
        if ("chunked".equals(r.header("Transfer-Encoding"))) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            int p = end + 4;
            while (true) {
                int nl = s.indexOf("\r\n", p), n = Integer.parseInt(s.substring(p, nl), 16);
                if (n == 0) break;
                o.write(raw, nl + 2, n);
                p = nl + 2 + n + 2;
            }
            r.body = o.toByteArray();
        }
        return r;
    }

    private Reply raw(String text) throws IOException {
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.setSoTimeout(20_000);
            s.getOutputStream().write(text.getBytes(StandardCharsets.ISO_8859_1));
            return parse(all(s.getInputStream()));
        }
    }

    private Reply req(String method, String target, String headers, String body) throws IOException {
        return raw(method + " " + target + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n" + (headers.contains("Cookie:") || headers.contains("Authorization:") ? "" : session) + headers
                + (body == null ? "" : "Content-Length: " + body.getBytes(StandardCharsets.ISO_8859_1).length + "\r\n") + "\r\n" + (body == null ? "" : body));
    }

    private Reply get(String target) throws IOException {
        return req("GET", target, "", null);
    }

    private void open() throws IOException {
        start();
        session = signIn();
    }

    // ---- staying inside the folder

    @Test public void traversalNeverLeavesTheFolder() throws IOException {
        open();
        String[] tries = {"/../secret.txt", "/%2e%2e/secret.txt", "/..%2fsecret.txt", "/..%5csecret.txt", "/sub%20dir/../../secret.txt",
                "/%2e%2e%2fsecret.txt", "/./../secret.txt", "/..\\secret.txt", "//../secret.txt", "/%c0%ae%c0%ae/secret.txt",
                "/a.txt%00.html", "/%252e%252e/secret.txt", "/%", "/%zz", "http://x/secret.txt", "*", "/..;/secret.txt"};
        for (String t : tries) {
            Reply r = get(t);
            assertTrue(t + " gave " + r.status, r.status == 400 || r.status == 404);
            assertFalse(t, r.text().contains("SECRET"));
        }
    }

    @Test public void hiddenFilesStayHidden() throws IOException {
        open();
        assertEquals(404, get("/.hidden").status);
        assertFalse(get("/").text().contains(">.hidden<"));
        opt.hidden = true;
        assertEquals(200, get("/.hidden").status);
    }

    // ---- who may enter

    @Test public void nothingWithoutThePassword() throws IOException {
        opt.upload = opt.modify = true;
        start();
        for (String t : new String[]{"/", "/a.txt", "/?zip", "/nope", "/sub%20dir"}) {
            Reply r = get(t);
            assertEquals(401, r.status);
            assertFalse(r.text().contains("a.txt"));
        }
        assertEquals(401, req("DELETE", "/a.txt", "", null).status);
        assertEquals(401, req("PUT", "/new.txt", "", "x").status);
        assertEquals(401, req("POST", "/?op=mkdir&name=x", "X-SHS: 1\r\n", "").status);
        assertTrue(new File(root, "a.txt").exists());
        assertFalse(new File(root, "new.txt").exists());
    }

    private String signIn() throws IOException {
        Reply r = req("POST", "/?login", "", "password=correct+horse");
        assertEquals(303, r.status);
        String c = r.header("Set-Cookie");
        assertTrue(c, c.contains("HttpOnly") && c.contains("SameSite=Strict"));
        return "Cookie: " + c.substring(0, c.indexOf(';')) + "\r\n";
    }

    @Test public void signInAndOut() throws IOException {
        start();
        String c = signIn();
        assertEquals("0123456789", req("GET", "/a.txt", c, null).text());
        assertEquals(303, req("POST", "/?logout", c, "").status);
        assertEquals(401, req("GET", "/a.txt", c, null).status);
        assertEquals(401, req("GET", "/a.txt", "Cookie: shs" + server.port() + "=guess\r\n", null).status);
        c = signIn();
        auth.endAll();
        assertEquals(401, req("GET", "/a.txt", c, null).status);
    }

    @Test public void basicAuthAndLockout() throws IOException {
        start();
        String good = basic("correct horse"), bad = basic("wrong");
        assertEquals(200, req("GET", "/a.txt", good, null).status);
        for (int i = 0; i < 5; i++) assertEquals(401, req("GET", "/a.txt", bad, null).status);
        assertEquals(429, req("GET", "/a.txt", bad, null).status);
        assertEquals("the right password must wait too", 429, req("GET", "/a.txt", good, null).status);
        assertEquals(429, req("POST", "/?login", "", "password=correct+horse").status);
    }

    private static String basic(String pw) {
        return "Authorization: Basic " + Base64.getEncoder().encodeToString(("me:" + pw).getBytes(StandardCharsets.UTF_8)) + "\r\n";
    }

    @Test public void emptyPasswordNeverOpens() throws IOException {
        opt.password = "";
        start();
        assertEquals(401, req("GET", "/a.txt", basic(""), null).status);
        assertEquals(401, req("POST", "/?login", "", "password=").status);
    }

    @Test public void otherHostNamesAreRefused() throws IOException {
        open();
        assertEquals(421, raw("GET /a.txt HTTP/1.1\r\nHost: evil.example:" + server.port() + "\r\nConnection: close\r\n\r\n").status);
        assertEquals(421, raw("GET /a.txt HTTP/1.0\r\n\r\n").status);
    }

    @Test public void otherSitesCannotMakeChanges() throws IOException {
        opt.upload = opt.modify = true;
        open();
        assertEquals(403, req("DELETE", "/a.txt", "Origin: https://evil.example\r\n", null).status);
        assertEquals(403, req("DELETE", "/a.txt", "Origin: null\r\n", null).status);
        assertEquals(403, req("PUT", "/b", "Sec-Fetch-Site: cross-site\r\n", "x").status);
        assertEquals(403, req("POST", "/?op=mkdir&name=x", "", "").status);
        assertNull(req("OPTIONS", "/a.txt", "Origin: https://evil.example\r\n", null).header("Access-Control-Allow-Origin"));
        assertTrue(new File(root, "a.txt").exists());
        assertEquals(204, req("DELETE", "/a.txt", "Origin: http://" + host + "\r\n", null).status);
    }

    // ---- reading

    @Test public void listingEscapesNames() throws IOException {
        write(new File(root, "<img src=x onerror=alert(1)>\"'&.txt"), "x");
        open();
        String t = get("/").text();
        assertFalse(t.contains("<img src=x"));
        assertTrue(t.contains("&lt;img src=x onerror=alert(1)&gt;&quot;&#39;&amp;.txt"));
        assertTrue(t.contains("./%3Cimg%20src%3Dx%20onerror%3Dalert%281%29%3E%22%27%26.txt"));
        assertTrue(get("/").header("Content-Security-Policy").startsWith("default-src 'none'"));
    }

    @Test public void foldersAndUnicode() throws IOException {
        open();
        assertEquals("/sub%20dir/", get("/sub%20dir").header("Location"));
        assertEquals("/sub%20dir/", get("//sub%20dir").header("Location"));
        assertTrue(get("/sub%20dir/").text().contains("índex.txt"));
        assertEquals("utf", get("/sub%20dir/%C3%ADndex.txt").text());
        assertEquals(404, get("/a.txt/").status);
        assertEquals(1, missingCount("nope"));
    }

    private int missingCount(String name) throws IOException {
        get("/" + name);
        int n = 0;
        for (List<String> p : missing) if (p.contains(name)) n++;
        return n;
    }

    @Test public void ranges() throws IOException {
        open();
        String[][] cases = {{"0-3", "0123"}, {"4-", "456789"}, {"-3", "789"}, {"8-99", "89"}, {"-99", "0123456789"}};
        for (String[] c : cases) {
            Reply r = req("GET", "/a.txt", "Range: bytes=" + c[0] + "\r\n", null);
            assertEquals(206, r.status);
            assertEquals(c[1], r.text());
        }
        assertEquals("bytes 0-3/10", req("GET", "/a.txt", "Range: bytes=0-3\r\n", null).header("Content-Range"));
        assertEquals(416, req("GET", "/a.txt", "Range: bytes=10-\r\n", null).status);
        assertEquals(416, req("GET", "/a.txt", "Range: bytes=-0\r\n", null).status);
        assertEquals(200, req("GET", "/a.txt", "Range: bytes=5-2\r\n", null).status);
        assertEquals(200, req("GET", "/a.txt", "Range: bytes=0-1,3-4\r\n", null).status);
        assertEquals(200, req("GET", "/a.txt", "Range: bytes=0-1\r\nIf-Range: \"old\"\r\n", null).status);
    }

    @Test public void cachingAndHead() throws IOException {
        open();
        Reply r = get("/a.txt");
        assertEquals(304, req("GET", "/a.txt", "If-None-Match: " + r.header("ETag") + "\r\n", null).status);
        assertEquals(200, req("GET", "/a.txt", "If-None-Match: \"x\"\r\n", null).status);
        assertEquals(304, req("GET", "/a.txt", "If-Modified-Since: " + r.header("Last-Modified") + "\r\n", null).status);
        Reply h = req("HEAD", "/a.txt", "", null);
        assertEquals("10", h.header("Content-Length"));
        assertEquals(0, h.body.length);
    }

    @Test public void zipHasEverythingVisible() throws IOException {
        open();
        Reply r = get("/?zip");
        Set<String> names = new TreeSet<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(r.body))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) names.add(e.getName());
        }
        assertEquals(new TreeSet<>(Arrays.asList("a.txt", "page.html", "sub dir/", "sub dir/índex.txt")), names);
    }

    @Test public void sharedPagesAreInertUnlessWebsite() throws IOException {
        open();
        assertTrue(get("/page.html").header("Content-Security-Policy").startsWith("sandbox;"));
        opt.website = true;
        assertNull(get("/page.html").header("Content-Security-Policy"));
        write(new File(root, "index.html"), "home");
        assertEquals("home", get("/").text());
    }

    // ---- changing

    @Test public void readOnlyByDefault() throws IOException {
        open();
        assertEquals(403, req("PUT", "/n.txt", "", "x").status);
        assertEquals(403, req("DELETE", "/a.txt", "", null).status);
        assertEquals(403, req("POST", "/a.txt?op=rename&name=b", "X-SHS: 1\r\n", "").status);
        assertEquals(403, req("POST", "/?op=mkdir&name=b", "X-SHS: 1\r\n", "").status);
        opt.upload = opt.modify = opt.website = true;
        assertEquals("website mode is read-only", 403, req("PUT", "/n.txt", "", "x").status);
        assertEquals(403, req("DELETE", "/a.txt", "", null).status);
    }

    @Test public void uploadNeverOverwrites() throws IOException {
        opt.upload = true;
        open();
        assertEquals("a (1).txt\n", req("PUT", "/a.txt", "", "new").text());
        assertEquals("A (2).TXT\n", req("PUT", "/A.TXT", "", "new").text());
        assertEquals("0123456789", get("/a.txt").text());
        assertEquals("new", get("/a%20%281%29.txt").text());
        assertEquals(403, req("DELETE", "/a.txt", "", null).status);
        for (String bad : new String[]{"/.x", "/a%2fb", "/..", "/a%3Ab", "/", "/sub%20dir/"}) {
            assertEquals(bad, 400, req("PUT", bad, "", "x").status);
        }
        assertEquals(411, req("PUT", "/n", "", null).status);
        store.free = 1000;
        assertEquals(507, req("PUT", "/n", "", "x").status);
    }

    @Test public void brokenUploadLeavesNothing() throws Exception {
        opt.upload = true;
        open();
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.getOutputStream().write(("PUT /part.bin HTTP/1.1\r\nHost: " + host + "\r\n" + session + "Content-Length: 1000\r\n\r\nabc").getBytes(StandardCharsets.US_ASCII));
            Thread.sleep(300);
        }
        Thread.sleep(500);
        assertFalse(new File(root, "part.bin").exists());
    }

    @Test public void renameDeleteMkdir() throws IOException {
        opt.upload = opt.modify = true;
        open();
        String x = "X-SHS: 1\r\n";
        assertEquals(204, req("POST", "/a.txt?op=rename&name=b.txt", x, "").status);
        assertTrue(new File(root, "b.txt").exists());
        assertEquals(409, req("POST", "/b.txt?op=rename&name=page.html", x, "").status);
        assertEquals(400, req("POST", "/b.txt?op=rename&name=..%2f..%2fx", x, "").status);
        assertEquals(201, req("POST", "/?op=mkdir&name=new", x, "").status);
        assertEquals(409, req("POST", "/?op=mkdir&name=new", x, "").status);
        assertEquals(204, req("DELETE", "/sub%20dir", "", null).status);
        assertFalse(new File(root, "sub dir").exists());
        assertEquals(403, req("DELETE", "/", "", null).status);
    }

    @Test public void deceptiveNamesAreRefusedAndShown() throws IOException {
        write(new File(root, "x\u202egpj.exe"), "x");
        opt.upload = true;
        open();
        assertEquals(400, req("PUT", "/photo%E2%80%AEgpj.exe", "", "x").status);
        assertEquals(400, req("PUT", "/a%C2%85b", "", "x").status);
        assertFalse(get("/").text().contains("\u202e"));
        assertEquals("emoji are fine", 201, req("PUT", "/%F0%9F%91%A9%E2%80%8D%F0%9F%9A%80.txt", "", "x").status);
    }

    // ---- attacks on sign-in

    @Test public void guessingFromManyAddressesLocksEveryoneOut() throws IOException {
        int[] alarms = {0};
        auth.onAttack = () -> alarms[0]++;
        for (int i = 0; i < Auth.ALL_TRIES; i++) assertFalse(auth.check("10.0.0." + i, "guess" + i, "right"));
        assertEquals(1, alarms[0]);
        try {
            auth.check("10.0.1.1", "right", "right");
            throw new AssertionError("still open");
        } catch (HttpError e) {
            assertEquals(429, e.status);
        }
        auth.reset();
        assertTrue(auth.check("10.0.1.1", "right", "right"));
    }

    @Test public void stolenSessionFailsElsewhere() {
        String t = auth.newSession("10.0.0.1");
        assertTrue(auth.isSession(t, "10.0.0.1"));
        assertFalse(auth.isSession(t, "10.0.0.2"));
        assertFalse(auth.isSession(t, null));
        assertFalse(auth.isSession(auth.newSession(null), "10.0.0.1"));
    }

    @Test public void strangersLearnNothing() throws IOException {
        opt.title = "Payroll 2026";
        start();
        Reply here = get("/a.txt"), gone = get("/nope");
        assertFalse(here.text().contains("Payroll"));
        assertEquals("same answer whether or not a file exists", here.text().replaceAll("[0-9a-f]{48}", ""), gone.text().replaceAll("[0-9a-f]{48}", ""));
        assertNull(here.header("Server"));
    }

    @Test public void strangersCannotHoldAConnection() throws Exception {
        SiteHandler h = new SiteHandler(store, opt, auth, "127.0.0.1", false, null);
        server = new HttpServer(InetAddress.getByName("127.0.0.1"), 0, null, h, log, "S");
        server.headTimeout = 1500;
        server.start();
        h.bound(server.port());
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.setSoTimeout(6000);
            s.getOutputStream().write(("POST /?login HTTP/1.1\r\nHost: 127.0.0.1:" + server.port() + "\r\nContent-Length: 4000\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            long t = System.nanoTime();
            Thread drip = new Thread(() -> {
                try {
                    for (int i = 0; i < 40; i++) {
                        s.getOutputStream().write('a');
                        Thread.sleep(200);
                    }
                } catch (Exception ignored) {
                }
            });
            drip.start();
            try {
                assertEquals(-1, s.getInputStream().read());
            } catch (java.net.SocketTimeoutException e) {
                throw e;
            } catch (IOException reset) {
                // dropped
            }
            assertTrue(System.nanoTime() - t < 4_000_000_000L);
        }
    }

    // ---- junk

    /** Broken and hostile requests, repeatable. Set -Dfuzz=N for a longer run. */
    @Test public void junkNeverLeaksOrBreaksTheServer() throws Exception {
        opt.upload = opt.modify = true;
        open();
        java.util.Random rnd = new java.util.Random(Long.getLong("seed", 7));
        String[] bits = {"..", "%2e", "%2f", "%5c", "/", "\\", "%00", "secret.txt", "a.txt", "?", "&", "=", "zip", "dl", "op=rename", "name=..%2fx", "%",
                "\r\n", "\n", "\0", "HTTP/1.1", " ", ":", "Range: bytes=", "-", "99999999999999999999", "Content-Length: ", "Transfer-Encoding: chunked",
                "Host: ", "Cookie: ", "\u00ff", "%c0%af", "%ff", ";", "//", "sub%20dir", "http://", "GET", "PUT", "POST", "DELETE", "\t", "%252e", "X-SHS: 1"};
        int n = Integer.getInteger("fuzz", 1500);
        for (int i = 0; i < n; i++) {
            StringBuilder t = new StringBuilder("/"), h = new StringBuilder();
            for (int k = rnd.nextInt(7); k > 0; k--) t.append(bits[rnd.nextInt(bits.length)]);
            for (int k = rnd.nextInt(5); k > 0; k--) h.append(bits[rnd.nextInt(bits.length)]);
            String m = new String[]{"GET", "GET", "HEAD", "PUT", "POST"}[rnd.nextInt(5)];
            String text = m + " " + t + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n" + session + (h.length() > 0 ? h + "\r\n" : "") + "Content-Length: 0\r\n\r\n";
            byte[] out = text.getBytes(StandardCharsets.ISO_8859_1);
            for (int k = rnd.nextInt(3); k > 0; k--) out[rnd.nextInt(out.length)] = (byte) rnd.nextInt(256);
            try (Socket s = new Socket("127.0.0.1", server.port())) {
                s.setSoTimeout(20_000);
                s.getOutputStream().write(out);
                s.shutdownOutput();
                String r = new String(all(s.getInputStream()), StandardCharsets.ISO_8859_1);
                assertFalse(text, r.contains("TOP SECRET"));
                assertFalse(text, r.startsWith("HTTP/1.1 5") && !r.startsWith("HTTP/1.1 501"));
            } catch (java.net.SocketTimeoutException e) {
                throw new AssertionError("hung on " + text);
            } catch (IOException closed) {
                // dropping it is fine
            }
        }
        assertEquals("TOP SECRET", new String(Files.readAllBytes(new File(root.getParentFile(), "secret.txt").toPath())));
        assertEquals("nothing escaped", 2, root.getParentFile().list().length);
        assertEquals(200, get("/").status);
    }

    // ---- protocol

    @Test public void ambiguousRequestsAreRefused() throws IOException {
        open();
        String h = "Host: " + host + "\r\n";
        assertEquals(501, raw("POST / HTTP/1.1\r\n" + h + "Transfer-Encoding: chunked\r\n\r\n0\r\n\r\n").status);
        assertEquals(400, raw("POST / HTTP/1.1\r\n" + h + "Content-Length: 1\r\nContent-Length: 2\r\n\r\nab").status);
        assertEquals(400, raw("POST / HTTP/1.1\r\n" + h + "Content-Length: +1\r\n\r\na").status);
        assertEquals(400, raw("GET / HTTP/1.1\r\n" + h + h + "\r\n").status);
        assertEquals(400, raw("GET / HTTP/1.1\r\n" + h + "Bad : x\r\n\r\n").status);
        assertEquals(400, raw("GET / HTTP/1.1\r\n" + h + " folded\r\n\r\n").status);
        assertEquals(400, raw("GET / HTTP/1.1\r\n\r\n").status);
        assertEquals(400, raw("GET /  HTTP/1.1\r\n" + h + "\r\n").status);
        assertEquals(431, raw("GET / HTTP/1.1\r\n" + h + "X: " + new String(new char[20000]).replace('\0', 'a') + "\r\n\r\n").status);
        assertEquals(405, req("TRACE", "/", "", null).status);
    }

    @Test public void keepAliveAndContinue() throws IOException {
        opt.upload = true;
        open();
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.setSoTimeout(5000);
            String h = " HTTP/1.1\r\nHost: " + host + "\r\n" + session;
            s.getOutputStream().write(("GET /a.txt" + h + "\r\nPUT /c.txt" + h + "Expect: 100-continue\r\nContent-Length: 3\r\n\r\nabc"
                    + "GET /c.txt" + h + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            String t = new String(all(s.getInputStream()), StandardCharsets.US_ASCII);
            assertTrue(t, t.contains("0123456789HTTP/1.1 100 Continue") && t.contains("201 Created") && t.endsWith("abc"));
        }
    }

    @Test public void slowClientsAreDropped() throws Exception {
        SiteHandler h = new SiteHandler(store, opt, auth, "127.0.0.1", false, null);
        server = new HttpServer(InetAddress.getByName("127.0.0.1"), 0, null, h, log, "S");
        server.headTimeout = 1000;
        server.start();
        h.bound(server.port());
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.setSoTimeout(5000);
            long t = System.nanoTime();
            Thread drip = new Thread(() -> {
                try {
                    for (byte b : "GET / HTTP/1.1\r\nX: aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa".getBytes()) {
                        s.getOutputStream().write(b);
                        Thread.sleep(200);
                    }
                } catch (Exception ignored) {
                }
            });
            drip.start();
            try {
                assertEquals(-1, s.getInputStream().read());
            } catch (java.net.SocketTimeoutException e) {
                throw e;
            } catch (IOException reset) {
                // also dropped
            }
            assertTrue(System.nanoTime() - t < 3_000_000_000L);
        }
    }

    @Test public void oneClientCannotTakeEveryConnection() throws Exception {
        open();
        List<Socket> held = new ArrayList<>();
        for (int i = 0; i < 40; i++) held.add(new Socket("127.0.0.1", server.port()));
        Thread.sleep(300);
        assertTrue("" + server.connections(), server.connections() <= 16);
        for (Socket s : held) s.close();
        Thread.sleep(300);
        assertEquals(200, get("/a.txt").status);
    }

    // ---- local pages

    @Test public void localPagesNeedAOneTimeLink() throws IOException {
        opt.local = true;
        opt.upload = opt.modify = true;
        opt.pagePolicy = "default-src 'self'";
        start();
        assertEquals(403, get("/page.html").status);
        String link = auth.newLink();
        Reply r = get("/page.html?shs-open=" + link);
        assertEquals(302, r.status);
        assertEquals("/page.html", r.header("Location"));
        String c = r.header("Set-Cookie");
        c = "Cookie: " + c.substring(0, c.indexOf(';')) + "\r\n";
        assertEquals("default-src 'self'", req("GET", "/page.html", c, null).header("Content-Security-Policy"));
        assertEquals("workers need it too", "default-src 'self'", req("GET", "/a.txt", c, null).header("Content-Security-Policy"));
        assertEquals("used twice", 403, get("/page.html?shs-open=" + link).status);
        assertEquals("never writable", 403, req("PUT", "/x", c, "x").status);
        for (AccessLog.Line l : log.snapshot()) assertFalse(l.text.contains(link));
    }

    // ---- TLS

    private static final class Pin implements X509TrustManager {
        X509Certificate seen;

        @Override public void checkClientTrusted(X509Certificate[] c, String a) {}

        @Override public void checkServerTrusted(X509Certificate[] c, String a) {
            seen = c[0];
        }

        @Override public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    private SSLSocket tls(Pin pin, String protocol) throws Exception {
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, new TrustManager[]{pin}, null);
        SSLSocket s = (SSLSocket) c.getSocketFactory().createSocket("127.0.0.1", server.port());
        s.setEnabledProtocols(new String[]{protocol});
        return s;
    }

    @Test public void tlsWorksAndCertificateIsKept() throws Exception {
        File f = new File(tmp.getRoot(), "id.p12");
        Tls t = Tls.load(f, OPEN_VAULT);
        assertEquals(t.fingerprint, Tls.load(f, OPEN_VAULT).fingerprint);
        write(f, "junk");
        assertNotEquals(t.fingerprint, Tls.load(f, OPEN_VAULT).fingerprint);
        t = Tls.load(f, OPEN_VAULT);
        start(t.context);
        for (String p : new String[]{"TLSv1.3"}) {
            Pin pin = new Pin();
            try (SSLSocket s = tls(pin, p)) {
                s.getOutputStream().write(("POST /?login HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\nContent-Length: 22\r\n\r\npassword=correct+horse").getBytes(StandardCharsets.US_ASCII));
                Reply r = parse(all(s.getInputStream()));
                assertEquals(303, r.status);
                assertTrue(r.header("Set-Cookie").startsWith("__Host-") && r.header("Set-Cookie").endsWith("; Secure"));
                assertEquals(p, s.getSession().getProtocol());
            }
            assertNotNull(pin.seen);
            assertEquals(-1, pin.seen.getBasicConstraints());
            StringBuilder b = new StringBuilder();
            for (byte x : java.security.MessageDigest.getInstance("SHA-256").digest(pin.seen.getEncoded())) {
                b.append(b.length() > 0 ? ":" : "").append(String.format("%02X", x));
            }
            assertEquals(t.fingerprint, b.toString());
        }
        try (SSLSocket s = tls(new Pin(), "TLSv1.2")) {
            s.startHandshake();
            throw new AssertionError("TLS 1.2 accepted");
        } catch (SSLException refused) {
            // good
        }
        // plain HTTP to the TLS port gets nothing
        try (Socket s = new Socket("127.0.0.1", server.port())) {
            s.getOutputStream().write("GET / HTTP/1.1\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
            assertFalse(new String(all(s.getInputStream()), StandardCharsets.ISO_8859_1).contains("HTTP/1.1"));
        } catch (IOException reset) {
            // fine
        }
        assertArrayEquals(new String[]{"TLSv1.3"}, Tls.protocols(new String[]{"SSLv3", "TLSv1", "TLSv1.1", "TLSv1.2", "TLSv1.3"}));
    }

    @Test public void closeStopsEverything() throws Exception {
        open();
        Socket s = new Socket("127.0.0.1", server.port());
        Thread.sleep(100);
        int port = server.port();
        server.close();
        s.setSoTimeout(2000);
        try {
            assertEquals(-1, s.getInputStream().read());
        } catch (java.net.SocketTimeoutException e) {
            throw e;
        } catch (IOException reset) {
            // fine
        }
        try (Socket again = new Socket("127.0.0.1", port)) {
            throw new AssertionError("still listening");
        } catch (IOException refused) {
            // fine
        }
    }
}
