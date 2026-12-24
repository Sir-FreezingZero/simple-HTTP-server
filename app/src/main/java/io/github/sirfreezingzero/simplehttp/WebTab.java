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
    private final LinearLayout kept, sites;
    private final TextView keptName;
    private final Ui.Toggle scripts, internet;

    WebTab(MainActivity act, Ui ui, Prefs prefs) {
        this.act = act;
        this.ui = ui;
        this.prefs = prefs;
        LinearLayout l = ui.column();
        kept = ui.line();
        kept.setBackgroundColor(ui.color(R.color.live));
        kept.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8));
        LinearLayout words = ui.column();
        words.addView(ui.head("Open in your browser", 17, R.color.on_live));
        words.addView(keptName = ui.text("", 13, R.color.on_live));
        kept.addView(words, Ui.grow());
        TextView stop = ui.button("Stop", false, ServerService::dropKept);
        ui.paint(stop, false, R.color.on_live);
        kept.addView(stop);
        l.addView(kept);

        TextView how = ui.text("In your file manager, tap an HTML file and choose Run page. Or open one here.", 14, R.color.dim);
        l.addView(how, ui.inset(10, 10));
        LinearLayout open = new LinearLayout(act);
        LinearLayout.LayoutParams gap = Ui.grow();
        gap.setMarginStart(ui.dp(8));
        open.addView(ui.button("Open file", true, act::pickPage), Ui.grow());
        open.addView(ui.button("Add site folder", false, () -> act.pickFolder(MainActivity.PICK_SITE, null)), gap);
        l.addView(open, ui.inset(0, 6));

        l.addView(ui.section("Site folders"));
        l.addView(sites = ui.column());

        l.addView(ui.section("Pages can"));
        l.addView((scripts = ui.new Toggle("Run scripts", null, on -> set(Prefs.SCRIPTS, on))).row);
        l.addView((internet = ui.new Toggle("Use the internet", "When off, a page that needs it will ask", on -> set(Prefs.INTERNET, on))).row);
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
        WebSession k = ServerService.kept();
        kept.setVisibility(k == null ? View.GONE : View.VISIBLE);
        if (k != null) keptName.setText(k.name);
        scripts.show(prefs.on(Prefs.SCRIPTS));
        internet.show(prefs.on(Prefs.INTERNET));

        sites.removeAllViews();
        List<Uri> all = prefs.sites();
        for (Uri u : all) {
            TextView x = ui.new Link("Remove", () -> {
                prefs.removeSite(u);
                refresh();
            });
            x.setContentDescription("Remove " + SafStore.name(act.getContentResolver(), u));
            sites.addView(ui.new Row(SafStore.name(act.getContentResolver(), u), x).sub(SafStore.label(act.getContentResolver(), u)).tap(() ->
                    act.startActivity(new Intent(act, ViewerActivity.class).putExtra(ViewerActivity.SITE, u.toString()))));
        }
        if (all.isEmpty()) {
            TextView t = ui.text("None yet. Pages from a site folder can load the styles, scripts and images beside them.", 13, R.color.dim);
            sites.addView(t, ui.inset(2, 8));
        }
    }
}
