package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/**
 * Grey shapes in the page's layout while its data loads, in place of a "Loading…" line.
 * One slow pulse on the whole block (a hardware layer, so the TV only fades one picture).
 */
public final class Skeleton {
    private static final int SHAPE = 0x1FFFFFFF;

    private Skeleton() { }

    private static View block(Context c, int wPx, int hPx, int radiusDp, int rightDp, int bottomDp) {
        View v = new View(c);
        v.setBackground(Ui.round(SHAPE, Ui.dp(c, radiusDp), 0, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(wPx, hPx);
        lp.rightMargin = Ui.dp(c, rightDp);
        lp.bottomMargin = Ui.dp(c, bottomDp);
        v.setLayoutParams(lp);
        return v;
    }

    /** Rows of posters, each under a row title, as on Home and Library. */
    public static LinearLayout rows(Context c, int rowCount) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(c, Ui.EDGE), Ui.dp(c, 8), 0, 0);
        int cardW = Ui.dp(c, PosterAdapter.CARD_W), cardH = Ui.dp(c, PosterAdapter.CARD_H);
        int cards = c.getResources().getDisplayMetrics().widthPixels / (cardW + Ui.dp(c, PosterAdapter.GAP)) + 1;
        for (int r = 0; r < rowCount; r++) {
            box.addView(block(c, Ui.dp(c, r == 0 ? 190 : 150), Ui.dp(c, 18), 4, 0, 14));
            LinearLayout row = new LinearLayout(c);
            for (int i = 0; i < cards; i++) row.addView(block(c, cardW, cardH, Ui.CARD_RADIUS, PosterAdapter.GAP, 0));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.bottomMargin = Ui.dp(c, 28);
            box.addView(row, rp);
        }
        return box;
    }

    /** A grid of 2:3 posters, as on Discover. */
    public static LinearLayout grid(Context c, int columns, int cardDp, int gapXDp, int gapYDp, int leftDp, int topDp, int rowCount) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(c, leftDp), Ui.dp(c, topDp), 0, 0);
        int w = Ui.dp(c, cardDp), h = Math.round(w * 1.5f);
        for (int r = 0; r < rowCount; r++) {
            LinearLayout row = new LinearLayout(c);
            for (int i = 0; i < columns; i++) row.addView(block(c, w, h, Ui.CARD_RADIUS, gapXDp, gapYDp));
            box.addView(row);
        }
        return box;
    }

    /** Shows (pulsing) or hides a skeleton; a hidden one stops its animation. */
    public static void show(View v, boolean on) {
        Object old = v.getTag();
        if (old instanceof ValueAnimator) { ((ValueAnimator) old).cancel(); v.setTag(null); }
        v.setAlpha(1f);
        v.setVisibility(on ? View.VISIBLE : View.GONE);
        v.setLayerType(on ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE, null);
        if (!on) return;
        ObjectAnimator a = ObjectAnimator.ofFloat(v, View.ALPHA, 1f, 0.45f);
        a.setDuration(900);
        a.setRepeatMode(ValueAnimator.REVERSE);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.start();
        v.setTag(a);
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {    // page closed while loading
            @Override public void onViewAttachedToWindow(View x) { }
            @Override public void onViewDetachedFromWindow(View x) { a.cancel(); x.removeOnAttachStateChangeListener(this); }
        });
    }
}
