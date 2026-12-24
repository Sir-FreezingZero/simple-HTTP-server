package io.github.sirfreezingzero.simplehttp.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Sessions, one-time links and the lockout on wrong passwords. */
public final class Auth {
    private static final long SESSION = 12 * 3600_000L, LINK = 60_000L, MAX_LOCK = 15 * 60_000L;
    private static final int FREE_TRIES = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final class Fails {
        int count;
        long until, last;
    }

    private final Map<String, Long> sessions = new LinkedHashMap<>();
    private final Map<String, Long> links = new LinkedHashMap<>();
    private final Map<String, Fails> fails = new HashMap<>();

    /** A readable password: no look-alike characters, about 59 bits. */
    public static String newPassword() {
        String set = "abcdefghjkmnpqrstuvwxyz23456789";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 12; i++) b.append(set.charAt(RANDOM.nextInt(set.length())));
        return b.toString();
    }

    static String token() {
        byte[] b = new byte[24];
        RANDOM.nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    synchronized String newSession() {
        return put(sessions, SESSION);
    }

    /** A token that opens one session, once, within a minute. */
    public synchronized String newLink() {
        return put(links, LINK);
    }

    private static String put(Map<String, Long> map, long life) {
        long now = System.currentTimeMillis();
        for (Iterator<Long> i = map.values().iterator(); i.hasNext(); ) if (i.next() < now) i.remove();
        while (map.size() >= 200) {
            Iterator<String> i = map.keySet().iterator();
            i.next();
            i.remove();
        }
        String t = token();
        map.put(t, now + life);
        return t;
    }

    synchronized boolean isSession(String token) {
        Long until = token == null ? null : sessions.get(token);
        return until != null && until > System.currentTimeMillis();
    }

    synchronized boolean useLink(String token) {
        Long until = token == null ? null : links.remove(token);
        return until != null && until > System.currentTimeMillis();
    }

    synchronized void end(String token) {
        sessions.remove(token);
    }

    public synchronized void endAll() {
        sessions.clear();
        links.clear();
    }

    /** Checks a password. Throws 429 while this client is locked out. */
    synchronized boolean check(String client, String given, String expected) throws HttpError {
        long now = System.currentTimeMillis();
        Fails f = fails.get(client);
        if (f != null && f.until > now) {
            throw new HttpError(429, "Too many wrong passwords. Try again in " + ((f.until - now) / 1000 + 1) + " s.");
        }
        if (!expected.isEmpty() && MessageDigest.isEqual(hash(given), hash(expected))) {
            fails.remove(client);
            return true;
        }
        if (f == null) {
            if (fails.size() > 1000) fails.values().removeIf(x -> now - x.last > MAX_LOCK);
            fails.put(client, f = new Fails());
        }
        f.last = now;
        if (++f.count >= FREE_TRIES) f.until = now + Math.min(MAX_LOCK, 30_000L << Math.min(5, f.count - FREE_TRIES));
        return false;
    }

    private static byte[] hash(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
