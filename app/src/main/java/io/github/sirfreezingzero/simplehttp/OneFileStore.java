package io.github.sirfreezingzero.simplehttp;

import android.content.ContentResolver;
import android.net.Uri;

import io.github.sirfreezingzero.simplehttp.core.Store;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.List;

/** A folder holding only the page that was opened, for when its real folder isn't available. */
final class OneFileStore implements Store {
    private final ContentResolver resolver;
    private final Uri uri;
    private final Entry root = new Entry("", true, -1, 0, null), file;

    OneFileStore(ContentResolver resolver, Uri uri, String name) {
        this.resolver = resolver;
        this.uri = uri;
        this.file = new Entry(name, false, -1, 0, null);
    }

    @Override public Entry find(List<String> path) {
        return path.isEmpty() ? root : path.size() == 1 && path.get(0).equals(file.name) ? file : null;
    }

    @Override public List<Entry> list(Entry dir) {
        return Collections.singletonList(file);
    }

    @Override public InputStream open(Entry e, long offset) throws IOException {
        return SafStore.open(resolver, uri, offset);
    }

    @Override public Entry createFile(Entry dir, String name) throws IOException {
        throw new IOException("read-only");
    }

    @Override public OutputStream write(Entry e) throws IOException {
        throw new IOException("read-only");
    }

    @Override public void createDir(Entry dir, String name) throws IOException {
        throw new IOException("read-only");
    }

    @Override public void rename(Entry e, String name) throws IOException {
        throw new IOException("read-only");
    }

    @Override public void delete(Entry e) throws IOException {
        throw new IOException("read-only");
    }

    @Override public long freeBytes() {
        return 0;
    }
}
