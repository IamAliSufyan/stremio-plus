package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.Filter;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

/**
 * Discover: type, catalog, genre, sort, watched and quick genre chips above a fixed-height
 * 2-line preview strip and a 6-column poster grid with top fade and pagination skeleton.
 */
public final class DiscoverActivity extends Activity implements PosterAdapter.Listener {
    private static final int COLUMNS = 6, PAGE_TIMEOUT = 10000;

    private TopBar bar;
    private LinearLayout filters;
    private TextView typeButton, catalogButton, genreButton, sortButton, watchedButton, message;
    private final List<TextView> quickGenreChips = new ArrayList<>();
    private final List<String> quickGenreNames = new ArrayList<>();
    private TextView previewTitle, previewDesc;
    private RecyclerView grid;
    private PosterAdapter adapter;
    private int cardWidthDp;
    private View skeleton, footerSkeleton;

    private final List<String> types = new ArrayList<>();
    private final List<Addon> owners = new ArrayList<>();
    private final List<Addon.Catalog> catalogs = new ArrayList<>();
    private String type;
    private int catalog;
    private String genre;
    private final Filter filter = new Filter();

    private final List<MetaItem> loaded = new ArrayList<>();
    private boolean loading, ended;
    private int autoPages;
    private static final int MAX_AUTO_PAGES = 5;
    private int generation;
    private Future<?> job;
    private long lastOpen;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Store.addons.isEmpty() && io.github.iamalisufyan.stremioplus.tvnative.data.Account.authKey() != null) {
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        SharedPreferences p = App.prefs();
        filter.byRating = p.getBoolean("discover.sort", false);
        filter.watched = p.getString("discover.watched", Filter.ALL);
        if (!Features.on("discoverSort")) filter.byRating = false;
        if (!Features.on("hideWatched")) filter.watched = Filter.ALL;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, TopBar.DISCOVER, () -> typeButton.requestFocus());
        root.addView(bar.view);

        filters = new LinearLayout(this);
        filters.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 18), Ui.dp(this, Ui.EDGE), 0);
        filters.setClipToPadding(false);
        typeButton = Ui.dropdown(filterButton(0));
        catalogButton = Ui.dropdown(filterButton(0));
        genreButton = Ui.dropdown(filterButton(0));
        sortButton = filterButton(R.drawable.ic_arrow_down_wide_narrow);
        watchedButton = filterButton(R.drawable.ic_eye);
        Ui.onOk(typeButton, this::pickType);
        Ui.onOk(catalogButton, this::pickCatalog);
        Ui.onOk(genreButton, this::pickGenre);
        Ui.onOk(sortButton, () -> { filter.byRating = !filter.byRating; saveChoices(); labels(); refilter(); });
        Ui.onOk(watchedButton, () -> { filter.nextWatched(); autoPages = 0; saveChoices(); labels(); refilter(); });
        if (!Features.on("discoverSort")) sortButton.setVisibility(View.GONE);
        if (!Features.on("hideWatched")) watchedButton.setVisibility(View.GONE);
        root.addView(filters, new LinearLayout.LayoutParams(-1, -2));

        // Fixed-height 2-line preview strip so nothing shifts as focus moves across the grid.
        LinearLayout preview = new LinearLayout(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 10), Ui.dp(this, Ui.EDGE), 0);
        previewTitle = Ui.text(this, Ui.META, Ui.FOCUS, true, 1);
        previewDesc = Ui.text(this, Ui.SMALL + 1, Ui.TEXT_DIM, false, 1);
        previewDesc.setPadding(0, Ui.dp(this, 2), 0, 0);
        preview.addView(previewTitle, new LinearLayout.LayoutParams(-1, -2));
        preview.addView(previewDesc, new LinearLayout.LayoutParams(-1, -2));
        root.addView(preview, new LinearLayout.LayoutParams(-1,
            Math.round(Ui.dp(this, 48) * Math.max(1f, getResources().getConfiguration().fontScale))));   // the TV's own text size counts

        float screenDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        cardWidthDp = (int) ((screenDp - 2 * Ui.EDGE - COLUMNS * 12) / COLUMNS);

        FrameLayout content = new FrameLayout(this);
        message = Ui.text(this, 17, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        message.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 70), Ui.dp(this, Ui.EDGE), 0);
        content.addView(message, new FrameLayout.LayoutParams(-1, -2));

        skeleton = Skeleton.grid(this, COLUMNS, cardWidthDp, 12, 12, Ui.EDGE, 16, 3);
        content.addView(skeleton, new FrameLayout.LayoutParams(-1, -2));
        Skeleton.show(skeleton, false);

        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, COLUMNS));
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 16), Ui.dp(this, Ui.EDGE - 12), Ui.dp(this, 48));
        int gap = Ui.dp(this, 12);
        grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(Rect out, View view, RecyclerView parent, RecyclerView.State s) { out.bottom = gap; }
        });
        content.addView(grid, new FrameLayout.LayoutParams(-1, -1));

        // 10 dp static top fade (above the first row and its focus ring) so posters scrolling under the chips/preview are never cut hard.
        View topFade = new View(this);
        topFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Ui.BG, Ui.BG & 0x00FFFFFF}));
        content.addView(topFade, new FrameLayout.LayoutParams(-1, Ui.dp(this, 10), Gravity.TOP));

        footerSkeleton = Skeleton.footerRow(this, COLUMNS, cardWidthDp, 12, Ui.EDGE);
        content.addView(footerSkeleton, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        Skeleton.show(footerSkeleton, false);

        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        for (Addon a : Store.addons) for (Addon.Catalog c : a.catalogs) if (c.discoverable && !types.contains(c.type)) types.add(c.type);
        types.sort((x, y) -> rank(x) - rank(y));
        if (types.isEmpty()) {
            filters.setVisibility(View.GONE);
            message.setText(io.github.iamalisufyan.stremioplus.tvnative.data.Account.authKey() == null
                ? "Sign in to browse catalogs."
                : "Your addons have no catalogs to browse.");
            bar.currentItem().requestFocus();
            return;
        }
        type = p.getString("discover.type", types.get(0));
        if (!types.contains(type)) type = types.get(0);
        chooseType(type, p.getString("discover.catalog", ""), p.getString("discover.genre", null));
        typeButton.requestFocus();
    }

    private static int rank(String t) { return t.equals("movie") ? 0 : t.equals("series") ? 1 : 2; }

    private TextView filterButton(int icon) {
        TextView b = Ui.filterChip(this, icon);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 10);
        filters.addView(b, lp);
        return b;
    }

    // ---- Choices ---------------------------------------------------------------------------

    private void chooseType(String t, String catalogKey, String g) {
        type = t;
        owners.clear();
        catalogs.clear();
        for (Addon a : Store.addons) for (Addon.Catalog c : a.catalogs) {
            if (!c.discoverable || !c.type.equals(t)) continue;
            owners.add(a);
            catalogs.add(c);
        }
        catalog = 0;
        for (int i = 0; i < catalogs.size(); i++) if (key(i).equals(catalogKey)) catalog = i;
        Addon.Catalog c = catalogs.get(catalog);
        genre = g != null && c.genres.contains(g) ? g : c.genreRequired ? c.genres.get(0) : null;
        saveChoices();
        labels();
        reload();
    }

    private String key(int i) { return owners.get(i).transportUrl + "|" + catalogs.get(i).id; }

    private void pickType() {
        List<String> names = new ArrayList<>();
        for (String t : types) names.add(typeName(t));
        Choice.show(this, "Type", names, types.indexOf(type), i -> { if (!types.get(i).equals(type)) chooseType(types.get(i), "", null); });
    }

    private void pickCatalog() {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < catalogs.size(); i++) names.add(catalogName(i));
        Choice.show(this, "Catalog", names, catalog, i -> {
            if (i == catalog) return;
            catalog = i;
            Addon.Catalog c = catalogs.get(i);
            if (genre != null && !c.genres.contains(genre)) genre = null;
            if (genre == null && c.genreRequired) genre = c.genres.get(0);
            saveChoices();
            labels();
            reload();
        });
    }

    private void pickGenre() {
        Addon.Catalog c = catalogs.get(catalog);
        List<String> names = new ArrayList<>();
        if (!c.genreRequired) names.add("All genres");
        names.addAll(c.genres);
        int at = genre == null ? 0 : names.indexOf(genre);
        Choice.show(this, "Genre", names, at, i -> {
            String g = !c.genreRequired && i == 0 ? null : names.get(i);
            if (g == null ? genre == null : g.equals(genre)) return;
            genre = g;
            saveChoices();
            labels();
            reload();
        });
    }

    private String catalogName(int i) {
        String n = catalogs.get(i).name;
        long same = 0;
        for (Addon.Catalog c : catalogs) if (c.name.equals(n)) same++;
        return same > 1 || Store.addons.size() > 1 ? owners.get(i).name + " · " + n : n;
    }

    private static String typeName(String t) {
        return t.equals("movie") ? "Movies" : t.equals("series") ? "Series" : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private void labels() {
        typeButton.setText(typeName(type));
        catalogButton.setText(catalogName(catalog));
        Addon.Catalog c = catalogs.get(catalog);
        genreButton.setText(genre == null ? "All genres" : genre);
        genreButton.setVisibility(c.genres.isEmpty() ? View.GONE : View.VISIBLE);
        Ui.setChipActive(genreButton, genre != null && !c.genreRequired);

        sortButton.setText(filter.byRating ? "Sorted by IMDb" : "Sort by IMDb");
        Ui.setIcon(sortButton, filter.byRating ? R.drawable.ic_check : R.drawable.ic_arrow_down_wide_narrow);
        Ui.setChipActive(sortButton, filter.byRating);

        watchedButton.setText(filter.watchedLabel());
        int wIcon = Filter.HIDE.equals(filter.watched) ? R.drawable.ic_eye_off
            : Filter.ONLY.equals(filter.watched) ? R.drawable.ic_check : R.drawable.ic_eye;
        Ui.setIcon(watchedButton, wIcon);
        Ui.setChipActive(watchedButton, !Filter.ALL.equals(filter.watched));

        rebuildQuickGenres(c);
    }

    /** Adds quick genre chips on the same line only while they fit without overflowing. */
    private void rebuildQuickGenres(Addon.Catalog c) {
        boolean focusWasQuick = false;
        View cur = getCurrentFocus();
        for (TextView q : quickGenreChips) {
            if (q == cur) focusWasQuick = true;
            filters.removeView(q);
        }
        quickGenreChips.clear();
        quickGenreNames.clear();
        if (c.genres.isEmpty()) return;

        int maxW = getResources().getDisplayMetrics().widthPixels - 2 * Ui.dp(this, Ui.EDGE);
        int usedW = 0;
        int gap = Ui.dp(this, 10);
        for (int i = 0; i < filters.getChildCount(); i++) {
            View child = filters.getChildAt(i);
            if (child.getVisibility() == View.GONE) continue;
            child.measure(0, 0);
            usedW += child.getMeasuredWidth() + gap;
        }
        for (String g : c.genres) {
            if (quickGenreChips.size() >= 4) break;
            TextView chip = Ui.filterChip(this, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            chip.setText(g);
            chip.measure(0, 0);
            int w = chip.getMeasuredWidth() + Ui.dp(this, 8);
            if (usedW + w > maxW) break;
            usedW += w;
            Ui.setChipActive(chip, g.equals(genre));
            Ui.onOk(chip, () -> {
                String next = g.equals(genre) && !c.genreRequired ? null : g;
                if (next == null ? genre == null : next.equals(genre)) return;
                genre = next;
                saveChoices();
                labels();
                reload();
            });
            filters.addView(chip, lp);
            quickGenreChips.add(chip);
            quickGenreNames.add(g);
        }
        if (focusWasQuick && !quickGenreChips.isEmpty()) quickGenreChips.get(0).requestFocus();
    }

    private void saveChoices() {
        App.prefs().edit().putString("discover.type", type)
            .putString("discover.catalog", catalogs.isEmpty() ? "" : key(catalog))
            .putString("discover.genre", genre)
            .putBoolean("discover.sort", filter.byRating)
            .putString("discover.watched", filter.watched).apply();
    }

    // ---- Pages -----------------------------------------------------------------------------

    private void reload() {
        generation++;
        if (job != null) job.cancel(true);
        loaded.clear();
        ended = false;
        autoPages = 0;
        loading = false;
        adapter = null;
        grid.setAdapter(null);
        previewTitle.setText("");
        previewDesc.setText("");
        message.setVisibility(View.GONE);
        Skeleton.show(footerSkeleton, false);
        Skeleton.show(skeleton, true);
        loadMore();
    }

    private void loadMore() {
        if (loading || ended) return;
        loading = true;
        if (!loaded.isEmpty()) Skeleton.show(footerSkeleton, true);
        int gen = generation, skip = loaded.size();
        Addon a = owners.get(catalog);
        Addon.Catalog c = catalogs.get(catalog);
        String g = genre;
        job = App.io().submit(() -> {
            List<MetaItem> page;
            try { page = Store.api().discover(a, c, g, skip, PAGE_TIMEOUT); } catch (Exception e) { page = null; }
            List<MetaItem> got = page;
            if (got != null) Ratings.remember(got);
            App.main(() -> {
                if (gen != generation || isFinishing()) return;
                loading = false;
                Skeleton.show(footerSkeleton, false);
                if (got == null) {
                    if (loaded.isEmpty()) {
                        Skeleton.show(skeleton, false);
                        message.setText("Couldn't load this catalog.\nCheck the TV's internet connection.");
                        message.setVisibility(View.VISIBLE);
                    }
                    ended = true;
                    return;
                }
                Set<String> have = new HashSet<>();
                for (MetaItem m : loaded) have.add(m.id);
                int before = loaded.size();
                for (MetaItem m : got) if (have.add(m.id)) loaded.add(m);
                if (loaded.size() == before) ended = true;
                refilter();
            });
        });
    }

    private void refilter() {
        Set<String> watched = watchedIds();
        List<MetaItem> shown = filter.apply(loaded, watched);
        if (shown.isEmpty()) {
            if (loading) return;
            Skeleton.show(skeleton, false);
            grid.setAdapter(null);
            adapter = null;
            message.setText(loaded.isEmpty() ? "This catalog is empty." : Filter.ONLY.equals(filter.watched)
                ? "You haven't watched anything here yet." : "Everything here is watched.");
            message.setVisibility(View.VISIBLE);
            if (!ended && !loaded.isEmpty() && autoPages++ < MAX_AUTO_PAGES) loadMore();
            return;
        }
        message.setVisibility(View.GONE);
        Skeleton.show(skeleton, false);
        View f = getCurrentFocus();
        boolean inGrid = f != null && f.getParent() == grid;
        String focusedId = null;
        if (inGrid && adapter != null) {
            int pos = grid.getChildAdapterPosition(f);
            if (pos >= 0 && pos < adapter.getItemCount()) focusedId = adapter.item(pos).id;
        }
        HomeRows.Row row = new HomeRows.Row("Discover", shown, null);
        if (adapter == null) {
            adapter = new PosterAdapter(this, 0, row, this, cardWidthDp);
            adapter.setWatchedIds(watched);
            grid.setAdapter(adapter);
        } else {
            adapter.setWatchedIds(watched);
            adapter.setData(row);
        }
        if (focusedId != null) {
            int at = row.indexOf(focusedId);
            if (at >= 0) {
                grid.scrollToPosition(at);
                grid.post(() -> {
                    RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(at);
                    if (h != null) h.itemView.requestFocus();
                });
            }
        }
        InfoLookup.missing(shown, 40, () -> { if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.BADGE); });
        if (shown.size() < COLUMNS * 3 && !ended && autoPages++ < MAX_AUTO_PAGES) loadMore();
    }

    private static Set<String> watchedIds() {
        Set<String> s = new HashSet<>();
        for (LibraryItem i : Store.library) if (i.watched) s.add(i.id);
        return s;
    }

    // ---- Cards and the remote --------------------------------------------------------------

    @Override public void onFocus(int row, int position, MetaItem item) {
        updatePreview(item);
        if (adapter != null && position >= adapter.getItemCount() - COLUMNS * 2) loadMore();
    }

    private void updatePreview(MetaItem m) {
        if (m == null) { previewTitle.setText(""); previewDesc.setText(""); return; }
        previewTitle.setText(Ui.metaLine(m.name, m.releaseInfo, m.genreLine(), Ratings.of(m)));
        previewDesc.setText(m.description == null ? "" : m.description);
    }

    @Override public void onOpen(int row, int position, MetaItem item) {
        long now = SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;
        lastOpen = now;
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background));
    }

    @Override public boolean onLongPress(int row, int position, MetaItem item) {
        Choice.cardActions(this, item, this::refilter);
        return true;
    }

    private View nearestChipAbove(View card) {
        int[] cardLoc = new int[2];
        card.getLocationInWindow(cardLoc);
        int cardCenterX = cardLoc[0] + card.getWidth() / 2;
        View best = typeButton;
        int bestDist = Integer.MAX_VALUE;
        int[] chipLoc = new int[2];
        for (int i = 0; i < filters.getChildCount(); i++) {
            View c = filters.getChildAt(i);
            if (c.getVisibility() != View.VISIBLE || !c.isFocusable()) continue;
            c.getLocationInWindow(chipLoc);
            int dist = Math.abs((chipLoc[0] + c.getWidth() / 2) - cardCenterX);
            if (dist < bestDist) { bestDist = dist; best = c; }
        }
        return best;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            View f = getCurrentFocus();
            boolean inGrid = f != null && f.getParent() == grid;
            boolean inFilters = f != null && f.getParent() == filters;
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (inFilters) { bar.currentItem().requestFocus(); return true; }
                    if (inGrid && grid.getChildAdapterPosition(f) < COLUMNS) { nearestChipAbove(f).requestFocus(); return true; }
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (bar.contains(f)) { typeButton.requestFocus(); return true; }
                    if (inFilters) { focusFirstCard(); return true; }
                    break;
                case KeyEvent.KEYCODE_BACK:
                    if (inGrid || inFilters) { bar.currentItem().requestFocus(); return true; }
                    break;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void focusFirstCard() {
        if (adapter == null || adapter.getItemCount() == 0) return;
        RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(0);
        if (h != null) h.itemView.requestFocus();
        else { grid.scrollToPosition(0); grid.post(this::focusFirstCard); }
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (adapter != null) {
            adapter.setWatchedIds(watchedIds());
            adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.WATCHED);
        }
        if (!Filter.ALL.equals(filter.watched)) refilter();
    }

    @Override protected void onDestroy() {
        generation++;
        if (job != null) job.cancel(true);
        super.onDestroy();
    }
}
