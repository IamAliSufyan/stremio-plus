package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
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
import io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.data.RowPrefs;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.ui.RowsAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Future;

/**
 * Home, laid out like Netflix's 2025 TV app: the top bar, a hero card (a featured title, inset with
 * rounded corners, the page tinted from its picture), and rows of cards. Going down from the hero, it
 * slides away and the focused row sits just under the top bar, with the focused title's details under it.
 * The remote moves are handled here so they're predictable: Up/Down change rows and land on the
 * card that row had last, Left/Right stay inside a row, Back goes to the hero, then the top bar, then exits.
 */
public final class HomeActivity extends Activity implements PosterAdapter.Listener {
    private static final int BILLBOARD_DELAY = 300;
    private long lastOpen;
    private FrameLayout root;
    private TopBar bar;
    private final int madeAt = Features.generation;
    private TextView message, retry;
    // The hero card.
    private FrameLayout hero;
    private ImageView heroImage, heroLogo;
    private TextView heroTitle, heroMeta, heroText, heroPlay, heroInfo;
    private MetaItem heroItem;
    private boolean heroMode = true;
    private int rowsShift;
    private RecyclerView rowsList;
    private RowsAdapter rows;
    private int currentRow, rowTop;
    private MetaItem pendingBillboard;
    private final Runnable showBillboard = this::showBillboard;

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
        int w = getResources().getDisplayMetrics().widthPixels, h = getResources().getDisplayMetrics().heightPixels;
        root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        buildHero(w, h);

        // Netflix's top bar.
        bar = new TopBar(this, TopBar.HOME, this::focusContent);
        root.addView(bar.view, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        // Rows: everything under the top bar; the row with focus sits at the top.
        rowsList = new RecyclerView(this);
        // Home moves rows itself (focused row at the top); RecyclerView's own scroll-to-focus would fight it.
        rowsList.setLayoutManager(new LinearLayoutManager(this) {
            @Override public boolean requestChildRectangleOnScreen(RecyclerView parent, View child, android.graphics.Rect rect,
                                                                   boolean immediate, boolean focusedChildVisible) { return false; }
        });
        rowsList.setItemAnimator(null);
        rowsList.setClipChildren(false);
        rowsList.setClipToPadding(false);
        rowsList.setPadding(0, 0, 0, h / 2);
        rowTop = 0;                    // the row above must not peek in under the top bar
        rowsList.setItemViewCacheSize(4);
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(-1, -1);
        rp.topMargin = Ui.dp(this, 66);
        root.addView(rowsList, rp);
        // While the hero shows, the rows start under it (the first row's title and card tops peek in).
        rowsShift = Ui.dp(this, 70 + HERO_H + 26) - rp.topMargin;
        rowsList.setTranslationY(rowsShift);
        bar.view.bringToFront();

        skeleton = Skeleton.rows(this, 3);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -2);
        sp.topMargin = rp.topMargin;
        root.addView(skeleton, sp);
        Skeleton.show(skeleton, false);
        message = Ui.text(this, 18, Ui.TEXT_DIM, false, 3);
        message.setGravity(Gravity.CENTER);
        root.addView(message, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        retry = Ui.button(this, "Try again", true);
        retry.setVisibility(View.GONE);
        Ui.onOk(retry, this::load);
        FrameLayout.LayoutParams rtp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        rtp.topMargin = Ui.dp(this, 90);
        root.addView(retry, rtp);
        setContentView(root);
    }

    // ---- The hero card -------------------------------------------------------------------

    /** Hero card height in dp (Netflix: 770 px, inset 68 px from the sides and 141 px from the top). */
    private static final int HERO_H = 385;

