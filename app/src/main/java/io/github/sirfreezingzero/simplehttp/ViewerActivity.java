package io.github.sirfreezingzero.simplehttp;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.sirfreezingzero.simplehttp.core.Store;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.List;

/** Shows one page, or one site folder, through a server only this phone can reach. */
public final class ViewerActivity extends Activity {
    static final String SITE = "site";
    private static final int PICK_FOLDER = 1, PICK_FILES = 2;

    private Ui ui;
    private Prefs prefs;
    private LinearLayout root;
    private TextView title, console, hintText, hintButton;
    private LinearLayout hint;
    private ProgressBar progress;
    private WebView page;
    private WebSession session;
    private boolean internet, wholeFolder, allowOnce;
    private int errors, load;
    private final ArrayDeque<String> messages = new ArrayDeque<>();
    private ValueCallback<Uri[]> files;

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(Ui.themed(base));
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ui = new Ui(this);
        prefs = new Prefs(this);
        root = ui.column();
        root.setBackgroundColor(getColor(R.color.bg));

        title = ui.head("", 17, R.color.text);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout bar = ui.line();
        bar.setPadding(ui.dp(16), 0, ui.dp(4), 0);
        bar.addView(title, Ui.grow());
        bar.addView(console = flat("Console", this::showConsole));
        bar.addView(flat("Reload", () -> {
            if (page != null) page.reload();
        }));
        bar.addView(flat("Browser", this::openInBrowser));
        bar.addView(flat("Close", this::finish));
        root.addView(bar, new LinearLayout.LayoutParams(Ui.FILL, ui.dp(44)));
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(ui.rule());
        root.addView(progress, new LinearLayout.LayoutParams(Ui.FILL, ui.dp(3)));

