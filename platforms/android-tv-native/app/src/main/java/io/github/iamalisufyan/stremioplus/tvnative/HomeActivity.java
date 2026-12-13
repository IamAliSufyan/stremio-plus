package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.data.ContinueWatching;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.data.RowPrefs;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.RowsAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;

/**
 * Home: fixed ambient spotlight area at the top (~43% of screen) that follows the focused card
 * (debounced 250 ms), quick type filter pills (All | Movies | Series), and uniform rows below.
 * Continue watching renders as 16:9 cards with episode still / backdrop and time remaining.
 */
public final class HomeActivity extends Activity implements PosterAdapter.Listener {
    private static final int AMBIENT_DELAY = 250;
    private static final String CONTINUE = "Continue watching";

    private long lastOpen;
    private FrameLayout root;
    private TopBar bar;
    private final int madeAt = Features.generation;
    private boolean spotlightOn;
    private int ambientH;

    // Ambient spotlight header.
    private FrameLayout hero;
    private ImageView heroImage, heroLogo;
    private TextView heroTitle, heroMeta, heroText, heroPlay, heroInfo;
    private MetaItem spotlightItem, shownItem;
    private String shownBackdrop;

    // Quick type filter pills (in-memory, not persisted).
    private LinearLayout pillsBar;
    private TextView pillAll, pillMovies, pillSeries;
    private String typeFilter = "all";

    // Rows list.
    private RecyclerView rowsList;
    private RowsAdapter rows;
    private int currentRow;
    private boolean rowsScrolling;
    private MetaItem pendingAmbient;
    private final Runnable showAmbient = this::showAmbient;

    // Error & empty states.
    private LinearLayout errorBox;
    private ImageView errorIcon;
    private TextView message, retry, openDownloads;
    private Future<?> loading;
    private View skeleton;

