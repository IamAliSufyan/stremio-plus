package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Settings in 6 TV-first categories: Appearance, Playback & Subtitles, Sources & Server,
 * Home & Library, Downloads & Storage, and Account & About (with granular mod switches in Advanced).
 * Sections below the fold fill one per frame so the screen opens immediately; any key fills the rest first.
 */
public final class SettingsActivity extends Activity {
    public static final String EXTRA_SECTION = "section";
    public static final int SECTION_DOWNLOADS = 4;

    private static final String[] QUALITY_IDS = {"auto", "4k", "1080p", "720p"};
    private static final String[] QUALITY_LABELS = {"Auto", "4K", "1080p", "720p"};
    private static final String[] LANG_IDS = {"", "en", "es", "fr", "de", "it", "pt", "ru", "ja", "ko", "hi", "ar", "ur"};
    private static final String[] LANG_LABELS = {
        "As the video says", "English", "Spanish", "French", "German", "Italian",
        "Portuguese", "Russian", "Japanese", "Korean", "Hindi", "Arabic", "Urdu"
    };
    private static final int[] SKIP_VALUES = {10, 15, 30};
    private static final String[] SKIP_LABELS = {"10s", "15s", "30s"};

    /** One stop of the remote: the controls of one row, left to right. */
    private static final class Stop {
        final View[] views;
        final int section;
        Stop(int section, View... views) { this.section = section; this.views = views; }
    }

    private final List<Stop> stops = new ArrayList<>();
    private final List<TextView> menu = new ArrayList<>();
    private final List<View> sectionViews = new ArrayList<>();
    private final List<Integer> sectionFirstStop = new ArrayList<>();
    private final List<View> swatches = new ArrayList<>();
    private LinearLayout content;
    private ScrollView scroll;
    private TopBar bar;
    private TextView themeLabel, thisTv, computer, serverNote;
    private TextView qualityBtn, audioLangBtn, subLangBtn, skipStepBtn;
    private View homeRowsEditRow;
    private TextView homeRowsEditBtn;
    private TextView folderNote, libraryNote, cacheNote, cacheBtn, accountNote;
    private final List<SpeedToggle> speedToggles = new ArrayList<>();
    private int currentSection = -1;

    private static final class SpeedToggle {
        final String key;
        final View row;
        final Switch sw;
        SpeedToggle(String key, View row, Switch sw) { this.key = key; this.row = row; this.sw = sw; }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, TopBar.SETTINGS, this::focusCurrentSection);
        root.addView(bar.view);

