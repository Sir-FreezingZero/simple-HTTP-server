package io.github.sirfreezingzero.simplehttp.core;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Decoding, validation and escaping of names, paths and queries. */
public final class Names {
    private Names() {}

    /** Splits and decodes a URL path. Rejects anything that could step outside the root. */
    static List<String> parsePath(String raw) throws HttpError {
        List<String> out = new ArrayList<>();
        for (String part : raw.split("/")) {
            if (part.isEmpty()) continue;
            String name = decode(part, false);
            if (!isSafe(name)) throw new HttpError(400, "Bad path");
            out.add(name);
        }
        if (out.size() > 64) throw new HttpError(400, "Path too deep");
        return out;
    }

    static Map<String, String> parseQuery(String raw) throws HttpError {
        Map<String, String> out = new LinkedHashMap<>();
        for (String part : raw.split("&")) {
            if (part.isEmpty()) continue;
            int eq = part.indexOf('=');
            String k = eq < 0 ? part : part.substring(0, eq);
            out.put(decode(k, true), eq < 0 ? "" : decode(part.substring(eq + 1), true));
        }
        return out;
    }

    /** True if the string is one plain path segment. */
    static boolean isSafe(String name) {
        if (name.isEmpty() || name.equals(".") || name.equals("..")) return false;
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '/' || c == '\\' || c < 0x20 || c >= 0x7f && c < 0xa0) return false;
        }
        return true;
    }

    /** Invisible characters that reorder text, used to make "photo_gpj.exe" look like "photo_exe.jpg". */
    private static boolean isTrick(char c) {
        return c >= 0x202a && c <= 0x202e || c >= 0x2066 && c <= 0x2069 || c == 0x200e || c == 0x200f || c == 0x061c;
    }

    /** Checks a name a client wants to create. */
    static String checkNew(String name, boolean allowHidden) throws HttpError {
        if (name == null) throw new HttpError(400, "Missing name");
        String n = name.trim();
        if (!isSafe(n) || n.getBytes(StandardCharsets.UTF_8).length > 240) throw new HttpError(400, "Bad name");
        for (int i = 0; i < n.length(); i++) {
            if (isTrick(n.charAt(i))) throw new HttpError(400, "Name has hidden characters");
            if (":*?\"<>|".indexOf(n.charAt(i)) >= 0) throw new HttpError(400, "Name has a character Android can't store");
        }
        if (n.startsWith(".") && !allowHidden) throw new HttpError(400, "Hidden names are not allowed");
        return n;
    }

    static String decode(String s, boolean plus) throws HttpError {
        ByteArrayOutputStream b = new ByteArrayOutputStream(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '%') {
                int hi = i + 2 < s.length() ? Character.digit(s.charAt(i + 1), 16) : -1;
                int lo = i + 2 < s.length() ? Character.digit(s.charAt(i + 2), 16) : -1;
                if (hi < 0 || lo < 0) throw new HttpError(400, "Bad escape");
                b.write(hi << 4 | lo);
                i += 2;
            } else if (c == '+' && plus) {
                b.write(' ');
            } else {
                b.write(c); // request line was read as Latin-1, so this is the raw byte
            }
        }
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b.toByteArray())).toString();
        } catch (CharacterCodingException e) {
            throw new HttpError(400, "Bad encoding");
        }
    }

    public static String encode(String s) {
        StringBuilder b = new StringBuilder();
        for (byte x : s.getBytes(StandardCharsets.UTF_8)) {
            int c = x & 0xff;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || "-._~".indexOf(c) >= 0) {
                b.append((char) c);
            } else {
                b.append('%').append(Character.toUpperCase(Character.forDigit(c >> 4, 16)))
                        .append(Character.toUpperCase(Character.forDigit(c & 15, 16)));
            }
        }
        return b.toString();
    }

    public static String href(List<String> path, boolean dir) {
        StringBuilder b = new StringBuilder("/");
        for (int i = 0; i < path.size(); i++) {
            b.append(encode(path.get(i)));
            if (i < path.size() - 1 || dir) b.append('/');
        }
        return b.toString();
    }

    static String html(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&#39;"); break;
                default: b.append(isTrick(c) ? '\ufffd' : c);
            }
        }
        return b.toString();
    }

    public static String size(long n) {
        if (n < 0) return "–";
        if (n < 1024) return n + " B";
        double v = n;
        String[] u = {"KB", "MB", "GB", "TB"};
        int i = -1;
        do {
            v /= 1024;
            i++;
        } while (v >= 1024 && i < u.length - 1);
        return String.format(java.util.Locale.ROOT, v < 10 ? "%.1f %s" : "%.0f %s", v, u[i]);
    }
}
