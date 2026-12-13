package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.BrowseActivity;
import io.github.iamalisufyan.stremioplus.tvnative.DiscoverActivity;
import io.github.iamalisufyan.stremioplus.tvnative.Downloads;
import io.github.iamalisufyan.stremioplus.tvnative.HomeActivity;
import io.github.iamalisufyan.stremioplus.tvnative.R;
import io.github.iamalisufyan.stremioplus.tvnative.SettingsActivity;

/**
 * Top navigation bar shared by Home, Search, Discover, Library, Downloads and Settings.
 * Crossing tabs with Left/Right only moves focus; OK opens the focused tab immediately.
 */
public final class TopBar {
    public static final int SEARCH = 0, HOME = 1, DISCOVER = 2, LIBRARY = 3, SETTINGS = 4, DOWNLOADS = 5;
    private static final int[] ORDER = {SEARCH, HOME, DISCOVER, LIBRARY, DOWNLOADS, SETTINGS};
    public final LinearLayout view;
    public final TextView[] items = new TextView[6];
    private final int current;
    private long lastOpen;

    /** onCurrent runs when OK is pressed on the current page's own item (Home: go to the rows). */
    public TopBar(Activity a, int current, Runnable onCurrent) {
        this.current = current;
        view = new LinearLayout(a);
        view.setOrientation(LinearLayout.HORIZONTAL);
        view.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        // 27 dp top padding keeps the bar inside Google TV's vertical overscan safe zone.
        view.setPadding(Ui.dp(a, Ui.EDGE), Ui.dp(a, 27), Ui.dp(a, Ui.EDGE), 0);

        items[SEARCH] = Ui.navItem(a, "", R.drawable.ic_search);
        items[HOME] = Ui.navItem(a, "Home", R.drawable.ic_house);
        items[DISCOVER] = Ui.navItem(a, "Discover", R.drawable.ic_compass);
        items[LIBRARY] = Ui.navItem(a, "Library", R.drawable.ic_library);
        items[SETTINGS] = Ui.navItem(a, "Settings", R.drawable.ic_settings);
        items[DOWNLOADS] = Ui.navItem(a, "Downloads", R.drawable.ic_download);
        items[SEARCH].setContentDescription("Search");

        // Measure Search expanded once so it grows into reserved space on its left without shifting other tabs.
        items[SEARCH].setLayoutParams(new FrameLayout.LayoutParams(-2, -2));   // a TextView can't change its text unmeasured without them
        setSearchExpanded(items[SEARCH], true);
        items[SEARCH].measure(0, 0);
        int searchFullW = items[SEARCH].getMeasuredWidth();
        setSearchExpanded(items[SEARCH], false);
        items[SEARCH].measure(0, 0);
        int searchPad = Math.max(0, searchFullW - items[SEARCH].getMeasuredWidth());

        // The bar ends at Search and Settings: Left/Right past them stays put instead of jumping into the page.
        items[SEARCH].setOnKeyListener((v, code, e) -> code == KeyEvent.KEYCODE_DPAD_LEFT);
        items[SETTINGS].setOnKeyListener((v, code, e) -> code == KeyEvent.KEYCODE_DPAD_RIGHT);

        for (int i : ORDER) {
            final int which = i;
            styleTab(which, false);
            Ui.onOk(items[which], () -> open(a, which, onCurrent));
            items[which].setOnFocusChangeListener((v, has) -> {
                if (which == SEARCH) setSearchExpanded(items[SEARCH], has);
                updateAlpha(which, has);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = lp.rightMargin = Ui.dp(a, 6);
            if (which == SEARCH) {
                FrameLayout slot = new FrameLayout(a);
                slot.addView(items[SEARCH], new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
                lp.width = searchFullW;
                view.addView(slot, lp);
            } else {
                view.addView(items[which], lp);
            }
        }
        // Balance the room reserved on Search's left so the collapsed bar sits dead centre.
        if (searchPad > 0) view.addView(new View(a), new LinearLayout.LayoutParams(searchPad, 1));

        // The Downloads tab shows a moving arrow while something is downloading.
        Runnable showBusy = this::showBusy;
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { Downloads.get().listen(showBusy); showBusy(); }
            @Override public void onViewDetachedFromWindow(View v) { Downloads.get().unlisten(showBusy); if (arrow != null) arrow.stop(); }
        });

        // Back on this page with focus left on another page's tab: move focus back to this page's own tab.
        view.getViewTreeObserver().addOnWindowFocusChangeListener(has -> {
            if (!has) return;
            showBusy();
            if (contains(a.getCurrentFocus()) && a.getCurrentFocus() != currentItem()) currentItem().requestFocus();
        });
        // Coming up from the page into the bar always lands on the current page's tab.
        view.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            if (contains(now) && was != null && !contains(was) && now != currentItem()) currentItem().requestFocus();
        });
    }

    private void setSearchExpanded(TextView t, boolean expanded) {
        Context c = t.getContext();
        t.setText(expanded ? "Search" : "");
        int ph = Ui.dp(c, expanded ? 18 : 9);
        t.setPadding(ph, 0, ph, 0);
        t.setCompoundDrawablePadding(expanded ? Ui.dp(c, 8) : 0);
    }

    private void styleTab(int which, boolean focused) {
        TextView t = items[which];
        ColorStateList cs = Ui.onFocus(Ui.FOCUS);
        t.setTextColor(cs);
        Drawable d = t.getCompoundDrawablesRelative()[0];
        if (d != null) d.setTintList(cs);
        t.setBackground(tabBackground(t.getContext(), which == current));
        updateAlpha(which, focused);
    }

    private void updateAlpha(int which, boolean focused) {
        items[which].setAlpha(focused || which == current ? 1f : Ui.NAV_IDLE_ALPHA);
    }

    private static StateListDrawable tabBackground(Context c, boolean current) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, Ui.round(Ui.FOCUS, Ui.dp(c, Ui.PILL), 0, 0));
        if (current) {
            int insetH = Ui.dp(c, 10), barH = Ui.dp(c, 2), bottom = Ui.dp(c, 2);
            LayerDrawable pill = new LayerDrawable(new Drawable[]{
                Ui.round(Ui.NAV_CURRENT, Ui.dp(c, Ui.PILL), 0, 0),
                Ui.round(Ui.ACCENT, Ui.dp(c, 1), 0, 0)});
            pill.setLayerGravity(1, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            pill.setLayerHeight(1, barH);
            pill.setLayerInset(1, insetH, 0, insetH, bottom);
            s.addState(new int[]{}, pill);
        } else {
            s.addState(new int[]{}, Ui.round(0x00000000, Ui.dp(c, Ui.PILL), 0, 0));
        }
        return s;
    }

    private DownloadArrow arrow;

    private void showBusy() {
        if (view.getWindowVisibility() != View.VISIBLE) return;       // under the player or another page: checked again on return
        TextView tab = items[DOWNLOADS];
        boolean busy = Downloads.get().busy();
        if (busy == (arrow != null)) { if (busy) tab.invalidate(); return; }
        if (busy) {
            arrow = new DownloadArrow(tab.getContext(), tab, Ui.NAV_ICON);
            tab.setCompoundDrawablesRelativeWithIntrinsicBounds(arrow, null, null, null);
        } else {
            arrow.stop();
            arrow = null;
            tab.setCompoundDrawablesRelative(Ui.icon(tab.getContext(), R.drawable.ic_download, Ui.NAV_ICON, Ui.FOCUS), null, null, null);
        }
        tab.setContentDescription(busy ? "Downloads, in progress" : null);
        styleTab(DOWNLOADS, tab.hasFocus());                          // gives the arrow the tab's colours
    }

    public TextView currentItem() { return items[current]; }

    public boolean contains(View v) {
        if (v == null) return false;
        for (TextView t : items) if (t == v) return true;
        return false;
    }

    private void open(Activity a, int which, Runnable onCurrent) {
        if (which == current) { if (onCurrent != null) onCurrent.run(); return; }
        long now = SystemClock.uptimeMillis();
        if (now - lastOpen < 500) return;                             // a fast double OK must not start the page twice
        lastOpen = now;
        switch (which) {
            case HOME:
                a.startActivity(new Intent(a, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                break;
            case SEARCH:
            case LIBRARY:
                a.startActivity(new Intent(a, BrowseActivity.class)
                    .putExtra(BrowseActivity.MODE, which == SEARCH ? BrowseActivity.SEARCH : BrowseActivity.LIBRARY));
                break;
            case DISCOVER:
                a.startActivity(new Intent(a, DiscoverActivity.class));
                break;
            case DOWNLOADS:
                a.startActivity(new Intent(a, io.github.iamalisufyan.stremioplus.tvnative.DownloadsActivity.class));
                break;
            case SETTINGS:
                a.startActivity(new Intent(a, SettingsActivity.class));
                break;
        }
        // The pages other than Home replace each other rather than piling up, so Back from any of them returns Home
        // and no page is left underneath with focus on another page's item.
        a.overridePendingTransition(0, 0);
        if (current != HOME) { a.finish(); a.overridePendingTransition(0, 0); }
    }
}
