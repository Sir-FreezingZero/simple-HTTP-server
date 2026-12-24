package io.github.sirfreezingzero.simplehttp.core;

/** What a running site allows. Fields can change while it runs. */
public final class Options {
    /** Local page session: opened by one-time link, never by password. */
    public boolean local;
    /** Always needed. An empty one never matches, so forgetting to set it locks everyone out. */
    public volatile String password = "";
    /** Add files and folders. */
    public volatile boolean upload;
    /** Rename and delete. */
    public volatile boolean modify;
    /** Show index.html and run pages. Turns off upload and modify. */
    public volatile boolean website;
    public volatile boolean hidden;
    /** Content-Security-Policy for everything a page session sends, or null. */
    public volatile String pagePolicy;
    public volatile String title = "Files";

    boolean canUpload() {
        return upload && !website && !local;
    }

    boolean canModify() {
        return modify && !website && !local;
    }

    boolean runsPages() {
        return website || local;
    }
}
