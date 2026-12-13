package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;

import io.github.iamalisufyan.stremioplus.tvnative.R;

/**
 * One title card drawn as a single view: portrait poster or 16:9 landscape card (Continue watching)
 * with optional subtitle under the picture, IMDb pill, watched tick, progress bar and dual-ring focus.
 * Pictures load into a hidden ImageView slot so the shared loader and cache are reused with zero
 * child-view layout overhead.
 */
public final class CardView extends View {
    final ImageView posterSlot;
    private final Pic pic = new Pic();
    private final float density, radius, inset, barH, barEdge, badgePadH, badgePadV, badgeMargin;
    private final float focusOuter, focusGap, watchedSize, starW, subSpace, subGap;
    private final int placeholderSize;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint badgeText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint nameText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint subText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Drawable checkIcon, movieIcon, seriesIcon;
    private LinearGradient fade;
    private int fadeH;

    private boolean landscape, watched, series;
    private String name, badge, subtitle;
    private float progress;
    private StaticLayout nameLayout;
    private CharSequence subEllipsized;
    private final float nameLandscape, namePoster;
    private int nameWidth, subWidth;

    public CardView(Context c) {
        super(c);
        density = c.getResources().getDisplayMetrics().density;
        float sp = c.getResources().getDisplayMetrics().scaledDensity;
        radius = Ui.CARD_RADIUS * density;
        inset = 10 * density; barH = 4 * density; barEdge = 8 * density;
        badgePadH = 7 * density; badgePadV = 3 * density; badgeMargin = 8 * density;
        focusOuter = Ui.FOCUS_STROKE * density; focusGap = 2 * density;
        watchedSize = 16 * density;
        subSpace = 22 * density; subGap = 6 * density;
        placeholderSize = Math.round(34 * density);
        posterSlot = new ImageView(c);
        posterSlot.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stroke.setStyle(Paint.Style.STROKE);
        badgeText.setTypeface(Ui.font(true));
        badgeText.setTextSize(11 * sp);
        starW = badgeText.measureText("★");
        nameText.setTypeface(Ui.font(true));
        nameLandscape = 14 * sp; namePoster = 14 * sp;
        nameText.setTextSize(namePoster);
        nameText.setColor(Ui.FOCUS);
        subText.setTypeface(Ui.font(false));
        subText.setTextSize(12 * sp);
        subText.setColor(Ui.TEXT_DIM);
        checkIcon = Ui.icon(c, R.drawable.ic_check, 10, Ui.FOCUS);
        int cx = Math.round(badgeMargin + watchedSize / 2f), halfCheck = Math.round(5 * density);
        checkIcon.setBounds(cx - halfCheck, cx - halfCheck, cx + halfCheck, cx + halfCheck);
        movieIcon = Ui.icon(c, R.drawable.ic_clapperboard, 34, 0x66FFFFFF);
        seriesIcon = Ui.icon(c, R.drawable.ic_tv, 34, 0x66FFFFFF);
        setFocusable(true);
        setClickable(true);
    }

    /** Landscape: 16:9 Continue watching card with title scrim and optional subtitle below the picture. */
    void setLandscape(boolean on) { if (landscape != on) { landscape = on; nameLayout = null; invalidate(); } }
    void setName(String n) { if (!TextUtils.equals(n, name)) { name = n; nameLayout = null; invalidate(); } }
    void setSubtitle(String s) { if (!TextUtils.equals(s, subtitle)) { subtitle = s; subEllipsized = null; invalidate(); } }
    void setBadge(String b) { if (!TextUtils.equals(b, badge)) { badge = b; invalidate(); } }
    void setProgress(float p) { if (p != progress) { progress = p; invalidate(); } }
    public void setWatched(boolean on) { if (on != watched) { watched = on; invalidate(); } }
    public void setSeries(boolean on) { if (on != series) { series = on; invalidate(); } }

