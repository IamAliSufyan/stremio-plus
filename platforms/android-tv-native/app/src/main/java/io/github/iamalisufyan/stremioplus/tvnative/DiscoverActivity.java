package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Filter;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

/**
 * Discover, as in Stremio with the mod: pick a type, a catalog and a genre, then Sort by IMDb and
 * All titles / Hiding watched / Only watched. A grid of cards; the next page loads near the end.
 */
public final class DiscoverActivity extends Activity implements PosterAdapter.Listener {
    private static final int COLUMNS = 6, PAGE_TIMEOUT = 10000;

    private TopBar bar;
    private LinearLayout filters;
    private TextView typeButton, catalogButton, genreButton, sortButton, watchedButton, message;
    private RecyclerView grid;
    private PosterAdapter adapter;
    private int cardWidthDp;
    private View skeleton;

    private final List<String> types = new ArrayList<>();
    private final List<Addon> owners = new ArrayList<>();
    private final List<Addon.Catalog> catalogs = new ArrayList<>();   // of the chosen type
    private String type;
    private int catalog;
    private String genre;
    private final Filter filter = new Filter();

    private final List<MetaItem> loaded = new ArrayList<>();
    private boolean loading, ended;
    /** Pages fetched only because a filter hid what was loaded: at most 5, so "Only watched" can't walk a whole catalog. */
    private int autoPages;
    private static final int MAX_AUTO_PAGES = 5;
    private int generation;
    private Future<?> job;
    private long lastOpen;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Store.addons.isEmpty()) {
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        SharedPreferences p = App.prefs();
        filter.byRating = p.getBoolean("discover.sort", false);
        filter.watched = p.getString("discover.watched", Filter.ALL);
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("discoverSort")) filter.byRating = false;
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("hideWatched")) filter.watched = Filter.ALL;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, TopBar.DISCOVER, () -> typeButton.requestFocus());
        root.addView(bar.view);

        filters = new LinearLayout(this);
        filters.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 24), Ui.dp(this, Ui.EDGE), 0);
        filters.setClipToPadding(false);
        typeButton = Ui.dropdown(filterButton(0));
        catalogButton = Ui.dropdown(filterButton(0));
        genreButton = Ui.dropdown(filterButton(0));
        sortButton = filterButton(R.drawable.ic_arrow_down_wide_narrow);
        watchedButton = filterButton(R.drawable.ic_eye_off);
        Ui.onOk(typeButton, this::pickType);
        Ui.onOk(catalogButton, this::pickCatalog);
        Ui.onOk(genreButton, this::pickGenre);
        Ui.onOk(sortButton, () -> { filter.byRating = !filter.byRating; saveChoices(); labels(); refilter(); });
        Ui.onOk(watchedButton, () -> { filter.nextWatched(); autoPages = 0; saveChoices(); labels(); refilter(); });
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("discoverSort")) sortButton.setVisibility(View.GONE);
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("hideWatched")) watchedButton.setVisibility(View.GONE);
        root.addView(filters);

        message = Ui.text(this, 17, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        message.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 80), Ui.dp(this, Ui.EDGE), 0);
        root.addView(message, new LinearLayout.LayoutParams(-1, -2));

        float screenDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        cardWidthDp = (int) ((screenDp - 2 * Ui.EDGE - COLUMNS * 12) / COLUMNS);
        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, COLUMNS));
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        int v = Ui.dp(this, 24);
        // Each card leaves its 12 dp gap on its right, so the right padding is that much less.
        grid.setPadding(Ui.dp(this, Ui.EDGE), v, Ui.dp(this, Ui.EDGE - 12), Ui.dp(this, 48));
        int gap = Ui.dp(this, 12);
        grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(Rect out, View view, RecyclerView parent, RecyclerView.State s) { out.bottom = gap; }
        });
        skeleton = Skeleton.grid(this, COLUMNS, cardWidthDp, 12, 12, Ui.EDGE, 24, 3);
        root.addView(skeleton, new LinearLayout.LayoutParams(-1, -2));
        Skeleton.show(skeleton, false);
        root.addView(grid, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);

        // Types that have a catalog to browse, movies and series first.
        for (Addon a : Store.addons) for (Addon.Catalog c : a.catalogs) if (c.discoverable && !types.contains(c.type)) types.add(c.type);
        types.sort((x, y) -> rank(x) - rank(y));
        if (types.isEmpty()) { message.setText("Your addons have no catalogs to browse."); return; }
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
        sortButton.setText(filter.byRating ? "Sorted by IMDb" : "Sort by IMDb");
        Ui.setIcon(sortButton, filter.byRating ? R.drawable.ic_check : R.drawable.ic_arrow_down_wide_narrow);
        watchedButton.setText(filter.watchedLabel());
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
        message.setVisibility(View.GONE);
        Skeleton.show(skeleton, true);
        loadMore();
    }

    private void loadMore() {
        if (loading || ended) return;
        loading = true;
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
                if (got == null) {
                    if (loaded.isEmpty()) {
                        Skeleton.show(skeleton, false);
                        message.setText("Couldn't load this catalog.\nCheck the TV's internet connection.");
                        message.setVisibility(View.VISIBLE);
                    }
                    ended = true;
                    return;
                }
                // A page that adds nothing new is the end (some addons ignore skip).
                Set<String> have = new HashSet<>();
                for (MetaItem m : loaded) have.add(m.id);
                int before = loaded.size();
                for (MetaItem m : got) if (have.add(m.id)) loaded.add(m);
                if (loaded.size() == before) ended = true;
                refilter();
            });
        });
    }

    /** Applies Sort by IMDb and the watched filter to what's loaded, keeping the focused card. */
    private void refilter() {
        List<MetaItem> shown = filter.apply(loaded, watchedIds());
        if (shown.isEmpty()) {
            if (loading) return;
            Skeleton.show(skeleton, false);
            grid.setAdapter(null);
            adapter = null;
            message.setText(loaded.isEmpty() ? "This catalog is empty." : Filter.ONLY.equals(filter.watched)
                ? "You haven't watched anything here yet." : "Everything here is watched.");
            message.setVisibility(View.VISIBLE);
            if (!ended && !loaded.isEmpty() && autoPages++ < MAX_AUTO_PAGES) loadMore();   // hidden titles: try the next page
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
            grid.setAdapter(adapter);
        } else adapter.setData(row);
        if (focusedId != null) {
            int at = row.indexOf(focusedId);
            if (at >= 0) { grid.scrollToPosition(at); grid.post(() -> { RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(at); if (h != null) h.itemView.requestFocus(); }); }
        }
        InfoLookup.missing(shown, 40, () -> { if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.BADGE); });
        if (shown.size() < COLUMNS * 3 && !ended && autoPages++ < MAX_AUTO_PAGES) loadMore();    // a filter hid most of the page
    }

    private static Set<String> watchedIds() {
        Set<String> s = new HashSet<>();
        for (LibraryItem i : Store.library) if (i.watched) s.add(i.id);
        return s;
    }

    // ---- Cards and the remote --------------------------------------------------------------

    @Override public void onFocus(int row, int position, MetaItem item) {
        if (adapter != null && position >= adapter.getItemCount() - COLUMNS * 2) loadMore();
    }

    @Override public void onOpen(int row, int position, MetaItem item) {
        long now = SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;
        lastOpen = now;
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            View f = getCurrentFocus();
            boolean inGrid = f != null && f.getParent() == grid, inFilters = f != null && f.getParent() == filters;
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (inFilters) { bar.currentItem().requestFocus(); return true; }
                    if (inGrid && grid.getChildAdapterPosition(f) < COLUMNS) { typeButton.requestFocus(); return true; }
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (bar.contains(f)) { typeButton.requestFocus(); return true; }
                    if (inFilters) { focusFirstCard(); return true; }
                    break;
                case KeyEvent.KEYCODE_BACK:
                    if (inGrid) { grid.scrollToPosition(0); typeButton.requestFocus(); return true; }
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

    /** Back from a title: it may have been watched, so the watched filter may change. */
    @Override protected void onRestart() {
        super.onRestart();
        if (!Filter.ALL.equals(filter.watched)) refilter();
    }

    @Override protected void onDestroy() {
        generation++;
        if (job != null) job.cancel(true);
        super.onDestroy();
    }
}
