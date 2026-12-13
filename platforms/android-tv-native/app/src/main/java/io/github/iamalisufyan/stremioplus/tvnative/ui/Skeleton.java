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

    /** Rows of posters, each under a row title; under an ambient spotlight skeleton when spotlightPx > 0. */
    public static LinearLayout rows(Context c, int rowCount, int spotlightPx) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(c, Ui.EDGE), Ui.dp(c, 8), 0, 0);
        if (spotlightPx > 0) {
            LinearLayout hero = new LinearLayout(c);
            hero.setOrientation(LinearLayout.VERTICAL);
            hero.setGravity(android.view.Gravity.BOTTOM);
            hero.setPadding(0, 0, 0, Ui.dp(c, 16));
            hero.addView(block(c, Ui.dp(c, 260), Ui.dp(c, 28), 6, 0, 10));
            hero.addView(block(c, Ui.dp(c, 200), Ui.dp(c, 13), 4, 0, 10));
            hero.addView(block(c, Ui.dp(c, 340), Ui.dp(c, 12), 4, 0, 6));
            hero.addView(block(c, Ui.dp(c, 240), Ui.dp(c, 12), 4, 0, 16));
            LinearLayout btns = new LinearLayout(c);
            btns.addView(block(c, Ui.dp(c, 104), Ui.dp(c, 40), Ui.PILL, 10, 0));
            btns.addView(block(c, Ui.dp(c, 124), Ui.dp(c, 40), Ui.PILL, 0, 0));
            hero.addView(btns);
            box.addView(hero, new LinearLayout.LayoutParams(-1, spotlightPx));
        }
        int cardW = Ui.dp(c, PosterAdapter.CARD_W), cardH = Ui.dp(c, PosterAdapter.CARD_H);
        int cards = c.getResources().getDisplayMetrics().widthPixels / (cardW + Ui.dp(c, PosterAdapter.GAP)) + 1;
        for (int r = 0; r < rowCount; r++) {
            box.addView(block(c, Ui.dp(c, r == 0 ? 190 : 150), Ui.dp(c, 16), 4, 0, 12));
            LinearLayout row = new LinearLayout(c);
            for (int i = 0; i < cards; i++) row.addView(block(c, cardW, cardH, Ui.CARD_RADIUS, PosterAdapter.GAP, 0));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
            rp.bottomMargin = Ui.dp(c, 22);
            box.addView(row, rp);
        }
        return box;
    }

    /** A single skeleton row of 2:3 posters, used as a subtle pagination footer on Discover. */
    public static LinearLayout footerRow(Context c, int columns, int cardDp, int gapXDp, int leftDp) {
        LinearLayout row = new LinearLayout(c);
        row.setPadding(Ui.dp(c, leftDp), Ui.dp(c, 8), 0, Ui.dp(c, 16));
        int w = Ui.dp(c, cardDp), h = Math.round(w * 1.5f);
        for (int i = 0; i < columns; i++) row.addView(block(c, w, h, Ui.CARD_RADIUS, gapXDp, 0));
        return row;
    }

    /** Three lines of text, the last one shorter, as a title's description. */
    public static LinearLayout lines(Context c) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int w = c.getResources().getDisplayMetrics().widthPixels;
        for (int i = 0; i < 3; i++) box.addView(block(c, w * (i < 2 ? 42 : 26) / 100, Ui.dp(c, 12), 4, 0, 10));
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

    /** Source-card skeletons inside the Sources panel while addons answer. */
    public static LinearLayout sources(Context c, int count) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(c, 12), 0, 0);
        for (int i = 0; i < count; i++) {
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(c, 14);
            card.setPadding(p, Ui.dp(c, 12), p, Ui.dp(c, 12));
            card.setBackground(Ui.round(Ui.SURFACE, Ui.dp(c, Ui.RADIUS), 0, 0));
            card.addView(block(c, Ui.dp(c, 180), Ui.dp(c, 15), 4, 0, 8));
            card.addView(block(c, Ui.dp(c, 240), Ui.dp(c, 11), 4, 0, 8));
            card.addView(block(c, Ui.dp(c, 130), Ui.dp(c, 11), 4, 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(c, 8);
            box.addView(card, lp);
        }
        return box;
    }

    /** Shows (pulsing) or hides a skeleton; a hidden one stops its animation. */
    public static void show(View v, boolean on) {
        Object old = v.getTag();
        if (old instanceof ValueAnimator) { ((ValueAnimator) old).cancel(); v.setTag(null); }
        v.setAlpha(1f);
        v.setVisibility(on ? View.VISIBLE : View.GONE);
        if (!on) { v.setLayerType(View.LAYER_TYPE_NONE, null); return; }
        if (!Ui.animationsOn()) { v.setLayerType(View.LAYER_TYPE_NONE, null); return; }
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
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
