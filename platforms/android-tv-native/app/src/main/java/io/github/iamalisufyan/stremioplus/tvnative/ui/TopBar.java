package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.Window;

import java.lang.reflect.Proxy;
import android.widget.LinearLayout;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.BrowseActivity;
import io.github.iamalisufyan.stremioplus.tvnative.DiscoverActivity;
import io.github.iamalisufyan.stremioplus.tvnative.HomeActivity;
import io.github.iamalisufyan.stremioplus.tvnative.R;
import io.github.iamalisufyan.stremioplus.tvnative.SettingsActivity;

/**
 * Netflix's top bar, the same on Home, Search, Discover and Library: Search, Home, Discover, Library, Settings.
 * Centred; the current page's item sits in a grey pill, the focused one in a white pill.
 */
public final class TopBar {
    public static final int SEARCH = 0, HOME = 1, DISCOVER = 2, LIBRARY = 3, SETTINGS = 4, DOWNLOADS = 5;
    /** How long focus rests on a tab before it opens, so sliding past a tab doesn't open it. */
    private static final long OPEN_DELAY = 350;
    public final LinearLayout view;
    public final TextView[] items = new TextView[6];
    private final int current;
    /** Last key press in any page (any key), and the page a tab move is opening (focus waits on its tab). */
    private static long lastKey;
    private static int lastKeyCode;
    /** Left/Right presses made while the next page was still opening; that page carries them on. */
    private static int queued;
    private static long openedAt;
    private static final int[] ORDER = {0, 1, 2, 3, 5, 4};   // tabs left to right: Search, Home, Discover, Library, Downloads, Settings
    private static int arriving = -1;
    /** This page was opened by moving along the tabs: keep focus on its tab until a key is pressed. */
    private boolean holding;
    private Runnable pendingOpen;
    /** The focused view before the current change (the global listener runs after the tab's own). */
    private android.view.View lastFocus;
    /** Focus is being put back on a tab by this bar (not moved up from the page by the remote). */
    private boolean restoring;

