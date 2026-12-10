package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Account;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings, laid out like the mod's Settings page in Stremio: a menu of sections on the left, and on
 * the right each section's card of rows (a label, a line that says what it does, and a switch or a
 * button). The switches are the mod's own (Features), plus the streaming server, theme and account.
 *
 * The remote moves one row per press: Up and Down walk the rows in order, Left and Right move between
 * the controls of one row (theme colours, server buttons) and back to the menu.
 */
public final class SettingsActivity extends Activity {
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
    private TextView thisTv, computer, serverNote;
    private int currentSection = -1;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, TopBar.SETTINGS, () -> focusStop(0, 0));
        root.addView(bar.view);

        LinearLayout body = new LinearLayout(this);
        body.setPadding(Ui.dp(this, Ui.EDGE), Ui.dp(this, 24), Ui.dp(this, Ui.EDGE), 0);
        LinearLayout menuBox = new LinearLayout(this);
        menuBox.setOrientation(LinearLayout.VERTICAL);
        body.addView(menuBox, new LinearLayout.LayoutParams(Ui.dp(this, 250), -2));

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, Ui.dp(this, 60));
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(Ui.dp(this, 32), 0, Ui.dp(this, 60), 0);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView h1 = Ui.text(this, Ui.TITLE, Ui.FOCUS, true, 1);
        h1.setText("Settings");
        content.addView(h1);
        TextView scope = Ui.text(this, Ui.META, Ui.TEXT_DIM, false, 1);
        scope.setText("Saved on this TV");
        content.addView(scope, margins(4, 0));

        buildSections();
        for (TextView item : menu) menuBox.addView(item, margins(0, 4));
        setContentView(root);
        refreshServer(null);
        // After a theme change the page is drawn again: focus goes back to the theme row.
        focusStop(0, 0);
    }

    // ---- Sections ----

    private void buildSections() {
        LinearLayout c = section("Look", R.drawable.ic_settings);
        LinearLayout themes = new LinearLayout(this);
        themes.setGravity(Gravity.CENTER_VERTICAL);
        for (String[] t : Ui.THEMES) {
            View s = new Swatch(this, android.graphics.Color.parseColor(t[3]), android.graphics.Color.parseColor(t[2]), t[0].equals(Ui.themeId()));
            s.setFocusable(true);
            s.setContentDescription(t[1]);
            Ui.onOk(s, () -> pickTheme(t[0]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 32), Ui.dp(this, 32));
            lp.leftMargin = Ui.dp(this, 6);
            themes.addView(s, lp);
            swatches.add(s);
        }
        row(c, "Theme", "Colours for backgrounds, buttons and highlights.", themes, false);
        stop(swatches.toArray(new View[0]));

        c = section("Ratings", R.drawable.ic_star);
        toggle(c, "badges", "IMDb rating on posters", "A ★ rating on posters on Home, Discover, Library and Search, and in More like this.");
        toggle(c, "discoverSort", "Sort by IMDb in Discover", "A button next to Discover's filters that puts the highest rated titles first.");

        c = section("Discover and Library", R.drawable.ic_list_filter);
        toggle(c, "hideWatched", "Hide watched in Discover", "A button in Discover that hides watched titles, or shows only them.");
        toggle(c, "libraryFilters", "Library filters", "Genre, decade and IMDb rating filters in the Library, and Sort by IMDb.");
        toggle(c, "localFiles", "Downloads in the Library", "Videos you downloaded, in a Downloaded row at the top of the Library.");

        c = section("Home and title pages", R.drawable.ic_rows_3);
        toggle(c, "homeRows", "Edit home rows", "Hide and reorder Home's rows. When off, Home shows every row in Stremio's order.");
        TextView edit = Ui.button(this, "Edit", R.drawable.ic_rows_3, false);
        Ui.onOk(edit, () -> startActivity(new Intent(this, RowsEditActivity.class)));
        row(c, "Home rows", "Choose which rows Home shows, and their order.", edit, false);
        stop(edit);
        toggle(c, "similar", "More like this", "A row of similar titles on every movie and series page.");
        toggle(c, "spotlight", "Spotlight", "A large featured title at the top of Home, with Play and More Info buttons.");

        c = section("Sources", R.drawable.ic_arrow_down_wide_narrow);
        toggle(c, "sourceTools", "Sort, filters and search", "Sort, Filters and a search box above the sources list.");
        toggle(c, "sourceDownload", "Download button on each source", "Download a source without playing it first.");

        c = section("Player", R.drawable.ic_play);
        toggle(c, "playerDownload", "Download button in the player", "Downloads the video you're watching.");
        toggle(c, "audio", "Audio delay, night mode and dialogue boost", "In the player's Audio panel.");

        c = section("Speed", R.drawable.ic_tv);
        thisTv = Ui.button(this, "", R.drawable.ic_tv, false);
        computer = Ui.button(this, "", R.drawable.ic_hard_drive, false);
        Ui.onOk(thisTv, () -> { Server.setAddress(null); refreshServer(null); });
        Ui.onOk(computer, this::askComputer);
        LinearLayout pair = new LinearLayout(this);
        pair.addView(thisTv);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.leftMargin = Ui.dp(this, 8);
        pair.addView(computer, cp);
        serverNote = row(c, "Streaming server", " ", pair, false);
        stop(thisTv, computer);
        toggle(c, "speed:backdrops", "Background pictures", "The large picture behind a title's page.");

        c = section("Downloads", R.drawable.ic_download);
        row(c, "Download folder", "The app's own storage on this TV. Downloads are removed with the app.", null, true);
        stop(lastRow);           // a row without a control is still a stop, so Down never skips its section

        c = section("Account", R.drawable.ic_log_out);
        TextView out = Ui.button(this, "Sign out", R.drawable.ic_log_out, false);
        Ui.onOk(out, () -> Choice.confirm(this, "Sign out?", "You'll need a new code to sign in again.", "Cancel", "Sign out",
            R.drawable.ic_log_out, this::signOut));
        row(c, "Stremio account", "Your library, add-ons and progress come from it.", out, false);
        stop(out);

        c = section("About", R.drawable.ic_info);
        String version = "";
        try { version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception ignored) { }
        TextView v = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 1);
        v.setText(version);
        row(c, "Stremio Plus Lite", "Made by IamAliSufyan. Free and open source: github.com/IamAliSufyan/stremio-plus. Not made by or connected with Stremio.", null, true);
        stop(lastRow);
        row(c, "Version", "", v, true);
        stop(lastRow);
    }

    /** A heading, a card under it, and the menu item that jumps to it. Returns the card. */
    private LinearLayout section(String title, int icon) {
        int index = menu.size();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView h2 = Ui.text(this, 18, Ui.FOCUS, true, 1);
        h2.setText(title);
        box.addView(h2, margins(28, 10));
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.SURFACE, Ui.dp(this, Ui.RADIUS + 2), 0, 0));
        int p = Ui.dp(this, 6);
        card.setPadding(p, p, p, p);
        box.addView(card, new LinearLayout.LayoutParams(-1, -2));
        content.addView(box);
        sectionViews.add(box);
        sectionFirstStop.add(stops.size());

        TextView item = Ui.text(this, Ui.BODY, Ui.FOCUS, true, 1);
        item.setText(title);
        item.setFocusable(true);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setMinHeight(Ui.dp(this, 36));
        int ph = Ui.dp(this, 14);
        item.setPadding(ph, 0, ph, 0);
        item.setCompoundDrawablesRelative(Ui.icon(this, icon, 16, Ui.FOCUS), null, null, null);
        item.setCompoundDrawablePadding(Ui.dp(this, 10));
        Ui.setNavCurrent(item, false);
        item.setOnFocusChangeListener((x, has) -> { if (has) showSection(index); });
        Ui.onOk(item, () -> focusStop(sectionFirstStop.get(index), 0));
        menu.add(item);
        return card;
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
            row.setBackground(Ui.fill(this, 0x00000000, Ui.SURFACE_FOCUS, Ui.RADIUS));
        }
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        lastRow = row;
        return d;
    }
    private View lastRow;

    /** A row whose switch turns one of the mod's features on or off; the whole row is one stop. */
    private void toggle(LinearLayout card, String key, String label, String desc) {
        Switch s = new Switch(this, Features.on(key));
        row(card, label, desc, s, true);
        View row = lastRow;
        Ui.onOk(row, () -> { s.setOn(!s.on); Features.set(key, s.on); });
        stop(row);
    }

    private void stop(View... views) { stops.add(new Stop(menu.size() - 1, views)); }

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

    /** Marks the section in the menu; when the menu has focus, scrolls the page to it. */
    private void showSection(int index) {
        if (index != currentSection) {
            if (currentSection >= 0) Ui.setNavCurrent(menu.get(currentSection), false);
            Ui.setNavCurrent(menu.get(index), true);
            currentSection = index;
        }
        if (menu.get(index).hasFocus()) scroll.smoothScrollTo(0, index == 0 ? 0 : sectionViews.get(index).getTop());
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
            if (key == KeyEvent.KEYCODE_DPAD_DOWN) { focusStop(0, 0); return true; }
            if (key == KeyEvent.KEYCODE_DPAD_UP) return true;
            return super.dispatchKeyEvent(e);
        }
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

    // ---- Streaming server ----

    private void refreshServer(String message) {
        boolean local = Server.isLocal();
        thisTv.setText((local ? "✓  " : "") + "This TV");
        computer.setText((local ? "" : "✓  ") + (local ? "A computer…" : "Computer: " + Server.address().replaceFirst("^https?://", "").replaceFirst("/$", "")));
        serverNote.setText(message != null ? message
            : local ? (Server.stremioInstalled() ? "Torrents play through the Stremio app on this TV." : "The Stremio app isn't installed on this TV. Install it from the Play Store, or use a computer.")
            : "Torrents play through Stremio on that computer. Make sure it's open.");
    }

    private void askComputer() {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setHint("Computer address, for example 10.0.0.20");
        if (!Server.isLocal()) input.setText(Server.address().replaceFirst("^https?://", "").replaceFirst(":11470/$", "").replaceFirst("/$", ""));
        FrameLayout padded = new FrameLayout(this);
        int p = Ui.dp(this, 20);
        padded.setPadding(p, 0, p, 0);
        padded.addView(input);
        new AlertDialog.Builder(this)
            .setTitle("Stremio on a computer")
            .setMessage("Open Stremio on the computer, then type its address on your home network.")
            .setView(padded)
            .setPositiveButton("Check and use", (d, w) -> checkComputer(input.getText().toString()))
            .setNegativeButton("Cancel", null)
            .show();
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

    private void signOut() {
        Account.signOut();
        Store.addons = new ArrayList<>();
        Store.library = new ArrayList<>();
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

    /** A theme's two colours in a circle; a white ring when focused and a check mark on the one in use. */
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
