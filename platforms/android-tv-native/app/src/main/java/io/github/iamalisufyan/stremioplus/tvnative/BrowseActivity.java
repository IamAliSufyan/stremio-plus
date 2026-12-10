package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Filter;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.RowsAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Future;

/**
 * Search and Library: rows of posters under a header, no big picture (lighter than Home).
 * Search asks every addon catalog that takes a search, 0.7 s after typing stops.
 */
public final class BrowseActivity extends Activity implements PosterAdapter.Listener {
    public static final String MODE = "mode", SEARCH = "search", LIBRARY = "library";
    private static final int TYPE_PAUSE = 700;

    private boolean search;
    private TopBar bar;
    private EditText field;
    /** Library only: genre, decade, rating, Sort by IMDb, as the mod adds them to Stremio's Library. */
    private LinearLayout filters;
    private TextView genreButton, decadeButton, ratingButton, sortButton;
    private final Filter filter = new Filter();
    private List<HomeRows.Row> libraryRows = new ArrayList<>();
    private static final String[] RATING_NAMES = {"Any rating", "6+ on IMDb", "7+ on IMDb", "8+ on IMDb"};
    private static final int[] RATING_MINS = {0, 6, 7, 8};
    private TextView message;
    private View skeleton;
    private RecyclerView rowsList;
    private RowsAdapter rows;
    /** The Library's first row, when anything is downloaded: these play from the TV instead of opening the title. */
    private List<io.github.iamalisufyan.stremioplus.tvnative.data.Download> downloaded = new ArrayList<>();
    /** Search results: one poster grid beside the keyboard, as on Netflix. */
    private RecyclerView grid;
    private int searchCardDp;
    private PosterAdapter found;
    private static final int GRID_COLUMNS = 5;
    /** Library: the focused title's details appear under its row a moment after focus settles. */
    private static final int DETAILS_DELAY = 300;
    private MetaItem pendingDetails;
    private final Runnable showDetails = this::showDetails;
    private int currentRow, rowTop;
    private long lastOpen;
    private Future<?> job;
    private String shownQuery;
    private final Runnable runSearch = this::doSearch;
    /** Search's on-screen keyboard, as on Netflix; lastKey is where Left from the results returns. */
    private LinearLayout keyboard;
    private View lastKey;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Store.addons.isEmpty()) {                 // restored after Android closed the app
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        search = SEARCH.equals(getIntent().getStringExtra(MODE));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, Ui.EDGE);
        bar = new TopBar(this, search ? TopBar.SEARCH : TopBar.LIBRARY, () -> { if (field != null) field.requestFocus(); else focusRow(currentRow); });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.bottomMargin = Ui.dp(this, 24);
        root.addView(bar.view, bp);

        if (search) {
            field = new EditText(this);
            field.setSingleLine(true);
            field.setInputType(InputType.TYPE_CLASS_TEXT);
            field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            field.setHint("Search");
            field.setTextSize(20);
            field.setTypeface(Ui.font(false));
            field.setTextColor(Ui.FOCUS);
            field.setHintTextColor(Ui.NAV_IDLE);
            field.setTextSize(17);
            int ph = Ui.dp(this, 12), pv = Ui.dp(this, 10);
            field.setPadding(ph, pv, ph, pv);
            field.setCompoundDrawablesRelative(Ui.icon(this, R.drawable.ic_search, 18, Ui.NAV_IDLE), null, null, null);
            field.setCompoundDrawablePadding(Ui.dp(this, 12));
            field.setBackground(Ui.states(this, Ui.SURFACE, Ui.SURFACE_FOCUS, Ui.dp(this, Ui.RADIUS)));
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { App.cancel(runSearch); App.mainDelayed(runSearch, TYPE_PAUSE); }
            });
            field.setOnEditorActionListener((v, action, e) -> { App.cancel(runSearch); doSearch(); return false; });
            // The on-screen keyboard would otherwise stay up over the results once focus moves to them.
            field.setOnFocusChangeListener((v, has) -> {
                if (!has) ((InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
            });
            keyboard = buildKeyboard();
        } else {
            // No page heading: the top bar already shows Library, and the room goes to the details under the row.
            filters = new LinearLayout(this);
            filters.setPadding(pad, 0, pad, Ui.dp(this, 24));
            genreButton = Ui.dropdown(filterButton(R.drawable.ic_list_filter));
            decadeButton = Ui.dropdown(filterButton(0));
            ratingButton = Ui.dropdown(filterButton(R.drawable.ic_star));
            sortButton = filterButton(R.drawable.ic_arrow_down_wide_narrow);
            Ui.onOk(genreButton, this::pickGenre);
            Ui.onOk(decadeButton, this::pickDecade);
            Ui.onOk(ratingButton, this::pickRating);
            Ui.onOk(sortButton, () -> { filter.byRating = !filter.byRating; App.prefs().edit().putBoolean("library.sort", filter.byRating).apply(); applyFilters(); });
            filter.byRating = App.prefs().getBoolean("library.sort", false);
            root.addView(filters);
            if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("libraryFilters")) { filter.byRating = false; filters.setVisibility(View.GONE); }
            filterLabels();
        }

        // Search: the keyboard on the left, results on the right. Library: results under the filters.
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        if (search) {
            LinearLayout body = new LinearLayout(this);
            LinearLayout left = new LinearLayout(this);
            left.setOrientation(LinearLayout.VERTICAL);
            left.setPadding(pad, 0, 0, 0);
            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-1, -2);
            fp.bottomMargin = Ui.dp(this, 12);
            left.addView(field, fp);
            left.addView(keyboard);
            body.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 260) + pad, -1));
            body.addView(results, new LinearLayout.LayoutParams(0, -1, 1));
            root.addView(body, new LinearLayout.LayoutParams(-1, -1));
        } else {
            root.addView(results, new LinearLayout.LayoutParams(-1, -1));
        }
        message = Ui.text(this, 17, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        message.setPadding(pad, Ui.dp(this, 80), pad, 0);
        results.addView(message, new LinearLayout.LayoutParams(-1, -2));
        skeleton = search ? null : Skeleton.rows(this, 3);
        if (skeleton != null) { results.addView(skeleton, new LinearLayout.LayoutParams(-1, -2)); Skeleton.show(skeleton, false); }

        rowsList = new RecyclerView(this);
        // Rows are moved by hand (focused row at the top); RecyclerView's own scroll-to-focus would fight it.
        rowsList.setLayoutManager(new LinearLayoutManager(this) {
            @Override public boolean requestChildRectangleOnScreen(RecyclerView parent, View child, android.graphics.Rect rect,
                                                                   boolean immediate, boolean focusedChildVisible) { return false; }
        });
        rowsList.setItemAnimator(null);
        rowsList.setClipChildren(false);
        rowsList.setClipToPadding(false);
        rowsList.setPadding(0, 0, 0, getResources().getDisplayMetrics().heightPixels / 2);
        rowsList.setItemViewCacheSize(4);
        rowTop = 0;
        if (search) {
            float d = getResources().getDisplayMetrics().density;
            float areaDp = getResources().getDisplayMetrics().widthPixels / d - (260 + Ui.EDGE) - 24 - Ui.EDGE;
            int cardDp = (int) ((areaDp - (GRID_COLUMNS - 1) * 8) / GRID_COLUMNS);
            searchCardDp = cardDp;
            skeleton = Skeleton.grid(this, GRID_COLUMNS, cardDp, 8, 14, 24, 4, 3);
            results.addView(skeleton, new LinearLayout.LayoutParams(-1, -2));
            Skeleton.show(skeleton, false);
            grid = new RecyclerView(this);
            grid.setLayoutManager(new GridLayoutManager(this, GRID_COLUMNS));
            grid.setItemAnimator(null);
            grid.setClipToPadding(false);
            grid.setClipChildren(false);
            grid.setPadding(Ui.dp(this, 24), Ui.dp(this, 4), Ui.dp(this, Ui.EDGE), Ui.dp(this, 48));
            int gap = Ui.dp(this, 14);
            grid.addItemDecoration(new RecyclerView.ItemDecoration() {
                @Override public void getItemOffsets(android.graphics.Rect out, View v, RecyclerView parent, RecyclerView.State st) { out.bottom = gap; }
            });
            results.addView(grid, new LinearLayout.LayoutParams(-1, -1));
        } else {
            results.addView(rowsList, new LinearLayout.LayoutParams(-1, -1));
        }
        setContentView(root);

        if (search) {
            message.setText("Type a title. Results come from your addons.");
            lastKey.requestFocus();
        } else {
            // Show what Home already loaded at once, then the fresh copy.
            if (Store.library.isEmpty()) Skeleton.show(skeleton, true); else showLibrary(Store.library);
            refreshLibrary();
        }
    }

    // ---- Search ---------------------------------------------------------------------------

    private static final String KEYS = "abcdefghijklmnopqrstuvwxyz1234567890";

    /** Space and Delete on top, then a–z and 1–0 in six columns: dark keys, a white outline on focus. */
    private LinearLayout buildKeyboard() {
        LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        int gap = Ui.dp(this, 4), size = (Ui.dp(this, 260) - 5 * gap) / 6, hgt = Ui.dp(this, 36);
        LinearLayout top = new LinearLayout(this);
        top.addView(key("Space", () -> type(" ")), keyParams(size * 3 + gap * 2, hgt, gap));
        top.addView(key("Delete", () -> {
            Editable t = field.getText();
            if (t.length() > 0) t.delete(t.length() - 1, t.length());
        }), keyParams(size * 3 + gap * 2, hgt, 0));
        k.addView(top);
        for (int r = 0; r < 6; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setPadding(0, gap, 0, 0);
            for (int c = 0; c < 6; c++) {
                String ch = KEYS.substring(r * 6 + c, r * 6 + c + 1);
                TextView key = key(ch, () -> type(ch));
                if (r == 0 && c == 0) lastKey = key;
                line.addView(key, keyParams(size, hgt, c < 5 ? gap : 0));
            }
            k.addView(line);
        }
        return k;
    }

    private static LinearLayout.LayoutParams keyParams(int w, int h, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.rightMargin = right;
        return lp;
    }

    private TextView key(String label, Runnable press) {
        TextView t = Ui.text(this, label.length() > 1 ? Ui.SMALL + 1 : 17, Ui.FOCUS, label.length() > 1, 1);
        t.setText(label);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(Ui.states(this, 0x26FFFFFF, 0x26FFFFFF, Ui.dp(this, 4)));
        t.setOnFocusChangeListener((v, has) -> { if (has) lastKey = v; });
        Ui.onOk(t, press);
        return t;
    }

    private void type(String s) { field.getText().append(s); }

    private void doSearch() {
        String q = field.getText().toString().trim();
        if (q.length() < 2 || q.equals(shownQuery)) return;
        shownQuery = q;
        if (job != null) job.cancel(true);
        if (found == null) { message.setVisibility(View.GONE); Skeleton.show(skeleton, true); }
        job = App.io().submit(() -> {
            List<HomeRows.Row> list = HomeRows.search(Store.api(), Store.addons, q);
            App.main(() -> {
                if (isFinishing() || !q.equals(shownQuery)) return;
                show(list, "Nothing found for “" + q + "” in your addons.");
                // Search answers carry no rating: look them up for the badges.
                List<MetaItem> titles = new ArrayList<>();
                for (HomeRows.Row r : list) titles.addAll(r.items);
                InfoLookup.missing(titles, 40, () -> { if (found != null) found.notifyItemRangeChanged(0, found.getItemCount(), PosterAdapter.BADGE); });
            });
        });
    }

    // ---- Library --------------------------------------------------------------------------

    private void refreshLibrary() {
        if (job != null) job.cancel(true);
        job = App.io().submit(() -> {
            try {
                List<LibraryItem> lib = Store.api().library();
                Store.library = lib;
                App.main(() -> { if (!isFinishing()) showLibrary(lib); });
            } catch (Exception e) {
                App.main(() -> {
                    if (rows != null) return;
                    Skeleton.show(skeleton, false);
                    message.setText("Couldn't load your library.\nCheck the TV's internet connection.");
                    message.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void showLibrary(List<LibraryItem> lib) {
        libraryRows = LibraryRows.from(lib);
        List<MetaItem> all = new ArrayList<>();
        for (HomeRows.Row r : libraryRows) all.addAll(r.items);
        // Genre, year and rating aren't in library items: look up the ones not seen in a catalog yet.
        InfoLookup.missing(all, 200, () -> { if (!filter.isDefault()) applyFilters(); else if (rows != null) RowsAdapter.refreshBadges(rowsList); });
        applyFilters();
    }

    private void applyFilters() {
        filterLabels();
        boolean wasInRows = rows != null && rowsList.hasFocus();
        int was = currentRow;
        List<HomeRows.Row> list = new ArrayList<>();
        // Finished downloads first: they play straight from the TV, even without the internet.
        downloaded = io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("localFiles") ? Downloads.get().finished() : new ArrayList<>();
        if (!downloaded.isEmpty()) {
            List<MetaItem> items = new ArrayList<>();
            for (io.github.iamalisufyan.stremioplus.tvnative.data.Download d : downloaded) {
                MetaItem m = MetaCache.cached(d.type, d.metaId);
                items.add(m != null && d.label == null ? m : new MetaItem(d.metaId, d.type, d.title(), d.poster,
                    m == null ? null : m.background, null, m == null ? null : m.description, m == null ? null : m.releaseInfo,
                    m == null ? null : m.imdbRating, m == null ? null : m.runtime));
            }
            list.add(new HomeRows.Row("Downloaded", items, null));
        }
        for (HomeRows.Row r : libraryRows) {
            List<MetaItem> items = filter.apply(r.items, null);
            if (!items.isEmpty()) list.add(new HomeRows.Row(r.title, items, null));
        }
        show(list, libraryRows.isEmpty() ? "Your library is empty.\nAdd titles to it in any Stremio app." : "Nothing in your library matches these filters.");
        if (rows != null && (wasInRows || !filters.hasFocus())) focusRow(Math.min(was, rows.getItemCount() - 1));
    }

    private TextView filterButton(int icon) {
        TextView b = Ui.filterChip(this, icon);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 10);
        filters.addView(b, lp);
        return b;
    }

    private void filterLabels() {
        genreButton.setText(filter.genre == null ? "All genres" : filter.genre);
        decadeButton.setText(filter.decade == 0 ? "Any decade" : filter.decade + "s");
        int r = 0;
        for (int i = 0; i < RATING_MINS.length; i++) if (RATING_MINS[i] == filter.minRating) r = i;
        ratingButton.setText(RATING_NAMES[r]);
        sortButton.setText(filter.byRating ? "Sorted by IMDb" : "Sort by IMDb");
        Ui.setIcon(sortButton, filter.byRating ? R.drawable.ic_check : R.drawable.ic_arrow_down_wide_narrow);
    }

    private List<MetaItem> libraryItems() {
        List<MetaItem> all = new ArrayList<>();
        for (HomeRows.Row r : libraryRows) all.addAll(r.items);
        return all;
    }

    private void pickGenre() {
        List<String> names = new ArrayList<>(Collections.singletonList("All genres"));
        names.addAll(Filter.genres(libraryItems()));
        Choice.show(this, "Genre", names, filter.genre == null ? 0 : Math.max(0, names.indexOf(filter.genre)),
            i -> { filter.genre = i == 0 ? null : names.get(i); applyFilters(); });
    }

    private void pickDecade() {
        List<Integer> decades = Filter.decades(libraryItems());
        List<String> names = new ArrayList<>(Collections.singletonList("Any decade"));
        for (int d : decades) names.add(d + "s");
        Choice.show(this, "Decade", names, filter.decade == 0 ? 0 : decades.indexOf(filter.decade) + 1,
            i -> { filter.decade = i == 0 ? 0 : decades.get(i - 1); applyFilters(); });
    }

    private void pickRating() {
        int at = 0;
        for (int i = 0; i < RATING_MINS.length; i++) if (RATING_MINS[i] == filter.minRating) at = i;
        Choice.show(this, "IMDb rating", java.util.Arrays.asList(RATING_NAMES), at, i -> { filter.minRating = RATING_MINS[i]; applyFilters(); });
    }

    /** Back from a title: it may have been added to or removed from the library. */
    @Override protected void onRestart() {
        super.onRestart();
        if (!search) refreshLibrary();
    }

    // ---- Rows -----------------------------------------------------------------------------

    private void show(List<HomeRows.Row> list, String empty) {
        Skeleton.show(skeleton, false);
        if (search) { showGrid(list, empty); return; }
        if (list.isEmpty()) {
            rows = null;
            rowsList.setAdapter(null);
            message.setText(empty);
            message.setVisibility(View.VISIBLE);
            return;
        }
        message.setVisibility(View.GONE);
        rows = new RowsAdapter(list, this);
        rowsList.setAdapter(rows);
        currentRow = 0;
        rowsList.scrollToPosition(0);
    }

    /** All addons' results in one grid: their lists taken in turn, each title once. */
    private void showGrid(List<HomeRows.Row> list, String empty) {
        List<MetaItem> all = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0, added = 1; added > 0; i++) {
            added = 0;
            for (HomeRows.Row r : list) {
                if (i >= r.items.size()) continue;
                added++;
                MetaItem m = r.items.get(i);
                if (seen.add(m.type + ":" + m.id)) all.add(m);
            }
        }
        if (all.isEmpty()) {
            found = null;
            grid.setAdapter(null);
            message.setText(empty);
            message.setVisibility(View.VISIBLE);
            return;
        }
        message.setVisibility(View.GONE);
        found = new PosterAdapter(this, 0, new HomeRows.Row("", all, null), this, searchCardDp);
        grid.setAdapter(found);
        grid.scrollToPosition(0);
    }

    private void focusGrid() {
        if (found == null || found.getItemCount() == 0) return;
        RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(0);
        if (h != null) h.itemView.requestFocus();
    }

    @Override public void onFocus(int row, int position, MetaItem item) {
        if (search) return;                           // the grid scrolls itself
        currentRow = row;
        pendingDetails = item;
        App.cancel(showDetails);
        App.mainDelayed(showDetails, DETAILS_DELAY);
        if (rows != null) rows.setCurrent(rowsList, row);
        if (rows != null) rows.remembered[row] = position;
        LinearLayoutManager lm = (LinearLayoutManager) rowsList.getLayoutManager();
        View rv = lm.findViewByPosition(row);
        if (rv == null || rv.getTop() != rowTop) lm.scrollToPositionWithOffset(row, rowTop);
    }

    private void showDetails() {
        final MetaItem m = pendingDetails;
        if (m == null || rows == null) return;
        // Library titles carry only a name and poster: fetch the rest once.
        MetaItem show = m;
        if (m.description == null) {
            MetaItem full = MetaCache.cached(m.type, m.id);
            if (full != null) show = full;
            else App.io().execute(() -> {
                MetaItem got = MetaCache.get(m.type, m.id);
                if (got != null) App.main(() -> { if (pendingDetails == m) { pendingDetails = got; showDetails(); } });
            });
        }
        rows.setDetails(rowsList, Ui.metaLine(show.releaseInfo, show.runtime, show.genreLine(), Ratings.of(show)), show.description);
    }

    @Override public void onOpen(int row, int position, MetaItem item) {
        long now = SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;            // a double OK must not open the page twice
        lastOpen = now;
        if (!search && row == 0 && !downloaded.isEmpty() && position < downloaded.size()) {
            DownloadsActivity.play(this, downloaded.get(position));
            return;
        }
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background));
    }

    private void focusRow(int row) {
        if (rows == null || rows.getItemCount() == 0) return;
        int r = Math.max(0, Math.min(row, rows.getItemCount() - 1));
        currentRow = r;
        ((LinearLayoutManager) rowsList.getLayoutManager()).scrollToPositionWithOffset(r, rowTop);
        rowsList.post(() -> focusPoster(r, 0));
    }

    private void focusPoster(int row, int attempt) {
        if (rows == null) return;
        RecyclerView.ViewHolder h = rowsList.findViewHolderForAdapterPosition(row);
        if (!(h instanceof RowsAdapter.Holder)) { if (attempt < 5) rowsList.post(() -> focusPoster(row, attempt + 1)); return; }
        RecyclerView list = ((RowsAdapter.Holder) h).list;
        int pos = Math.min(rows.remembered[row], rows.row(row).items.size() - 1);
        RecyclerView.ViewHolder p = list.findViewHolderForAdapterPosition(pos);
        if (p == null) {
            ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(pos, 0);
            if (attempt < 5) list.post(() -> focusPoster(row, attempt + 1));
            return;
        }
        p.itemView.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        boolean inRows = rows != null && rowsList.hasFocus();
        boolean inField = field != null && field.hasFocus();
        boolean inBar = bar.contains(getCurrentFocus());
        boolean inFilters = filters != null && filters.hasFocus();
        boolean hasFilters = filters != null && filters.getVisibility() == View.VISIBLE;
        boolean inKeys = keyboard != null && keyboard.hasFocus();
        boolean inGrid = grid != null && grid.hasFocus();
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (inBar) { if (field != null) field.requestFocus(); else if (hasFilters) genreButton.requestFocus(); else if (rows != null) focusRow(currentRow); return true; }
                if (inFilters) { if (rows != null) focusRow(currentRow); return true; }
                if (inField) { lastKey.requestFocus(); return true; }
                if (inRows) { if (currentRow < rows.getItemCount() - 1) focusRow(currentRow + 1); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (inRows && currentRow > 0) { focusRow(currentRow - 1); return true; }
                if (inRows && hasFilters) { genreButton.requestFocus(); return true; }
                if (inRows) { bar.currentItem().requestFocus(); return true; }
                if (inRows || inField || inFilters) { bar.currentItem().requestFocus(); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (inKeys && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    View f = getCurrentFocus();
                    if (f != null && f.getParent() instanceof ViewGroup && ((ViewGroup) f.getParent()).indexOfChild(f) == ((ViewGroup) f.getParent()).getChildCount() - 1) {
                        focusGrid();
                        return true;
                    }
                }
                if (inGrid && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT) {
                    View f = grid.findContainingItemView(getCurrentFocus());
                    if (f != null && grid.getChildAdapterPosition(f) % GRID_COLUMNS == 0) { lastKey.requestFocus(); return true; }
                }
                if (inRows) {
                    int pos = rows.remembered[currentRow];
                    int count = rows.row(currentRow).items.size();
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT && pos == 0) { if (lastKey != null) lastKey.requestFocus(); return true; }
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT && pos >= count - 1) return true;
                    rows.remembered[currentRow] = pos + (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    focusPoster(currentRow, 0);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (inGrid) { lastKey.requestFocus(); return true; }
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onDestroy() {
        App.cancel(runSearch);
        App.cancel(showDetails);
        if (job != null) job.cancel(true);
        super.onDestroy();
    }
}
