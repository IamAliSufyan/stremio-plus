package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;

import java.util.Set;

/**
 * Title cards of fixed size (no width re-layout on focus):
 * - Portrait rows (~6 across) and grids (Discover, Library, Search, More like this).
 * - 16:9 landscape row (~4 across) for Continue watching, with optional subtitle below the picture.
 * Focused cards show dual-ring focus plus lightweight GPU scale (Ui.scaleOnFocus).
 */
public final class PosterAdapter extends RecyclerView.Adapter<PosterAdapter.Holder> {
    public interface Listener {
        void onFocus(int row, int position, MetaItem item);
        void onOpen(int row, int position, MetaItem item);
        default boolean onLongPress(int row, int position, MetaItem item) { return false; }
    }

    /** Fixed portrait row card (~6 across on 960 dp TV) and 16:9 Continue watching card (~4 across, +22 dp subtitle). */
    public static final int CARD_W = 138, CARD_H = 207, GAP = 12;
    public static final int CW_W = 214, CW_PIC_H = 120, CW_H = 142;

    private int row;
    private HomeRows.Row data;
    private final Listener listener;
    private final boolean landscape;
    private final int width, height, rightGap;
    private Set<String> watchedIds;

    /** A Home row: fixed portrait posters, or 16:9 landscape cards when data.landscape is true. */
    public PosterAdapter(Context c, int row, HomeRows.Row data, Listener listener) {
        this.row = row; this.data = data; this.listener = listener;
        this.landscape = data.landscape;
        width = Ui.dp(c, landscape ? CW_W : CARD_W);
        height = Ui.dp(c, landscape ? CW_H : CARD_H);
        rightGap = Ui.dp(c, GAP);
        setHasStableIds(true);
    }

    /** 2:3 posters widthDp wide (grids and More like this). */
    public PosterAdapter(Context c, int row, HomeRows.Row data, Listener listener, int widthDp) {
        this.row = row; this.data = data; this.listener = listener;
        this.landscape = false;
        width = Ui.dp(c, widthDp);
        height = Math.round(width * 1.5f);
        rightGap = Ui.dp(c, 8);
        setHasStableIds(true);
    }

    public void setRowIndex(int row) { this.row = row; }
    public void setData(HomeRows.Row data) { this.data = data; notifyDataSetChanged(); }
    public void setWatchedIds(Set<String> watchedIds) { this.watchedIds = watchedIds; }
    public MetaItem item(int position) { return data.items.get(position); }
    public boolean isLandscape() { return landscape; }

    @Override public int getItemCount() { return data.items.size(); }

    @Override public long getItemId(int position) {
        MetaItem m = data.items.get(position);
        return stableId(m.type, m.id);
    }

    public static long stableId(String a, String b) {
        long h = 0xcbf29ce484222325L;
        if (a != null) for (int i = 0; i < a.length(); i++) { h ^= a.charAt(i); h *= 0x100000001b3L; }
        h ^= ':'; h *= 0x100000001b3L;
        if (b != null) for (int i = 0; i < b.length(); i++) { h ^= b.charAt(i); h *= 0x100000001b3L; }
        return h;
    }

    @Override public int getItemViewType(int position) { return landscape ? 1 : 0; }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        Context c = parent.getContext();
        CardView card = new CardView(c);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(width, height);
        lp.rightMargin = rightGap;
        card.setLayoutParams(lp);
        card.setLandscape(landscape);
        Holder h = new Holder(card);
        card.setOnFocusChangeListener((v, focused) -> {
            Ui.scaleOnFocus(v, focused);
            int pos = h.getBindingAdapterPosition();
            if (focused && pos != RecyclerView.NO_POSITION && pos < data.items.size()) {
                listener.onFocus(row, pos, data.items.get(pos));
            }
        });
        card.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION && pos < data.items.size()) listener.onOpen(row, pos, data.items.get(pos));
        });
        card.setOnLongClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            return pos != RecyclerView.NO_POSITION && pos < data.items.size() && listener.onLongPress(row, pos, data.items.get(pos));
        });
        return h;
    }

    /** Only the IMDb badge or watched mark changed. */
    public static final Object BADGE = new Object(), WATCHED = new Object();

    @Override public void onBindViewHolder(Holder h, int position, java.util.List<Object> payloads) {
        if (!payloads.isEmpty()) {
            MetaItem m = data.items.get(position);
            if (payloads.contains(BADGE)) h.card.setBadge(io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("badges") ? Ratings.of(m) : null);
            if (payloads.contains(WATCHED)) h.card.setWatched(watchedIds != null && watchedIds.contains(m.id));
            return;
        }
        onBindViewHolder(h, position);
    }

    @Override public void onBindViewHolder(Holder h, int position) {
        MetaItem m = data.items.get(position);
        CardView card = h.card;
        card.setContentDescription(m.name);
        card.setName(m.name);
        card.setSeries("series".equals(m.type));
        card.setLandscape(landscape);
        if (!card.isFocused() && (card.getScaleX() != 1f || card.getScaleY() != 1f)) {
            card.animate().cancel();
            card.setScaleX(1f);
            card.setScaleY(1f);
        }
        String img = data.thumbs != null && position < data.thumbs.size() && data.thumbs.get(position) != null
            ? data.thumbs.get(position)
            : landscape ? m.wideImage() : (m.poster != null ? m.poster : m.wideImage());
        Images.load(card.posterSlot, img, width, ok -> card.invalidate());
        card.setBadge(io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("badges") ? Ratings.of(m) : null);
        card.setWatched(watchedIds != null && watchedIds.contains(m.id));
        card.setProgress(data.progress != null && position < data.progress.size() ? Math.max(0, data.progress.get(position)) : 0);
        card.setSubtitle(data.subtitles != null && position < data.subtitles.size() ? data.subtitles.get(position) : null);
    }

    @Override public void onViewRecycled(Holder h) {
        if (h.card.getScaleX() != 1f || h.card.getScaleY() != 1f) {
            h.card.animate().cancel();
            h.card.setScaleX(1f);
            h.card.setScaleY(1f);
        }
        Images.load(h.card.posterSlot, null, 0);
    }

    public static final class Holder extends RecyclerView.ViewHolder {
        final CardView card;
        Holder(CardView v) { super(v); card = v; }
    }
}
