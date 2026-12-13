package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/**
 * The download icon with its arrow falling into the tray, over and over: shown on the Downloads tab while a
 * download runs. Redrawn 20 times a second, only while its page is on screen.
 */
final class DownloadArrow extends Drawable implements Runnable {
    private static final long CYCLE = 1200, FRAME = 50;
    private final View host;
    private final int size;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path tray = new Path(), arrow = new Path();
    private ColorStateList tint = ColorStateList.valueOf(Ui.FOCUS);
    private boolean scheduled;

    DownloadArrow(Context c, View host, int sizeDp) {
        this.host = host;
        size = Ui.dp(c, sizeDp);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        // The shapes of ic_download, in its 24 x 24 box.
        tray.moveTo(21, 15); tray.lineTo(21, 19); tray.rQuadTo(0, 2, -2, 2); tray.lineTo(5, 21); tray.rQuadTo(-2, 0, -2, -2); tray.lineTo(3, 15);
        arrow.moveTo(12, 3); arrow.lineTo(12, 15); arrow.moveTo(7, 10); arrow.lineTo(12, 15); arrow.lineTo(17, 10);
    }

    @Override public void draw(Canvas c) {
        boolean moving = ValueAnimator.areAnimatorsEnabled();          // off in the TV's accessibility settings: a still icon
        float t = moving ? (SystemClock.uptimeMillis() % CYCLE) / (float) CYCLE : 0.6f;
        int color = tint.getColorForState(getState(), Ui.FOCUS);
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(size / 24f, size / 24f);
        paint.setColor(color);
        c.drawPath(tray, paint);
        paint.setAlpha(Math.round(255 * Math.min(1, Math.min(t, 1 - t) / 0.2f)));
        c.translate(0, -6 + 8 * t);
        c.drawPath(arrow, paint);
        c.restore();
        if (moving && !scheduled && host.isShown() && host.getWindowVisibility() == View.VISIBLE) {
            scheduled = true;
            host.postDelayed(this, FRAME);
        }
    }

    @Override public void run() { scheduled = false; invalidateSelf(); }

    void stop() { host.removeCallbacks(this); scheduled = false; }

    @Override public void setTintList(ColorStateList t) { tint = t; invalidateSelf(); }
    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] state) { invalidateSelf(); return true; }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
