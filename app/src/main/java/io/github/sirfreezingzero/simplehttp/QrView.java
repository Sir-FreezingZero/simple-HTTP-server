package io.github.sirfreezingzero.simplehttp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import io.github.sirfreezingzero.simplehttp.core.Qr;

/** Always black on white, whatever the theme, so every camera can read it. */
final class QrView extends View {
    private final boolean[][] code;
    private final Paint dark = new Paint();

    QrView(Context c, String text) {
        super(c);
        code = Qr.encode(text);
        dark.setColor(Color.BLACK);
        setContentDescription("QR code for " + text);
    }

    @Override protected void onMeasure(int w, int h) {
        int side = Math.min(MeasureSpec.getSize(w), Math.round(260 * getResources().getDisplayMetrics().density));
        setMeasuredDimension(side, side);
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(Color.WHITE);
        int n = code.length, cell = getWidth() / (n + 8), off = (getWidth() - cell * n) / 2;
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            if (code[y][x]) c.drawRect(off + x * cell, off + y * cell, off + (x + 1) * cell, off + (y + 1) * cell, dark);
        }
    }
}
