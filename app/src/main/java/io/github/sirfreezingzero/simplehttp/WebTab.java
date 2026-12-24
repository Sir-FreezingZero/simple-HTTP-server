package io.github.sirfreezingzero.simplehttp;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Runs HTML pages on this phone. */
final class WebTab {
    final ScrollView view;
    private final Ui ui;
    private final Prefs prefs;
    private final MainActivity act;
    private final Ui.Row kept;
    private final LinearLayout sites;
    private final Ui.Toggle scripts, internet;

    WebTab(MainActivity act, Ui ui, Prefs prefs) {
        this.act = act;
        this.ui = ui;
        this.prefs = prefs;
        LinearLayout l = ui.column();
        TextView how = ui.text("Tap an HTML file in your file manager and choose Run page, or open one here.", 14, R.color.dim);
        how.setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(6));
        l.addView(how);
        l.addView(ui.buttons(
                ui.button("Open file", true, act::pickPage),
                ui.button("Add site folder", false, () -> act.pickFolder(MainActivity.PICK_SITE, null))));

        kept = ui.new Row("Open in your browser", ui.button("Stop", false, ServerService::dropKept));
        kept.title.setTextColor(ui.color(R.color.accent));
        l.addView(kept);
        l.addView(ui.rule());

        l.addView(ui.section("Site folders"));
        l.addView(sites = ui.column());

        l.addView(ui.section("Pages may"));
        l.addView((scripts = ui.new Toggle("Run scripts", null, on -> set(Prefs.SCRIPTS, on))).row);
        l.addView((internet = ui.new Toggle("Use the internet", "Turn off for pages you don't trust", on -> set(Prefs.INTERNET, on))).row);
        l.setPadding(0, 0, 0, ui.dp(16));
        view = new ScrollView(act);
        view.addView(l);
        refresh();
    }

    private void set(String key, boolean on) {
        prefs.set(key, on);
        refresh();
    }

    void refresh() {
        String o = ServerService.keptOrigin();
        kept.setVisibility(o == null ? View.GONE : View.VISIBLE);
        kept.sub(o);
        scripts.show(prefs.on(Prefs.SCRIPTS));
        internet.show(prefs.on(Prefs.INTERNET));

        sites.removeAllViews();
        List<Uri> all = prefs.sites();
        for (Uri u : all) {
            TextView x = ui.button("Remove", false, () -> {
                prefs.removeSite(u);
                refresh();
            });
            x.setContentDescription("Remove " + SafStore.name(act.getContentResolver(), u));
            sites.addView(ui.new Row(SafStore.name(act.getContentResolver(), u), x).sub(SafStore.label(act.getContentResolver(), u)).tap(() ->
                    act.startActivity(new Intent(act, ViewerActivity.class).putExtra(ViewerActivity.SITE, u.toString()))));
        }
        if (all.isEmpty()) {
            TextView t = ui.text("None yet. Pages from a site folder can load the styles, scripts and images beside them.", 13, R.color.dim);
            t.setPadding(ui.dp(14), ui.dp(2), ui.dp(14), ui.dp(8));
            sites.addView(t);
        }
    }
}