        hint = ui.line();
        hint.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        hint.setBackgroundColor(getColor(R.color.surface));
        hint.addView(hintText = ui.text("", 13, R.color.text), Ui.grow());
        hint.addView(hintButton = ui.button("", true, () -> { }));
        hint.setVisibility(View.GONE);
        root.addView(hint);
        Ui.fit(root);
        Ui.guard(this, root);
        keepWorkersHome();
        setContentView(root);
        open();
    }

    private TextView flat(String s, Runnable r) {
        TextView t = ui.new Link(s, r);
        t.setTextSize(13);
        t.setPadding(ui.dp(8), 0, ui.dp(8), 0);
        return t;
    }

    private void hint(String text, String action, Runnable r) {
        hintText.setText(text);
        hintButton.setText(action);
        hintButton.setOnClickListener(v -> r.run());
        hint.setVisibility(View.VISIBLE);
    }

    /** Service workers bypass the page's own checks, so they never reach past this phone's pages. */
    private static void keepWorkersHome() {
        ServiceWorkerController.getInstance().setServiceWorkerClient(new ServiceWorkerClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest q) {
                String host = String.valueOf(q.getUrl().getHost());
                return host.endsWith(".localhost") ? null : blocked();
            }
        });
    }

    private static WebResourceResponse blocked() {
        return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
    }

    /** Other servers on this phone belong to other apps; pages have no business there. */
    private static boolean isThisPhone(Uri u) {
        String h = String.valueOf(u.getHost()).toLowerCase(java.util.Locale.ROOT);
        return h.equals("localhost") || h.endsWith(".localhost") || h.matches("127\\..*|0\\.0\\.0\\.0|\\[?(::1|::|::ffff:.*)\\]?");
    }

    /** Works out what to serve and shows it. File access stays off the main thread. */
    private void open() {
        int mine = ++load;
        close();
        clearConsole();
        internet = allowOnce || prefs.on(Prefs.INTERNET);
        hint.setVisibility(View.GONE);
        progress.setVisibility(View.VISIBLE);
        String site = getIntent().getStringExtra(SITE);
        Uri file = getIntent().getData();
        List<Uri> allowed = prefs.sites();
        new Thread(() -> {
            WebSession made = null;
            String name = "", error = null;
            boolean folder = false;
            try {
                PageFinder.Place at = null;
                if (site != null) {
                    // Other apps can start this screen, so only folders the user added count.
                    Uri tree = Uri.parse(site);
                    if (!allowed.contains(tree)) throw new SecurityException();
                    at = new PageFinder.Place(tree, Collections.emptyList());
                    name = SafStore.name(getContentResolver(), tree);
                } else {
                    if (file == null || !"content".equals(file.getScheme())) throw new IOException();
                    name = PageFinder.name(getContentResolver(), file);
                    SafStore.open(getContentResolver(), file, 0).close(); // fail now, not in the page
                    at = PageFinder.find(getContentResolver(), file, allowed);
                }
                folder = at != null;
                Store store = folder ? new SafStore(getContentResolver(), at.tree) : new OneFileStore(getContentResolver(), file, name);
                boolean alone = !folder;
                made = new WebSession(store, name, prefs.siteHost(folder ? at.tree.toString() : file.toString()),
                        folder ? at.path : Collections.singletonList(name), internet, missing -> {
                    if (alone && !missing.contains("favicon.ico")) runOnUiThread(() ->
                            hint("This page uses other files from its folder.", "Allow folder", this::allowFolder));
                });
            } catch (IOException | RuntimeException e) {
                error = "This page can't be opened any more. Open it again from your file manager.";
            }
            WebSession s = made;
            String n = name, err = error;
            boolean f = folder;
            runOnUiThread(() -> {
                if (mine != load || isDestroyed()) {
                    if (s != null) s.close();
                    return;
                }
                title.setText(n);
                if (s == null) {
                    progress.setVisibility(View.GONE);
                    new AlertDialog.Builder(this).setMessage(err).setPositiveButton("Close", (d, w) -> finish()).setOnCancelListener(d -> finish()).show();
                    return;
                }
                session = s;
                wholeFolder = f;
                showPage();
            });
        }, "open-page").start();
    }

    @SuppressLint("SetJavaScriptEnabled") // running the user's own pages is the point; there is a setting for it
    private void showPage() {
        page = new WebView(this);
        WebSettings s = page.getSettings();
        s.setJavaScriptEnabled(prefs.on(Prefs.SCRIPTS));
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        page.setWebViewClient(new Client(session.origin() + "/"));
        page.setWebChromeClient(new Chrome());
        root.addView(page, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
        page.loadUrl(session.link());
    }

    private final class Client extends WebViewClient {
        private final String own;

        Client(String own) {
            this.own = own;
        }

        private boolean isOwn(Uri u) {
            return u.toString().startsWith(own);
        }

        @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
            Uri u = q.getUrl();
            String scheme = String.valueOf(u.getScheme());
            if (isOwn(u) || scheme.equals("blob") || scheme.equals("about")) return false;
            if (isThisPhone(u)) return true;
            boolean link = scheme.equals("https") || scheme.equals("http");
            if (!q.isForMainFrame()) return !(internet && link);
            // Leaving the site opens the real browser, and only when the user tapped something.
            if (q.hasGesture() && (link && internet || scheme.equals("mailto") || scheme.equals("tel"))) launch(new Intent(Intent.ACTION_VIEW, u));
            return true;
        }

        @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) {
            String scheme = String.valueOf(q.getUrl().getScheme());
            if (isOwn(q.getUrl()) || scheme.equals("data") || scheme.equals("blob")) return null;
            return internet && !isThisPhone(q.getUrl()) ? null : blocked();
        }

        @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
            root.removeView(v);
            v.destroy();
            page = null;
            ui.toast("The page crashed.");
            finish();
            return true;
        }
    }

    /** Camera, microphone and location requests are refused by the base class. */
    private final class Chrome extends WebChromeClient {
        @Override public void onProgressChanged(WebView v, int p) {
            progress.setProgress(p);
            progress.setVisibility(p == 100 ? View.GONE : View.VISIBLE);
        }

        @Override public void onReceivedTitle(WebView v, String s) {
            if (!TextUtils.isEmpty(s) && !s.contains(".localhost")) title.setText(s);
        }

        @Override public boolean onConsoleMessage(ConsoleMessage m) {
            boolean bad = m.messageLevel() == ConsoleMessage.MessageLevel.ERROR;
            String from = String.valueOf(m.sourceId());
            from = from.substring(from.lastIndexOf('/') + 1);
            messages.add((bad ? "✕ " : "") + m.message() + "  " + from + ":" + m.lineNumber());
            if (messages.size() > 200) messages.poll();
            if (!internet && bad && m.message().contains("Content Security Policy") && hint.getVisibility() == View.GONE) {
                hint("This page wants to use the internet.", "Allow once", () -> {
                    allowOnce = true;
                    open();
                });
            }
            if (bad) console.setText("Console " + ++errors);
            if (bad) console.setTextColor(getColor(R.color.warn));
            return true;
        }

        @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> done, FileChooserParams p) {
            if (files != null) files.onReceiveValue(null);
            files = done;
            try {
                startActivityForResult(p.createIntent(), PICK_FILES);
            } catch (ActivityNotFoundException e) {
                files = null;
                return false;
            }
            return true;
        }
    }

    private void showConsole() {
        TextView t = ui.mono(messages.isEmpty() ? "Nothing logged." : TextUtils.join("\n", messages), 12, R.color.text);
        t.setTextIsSelectable(true);
        t.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), 0);
        ScrollView s = new ScrollView(this);
        s.addView(t);
        new AlertDialog.Builder(this).setView(s).setPositiveButton("Close", null).setNeutralButton("Clear", (d, w) -> clearConsole()).show();
    }

    private void clearConsole() {
        messages.clear();
        errors = 0;
        console.setText("Console");
        console.setTextColor(getColor(R.color.text));
    }

    private void openInBrowser() {
        if (session == null) return;
        ServerService.keep(getApplicationContext(), session);
        launch(new Intent(Intent.ACTION_VIEW, Uri.parse(session.link())).addCategory(Intent.CATEGORY_BROWSABLE));
    }

    private void launch(Intent i) {
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            ui.toast("No app can open that.");
        }
    }

    private void allowFolder() {
        Intent i = Ui.folderPicker();
        Uri file = getIntent().getData();
        if (file != null && DocumentsContract.isDocumentUri(this, file)) i.putExtra(DocumentsContract.EXTRA_INITIAL_URI, file);
        try {
            startActivityForResult(i, PICK_FOLDER);
        } catch (ActivityNotFoundException e) {
            ui.toast("This phone has no file picker.");
        }
    }

    /** A rogue picker could answer with a path to this app's own files. */
    private static Uri[] onlyContent(Uri[] picked) {
        if (picked == null) return null;
        for (Uri u : picked) if (!"content".equals(u.getScheme())) return null;
        return picked;
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code == PICK_FILES && files != null) {
            files.onReceiveValue(onlyContent(WebChromeClient.FileChooserParams.parseResult(result, data)));
            files = null;
        } else if (code == PICK_FOLDER && result == RESULT_OK && data != null && data.getData() != null) {
            try {
                prefs.addSite(data.getData());
            } catch (SecurityException e) {
                ui.toast("Android didn't allow that folder. Try another.");
                return;
            }
            open();
            root.postDelayed(() -> {
                if (session != null && !wholeFolder) ui.toast("This page isn't in that folder.");
            }, 2500);
        }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        allowOnce = false;
        open();
    }

    @SuppressWarnings("deprecation") // fine until the target needs the newer back API
    @Override public void onBackPressed() {
        if (page != null && page.canGoBack()) page.goBack();
        else super.onBackPressed();
    }

    private void close() {
        if (page != null) {
            root.removeView(page);
            page.destroy();
            page = null;
        }
        if (session != null && !ServerService.isKept(session)) session.close();
        session = null;
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        load++;
        close();
    }
}
