package io.github.sirfreezingzero.simplehttp;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.PersistableBundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.Consumer;

/** The few view shapes the app is built from: dense rows, thin lines, one accent. */
final class Ui {
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final Activity c;

    Ui(Activity c) {
        this.c = c;
    }

    int dp(float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    int color(int id) {
        return c.getColor(id);
    }

    TextView text(String s, float sp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color(color));
        return t;
    }

    TextView mono(String s, float sp, int color) {
        TextView t = text(s, sp, color);
        t.setTypeface(Typeface.MONOSPACE);
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout line(View... views) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        for (View v : views) l.addView(v);
        return l;
    }

    static LinearLayout.LayoutParams grow() {
        return new LinearLayout.LayoutParams(0, WRAP, 1);
    }

    View rule() {
        View v = new View(c);
        v.setBackgroundColor(color(R.color.line));
        v.setLayoutParams(new LinearLayout.LayoutParams(FILL, Math.max(1, dp(0.75f))));
        return v;
    }

    TextView section(String s) {
        TextView t = text(s, 12, R.color.dim);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setPadding(dp(14), dp(14), dp(14), dp(4));
        if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        return t;
    }

    /** A tappable row: a label, a small second line, and an optional view at the end. */
    final class Row extends LinearLayout {
        final TextView title = text("", 15, R.color.text), sub = text("", 12, R.color.dim);

        Row(String name, View end) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(48));
            setPadding(dp(14), dp(5), dp(14), dp(5));
            title.setText(name);
            LinearLayout words = column();
            words.addView(title);
            words.addView(sub);
            sub.setVisibility(GONE);
            addView(words, grow());
            if (end != null) {
                LayoutParams p = new LayoutParams(WRAP, WRAP);
                p.setMarginStart(dp(10));
                addView(end, p);
            }
        }

        Row sub(CharSequence s) {
            sub.setText(s);
            sub.setVisibility(TextUtils.isEmpty(s) ? GONE : VISIBLE);
            return this;
        }

        Row tap(Runnable r) {
            setBackground(new RippleDrawable(ColorStateList.valueOf(color(R.color.line)), null, new ColorDrawable(0xffffffff)));
            setOnClickListener(v -> r.run());
            return this;
        }

        void enable(boolean on) {
            setEnabled(on);
            setAlpha(on ? 1 : 0.55f);
            // A disabled Switch turns grey and reads as off, so it keeps its colour and only fades.
            for (int i = 1; i < getChildCount(); i++) if (!(getChildAt(i) instanceof Switch)) getChildAt(i).setEnabled(on);
        }
    }

    /** A setting that is on or off. The switch moves only if {@code change} accepts. */
    final class Toggle {
        final Row row;
        private final Switch sw = new Switch(c);

        Toggle(String name, String sub, Consumer<Boolean> change) {
            sw.setClickable(false);
            sw.setFocusable(false);
            sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row = new Row(name, sw).sub(sub).tap(() -> change.accept(!sw.isChecked()));
        }

        void show(boolean on) {
            sw.setChecked(on);
            if (Build.VERSION.SDK_INT >= 30) row.setStateDescription(on ? "On" : "Off");
            else row.setContentDescription(row.title.getText() + ", " + (on ? "on" : "off"));
        }
    }

    TextView button(String s, boolean strong, Runnable r) {
        TextView t = text(s, 14, strong ? R.color.on_accent : R.color.text);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(40));
        t.setMinWidth(dp(48));
        t.setPadding(dp(13), 0, dp(13), 0);
        t.setMaxLines(1);
        fill(t, strong ? R.color.accent : R.color.surface, !strong);
        t.setOnClickListener(v -> r.run());
        t.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName("android.widget.Button");
            }
        });
        return t;
    }

    void fill(View v, int color, boolean border) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color(color));
        g.setCornerRadius(dp(4));
        if (border) g.setStroke(Math.max(1, dp(0.75f)), color(R.color.line));
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33888888), g, null));
    }

    /** Buttons in a row with even gaps, inside the page margin. */
    LinearLayout buttons(View... views) {
        LinearLayout l = new LinearLayout(c);
        l.setPadding(dp(14), dp(6), dp(14), dp(8));
        for (int i = 0; i < views.length; i++) {
            LinearLayout.LayoutParams p = grow();
            if (i > 0) p.setMarginStart(dp(8));
            l.addView(views[i], p);
        }
        return l;
    }

    void toast(String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }

    void copy(String s, boolean secret) {
        ClipData d = ClipData.newPlainText("", s);
        if (secret && Build.VERSION.SDK_INT >= 33) {
            PersistableBundle b = new PersistableBundle();
            b.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            d.getDescription().setExtras(b);
        }
        c.getSystemService(ClipboardManager.class).setPrimaryClip(d);
        if (Build.VERSION.SDK_INT < 33) toast("Copied"); // newer versions show this themselves
    }

    void confirm(String title, String text, String yes, Runnable r) {
        new AlertDialog.Builder(c).setTitle(title).setMessage(text)
                .setPositiveButton(yes, (d, w) -> r.run()).setNegativeButton("Cancel", null).show();
    }

    void ask(String title, String value, boolean number, Consumer<String> done) {
        EditText e = new EditText(c);
        e.setInputType(number ? InputType.TYPE_CLASS_NUMBER
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        e.setText(value);
        e.selectAll();
        FrameLayout f = new FrameLayout(c);
        f.setPadding(dp(20), dp(8), dp(20), 0);
        f.addView(e);
        AlertDialog d = new AlertDialog.Builder(c).setTitle(title).setView(f)
                .setPositiveButton("Save", (x, w) -> done.accept(e.getText().toString().trim()))
                .setNegativeButton("Cancel", null).create();
        d.show();
        e.requestFocus();
    }

    void choose(String title, String[] names, int at, Consumer<Integer> done) {
        new AlertDialog.Builder(c).setTitle(title).setSingleChoiceItems(names, at, (d, i) -> {
            d.dismiss();
            done.accept(i);
        }).setNegativeButton("Cancel", null).show();
    }

    static Intent folderPicker() {
        // Up to Android 10 the picker hides internal storage unless asked; later versions ignore this.
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra("android.content.extra.SHOW_ADVANCED", true) // the name changed between versions
                .putExtra("android.provider.extra.SHOW_ADVANCED", true);
    }

    /** Keeps content clear of the status bar, navigation bar, cutout and keyboard. */
    @SuppressWarnings("deprecation")
    static void fit(View root) {
        root.setOnApplyWindowInsetsListener((v, in) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            }
            v.setPadding(in.getSystemWindowInsetLeft(), in.getSystemWindowInsetTop(), in.getSystemWindowInsetRight(), in.getSystemWindowInsetBottom());
            return in.consumeSystemWindowInsets();
        });
    }

}
