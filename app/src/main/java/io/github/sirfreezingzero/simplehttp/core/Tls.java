package io.github.sirfreezingzero.simplehttp.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

/** This device's own certificate: P-256, self-signed, made once and kept encrypted. TLS 1.3 only. */
public final class Tls {
    /** Encrypts the key file, with a key that the file system never sees. */
    public interface Vault {
        byte[] seal(byte[] plain) throws GeneralSecurityException;

        byte[] open(byte[] sealed) throws GeneralSecurityException;
    }

    // Not a secret. PKCS12 wants a password; the Vault is what protects the file.
    private static final char[] PASS = "local".toCharArray();
    private static final String ALIAS = "server";
    private static final long DAY = 86_400_000L;

    public final SSLContext context;
    /** SHA-256 of the certificate, as browsers show it. */
    public final String fingerprint;

    private Tls(SSLContext context, String fingerprint) {
        this.context = context;
        this.fingerprint = fingerprint;
    }

    public static synchronized Tls load(File file, Vault vault) throws IOException, GeneralSecurityException {
        KeyStore ks = null;
        if (file.exists()) {
            try (InputStream in = new FileInputStream(file)) {
                ByteArrayOutputStream sealed = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0; ) sealed.write(buf, 0, n);
                ks = KeyStore.getInstance("PKCS12");
                ks.load(new ByteArrayInputStream(vault.open(sealed.toByteArray())), PASS);
                ((X509Certificate) ks.getCertificate(ALIAS)).checkValidity(new Date(System.currentTimeMillis() + DAY));
            } catch (IOException | GeneralSecurityException | RuntimeException e) {
                ks = null; // damaged or about to expire: make a new one
            }
        }
        if (ks == null) {
            ks = create();
            File tmp = new File(file.getPath() + ".tmp");
            ByteArrayOutputStream plain = new ByteArrayOutputStream();
            ks.store(plain, PASS);
            try (OutputStream out = new FileOutputStream(tmp)) {
                out.write(vault.seal(plain.toByteArray()));
            }
            if (!tmp.renameTo(file)) throw new IOException("Can't save certificate");
        }
        KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        kmf.init(ks, PASS);
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(kmf.getKeyManagers(), null, null);
        return new Tls(ctx, fingerprint(ks.getCertificate(ALIAS)));
    }

    /** TLS 1.3 only: no renegotiation, no old cipher modes, forward secrecy always. */
    static String[] protocols(String[] supported) {
        List<String> out = new ArrayList<>();
        for (String p : supported) if (p.equals("TLSv1.3")) out.add(p);
        return out.toArray(new String[0]);
    }

    private static String fingerprint(Certificate c) throws GeneralSecurityException {
        StringBuilder b = new StringBuilder();
        for (byte x : MessageDigest.getInstance("SHA-256").digest(c.getEncoded())) {
            if (b.length() > 0) b.append(':');
            b.append(String.format(Locale.ROOT, "%02X", x & 0xff));
        }
        return b.toString();
    }

    private static KeyStore create() throws IOException, GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
        KeyPair kp = g.generateKeyPair();
        long now = System.currentTimeMillis();

        byte[] sigAlg = seq(oid(0x2a, 0x86, 0x48, 0xce, 0x3d, 0x04, 0x03, 0x02)); // ecdsa-with-SHA256
        byte[] name = seq(der(0x31, seq(oid(0x55, 0x04, 0x03), der(0x0c, "Simple HTTP Server".getBytes(StandardCharsets.UTF_8)))));
        byte[] san = seq(der(0x82, "simple-http.local".getBytes(StandardCharsets.US_ASCII)));
        byte[] yes = der(0x01, new byte[]{(byte) 0xff});
        byte[] ext = der(0xa3, seq(
                seq(oid(0x55, 0x1d, 0x13), yes, der(0x04, seq())),                                // basicConstraints: not a CA
                seq(oid(0x55, 0x1d, 0x0f), yes, der(0x04, der(0x03, new byte[]{7, (byte) 0x80}))), // digitalSignature
                seq(oid(0x55, 0x1d, 0x25), der(0x04, seq(oid(0x2b, 6, 1, 5, 5, 7, 3, 1)))),        // serverAuth
                seq(oid(0x55, 0x1d, 0x11), der(0x04, san))));
        byte[] serial = new BigInteger(120, new SecureRandom()).setBit(119).toByteArray();
        byte[] tbs = seq(
                der(0xa0, der(0x02, new byte[]{2})), der(0x02, serial), sigAlg, name,
                seq(time(now - DAY), time(now + 730 * DAY)), name, kp.getPublic().getEncoded(), ext);
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(kp.getPrivate());
        s.update(tbs);
        byte[] sig = s.sign(), bits = new byte[sig.length + 1];
        System.arraycopy(sig, 0, bits, 1, sig.length);
        byte[] cert = seq(tbs, sigAlg, der(0x03, bits));

        Certificate c = CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(cert));
        c.verify(kp.getPublic());
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry(ALIAS, kp.getPrivate(), PASS, new Certificate[]{c});
        return ks;
    }

    private static byte[] time(long ms) throws IOException {
        SimpleDateFormat f = new SimpleDateFormat("yyMMddHHmmss'Z'", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return der(0x17, f.format(new Date(ms)).getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] oid(int... b) throws IOException {
        byte[] v = new byte[b.length];
        for (int i = 0; i < b.length; i++) v[i] = (byte) b[i];
        return der(0x06, v);
    }

    private static byte[] seq(byte[]... parts) throws IOException {
        return der(0x30, parts);
    }

    private static byte[] der(int tag, byte[]... parts) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int n = 0;
        for (byte[] p : parts) n += p.length;
        o.write(tag);
        if (n < 128) o.write(n);
        else if (n < 256) {
            o.write(0x81);
            o.write(n);
        } else {
            o.write(0x82);
            o.write(n >> 8);
            o.write(n);
        }
        for (byte[] p : parts) o.write(p);
        return o.toByteArray();
    }
}
