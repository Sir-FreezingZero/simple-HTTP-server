package io.github.sirfreezingzero.simplehttp.core;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class Mime {
    private static final Map<String, String> TYPES = new HashMap<>();

    static {
        String[] t = {
                "html", "text/html", "htm", "text/html", "xhtml", "application/xhtml+xml", "xht", "application/xhtml+xml",
                "css", "text/css", "js", "text/javascript", "mjs", "text/javascript", "json", "application/json",
                "map", "application/json", "webmanifest", "application/manifest+json", "wasm", "application/wasm",
                "xml", "text/xml", "svg", "image/svg+xml", "txt", "text/plain", "md", "text/plain", "log", "text/plain",
                "csv", "text/csv", "vtt", "text/vtt", "png", "image/png", "jpg", "image/jpeg", "jpeg", "image/jpeg",
                "gif", "image/gif", "webp", "image/webp", "avif", "image/avif", "heic", "image/heic", "bmp", "image/bmp",
                "ico", "image/x-icon", "mp3", "audio/mpeg", "m4a", "audio/mp4", "aac", "audio/aac", "ogg", "audio/ogg",
                "opus", "audio/ogg", "oga", "audio/ogg", "flac", "audio/flac", "wav", "audio/wav", "mp4", "video/mp4",
                "m4v", "video/mp4", "webm", "video/webm", "mkv", "video/x-matroska", "mov", "video/quicktime",
                "3gp", "video/3gpp", "pdf", "application/pdf", "zip", "application/zip", "gz", "application/gzip",
                "apk", "application/vnd.android.package-archive", "epub", "application/epub+zip",
                "woff", "font/woff", "woff2", "font/woff2", "ttf", "font/ttf", "otf", "font/otf",
                "glb", "model/gltf-binary", "gltf", "model/gltf+json"};
        for (int i = 0; i < t.length; i += 2) TYPES.put(t[i], t[i + 1]);
    }

    private Mime() {}

    public static String of(String name) {
        int dot = name.lastIndexOf('.');
        String t = dot < 0 ? null : TYPES.get(name.substring(dot + 1).toLowerCase(Locale.ROOT));
        return t == null ? "application/octet-stream" : t;
    }

    /** Types a browser may run as a document with scripts. */
    static boolean isActive(String type) {
        return type.equals("text/html") || type.endsWith("xml");
    }
}
