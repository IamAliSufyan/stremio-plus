package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.ContinueWatching;
import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.Filter;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.data.SearchTools;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;

/**
 * Search and Library modes:
 * - Search: non-IME query bar (never triggers Gboard TV), custom on-screen keyboard with icons +
 *   optional Voice Search + "Jump to results", Recent Searches, Popular grid from Home catalogs,
 *   instant local matches merged with addon results, type filter pills, and 1-line metadata header.
 * - Library: category pills (All / Movies / Series / Downloaded / Local), filter & multi-sort bar,
 *   and a 6-column poster grid with watched marks and long-press actions.
 */
public final class BrowseActivity extends Activity implements PosterAdapter.Listener {
    public static final String MODE = "mode", SEARCH = "search", LIBRARY = "library", QUERY = "query";
    private static final int TYPE_PAUSE = 700, RECENT_DELAY = 2000, MAX_RECENT = 8;
    private static final int SEARCH_COLUMNS = 5, LIB_COLUMNS = 6, REQ_VOICE = 401;
    private static final String PREF_RECENT = "search.recent";

    private boolean search;
    private TopBar bar;
    private TextView message;
    private View skeleton;
    private RecyclerView grid;
    private PosterAdapter adapter;
    private int cardDp, gridColumns;
    private long lastOpen;
    private Future<?> job;

    // ---- Search state ----
    private TextView queryView, jumpButton, micButton, searchHeading, searchMetaLine;
    private LinearLayout keyboard, searchPillsBar, recentSection, recentRow;
    private TextView searchPillAll, searchPillMovies, searchPillSeries;
    private View lastKey;
    private String query = "", shownRemoteQuery = "", searchType = "all";
    private List<MetaItem> searchLocal = new ArrayList<>();
    private List<HomeRows.Row> searchRemote = new ArrayList<>();
    private List<String> recentQueries = new ArrayList<>();
    private boolean showingPopular;
    private final Runnable runSearch = this::doSearch;
    private final Runnable saveRecentTimer = this::commitRecent;

    // ---- Library state ----
    private LinearLayout categoryBar, filters;
    private final List<TextView> categoryPills = new ArrayList<>();
    private final List<String> categoryKeys = new ArrayList<>();
    private String libCategory = "all";
    private TextView genreButton, decadeButton, ratingButton, watchedButton, sortButton, clearButton;
    private final Filter filter = new Filter();
    private static final String[] RATING_NAMES = {"Any rating", "6+ on IMDb", "7+ on IMDb", "8+ on IMDb"};
    private static final int[] RATING_MINS = {0, 6, 7, 8};
    private static final String[] SORT_NAMES = {"Recently Added", "IMDb Rating", "Release Year", "A–Z"};
    private static final String[] SORT_KEYS = {Filter.SORT_RECENT, Filter.SORT_RATING, Filter.SORT_YEAR, Filter.SORT_TITLE};
    private List<LibraryItem> rawLibrary = new ArrayList<>();
    private List<Download> downloaded = new ArrayList<>();
    private List<LocalFiles.Item> localFiles = new ArrayList<>();
    private final Map<String, Download> downloadMap = new HashMap<>();
    private final Map<String, LocalFiles.Item> localMap = new HashMap<>();
    private String lastFocusedId;
    private int lastFocusedPos = -1;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Signed out, the Library still opens for local files.
        if (Store.addons.isEmpty() && io.github.iamalisufyan.stremioplus.tvnative.data.Account.authKey() != null) {
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        search =SEARCH.equals(getIntent().getStringExtra(MODE));
        gridColumns = search ? SEARCH_COLUMNS : LIB_COLUMNS;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, search ? TopBar.SEARCH : TopBar.LIBRARY, this::focusContentFromBar);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
        bp.bottomMargin = Ui.dp(this, 18);
        root.addView(bar.view, bp);

        if (search) buildSearch(root);
        else buildLibrary(root);

        setContentView(root);

