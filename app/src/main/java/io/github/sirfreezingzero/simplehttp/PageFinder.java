package io.github.sirfreezingzero.simplehttp;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;

import io.github.sirfreezingzero.simplehttp.core.Store;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * File managers hand over one file, not its folder. This finds the same file inside a folder the
 * user has already allowed, so its styles, scripts and images load too.
 */
final class PageFinder {
    static final class Place {
        final Uri tree;
        final List<String> path;

        Place(Uri tree, List<String> path) {
            this.tree = tree;
            this.path = path;
        }
    }

    private PageFinder() {}

    static String name(ContentResolver r, Uri uri) {
        String n = null;
        try (Cursor c = r.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) n = c.getString(0);
        } catch (RuntimeException ignored) {
            // some file managers don't answer; the address usually still has the name
        }
        if (n == null) n = uri.getLastPathSegment();
        if (n == null) n = "";
        n = n.substring(n.lastIndexOf('/') + 1);
        String low = n.toLowerCase(java.util.Locale.ROOT);
        return low.matches("[^\\\\\\p{Cntrl}]+\\.(html?|xht(ml)?)") ? n : "page.html";
    }

    static Place find(ContentResolver r, Uri file, List<Uri> trees) {
        String name = name(r, file);
        // Providers write the path in different ways, sometimes escaped twice.
        String path = "/" + Uri.decode(String.valueOf(file.getPath())).replace(':', '/');
        for (Uri tree : trees) {
            String id = DocumentsContract.getTreeDocumentId(tree);
            String folder = "/" + id.substring(id.indexOf(':') + 1) + "/";
            int at = folder.equals("//") ? -1 : path.lastIndexOf(folder);
            if (at < 0) continue;
            List<String> rest = new ArrayList<>(Arrays.asList(path.substring(at + folder.length()).split("/")));
            if (rest.contains("..") || rest.contains(".") || rest.contains("")) continue;
            Place p = check(r, file, tree, rest);
            if (p != null) return p;
        }
        for (Uri tree : trees) {
            try {
                Place p = search(r, file, name, tree);
                if (p != null) return p;
            } catch (IOException | RuntimeException ignored) {
                // folder was removed or its permission is gone
            }
        }
        return null;
    }

    private static Place check(ContentResolver r, Uri file, Uri tree, List<String> path) {
        try {
            SafStore s = new SafStore(r, tree);
            Store.Entry e = s.find(path);
            if (e != null && !e.dir && same(r, file, s, e)) return new Place(tree, path);
        } catch (IOException | RuntimeException ignored) {
            // treat as not there
        }
        return null;
    }

    /** Looks for a file with the same name and bytes, a few levels down. */
    private static Place search(ContentResolver r, Uri file, String name, Uri tree) throws IOException {
        SafStore s = new SafStore(r, tree);
        ArrayDeque<List<String>> todo = new ArrayDeque<>();
        todo.add(Collections.emptyList());
        int folders = 0;
        while (!todo.isEmpty() && folders++ < 200) {
            List<String> at = todo.poll();
            Store.Entry dir = s.find(at);
            if (dir == null || !dir.dir) continue;
            for (Store.Entry e : s.list(dir)) {
                List<String> p = new ArrayList<>(at);
                p.add(e.name);
                if (e.dir && p.size() < 5 && !e.name.startsWith(".")) todo.add(p);
                else if (!e.dir && e.name.equals(name) && same(r, file, s, e)) return new Place(tree, p);
            }
        }
        return null;
    }

    private static boolean same(ContentResolver r, Uri file, SafStore s, Store.Entry e) throws IOException {
        try (InputStream a = new BufferedInputStream(SafStore.open(r, file, 0)); InputStream b = new BufferedInputStream(s.open(e, 0))) {
            for (int x; (x = a.read()) == b.read(); ) if (x < 0) return true;
            return false;
        }
    }
}
