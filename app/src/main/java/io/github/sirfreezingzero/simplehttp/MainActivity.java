package io.github.sirfreezingzero.simplehttp;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.atomic.AtomicBoolean;

public final class MainActivity extends Activity {
    static final int PICK_SHARE = 1, PICK_SITE = 2, PICK_PAGE = 3;
    private static final int NOTIFY = 4;
    private static final String[] NAMES = {"Web Serve", "File Sharing", "Log"};
    private static final int[] ICONS = {R.drawable.ic_web, R.drawable.ic_share, R.drawable.ic_log};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean logQueued = new AtomicBoolean();
    private final Runnable showLog = this::showLog;
    private final Runnable onServer = this::refresh, onLog = this::queueLog;
    private final LinearLayout[] tabs = new LinearLayout[NAMES.length];
    private Prefs prefs;
    private Ui ui;
    private WebTab web;
    private ShareTab share;
    private LogTab log;
    private View[] pages;
    private TextView title;
    private int at;

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Ui.themed(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        ui = new Ui(this);
        web = new WebTab(this, ui, prefs);
        share = new ShareTab(this, ui, prefs);
        log = new LogTab(this, ui);
        pages = new View[]{web.view, share.view, log.view};

        LinearLayout root = ui.column();
        root.setBackgroundColor(getColor(R.color.bg));
        LinearLayout header = ui.line();
        header.setPadding(ui.dp(16), 0, 0, 0);
        title = ui.head("", 22, R.color.text);
        title.setAccessibilityHeading(true);
        header.addView(title, Ui.grow());
        ImageView theme = new ImageView(this);
        theme.setImageResource(R.drawable.ic_theme);
        theme.setImageTintList(ColorStateList.valueOf(getColor(R.color.text)));
        theme.setScaleType(ImageView.ScaleType.CENTER);
        theme.setContentDescription("Theme");
        theme.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x40808080), null, null));
        theme.setOnClickListener(v -> ui.choose("Theme", new String[]{"Same as phone", "Light", "Dark"}, prefs.theme(), i -> {
            prefs.setTheme(i);
            recreate();
        }));
        header.addView(theme, new LinearLayout.LayoutParams(ui.dp(52), ui.dp(48)));
        root.addView(header);
        root.addView(ui.rule());
        FrameLayout body = new FrameLayout(this);
        for (View p : pages) body.addView(p, new FrameLayout.LayoutParams(Ui.FILL, Ui.FILL));
        root.addView(body, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
        root.addView(ui.rule());
        LinearLayout bar = new LinearLayout(this);
        for (int i = 0; i < NAMES.length; i++) bar.addView(tabs[i] = tab(i), new LinearLayout.LayoutParams(0, ui.dp(50), 1));
        root.addView(bar);
        Ui.fit(root);
        Ui.guard(this, root);
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false);
        setContentView(root);
        show(b == null ? prefs.lastTab() : b.getInt("tab"));
    }

    private LinearLayout tab(int i) {
        LinearLayout t = ui.column();
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        View mark = new View(this);
        t.addView(mark, new LinearLayout.LayoutParams(Ui.FILL, ui.dp(3)));
        ImageView icon = new ImageView(this);
        icon.setImageResource(ICONS[i]);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(ui.dp(20), ui.dp(20));
        place.topMargin = ui.dp(5);
        t.addView(icon, place);
        TextView name = ui.text(NAMES[i], 12, R.color.dim);
        name.setPadding(0, ui.dp(1), 0, 0);
        name.setGravity(Gravity.CENTER);
        t.addView(name);
        t.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(getColor(R.color.line)), null, null));
        t.setOnClickListener(v -> show(i));
        return t;
    }

    private void show(int i) {
        at = i;
        prefs.setLastTab(i);
        if (i != 1) share.conceal();
        title.setText(NAMES[i]);
        for (int k = 0; k < tabs.length; k++) {
            pages[k].setVisibility(k == i ? View.VISIBLE : View.GONE);
            int c = getColor(k == i ? R.color.text : R.color.dim);
            tabs[k].getChildAt(0).setBackgroundColor(k == i ? c : 0);
            ((ImageView) tabs[k].getChildAt(1)).setImageTintList(ColorStateList.valueOf(c));
            TextView t = (TextView) tabs[k].getChildAt(2);
            t.setTextColor(c);
            t.setTypeface(Typeface.create(k == i ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
            tabs[k].setSelected(k == i);
        }
        refresh();
    }

    private void refresh() {
        if (at == 0) web.refresh();
        else if (at == 1) share.refresh();
        else log.refresh();
    }

    private void queueLog() {
        if (!logQueued.getAndSet(true)) main.postDelayed(showLog, 400);
    }

    private void showLog() {
        logQueued.set(false);
        if (at == 2) log.refresh();
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("tab", at);
    }

    @Override protected void onStart() {
        super.onStart();
        ServerService.listener = onServer;
        ServerService.LOG.setListener(onLog);
        refresh();
    }

    @Override protected void onStop() {
        super.onStop();
        // A replacement screen may already be listening; leave it alone.
        if (ServerService.listener == onServer) ServerService.listener = null;
        ServerService.LOG.removeListener(onLog);
        main.removeCallbacks(showLog);
        logQueued.set(false);
        share.conceal();
    }

    // ---- pickers

    void pickPage() {
        pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/html", "application/xhtml+xml"}), PICK_PAGE);
    }

    void pickFolder(int code, Uri near) {
        Intent i = Ui.folderPicker();
        if (near != null) {
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                    DocumentsContract.buildDocumentUriUsingTree(near, DocumentsContract.getTreeDocumentId(near)));
        }
        pick(i, code);
    }

    private void pick(Intent i, int code) {
        try {
            startActivityForResult(i, code);
        } catch (ActivityNotFoundException e) {
            ui.toast("This phone has no file picker.");
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        Uri u = result == RESULT_OK && data != null ? data.getData() : null;
        if (u == null) return;
        try {
            if (code == PICK_SHARE) prefs.setShareFolder(u);
            else if (code == PICK_SITE) prefs.addSite(u);
            else if (code == PICK_PAGE) {
                startActivity(new Intent(this, ViewerActivity.class).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
            }
        } catch (SecurityException e) {
            ui.toast("Android didn't allow that folder. Try another.");
        }
        refresh();
    }

    // ---- sharing

    void startSharing() {
        if (Build.VERSION.SDK_INT >= 33 && !prefs.askedToNotify()
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            prefs.setAskedToNotify();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
            return; // starts from the answer, whatever it is
        }
        ServerService.startSharing(this);
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == NOTIFY) ServerService.startSharing(this);
    }
}
