package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.App;
import io.github.iamalisufyan.stremioplus.tvnative.R;

/**
 * The design system. Colours are Stremio's; sizes and shapes are measured from Netflix's 2025 TV app
 * (see docs/superpowers/netflix-tv-design-notes.md; on the TV 1 dp = 2 px): Figtree (licence: FIGTREE-OFL.txt) in place of
 * Netflix Sans, pill buttons that turn white with dark text on focus, a centred top bar of pills,
 * and a thin white outline right on the focused card's picture.
 */
public final class Ui {
    private Ui() {}

    // ---- Colours (Stremio's, unchanged) ----
    /** BG, BG2 and ACCENT follow the theme picked in Settings (see applyTheme). */
    public static int BG = 0xFF0C0B11, BG2 = 0xFF1A173E, ACCENT = 0xFF7B5BF5;
    public static final int SURFACE = 0x14FFFFFF, SURFACE_FOCUS = 0x33FFFFFF,
        TEXT = 0xE6FFFFFF, TEXT_DIM = 0xFFCAC4D0, ACTION = 0xFF22B365, IMDB = 0xFFF5C518, FOCUS = 0xFFFFFFFF;
    /** Text and icons on a focused (white) control: the background colour. */
    public static int ON_FOCUS = BG;

    /** The mod's themes: id, name, accent, background, second background (Settings → Look). */
    public static final String[][] THEMES = {
        {"stremio", "Stremio", "#7b5bf5", "#0c0b11", "#1a173e"},
        {"ocean", "Ocean", "#3b82f6", "#090c14", "#12264a"},
        {"forest", "Forest", "#059669", "#080f0b", "#0f2e1e"},
        {"teal", "Teal", "#0e9aa7", "#070f11", "#0d2c32"},
        {"sunset", "Sunset", "#ea580c", "#110b08", "#38190d"},
        {"rose", "Rose", "#db2777", "#11090f", "#38112d"},
        {"graphite", "Graphite", "#64748b", "#0b0c0e", "#23272e"},
        {"oled", "OLED Black", "#7b5bf5", "#000000", "#000000"}};

    public static String themeId() {
        String id = App.prefs().getString("theme", "stremio");
        for (String[] t : THEMES) if (t[0].equals(id)) return id;
        return "stremio";
    }

    /** Sets the colours of the saved theme; pages made after this use them. */
    public static void applyTheme() {
        String id = themeId();
        for (String[] t : THEMES) if (t[0].equals(id)) {
            ACCENT = android.graphics.Color.parseColor(t[2]);
            BG = ON_FOCUS = android.graphics.Color.parseColor(t[3]);
            BG2 = android.graphics.Color.parseColor(t[4]);
        }
    }
    /** Buttons that aren't the main action; the current page's pill in the top bar. */
    public static final int BUTTON = 0x40FFFFFF, NAV_CURRENT = 0x33FFFFFF;
    /** Dim hints and labels; NAV_IDLE_ALPHA dims a whole item that isn't chosen. */
    public static final int NAV_IDLE = 0x99FFFFFF;
    public static final float NAV_IDLE_ALPHA = 0.6f;
    /** Titles of rows that don't have focus (see-through, so the TV's high-contrast text can't undo it). */
    public static final float ROW_IDLE_ALPHA = 0.5f;

    // ---- Spacing and shape (dp) ----
    /** Left and right edge of every screen. */
    public static final int EDGE = 34;
    /** RADIUS: panels and list rows. PILL: buttons and top-bar items (fully round). */
    public static final int RADIUS = 6, CARD_RADIUS = 6, PILL = 100;
    public static final float FOCUS_STROKE = 1.5f;
    /** Height of a button. */
    public static final int BUTTON_H = 42;

    // ---- Type scale (sp) ----
    public static final float HERO = 34, TITLE = 24, ROW = 16, BODY = 15, META = 14, SMALL = 12, NAV = 16, CHIP = 14;
    /** Heights: top-bar tab, filter chip (smaller: it's secondary to the tabs). */
    public static final int NAV_H = 36, CHIP_H = 34;

    private static Typeface regular, semibold;

    public static Typeface font(boolean strong) {
        if (regular == null) {
            regular = App.get().getResources().getFont(R.font.figtree_regular);
            semibold = App.get().getResources().getFont(R.font.figtree_semibold);
        }
        return strong ? semibold : regular;
    }

