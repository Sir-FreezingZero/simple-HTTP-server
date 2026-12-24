package io.github.sirfreezingzero.simplehttp;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import io.github.sirfreezingzero.simplehttp.core.AccessLog;
import io.github.sirfreezingzero.simplehttp.core.Names;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Every request either server has answered since the app started. */
final class LogTab {
    final LinearLayout view;
    private final Ui ui;
    private final TextView count;
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.ROOT);
    private List<AccessLog.Line> lines = new ArrayList<>();
    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() {
            return lines.size();
        }

        @Override public Object getItem(int i) {
            return lines.get(i);
        }

        @Override public long getItemId(int i) {
            return i;
        }

        @Override public View getView(int i, View old, ViewGroup parent) {
            LinearLayout l = (LinearLayout) old;
            if (l == null) {
                l = ui.column();
                l.setPadding(ui.dp(14), ui.dp(5), ui.dp(14), ui.dp(5));
                l.addView(ui.mono("", 13, R.color.text));
                l.addView(ui.mono("", 11, R.color.dim));
            }
            AccessLog.Line e = lines.get(i);
            TextView a = (TextView) l.getChildAt(0), b = (TextView) l.getChildAt(1);
            a.setText(e.status + " " + e.text);
            a.setTextColor(ui.color(e.status >= 400 ? R.color.warn : R.color.text));
            b.setText(row(e));
            return l;
        }
    };

    LogTab(MainActivity act, Ui ui) {
        this.ui = ui;
        view = ui.column();
        count = ui.text("", 14, R.color.dim);
        LinearLayout top = ui.line();
        top.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(6));
        top.addView(count, Ui.grow());
        top.addView(ui.button("Copy", false, this::copy));
        View gap = new View(act);
        top.addView(gap, new LinearLayout.LayoutParams(ui.dp(8), 1));
        top.addView(ui.button("Clear", false, ServerService.LOG::clear));
        view.addView(top);
        view.addView(ui.rule());

        ListView list = new ListView(act);
        list.setAdapter(adapter);
        list.setSelector(android.R.color.transparent);
        list.setDivider(new android.graphics.drawable.ColorDrawable(ui.color(R.color.line)));
        list.setDividerHeight(1);
        TextView empty = ui.text("Requests show up here: who asked, for what, and what they got.", 14, R.color.dim);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(ui.dp(40), 0, ui.dp(40), 0);
        FrameLayout f = new FrameLayout(act);
        f.addView(list);
        f.addView(empty, new FrameLayout.LayoutParams(Ui.FILL, Ui.FILL));
        list.setEmptyView(empty);
        view.addView(f, new LinearLayout.LayoutParams(Ui.FILL, 0, 1));
        refresh();
    }

    private String row(AccessLog.Line e) {
        return clock.format(new Date(e.time)) + "  " + e.source + "  " + e.client + "  " + Names.size(e.bytes);
    }

    void refresh() {
        lines = ServerService.LOG.snapshot();
        count.setText(lines.size() == 1 ? "1 request" : lines.size() + " requests");
        adapter.notifyDataSetChanged();
    }

    private void copy() {
        StringBuilder b = new StringBuilder();
        for (AccessLog.Line e : lines) b.append(row(e)).append("  ").append(e.status).append("  ").append(e.text).append('\n');
        ui.copy(b.toString(), false);
    }
}
