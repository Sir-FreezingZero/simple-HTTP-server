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
                l = new LinearLayout(ui.c);
                l.setPadding(ui.dp(16), ui.dp(5), ui.dp(16), ui.dp(6));
                l.addView(ui.head("", 16, R.color.text), new LinearLayout.LayoutParams(ui.dp(42), Ui.WRAP));
                LinearLayout words = ui.column();
                words.addView(ui.text("", 14, R.color.text));
                words.addView(ui.text("", 12, R.color.dim));
                l.addView(words, Ui.grow());
                TextView time = ui.text("", 12, R.color.dim);
                time.setPadding(ui.dp(10), ui.dp(2), 0, 0);
                l.addView(time);
            }
            AccessLog.Line e = lines.get(i);
            TextView code = (TextView) l.getChildAt(0);
            code.setText(String.valueOf(e.status));
            code.setTextColor(ui.color(e.status >= 400 ? R.color.warn : R.color.text));
            LinearLayout words = (LinearLayout) l.getChildAt(1);
            ((TextView) words.getChildAt(0)).setText(e.text);
            ((TextView) words.getChildAt(1)).setText(from(e));
            ((TextView) l.getChildAt(2)).setText(clock.format(new Date(e.time)));
            return l;
        }
    };

    LogTab(MainActivity act, Ui ui) {
        this.ui = ui;
        view = ui.column();
        count = ui.text("", 14, R.color.dim);
        LinearLayout top = ui.line();
        top.setPadding(ui.dp(16), 0, ui.dp(4), 0);
        top.addView(count, Ui.grow());
        top.addView(ui.new Link("Copy", this::copy));
        top.addView(ui.new Link("Clear", ServerService.LOG::clear));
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

    private static String from(AccessLog.Line e) {
        return (e.source.equals("page") ? "This phone" : e.client) + ", " + Names.size(e.bytes);
    }

    void refresh() {
        lines = ServerService.LOG.snapshot();
        count.setText(lines.size() == 1 ? "1 request" : lines.size() + " requests");
        adapter.notifyDataSetChanged();
    }

    private void copy() {
        StringBuilder b = new StringBuilder();
        for (AccessLog.Line e : lines) b.append(clock.format(new Date(e.time))).append("  ").append(from(e)).append("  ").append(e.status).append("  ").append(e.text).append('\n');
        ui.copy(b.toString(), false);
    }
}