    /** onCurrent runs when OK is pressed on the current page's own item (Home: go to the rows). */
    public TopBar(Activity a, int current, Runnable onCurrent) {
        this.current = current;
        view = new LinearLayout(a);
        view.setOrientation(LinearLayout.HORIZONTAL);
        // Centred, as on Netflix: Search, then the pages, then Settings.
        view.setGravity(android.view.Gravity.CENTER_HORIZONTAL | android.view.Gravity.CENTER_VERTICAL);
        view.setPadding(Ui.dp(a, Ui.EDGE), Ui.dp(a, 21), Ui.dp(a, Ui.EDGE), 0);
        items[SEARCH] = Ui.navItem(a, "", R.drawable.ic_search);
        items[HOME] = Ui.navItem(a, "Home", 0);
        items[DISCOVER] = Ui.navItem(a, "Discover", 0);
        items[LIBRARY] = Ui.navItem(a, "Library", 0);
        items[SETTINGS] = Ui.navItem(a, "Settings", 0);
        items[DOWNLOADS] = Ui.navItem(a, "Downloads", 0);
        items[SEARCH].setContentDescription("Search");
        // The bar ends at Search and Settings: Left/Right past them stays put instead of jumping into the page.
        items[SEARCH].setOnKeyListener((v, code, e) -> code == android.view.KeyEvent.KEYCODE_DPAD_LEFT);
        items[SETTINGS].setOnKeyListener((v, code, e) -> code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
        watchKeys(a);
        for (int i : new int[]{SEARCH, HOME, DISCOVER, LIBRARY, DOWNLOADS, SETTINGS}) {
            final int which = i;
            Ui.setNavCurrent(items[i], i == current);
            Ui.onOk(items[i], () -> open(a, which, onCurrent));
            // As on the TV's home screen, a tab opens when the remote moves onto it (not when focus
            // only comes back to it, e.g. after Back).
            items[i].setOnFocusChangeListener((v, has) -> {
                if (pendingOpen != null) { view.removeCallbacks(pendingOpen); pendingOpen = null; }
                if (!has || which == current || SystemClock.uptimeMillis() - lastKey > 300) return;
                // Coming up from the page lands on this page's own tab, whichever tab is above (see below).
                if (!contains(lastFocus)) return;
                scheduleOpen(a, which, onCurrent);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = lp.rightMargin = Ui.dp(a, 6);
            view.addView(items[i], lp);
        }

        // Opened (or shown again) by moving along the tabs: focus starts on this page's tab, and the
        // page's own first focus (after it loads) waits until the remote is used.
        view.getViewTreeObserver().addOnWindowFocusChangeListener(has -> {
            if (!has) return;
            if (arriving == current) {
                arriving = -1; holding = true;
                int at = 0;
                for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == current) at = i;
                int to = ORDER[Math.max(0, Math.min(ORDER.length - 1, at + queued))];
                queued = 0;
                items[to].requestFocus();
                if (to != current) scheduleOpen(a, to, onCurrent);
            }
            // Back on this page with focus left on another page's tab: it goes to this page's own tab.
            else if (contains(a.getCurrentFocus()) && a.getCurrentFocus() != currentItem()) currentItem().requestFocus();
        });
        view.getViewTreeObserver().addOnGlobalFocusChangeListener((was, now) -> {
            lastFocus = now;
            if (!restoring && contains(now) && was != null && !contains(was) && now != currentItem()) { currentItem().requestFocus(); return; }
            if (!holding || now == null || contains(now)) return;
            // Only the remote takes focus out of the bar (Down, OK...). Left/Right move along the tabs, so focus
            // the page gives itself when it finishes loading meanwhile goes back to the tabs.
            boolean alongTabs = lastKeyCode == KeyEvent.KEYCODE_DPAD_LEFT || lastKeyCode == KeyEvent.KEYCODE_DPAD_RIGHT;
            if (SystemClock.uptimeMillis() - lastKey < 300 && !alongTabs) { holding = false; return; }
            // Back to the tab the remote was on; if that's another page's tab, it still opens.
            android.view.View back = contains(was) ? was : currentItem();
            restoring = true;
            back.requestFocus();
            restoring = false;
            for (int i = 0; i < items.length; i++) if (items[i] == back && i != current) scheduleOpen(a, i, onCurrent);
        });
    }

    /** Notes every key press of the page (before the page's own handling), to tell remote moves from focus set by code. */
    private static void watchKeys(Activity a) {
        Window w = a.getWindow();
        Window.Callback cb = w.getCallback();
        if (Proxy.isProxyClass(cb.getClass())) return;
        w.setCallback((Window.Callback) Proxy.newProxyInstance(Window.Callback.class.getClassLoader(), new Class<?>[]{Window.Callback.class},
            (proxy, m, args) -> {
                if ("dispatchKeyEvent".equals(m.getName()) && ((KeyEvent) args[0]).getAction() == KeyEvent.ACTION_DOWN) {
                    lastKey = SystemClock.uptimeMillis(); lastKeyCode = ((KeyEvent) args[0]).getKeyCode();
                    // A tab is opening: Left/Right go to the page that is coming, not the one leaving.
                    if (arriving >= 0 && lastKey - openedAt < 3000 && (lastKeyCode == KeyEvent.KEYCODE_DPAD_LEFT || lastKeyCode == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                        queued += lastKeyCode == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
                        return true;
                    }
                }
                try { return m.invoke(cb, args); } catch (java.lang.reflect.InvocationTargetException e) { throw e.getCause(); }
            }));
    }

    private void scheduleOpen(Activity a, int which, Runnable onCurrent) {
        if (pendingOpen != null) view.removeCallbacks(pendingOpen);
        pendingOpen = () -> { pendingOpen = null; if (items[which].hasFocus()) open(a, which, onCurrent); };
        view.postDelayed(pendingOpen, OPEN_DELAY);
    }

    public TextView currentItem() { return items[current]; }
    public boolean contains(android.view.View v) { return v != null && v.getParent() == view; }

    private void open(Activity a, int which, Runnable onCurrent) {
        if (which == current) { if (onCurrent != null) onCurrent.run(); return; }
        // The next page starts with focus on its tab, so moving along the tabs carries on there.
        arriving = which;
        queued = 0;
        openedAt = SystemClock.uptimeMillis();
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
