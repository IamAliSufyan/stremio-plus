package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** The player's progress bar: what's played, what's loaded ahead, and where a held seek will land. */
public final class TimeBar extends View {
    private final Paint back = new Paint(Paint.ANTI_ALIAS_FLAG), loaded = new Paint(Paint.ANTI_ALIAS_FLAG),
        played = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private long duration, position, buffered;

    public TimeBar(Context c) {
        super(c);
        back.setColor(0x40FFFFFF);
        loaded.setColor(0x66FFFFFF);
        played.setColor(Ui.ACCENT);
        knob.setColor(0xFFFFFFFF);
    }

    public void set(long position, long buffered, long duration) {
        if (position == this.position && buffered == this.buffered && duration == this.duration) return;
        this.position = position; this.buffered = buffered; this.duration = duration;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float h = getHeight(), w = getWidth(), bar = h / 3, top = (h - bar) / 2, rad = bar / 2;
        r.set(0, top, w, top + bar);
        c.drawRoundRect(r, rad, rad, back);
        if (duration <= 0) return;
        float b = w * Math.min(1f, buffered / (float) duration);
        float p = h / 2 + (w - h) * Math.min(1f, position / (float) duration);      // the knob stays whole at both ends
        r.set(0, top, b, top + bar);
        c.drawRoundRect(r, rad, rad, loaded);
        r.set(0, top, p, top + bar);
        c.drawRoundRect(r, rad, rad, played);
        c.drawCircle(p, h / 2, h / 2, knob);
    }
}
