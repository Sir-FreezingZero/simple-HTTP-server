package io.github.sirfreezingzero.simplehttp.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Plain files, for tests. */
final class DiskStore implements Store {
    final File root;
    long free = Long.MAX_VALUE;

    DiskStore(File root) {
        this.root = root;
    }

    private static Entry entry(File f) {
        return new Entry(f.getName(), f.isDirectory(), f.isDirectory() ? -1 : f.length(), f.lastModified(), f);
    }

    @Override public Entry find(List<String> path) {
        File f = root;
        for (String s : path) f = new File(f, s);
        return f.exists() ? entry(f) : null;
    }

    @Override public List<Entry> list(Entry dir) {
        List<Entry> out = new ArrayList<>();
        for (File f : ((File) dir.id).listFiles()) out.add(entry(f));
        return out;
    }

    @Override public InputStream open(Entry e, long offset) throws IOException {
        FileInputStream in = new FileInputStream((File) e.id);
        in.getChannel().position(offset);
        return in;
    }

    @Override public Entry createFile(Entry dir, String name) throws IOException {
        File f = new File((File) dir.id, name);
        if (!f.createNewFile()) throw new IOException("exists");
        return entry(f);
    }

    @Override public OutputStream write(Entry e) throws IOException {
        return new FileOutputStream((File) e.id);
    }

    @Override public void createDir(Entry dir, String name) throws IOException {
        if (!new File((File) dir.id, name).mkdir()) throw new IOException();
    }

    @Override public void rename(Entry e, String name) throws IOException {
        File f = (File) e.id;
        if (!f.renameTo(new File(f.getParentFile(), name))) throw new IOException();
    }

    @Override public void delete(Entry e) throws IOException {
        File f = (File) e.id;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) delete(entry(k));
        if (!f.delete()) throw new IOException();
    }

    @Override public long freeBytes() {
        return free;
    }
}
