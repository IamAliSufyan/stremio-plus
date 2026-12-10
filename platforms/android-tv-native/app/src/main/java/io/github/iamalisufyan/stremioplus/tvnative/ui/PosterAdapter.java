package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.view.ViewGroup;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;

/**
 * Title cards, as on Netflix's 2025 TV app.
 * A row (Home, Search, Library): tall poster cards; the focused one widens to 16:9 at the same height,
 * shows the title's wide picture with its logo at the bottom left, and moves to the row's left edge.
 * A grid (Discover, More like this): 2:3 posters of a given width.
 * Both: IMDb badge top right, a progress bar for Continue watching, a thin white outline on focus.
 */
public final class PosterAdapter extends RecyclerView.Adapter<PosterAdapter.Holder> {
    public interface Listener {
        void onFocus(int row, int position, MetaItem item);
        void onOpen(int row, int position, MetaItem item);
    }

    /** Row cards in dp (Netflix: 311x505 px tall, 906x509 px focused, at 2 px per dp). */
    public static final int CARD_W = 155, CARD_H = 252, CARD_WIDE = 448, GAP = 9;

    private final int row;
    private HomeRows.Row data;
    private final Listener listener;
    private final boolean grid;
    private final int width, height, wide;

    /** A row of cards that widen on focus. */
    public PosterAdapter(Context c, int row, HomeRows.Row data, Listener listener) {
        this.row = row; this.data = data; this.listener = listener;
        grid = false;
        width = Ui.dp(c, CARD_W);
        height = Ui.dp(c, CARD_H);
        wide = Ui.dp(c, CARD_WIDE);
    }

    /** 2:3 posters widthDp wide (grids). */
    public PosterAdapter(Context c, int row, HomeRows.Row data, Listener listener, int widthDp) {
        this.row = row; this.data = data; this.listener = listener;
        grid = true;
        width = wide = Ui.dp(c, widthDp);
        height = Math.round(width * 1.5f);
    }

    public void setData(HomeRows.Row data) { this.data = data; notifyDataSetChanged(); }
    public MetaItem item(int position) { return data.items.get(position); }

    @Override public int getItemCount() { return data.items.size(); }

    @Override public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        Context c = parent.getContext();
        CardView card = new CardView(c);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(width, height);
        lp.rightMargin = Ui.dp(c, grid ? 8 : GAP);
        card.setLayoutParams(lp);
        Holder h = new Holder(card);
        card.setOnFocusChangeListener((v, focused) -> {
            int pos = h.getBindingAdapterPosition();
            if (pos == RecyclerView.NO_POSITION) return;
            if (!grid) {
                setWide(h, focused, data.items.get(pos));
                // The focused card sits at the row's left edge, as on Netflix.
                if (focused && v.getParent() instanceof RecyclerView) {
                    RecyclerView list = (RecyclerView) v.getParent();
                    if (v.getLeft() != list.getPaddingLeft())
                        ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(pos, 0);
                }
            }
            if (focused) listener.onFocus(row, pos, data.items.get(pos));
        });
        card.setOnClickListener(v -> {
            int pos = h.getBindingAdapterPosition();
            if (pos != RecyclerView.NO_POSITION) listener.onOpen(row, pos, data.items.get(pos));
        });
        return h;
    }

    /** Widens a row card to 16:9 (focused) or back to a tall poster; the wide picture is loaded only while focused. */
    private void setWide(Holder h, boolean on, MetaItem m) {
        if (h.wideNow == on) return;
        h.wideNow = on;
        CardView card = h.card;
        ViewGroup.LayoutParams lp = card.getLayoutParams();
        lp.width = on ? wide : width;
        card.setLayoutParams(lp);
        card.setWide(on);
        if (on) {
            card.setName(m.name);
            card.setLogoShown(false);
            Images.load(card.wideSlot, m.wideImage(), wide, ok -> card.invalidate(), true);
            Images.load(card.logoSlot, m.logoImage(), wide * 45 / 100, card::setLogoShown);
        } else {
            Images.load(card.wideSlot, null, 0);
            Images.load(card.logoSlot, null, 0);
        }
    }

    /** Only the IMDb badge changed (a rating was looked up). */
    public static final Object BADGE = new Object();

    @Override public void onBindViewHolder(Holder h, int position, java.util.List<Object> payloads) {
        if (!payloads.isEmpty() && payloads.contains(BADGE)) { h.card.setBadge(io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("badges") ? Ratings.of(data.items.get(position)) : null); return; }
        onBindViewHolder(h, position);
    }

    @Override public void onBindViewHolder(Holder h, int position) {
        MetaItem m = data.items.get(position);
        CardView card = h.card;
        card.setContentDescription(m.name);
        card.setName(m.name);
        h.wideNow = !card.isFocused();       // forces setWide to apply the state below
        setWide(h, !grid && card.isFocused(), m);
        Images.load(card.posterSlot, m.poster != null ? m.poster : m.wideImage(), width, ok -> card.invalidate());
        card.setBadge(io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("badges") ? Ratings.of(m) : null);
        card.setProgress(data.progress == null ? 0 : Math.max(0, data.progress.get(position)));
    }

    @Override public void onViewRecycled(Holder h) {
        Images.load(h.card.posterSlot, null, 0);
        Images.load(h.card.wideSlot, null, 0);
        Images.load(h.card.logoSlot, null, 0);
    }

    public static final class Holder extends RecyclerView.ViewHolder {
        final CardView card;
        boolean wideNow;
        Holder(CardView v) { super(v); card = v; }
    }
}