    public static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics()));
    }

    public static TextView text(Context c, float sp, int color, boolean strong, int maxLines) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setTypeface(font(strong));
        if (maxLines > 0) { t.setMaxLines(maxLines); t.setEllipsize(TextUtils.TruncateAt.END); }
        return t;
    }

    /** One of the app's Lucide icons, tinted. */
    public static Drawable icon(Context c, int res, float sizeDp, ColorStateList tint) {
        Drawable d = c.getDrawable(res).mutate();
        int s = dp(c, sizeDp);
        d.setBounds(0, 0, s, s);
        d.setTintList(tint);
        return d;
    }

    public static Drawable icon(Context c, int res, float sizeDp, int color) {
        return icon(c, res, sizeDp, ColorStateList.valueOf(color));
    }

    /** A colour that turns dark when the control has focus (the control turns white then). */
    public static ColorStateList onFocus(int normal) {
        return new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{ON_FOCUS, normal});
    }

    public static TextView button(Context c, String label, boolean primary) { return button(c, label, 0, primary); }

    /** A Netflix button: white with dark text and icon when focused; otherwise see-through white (primary too, so only the focused item stands out). */
    public static TextView button(Context c, String label, int iconRes, boolean primary) {
        TextView b = text(c, BODY, FOCUS, true, 1);
        b.setText(label);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinHeight(dp(c, BUTTON_H));
        b.setPadding(dp(c, label.isEmpty() ? 13 : iconRes != 0 ? 20 : 26), 0, dp(c, label.isEmpty() ? 13 : 26), 0);
        b.setBackground(fill(c, BUTTON, FOCUS, PILL));   // grey until focused, as on Netflix
        b.setTextColor(onFocus(FOCUS));
        setIcon(b, iconRes);
        return b;
    }

    /** A filter chip (Discover, Library, sources): smaller and lighter than a button, a size below the tabs. */
    public static TextView filterChip(Context c, int iconRes) {
        TextView b = button(c, "", 0, false);
        b.setTypeface(font(false));
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, CHIP);
        b.setMinHeight(dp(c, CHIP_H));
        b.setPadding(dp(c, iconRes != 0 ? 14 : 16), 0, dp(c, 16), 0);
        if (iconRes != 0) {
            b.setCompoundDrawablesRelative(icon(c, iconRes, 16, onFocus(FOCUS)), null, null, null);
            b.setCompoundDrawablePadding(dp(c, 8));
        }
        return b;
    }

    /** Changes a button's icon (0 removes it). */
    public static void setIcon(TextView b, int iconRes) {
        Context c = b.getContext();
        boolean chip = b.getMinHeight() <= dp(c, CHIP_H);
        Drawable end = b.getCompoundDrawablesRelative()[2];    // a dropdown's arrow stays
        b.setCompoundDrawablesRelative(iconRes == 0 ? null : icon(c, iconRes, chip ? 16 : 20, onFocus(FOCUS)), null, end, null);
        b.setCompoundDrawablePadding(dp(c, chip ? 8 : 10));
    }

    /** Marks a chip that opens a list to pick from: a down arrow after the label. */
    public static TextView dropdown(TextView b) {
        Context c = b.getContext();
        Drawable[] d = b.getCompoundDrawablesRelative();
        b.setCompoundDrawablesRelative(d[0], null, icon(c, R.drawable.ic_chevron_down, 16, onFocus(FOCUS)), null);
        b.setCompoundDrawablePadding(dp(c, 8));
        b.setPaddingRelative(b.getPaddingStart(), 0, dp(c, 12), 0);
        return b;
    }

    /** A top-bar item: white text; the current page sits in a grey pill, the focused item in a white one. */
    public static TextView navItem(Context c, String label, int iconRes) {
        TextView t = text(c, NAV, FOCUS, true, 1);
        t.setText(label);
        t.setFocusable(true);
        t.setClickable(true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(c, NAV_H));
        int ph = dp(c, label.isEmpty() ? 9 : 18);
        t.setPadding(ph, 0, ph, 0);
        if (label.isEmpty()) t.setMinWidth(dp(c, NAV_H));
        if (iconRes != 0) {
            t.setCompoundDrawablesRelative(icon(c, iconRes, 18, FOCUS), null, null, null);
            t.setCompoundDrawablePadding(label.isEmpty() ? 0 : dp(c, 8));
        }
        setNavCurrent(t, false);
        return t;
    }

    public static void setNavCurrent(TextView t, boolean current) {
        ColorStateList cs = onFocus(FOCUS);
        t.setTextColor(cs);
        Drawable d = t.getCompoundDrawablesRelative()[0];
        if (d != null) d.setTintList(cs);
        t.setBackground(fill(t.getContext(), current ? NAV_CURRENT : 0x00000000, FOCUS, PILL));
    }

    /** A small fact with an icon (seeders, size, source), as on the Mac sources list. */
    public static TextView chip(Context c, String label, int iconRes) {
        TextView t = text(c, SMALL + 1, TEXT_DIM, false, 1);
        t.setText(label);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setCompoundDrawablesRelative(icon(c, iconRes, 14, TEXT_DIM), null, null, null);
        t.setCompoundDrawablePadding(dp(c, 5));
        return t;
    }

    /** Background that becomes a solid shape on focus (buttons, top-bar items, tabs). */
    public static StateListDrawable fill(Context c, int normal, int focused, int radiusDp) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(focused, dp(c, radiusDp), 0, 0));
        s.addState(new int[]{}, round(normal, dp(c, radiusDp), 0, 0));
        return s;
    }

    /** Background with a white outline on focus (list rows, the search box). radius is in pixels. */
    public static StateListDrawable states(Context c, int normal, int focused, int radius) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, round(focused, radius, FOCUS, dp(c, FOCUS_STROKE)));
        s.addState(new int[]{}, round(normal, radius, 0, 0));
        return s;
    }

    /** The focused card's white outline, drawn over its picture. */
    public static StateListDrawable focusRing(Context c, int radiusDp) {
        return states(c, 0x00000000, 0x00000000, dp(c, radiusDp));
    }

    public static GradientDrawable round(int color, int radius, int strokeColor, int strokeWidth) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radius);
        if (strokeWidth > 0) g.setStroke(strokeWidth, strokeColor);
        return g;
    }

    /** "1927  ·  148 min  ·  Drama, Sci-Fi  ·  ★ 8.2", the star in IMDb yellow. Null parts are skipped. */
    public static CharSequence metaLine(String... parts) {
        android.text.SpannableStringBuilder s = new android.text.SpannableStringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p == null || p.isEmpty()) continue;
            if (s.length() > 0) s.append("  ·  ");
            if (i == parts.length - 1 && p.startsWith("★")) {          // the rating goes last
                int at = s.length();
                s.append(p);
                s.setSpan(new android.text.style.ForegroundColorSpan(IMDB), at, at + 1, 0);
            } else s.append(p);
        }
        return s;
    }

    public static void onOk(View v, Runnable r) { v.setOnClickListener(x -> r.run()); }
}
