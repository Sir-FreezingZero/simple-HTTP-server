package io.github.sirfreezingzero.simplehttp;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.os.StatFs;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import io.github.sirfreezingzero.simplehttp.core.Store;

import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** A folder the user picked. Android itself enforces that nothing outside it can be reached. */
final class SafStore implements Store {
    private static final String STORAGE = "com.android.externalstorage.documents";
    private static final String[] COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    private final ContentResolver resolver;
    private final Uri tree;
    private final String rootId;

    SafStore(ContentResolver resolver, Uri tree) {
        this.resolver = resolver;
        this.tree = tree;
        this.rootId = DocumentsContract.getTreeDocumentId(tree);
    }

    private Uri uri(Object id) {
        return DocumentsContract.buildDocumentUriUsingTree(tree, (String) id);
    }

    private List<Entry> query(Uri uri) {
        List<Entry> out = new ArrayList<>();
        try (Cursor c = resolver.query(uri, COLUMNS, null, null, null)) {
            if (c == null) return null; // how a provider reports a missing file
            while (c.moveToNext()) {
                String name = c.getString(1);
                if (name == null) continue;
                boolean dir = Document.MIME_TYPE_DIR.equals(c.getString(2));
                out.add(new Entry(name, dir, dir || c.isNull(3) ? -1 : c.getLong(3), c.isNull(4) ? 0 : c.getLong(4), c.getString(0)));
            }
        }
        return out;
    }

    private Entry one(String id) {
        List<Entry> l = query(uri(id));
        return l == null || l.isEmpty() ? null : l.get(0);
    }

    @Override public Entry find(List<String> path) throws IOException {
        if (path.isEmpty()) return one(rootId);
        if (STORAGE.equals(tree.getAuthority())) {
            // Ids here are paths, so there's no need to list every folder on the way.
            StringBuilder id = new StringBuilder(rootId);
            for (String s : path) {
                if (id.charAt(id.length() - 1) != ':') id.append('/');
                id.append(s);
            }
            try {
                return one(id.toString());
            } catch (IllegalArgumentException | SecurityException e) {
                return null; // how this provider says "no such file"
            }
        }
        Entry at = one(rootId);
        for (String s : path) {
            if (at == null || !at.dir) return null;
            Entry next = null;
            for (Entry e : list(at)) if (e.name.equals(s)) next = e;
            at = next;
        }
        return at;
    }

    @Override public List<Entry> list(Entry dir) throws IOException {
        List<Entry> l = query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, (String) dir.id));
        if (l == null) throw new IOException("can't list folder");
        return l;
    }

    @Override public InputStream open(Entry file, long offset) throws IOException {
        return open(resolver, uri(file.id), offset);
    }

    static InputStream open(ContentResolver resolver, Uri uri, long offset) throws IOException {
        ParcelFileDescriptor fd = resolver.openFileDescriptor(uri, "r");
        if (fd == null) throw new IOException("can't open");
        FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(fd);
        if (offset == 0) return in;
        try {
            in.getChannel().position(offset);
        } catch (IOException notSeekable) {
            for (long left = offset; left > 0; ) {
                long n = in.skip(left);
                if (n <= 0) {
                    if (in.read() < 0) {
                        in.close();
                        throw new EOFException();
                    }
                    n = 1;
                }
                left -= n;
            }
        }
        return in;
    }

    @Override public Entry createFile(Entry dir, String name) throws IOException {
        // A generic type stops Android from adding an extension of its own.
        return create(dir, "application/octet-stream", name);
    }

    private Entry create(Entry dir, String type, String name) throws IOException {
        Uri made = DocumentsContract.createDocument(resolver, uri(dir.id), type, name);
        Entry e = made == null ? null : one(DocumentsContract.getDocumentId(made));
        if (e == null) throw new IOException("can't create");
        return e;
    }

    @Override public OutputStream write(Entry file) throws IOException {
        OutputStream out = resolver.openOutputStream(uri(file.id), "w");
        if (out == null) throw new IOException("can't write");
        return out;
    }

    @Override public void createDir(Entry dir, String name) throws IOException {
        create(dir, Document.MIME_TYPE_DIR, name);
    }

    @Override public void rename(Entry entry, String name) throws IOException {
        DocumentsContract.renameDocument(resolver, uri(entry.id), name);
    }

    @Override public void delete(Entry entry) throws IOException {
        if (!DocumentsContract.deleteDocument(resolver, uri(entry.id))) throw new IOException("can't delete");
    }

    @Override public long freeBytes() {
        if (!STORAGE.equals(tree.getAuthority()) || !rootId.startsWith("primary:")) return Long.MAX_VALUE;
        return new StatFs(Environment.getDataDirectory().getPath()).getAvailableBytes();
    }

    /** Path inside shared storage, such as "Download/site", or null if the provider doesn't say. */
    static String path(Uri tree) {
        String id = DocumentsContract.getTreeDocumentId(tree);
        if (STORAGE.equals(tree.getAuthority())) return id.substring(id.indexOf(':') + 1);
        String raw = "raw:/storage/emulated/0/"; // Android's Downloads provider
        return id.startsWith(raw) ? id.substring(raw.length()) : null;
    }

    /** A readable place for a picked folder, such as "Internal storage/Download/site". */
    static String label(ContentResolver r, Uri tree) {
        String path = path(tree), id = DocumentsContract.getTreeDocumentId(tree);
        if (path == null) {
            try {
                Entry e = new SafStore(r, tree).one(id);
                return e == null ? "Unavailable folder" : e.name;
            } catch (RuntimeException e) {
                return "Unavailable folder";
            }
        }
        boolean card = STORAGE.equals(tree.getAuthority()) && !id.startsWith("primary:");
        return (card ? "SD card" : "Internal storage") + (path.isEmpty() ? "" : "/" + path);
    }

    static String name(ContentResolver r, Uri tree) {
        String l = label(r, tree);
        return l.substring(l.lastIndexOf('/') + 1);
    }
}
