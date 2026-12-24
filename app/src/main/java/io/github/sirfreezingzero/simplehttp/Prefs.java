package io.github.sirfreezingzero.simplehttp;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Base64;

import io.github.sirfreezingzero.simplehttp.core.Auth;
import io.github.sirfreezingzero.simplehttp.core.Options;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

/** All settings. Kept in private app storage and left out of backups. */
final class Prefs {
    static final String UPLOAD = "upload", MODIFY = "modify",
            WEBSITE = "website", HIDDEN = "hidden", SCRIPTS = "scripts", INTERNET = "internet",
            PORT = "port", AUTO_OFF = "autoOff", INTERFACE = "interface";
    private static final int R = Intent.FLAG_GRANT_READ_URI_PERMISSION, W = Intent.FLAG_GRANT_WRITE_URI_PERMISSION;

    private static String password;

    private final SharedPreferences p;
    private final ContentResolver resolver;

    Prefs(Context c) {
        p = c.getSharedPreferences("settings", Context.MODE_PRIVATE);
        resolver = c.getContentResolver();
    }

    boolean on(String key) {
        return p.getBoolean(key, key.equals(SCRIPTS)); // everything else starts off
    }

    void set(String key, boolean v) {
        p.edit().putBoolean(key, v).apply();
    }

    int port() {
        return p.getInt(PORT, 8443);
    }

    /** Minutes, or 0 for never. */
    int autoOff() {
        return p.getInt(AUTO_OFF, 60);
    }

    void set(String key, int v) {
        p.edit().putInt(key, v).apply();
    }

    /** Interface name, or "" to choose automatically. */
    String iface() {
        return p.getString(INTERFACE, "");
    }

    void set(String key, String v) {
        p.edit().putString(key, v).apply();
    }

    String password() {
        if (password != null) return password;
        try {
            String sealed = p.getString("sealedPassword", "");
            if (!sealed.isEmpty()) return password = new String(Vault.INSTANCE.open(Base64.decode(sealed, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            // the key was lost, for example after a reset of the lock screen: make a new password
        }
        return setPassword(Auth.newPassword()) ? password : "";
    }

    /** Stores it encrypted. Returns false, and stores nothing, if the phone can't encrypt. */
    boolean setPassword(String s) {
        try {
            String sealed = Base64.encodeToString(Vault.INSTANCE.seal(s.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
            p.edit().putString("sealedPassword", sealed).remove("password").apply(); // version 1.0 kept it unencrypted
            password = s;
            return true;
        } catch (GeneralSecurityException | RuntimeException e) {
            return false;
        }
    }

    /**
     * A private host name for one site, such as "3f9c….localhost". It keeps the site's saved data and
     * cookies apart from every other page and from other apps' servers on this phone.
     */
    synchronized String siteHost(String site) {
        String key = "host:" + site, name = p.getString(key, "");
        if (name.isEmpty()) p.edit().putString(key, name = new BigInteger(80, new SecureRandom()).setBit(79).toString(16)).apply();
        return name + ".localhost";
    }

    /** 0 to follow the phone, 1 light, 2 dark. */
    int theme() {
        return p.getInt("theme", 0);
    }

    void setTheme(int v) {
        p.edit().putInt("theme", v).apply();
    }

    void copyTo(Options o) {
        o.password = password();
        o.upload = on(UPLOAD);
        o.modify = on(MODIFY);
        o.website = on(WEBSITE);
        o.hidden = on(HIDDEN);
    }

    int lastTab() {
        return Math.max(0, Math.min(2, p.getInt("tab", 0)));
    }

    void setLastTab(int i) {
        p.edit().putInt("tab", i).apply();
    }

    boolean askedToNotify() {
        return p.getBoolean("askedToNotify", false);
    }

    void setAskedToNotify() {
        p.edit().putBoolean("askedToNotify", true).apply();
    }

    // ---- folders

    Uri shareFolder() {
        String s = p.getString("shareFolder", "");
        return s.isEmpty() ? null : Uri.parse(s);
    }

    void setShareFolder(Uri tree) {
        resolver.takePersistableUriPermission(tree, R | W);
        Uri old = shareFolder();
        p.edit().putString("shareFolder", tree.toString()).apply();
        if (old != null && !old.equals(tree)) release(old, sites().contains(old) ? W : R | W);
    }

    List<Uri> sites() {
        List<Uri> out = new ArrayList<>();
        for (String s : p.getString("sites", "").split("\n")) if (!s.isEmpty()) out.add(Uri.parse(s));
        return out;
    }

    void addSite(Uri tree) {
        resolver.takePersistableUriPermission(tree, R);
        List<Uri> l = sites();
        l.remove(tree);
        l.add(0, tree);
        p.edit().putString("sites", TextUtils.join("\n", l)).apply();
    }

    void removeSite(Uri tree) {
        List<Uri> l = sites();
        l.remove(tree);
        p.edit().putString("sites", TextUtils.join("\n", l)).apply();
        if (!tree.equals(shareFolder())) release(tree, R | W);
    }

    private void release(Uri tree, int flags) {
        try {
            resolver.releasePersistableUriPermission(tree, flags);
        } catch (SecurityException ignored) {
            // already gone
        }
    }
}
