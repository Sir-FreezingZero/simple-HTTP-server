package io.github.sirfreezingzero.simplehttp;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Lets other devices on the network open one folder. */
final class ShareTab {
    private static final int[] MINUTES = {15, 60, 240, 0};
    private static final String[] TIMES = {"15 minutes", "1 hour", "4 hours", "Never"};
    private static final String NO_FOLDER = Build.VERSION.SDK_INT < 30 ? "None"
            : "None. Android won't share all of storage or Download itself, but any folder inside is fine.";

    final ScrollView view;
    private final Ui ui;
    private final Prefs prefs;
    private final MainActivity act;
    private final TextView status, detail, power, address, print;
    private final LinearLayout top, live;
    private final Ui.Row folder, password, network, port, off;
    private final Ui.Toggle upload, modify, website, hidden;
    private boolean reveal;

    ShareTab(MainActivity act, Ui ui, Prefs prefs) {
        this.act = act;
        this.ui = ui;
        this.prefs = prefs;
        LinearLayout l = ui.column();

        status = ui.head("", 17, R.color.text);
        detail = ui.text("", 13, R.color.dim);
        detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout words = ui.column();
        words.addView(status);
        words.addView(detail);
        power = ui.button("Start", true, this::toggle);
        power.setMinWidth(ui.dp(88));
        LinearLayout line = ui.line();
        line.addView(words, Ui.grow());
        line.addView(power);

        live = ui.column();
        address = ui.head("", 27, R.color.on_live);
        address.setTextIsSelectable(true);
        address.setPadding(0, ui.dp(8), 0, ui.dp(10));
        address.setMaxLines(1);
        address.setAutoSizeTextTypeUniformWithConfiguration(16, 27, 1, TypedValue.COMPLEX_UNIT_SP);
        live.addView(address, new LinearLayout.LayoutParams(Ui.FILL, ui.dp(54)));
        live.addView(ui.strip(R.color.on_live,
                ui.new Link("Copy", () -> ui.copy(ServerService.url, false)),
                ui.new Link("QR code", this::showQr),
                ui.new Link("Send", this::send)));
        TextView note = ui.text("Browsers warn once. The certificate they show must match this:", 12, R.color.on_live);
        note.setPadding(0, ui.dp(10), 0, ui.dp(3));
        live.addView(note);
        print = ui.mono("", 11, R.color.on_live);
        live.addView(print);

        top = ui.column();
        top.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        top.addView(line);
        top.addView(live);
        l.addView(top);
        l.addView(ui.rule());

        l.addView(folder = ui.new Row("Folder", ui.new Link("Choose", () -> act.pickFolder(MainActivity.PICK_SHARE, prefs.shareFolder()))));
        password = ui.new Row("Password", ui.new Link("Show", this::reveal));
        password.tap(this::changePassword);
        l.addView(password);

        l.addView(ui.section("Visitors can"));
        l.addView((upload = ui.new Toggle("Add files", null, on -> set(Prefs.UPLOAD, on))).row);
        l.addView((modify = ui.new Toggle("Rename and delete", null, on -> set(Prefs.MODIFY, on))).row);
        l.addView((hidden = ui.new Toggle("See hidden files", null, on -> set(Prefs.HIDDEN, on))).row);
        l.addView((website = ui.new Toggle("Open it as a website", "Runs index.html and its scripts. Read-only.", on -> set(Prefs.WEBSITE, on))).row);

        l.addView(ui.section("Connection"));
        l.addView(network = ui.valueRow("Network", this::chooseNetwork));
        l.addView(port = ui.valueRow("Port", this::changePort));
        l.addView(off = ui.valueRow("Turn off after", this::chooseTime));
        l.setPadding(0, 0, 0, ui.dp(16));

        view = new ScrollView(act);
        view.addView(l);
        refresh();
    }

    private void set(String key, boolean on) {
        prefs.set(key, on);
        if (ServerService.state == ServerService.ON) prefs.copyTo(ServerService.OPTIONS);
        refresh();
    }

    private void toggle() {
        if (ServerService.state != ServerService.OFF) ServerService.stopSharing();
        else if (prefs.shareFolder() == null) act.pickFolder(MainActivity.PICK_SHARE, null);
        else act.startSharing();
    }