    private void buildHero(int w, int h) {
        hero = new FrameLayout(this);
        int r = Ui.dp(this, 12);
        hero.setBackground(Ui.round(Ui.BG2, r, 0, 0));
        hero.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
        });
        hero.setClipToOutline(true);
        heroImage = new ImageView(this);
        heroImage.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(heroImage, new FrameLayout.LayoutParams(-1, -1));
        View fadeLeft = new View(this);
        fadeLeft.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xE60C0B11, 0x800C0B11, 0x000C0B11}));
        hero.addView(fadeLeft, new FrameLayout.LayoutParams(w * 6 / 10, -1, Gravity.START));
        View fadeBottom = new View(this);
        fadeBottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xB30C0B11, 0x000C0B11}));
        hero.addView(fadeBottom, new FrameLayout.LayoutParams(-1, Ui.dp(this, HERO_H) / 2, Gravity.BOTTOM));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, 24);
        info.setPadding(pad, 0, pad, pad);
        FrameLayout heading = new FrameLayout(this);
        heroTitle = Ui.text(this, Ui.HERO, Ui.FOCUS, true, 2);
        heading.addView(heroTitle, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        heroLogo = new ImageView(this);
        heroLogo.setAdjustViewBounds(true);
        heroLogo.setMaxWidth(Ui.dp(this, 300));
        heroLogo.setMaxHeight(Ui.dp(this, 90));
        heroLogo.setScaleType(ImageView.ScaleType.FIT_START);
        heading.addView(heroLogo, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
        info.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, 90)));
        heroMeta = Ui.text(this, Ui.META, Ui.FOCUS, true, 1);
        heroMeta.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 10));
        heroText = Ui.text(this, Ui.BODY, Ui.TEXT, false, 3);
        heroText.setLineSpacing(Ui.dp(this, 4), 1f);
        info.addView(heroMeta);
        info.addView(heroText, new LinearLayout.LayoutParams(w * 42 / 100, -2));
        LinearLayout buttons = new LinearLayout(this);
        buttons.setPadding(0, Ui.dp(this, 24), 0, 0);
        heroPlay = Ui.button(this, "Play", R.drawable.ic_play, true);
        heroInfo = Ui.button(this, "More Info", R.drawable.ic_info, false);
        buttons.addView(heroPlay);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.leftMargin = Ui.dp(this, 8);
        buttons.addView(heroInfo, bp);
        info.addView(buttons);
        Ui.onOk(heroPlay, () -> openHero(true));
        Ui.onOk(heroInfo, () -> openHero(false));
        hero.addView(info, new FrameLayout.LayoutParams(w * 62 / 100, -2, Gravity.BOTTOM | Gravity.START));
        hero.setVisibility(View.INVISIBLE);

        FrameLayout.LayoutParams hp = new FrameLayout.LayoutParams(-1, Ui.dp(this, HERO_H));
        hp.leftMargin = hp.rightMargin = Ui.dp(this, Ui.EDGE);
        hp.topMargin = Ui.dp(this, 70);
        root.addView(hero, hp);
    }

    /** The featured title: the first title of the first catalog row (Continue watching isn't featured). */
    private void fillHero(List<HomeRows.Row> visible) {
        heroItem = null;
        for (HomeRows.Row r : visible) if (!r.title.equals(CONTINUE) && !r.items.isEmpty()) { heroItem = r.items.get(0); break; }
        if (heroItem == null && !visible.isEmpty() && !visible.get(0).items.isEmpty()) heroItem = visible.get(0).items.get(0);
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("spotlight")) heroItem = null;
        if (heroItem == null) { hero.setVisibility(View.GONE); return; }
        MetaItem m = heroItem;
        hero.setVisibility(View.VISIBLE);
        heroTitle.setText(m.name);
        heroTitle.setVisibility(View.VISIBLE);
        Images.load(heroLogo, m.logoImage(), Ui.dp(this, 300), ok -> heroTitle.setVisibility(ok ? View.INVISIBLE : View.VISIBLE), true);
        CharSequence line = Ui.metaLine(m.releaseInfo, m.runtime, m.genreLine(), Ratings.of(m));
        heroMeta.setText(line);
        heroMeta.setVisibility(line.length() > 0 ? View.VISIBLE : View.GONE);
        heroText.setText(m.description == null ? "" : m.description);
        Images.load(heroImage, m.wideImage(), getResources().getDisplayMetrics().widthPixels * 3 / 4, ok -> { if (ok) tintPage(); }, true);
    }

    /** As on Netflix, the page behind the hero takes a dark shade of its picture's colour. */
    private void tintPage() {
        android.graphics.drawable.Drawable d = heroImage.getDrawable();
        if (!(d instanceof android.graphics.drawable.BitmapDrawable)) return;
        android.graphics.Bitmap b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
        if (b == null || b.isRecycled()) return;
        int c = android.graphics.Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
        int top = mix(c, Ui.BG, 0.35f);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, Ui.BG, Ui.BG}));
    }

    private static int mix(int c, int base, float amount) {
        int r = Math.round(android.graphics.Color.red(c) * amount + android.graphics.Color.red(base) * (1 - amount));
        int g = Math.round(android.graphics.Color.green(c) * amount + android.graphics.Color.green(base) * (1 - amount));
        int b = Math.round(android.graphics.Color.blue(c) * amount + android.graphics.Color.blue(base) * (1 - amount));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private void openHero(boolean play) {
        if (heroItem == null) return;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;
        lastOpen = now;
        MetaItem m = heroItem;
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", m.type).putExtra("id", m.id).putExtra("name", m.name)
            .putExtra("poster", m.poster).putExtra("background", m.background).putExtra("play", play));
    }

    /** Hero on screen (rows pushed down under it) or rows at the top (hero slid away). */
    private void setHeroMode(boolean on) {
        if (heroMode == on) return;
        heroMode = on;
        // Once slid away, the hero is hidden so the TV doesn't keep drawing it.
        if (on && heroItem != null) hero.setVisibility(View.VISIBLE);
        if (rows != null) rows.setCurrent(rowsList, on ? -1 : currentRow);
        if (on) ((LinearLayoutManager) rowsList.getLayoutManager()).scrollToPositionWithOffset(0, rowTop);
        // The row changes above cost the TV a slow frame or two. The slide starts after them, two frames
        // later, so it doesn't begin with a jump.
        rowsList.postOnAnimation(() -> rowsList.postOnAnimation(this::slideHero));
    }

    private void slideHero() {
        boolean on = heroMode;
        hero.animate().translationY(on ? 0 : -Ui.dp(this, 70 + HERO_H)).alpha(on ? 1f : 0f).setDuration(220)
            .withEndAction(() -> { if (!heroMode) hero.setVisibility(View.INVISIBLE); }).start();
        rowsList.animate().translationY(on ? rowsShift : 0).setDuration(220).start();
    }

    private void focusHero() {
        if (heroItem == null) { focusRow(currentRow); return; }      // no featured title (the hero is GONE)
        setHeroMode(true);
        heroPlay.requestFocus();
    }

    /** Down from the top bar (or OK on Home): back to where the user was. */
    private void focusContent() {
        if (heroMode) focusHero(); else focusRow(currentRow);
    }

    // ---- Loading ------------------------------------------------------------------------

    private Future<?> loading;
    private View skeleton;

    private void load() {
        retry.setVisibility(View.GONE);
        message.setVisibility(View.GONE);
        Skeleton.show(skeleton, true);
        if (loading != null) loading.cancel(true);
        loading = App.io().submit(() -> {
            Api api = Store.api();
            try {
                Future<List<LibraryItem>> lib = App.io().submit(api::library);
                List<Addon> addons = api.addons();
                Store.addons = addons;
                List<HomeRows.Row> list = new ArrayList<>();
                List<HomeRows.Row> catalogs = HomeRows.load(api, addons);
                List<LibraryItem> library;
                try { library = lib.get(); } catch (Exception e) { library = new ArrayList<>(); }
                Store.library = library;
                HomeRows.Row cw = continueRow(library);
                if (cw != null) list.add(cw);
                list.addAll(catalogs);
                App.main(() -> show(list));
            } catch (Exception e) {
                App.main(() -> failed());
            }
        });
    }

    private static final String CONTINUE = "Continue watching";

    private static HomeRows.Row continueRow(List<LibraryItem> library) {
        List<LibraryItem> items = ContinueWatching.from(library, 20);
        if (items.isEmpty()) return null;
        List<MetaItem> metas = new ArrayList<>();
        List<Float> progress = new ArrayList<>();
        for (LibraryItem i : items) {
            metas.add(ContinueWatching.asMeta(i));
            progress.add(i.duration > 0 ? (float) (i.timeOffset / i.duration) : 0f);
        }
        return new HomeRows.Row(CONTINUE, metas, progress);
    }

    private void failed() {
        Skeleton.show(skeleton, false);
        message.setVisibility(View.VISIBLE);
        message.setText("Couldn't load your Stremio addons.\nCheck the TV's internet connection.");
        retry.setVisibility(View.VISIBLE);
        retry.requestFocus();
    }

    /** Every row, hidden ones included; what's shown follows Edit home rows. */
    private List<HomeRows.Row> allRows = new ArrayList<>();
    private String shownPrefs = "";

    private void show(List<HomeRows.Row> list) {
        Skeleton.show(skeleton, false);
        allRows = list;
        List<String> titles = new ArrayList<>();
        for (HomeRows.Row r : list) titles.add(r.title);
        Store.homeTitles = titles;
        RowPrefs prefs = io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("homeRows") ? RowsEditActivity.load() : RowPrefs.parse("{}");
        shownPrefs = prefs.toJson();
        List<HomeRows.Row> visible = new ArrayList<>();
        for (int i : prefs.visible(titles)) visible.add(list.get(i));
        if (visible.isEmpty()) {
            message.setText(list.isEmpty() ? "Your addons have no catalogs to show." : "All rows are hidden. Show some in Settings › Edit home rows.");
            message.setVisibility(View.VISIBLE);
            rows = null;
            rowsList.setAdapter(null);
            return;
        }
        list = visible;
        List<MetaItem> needInfo = new ArrayList<>();
        for (HomeRows.Row r : visible) if (r.title.equals(CONTINUE)) needInfo.addAll(r.items);
        InfoLookup.missing(needInfo, 30, () -> RowsAdapter.refreshBadges(rowsList));
        message.setVisibility(View.GONE);
        rows = new RowsAdapter(list, this);
        rowsList.setAdapter(rows);
        currentRow = 0;
        fillHero(visible);
        heroMode = heroItem == null;    // the opposite, so setHeroMode applies (no hero: rows move up to the top)
        setHeroMode(heroItem != null);
        if (heroItem == null) rowsList.setTranslationY(0);
        if (heroItem != null) heroPlay.requestFocus(); else focusRow(0);
    }

    /** Back from a title or the player: Continue watching may have changed. */
    @Override protected void onRestart() {
        super.onRestart();
        // A Settings switch or the theme changed while away: draw Home again with it.
        if (madeAt != Features.generation) { recreate(); return; }
        if (allRows.isEmpty()) return;
        App.io().execute(() -> {
            try {
                List<LibraryItem> library = Store.api().library();
                Store.library = library;
                HomeRows.Row cw = continueRow(library);
                App.main(() -> updateContinueRow(cw));
            } catch (Exception ignored) { }
        });
    }

    private void updateContinueRow(HomeRows.Row cw) {
        boolean had = !allRows.isEmpty() && allRows.get(0).title.equals(CONTINUE);
        List<HomeRows.Row> all = new ArrayList<>(allRows);
        if (had) all.remove(0);
        if (cw != null) all.add(0, cw);
        // The row appeared or went away, or the rows were edited in Settings: rebuild Home's rows.
        if (rows == null || had != (cw != null) || !RowsEditActivity.load().toJson().equals(shownPrefs)) { show(all); return; }
        allRows = all;
        int k = -1;
        for (int i = 0; i < rows.getItemCount(); i++) if (rows.row(i).title.equals(CONTINUE)) k = i;
        if (k < 0 || cw == null) return;                          // Continue watching is hidden
        final int r = k;
        boolean focused = currentRow == r && rowsList.hasFocus();
        int was = rows.remembered[r];
        String focusedId = was < rows.row(r).items.size() ? rows.row(r).items.get(was).id : null;
        int now = focusedId == null ? -1 : cw.indexOf(focusedId);
        rows.remembered[r] = Math.max(0, focused ? now : 0);
        rows.setRow(r, cw);
        RecyclerView.ViewHolder h = rowsList.findViewHolderForAdapterPosition(r);
        if (!(h instanceof RowsAdapter.Holder)) return;
        RecyclerView list = ((RowsAdapter.Holder) h).list;
        if (list.getAdapter() instanceof PosterAdapter) ((PosterAdapter) list.getAdapter()).setData(cw);
        if (!focused) return;
        int target = rows.remembered[r];
        list.scrollToPosition(target);
        list.post(() -> {
            RecyclerView.ViewHolder p = list.findViewHolderForAdapterPosition(target);
            if (p != null) p.itemView.requestFocus();
        });
    }


    // ---- Focus and the remote -------------------------------------------------------------

    @Override public void onFocus(int row, int position, MetaItem item) {
        currentRow = row;
        setHeroMode(false);
        if (rows != null) rows.setCurrent(rowsList, row);
        if (rows != null) rows.remembered[row] = position;
        LinearLayoutManager lm = (LinearLayoutManager) rowsList.getLayoutManager();
        View rv = lm.findViewByPosition(row);
        if (rv == null || rv.getTop() != rowTop) lm.scrollToPositionWithOffset(row, rowTop);
        pendingBillboard = item;
        App.cancel(showBillboard);
        App.mainDelayed(showBillboard, BILLBOARD_DELAY);
    }

    private void showBillboard() {
        final MetaItem m = pendingBillboard;
        if (m == null) return;
        // Library titles (Continue watching) carry only a name and poster: fetch the rest once.
        MetaItem show = m;
        if (m.description == null) {
            MetaItem full = MetaCache.cached(m.type, m.id);
            if (full != null) show = full;
            else App.io().execute(() -> {
                MetaItem got = MetaCache.get(m.type, m.id);
                if (got != null) App.main(() -> { if (pendingBillboard == m) { pendingBillboard = got; showBillboard(); } });
            });
        }
        fillBillboard(show);
    }

    /** The focused title's details, under its row. */
    private void fillBillboard(MetaItem m) {
        if (rows == null) return;
        rows.setDetails(rowsList, Ui.metaLine(m.releaseInfo, m.runtime, m.genreLine(), Ratings.of(m)), m.description);
    }

    @Override public void onOpen(int row, int position, MetaItem item) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastOpen < 1000) return;            // a double OK must not open the page twice
        lastOpen = now;
        startActivity(new Intent(this, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background));
    }

    private void focusRow(int row) {
        if (rows == null || rows.getItemCount() == 0) return;
        int r = Math.max(0, Math.min(row, rows.getItemCount() - 1));
        currentRow = r;
        LinearLayoutManager lm = (LinearLayoutManager) rowsList.getLayoutManager();
        lm.scrollToPositionWithOffset(r, rowTop);
        rowsList.post(() -> focusPoster(r, 0));
    }

    private void focusPoster(int row, int attempt) {
        RecyclerView.ViewHolder h = rowsList.findViewHolderForAdapterPosition(row);
        if (!(h instanceof RowsAdapter.Holder)) { if (attempt < 5) rowsList.post(() -> focusPoster(row, attempt + 1)); return; }
        RecyclerView list = ((RowsAdapter.Holder) h).list;
        int pos = rows.remembered[row];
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

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || rows == null) return super.dispatchKeyEvent(e);
        int row = focusedRow() >= 0 ? currentRow : -1;
        View f = getCurrentFocus();
        boolean inBar = bar.contains(f);
        boolean inHero = f == heroPlay || f == heroInfo;
        switch (e.getKeyCode()) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (inBar) { focusContent(); return true; }
                if (inHero) { focusRow(0); return true; }
                if (row >= 0) { if (row < rows.getItemCount() - 1) focusRow(row + 1); return true; }
                break;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (row > 0) { focusRow(row - 1); return true; }
                if (row == 0) { if (heroItem != null) focusHero(); else bar.currentItem().requestFocus(); return true; }
                if (inHero) { bar.currentItem().requestFocus(); return true; }
                if (inBar) return true;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (row >= 0) {
                    int pos = rows.remembered[row];
                    int count = rows.row(row).items.size();
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_LEFT && pos == 0) return true;
                    if (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT && pos >= count - 1) return true;
                    // Straight to the neighbour card: Android's own focus search walks every card on the page.
                    rows.remembered[row] = pos + (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1);
                    focusPoster(row, 0);
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (row >= 0) { if (heroItem != null) focusHero(); else bar.currentItem().requestFocus(); return true; }
                if (inHero) { bar.currentItem().requestFocus(); return true; }
                if (inBar) { askExit(); return true; }
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    private void askExit() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setMessage("Exit Stremio Plus Lite?")
            .setPositiveButton("Exit", (d, w) -> finish())
            .setNegativeButton("Cancel", null)
            .show();
    }
}
