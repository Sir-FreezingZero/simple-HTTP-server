package io.github.sirfreezingzero.simplehttp;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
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
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.function.Consumer;

/** The few view shapes the app is built from: dense rows, thin lines, square corners, black on white. */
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

    /** Narrow and heavy: titles, addresses and codes. */
    TextView head(String s, float sp, int color) {
        TextView t = text(s, sp, color);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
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
        v.setLayoutParams(new LinearLayout.LayoutParams(FILL, hair()));
        return v;
    }

    int hair() {
        return Math.max(1, dp(0.75f));
    }

    /** Starts a group of rows: a line across, then its name. */
    View section(String s) {
        LinearLayout l = column();
        l.setPadding(0, dp(8), 0, 0);
        l.addView(rule());
        TextView t = head(s, 14, R.color.dim);
        t.setPadding(dp(16), dp(10), dp(16), dp(2));
        t.setAccessibilityHeading(true);
        l.addView(t);
        return l;
    }

    /** A setting: its name, an optional small second line, and a value or control at the end. */
    final class Row extends LinearLayout {
        final TextView title = text("", 15, R.color.text), sub = text("", 12, R.color.dim);
        private final View end;

        Row(String name, View end) {
            super(c);
            this.end = end;
            setGravity(Gravity.CENTER_VERTICAL);
            setMinimumHeight(dp(44));
            setPaddingRelative(dp(16), dp(4), dp(end instanceof Link ? 4 : 16), dp(4));
            title.setText(name);
            LinearLayout words = column();
            words.addView(title);
            words.addView(sub);
            sub.setVisibility(GONE);
            addView(words, grow());
            if (end != null) {
                LayoutParams p = new LayoutParams(WRAP, WRAP);
                p.setMarginStart(dp(12));
                addView(end, p);
            }
        }

        Row sub(CharSequence s) {
            sub.setText(s);
            sub.setVisibility(TextUtils.isEmpty(s) ? GONE : VISIBLE);
            return this;
        }

        Row value(String s) {
            ((TextView) end).setText(s);
            return this;
        }

        Row tap(Runnable r) {
            setBackground(press(null));
            setOnClickListener(v -> r.run());
            return this;
        }

        void enable(boolean on) {
            setEnabled(on);
            setAlpha(on ? 1 : 0.5f);
            if (end != null) end.setEnabled(on);
        }
    }

    /** A row whose value is shown at the end and changed by tapping. */
    Row valueRow(String name, Runnable r) {
        return new Row(name, text("", 15, R.color.dim)).tap(r);
    }

    /** A setting that is on or off. The switch moves only if {@code change} accepts. */
    final class Toggle {
        final Row row;
        private final Lever lever = new Lever(c);
        private boolean on;

        Toggle(String name, String sub, Consumer<Boolean> change) {
            row = new Row(name, lever).sub(sub).tap(() -> change.accept(!on));
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) {
                    super.onInitializeAccessibilityNodeInfo(v, i);
                    i.setClassName("android.widget.Switch");
                    i.setCheckable(true);
                    i.setChecked(on);
                }
            });
        }

        void show(boolean value) {
            on = value;
            lever.set(value);
        }
    }

    /** A square two-position switch: filled when on, hollow when off. */
    private static final class Lever extends View {
        private final Paint paint = new Paint();
        private float at;
        private boolean known, on;
        private ValueAnimator move;

        Lever(Context c) {
            super(c);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void set(boolean value) {
            if (known && value == on) return;
            on = value;
            if (move != null) move.cancel();
            float to = value ? 1 : 0;
            if (known && isShown()) {
                move = ValueAnimator.ofFloat(at, to).setDuration(110);
                move.addUpdateListener(a -> {
                    at = (float) a.getAnimatedValue();
                    invalidate();
                });
                move.start();
            } else {
                at = to;
                invalidate();
            }
            known = true;
        }

        @Override protected void onMeasure(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            setMeasuredDimension(Math.round(36 * d), Math.round(18 * d));
        }

        @Override protected void onDraw(Canvas g) {
            float d = getResources().getDisplayMetrics().density, line = Math.round(1.5f * d), gap = Math.round(4 * d);
            int w = getWidth(), h = getHeight(), ink = getContext().getColor(on ? R.color.text : R.color.dim);
            paint.setColor(ink);
            g.drawRect(0, 0, w, h, paint);
            if (!on) {
                paint.setColor(getContext().getColor(R.color.bg));
                g.drawRect(line, line, w - line, h - line, paint);
            }
            float side = h - 2 * gap, x = gap + at * (w - 2 * gap - side);
            paint.setColor(on ? getContext().getColor(R.color.bg) : ink);
            g.drawRect(x, gap, x + side, gap + side, paint);
        }
    }

    /** A button without a frame, for the end of a row or a toolbar. */
    final class Link extends TextView {
        Link(String s, Runnable r) {
            super(c);
            setText(s);
            setTextSize(14);
            setTextColor(color(R.color.text));
            button(this, r);
            setBackground(press(null));
        }
    }

    private void button(TextView t, Runnable r) {
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(40));
        t.setMinWidth(dp(48));
        t.setPadding(dp(12), 0, dp(12), 0);
        t.setMaxLines(1);
        t.setOnClickListener(v -> r.run());
        t.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName("android.widget.Button");
            }
        });
    }

    /** A solid button for the main action, or an outlined one. */
    TextView button(String s, boolean solid, Runnable r) {
        TextView t = text(s, 14, R.color.text);
        button(t, r);
        paint(t, solid, R.color.text);
        return t;
    }

    void paint(TextView t, boolean solid, int ink) {
        t.setTextColor(color(solid ? R.color.bg : ink));
        GradientDrawable g = new GradientDrawable();
        if (solid) g.setColor(color(ink));
        else g.setStroke(hair(), color(ink));
        t.setBackground(press(g));
    }

    private RippleDrawable press(Drawable under) {
        return new RippleDrawable(ColorStateList.valueOf(0x40808080), under, new ColorDrawable(0xffffffff));
    }

    /** Buttons joined in one frame, divided by lines. */
    LinearLayout strip(int ink, TextView... buttons) {
        LinearLayout l = new LinearLayout(c);
        GradientDrawable g = new GradientDrawable();
        g.setStroke(hair(), color(ink));
        l.setBackground(g);
        for (int i = 0; i < buttons.length; i++) {
            if (i > 0) {
                View v = new View(c);
                v.setBackgroundColor(color(ink));
                l.addView(v, new LinearLayout.LayoutParams(hair(), FILL));
            }
            buttons[i].setTextColor(color(ink));
            l.addView(buttons[i], grow());
        }
        return l;
    }

    LinearLayout.LayoutParams inset(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(FILL, WRAP);
        p.setMargins(dp(16), dp(top), dp(16), dp(bottom));
        return p;
    }

    /** Applies the light or dark choice made in the app over the phone's own. */
    static Context themed(Context base) {
        int t = new Prefs(base).theme();
        if (t == 0) return base;
        Configuration k = new Configuration();
        k.uiMode = t == 2 ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
        return base.createConfigurationContext(k);
    }

    /** Stops other apps from drawing over this screen to steal taps. */
    static void guard(Activity a, View root) {
        root.setFilterTouchesWhenObscured(true);
        if (Build.VERSION.SDK_INT >= 31) a.getWindow().setHideOverlayWindows(true);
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
        if (!number) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // a password: keep it out of screenshots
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