    @Override protected void onFocusChanged(boolean gainFocus, int direction, Rect previouslyFocusedRect) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect);
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        int picH = landscape ? Math.max(1, h - Math.round(subSpace)) : h;
        box.set(0, 0, w, picH);
        boolean picture = pic.draw(canvas, posterSlot, box);
        if (!picture) {
            fill.setShader(null);
            fill.setColor(Ui.BG2);
            canvas.drawRoundRect(box, radius, radius, fill);
            drawPlaceholderIcon(canvas, w, picH);
            if (!landscape && name != null) drawName(canvas, (int) (w - 2 * inset), picH);
        }
        if (landscape) {
            if (fade == null || fadeH != picH) {
                fade = new LinearGradient(0, picH, 0, picH * 0.35f, 0xCC0C0B11, 0x000C0B11, Shader.TileMode.CLAMP);
                fadeH = picH;
            }
            fill.setShader(fade);
            canvas.drawRoundRect(box, radius, radius, fill);
            fill.setShader(null);
            if (name != null) drawName(canvas, (int) (w - 2 * inset), picH);
            if (subtitle != null && !subtitle.isEmpty()) drawSubtitle(canvas, w, picH);
        }
        if (watched) drawWatched(canvas);
        if (badge != null) drawBadge(canvas, w);
        if (progress > 0) drawProgress(canvas, w, picH);
        if (isFocused()) drawFocusRing(canvas, w, picH);
    }

    private void drawPlaceholderIcon(Canvas canvas, int w, int h) {
        Drawable icon = series ? seriesIcon : movieIcon;
        int l = (w - placeholderSize) / 2;
        int t = Math.round(h * 0.40f) - placeholderSize / 2;
        icon.setBounds(l, t, l + placeholderSize, t + placeholderSize);
        icon.draw(canvas);
    }

    private float bottomEdge() {
        return progress > 0 ? barEdge + barH + 8 * density : inset;
    }

    private void drawName(Canvas canvas, int width, int h) {
        if (width <= 0) return;
        float size = landscape ? nameLandscape : namePoster;
        if (nameText.getTextSize() != size) { nameText.setTextSize(size); nameLayout = null; }
        if (nameLayout == null || nameWidth != width) {
            nameLayout = StaticLayout.Builder.obtain(name, 0, name.length(), nameText, width)
                .setMaxLines(landscape ? 1 : 2).setEllipsize(TextUtils.TruncateAt.END)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
            nameWidth = width;
        }
        canvas.save();
        canvas.translate(inset, h - bottomEdge() - nameLayout.getHeight());
        nameLayout.draw(canvas);
        canvas.restore();
    }

    private void drawSubtitle(Canvas canvas, int w, int picH) {
        if (subEllipsized == null || subWidth != w) {
            subEllipsized = TextUtils.ellipsize(subtitle, subText, w, TextUtils.TruncateAt.END);
            subWidth = w;
        }
        subText.setColor(isFocused() ? Ui.FOCUS : Ui.TEXT_DIM);
        Paint.FontMetrics fm = subText.getFontMetrics();
        canvas.drawText(subEllipsized, 0, subEllipsized.length(), 0, picH + subGap - fm.ascent, subText);
    }

    private void drawWatched(Canvas canvas) {
        float r = watchedSize / 2f;
        fill.setColor(0xCC0C0B11);
        canvas.drawCircle(badgeMargin + r, badgeMargin + r, r, fill);
        checkIcon.draw(canvas);
    }

    private void drawBadge(Canvas canvas, int w) {
        Paint.FontMetrics fm = badgeText.getFontMetrics();
        float tw = badgeText.measureText(badge), th = fm.descent - fm.ascent;
        box.set(w - badgeMargin - tw - 2 * badgePadH, badgeMargin, w - badgeMargin, badgeMargin + th + 2 * badgePadV);
        float pillR = box.height() / 2f;
        fill.setColor(0xCC0C0B11);
        canvas.drawRoundRect(box, pillR, pillR, fill);
        float x = box.left + badgePadH, y = box.top + badgePadV - fm.ascent;
        if (badge.startsWith("★")) {
            badgeText.setColor(Ui.IMDB);
            canvas.drawText(badge, 0, 1, x, y, badgeText);
            badgeText.setColor(Ui.FOCUS);
            canvas.drawText(badge, 1, badge.length(), x + starW, y, badgeText);
        } else {
            badgeText.setColor(Ui.FOCUS);
            canvas.drawText(badge, x, y, badgeText);
        }
    }

    private void drawProgress(Canvas canvas, int w, int h) {
        float pad = 2 * density;
        fill.setColor(0x99000000);
        box.set(barEdge - pad, h - barEdge - barH - pad, w - barEdge + pad, h - barEdge + pad);
        canvas.drawRoundRect(box, barH, barH, fill);
        fill.setColor(0x4DFFFFFF);
        box.set(barEdge, h - barEdge - barH, w - barEdge, h - barEdge);
        canvas.drawRoundRect(box, barH, barH, fill);
        fill.setColor(Ui.ACCENT);
        box.right = barEdge + (w - 2 * barEdge) * Math.min(1f, progress);
        canvas.drawRoundRect(box, barH, barH, fill);
    }

    /** 2 dp dark inner gap inside a 3 dp white outer ring so focus stays clear on white posters. */
    private void drawFocusRing(Canvas canvas, int w, int h) {
        float innerInset = focusOuter + focusGap / 2f;
        stroke.setColor(Ui.BG);
        stroke.setStrokeWidth(focusGap);
        box.set(innerInset, innerInset, w - innerInset, h - innerInset);
        float innerR = Math.max(0, radius - focusOuter);
        canvas.drawRoundRect(box, innerR, innerR, stroke);

        float outerInset = focusOuter / 2f;
        stroke.setColor(Ui.FOCUS);
        stroke.setStrokeWidth(focusOuter);
        box.set(outerInset, outerInset, w - outerInset, h - outerInset);
        float outerR = Math.max(0, radius - outerInset);
        canvas.drawRoundRect(box, outerR, outerR, stroke);
    }

    private static Bitmap bitmapOf(ImageView slot) {
        Drawable d = slot.getDrawable();
        Bitmap b = d instanceof BitmapDrawable ? ((BitmapDrawable) d).getBitmap() : null;
        return b == null || b.isRecycled() ? null : b;
    }

    /** A picture cropped to fill the card (as CENTER_CROP) and drawn with the card's rounded corners. */
    private final class Pic {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Matrix matrix = new Matrix();
        private Bitmap shaderFor;
        private int sw, sh;

        boolean draw(Canvas canvas, ImageView slot, RectF r) {
            Bitmap b = bitmapOf(slot);
            if (b == null) return false;
            int w = (int) r.width(), h = (int) r.height();
            if (b != shaderFor || w != sw || h != sh) {
                float s = Math.max(w / (float) b.getWidth(), h / (float) b.getHeight());
                matrix.setScale(s, s);
                matrix.postTranslate((w - b.getWidth() * s) / 2f, (h - b.getHeight() * s) / 2f);
                BitmapShader shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                shader.setLocalMatrix(matrix);
                paint.setShader(shader);
                shaderFor = b; sw = w; sh = h;
            }
            canvas.drawRoundRect(r, radius, radius, paint);
            return true;
        }
    }
}