        LinearLayout body = new LinearLayout(this);
        body.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 24), Ui.dp(this, Ui.EDGE), 0);
        LinearLayout menuBox = new LinearLayout(this);
        menuBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(menuBox, new LinearLayout.LayoutParams(Ui.dp(this, 250), -2));

        FrameLayout rightWrap = new FrameLayout(this);
        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 60));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 32), 0, 0, 0);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        rightWrap.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        // 16 dp top fade so scrolled cards soften cleanly under the top bar.
        View topFade = new View(this);
        topFade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Ui.BG, Ui.BG & 0x00FFFFFF}));
        rightWrap.addView(topFade, new FrameLayout.LayoutParams(-1, Ui.dp(this, 16), Gravity.TOP));
        body.addView(rightWrap, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView h1 = Ui.text(this, Ui.TITLE, Ui.FOCUS, true, 1);
        h1.setText("Settings");
        content.addView(h1);
        TextView scope = Ui.text(this, Ui.META, Ui.TEXT_DIM, false, 1);
        scope.setText("Synced with your Stremio account, except the choices that are only for this TV.");
        content.addView(scope, margins(4, 0));

        buildSections();
        for (TextView item : menu) {
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
            mp.bottomMargin = Ui.dp(this, 4);
            menuBox.addView(item, mp);
        }
        setContentView(root);

        int initialSection = getIntent().getIntExtra(EXTRA_SECTION, 0);
        if (initialSection > 0 && initialSection < menu.size()) {
            while (!later.isEmpty()) later.remove(0).run();
            int stopIdx = sectionFirstStop.get(initialSection);
            content.post(() -> focusStop(stopIdx, 0));
        } else {
            content.post(this::fillNext);
            // After a theme change the page is drawn again: focus goes back to the theme row.
            focusStop(0, 0);
        }
    }

    // ---- Sections ----

    private void buildSections() {
        section("Appearance", R.drawable.ic_palette, c -> {
            LinearLayout themes = new LinearLayout(this);
            themes.setGravity(Gravity.CENTER_VERTICAL);
            for (String[] t : Ui.THEMES) {
                View s = new Swatch(this, android.graphics.Color.parseColor(t[3]), android.graphics.Color.parseColor(t[2]), t[0].equals(Ui.themeId()));
                s.setFocusable(true);
                s.setContentDescription(t[1]);
                s.setOnFocusChangeListener((v, has) -> {
                    if (has && themeLabel != null) themeLabel.setText("Theme · " + t[1]);
                });
                Ui.onOk(s, () -> pickTheme(t[0]));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 38), Ui.dp(this, 38));
                lp.leftMargin = Ui.dp(this, 6);
                themes.addView(s, lp);
                swatches.add(s);
            }
            row(c, "Theme · " + themeName(Ui.themeId()), "Colours for backgrounds, buttons and highlights.", themes, false);
            themeLabel = lastLabel;
            stop(swatches.toArray(new View[0]));

            localToggle(c, "Ultra-Lite Mode", "Turns off backdrops, animations and high-res pictures together for faster browsing.",
                Store.ultraLite(), on -> {
                    Store.setUltraLite(on);
                    refreshSpeedToggles();
                });
            speedToggle(c, "speed:backdrops", "Background pictures", "The large picture behind Home and title pages.");
            speedToggle(c, "speed:animations", "Animations", "Focus scale and backdrop fade transitions.");
            speedToggle(c, "speed:highRes", "High-res pictures", "Decode posters and backdrops at full display resolution.");
            refreshSpeedToggles();
        });

        section("Playback & Subtitles", R.drawable.ic_play, c -> {
            qualityBtn = Ui.dropdown(Ui.button(this, qualityLabel(Store.preferredQuality()), false));
            Ui.onOk(qualityBtn, this::pickQuality);
            row(c, "Preferred quality", "Used by Instant Play when choosing a source.", qualityBtn, false);
            stop(qualityBtn);

            localToggle(c, "Instant Play", "Pressing Play starts the best matching source right away instead of opening Sources.",
                Store.instantPlay(), Store::setInstantPlay);

            audioLangBtn = Ui.dropdown(Ui.button(this, langLabel(Store.audioLang()), false));
            Ui.onOk(audioLangBtn, () -> pickLanguage("Default audio language", Store.audioLang(), v -> {
                Store.setAudioLang(v);
                audioLangBtn.setText(langLabel(v));
            }));
            row(c, "Default audio language", "Preferred spoken track when a video has more than one.", audioLangBtn, false);
            stop(audioLangBtn);

            subLangBtn = Ui.dropdown(Ui.button(this, langLabel(Store.subLang()), false));
            Ui.onOk(subLangBtn, () -> pickLanguage("Default subtitle language", Store.subLang(), v -> {
                Store.setSubLang(v);
                subLangBtn.setText(langLabel(v));
            }));
            row(c, "Default subtitle language", "Preferred subtitle track when available.", subLangBtn, false);
            stop(subLangBtn);

            localToggle(c, "Auto-play next episode", "Show the next-episode countdown near the end of an episode.",
                Store.autoNext(), Store::setAutoNext);

            skipStepBtn = Ui.dropdown(Ui.button(this, Store.skipStep() + "s", false));
            Ui.onOk(skipStepBtn, this::pickSkipStep);
            row(c, "Skip step", "How far Left and Right jump when seeking in the player.", skipStepBtn, false);
            stop(skipStepBtn);
        });

        section("Sources & Server", R.drawable.ic_server, c -> {
            LinearLayout serverRow = new LinearLayout(this);
            serverRow.setOrientation(LinearLayout.VERTICAL);
            int ph = Ui.dp(this, 16), pv = Ui.dp(this, 12);
            serverRow.setPadding(ph, pv, ph, pv);
            TextView lbl = Ui.text(this, Ui.BODY + 1, Ui.TEXT, true, 1);
            lbl.setText("Streaming server");
            serverRow.addView(lbl);
            serverNote = Ui.text(this, Ui.META - 1, Ui.TEXT_DIM, false, 4);
            serverNote.setLineSpacing(Ui.dp(this, 2), 1f);
            serverRow.addView(serverNote, margins(4, 12));

            thisTv = Ui.button(this, "This TV", R.drawable.ic_tv, false);
            computer = Ui.button(this, "A computer…", R.drawable.ic_hard_drive, false);
            Ui.onOk(thisTv, () -> { Server.setAddress(null); refreshServer(null); });
            Ui.onOk(computer, this::askComputer);
            LinearLayout pair = new LinearLayout(this);
            pair.addView(thisTv);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
            cp.leftMargin = Ui.dp(this, 10);
            pair.addView(computer, cp);
            serverRow.addView(pair);
            c.addView(serverRow, new LinearLayout.LayoutParams(-1, -2));
            refreshServer(null);
            stop(thisTv, computer);
        });

        section("Home & Library", R.drawable.ic_house, c -> {
            toggle(c, "spotlight", "Spotlight", "A large featured title at the top of Home, with Play and More Info buttons.");
            Switch hrSwitch = new Switch(this, Features.on("homeRows"));
            row(c, "Edit home rows", "Hide, rename and reorder Home's rows. When off, Home shows every row in Stremio's order.", hrSwitch, true);
            View hrRow = lastRow;
            Ui.onOk(hrRow, () -> {
                hrSwitch.setOn(!hrSwitch.on);
                Features.set("homeRows", hrSwitch.on);
                refreshHomeRowsDim();
            });
            stop(hrRow);

            homeRowsEditBtn = Ui.button(this, "Edit", R.drawable.ic_rows_3, false);
            Ui.onOk(homeRowsEditBtn, () -> startActivity(new Intent(this, RowsEditActivity.class)));
            row(c, "Home rows", "Choose which rows Home shows, rename them, and set their order.", homeRowsEditBtn, false);
            homeRowsEditRow = lastRow;
            stop(homeRowsEditBtn);
            refreshHomeRowsDim();

            toggle(c, "localFiles", "Local files in the Library", "Videos you downloaded and folders you add, in the Library.");
            TextView folders = Ui.button(this, "Edit", R.drawable.ic_library, false);
            Ui.onOk(folders, this::editLibraryFolders);
            libraryNote = row(c, "Library folders", " ", folders, false);
            stop(folders);
            refreshLibraryNote();
        });

        section("Downloads & Storage", R.drawable.ic_download, c -> {
            TextView change = Ui.button(this, "Change", R.drawable.ic_hard_drive, false);
            Ui.onOk(change, this::changeFolder);
            folderNote = row(c, "Download folder", " ", change, false);
            stop(change);
            refreshFolderNote();

            localToggle(c, "Remove download after watching", "Deletes a finished download once you finish watching it in the player.",
                Store.removeWatched(), Store::setRemoveWatched);

            cacheBtn = Ui.button(this, "Clear", R.drawable.ic_trash, false);
            Ui.onOk(cacheBtn, this::clearCache);
            cacheNote = row(c, "Clear cache", "Pictures and title details cache. Sign-in, settings and downloads are kept.", cacheBtn, false);
            stop(cacheBtn);
            loadCacheSize();
        });

        section("Account & About", R.drawable.ic_user, c -> {
            boolean signedIn = Account.authKey() != null;
            if (signedIn) {
                TextView out = Ui.button(this, "Sign out", R.drawable.ic_log_out, false);
                Ui.onOk(out, () -> Choice.confirm(this, "Sign out?", "You'll need a new code to sign in again.", "Cancel", "Sign out",
                    R.drawable.ic_log_out, this::signOut));
                String email = Account.cachedEmail();
                accountNote = row(c, "Stremio account",
                    email != null && !email.isEmpty() ? email : "Your library, add-ons and progress come from it.", out, false);
                stop(out);
                if (email == null) loadAccountEmail();
            } else {
                TextView in = Ui.button(this, "Sign in", R.drawable.ic_user, true);
                Ui.onOk(in, () -> startActivity(new Intent(this, SignInActivity.class)));
                accountNote = row(c, "Stremio account", "Not signed in. Sign in to use your library, add-ons and progress.", in, false);
                stop(in);
            }

            // Granular mod feature switches live in Advanced so main categories stay clean.
            subHeading(c, "Advanced");
            toggle(c, "badges", "IMDb rating on posters", "A ★ rating on posters on Home, Discover, Library and Search, and in More like this.");
            toggle(c, "discoverSort", "Sort by IMDb in Discover", "A button next to Discover's filters that puts the highest rated titles first.");
            toggle(c, "hideWatched", "Hide watched in Discover", "A button in Discover that hides watched titles, or shows only them.");
            toggle(c, "libraryFilters", "Library filters", "Genre, decade and IMDb rating filters in the Library, and Sort by IMDb.");
            toggle(c, "similar", "More like this", "A row of similar titles on every movie and series page.");
            toggle(c, "sourceTools", "Sort, filters and search", "Sort, Filters and search above the sources list.");
            toggle(c, "sourceDownload", "Download button on each source", "Download a source without playing it first.");
            toggle(c, "seasonDownload", "Download a whole season", "A button above a series' episodes that downloads every episode, one at a time.");
            toggle(c, "playerDownload", "Download button in the player", "Downloads the video you're watching.");
            toggle(c, "audio", "Audio delay, night mode and dialogue boost", "In the player's Audio panel.");

            subHeading(c, "About");
            String version = "";
            try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
            TextView v = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 1);
            v.setText(version);
            row(c, "Stremio Plus Lite", "Made by IamAliSufyan. Free and open source: github.com/IamAliSufyan/stremio-plus. Not made by or connected with Stremio.", null, true);
            stop(lastRow);
            row(c, "Version", "", v, true);
            stop(lastRow);
        });
    }

    private void subHeading(LinearLayout card, String text) {
        TextView h = Ui.text(this, Ui.META, Ui.TEXT_DIM, true, 1);
        h.setText(text);
        h.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 4));
        card.addView(h, new LinearLayout.LayoutParams(-1, -2));
    }

    /** Sections below the screen's edge are filled one per frame after the first one, so the page opens at once. */
    private static final int FIRST_SECTIONS = 2;
    private final List<Runnable> later = new ArrayList<>();
    private int filling;

    private void fillNext() {
        if (later.isEmpty() || isDestroyed()) return;
        later.remove(0).run();
        content.postOnAnimation(this::fillNext);
    }

    /** A heading, a card under it that fill puts rows in, and the menu item that jumps to it. */
    private void section(String title, int icon, java.util.function.Consumer<LinearLayout> fill) {
        int index = menu.size();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView h2 = Ui.text(this, 18, Ui.FOCUS, true, 1);
        h2.setText(title);
        box.addView(h2, margins(28, 10));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.panel(this, Ui.SURFACE, Ui.RADIUS + 2));
        int p = Ui.dp(this, 6);
        card.setPadding(p, p, p, p);
        box.addView(card, new LinearLayout.LayoutParams(-1, -2));
        content.addView(box);
        sectionViews.add(box);
        sectionFirstStop.add(Integer.MAX_VALUE);          // no row yet

        TextView item = Ui.text(this, Ui.BODY, Ui.FOCUS, true, 1);
        item.setText(title);
        item.setFocusable(true);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinHeight(Ui.dp(this, 38));
        int ph = Ui.dp(this, 14);
        item.setPadding(ph, 0, ph, 0);
        item.setCompoundDrawablesRelative(Ui.icon(this, icon, 16, Ui.FOCUS), null, null, null);
        item.setCompoundDrawablePadding(Ui.dp(this, 10));
        Ui.setNavCurrent(item, false);
        item.setAlpha(0.7f);
        item.setOnFocusChangeListener((x, has) -> {
            if (has) showSection(index);
            updateMenuAlphas();
        });
        Ui.onOk(item, () -> {
            while (!later.isEmpty()) later.remove(0).run();
            focusStop(sectionFirstStop.get(index), 0);
        });
        menu.add(item);
        Runnable rows = () -> { filling = index; sectionFirstStop.set(index, stops.size()); fill.accept(card); };
        if (index < FIRST_SECTIONS) rows.run(); else later.add(rows);
    }

    /** A row of a card: the label and its line on the left, the control (or nothing) on the right. Returns the line. */
    private TextView row(LinearLayout card, String label, String desc, View control, boolean focusable) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int ph = Ui.dp(this, 16), pv = Ui.dp(this, 12);
        row.setPadding(ph, pv, ph, pv);
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView l = Ui.text(this, Ui.BODY + 1, Ui.TEXT, true, 2);
        l.setText(label);
        text.addView(l);
        TextView d = Ui.text(this, Ui.META - 1, Ui.TEXT_DIM, false, 3);
        d.setText(desc);
        d.setLineSpacing(Ui.dp(this, 2), 1f);
        d.setVisibility(desc.isEmpty() ? View.GONE : View.VISIBLE);
        text.addView(d, margins(4, 0));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        if (control != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = Ui.dp(this, 24);
            row.addView(control, lp);
        }
        if (focusable) {
            row.setFocusable(true);
            row.setBackground(Ui.states(this, 0x00000000, Ui.SURFACE_FOCUS, Ui.dp(this, Ui.RADIUS)));
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        lastRow = row;
        lastLabel = l;
        return d;
    }
    private View lastRow;
    private TextView lastLabel;

    /** A row whose switch turns one of the mod's features on or off; the whole row is one stop. */
    private void toggle(LinearLayout card, String key, String label, String desc) {
        Switch s = new Switch(this, Features.on(key));
        row(card, label, desc, s, true);
        View row = lastRow;
        Ui.onOk(row, () -> { s.setOn(!s.on); Features.set(key, s.on); });
        stop(row);
    }

    /** Local boolean setting (not synced to the account). */
    private void localToggle(LinearLayout card, String label, String desc, boolean initial, java.util.function.Consumer<Boolean> onSet) {
        Switch s = new Switch(this, initial);
        row(card, label, desc, s, true);
        View row = lastRow;
        Ui.onOk(row, () -> { s.setOn(!s.on); onSet.accept(s.on); });
        stop(row);
    }

    /** Speed switch: shows off and dimmed while Ultra-Lite Mode is on; restores its own value when Ultra-Lite is off. */
    private void speedToggle(LinearLayout card, String key, String label, String desc) {
        Switch s = new Switch(this, !Store.ultraLite() && Features.on(key));
        row(card, label, desc, s, true);
        View row = lastRow;
        SpeedToggle st = new SpeedToggle(key, row, s);
        speedToggles.add(st);
        Ui.onOk(row, () -> {
            if (Store.ultraLite()) return;
            boolean next = !Features.on(key);
            Features.set(key, next);
            s.setOn(next);
        });
        stop(row);
    }

    private void refreshSpeedToggles() {
        boolean ultra = Store.ultraLite();
        for (SpeedToggle st : speedToggles) {
            st.sw.setOn(!ultra && Features.on(st.key));
            st.row.setAlpha(ultra ? 0.45f : 1f);
        }
    }

    private void refreshHomeRowsDim() {
        if (homeRowsEditRow == null) return;
        boolean on = Features.on("homeRows");
        homeRowsEditRow.setAlpha(on ? 1f : 0.45f);
    }

    private void stop(View... views) { stops.add(new Stop(filling, views)); }

    // ---- Focus ----

    private void focusStop(int index, int column) {
        if (index < 0 || index >= stops.size()) return;
        Stop s = stops.get(index);
        View v = s.views[Math.max(0, Math.min(column, s.views.length - 1))];
        if (swatches.contains(v)) v = swatches.get(themeIndex());
        v.requestFocus();
        showSection(s.section);
        reveal(v);
    }

    private void focusCurrentSection() {
        while (!later.isEmpty()) later.remove(0).run();
        int section = Math.max(0, currentSection);
        focusStop(sectionFirstStop.get(section), 0);
    }

    /** Scrolls so the focused row is fully on screen, with room around it (the ScrollView alone stops at the edge). */
    private void reveal(View v) {
        // content > section > card > row: walk up to the row.
        View row = v;
        while (row.getParent() instanceof View && ((View) row.getParent()).getParent() instanceof View
            && ((View) row.getParent()).getParent().getParent() != content) row = (View) row.getParent();
        int top = 0;
        for (View x = row; x != content && x != null; x = (View) x.getParent()) top += x.getTop();
        int bottom = top + row.getHeight(), room = Ui.dp(this, 48), y = scroll.getScrollY(), h = scroll.getHeight();
        if (top - room < y) scroll.smoothScrollTo(0, Math.max(0, top - room));
        else if (bottom + room > y + h) scroll.smoothScrollTo(0, bottom + room - h);
    }

    private int themeIndex() {
        String id = Ui.themeId();
        for (int i = 0; i < Ui.THEMES.length; i++) if (Ui.THEMES[i][0].equals(id)) return i;
        return 0;
    }

    private static String themeName(String id) {
        for (String[] t : Ui.THEMES) if (t[0].equals(id)) return t[1];
        return "Stremio";
    }

    /** Marks the section in the menu; when the menu has focus, scrolls the page to it. */
    private void showSection(int index) {
        if (index != currentSection) {
            if (currentSection >= 0) Ui.setNavCurrent(menu.get(currentSection), false);
            Ui.setNavCurrent(menu.get(index), true);
            currentSection = index;
        }
        updateMenuAlphas();
        if (menu.get(index).hasFocus()) scroll.smoothScrollTo(0, index == 0 ? 0 : sectionViews.get(index).getTop());
    }

    private void updateMenuAlphas() {
        for (int i = 0; i < menu.size(); i++) {
            TextView item = menu.get(i);
            item.setAlpha(i == currentSection || item.hasFocus() ? 1f : 0.7f);
        }
    }

    /** Where focus is: {stop, column}, or null when it's not on a row. */
    private int[] at(View f) {
        for (int i = 0; i < stops.size(); i++) {
            View[] vs = stops.get(i).views;
            for (int j = 0; j < vs.length; j++) if (vs[j] == f) return new int[]{i, j};
        }
        return null;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        View f = getCurrentFocus();
        int key = e.getKeyCode();
        if (bar.contains(f)) {
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) { focusCurrentSection(); return true; }
            if (key == KeyEvent.KEYCODE_DPAD_UP) return true;
            return super.dispatchKeyEvent(e);
        }
        while (!later.isEmpty()) later.remove(0).run();        // a key this early may go to a section that isn't filled yet
        int m = menu.indexOf(f);
        if (m >= 0) {
            switch (key) {
                case KeyEvent.KEYCODE_DPAD_UP: if (m == 0) bar.currentItem().requestFocus(); else menu.get(m - 1).requestFocus(); return true;
                case KeyEvent.KEYCODE_DPAD_DOWN: if (m < menu.size() - 1) menu.get(m + 1).requestFocus(); return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT: focusStop(sectionFirstStop.get(m), 0); return true;
                case KeyEvent.KEYCODE_DPAD_LEFT: return true;
                case KeyEvent.KEYCODE_BACK: bar.currentItem().requestFocus(); return true;
            }
            return super.dispatchKeyEvent(e);
        }
        int[] p = at(f);
        if (p == null) return super.dispatchKeyEvent(e);
        Stop s = stops.get(p[0]);
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (p[0] == 0) bar.currentItem().requestFocus(); else focusStop(p[0] - 1, 0);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (p[0] < stops.size() - 1) focusStop(p[0] + 1, 0);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (p[1] > 0) s.views[p[1] - 1].requestFocus(); else menu.get(s.section).requestFocus();
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (p[1] < s.views.length - 1) s.views[p[1] + 1].requestFocus();
                return true;
            case KeyEvent.KEYCODE_BACK:
                menu.get(s.section).requestFocus();
                return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private LinearLayout.LayoutParams margins(int topDp, int bottomDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = Ui.dp(this, topDp);
        p.bottomMargin = Ui.dp(this, bottomDp);
        return p;
    }

    // ---- Theme ----

    private void pickTheme(String id) {
        if (id.equals(Ui.themeId())) return;
        App.prefs().edit().putString("theme", id).apply();
        Ui.applyTheme();
        Features.generation++;
        recreate();        // this page in the new colours; Home redraws when it's shown again
    }

    // ---- Playback defaults ----

    private static String qualityLabel(String id) {
        for (int i = 0; i < QUALITY_IDS.length; i++) if (QUALITY_IDS[i].equals(id)) return QUALITY_LABELS[i];
        return QUALITY_LABELS[0];
    }

    private void pickQuality() {
        String cur = Store.preferredQuality();
        int sel = 0;
        for (int i = 0; i < QUALITY_IDS.length; i++) if (QUALITY_IDS[i].equals(cur)) { sel = i; break; }
        Choice.show(this, "Preferred quality", Arrays.asList(QUALITY_LABELS), sel, i -> {
            Store.setPreferredQuality(QUALITY_IDS[i]);
            qualityBtn.setText(QUALITY_LABELS[i]);
        });
    }

    private static String langLabel(String id) {
        for (int i = 0; i < LANG_IDS.length; i++) if (LANG_IDS[i].equals(id)) return LANG_LABELS[i];
        return LANG_LABELS[0];
    }

    private void pickLanguage(String title, String current, java.util.function.Consumer<String> onPick) {
        int sel = 0;
        for (int i = 0; i < LANG_IDS.length; i++) if (LANG_IDS[i].equals(current)) { sel = i; break; }
        Choice.show(this, title, Arrays.asList(LANG_LABELS), sel, i -> onPick.accept(LANG_IDS[i]));
    }

    private void pickSkipStep() {
        int cur = Store.skipStep();
        int sel = 0;
        for (int i = 0; i < SKIP_VALUES.length; i++) if (SKIP_VALUES[i] == cur) { sel = i; break; }
        Choice.show(this, "Skip step", Arrays.asList(SKIP_LABELS), sel, i -> {
            Store.setSkipStep(SKIP_VALUES[i]);
            skipStepBtn.setText(SKIP_LABELS[i]);
        });
    }

    // ---- Streaming server ----

    private void refreshServer(String message) {
        boolean local = Server.isLocal();
        Ui.setIcon(thisTv, local ? R.drawable.ic_check : R.drawable.ic_tv);
        Ui.setIcon(computer, local ? R.drawable.ic_hard_drive : R.drawable.ic_check);
        computer.setText(local ? "A computer…" : "Computer: " + Server.address().replaceFirst("^https?://", "").replaceFirst("/$", ""));
        serverNote.setText(message != null ? message
            : local ? (Server.stremioInstalled() ? "Torrents play through the Stremio app on this TV." : "The Stremio app isn't installed on this TV. Install it from the Play Store, or use a computer.")
            : "Torrents play through Stremio on that computer. Make sure it's open.");
    }

    private void askComputer() {
        String current = Server.isLocal() ? "" : Server.address().replaceFirst("^https?://", "").replaceFirst(":11470/$", "").replaceFirst("/$", "");
        Choice.text(this, "Stremio on a computer",
            "Open Stremio on the computer, then type its address on your home network.",
            current, "Computer address on your home network", "Check and use", null, this::checkComputer);
    }

    private void checkComputer(String typed) {
        if (typed.trim().isEmpty()) return;
        String address = Server.normalise(typed);
        refreshServer("Checking " + address + "…");
        App.io().execute(() -> {
            boolean ok = Server.check(address, 4000);
            App.main(() -> {
                if (isFinishing()) return;
                if (ok) { Server.setAddress(address); refreshServer("Connected to the streaming server at " + address); }
                else refreshServer("Can't reach the server at " + address + ". Is Stremio open on that computer?");
            });
        });
    }

    // ---- Folders & Cache ----

    private void refreshFolderNote() {
        if (folderNote == null) return;
        String f = Folders.download();
        folderNote.setText(f == null ? "The app's own storage on this TV. Downloads are removed with the app."
            : Downloads.get().folder().getPath().equals(f) ? Folders.label(f)
            : "The chosen folder isn't available now (" + new java.io.File(f).getName() + "). Downloads go to the app's own storage until it is.");
    }

    private void refreshLibraryNote() {
        if (libraryNote == null) return;
        List<String> names = new ArrayList<>();
        for (String x : Folders.library()) names.add(Folders.label(x));
        libraryNote.setText(names.isEmpty() ? "Videos in folders you add here show in the Library." : String.join("\n", names));
    }

    private void changeFolder() {
        List<String> names = Arrays.asList("The app's own storage", "Another folder…");
        Choice.show(this, "Download folder", names, Folders.download() == null ? 0 : 1, i -> {
            if (i == 0) { Folders.setDownload(null); refreshFolderNote(); return; }
            Folders.pick(this, "Save downloads here", path -> {
                if (!Folders.canSave(path)) { Choice.notice(this, "Download folder", "The app can't save in this folder. Choose another one."); return; }
                Folders.setDownload(path);
                refreshFolderNote();
            });
        });
    }

    private void editLibraryFolders() {
        List<String> have = Folders.library();
        if (have.isEmpty()) { addLibraryFolder(); return; }
        List<String> names = new ArrayList<>();
        names.add("Add a folder…");
        for (String f : have) names.add("Remove " + Folders.label(f));
        Choice.show(this, "Library folders", names, -1, i -> {
            if (i == 0) { addLibraryFolder(); return; }
            have.remove(i - 1);
            Folders.setLibrary(have);
            refreshLibraryNote();
        });
    }

    private void addLibraryFolder() {
        Folders.pick(this, "Add this folder", path -> {
            List<String> have = Folders.library();
            if (!have.contains(path)) have.add(path);
            Folders.setLibrary(have);
            refreshLibraryNote();
        });
    }

    private void loadCacheSize() {
        App.io().execute(() -> {
            long bytes = Images.cacheSizeBytes();
            App.main(() -> {
                if (isFinishing() || cacheNote == null) return;
                cacheNote.setText("Pictures and title details cache (" + Download.bytes(bytes) + "). Sign-in, settings and downloads are kept.");
            });
        });
    }

    private void clearCache() {
        App.io().execute(() -> {
            Images.clearCache();
            MetaCache.clear();
            App.main(() -> {
                if (isFinishing() || cacheNote == null) return;
                cacheNote.setText("Cleared");
            });
        });
    }

    // ---- Account ----

    private void loadAccountEmail() {
        App.io().execute(() -> {
            try {
                String email = Store.api().userEmail();
                if (email != null && !email.isEmpty()) {
                    Account.setCachedEmail(email);
                    App.main(() -> {
                        if (!isFinishing() && accountNote != null) accountNote.setText(email);
                    });
                }
            } catch (Exception ignored) { }
        });
    }

    private void signOut() {
        Store.signOut();
        startActivity(new Intent(this, SignInActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        finish();
    }

    // ---- Controls ----

    /** Stremio's switch: a pill track (the accent colour when on) with a white knob. */
    private static final class Switch extends View {
        boolean on;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Switch(Context c, boolean on) {
            super(c);
            this.on = on;
            setMinimumWidth(Ui.dp(c, 44));
            setMinimumHeight(Ui.dp(c, 24));
        }

        void setOn(boolean v) { on = v; invalidate(); }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(getSuggestedMinimumWidth(), getSuggestedMinimumHeight()); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), k = h / 2f - Ui.dp(getContext(), 3);
            r.set(0, 0, w, h);
            paint.setColor(on ? Ui.ACCENT : 0x40FFFFFF);
            c.drawRoundRect(r, h / 2f, h / 2f, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(on ? w - h / 2f : h / 2f, h / 2f, k, paint);
        }
    }

    /** A theme's two colours in a circle; a white ring when focused, crisp inner border for dark themes, and a check mark on the active one. */
    private static final class Swatch extends View {
        private final int bg, accent;
        private final boolean chosen;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF o = new RectF();
        private final android.graphics.Path check = new android.graphics.Path();

        Swatch(Context c, int bg, int accent, boolean chosen) {
            super(c);
            this.bg = bg;
            this.accent = accent;
            this.chosen = chosen;
        }

        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), rad = Math.min(w, h) / 2f;
            float inner = rad - Ui.dp(getContext(), 4);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(isFocused() ? 0xFFFFFFFF : 0x40FFFFFF);
            c.drawCircle(w / 2, h / 2, isFocused() ? rad : inner + Ui.dp(getContext(), 1), paint);
            o.set(w / 2 - inner, h / 2 - inner, w / 2 + inner, h / 2 + inner);
            paint.setColor(accent);
            c.drawArc(o, 135, 180, true, paint);
            paint.setColor(bg);
            c.drawArc(o, -45, 180, true, paint);
            // Subtle inner ring so pure-black OLED and dark halves stand out crisply.
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Ui.dp(getContext(), 1));
            paint.setColor(0x4DFFFFFF);
            c.drawCircle(w / 2, h / 2, inner - Ui.dp(getContext(), 0.5f), paint);
            if (chosen) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(Ui.dp(getContext(), 2));
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(0xFFFFFFFF);
                float s = inner * 0.45f;
                check.reset();
                check.moveTo(w / 2 - s, h / 2);
                check.lineTo(w / 2 - s / 3, h / 2 + s * 0.65f);
                check.lineTo(w / 2 + s, h / 2 - s * 0.6f);
                c.drawPath(check, paint);
            }
        }
    }
}