    /** Every row, hidden ones included; what's shown follows Edit home rows and typeFilter. */
    private List<HomeRows.Row> allRows = new ArrayList<>();
    private List<HomeRows.Row> visibleRows = new ArrayList<>();
    private String shownPrefs = "";

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Account.authKey() == null) {
            startActivity(new Intent(this, SignInActivity.class));
            finish();
            return;
        }
        buildViews();
        load();
    }

    private void buildViews() {
        int w = getResources().getDisplayMetrics().widthPixels;
        int h = getResources().getDisplayMetrics().heightPixels;
        spotlightOn = Features.on("spotlight");
        ambientH = spotlightOn ? Math.max(Ui.dp(this, 246), Math.round(h * 0.43f)) : 0;

        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        buildAmbient(w);

        bar = new TopBar(this, TopBar.HOME, this::focusContent);
        root.addView(bar.view, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        buildPills();

        rowsList = new RecyclerView(this);
        rowsList.setLayoutManager(new LinearLayoutManager(this) {
            @Override public boolean requestChildRectangleOnScreen(RecyclerView parent, View child, android.graphics.Rect rect,
                                                                   boolean immediate, boolean focusedChildVisible) { return false; }
        });
        rowsList.setItemAnimator(null);
        rowsList.setClipChildren(false);
        rowsList.setClipToPadding(false);
        rowsList.setPadding(0, Ui.dp(this, 8), 0, h / 2);
        rowsList.setItemViewCacheSize(4);
        rowsList.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrollStateChanged(RecyclerView rv, int newState) {
                rowsScrolling = newState != RecyclerView.SCROLL_STATE_IDLE;
                if (rowsScrolling) App.cancel(showAmbient);
                else if (pendingAmbient != null) App.mainDelayed(showAmbient, AMBIENT_DELAY);
            }
        });
        int rowsTop = spotlightOn ? ambientH : Ui.dp(this, 108);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, -1);
        rp.topMargin = rowsTop;
        root.addView(rowsList, rp);

        bar.view.bringToFront();
        pillsBar.bringToFront();

        skeleton = Skeleton.rows(this, 3, spotlightOn ? Math.max(0, ambientH - Ui.dp(this, 108)) : 0);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -2);
        sp.topMargin = Ui.dp(this, 108);
        root.addView(skeleton, sp);
        Skeleton.show(skeleton, false);

        buildErrorState();
        setContentView(root);
    }

    private void buildAmbient(int w) {
        hero = new FrameLayout(this);
        hero.setBackgroundColor(Ui.BG);

        heroImage = new ImageView(this);
        heroImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(heroImage, new FrameLayout.LayoutParams(-1, -1));

        int bg = Ui.BG & 0x00FFFFFF;
        View fadeLeft = new View(this);
        fadeLeft.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{bg | 0xF2000000, bg | 0xB8000000, bg}));
        hero.addView(fadeLeft, new FrameLayout.LayoutParams(w * 65 / 100, -1, Gravity.START));

        View fadeBottom = new View(this);
        fadeBottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{Ui.BG, bg | 0xB8000000, bg}));
        hero.addView(fadeBottom, new FrameLayout.LayoutParams(-1, Math.max(1, ambientH * 65 / 100), Gravity.BOTTOM));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(Ui.dp(this, Ui.EDGE), 0, Ui.dp(this, Ui.EDGE), Ui.dp(this, 12));

        FrameLayout heading = new FrameLayout(this);
        heroTitle = Ui.text(this, 24, Ui.FOCUS, true, 1);
        heroTitle.setShadowLayer(4, 0, 2, 0xCC000000);
        heading.addView(heroTitle, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        heroLogo = new ImageView(this);
        heroLogo.setAdjustViewBounds(true);
        heroLogo.setMaxWidth(Ui.dp(this, 260));
        heroLogo.setMaxHeight(Ui.dp(this, 42));
        heroLogo.setScaleType(ImageView.ScaleType.FIT_START);
        heading.addView(heroLogo, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
        info.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, 42)));

        heroMeta = Ui.text(this, 13, Ui.FOCUS, true, 1);
        heroMeta.setShadowLayer(3, 0, 1, 0xCC000000);
        heroMeta.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 4));
        info.addView(heroMeta, new LinearLayout.LayoutParams(-1, -2));

        heroText = Ui.text(this, 13.5f, Ui.TEXT, false, 3);
        heroText.setShadowLayer(3, 0, 1, 0xCC000000);
        heroText.setLineSpacing(Ui.dp(this, 2), 1f);
        info.addView(heroText, new LinearLayout.LayoutParams(w * 46 / 100, -2));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, Ui.dp(this, 10), 0, 0);
        heroPlay = Ui.button(this, "Play", R.drawable.ic_play, true);
        heroPlay.setMinHeight(Ui.dp(this, 38));
        heroInfo = Ui.button(this, "More Info", R.drawable.ic_info, false);
        heroInfo.setMinHeight(Ui.dp(this, 38));
        buttons.addView(heroPlay, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.leftMargin = Ui.dp(this, 10);
        buttons.addView(heroInfo, bp);
        info.addView(buttons, new LinearLayout.LayoutParams(-2, -2));

        Ui.onOk(heroPlay, () -> openShown(true));
        Ui.onOk(heroInfo, () -> openShown(false));
        hero.addView(info, new FrameLayout.LayoutParams(w * 65 / 100, -2, Gravity.BOTTOM | Gravity.START));
        hero.setVisibility(spotlightOn ? View.INVISIBLE : View.GONE);
        root.addView(hero, new FrameLayout.LayoutParams(-1, ambientH, Gravity.TOP));
    }

    private void buildPills() {
        pillsBar = new LinearLayout(this);
        pillsBar.setOrientation(LinearLayout.HORIZONTAL);
        pillsBar.setPadding(Ui.dp(this, Ui.EDGE), 0, Ui.dp(this, Ui.EDGE), 0);
        pillAll = typePill("All", "all");
        pillMovies = typePill("Movies", "movie");
        pillSeries = typePill("Series", "series");
        pillsBar.setVisibility(View.INVISIBLE);
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        pp.topMargin = Ui.dp(this, 73);
        root.addView(pillsBar, pp);
        stylePills();
    }

    private TextView typePill(String label, String value) {
        TextView b = Ui.filterChip(this, 0);
        b.setMinHeight(Ui.dp(this, 30));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 8);
        pillsBar.addView(b, lp);
        b.setText(label);
        Ui.onOk(b, () -> {
            if (typeFilter.equals(value)) return;
            typeFilter = value;
            stylePills();
            applyTypeFilter();
        });
        return b;
    }

    private void stylePills() {
        Ui.setChipActive(pillAll, "all".equals(typeFilter));
        Ui.setChipActive(pillMovies, "movie".equals(typeFilter));
        Ui.setChipActive(pillSeries, "series".equals(typeFilter));
    }

    private void buildErrorState() {
        errorBox = new LinearLayout(this);
        errorBox.setOrientation(LinearLayout.VERTICAL);
        errorBox.setGravity(Gravity.CENTER_HORIZONTAL);
        errorBox.setVisibility(View.GONE);

        errorIcon = new ImageView(this);
        errorIcon.setImageDrawable(Ui.icon(this, R.drawable.ic_wifi_off, 40, Ui.TEXT_DIM));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40));
        ip.bottomMargin = Ui.dp(this, 14);
        errorBox.addView(errorIcon, ip);

        message = Ui.text(this, 18, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, -2);
        mp.bottomMargin = Ui.dp(this, 20);
        errorBox.addView(message, mp);

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        retry = Ui.button(this, "Try again", true);
        Ui.onOk(retry, this::load);
        actions.addView(retry, new LinearLayout.LayoutParams(-2, -2));

        openDownloads = Ui.button(this, "Open Downloads", R.drawable.ic_download, false);
        openDownloads.setVisibility(View.GONE);
        Ui.onOk(openDownloads, () -> startActivity(new Intent(this, DownloadsActivity.class)));
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(-2, -2);
        dp.leftMargin = Ui.dp(this, 12);
        actions.addView(openDownloads, dp);
        errorBox.addView(actions, new LinearLayout.LayoutParams(-2, -2));

        root.addView(errorBox, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
    }

    // ---- Ambient spotlight updates -------------------------------------------------------

    private void pickSpotlight(List<HomeRows.Row> visible) {
        spotlightItem = null;
        for (HomeRows.Row r : visible) {
            if (!r.title.equals(CONTINUE) && !r.items.isEmpty()) { spotlightItem = r.items.get(0); break; }
        }
        if (spotlightItem == null && !visible.isEmpty() && !visible.get(0).items.isEmpty()) {
            spotlightItem = visible.get(0).items.get(0);
        }
        if (!spotlightOn || spotlightItem == null) {
            hero.setVisibility(View.GONE);
            return;
        }
        hero.setVisibility(View.VISIBLE);
        bindAmbient(spotlightItem);
    }

    private void showAmbient() {
        if (rowsScrolling || !spotlightOn) return;
        final MetaItem m = pendingAmbient;
        if (m == null) return;
        MetaItem show = m;
        if (m.description == null) {
            MetaItem full = MetaCache.cached(m.type, m.id);
            if (full != null) show = full;
            else App.io().execute(() -> {
                MetaItem got = MetaCache.get(m.type, m.id);
                if (got != null) App.main(() -> {
                    if (pendingAmbient == m && !isFinishing()) { pendingAmbient = got; bindAmbient(got); }
                });
            });
        }
        bindAmbient(show);
    }

    private void bindAmbient(MetaItem m) {
        if (!spotlightOn || m == null) return;
        shownItem = m;
        hero.setVisibility(View.VISIBLE);
        heroTitle.setText(m.name != null ? m.name : "");
        heroTitle.setVisibility(View.VISIBLE);
        Images.load(heroLogo, m.logoImage(), Ui.dp(this, 260),
            ok -> heroTitle.setVisibility(ok ? View.INVISIBLE : View.VISIBLE), true);
        CharSequence line = Ui.metaLine(m.releaseInfo, m.runtime, m.genreLine(), Ratings.of(m));
        heroMeta.setText(line);
        heroMeta.setVisibility(line.length() > 0 ? View.VISIBLE : View.GONE);
        heroText.setText(m.description == null ? "" : m.description);

        if (!Store.backdropsOn()) {
            shownBackdrop = null;
            heroImage.setImageDrawable(null);
            return;
        }
        String pic = m.wideImage();
        if (pic == null || pic.equals(shownBackdrop)) return;
        shownBackdrop = pic;
        int targetW = Math.min(960, getResources().getDisplayMetrics().widthPixels * 2 / 3);
        Images.load(heroImage, pic, targetW, ok -> {
            if (!ok || !Ui.animationsOn()) { heroImage.setAlpha(1f); return; }
            heroImage.animate().cancel();
            heroImage.setAlpha(0f);
            heroImage.animate().alpha(1f).setDuration(150).start();
        }, true);
    }

    private void openShown(boolean play) {
        MetaItem m = shownItem != null ? shownItem : spotlightItem;
        if (m == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;
        lastOpen = now;
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", m.type).putExtra("id", m.id).putExtra("name", m.name)
            .putExtra("poster", m.poster).putExtra("background", m.background).putExtra("play", play));
    }

    private void focusContent() {
        if (spotlightOn && (shownItem != null || spotlightItem != null)) {
            if (rows != null) rows.setCurrent(rowsList, -1);
            heroPlay.requestFocus();
        } else {
            focusRow(currentRow);
        }
    }

    // ---- Loading ------------------------------------------------------------------------

    private void load() {
        errorBox.setVisibility(View.GONE);
        Skeleton.show(skeleton, true);
        Sync.pull(true, this::settingsChanged);
        if (loading != null) loading.cancel(true);
        loading = App.io().submit(() -> {
            Api api = Store.api();
            Store.readAddons();
            try {
                Future<List<LibraryItem>> lib = App.io().submit(api::library);
                List<Addon> addons = Store.loadAddons(api);
                List<HomeRows.Row> list = new ArrayList<>();
                List<HomeRows.Row> catalogs = HomeRows.load(api, addons);
                Store.homeRows = catalogs;
                List<LibraryItem> library;
                try { library = lib.get(); } catch (Exception e) { library = new ArrayList<>(); }
                Store.library = library;
                App.main(() -> { if (Store.onLibrary != null) Store.onLibrary.run(); });
                HomeRows.Row cw = continueRow(library);
                if (cw != null) list.add(cw);
                list.addAll(catalogs);
                App.main(() -> show(list));
            } catch (Exception e) {
                App.main(this::failed);
            }
        });
    }

    private static HomeRows.Row continueRow(List<LibraryItem> library) {
        List<LibraryItem> items = ContinueWatching.from(library, 20);
        if (items.isEmpty()) return null;
        List<MetaItem> metas = new ArrayList<>();
        List<Float> progress = new ArrayList<>();
        List<String> subtitles = new ArrayList<>();
        List<String> thumbs = new ArrayList<>();
        for (LibraryItem i : items) {
            MetaItem cached = MetaCache.cached(i.type, i.id);
            metas.add(ContinueWatching.asMeta(i));
            progress.add(i.duration > 0 ? (float) (i.timeOffset / i.duration) : 0f);
            subtitles.add(ContinueWatching.subtitle(i));
            thumbs.add(ContinueWatching.cardImage(i, cached));
        }
        return new HomeRows.Row(CONTINUE, metas, progress, subtitles, thumbs, true);
    }

    private static HomeRows.Row renamedRow(HomeRows.Row r, java.util.Map<String, String> names) {
        String display = RowPrefs.displayName(r.title, names);
        if (display.equals(r.title)) return r;
        return new HomeRows.Row(display, r.items, r.progress, r.subtitles, r.thumbs, r.landscape);
    }

    private void failed() {
        Skeleton.show(skeleton, false);
        errorBox.setVisibility(View.VISIBLE);
        errorIcon.setVisibility(View.VISIBLE);
        message.setText("Couldn't load your Stremio addons.\nCheck the TV's internet connection.");
        retry.setVisibility(View.VISIBLE);
        boolean hasOffline = !Downloads.get().finished().isEmpty() || !LocalFiles.last.isEmpty();
        openDownloads.setVisibility(hasOffline ? View.VISIBLE : View.GONE);
        retry.requestFocus();
    }

    private void show(List<HomeRows.Row> list) {
        Skeleton.show(skeleton, false);
        allRows = list;
        List<String> titles = new ArrayList<>();
        for (HomeRows.Row r : list) titles.add(r.title);
        Store.homeTitles = titles;
        RowPrefs prefs = Features.on("homeRows") ? RowsEditActivity.load() : RowPrefs.parse("{}");
        java.util.Map<String, String> customNames = Features.on("homeRows") ? RowsEditActivity.loadNames() : java.util.Collections.emptyMap();
        shownPrefs = prefs.toJson();
        visibleRows = new ArrayList<>();
        for (int i : prefs.visible(titles)) visibleRows.add(renamedRow(list.get(i), customNames));
        if (visibleRows.isEmpty()) {
            pillsBar.setVisibility(View.GONE);
            hero.setVisibility(View.GONE);
            errorBox.setVisibility(View.VISIBLE);
            errorIcon.setVisibility(View.GONE);
            retry.setVisibility(View.GONE);
            openDownloads.setVisibility(View.GONE);
            message.setText(list.isEmpty() ? "Your addons have no catalogs to show."
                : "All rows are hidden. Show some in Settings › Edit home rows.");
            rows = null;
            rowsList.setAdapter(null);
            return;
        }
        pillsBar.setVisibility(View.VISIBLE);
        List<MetaItem> needInfo = new ArrayList<>();
        String continueName = RowPrefs.displayName(CONTINUE, customNames);
        for (HomeRows.Row r : visibleRows) if (r.title.equals(continueName)) needInfo.addAll(r.items);
        InfoLookup.missing(needInfo, 30, () -> RowsAdapter.refreshBadges(rowsList));
        applyTypeFilter();
        if (spotlightOn && spotlightItem != null) heroPlay.requestFocus();
        else focusRow(0);
    }

    private void applyTypeFilter() {
        List<HomeRows.Row> filtered = HomeRows.filterByType(visibleRows, typeFilter);
        if (filtered.isEmpty()) {
            errorBox.setVisibility(View.VISIBLE);
            errorIcon.setVisibility(View.GONE);
            retry.setVisibility(View.GONE);
            openDownloads.setVisibility(View.GONE);
            message.setText("No titles match this filter.");
            if (rows != null) rows.setRows(filtered);
            return;
        }
        errorBox.setVisibility(View.GONE);
        Set<String> watched = watchedIds();
        if (rows == null) {
            rows = new RowsAdapter(filtered, this);
            rows.setWatchedIds(watched);
            rowsList.setAdapter(rows);
        } else {
            rows.setWatchedIds(watched);
            rows.setRows(filtered);
        }
        currentRow = Math.min(currentRow, Math.max(0, filtered.size() - 1));
        pickSpotlight(filtered);
    }

    private static Set<String> watchedIds() {
        Set<String> s = new HashSet<>();
        for (LibraryItem i : Store.library) if (i.watched) s.add(i.id);
        return s;
    }

    private void settingsChanged() { if (hasWindowFocus()) recreate(); }

    @Override protected void onRestart() {
        super.onRestart();
        if (madeAt != Features.generation) { recreate(); return; }
        if (allRows.isEmpty()) return;
        Sync.pull(false, this::settingsChanged);
        App.io().execute(() -> {
            try {
                List<LibraryItem> library = Store.api().library();
                Store.library = library;
                HomeRows.Row cw = continueRow(library);
                App.main(() -> updateContinueRow(cw));
            } catch (Exception ignored) { }
        });
    }

    private void afterCardAction() {
        RowsAdapter.refreshWatched(rowsList, watchedIds());
        updateContinueRow(continueRow(Store.library));
    }

    private void updateContinueRow(HomeRows.Row cw) {
        boolean had = !allRows.isEmpty() && allRows.get(0).title.equals(CONTINUE);
        List<HomeRows.Row> all = new ArrayList<>(allRows);
        if (had) all.remove(0);
        if (cw != null) all.add(0, cw);
        if (rows == null || had != (cw != null) || !RowsEditActivity.load().toJson().equals(shownPrefs)) { show(all); return; }
        allRows = all;
        RowPrefs prefs = Features.on("homeRows") ? RowsEditActivity.load() : RowPrefs.parse("{}");
        java.util.Map<String, String> customNames = Features.on("homeRows") ? RowsEditActivity.loadNames() : java.util.Collections.emptyMap();
        List<String> titles = new ArrayList<>();
        for (HomeRows.Row r : allRows) titles.add(r.title);
        visibleRows = new ArrayList<>();
        for (int i : prefs.visible(titles)) visibleRows.add(renamedRow(allRows.get(i), customNames));
        List<HomeRows.Row> filtered = HomeRows.filterByType(visibleRows, typeFilter);
        boolean wasInRows = rowsList.hasFocus();
        rows.setWatchedIds(watchedIds());
        rows.setRows(filtered);
        if (wasInRows && !filtered.isEmpty()) {
            currentRow = Math.min(currentRow, filtered.size() - 1);
            focusRow(currentRow);
        }
    }

    // ---- Focus and the remote -------------------------------------------------------------

    @Override public void onFocus(int row, int position, MetaItem item) {
        currentRow = row;
        if (rows != null) {
            rows.setCurrent(rowsList, row);
            rows.remember(row, position);
        }
        LinearLayoutManager lm = (LinearLayoutManager) rowsList.getLayoutManager();
        View rv = lm.findViewByPosition(row);
        if (rv == null || rv.getTop() != 0) lm.scrollToPositionWithOffset(row, 0);
        pendingAmbient = item;
        App.cancel(showAmbient);
        if (!rowsScrolling) App.mainDelayed(showAmbient, AMBIENT_DELAY);
    }

    @Override public void onOpen(int row, int position, MetaItem item) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;
        lastOpen = now;
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background));
    }

    @Override public boolean onLongPress(int row, int position, MetaItem item) {
        Choice.cardActions(this, item, this::afterCardAction);
        return true;
    }

    private void focusRow(int row) {
        if (rows == null || rows.getItemCount() == 0) return;
        int r = Math.max(0, Math.min(row, rows.getItemCount() - 1));
        currentRow = r;
        LinearLayoutManager lm = (LinearLayoutManager) rowsList.getLayoutManager();
        lm.scrollToPositionWithOffset(r, 0);
        rowsList.post(() -> focusPoster(r, 0));
    }

    private void focusPoster(int row, int attempt) {
        if (rows == null || row < 0 || row >= rows.getItemCount()) return;
        RecyclerView.ViewHolder h = rowsList.findViewHolderForAdapterPosition(row);
        if (!(h instanceof RowsAdapter.Holder)) { if (attempt < 5) rowsList.post(() -> focusPoster(row, attempt + 1)); return; }
        RecyclerView list = ((RowsAdapter.Holder) h).list;
        int pos = rows.remembered(row);
        RecyclerView.ViewHolder p = list.findViewHolderForAdapterPosition(pos);
        if (p == null) {
            ((LinearLayoutManager) list.getLayoutManager()).scrollToPositionWithOffset(pos, 0);
            if (attempt < 5) list.post(() -> focusPoster(row, attempt + 1));
            return;
        }
        p.itemView.requestFocus();
    }

    private int focusedRow() {
        View f = getCurrentFocus();
        while (f != null && f.getParent() instanceof View && f.getParent() != rowsList) f = (View) f.getParent();
        return f != null && f.getParent() == rowsList ? rowsList.getChildAdapterPosition(f) : -1;
    }

    private View activePill() {
        return "movie".equals(typeFilter) ? pillMovies : "series".equals(typeFilter) ? pillSeries : pillAll;
    }

    private void leaveRows(View target) {
        if (rows != null) rows.setCurrent(rowsList, -1);
        target.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        if (e.getRepeatCount() > 0) App.cancel(showAmbient);
        View f = getCurrentFocus();
        boolean inBar = bar.contains(f);
        boolean inPills = f != null && f.getParent() == pillsBar;
        boolean inHero = f == heroPlay || f == heroInfo;
        boolean hasRows = rows != null && rows.getItemCount() > 0;
        int row = hasRows && focusedRow() >= 0 ? currentRow : -1;

        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (inBar) {
                    if (spotlightOn && hero.getVisibility() == View.VISIBLE) { heroPlay.requestFocus(); return true; }
                    if (pillsBar.getVisibility() == View.VISIBLE) { activePill().requestFocus(); return true; }
                    if (hasRows) { focusRow(currentRow); return true; }
                    return true;
                }
                if (inPills) {
                    if (spotlightOn && hero.getVisibility() == View.VISIBLE) { heroPlay.requestFocus(); return true; }
                    if (hasRows) { focusRow(0); return true; }
                    return true;
                }
                if (inHero) { if (hasRows) focusRow(0); return true; }
                if (row >= 0) { if (row < rows.getItemCount() - 1) focusRow(row + 1); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (row > 0) { focusRow(row - 1); return true; }
                if (row == 0) {
                    if (spotlightOn && hero.getVisibility() == View.VISIBLE) { leaveRows(heroPlay); return true; }
                    if (pillsBar.getVisibility() == View.VISIBLE) { leaveRows(activePill()); return true; }
                    leaveRows(bar.currentItem());
                    return true;
                }
                if (inHero) {
                    if (pillsBar.getVisibility() == View.VISIBLE) activePill().requestFocus();
                    else bar.currentItem().requestFocus();
                    return true;
                }
                if (inPills) { bar.currentItem().requestFocus(); return true; }
                if (inBar) return true;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (row >= 0) {
                    int pos = rows.remembered(row);
                    int count = rows.row(row).items.size();
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT && pos == 0) return true;
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT && pos >= count - 1) return true;
                    rows.remember(row, pos + (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1));
                    focusPoster(row, 0);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (row >= 0) { leaveRows(bar.currentItem()); return true; }
                if (inHero || inPills) { bar.currentItem().requestFocus(); return true; }
                if (inBar) { askExit(); return true; }
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    private void askExit() {
        Choice.confirm(this, "Exit Stremio Plus Lite?", "You can come back any time.",
            "Cancel", "Exit", R.drawable.ic_log_out, this::finish);
    }

    @Override protected void onDestroy() {
        App.cancel(showAmbient);
        if (loading != null) loading.cancel(true);
        super.onDestroy();
    }
}
