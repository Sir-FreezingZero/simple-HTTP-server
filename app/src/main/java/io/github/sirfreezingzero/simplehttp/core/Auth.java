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
    private static final long SESSION = 12 * 3600_000L, IDLE = 30 * 60_000L, LINK = 60_000L, MAX_LOCK = 15 * 60_000L;
    static final int FREE_TRIES = 5, ALL_TRIES = 30;
    private static final SecureRandom RANDOM = new SecureRandom();

    private static final class Session {
        final String client;
        final long end = System.currentTimeMillis() + SESSION;
        long used = System.currentTimeMillis();

        Session(String client) {
            this.client = client;
        }

        boolean alive() {
            long now = System.currentTimeMillis();
            return client == null || now < end && now - used < IDLE;
        }
    }

    private static final class Fails {
        int count;
        long until, last;
    }

    private final Map<String, Session> sessions = new LinkedHashMap<>();
    private final Map<String, Long> links = new LinkedHashMap<>();
    private final Map<String, Fails> fails = new HashMap<>();
    private int allFails;
    /** Told once when wrong passwords from everyone together pass the limit. Nobody can sign in after that. */
    public volatile Runnable onAttack;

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

    /** @param client the only address that may use it, or null for a page on this phone, which also never idles out */
    synchronized String newSession(String client) {
        sessions.values().removeIf(s -> !s.alive());
        while (sessions.size() >= 200) {
            Iterator<String> i = sessions.keySet().iterator();
            i.next();
            i.remove();
        }
        String t = token();
        sessions.put(t, new Session(client));
        return t;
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

    synchronized boolean isSession(String token, String client) {
        Session s = token == null ? null : sessions.get(token);
        if (s == null || !s.alive() || !java.util.Objects.equals(s.client, client)) return false;
        s.used = System.currentTimeMillis();
        return true;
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

    /** Forgets everything, for a new sharing session. */
    public synchronized void reset() {
        endAll();
        fails.clear();
        allFails = 0;
    }

    /** Password in, session out, or null if it was wrong. One step, so a password change can't fall in between. */
    synchronized String signIn(String client, String given, Options o) throws HttpError {
        return check(client, given, o.password) ? newSession(client) : null;
    }

    /** Link in, session out, or null. */
    synchronized String openLink(String link) {
        return useLink(link) ? newSession(null) : null;
    }

    /** Checks a password. Throws 429 while this client is locked out. */
    synchronized boolean check(String client, String given, String expected) throws HttpError {
        if (allFails >= ALL_TRIES) throw new HttpError(429, "Locked after too many wrong passwords.");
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
        Runnable alarm = onAttack;
        if (++allFails == ALL_TRIES && alarm != null) alarm.run();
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