    void refresh() {
        boolean on = ServerService.state == ServerService.ON, idle = ServerService.state == ServerService.OFF;
        int ink = on ? R.color.on_live : R.color.text;
        top.setBackgroundColor(ui.color(on ? R.color.live : R.color.bg));
        status.setText(on ? "Sharing" : idle ? "Not sharing" : "Starting…");
        status.setTextColor(ui.color(ink));
        power.setText(idle ? "Start" : "Stop");
        ui.paint(power, idle, ink);
        live.setVisibility(on ? View.VISIBLE : View.GONE);

        Uri f = prefs.shareFolder();
        if (on) {
            int n = ServerService.connections();
            String left = "On until you stop it";
            if (ServerService.stopAt != 0) {
                long m = Math.max(1, (ServerService.stopAt - SystemClock.elapsedRealtime() + 59_999) / 60_000);
                left = m >= 60 ? m / 60 + " h " + m % 60 + " min left" : m + " min left";
            }
            detail.setText(n == 0 ? left : left + ", " + n + (n == 1 ? " connection" : " connections"));
            detail.setTextColor(ui.color(ink));
            address.setText(ServerService.url);
            String p = ServerService.fingerprint;
            print.setText(p.substring(0, 47) + "\n" + p.substring(48)); // 16 bytes a line
        } else {
            boolean bad = ServerService.message != null;
            detail.setText(bad ? ServerService.message : f == null ? "Choose a folder to start" : "Only this phone can see the folder");
            detail.setTextColor(ui.color(bad ? R.color.warn : R.color.dim));
        }

        folder.sub(f == null ? NO_FOLDER : SafStore.label(act.getContentResolver(), f));
        folder.enable(idle);
        password.sub(reveal ? prefs.password() : "Hidden. Tap to change.");
        password.sub.setTextSize(reveal ? 16 : 12);
        password.sub.setTextColor(ui.color(reveal ? R.color.text : R.color.dim));
        password.sub.setTypeface(reveal ? Typeface.MONOSPACE : Typeface.DEFAULT);
        password.value(reveal ? "Copy" : "Show");
        boolean site = prefs.on(Prefs.WEBSITE);
        upload.show(prefs.on(Prefs.UPLOAD) && !site);
        upload.row.enable(!site);
        modify.show(prefs.on(Prefs.MODIFY) && !site);
        modify.row.enable(!site);
        website.show(site);
        hidden.show(prefs.on(Prefs.HIDDEN));

        Net.Address a = Net.pick(act, prefs.iface());
        network.value(a == null ? "Not connected" : a.label());
        network.enable(idle);
        port.value(String.valueOf(prefs.port()));
        port.enable(idle);
        for (int i = 0; i < MINUTES.length; i++) if (MINUTES[i] == prefs.autoOff()) off.value(TIMES[i]);
        off.enable(idle);
    }

    private void reveal() {
        if (reveal) ui.copy(prefs.password(), true);
        reveal = true;
        act.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // no screenshots while it shows
        refresh();
    }

    void conceal() {
        reveal = false;
        act.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }

    private void changePassword() {
        ui.ask("Password, 12 or more characters", prefs.password(), false, s -> {
            if (s.length() < 12) {
                ui.toast("Too short. Nothing changed.");
                return;
            }
            if (!prefs.setPassword(s)) {
                ui.toast("Couldn't store it securely. Nothing changed.");
                return;
            }
            if (ServerService.state == ServerService.ON) prefs.copyTo(ServerService.OPTIONS);
            ServerService.AUTH.endAll(); // everyone signs in again
            refresh();
        });
    }

    private void changePort() {
        ui.ask("Port, 1024 to 65535", String.valueOf(prefs.port()), true, s -> {
            int n = s.matches("\\d{1,5}") ? Integer.parseInt(s) : 0;
            if (n < 1024 || n > 65535) ui.toast("Use a number from 1024 to 65535.");
            else prefs.set(Prefs.PORT, n);
            refresh();
        });
    }

    private void chooseTime() {
        int at = 0;
        for (int i = 0; i < MINUTES.length; i++) if (MINUTES[i] == prefs.autoOff()) at = i;
        ui.choose("Turn off after", TIMES, at, i -> {
            prefs.set(Prefs.AUTO_OFF, MINUTES[i]);
            refresh();
        });
    }

    private void chooseNetwork() {
        List<String> names = new ArrayList<>(), ids = new ArrayList<>();
        names.add("Automatic");
        ids.add("");
        for (Net.Address a : Net.list(act)) {
            names.add(a.label());
            ids.add(a.iface);
        }
        ui.choose("Network", names.toArray(new String[0]), Math.max(0, ids.indexOf(prefs.iface())), i -> {
            prefs.set(Prefs.INTERFACE, ids.get(i));
            refresh();
        });
    }

    private void showQr() {
        LinearLayout l = ui.column();
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.setPadding(ui.dp(20), ui.dp(20), ui.dp(20), 0);
        l.addView(new QrView(act, ServerService.url), new LinearLayout.LayoutParams(Ui.WRAP, Ui.WRAP));
        TextView t = ui.head(ServerService.url, 18, R.color.text);
        t.setPadding(0, ui.dp(12), 0, 0);
        t.setGravity(Gravity.CENTER);
        l.addView(t);
        new AlertDialog.Builder(act).setView(l).setPositiveButton("Close", null).show();
    }

    private void send() {
        String s = ServerService.url;
        if (TextUtils.isEmpty(s)) return;
        act.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), null));
    }
}
