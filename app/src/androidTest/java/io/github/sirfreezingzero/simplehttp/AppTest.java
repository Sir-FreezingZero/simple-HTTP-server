package io.github.sirfreezingzero.simplehttp;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.DocumentsContract;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.StaleObjectException;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/** Walks through the app on a real Android system: pick a folder, share it, use it, run a page. */
@RunWith(AndroidJUnit4.class)
public class AppTest {
    private static final String DIR = "/sdcard/Download/site";
    private final UiDevice device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();

    private String shell(String cmd) throws Exception {
        return device.executeShellCommand(cmd);
    }

    private void write(String path, String text) throws Exception {
        // executeShellCommand has no redirection, so pass the text through base64 and sh.
        java.io.File f = new java.io.File(app.getExternalFilesDir(null), "tmp");
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
            o.write(text.getBytes("UTF-8"));
        }
        shell("cp " + f.getPath() + " " + path);
    }

    private void shot(String name) throws Exception {
        device.waitForIdle();
        SystemClock.sleep(600);
        shell("screencap -p /sdcard/Download/shots/" + name + ".png");
    }

    private UiObject2 see(BySelector s) throws Exception {
        UiObject2 o = null;
        for (int i = 0; i < 8 && o == null; i++) {
            o = device.wait(Until.findObject(s), 3000);
            UiObject2 hung = device.findObject(By.text("Wait")); // the emulator's launcher, when slow
            if (o == null && hung != null) hung.click();
        }
        if (o == null) shot("failed");
        assertNotNull("not on screen: " + s, o);
        return o;
    }

    private static BySelector words(String regex) {
        return By.text(Pattern.compile(regex, Pattern.CASE_INSENSITIVE));
    }

    /** Drives the system folder picker, which differs between Android versions. */
    private void pickSiteFolder() throws Exception {
        long end = SystemClock.uptimeMillis() + 90_000;
        boolean chosen = false;
        while (SystemClock.uptimeMillis() < end) {
            device.waitForIdle();
            SystemClock.sleep(1500);
            try {
                if (chosen && device.hasObject(By.pkg(app.getPackageName()).depth(0))) return;
                UiObject2 next = device.findObject(words("allow"));
                if (next == null && device.hasObject(By.text("index.html"))) {
                    next = device.findObject(words("use this folder|allow access to.*"));
                    chosen |= next != null;
                } else if (next == null) {
                    for (BySelector s : new BySelector[]{By.text("site"), By.text("Download"),
                            By.text(Pattern.compile("(sdk_|Android SDK).*")), By.text("Downloads"), By.desc("Show roots")}) {
                        if (next == null) next = device.findObject(s);
                    }
                }
                if (next != null) next.click();
            } catch (StaleObjectException moved) {
                // the screen changed under us; look again
            }
        }
        shot("failed");
        throw new AssertionError("couldn't pick the folder");
    }

    private static String read(java.io.File f) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.ISO_8859_1);
    }

    /** Trusts exactly the certificate whose fingerprint the app shows. */
    private static SSLContext trusting() throws Exception {
        SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, new TrustManager[]{new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] x, String a) {}

            @Override public void checkServerTrusted(X509Certificate[] x, String a) throws java.security.cert.CertificateException {
                try {
                    StringBuilder b = new StringBuilder();
                    for (byte v : MessageDigest.getInstance("SHA-256").digest(x[0].getEncoded())) b.append(b.length() > 0 ? ":" : "").append(String.format("%02X", v));
                    if (!b.toString().equals(ServerService.fingerprint)) throw new java.security.cert.CertificateException("not the certificate shown");
                } catch (java.security.NoSuchAlgorithmException e) {
                    throw new java.security.cert.CertificateException(e);
                }
            }

            @Override public X509Certificate[] getAcceptedIssuers() {
                return new X509Certificate[0];
            }
        }}, null);
        return c;
    }

    private HttpsURLConnection ask(String method, String path, String password) throws Exception {
        HttpsURLConnection h = (HttpsURLConnection) new URL(ServerService.url + path).openConnection();
        h.setSSLSocketFactory(trusting().getSocketFactory());
        h.setHostnameVerifier((n, s) -> true);
        h.setRequestMethod(method);
        if (password != null) h.setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString((":" + password).getBytes()));
        return h;
    }

    private static String body(HttpsURLConnection h) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (InputStream in = h.getInputStream()) {
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        return o.toString("UTF-8");
    }

    @Test public void everything() throws Exception {
        shell("settings put global hide_error_dialogs 1"); // a slow emulator's launcher is not our problem
        shell("mkdir -p " + DIR + "/css /sdcard/Download/shots");
        write(DIR + "/index.html", "<!doctype html><meta name=viewport content='width=device-width'><title>static</title><link rel=stylesheet href=/css/s.css><h1>Hello from a folder</h1><p id=p>script did not run</p><script src=app.js></script>");
        write(DIR + "/css/s.css", "body{font-family:sans-serif;background:#dff5ea}");
        write(DIR + "/app.js", "document.title='Title from script';p.textContent='Styles and script loaded over '+location.protocol;fetch('css/s.css').then(r=>r.text()).then(t=>p.textContent+=', fetch works ('+t.length+' bytes)')");
        if (android.os.Build.VERSION.SDK_INT >= 33) shell("pm grant " + app.getPackageName() + " android.permission.POST_NOTIFICATIONS");

        // --- the three tabs
        app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        see(By.text("Open file"));
        shot("1-web-empty");

        // --- File Sharing
        see(By.text("File Sharing")).click();
        see(By.text("Not sharing"));
        shot("2-share-off");
        see(By.text("Start")).click(); // no folder yet, so this asks for one
        pickSiteFolder();
        see(By.textContains("Internal storage/Download/site"));
        see(By.text("Start")).click();
        see(By.text("Sharing"));
        shot("3-share-on");

        String pw = new Prefs(app).password();
        assertEquals(401, ask("GET", "/", null).getResponseCode());
        assertEquals(401, ask("GET", "/index.html", "wrong password").getResponseCode());
        String list = body(ask("GET", "/", pw));
        assertTrue(list, list.contains("index.html") && list.contains("css"));
        assertTrue(body(ask("GET", "/css/s.css", pw)).startsWith("body{"));
        assertEquals(404, ask("GET", "/missing.txt", pw).getResponseCode());
        assertEquals(404, ask("GET", "/css/missing/x.txt", pw).getResponseCode());
        assertEquals(400, ask("GET", "/..%2fshots/1-web-empty.png", pw).getResponseCode());
        HttpsURLConnection part = ask("GET", "/css/s.css", pw);
        part.setRequestProperty("Range", "bytes=5-15");
        assertEquals(206, part.getResponseCode());
        assertEquals("font-family", body(part));
        assertEquals(403, put("/new.txt", pw, "hi"));

        // Old TLS is refused, and nothing secret is stored readable.
        try (javax.net.ssl.SSLSocket old = (javax.net.ssl.SSLSocket) trusting().getSocketFactory().createSocket(Uri.parse(ServerService.url).getHost(), Uri.parse(ServerService.url).getPort())) {
            old.setEnabledProtocols(new String[]{"TLSv1.2"});
            old.startHandshake();
            throw new AssertionError("TLS 1.2 accepted");
        } catch (javax.net.ssl.SSLException refused) {
            // good
        }
        assertFalse(read(new java.io.File(app.getDataDir(), "shared_prefs/settings.xml")).contains(pw));
        String key = read(new java.io.File(app.getFilesDir(), "identity.bin"));
        assertTrue(key.length() > 200 && !key.contains("Simple HTTP Server"));

        see(By.text("Add files")).click();
        SystemClock.sleep(500);
        assertEquals(201, put("/new.txt", pw, "hi"));
        assertEquals("hi", shell("cat " + DIR + "/new.txt").trim());
        assertEquals(201, put("/new.txt", pw, "second"));
        assertEquals("second", body(ask("GET", "/new%20(1).txt", pw)));
        assertEquals(403, ask("DELETE", "/new.txt", pw).getResponseCode());
        see(By.text("Rename and delete")).click();
        SystemClock.sleep(500);
        assertEquals(204, ask("DELETE", "/new.txt", pw).getResponseCode());
        assertFalse(shell("ls " + DIR).contains("new.txt\n"));

        see(By.text("QR code")).click();
        see(words("close")); // dialogs may show it in capitals
        shot("4-qr");
        see(words("close")).click();
        see(By.text("Log")).click();
        see(By.textContains("DELETE /new.txt"));
        shot("5-log");
        see(By.text("File Sharing")).click();
        String url = ServerService.url;
        see(By.text("Stop")).click();
        see(By.text("Not sharing"));
        SystemClock.sleep(500);
        try {
            new java.net.Socket(Uri.parse(url).getHost(), Uri.parse(url).getPort()).close();
            throw new AssertionError("still listening");
        } catch (java.net.ConnectException stopped) {
            // good
        }

        // --- Web Serve: a page opened from a file manager, first without its folder
        see(By.text("Web Serve")).click();
        Uri tree = new Prefs(app).shareFolder();
        Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree) + "/index.html");
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(doc, "text/html").setPackage(app.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        app.startActivity(view);
        see(By.text("Allow folder"));
        shot("6-page-alone");
        see(By.text("Allow folder")).click();
        pickSiteFolder();
        see(By.text("Title from script"));
        see(By.textContains("fetch works (47 bytes)"));
        shot("7-page-with-folder");
        see(By.text("Close")).click();
        see(By.text("Site folders"));
        shot("8-web-site");
        see(By.textContains("Internal storage/Download/site")).click();
        see(By.text("Title from script"));

        see(By.text("Console")); // no errors counted

        // --- the same page in another browser: stays up on its own, but only for the one-time link
        see(By.text("Browser")).click();
        for (int i = 0; i < 20 && ServerService.kept() == null; i++) SystemClock.sleep(250);
        Uri kept = Uri.parse(ServerService.kept().origin());
        SystemClock.sleep(3000);
        home();
        see(By.text("Open in your browser"));
        shot("a-web-live");
        for (String at : new String[]{"127.0.0.1", "::1"}) {
            assertEquals("403", status(at, kept.getPort(), kept.getAuthority()));
            assertEquals("421", status(at, kept.getPort(), "127.0.0.1:" + kept.getPort()));
        }
        see(By.text("Stop")).click();
        assertTrue(device.wait(Until.gone(By.text("Open in your browser")), 5000));

        // --- a page can't reach the internet unasked
        write(DIR + "/net.html", "<title>net</title><h1>Needs the internet</h1><script src=https://example.com/x.js></script>");
        page(tree, "net.html");
        see(By.text("Allow once"));
        shot("b-page-offline");
        see(By.text("Close")).click();

        // --- even with the internet allowed, a page can't reach other apps' servers on this phone
        new Prefs(app).set(Prefs.INTERNET, true);
        try (java.net.ServerSocket other = new java.net.ServerSocket(0, 5, java.net.InetAddress.getByName("127.0.0.1"))) {
            String to = "http://127.0.0.1:" + other.getLocalPort() + "/";
            write(DIR + "/w.js", "fetch('" + to + "w',{mode:'no-cors'}).then(()=>postMessage(1),()=>postMessage(1))");
            write(DIR + "/probe.html", "<title>probe</title><img src=" + to + "i><iframe src=" + to + "f></iframe><script>fetch('" + to
                    + "x',{mode:'no-cors'}).catch(()=>0).then(()=>{const w=new Worker('w.js');w.onmessage=w.onerror=()=>setTimeout(()=>document.title='probe done',1000)})</script>");
            page(tree, "probe.html");
            see(By.text("probe done"));
            other.setSoTimeout(1000);
            try {
                java.net.Socket got = other.accept();
                byte[] head = new byte[200];
                int n = got.getInputStream().read(head);
                throw new AssertionError("page reached another server: " + new String(head, 0, Math.max(0, n)));
            } catch (java.net.SocketTimeoutException nothing) {
                // good
            }
        }
        new Prefs(app).set(Prefs.INTERNET, false);
        see(By.text("Close")).click();
        home();

        // --- dark theme
        see(By.text("File Sharing")).click();
        see(By.desc("Theme")).click();
        see(By.text("Same as phone"));
        shot("c-theme");
        see(By.text("Dark")).click();
        SystemClock.sleep(1500);
        see(By.text("Start")).click();
        see(By.text("Sharing")); // the recreated screen must still follow the server
        shot("d-dark-live");
        see(By.text("Show")).click();
        see(By.text(pw));
        shot("e-password-must-be-black"); // Android blanks protected screens
        see(By.text("Log")).click();
        see(By.text("File Sharing")).click();
        see(By.text("Show")); // hidden again after leaving the tab
        see(By.text("Log")).click();
        shot("f-dark-log");
        see(By.text("Web Serve")).click();
        shot("g-dark-web");
        see(By.text("File Sharing")).click();
        see(By.text("Stop")).click();
        see(By.text("Not sharing"));
        shot("h-dark-off");
        // --- sharing ends when the network does
        see(By.text("File Sharing")).click();
        see(By.text("Start")).click();
        see(By.text("Sharing"));
        shell("svc wifi disable");
        see(By.textStartsWith("Stopped: the network"));
        SystemClock.sleep(6000); // let mobile data take over
        assertTrue("offered mobile data", Net.list(app).isEmpty());
        see(By.text("Start")).click();
        see(By.textStartsWith("Connect to Wi-Fi"));
        assertEquals(ServerService.OFF, ServerService.state);
        shell("svc wifi enable");

        new Prefs(app).setTheme(0);
    }

    private void home() {
        app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private void page(Uri tree, String name) {
        Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree) + "/" + name);
        app.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(doc, "text/html").setPackage(app.getPackageName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private static String status(String address, int port, String host) throws Exception {
        try (java.net.Socket s = new java.net.Socket(java.net.InetAddress.getByName(address), port)) {
            s.getOutputStream().write(("GET /index.html HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n").getBytes());
            byte[] b = new byte[12];
            new java.io.DataInputStream(s.getInputStream()).readFully(b);
            return new String(b, 9, 3);
        }
    }

    private int put(String path, String pw, String text) throws Exception {
        HttpsURLConnection h = ask("PUT", path, pw);
        h.setDoOutput(true);
        h.setFixedLengthStreamingMode(text.length());
        h.getOutputStream().write(text.getBytes());
        return h.getResponseCode();
    }
}
