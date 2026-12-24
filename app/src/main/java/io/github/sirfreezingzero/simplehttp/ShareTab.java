package io.github.sirfreezingzero.simplehttp;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Lets other devices on the network open one folder. */
final class ShareTab {
    private static final int[] MINUTES = {15, 60, 240, 0};
    private static final String[] TIMES = {"After 15 minutes", "After 1 hour", "After 4 hours", "Never"};

    private static final String NO_FOLDER = Build.VERSION.SDK_INT < 30 ? "None"
            : "None. Android won't allow all of storage or Download itself, but any folder inside is fine.";

    final ScrollView view;
    private final Ui ui;
    private final Prefs prefs;
    private final MainActivity act;
    private final TextView status, detail, power, address, print;
    private final LinearLayout live;
    private final Ui.Row folder, password, network, port, off;
    private final Ui.Toggle needPassword, https, upload, modify, website, hidden;
    private boolean reveal;

    ShareTab(MainActivity act, Ui ui, Prefs prefs) {
        this.act = act;
        this.ui = ui;
        this.prefs = prefs;
        LinearLayout l = ui.column();

        status = ui.text("", 17, R.color.text);
        detail = ui.text("", 12, R.color.dim);
        detail.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout words = ui.column();
        words.addView(status);
        words.addView(detail);
        power = ui.button("Start", true, this::toggle);
        power.setMinWidth(ui.dp(84));
        LinearLayout top = ui.line();
        top.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
        top.addView(words, Ui.grow());
        top.addView(power);
        l.addView(top);

        live = ui.column();
        address = ui.mono("", 17, R.color.accent);
        address.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4));
        address.setTextIsSelectable(true);
        live.addView(address);
        live.addView(ui.buttons(
                ui.button("Copy", false, () -> ui.copy(ServerService.url, false)),
                ui.button("QR code", false, this::showQr),
                ui.button("Send", false, this::send)));
        print = ui.mono("", 11, R.color.dim);
        print.setPadding(ui.dp(14), 0, ui.dp(14), ui.dp(10));
        live.addView(print);
        l.addView(live);
        l.addView(ui.rule());

        l.addView(folder = ui.new Row("Folder", ui.button("Choose", false, () -> act.pickFolder(MainActivity.PICK_SHARE, prefs.shareFolder()))));

        l.addView(ui.section("Who can open it"));
        needPassword = ui.new Toggle("Require password", null, on -> {
            if (on) set(Prefs.REQUIRE_PASSWORD, true);
            else ui.confirm("Turn off the password?", "Anyone on the same network will be able to open this folder.", "Turn off", () -> set(Prefs.REQUIRE_PASSWORD, false));
        });
        l.addView(needPassword.row);
        password = ui.new Row("", ui.button("Show", false, this::reveal));
        password.title.setTypeface(android.graphics.Typeface.MONOSPACE);
        password.sub("Password. Tap to change.").tap(this::changePassword);
        l.addView(password);
        https = ui.new Toggle("Encrypt (HTTPS)", null, on -> {
            if (on) set(Prefs.HTTPS, true);
            else ui.confirm("Turn off encryption?", "Others on the same network could read the files and the password as they are sent.", "Turn off", () -> set(Prefs.HTTPS, false));
        });
        https.row.sub("Browsers warn once, because this phone made its own certificate");
        l.addView(https.row);

        l.addView(ui.section("What they can do"));
        l.addView((upload = ui.new Toggle("Add files", "Never replaces an existing file", on -> set(Prefs.UPLOAD, on))).row);
        l.addView((modify = ui.new Toggle("Rename and delete", "Deleted files can't be recovered", on -> set(Prefs.MODIFY, on))).row);
        l.addView((website = ui.new Toggle("Serve as website", "Opens index.html and runs scripts. Read-only.", on -> set(Prefs.WEBSITE, on))).row);
        l.addView((hidden = ui.new Toggle("Include hidden files", "Names that start with a dot", on -> set(Prefs.HIDDEN, on))).row);

        l.addView(ui.section("Connection"));
        l.addView(network = ui.new Row("Network", null).tap(this::chooseNetwork));
        l.addView(port = ui.new Row("Port", null).tap(this::changePort));
        l.addView(off = ui.new Row("Turn off", null).tap(this::chooseTime));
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
        status.setText(on ? "Sharing" : idle ? "Not sharing" : "Starting…");
        status.setTextColor(ui.color(on ? R.color.accent : R.color.text));
        power.setText(idle ? "Start" : "Stop");
        power.setTextColor(ui.color(idle ? R.color.on_accent : R.color.text));
        ui.fill(power, idle ? R.color.accent : R.color.surface, !idle);
        live.setVisibility(on ? View.VISIBLE : View.GONE);

        Uri f = prefs.shareFolder();
        if (on) {
            int n = ServerService.connections();
            String left = "Stays on until you stop it";
            if (ServerService.stopAt != 0) {
                long m = Math.max(1, (ServerService.stopAt - SystemClock.elapsedRealtime() + 59_999) / 60_000);
                left = m >= 60 ? m / 60 + " h " + m % 60 + " min left" : m + " min left";
            }
            detail.setText(left + (n > 0 ? "  ·  " + n + (n == 1 ? " connection" : " connections") : ""));
            detail.setTextColor(ui.color(R.color.dim));
            address.setText(ServerService.url);
            print.setVisibility(ServerService.fingerprint == null ? View.GONE : View.VISIBLE);
            print.setText("Certificate SHA-256\n" + ServerService.fingerprint);
        } else {
            boolean bad = ServerService.message != null;
            detail.setText(bad ? ServerService.message : f == null ? "Choose a folder to start" : "Only this phone can see the folder");
            detail.setTextColor(ui.color(bad ? R.color.warn : R.color.dim));
        }

        folder.sub(f == null ? NO_FOLDER : SafStore.label(act.getContentResolver(), f));
        folder.enable(idle);
        needPassword.show(prefs.on(Prefs.REQUIRE_PASSWORD));
        password.setVisibility(prefs.on(Prefs.REQUIRE_PASSWORD) ? View.VISIBLE : View.GONE);
        password.title.setText(reveal ? prefs.password() : "••••••••••••");
        password.title.setContentDescription(reveal ? null : "Hidden password");
        ((TextView) password.getChildAt(1)).setText(reveal ? "Copy" : "Show");
        https.show(prefs.on(Prefs.HTTPS));
        https.row.enable(idle);
        boolean site = prefs.on(Prefs.WEBSITE);
        upload.show(prefs.on(Prefs.UPLOAD) && !site);
        upload.row.enable(!site);
        modify.show(prefs.on(Prefs.MODIFY) && !site);
        modify.row.enable(!site);
        website.show(site);
        hidden.show(prefs.on(Prefs.HIDDEN));

        Net.Address a = Net.pick(act, prefs.iface());
        network.sub((prefs.iface().isEmpty() ? "Automatic" : prefs.iface()) + (a == null ? "  ·  not connected" : "  ·  " + a.label()));
        network.enable(idle);
        port.sub(String.valueOf(prefs.port()));
        port.enable(idle);
        for (int i = 0; i < MINUTES.length; i++) if (MINUTES[i] == prefs.autoOff()) off.sub(TIMES[i]);
        off.enable(idle);
    }

    private void reveal() {
        if (reveal) ui.copy(prefs.password(), true);
        reveal = true;
        refresh();
    }

    void conceal() {
        reveal = false;
    }

    private void changePassword() {
        ui.ask("Password (8 or more characters)", prefs.password(), false, s -> {
            if (s.length() < 8) {
                ui.toast("Too short. Nothing changed.");
                return;
            }
            prefs.setPassword(s);
            if (ServerService.state == ServerService.ON) prefs.copyTo(ServerService.OPTIONS);
            ServerService.AUTH.endAll(); // everyone signs in again
            refresh();
        });
    }

    private void changePort() {
        ui.ask("Port (1024 to 65535)", String.valueOf(prefs.port()), true, s -> {
            int n = s.matches("\\d{1,5}") ? Integer.parseInt(s) : 0;
            if (n < 1024 || n > 65535) ui.toast("Use a number from 1024 to 65535.");
            else prefs.set(Prefs.PORT, n);
            refresh();
        });
    }

    private void chooseTime() {
        int at = 0;
        for (int i = 0; i < MINUTES.length; i++) if (MINUTES[i] == prefs.autoOff()) at = i;
        ui.choose("Turn off", TIMES, at, i -> {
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
        TextView t = ui.mono(ServerService.url, 13, R.color.text);
        t.setPadding(0, ui.dp(12), 0, 0);
        l.addView(t);
        new AlertDialog.Builder(act).setView(l).setPositiveButton("Close", null).show();
    }

    private void send() {
        String s = ServerService.url;
        if (TextUtils.isEmpty(s)) return;
        act.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), null));
    }
}
