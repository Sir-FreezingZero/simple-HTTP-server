package io.github.sirfreezingzero.simplehttp.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** A folder tree the server may read. Paths are lists of already-validated names, never raw strings. */
public interface Store {
    final class Entry {
        public final String name;
        public final boolean dir;
        /** Bytes, or -1 if unknown. */
        public final long size;
        /** Epoch millis, or 0 if unknown. */
        public final long modified;
        /** Implementation-specific handle. */
        public final Object id;

        public Entry(String name, boolean dir, long size, long modified, Object id) {
            this.name = name;
            this.dir = dir;
            this.size = size;
            this.modified = modified;
            this.id = id;
        }
    }

    /** Returns the entry, or null if it does not exist. An empty path is the root. */
    Entry find(List<String> path) throws IOException;

    List<Entry> list(Entry dir) throws IOException;

    InputStream open(Entry file, long offset) throws IOException;

    /** Creates a new, empty file. Must never replace an existing one. */
    Entry createFile(Entry dir, String name) throws IOException;

    OutputStream write(Entry file) throws IOException;

    void createDir(Entry dir, String name) throws IOException;

    void rename(Entry entry, String name) throws IOException;

    void delete(Entry entry) throws IOException;

    /** Bytes that may still be written, or Long.MAX_VALUE if unknown. */
    long freeBytes();
}
