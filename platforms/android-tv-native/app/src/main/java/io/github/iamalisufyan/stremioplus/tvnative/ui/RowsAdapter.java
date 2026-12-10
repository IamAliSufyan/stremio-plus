package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.App;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;

import java.util.List;

/**
 * Rows of cards, one under the other; each row is its own sideways list. As on Netflix, rows without
 * focus have a dimmed title, and the focused row shows the focused title's details under its cards.
 */
public final class RowsAdapter extends RecyclerView.Adapter<RowsAdapter.Holder> {
    private final List<HomeRows.Row> rows;
    private final PosterAdapter.Listener listener;
    private final RecyclerView.RecycledViewPool posters = new RecyclerView.RecycledViewPool();
    /** The poster each row had focused last, so coming back to a row lands on it again. */
    public final int[] remembered;
    /** The row with focus (-1: none) and the details shown under it. */
    private int current = -1;
    private CharSequence detailMeta = "", detailText = "";

    public RowsAdapter(List<HomeRows.Row> rows, PosterAdapter.Listener listener) {
        this.rows = rows; this.listener = listener;
        remembered = new int[rows.size()];
        posters.setMaxRecycledViews(0, 24);
    }

    public HomeRows.Row row(int i) { return rows.get(i); }
    public void setRow(int i, HomeRows.Row r) { rows.set(i, r); }
    @Override public int getItemCount() { return rows.size(); }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        Context c = parent.getContext();
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        box.setClipChildren(false);
        box.setClipToPadding(false);
        TextView title = Ui.text(c, Ui.ROW, Ui.FOCUS, true, 1);
        title.setPadding(Ui.dp(c, Ui.EDGE), 0, 0, Ui.dp(c, 12));
        box.addView(title);
        RecyclerView list = new RowList(c);
        list.setAccessibilityDelegateCompat(null);   // its helper does a lot of work on every focus move
        // Room after the last card, so even the last one can sit at the left edge when focused.
        int tail = c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, Ui.EDGE) - Ui.dp(c, PosterAdapter.CARD_WIDE) - Ui.dp(c, PosterAdapter.GAP);
        list.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(android.graphics.Rect out, View v, RecyclerView parent, RecyclerView.State state) {
                int pos = parent.getChildAdapterPosition(v);
                if (pos != RecyclerView.NO_POSITION && pos == state.getItemCount() - 1) out.right = Math.max(0, tail);
            }
        });
        list.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        list.setRecycledViewPool(posters);
        list.setItemAnimator(null);
        list.setClipChildren(false);
        list.setClipToPadding(true);            // cards scrolled past the left edge stay hidden, as on Netflix
        list.setPadding(Ui.dp(c, Ui.EDGE), 0, 0, 0);       // the row runs to the right edge of the screen
        list.setHasFixedSize(true);
        list.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        // A fixed height: a card widening on focus then re-lays only this row, not every row on screen.
        box.addView(list, new LinearLayout.LayoutParams(-1, Ui.dp(c, PosterAdapter.CARD_H)));
        // Details of the focused title, under the focused row only.
        LinearLayout details = new LinearLayout(c);
        details.setOrientation(LinearLayout.VERTICAL);
        // Not read out by accessibility services (the card says the title's name); text changes here
        // would otherwise send an event to every running service on each move.
        details.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        details.setPadding(Ui.dp(c, Ui.EDGE), Ui.dp(c, 12), Ui.dp(c, Ui.EDGE), 0);
        TextView meta = Ui.text(c, Ui.META, Ui.FOCUS, true, 1);
        TextView text = Ui.text(c, Ui.BODY, Ui.TEXT_DIM, false, 3);
        text.setLineSpacing(Ui.dp(c, 4), 1f);
        text.setPadding(0, Ui.dp(c, 10), 0, 0);
        // Fixed sizes too, so new details only redraw these lines instead of re-laying the page.
        details.addView(meta, new LinearLayout.LayoutParams(-1, (int) Math.ceil(meta.getPaint().getFontMetrics(null))));
        int lines = (int) Math.ceil(3 * (text.getPaint().getFontMetrics(null) + Ui.dp(c, 4)) + text.getPaddingTop());
        details.addView(text, new LinearLayout.LayoutParams(c.getResources().getDisplayMetrics().widthPixels * 46 / 100, lines));
        box.addView(details);
        box.setPadding(0, 0, 0, Ui.dp(c, 24));
        return new Holder(box, title, list, details, meta, text);
    }

    @Override public void onBindViewHolder(Holder h, int position) {
        HomeRows.Row r = rows.get(position);
        h.title.setText(r.title);
        applyCurrent(h, position);
        h.list.setAdapter(new PosterAdapter(h.itemView.getContext(), position, r, listener));
        ((LinearLayoutManager) h.list.getLayoutManager()).scrollToPositionWithOffset(remembered[position], 0);
    }

    /** Ratings were looked up: redraw the badges of the rows on screen. */
    public static void refreshBadges(RecyclerView rowsList) {
        for (int i = 0; i < rowsList.getChildCount(); i++) {
            RecyclerView.ViewHolder h = rowsList.getChildViewHolder(rowsList.getChildAt(i));
            if (!(h instanceof Holder)) continue;
            RecyclerView.Adapter<?> a = ((Holder) h).list.getAdapter();
            if (a != null) a.notifyItemRangeChanged(0, a.getItemCount(), PosterAdapter.BADGE);
        }
    }

    private void applyCurrent(Holder h, int position) {
        boolean on = position == current;
        h.title.setAlpha(on || current < 0 ? 1f : Ui.ROW_IDLE_ALPHA);
        h.details.setVisibility(on && (detailMeta.length() > 0 || detailText.length() > 0) ? View.VISIBLE : View.GONE);
        if (on) {
            h.meta.setText(detailMeta);
            h.meta.setVisibility(detailMeta.length() > 0 ? View.VISIBLE : View.INVISIBLE);
            h.text.setText(detailText);
        }
    }

    /** Marks the row with focus (-1: none) and redraws the rows on screen. */
    public void setCurrent(RecyclerView rowsList, int row) {
        if (row == current) return;
        current = row;
        redraw(rowsList);
    }

    private int detailsAsked;

    /**
     * The focused title's details, shown under the focused row. Laying out three lines of text takes
     * about 25 ms on the TV, so the text is measured on a background thread first (Android 10+).
     */
    public void setDetails(RecyclerView rowsList, CharSequence meta, CharSequence text) {
        CharSequence m = meta == null ? "" : meta, t = text == null ? "" : text;
        int asked = ++detailsAsked;
        Holder h = currentHolder(rowsList);
        if (android.os.Build.VERSION.SDK_INT < 29 || h == null) { detailMeta = m; detailText = t; redraw(rowsList); return; }
        android.text.PrecomputedText.Params mp = h.meta.getTextMetricsParams(), tp = h.text.getTextMetricsParams();
        App.io().execute(() -> {
            CharSequence pm = android.text.PrecomputedText.create(m, mp), pt = android.text.PrecomputedText.create(t, tp);
            App.main(() -> {
                if (asked != detailsAsked) return;            // the user has moved on
                detailMeta = pm; detailText = pt;
                Holder now = currentHolder(rowsList);
                if (now != null) applyCurrent(now, current);
            });
        });
    }

    private Holder currentHolder(RecyclerView rowsList) {
        if (current < 0) return null;
        RecyclerView.ViewHolder h = rowsList.findViewHolderForAdapterPosition(current);
        return h instanceof Holder ? (Holder) h : null;
    }

    private void redraw(RecyclerView rowsList) {
        for (int i = 0; i < rowsList.getChildCount(); i++) {
            RecyclerView.ViewHolder h = rowsList.getChildViewHolder(rowsList.getChildAt(i));
            if (h instanceof Holder && h.getBindingAdapterPosition() != RecyclerView.NO_POSITION) applyCurrent((Holder) h, h.getBindingAdapterPosition());
        }
    }

    public static final class Holder extends RecyclerView.ViewHolder {
        public final TextView title; public final RecyclerView list;
        final View details; final TextView meta, text;
        Holder(LinearLayout v, TextView title, RecyclerView list, View details, TextView meta, TextView text) {
            super(v); this.title = title; this.list = list; this.details = details; this.meta = meta; this.text = text;
        }
    }
}
