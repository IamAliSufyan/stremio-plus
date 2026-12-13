package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Rows of fixed-size cards, one under the other; each row is its own sideways list.
 * Portrait rows (~6 across) and 16:9 Continue watching (~4 across) keep stable IDs and
 * recycled view pools so filter changes do not flash posters.
 */
public final class RowsAdapter extends RecyclerView.Adapter<RowsAdapter.Holder> {
    private static final int TYPE_PORTRAIT = 0, TYPE_LANDSCAPE = 1;

    private List<HomeRows.Row> rows;
    private final PosterAdapter.Listener listener;
    private final RecyclerView.RecycledViewPool posters = new RecyclerView.RecycledViewPool();
    /** Last focused card index per row title, so coming back to a row (or filtering) remembers it. */
    private final Map<String, Integer> rememberedByTitle = new HashMap<>();
    private Set<String> watchedIds;
    /** The row with focus (-1: none). */
    private int current = -1;

    public RowsAdapter(List<HomeRows.Row> rows, PosterAdapter.Listener listener) {
        this.rows = new ArrayList<>(rows);
        this.listener = listener;
        posters.setMaxRecycledViews(TYPE_PORTRAIT, 24);
        posters.setMaxRecycledViews(TYPE_LANDSCAPE, 10);
        setHasStableIds(true);
    }

    public HomeRows.Row row(int i) { return rows.get(i); }
    public void setRow(int i, HomeRows.Row r) { rows.set(i, r); }

    public void setRows(List<HomeRows.Row> newRows) {
        this.rows = new ArrayList<>(newRows);
        notifyDataSetChanged();
    }

    public void setWatchedIds(Set<String> ids) { this.watchedIds = ids; }

    public int remembered(int row) {
        if (row < 0 || row >= rows.size()) return 0;
        Integer p = rememberedByTitle.get(rows.get(row).title);
        int size = rows.get(row).items.size();
        return p == null || size == 0 ? 0 : Math.max(0, Math.min(p, size - 1));
    }

    public void remember(int row, int pos) {
        if (row < 0 || row >= rows.size()) return;
        rememberedByTitle.put(rows.get(row).title, Math.max(0, pos));
    }

    @Override public int getItemCount() { return rows.size(); }
    @Override public int getItemViewType(int position) { return rows.get(position).landscape ? TYPE_LANDSCAPE : TYPE_PORTRAIT; }
    @Override public long getItemId(int position) { return PosterAdapter.stableId("row", rows.get(position).title); }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        Context c = parent.getContext();
        boolean landscape = viewType == TYPE_LANDSCAPE;
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        box.setClipChildren(false);
        box.setClipToPadding(false);
        TextView title = Ui.text(c, Ui.ROW, Ui.FOCUS, true, 1);
        title.setPadding(Ui.dp(c, Ui.EDGE), 0, 0, Ui.dp(c, 10));
        box.addView(title);
        RecyclerView list = new RowList(c);
        list.setAccessibilityDelegateCompat(null);
        list.setLayoutManager(new LinearLayoutManager(c, LinearLayoutManager.HORIZONTAL, false));
        list.setRecycledViewPool(posters);
        list.setItemAnimator(null);
        list.setClipChildren(false);
        list.setClipToPadding(false);
        // 6 dp vertical padding gives focused 1.04x cards room so the outer focus ring is never clipped.
        int padV = Ui.dp(c, 6);
        list.setPadding(Ui.dp(c, Ui.EDGE), padV, Ui.dp(c, Ui.EDGE), padV);
        list.setHasFixedSize(true);
        list.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        int cardH = Ui.dp(c, landscape ? PosterAdapter.CW_H : PosterAdapter.CARD_H) + 2 * padV;
        box.addView(list, new LinearLayout.LayoutParams(-1, cardH));
        box.setPadding(0, 0, 0, Ui.dp(c, 18));
        return new Holder(box, title, list);
    }

    @Override public void onBindViewHolder(Holder h, int position) {
        HomeRows.Row r = rows.get(position);
        h.title.setText(r.title);
        applyCurrent(h, position);
        RecyclerView.Adapter<?> existing = h.list.getAdapter();
        if (existing instanceof PosterAdapter && ((PosterAdapter) existing).isLandscape() == r.landscape) {
            PosterAdapter pa = (PosterAdapter) existing;
            pa.setRowIndex(position);
            pa.setWatchedIds(watchedIds);
            pa.setData(r);
        } else {
            PosterAdapter pa = new PosterAdapter(h.itemView.getContext(), position, r, listener);
            pa.setWatchedIds(watchedIds);
            h.list.setAdapter(pa);
        }
        ((LinearLayoutManager) h.list.getLayoutManager()).scrollToPositionWithOffset(remembered(position), 0);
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

    /** Watched state changed: redraw watched ticks on visible rows. */
    public static void refreshWatched(RecyclerView rowsList, Set<String> watchedIds) {
        for (int i = 0; i < rowsList.getChildCount(); i++) {
            RecyclerView.ViewHolder h = rowsList.getChildViewHolder(rowsList.getChildAt(i));
            if (!(h instanceof Holder)) continue;
            RecyclerView.Adapter<?> a = ((Holder) h).list.getAdapter();
            if (a instanceof PosterAdapter) {
                ((PosterAdapter) a).setWatchedIds(watchedIds);
                a.notifyItemRangeChanged(0, a.getItemCount(), PosterAdapter.WATCHED);
            }
        }
    }

    private void applyCurrent(Holder h, int position) {
        boolean on = position == current;
        h.title.setAlpha(on || current < 0 ? 1f : Ui.ROW_IDLE_ALPHA);
    }

    /** Marks the row with focus (-1: none) and redraws the rows on screen. */
    public void setCurrent(RecyclerView rowsList, int row) {
        if (row == current) return;
        current = row;
        for (int i = 0; i < rowsList.getChildCount(); i++) {
            RecyclerView.ViewHolder h = rowsList.getChildViewHolder(rowsList.getChildAt(i));
            if (h instanceof Holder && h.getBindingAdapterPosition() != RecyclerView.NO_POSITION) {
                applyCurrent((Holder) h, h.getBindingAdapterPosition());
            }
        }
    }

    public static final class Holder extends RecyclerView.ViewHolder {
        public final TextView title;
        public final RecyclerView list;
        Holder(LinearLayout v, TextView title, RecyclerView list) {
            super(v); this.title = title; this.list = list;
        }
    }
}
