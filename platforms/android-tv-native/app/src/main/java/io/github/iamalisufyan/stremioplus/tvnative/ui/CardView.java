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

/**
 * One title card drawn as a single view: poster (or, when wide, the wide picture with a dark fade, the
 * title's logo or name), the IMDb badge and the progress bar. A card made of ten small views cost the TV
 * about 25 ms of layout on every remote press; one view costs almost nothing to lay out.
 * Pictures load into ImageViews that are never shown ("slots"), so the shared loader and cache are reused.
 */
public final class CardView extends View {
    final ImageView posterSlot, wideSlot, logoSlot;
    private final Pic poster = new Pic(), widePic = new Pic();
    private final float radius, sp, inset, barH, barEdge, badgePadH, badgePadV, badgeMargin, badgeRadius;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), bitmap = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final TextPaint badgeText = new TextPaint(Paint.ANTI_ALIAS_FLAG), nameText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Rect src = new Rect();
    private LinearGradient fade;
    private int fadeH;

    private boolean wide, logoShown;
    private String name, badge;
    private float progress;
    private StaticLayout nameLayout;
    private float nameWide, namePoster;          // the name is smaller on a tall poster than on a wide card
    private int nameWidth;

    public CardView(Context c) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        sp = c.getResources().getDisplayMetrics().scaledDensity;
        radius = Ui.CARD_RADIUS * d;
        inset = 14 * d; barH = 3 * d; barEdge = 8 * d;
        badgePadH = 5 * d; badgePadV = 2 * d; badgeMargin = 6 * d; badgeRadius = 3 * d;
        posterSlot = slot(c); wideSlot = slot(c); logoSlot = slot(c);
        badgeText.setTypeface(Ui.font(true));
        badgeText.setTextSize(11 * sp);
        badgeText.setColor(Ui.ON_FOCUS);
        nameText.setTypeface(Ui.font(true));
        nameText.setTextSize(20 * sp);
        nameWide = 20 * sp; namePoster = 15 * sp;
        nameText.setColor(Ui.FOCUS);
        setFocusable(true);
        setClickable(true);
        setForeground(Ui.focusRing(c, Ui.CARD_RADIUS));
    }

    private static ImageView slot(Context c) {
        ImageView v = new ImageView(c);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        return v;
    }

    /** Wide: the 16:9 look of the focused row card. */
    void setWide(boolean on) { if (wide != on) { wide = on; invalidate(); } }
    void setName(String n) { if (!TextUtils.equals(n, name)) { name = n; nameLayout = null; invalidate(); } }
    void setBadge(String b) { if (!TextUtils.equals(b, badge)) { badge = b; invalidate(); } }
    void setProgress(float p) { if (p != progress) { progress = p; invalidate(); } }
    void setLogoShown(boolean on) { if (on != logoShown) { logoShown = on; invalidate(); } }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        box.set(0, 0, w, h);
        boolean picture = wide ? widePic.draw(canvas, wideSlot, box) : poster.draw(canvas, posterSlot, box);
        if (!picture && !(wide && poster.draw(canvas, posterSlot, box))) {
            fill.setShader(null);
            fill.setColor(Ui.BG2);
            canvas.drawRoundRect(box, radius, radius, fill);
            if (!wide && name != null) drawName(canvas, (int) (w - 2 * inset), h);   // no poster: show the title instead
        }
        if (wide) {
            if (fade == null || fadeH != h) {
                fade = new LinearGradient(0, h, 0, h / 2f, 0xB30C0B11, 0x000C0B11, Shader.TileMode.CLAMP);
                fadeH = h;
            }
            fill.setShader(fade);
            canvas.drawRoundRect(box, radius, radius, fill);
            fill.setShader(null);
            Bitmap logo = bitmapOf(logoSlot);
            if (logoShown && logo != null) drawLogo(canvas, logo, w, h);
            else if (name != null) drawName(canvas, (int) (w * 0.6f), h);
        }
        if (badge != null) drawBadge(canvas, w);
        if (progress > 0) {
            fill.setColor(0x4DFFFFFF);
            box.set(barEdge, h - barEdge - barH, w - barEdge, h - barEdge);
            canvas.drawRoundRect(box, barH, barH, fill);
            fill.setColor(Ui.ACCENT);
            box.right = barEdge + (w - 2 * barEdge) * Math.min(1f, progress);
            canvas.drawRoundRect(box, barH, barH, fill);
        }
    }

    /** The logo fits a box 45% of the card wide and 30% high, at the bottom left. */
    private void drawLogo(Canvas canvas, Bitmap logo, int w, int h) {
        float maxW = w * 0.45f, maxH = h * 0.30f;
        float s = Math.min(maxW / logo.getWidth(), maxH / logo.getHeight());
        float lw = logo.getWidth() * s, lh = logo.getHeight() * s;
        src.set(0, 0, logo.getWidth(), logo.getHeight());
        box.set(inset, h - inset - lh, inset + lw, h - inset);
        canvas.drawBitmap(logo, src, box, bitmap);
    }

    private void drawName(Canvas canvas, int width, int h) {
        float size = wide ? nameWide : namePoster;
        if (nameText.getTextSize() != size) { nameText.setTextSize(size); nameLayout = null; }
        if (nameLayout == null || nameWidth != width) {
            nameLayout = StaticLayout.Builder.obtain(name, 0, name.length(), nameText, width)
                .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_NORMAL).build();
            nameWidth = width;
        }
        canvas.save();
        canvas.translate(inset, h - inset - nameLayout.getHeight());
        nameLayout.draw(canvas);
        canvas.restore();
    }

    private void drawBadge(Canvas canvas, int w) {
        Paint.FontMetrics fm = badgeText.getFontMetrics();
        float tw = badgeText.measureText(badge), th = fm.descent - fm.ascent;
        box.set(w - badgeMargin - tw - 2 * badgePadH, badgeMargin, w - badgeMargin, badgeMargin + th + 2 * badgePadV);
        fill.setColor(Ui.IMDB);
        canvas.drawRoundRect(box, badgeRadius, badgeRadius, fill);
        canvas.drawText(badge, box.left + badgePadH, box.top + badgePadV - fm.ascent, badgeText);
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