        if (search) {
            recentQueries = loadRecent();
            String initialQuery = getIntent().getStringExtra(QUERY);
            if (initialQuery != null && !initialQuery.trim().isEmpty()) {
                setQuery(initialQuery.trim());
                App.cancel(runSearch);
                doSearch();
            } else {
                updateQueryDisplay();
                rebuildRecentChips();
                showEmptySearchState();
            }
            lastKey.requestFocus();
        } else {
            if (Store.library.isEmpty()) { message.setVisibility(View.GONE); Skeleton.show(skeleton, true); }
            else showLibrary(Store.library);
            refreshLibrary();
            scanFiles();
        }
    }

    private volatile boolean inFront = true;
    @Override protected void onResume() { super.onResume(); inFront = true; }
    @Override protected void onPause() { super.onPause(); inFront = false; }

    private void scanFiles() {
        if (Features.on("localFiles"))
            LocalFiles.scan(() -> inFront, () -> { if (!isFinishing() && skeleton.getVisibility() != View.VISIBLE) applyLibraryFilters(false); });
    }

    private void focusContentFromBar() {
        if (search) { lastKey.requestFocus(); return; }
        if (categoryBar.getVisibility() == View.VISIBLE && !categoryPills.isEmpty()) activeCategoryPill().requestFocus();
        else if (filters.getVisibility() == View.VISIBLE) genreButton.requestFocus();
        else focusGridAt(0);
    }

    // ========================================================================================
    // SEARCH MODE
    // ========================================================================================

    private void buildSearch(LinearLayout root) {
        int pad = Ui.dp(this, Ui.EDGE);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);

        // Left pane: non-IME query bar + custom keyboard + optional Voice / Jump buttons.
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setPadding(pad, 0, 0, 0);

        queryView = Ui.text(this, 17, Ui.FOCUS, false, 1);
        queryView.setFocusable(false);
        queryView.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 12), pv = Ui.dp(this, 10);
        queryView.setPadding(ph, pv, ph, pv);
        queryView.setCompoundDrawablesRelative(Ui.icon(this, R.drawable.ic_search, 18, Ui.NAV_IDLE), null, null, null);
        queryView.setCompoundDrawablePadding(Ui.dp(this, 10));
        queryView.setBackground(Ui.round(Ui.SURFACE, Ui.dp(this, Ui.RADIUS), Ui.BORDER, Ui.dp(this, 1)));
        LinearLayout.LayoutParams qp = new LinearLayout.LayoutParams(-1, -2);
        qp.bottomMargin = Ui.dp(this, 10);
        left.addView(queryView, qp);

        keyboard = buildKeyboard();
        left.addView(keyboard, new LinearLayout.LayoutParams(-1, -2));

        body.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 260) + pad, -1));

        // Right pane: recent chips (empty state), type pills + meta header (results), grid + skeleton.
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setClipChildren(false);
        right.setClipToPadding(false);

        recentSection = new LinearLayout(this);
        recentSection.setOrientation(LinearLayout.VERTICAL);
        recentSection.setPadding(Ui.dp(this, 24), 0, pad, Ui.dp(this, 10));
        TextView recentLabel = Ui.text(this, Ui.SMALL + 1, Ui.TEXT_DIM, true, 1);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-2, -2);
        rlp.bottomMargin = Ui.dp(this, 8);
        recentSection.addView(recentLabel, rlp);
        recentLabel.setText("Recent searches");
        recentRow = new LinearLayout(this);
        recentRow.setOrientation(LinearLayout.HORIZONTAL);
        recentSection.addView(recentRow, new LinearLayout.LayoutParams(-1, -2));
        recentSection.setVisibility(View.GONE);
        right.addView(recentSection, new LinearLayout.LayoutParams(-1, -2));

        searchPillsBar = new LinearLayout(this);
        searchPillsBar.setOrientation(LinearLayout.HORIZONTAL);
        searchPillsBar.setPadding(Ui.dp(this, 24), 0, pad, Ui.dp(this, 8));
        searchPillAll = searchTypePill("All", "all");
        searchPillMovies = searchTypePill("Movies", "movie");
        searchPillSeries = searchTypePill("Series", "series");
        searchPillsBar.setVisibility(View.GONE);
        right.addView(searchPillsBar, new LinearLayout.LayoutParams(-1, -2));
        styleSearchPills();

        searchHeading = Ui.text(this, Ui.ROW, Ui.FOCUS, true, 1);
        searchHeading.setPadding(Ui.dp(this, 24), 0, pad, Ui.dp(this, 6));
        searchHeading.setVisibility(View.GONE);
        right.addView(searchHeading, new LinearLayout.LayoutParams(-1, -2));

        searchMetaLine = Ui.text(this, Ui.META, Ui.TEXT_DIM, false, 1);
        searchMetaLine.setPadding(Ui.dp(this, 24), 0, pad, Ui.dp(this, 6));
        searchMetaLine.setVisibility(View.GONE);
        right.addView(searchMetaLine, new LinearLayout.LayoutParams(-1, Ui.dp(this, 26)));

        float d = getResources().getDisplayMetrics().density;
        float areaDp = getResources().getDisplayMetrics().widthPixels / d - (260 + Ui.EDGE) - 24 - Ui.EDGE;
        cardDp = (int) ((areaDp - (SEARCH_COLUMNS - 1) * 8) / SEARCH_COLUMNS);

        FrameLayout gridWrap = new FrameLayout(this);
        gridWrap.setClipChildren(false);
        gridWrap.setClipToPadding(false);

        message = Ui.text(this, 17, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        message.setPadding(Ui.dp(this, 24), Ui.dp(this, 60), pad, 0);
        gridWrap.addView(message, new FrameLayout.LayoutParams(-1, -2));

        skeleton = Skeleton.grid(this, SEARCH_COLUMNS, cardDp, 8, 14, 24, 6, 3);
        gridWrap.addView(skeleton, new FrameLayout.LayoutParams(-1, -2));
        Skeleton.show(skeleton, false);

        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, SEARCH_COLUMNS));
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setPadding(Ui.dp(this, 24), Ui.dp(this, 6), pad, Ui.dp(this, 48));
        int gap = Ui.dp(this, 14);
        grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(Rect out, View v, RecyclerView parent, RecyclerView.State st) { out.bottom = gap; }
        });
        gridWrap.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        right.addView(gridWrap, new LinearLayout.LayoutParams(-1, 0, 1));

        body.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private TextView searchTypePill(String label, String value) {
        TextView b = Ui.filterChip(this, 0);
        b.setMinHeight(Ui.dp(this, 30));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 8);
        searchPillsBar.addView(b, lp);
        b.setText(label);
        Ui.onOk(b, () -> {
            if (searchType.equals(value)) return;
            searchType = value;
            styleSearchPills();
            renderSearchResults(null);
        });
        return b;
    }

    private void styleSearchPills() {
        Ui.setChipActive(searchPillAll, "all".equals(searchType));
        Ui.setChipActive(searchPillMovies, "movie".equals(searchType));
        Ui.setChipActive(searchPillSeries, "series".equals(searchType));
    }

    private static final String KEYS = "abcdefghijklmnopqrstuvwxyz1234567890";

    private LinearLayout buildKeyboard() {
        LinearLayout k = new LinearLayout(this);
        k.setOrientation(LinearLayout.VERTICAL);
        int gap = Ui.dp(this, 4), size = (Ui.dp(this, 260) - 5 * gap) / 6, hgt = Ui.dp(this, 36);

        // Top row: Space, Delete, Clear with icons.
        LinearLayout top = new LinearLayout(this);
        int third = (Ui.dp(this, 260) - 2 * gap) / 3;
        top.addView(key("Space", R.drawable.ic_space, () -> appendQuery(" ")), keyParams(third, hgt, gap));
        top.addView(key("Delete", R.drawable.ic_delete, this::backspaceQuery), keyParams(third, hgt, gap));
        top.addView(key("Clear", R.drawable.ic_x, this::clearQuery), keyParams(Ui.dp(this, 260) - 2 * (third + gap), hgt, 0));
        k.addView(top);

        for (int r = 0; r < 6; r++) {
            LinearLayout line = new LinearLayout(this);
            line.setPadding(0, gap, 0, 0);
            for (int c = 0; c < 6; c++) {
                String ch = KEYS.substring(r * 6 + c, r * 6 + c + 1);
                TextView key = key(ch, 0, () -> appendQuery(ch));
                if (r == 0 && c == 0) lastKey = key;
                line.addView(key, keyParams(size, hgt, c < 5 ? gap : 0));
            }
            k.addView(line);
        }

        // Utility row: optional Voice Search mic + "Jump to results" (visible only when results exist).
        LinearLayout util = new LinearLayout(this);
        util.setOrientation(LinearLayout.HORIZONTAL);
        util.setPadding(0, Ui.dp(this, 8), 0, 0);
        if (hasSpeechRecognizer()) {
            micButton = key("Voice", R.drawable.ic_mic, this::launchVoice);
            util.addView(micButton, new LinearLayout.LayoutParams(0, hgt, 1));
        }
        jumpButton = key("Jump to results", R.drawable.ic_arrow_right, () -> focusGridAt(0));
        jumpButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams jp = new LinearLayout.LayoutParams(0, hgt, 1.4f);
        if (micButton != null) jp.leftMargin = gap;                    // goes away with the button, so Voice alone fills the row
        util.addView(jumpButton, jp);
        k.addView(util);
        return k;
    }

    private boolean hasSpeechRecognizer() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        return i.resolveActivity(getPackageManager()) != null;
    }

    private void launchVoice() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Search titles");
            startActivityForResult(i, REQ_VOICE);
        } catch (Exception ignored) { }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_VOICE && res == RESULT_OK && data != null) {
            List<String> spoken = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (spoken != null && !spoken.isEmpty() && spoken.get(0) != null) {
                setQuery(spoken.get(0).trim());
                App.cancel(runSearch);
                doSearch();
            }
        }
    }

    private static LinearLayout.LayoutParams keyParams(int w, int h, int right) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.rightMargin = right;
        return lp;
    }

    private TextView key(String label, int iconRes, Runnable press) {
        boolean word = label.length() > 1;
        TextView t = Ui.text(this, word ? Ui.SMALL + 1 : 17, Ui.FOCUS, word, 1);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(Ui.fill(this, 0x26FFFFFF, Ui.FOCUS, 4));
        t.setTextColor(Ui.onFocus(Ui.FOCUS));
        if (iconRes != 0) {
            t.setCompoundDrawablesRelative(Ui.icon(this, iconRes, 15, Ui.onFocus(Ui.FOCUS)), null, null, null);
            t.setCompoundDrawablePadding(Ui.dp(this, 5));
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            // A compound icon sticks to the edge of a wide key: start the icon where icon + word are centred together.
            t.addOnLayoutChangeListener((v, l, tp, r, bt, ol, ot, or, ob) -> {
                int start = Math.max(Ui.dp(this, 6), Math.round((r - l - Ui.dp(this, 15 + 5) - t.getPaint().measureText(label)) / 2));
                if (start != t.getPaddingStart()) t.post(() -> t.setPaddingRelative(start, 0, 0, 0));
            });
        }
        t.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        t.setText(label);
        t.setOnFocusChangeListener((v, has) -> { if (has) lastKey = v; });
        Ui.onOk(t, press);
        return t;
    }

    private void appendQuery(String s) { setQuery(query + s); }
    private void backspaceQuery() { if (!query.isEmpty()) setQuery(query.substring(0, query.length() - 1)); }
    private void clearQuery() { if (!query.isEmpty()) setQuery(""); }

    private void setQuery(String next) {
        query = next;
        updateQueryDisplay();
        App.cancel(runSearch);
        App.cancel(saveRecentTimer);
        String trimmed = query.trim();
        if (trimmed.isEmpty()) {
            shownRemoteQuery = "";
            if (job != null) job.cancel(true);
            searchLocal = new ArrayList<>();
            searchRemote = new ArrayList<>();
            Skeleton.show(skeleton, false);
            showEmptySearchState();
            return;
        }
        // Compute local matches immediately (off any network wait).
        showingPopular = false;
        recentSection.setVisibility(View.GONE);
        searchHeading.setVisibility(View.GONE);
        searchPillsBar.setVisibility(View.VISIBLE);
        searchMetaLine.setVisibility(View.VISIBLE);
        searchLocal = computeLocalMatches(trimmed);
        searchRemote = new ArrayList<>();
        renderSearchResults(null);
        if (trimmed.length() >= 2) {
            App.mainDelayed(runSearch, TYPE_PAUSE);
            App.mainDelayed(saveRecentTimer, RECENT_DELAY);
        }
    }

    private void updateQueryDisplay() {
        if (query.isEmpty()) {
            queryView.setText("Search");
            queryView.setTextColor(Ui.NAV_IDLE);
        } else {
            queryView.setText(query);
            queryView.setTextColor(Ui.FOCUS);
        }
    }

    private List<MetaItem> computeLocalMatches(String q) {
        List<MetaItem> dlMetas = new ArrayList<>();
        downloadMap.clear();
        if (Features.on("localFiles")) {
            for (Download d : Downloads.get().finished()) {
                MetaItem m = downloadAsMeta(d);
                dlMetas.add(m);
                downloadMap.put(m.type + ":" + m.id, d);
            }
        }
        List<MetaItem> lfMetas = new ArrayList<>();
        localMap.clear();
        if (Features.on("localFiles")) {
            for (LocalFiles.Item i : LocalFiles.last) {
                lfMetas.add(i.meta);
                localMap.put(i.meta.type + ":" + i.meta.id, i);
            }
        }
        List<MetaItem> libMetas = new ArrayList<>();
        for (LibraryItem i : Store.library) if (!i.removed) libMetas.add(ContinueWatching.asMeta(i));
        return SearchTools.matchLocal(q, dlMetas, lfMetas, libMetas);
    }

    private static MetaItem downloadAsMeta(Download d) {
        MetaItem m = MetaCache.cached(d.type, d.metaId);
        return m != null && d.label == null ? m : new MetaItem(d.metaId, d.type, d.title(), d.poster,
            m == null ? null : m.background, null, m == null ? null : m.description, m == null ? null : m.releaseInfo,
            m == null ? null : m.imdbRating, m == null ? null : m.runtime);
    }

    private void showEmptySearchState() {
        showingPopular = true;
        searchPillsBar.setVisibility(View.GONE);
        searchMetaLine.setVisibility(View.GONE);
        searchMetaLine.setText("");
        rebuildRecentChips();
        List<MetaItem> popular = SearchTools.popularFromRows(Store.homeRows, 24);
        if (popular.isEmpty()) {
            searchHeading.setVisibility(View.GONE);
            adapter = null;
            grid.setAdapter(null);
            jumpButton.setVisibility(View.GONE);
            message.setText("Type a title. Results come from your addons.");
            message.setVisibility(View.VISIBLE);
            return;
        }
        searchHeading.setText("Popular");
        searchHeading.setVisibility(View.VISIBLE);
        message.setVisibility(View.GONE);
        setGridItems(popular);
        jumpButton.setVisibility(View.VISIBLE);
    }

    private void doSearch() {
        String q = query.trim();
        if (q.length() < 2 || q.equals(shownRemoteQuery)) return;
        shownRemoteQuery = q;
        if (job != null) job.cancel(true);
        if (searchLocal.isEmpty()) { message.setVisibility(View.GONE); Skeleton.show(skeleton, true); }
        job = App.io().submit(() -> {
            List<HomeRows.Row> list = HomeRows.search(Store.api(), Store.addons, q);
            App.main(() -> {
                if (isFinishing() || !q.equals(shownRemoteQuery)) return;
                Skeleton.show(skeleton, false);
                if (list == null) {
                    shownRemoteQuery = "";
                    searchRemote = new ArrayList<>();
                    renderSearchResults("Couldn't reach your addons.\nCheck the TV's internet connection.");
                    return;
                }
                searchRemote = list;
                renderSearchResults("Nothing found for “" + q + "” in your addons.");
                List<MetaItem> titles = new ArrayList<>();
                for (HomeRows.Row r : list) titles.addAll(r.items);
                InfoLookup.missing(titles, 40, () -> { if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.BADGE); });
            });
        });
    }

    private void renderSearchResults(String emptyMsg) {
        List<MetaItem> merged = SearchTools.merge(searchLocal, searchRemote);
        List<MetaItem> filtered = SearchTools.filterByType(merged, searchType);
        if (filtered.isEmpty()) {
            adapter = null;
            grid.setAdapter(null);
            jumpButton.setVisibility(View.GONE);
            searchMetaLine.setText("");
            if (emptyMsg != null) {
                message.setText(emptyMsg);
                message.setVisibility(View.VISIBLE);
            } else if (!"all".equals(searchType) && !merged.isEmpty()) {
                message.setText("No " + ("movie".equals(searchType) ? "movies" : "series") + " match this search.");
                message.setVisibility(View.VISIBLE);
            }
            return;
        }
        message.setVisibility(View.GONE);
        Skeleton.show(skeleton, false);
        setGridItems(filtered);
        jumpButton.setVisibility(View.VISIBLE);
    }

    // ---- Private local recent searches (never synced or logged) ----

    private List<String> loadRecent() {
        List<String> out = new ArrayList<>();
        String raw = App.prefs().getString(PREF_RECENT, null);
        if (raw == null) return out;
        try {
            JSONArray a = new JSONArray(raw);
            for (int i = 0; i < a.length() && i < MAX_RECENT; i++) {
                String s = a.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) { }
        return out;
    }

    private void saveRecent(List<String> list) {
        recentQueries = list;
        JSONArray a = new JSONArray();
        for (String s : list) a.put(s);
        App.prefs().edit().putString(PREF_RECENT, a.toString()).apply();
    }

    private void commitRecent() {
        String q = query.trim();
        if (q.length() < 2) return;
        saveRecent(SearchTools.addRecent(recentQueries, q, MAX_RECENT));
    }

    private void rebuildRecentChips() {
        recentRow.removeAllViews();
        if (!showingPopular || recentQueries.isEmpty()) {
            recentSection.setVisibility(View.GONE);
            return;
        }
        recentSection.setVisibility(View.VISIBLE);
        int maxW = getResources().getDisplayMetrics().widthPixels - Ui.dp(this, 260 + Ui.EDGE + 24 + Ui.EDGE);
        int usedW = 0;
        int gap = Ui.dp(this, 8);
        TextView clearChip = Ui.filterChip(this, R.drawable.ic_x);
        clearChip.setMinHeight(Ui.dp(this, 30));
        clearChip.setLayoutParams(new LinearLayout.LayoutParams(-2, -2));
        clearChip.setText("Clear");
        clearChip.measure(0, 0);
        int clearW = clearChip.getMeasuredWidth() + gap;

        for (String q : recentQueries) {
            TextView chip = Ui.filterChip(this, 0);
            chip.setMinHeight(Ui.dp(this, 30));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = gap;
            chip.setLayoutParams(lp);
            chip.setText(q);
            chip.measure(0, 0);
            int w = chip.getMeasuredWidth() + gap;
            if (usedW + w + clearW > maxW && recentRow.getChildCount() > 0) break;
            usedW += w;
            Ui.onOk(chip, () -> { setQuery(q); App.cancel(runSearch); doSearch(); });
            recentRow.addView(chip, lp);
        }
        Ui.onOk(clearChip, () -> {
            saveRecent(new ArrayList<>());
            rebuildRecentChips();
            lastKey.requestFocus();
        });
        recentRow.addView(clearChip, new LinearLayout.LayoutParams(-2, -2));
    }

    // ========================================================================================
    // LIBRARY MODE
    // ========================================================================================

    private void buildLibrary(LinearLayout root) {
        int pad = Ui.dp(this, Ui.EDGE);
        SharedPreferences p = App.prefs();
        String savedSort = p.getString("library.sortMode", null);
        if (savedSort != null) filter.sort = savedSort;
        else if (p.getBoolean("library.sort", false)) filter.sort = Filter.SORT_RATING;

        categoryBar = new LinearLayout(this);
        categoryBar.setOrientation(LinearLayout.HORIZONTAL);
        categoryBar.setPadding(pad, 0, pad, Ui.dp(this, 10));
        root.addView(categoryBar, new LinearLayout.LayoutParams(-1, -2));

        filters = new LinearLayout(this);
        filters.setOrientation(LinearLayout.HORIZONTAL);
        filters.setPadding(pad, 0, pad, Ui.dp(this, 14));
        genreButton = Ui.dropdown(filterButton(R.drawable.ic_list_filter));
        decadeButton = Ui.dropdown(filterButton(R.drawable.ic_calendar));
        ratingButton = Ui.dropdown(filterButton(R.drawable.ic_star));
        watchedButton = filterButton(R.drawable.ic_eye);
        sortButton = Ui.dropdown(filterButton(R.drawable.ic_arrow_down_wide_narrow));
        clearButton = filterButton(R.drawable.ic_x);
        clearButton.setText("Clear");
        clearButton.setVisibility(View.GONE);

        Ui.onOk(genreButton, this::pickGenre);
        Ui.onOk(decadeButton, this::pickDecade);
        Ui.onOk(ratingButton, this::pickRating);
        Ui.onOk(watchedButton, () -> { filter.nextWatched(); applyLibraryFilters(true); });
        Ui.onOk(sortButton, this::pickSort);
        Ui.onOk(clearButton, () -> {
            filter.reset();
            libCategory = "all";
            App.prefs().edit().putString("library.sortMode", Filter.SORT_RECENT).putBoolean("library.sort", false).apply();
            applyLibraryFilters(true);
            genreButton.requestFocus();
        });
        root.addView(filters, new LinearLayout.LayoutParams(-1, -2));
        if (!Features.on("libraryFilters")) { filter.reset(); filters.setVisibility(View.GONE); }
        filterLabels();

        float screenDp = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density;
        cardDp = (int) ((screenDp - 2 * Ui.EDGE - LIB_COLUMNS * 12) / LIB_COLUMNS);

        FrameLayout content = new FrameLayout(this);
        content.setClipChildren(false);
        content.setClipToPadding(false);

        message = Ui.text(this, 17, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        message.setPadding(pad, Ui.dp(this, 80), pad, 0);
        content.addView(message, new FrameLayout.LayoutParams(-1, -2));

        skeleton = Skeleton.grid(this, LIB_COLUMNS, cardDp, 12, 12, Ui.EDGE, 12, 3);
        content.addView(skeleton, new FrameLayout.LayoutParams(-1, -2));
        Skeleton.show(skeleton, false);

        grid = new RecyclerView(this);
        grid.setLayoutManager(new GridLayoutManager(this, LIB_COLUMNS));
        grid.setItemAnimator(null);
        grid.setClipToPadding(false);
        grid.setClipChildren(false);
        grid.setPadding(pad, Ui.dp(this, 12), Ui.dp(this, Ui.EDGE - 12), Ui.dp(this, 48));
        int gap = Ui.dp(this, 12);
        grid.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(Rect out, View v, RecyclerView parent, RecyclerView.State st) { out.bottom = gap; }
        });
        content.addView(grid, new FrameLayout.LayoutParams(-1, -1));
        // 10 dp static top fade (same as Discover) so scrolled posters are never cut hard at the top.
        View topFade = new View(this);
        topFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Ui.BG, Ui.BG & 0x00FFFFFF}));
        content.addView(topFade, new FrameLayout.LayoutParams(-1, Ui.dp(this, 10), Gravity.TOP));
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private TextView filterButton(int icon) {
        TextView b = Ui.filterChip(this, icon);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 10);
        filters.addView(b, lp);
        return b;
    }

    private void refreshLibrary() {
        if (job != null) job.cancel(true);
        if (io.github.iamalisufyan.stremioplus.tvnative.data.Account.authKey() == null) {
            Skeleton.show(skeleton, false);
            applyLibraryFilters(false);
            if (adapter == null || adapter.getItemCount() == 0) {
                message.setText("Not signed in. Sign in to see your Stremio library, or add local folders in Settings.");
                message.setVisibility(View.VISIBLE);
            }
            return;
        }
        job = App.io().submit(() -> {
            try {
                List<LibraryItem> lib = Store.api().library();
                Store.library = lib;
                App.main(() -> { if (!isFinishing()) showLibrary(lib); });
            } catch (Exception e) {
                App.main(() -> {
                    if (adapter != null || isFinishing()) return;
                    Skeleton.show(skeleton, false);
                    applyLibraryFilters(false);
                    if (adapter != null && adapter.getItemCount() > 0) return;
                    message.setText("Couldn't load your library.\nCheck the TV's internet connection.");
                    message.setVisibility(View.VISIBLE);
                });
            }
        });
    }

    private void showLibrary(List<LibraryItem> lib) {
        rawLibrary = new ArrayList<>();
        for (LibraryItem i : lib) if (!i.removed) rawLibrary.add(i);
        rawLibrary.sort((a, b) -> Long.compare(b.mtime, a.mtime));
        List<MetaItem> all = new ArrayList<>();
        for (LibraryItem i : rawLibrary) all.add(ContinueWatching.asMeta(i));
        InfoLookup.missing(all, 200, () -> {
            if (isFinishing()) return;
            if (!filter.isDefault()) applyLibraryFilters(false);
            else if (adapter != null) adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.BADGE);
        });
        applyLibraryFilters(false);
    }

    private void applyLibraryFilters(boolean fromFilterControl) {
        boolean wasInGrid = grid != null && grid.hasFocus();
        boolean wasInFilters = filters != null && filters.hasFocus();
        boolean wasInCats = categoryBar != null && categoryBar.hasFocus();
        if (wasInGrid && adapter != null) {
            View f = grid.findContainingItemView(getCurrentFocus());
            int pos = f != null ? grid.getChildAdapterPosition(f) : -1;
            if (pos >= 0 && pos < adapter.getItemCount()) {
                lastFocusedPos = pos;
                lastFocusedId = adapter.item(pos).id;
            }
        }

        // Gather category lists.
        downloaded = Features.on("localFiles") ? Downloads.get().finished() : new ArrayList<>();
        localFiles = Features.on("localFiles") ? LocalFiles.last : new ArrayList<>();
        downloadMap.clear();
        localMap.clear();

        List<MetaItem> dlItems = new ArrayList<>();
        for (Download d : downloaded) {
            MetaItem m = downloadAsMeta(d);
            dlItems.add(m);
            downloadMap.put(m.type + ":" + m.id, d);
        }
        List<MetaItem> lfItems = new ArrayList<>();
        for (LocalFiles.Item i : localFiles) {
            lfItems.add(i.meta);
            localMap.put(i.meta.type + ":" + i.meta.id, i);
        }
        List<MetaItem> movieItems = new ArrayList<>(), seriesItems = new ArrayList<>(), otherItems = new ArrayList<>();
        for (LibraryItem i : rawLibrary) {
            MetaItem m = ContinueWatching.asMeta(i);
            if ("movie".equals(i.type)) movieItems.add(m);
            else if ("series".equals(i.type)) seriesItems.add(m);
            else otherItems.add(m);
        }

        rebuildCategoryPills(movieItems.size(), seriesItems.size(), dlItems.size(), lfItems.size(), otherItems.size());
        filterLabels();

        List<MetaItem> pool = new ArrayList<>();
        if ("movie".equals(libCategory)) pool.addAll(movieItems);
        else if ("series".equals(libCategory)) pool.addAll(seriesItems);
        else if ("downloaded".equals(libCategory)) pool.addAll(dlItems);
        else if ("local".equals(libCategory)) pool.addAll(lfItems);
        else if ("other".equals(libCategory)) pool.addAll(otherItems);
        else {
            pool.addAll(dlItems);
            pool.addAll(lfItems);
            Set<String> seen = new HashSet<>();
            for (MetaItem m : pool) seen.add(m.type + ":" + m.id);
            for (LibraryItem i : rawLibrary) {
                MetaItem m = ContinueWatching.asMeta(i);
                if (seen.add(m.type + ":" + m.id)) pool.add(m);
            }
        }

        List<MetaItem> shown = ("downloaded".equals(libCategory) || "local".equals(libCategory))
            ? pool : filter.apply(pool, watchedIds());

        Skeleton.show(skeleton, false);
        if (shown.isEmpty()) {
            adapter = null;
            grid.setAdapter(null);
            boolean totalEmpty = rawLibrary.isEmpty() && dlItems.isEmpty() && lfItems.isEmpty();
            showFilters(!totalEmpty);                                 // nothing to filter in an empty library
            message.setText(totalEmpty ? "Your library is empty.\nAdd titles to it in any Stremio app."
                : "Nothing in your library matches these filters.");
            message.setVisibility(View.VISIBLE);
            // Keep focus on the filter or category pill when a filter leaves nothing.
            if (!wasInFilters && !wasInCats && !bar.contains(getCurrentFocus())) {
                if (filters.getVisibility() == View.VISIBLE) genreButton.requestFocus();
                else if (!categoryPills.isEmpty()) activeCategoryPill().requestFocus();
                else bar.currentItem().requestFocus();
            }
            return;
        }

        showFilters(true);
        message.setVisibility(View.GONE);
        setGridItems(shown);

        if (fromFilterControl) return;
        if (wasInGrid || (!wasInFilters && !wasInCats && !bar.contains(getCurrentFocus()))) {
            int target = 0;
            if (lastFocusedId != null) {
                for (int i = 0; i < shown.size(); i++) if (lastFocusedId.equals(shown.get(i).id)) { target = i; break; }
                if (target == 0 && lastFocusedPos > 0 && !shown.get(0).id.equals(lastFocusedId)) {
                    target = Math.min(lastFocusedPos, shown.size() - 1);
                }
            }
            focusGridAt(target);
        }
    }

    private void showFilters(boolean show) {
        if (!Features.on("libraryFilters")) return;
        if (!show && filters.hasFocus()) bar.currentItem().requestFocus();
        filters.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void rebuildCategoryPills(int movies, int series, int dl, int local, int other) {
        View focused = getCurrentFocus();
        String focusedCat = null;
        for (int i = 0; i < categoryPills.size(); i++) {
            if (categoryPills.get(i) == focused) focusedCat = categoryKeys.get(i);
        }
        categoryBar.removeAllViews();
        categoryPills.clear();
        categoryKeys.clear();

        List<String> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        keys.add("all"); labels.add("All");
        if (movies > 0) { keys.add("movie"); labels.add("Movies (" + movies + ")"); }
        if (series > 0) { keys.add("series"); labels.add("Series (" + series + ")"); }
        if (dl > 0) { keys.add("downloaded"); labels.add("Downloaded (" + dl + ")"); }
        if (local > 0) { keys.add("local"); labels.add("Local (" + local + ")"); }
        if (other > 0) { keys.add("other"); labels.add("Other (" + other + ")"); }

        if (!keys.contains(libCategory)) libCategory = "all";
        if (keys.size() <= 1) { categoryBar.setVisibility(View.GONE); return; }
        categoryBar.setVisibility(View.VISIBLE);

        TextView restore = null;
        for (int i = 0; i < keys.size(); i++) {
            String key = keys.get(i);
            TextView pill = Ui.filterChip(this, 0);
            pill.setMinHeight(Ui.dp(this, 30));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            categoryBar.addView(pill, lp);
            pill.setText(labels.get(i));
            Ui.setChipActive(pill, key.equals(libCategory));
            Ui.onOk(pill, () -> {
                if (libCategory.equals(key)) return;
                libCategory = key;
                applyLibraryFilters(true);
            });
            categoryPills.add(pill);
            categoryKeys.add(key);
            if (key.equals(focusedCat)) restore = pill;
        }
        if (restore != null) restore.requestFocus();
    }

    private TextView activeCategoryPill() {
        for (int i = 0; i < categoryKeys.size(); i++) if (categoryKeys.get(i).equals(libCategory)) return categoryPills.get(i);
        return categoryPills.get(0);
    }

    private void filterLabels() {
        genreButton.setText(filter.genre == null ? "All genres" : filter.genre);
        Ui.setChipActive(genreButton, filter.genre != null);

        decadeButton.setText(filter.decade == 0 ? "Any decade" : filter.decade + "s");
        Ui.setChipActive(decadeButton, filter.decade != 0);

        int r = 0;
        for (int i = 0; i < RATING_MINS.length; i++) if (RATING_MINS[i] == filter.minRating) r = i;
        ratingButton.setText(RATING_NAMES[r]);
        Ui.setChipActive(ratingButton, filter.minRating > 0);

        watchedButton.setText(filter.watchedLabel());
        int wIcon = Filter.HIDE.equals(filter.watched) ? R.drawable.ic_eye_off
            : Filter.ONLY.equals(filter.watched) ? R.drawable.ic_check : R.drawable.ic_eye;
        Ui.setIcon(watchedButton, wIcon);
        Ui.setChipActive(watchedButton, !Filter.ALL.equals(filter.watched));

        sortButton.setText(filter.sortLabel());
        Ui.setChipActive(sortButton, !Filter.SORT_RECENT.equals(filter.sort));

        boolean anyActive = !filter.isDefault() || !"all".equals(libCategory);
        clearButton.setVisibility(anyActive ? View.VISIBLE : View.GONE);
    }

    private List<MetaItem> libraryMetaItems() {
        List<MetaItem> all = new ArrayList<>();
        for (LibraryItem i : rawLibrary) all.add(ContinueWatching.asMeta(i));
        return all;
    }

    private void pickGenre() {
        List<String> names = new ArrayList<>(Collections.singletonList("All genres"));
        names.addAll(Filter.genres(libraryMetaItems()));
        Choice.show(this, "Genre", names, filter.genre == null ? 0 : Math.max(0, names.indexOf(filter.genre)),
            i -> { filter.genre = i == 0 ? null : names.get(i); applyLibraryFilters(true); });
    }

    private void pickDecade() {
        List<Integer> decades = Filter.decades(libraryMetaItems());
        List<String> names = new ArrayList<>(Collections.singletonList("Any decade"));
        for (int d : decades) names.add(d + "s");
        Choice.show(this, "Decade", names, filter.decade == 0 ? 0 : decades.indexOf(filter.decade) + 1,
            i -> { filter.decade = i == 0 ? 0 : decades.get(i - 1); applyLibraryFilters(true); });
    }

    private void pickRating() {
        int at = 0;
        for (int i = 0; i < RATING_MINS.length; i++) if (RATING_MINS[i] == filter.minRating) at = i;
        Choice.show(this, "IMDb rating", Arrays.asList(RATING_NAMES), at,
            i -> { filter.minRating = RATING_MINS[i]; applyLibraryFilters(true); });
    }

    private void pickSort() {
        int at = 0;
        for (int i = 0; i < SORT_KEYS.length; i++) if (SORT_KEYS[i].equals(filter.sort)) at = i;
        Choice.show(this, "Sort by", Arrays.asList(SORT_NAMES), at, i -> {
            filter.sort = SORT_KEYS[i];
            filter.byRating = Filter.SORT_RATING.equals(filter.sort);
            App.prefs().edit().putString("library.sortMode", filter.sort).putBoolean("library.sort", filter.byRating).apply();
            applyLibraryFilters(true);
        });
    }

    // ========================================================================================
    // SHARED GRID, FOCUS & ACTIONS
    // ========================================================================================

    private void setGridItems(List<MetaItem> items) {
        HomeRows.Row row = new HomeRows.Row("", items, null);
        Set<String> watched = watchedIds();
        if (adapter == null) {
            adapter = new PosterAdapter(this, 0, row, this, cardDp);
            adapter.setWatchedIds(watched);
            grid.setAdapter(adapter);
        } else {
            adapter.setWatchedIds(watched);
            adapter.setData(row);
        }
    }

    private static Set<String> watchedIds() {
        Set<String> s = new HashSet<>();
        for (LibraryItem i : Store.library) if (i.watched) s.add(i.id);
        return s;
    }

    private void focusGridAt(int index) {
        if (adapter == null || adapter.getItemCount() == 0) return;
        int pos = Math.max(0, Math.min(index, adapter.getItemCount() - 1));
        RecyclerView.ViewHolder h = grid.findViewHolderForAdapterPosition(pos);
        if (h != null) h.itemView.requestFocus();
        else {
            grid.scrollToPosition(pos);
            grid.post(() -> {
                RecyclerView.ViewHolder vh = grid.findViewHolderForAdapterPosition(pos);
                if (vh != null) vh.itemView.requestFocus();
            });
        }
    }

    @Override public void onFocus(int row, int position, MetaItem item) {
        lastFocusedPos = position;
        lastFocusedId = item != null ? item.id : null;
        if (search && item != null) {
            String typeLabel = "movie".equals(item.type) ? "Movie" : "series".equals(item.type) ? "Series" : item.type;
            searchMetaLine.setText(Ui.metaLine(item.name, item.releaseInfo, typeLabel, Ratings.of(item)));
            searchMetaLine.setVisibility(View.VISIBLE);
        }
    }

    @Override public void onOpen(int row, int position, MetaItem item) {
        long now = SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;
        lastOpen = now;
        lastFocusedPos = position;
        lastFocusedId = item.id;
        if (search && !showingPopular) commitRecent();
        String k = item.type + ":" + item.id;
        boolean preferDirect = search ? !inLibrary(item.id) : ("all".equals(libCategory) || "downloaded".equals(libCategory) || "local".equals(libCategory));
        Download d = downloadMap.get(k);
        if (d != null && (preferDirect || "downloaded".equals(libCategory))) {
            DownloadsActivity.play(this, d);
            return;
        }
        LocalFiles.Item lf = localMap.get(k);
        if (lf != null && (preferDirect || "local".equals(libCategory) || (item.id != null && item.id.startsWith(LocalFiles.NO_TITLE)))) {
            LocalFiles.play(this, lf);
            return;
        }
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background));
    }

    private static boolean inLibrary(String id) {
        LibraryItem i = Store.libraryItem(id);
        return i != null && !i.removed;
    }

    @Override public boolean onLongPress(int row, int position, MetaItem item) {
        lastFocusedPos = position;
        lastFocusedId = item.id;
        Choice.cardActions(this, item, () -> {
            if (search) {
                if (adapter != null) {
                    adapter.setWatchedIds(watchedIds());
                    adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.WATCHED);
                }
            } else {
                showLibrary(Store.library);
            }
        });
        return true;
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (search) {
            if (adapter != null) {
                adapter.setWatchedIds(watchedIds());
                adapter.notifyItemRangeChanged(0, adapter.getItemCount(), PosterAdapter.WATCHED);
            }
        } else {
            refreshLibrary();
            scanFiles();
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        View f = getCurrentFocus();
        boolean inBar = bar.contains(f);
        boolean inGrid = grid != null && grid.hasFocus();

        if (search) return dispatchSearchKey(e, f, inBar, inGrid);
        return dispatchLibraryKey(e, f, inBar, inGrid);
    }

    private boolean dispatchSearchKey(KeyEvent e, View f, boolean inBar, boolean inGrid) {
        boolean inKeys = keyboard != null && keyboard.hasFocus();
        boolean inPills = searchPillsBar != null && searchPillsBar.hasFocus();
        boolean inRecent = recentRow != null && recentRow.hasFocus();
        int code = e.getKeyCode();

        // Physical keyboard input types directly into the query without ever opening Gboard TV.
        if (code == KeyEvent.KEYCODE_DEL) { backspaceQuery(); return true; }
        int uni = e.getUnicodeChar();
        if (uni >= 32 && !e.isCtrlPressed() && !e.isAltPressed()
            && code != KeyEvent.KEYCODE_DPAD_CENTER && code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_NUMPAD_ENTER) {
            appendQuery(String.valueOf((char) uni));
            return true;
        }

        switch (code) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (inBar) { lastKey.requestFocus(); return true; }
                if (inPills || inRecent) { focusGridAt(0); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (inPills || inRecent) { bar.currentItem().requestFocus(); return true; }
                if (inGrid) {
                    View item = grid.findContainingItemView(f);
                    if (item != null && grid.getChildAdapterPosition(item) < SEARCH_COLUMNS) {
                        if (searchPillsBar.getVisibility() == View.VISIBLE) { searchPillAll.requestFocus(); return true; }
                        if (recentSection.getVisibility() == View.VISIBLE && recentRow.getChildCount() > 0) {
                            recentRow.getChildAt(0).requestFocus();
                            return true;
                        }
                        bar.currentItem().requestFocus();
                        return true;
                    }
                }
                if (inKeys && f != null && f.getParent() == keyboard.getChildAt(0)) {
                    bar.currentItem().requestFocus();
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (inKeys && f != null && f.getParent() instanceof ViewGroup) {
                    ViewGroup row = (ViewGroup) f.getParent();
                    if (isRightmostVisible(row, f)) {
                        if (adapter != null && adapter.getItemCount() > 0) focusGridAt(0);
                        else if (recentSection.getVisibility() == View.VISIBLE && recentRow.getChildCount() > 0) recentRow.getChildAt(0).requestFocus();
                        else if (searchPillsBar.getVisibility() == View.VISIBLE) searchPillAll.requestFocus();   // a filter that left nothing
                        return true;
                    }
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (inGrid) {
                    View item = grid.findContainingItemView(f);
                    if (item != null && grid.getChildAdapterPosition(item) % SEARCH_COLUMNS == 0) { lastKey.requestFocus(); return true; }
                }
                if (inPills && f == searchPillAll) { lastKey.requestFocus(); return true; }
                if (inRecent && recentRow.getChildCount() > 0 && f == recentRow.getChildAt(0)) { lastKey.requestFocus(); return true; }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (inGrid || inKeys || inPills || inRecent) { bar.currentItem().requestFocus(); return true; }
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    private static boolean isRightmostVisible(ViewGroup row, View target) {
        int last = -1;
        for (int i = 0; i < row.getChildCount(); i++) {
            if (row.getChildAt(i).getVisibility() == View.VISIBLE) last = i;
        }
        return last >= 0 && row.getChildAt(last) == target;
    }

    private boolean dispatchLibraryKey(KeyEvent e, View f, boolean inBar, boolean inGrid) {
        boolean inCats = categoryBar != null && categoryBar.hasFocus();
        boolean inFilters = filters != null && filters.hasFocus();
        boolean hasCats = categoryBar != null && categoryBar.getVisibility() == View.VISIBLE && !categoryPills.isEmpty();
        boolean hasFilters = filters != null && filters.getVisibility() == View.VISIBLE;

        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (inBar) {
                    if (hasCats) activeCategoryPill().requestFocus();
                    else if (hasFilters) genreButton.requestFocus();
                    else focusGridAt(0);
                    return true;
                }
                if (inCats) {
                    if (hasFilters) genreButton.requestFocus();
                    else focusGridAt(0);
                    return true;
                }
                if (inFilters) { focusGridAt(0); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (inGrid) {
                    View item = grid.findContainingItemView(f);
                    if (item != null && grid.getChildAdapterPosition(item) < LIB_COLUMNS) {
                        if (hasFilters) genreButton.requestFocus();
                        else if (hasCats) activeCategoryPill().requestFocus();
                        else bar.currentItem().requestFocus();
                        return true;
                    }
                }
                if (inFilters) {
                    if (hasCats) activeCategoryPill().requestFocus();
                    else bar.currentItem().requestFocus();
                    return true;
                }
                if (inCats) { bar.currentItem().requestFocus(); return true; }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (inGrid || inFilters || inCats) { bar.currentItem().requestFocus(); return true; }
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onDestroy() {
        App.cancel(runSearch);
        App.cancel(saveRecentTimer);
        if (job != null) job.cancel(true);
        super.onDestroy();
    }
}
