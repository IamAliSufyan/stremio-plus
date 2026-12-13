package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.RowPrefs;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Edit Home rows: OK hides or shows a row, Right grabs it to move live with Up/Down (OK or Back drops),
 * and long-press OK renames it locally.
 */
public final class RowsEditActivity extends Activity {
    private static final String KEY = "homeRows", NAMES_KEY = "homeRows.names";
    private static final String CONTINUE = "Continue watching";

    private RowPrefs prefs;
    private Map<String, String> customNames;
    private List<String> titles;
    private LinearLayout list, buttonsBar;
    private ScrollView scroll;
    private TextView doneBtn, minimalBtn, resetBtn, summaryCount, legendMove, grabBanner;
    private final List<View> rowViews = new ArrayList<>();
    private int grabbed = -1;

    public static RowPrefs load() { return RowPrefs.parse(App.prefs().getString(KEY, "{}")); }

    public static Map<String, String> loadNames() {
        return RowPrefs.parseNames(App.prefs().getString(NAMES_KEY, "{}"));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = load();
        customNames = loadNames();
        titles = new ArrayList<>(Store.homeTitles);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, Ui.EDGE);
        root.setPadding(pad, Ui.dp(this, 32), pad, 0);

        TextView title = Ui.text(this, Ui.TITLE + 4, Ui.FOCUS, true, 1);
        title.setText("Home rows");
        root.addView(title);

        TextView explain = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 2);
        explain.setText(titles.isEmpty()
            ? "Open Home first, then come back here."
            : "Hide, rename, or reorder rows on your Home screen.");
        explain.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 16));
        root.addView(explain);

        buttonsBar = new LinearLayout(this);
        doneBtn = Ui.button(this, "Done", R.drawable.ic_check, true);
        minimalBtn = Ui.button(this, "Minimal Home", R.drawable.ic_zap, false);
        resetBtn = Ui.button(this, "Reset", R.drawable.ic_rotate_ccw, false);
        Ui.onOk(doneBtn, this::finish);
        Ui.onOk(minimalBtn, this::confirmMinimal);
        Ui.onOk(resetBtn, this::confirmReset);
        buttonsBar.addView(doneBtn);
        addActionGap(minimalBtn);
        addActionGap(resetBtn);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.bottomMargin = Ui.dp(this, 18);
        root.addView(buttonsBar, bp);

        // Two-column widescreen body: Settings-style card on left, summary + remote legend on right.
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        scroll = new ScrollView(this);
        scroll.setClipToPadding(false);
        scroll.setScrollbarFadingEnabled(false);
        scroll.setPadding(0, Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 28));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setBackground(Ui.panel(this, Ui.SURFACE, Ui.RADIUS + 2));
        int cp = Ui.dp(this, 6);
        list.setPadding(cp, cp, cp, cp);
        scroll.addView(list, new LinearLayout.LayoutParams(-1, -2));
        body.addView(scroll, new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout side = new LinearLayout(this);
        side.setOrientation(LinearLayout.VERTICAL);
        side.setBackground(Ui.panel(this, Ui.SURFACE, Ui.RADIUS + 2));
        int sp = Ui.dp(this, 20);
        side.setPadding(sp, sp, sp, sp);

        TextView sideTitle = Ui.text(this, Ui.BODY + 2, Ui.FOCUS, true, 1);
        sideTitle.setText("Summary");
        side.addView(sideTitle);

        summaryCount = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 1);
        summaryCount.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 18));
        side.addView(summaryCount);

        TextView controlsHeading = Ui.text(this, Ui.META, Ui.FOCUS, true, 1);
        controlsHeading.setText("Remote controls");
        controlsHeading.setPadding(0, 0, 0, Ui.dp(this, 10));
        side.addView(controlsHeading);

        side.addView(legendLine("OK", "Hide or show row"));
        legendMove = legendLine("Right", "Grab to reorder");
        side.addView(legendMove);
        side.addView(legendLine("Hold OK", "Rename row"));

        grabBanner = Ui.text(this, Ui.META, Ui.FOCUS, true, 3);
        grabBanner.setText("Moving row · Press Up or Down, then OK or Back to drop.");
        grabBanner.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));
        grabBanner.setBackground(Ui.round((Ui.ACCENT & 0x00FFFFFF) | 0x40000000, Ui.dp(this, Ui.RADIUS), Ui.ACCENT, Ui.dp(this, 1)));
        grabBanner.setVisibility(View.GONE);
        LinearLayout.LayoutParams gbp = new LinearLayout.LayoutParams(-1, -2);
        gbp.topMargin = Ui.dp(this, 16);
        side.addView(grabBanner, gbp);

        LinearLayout.LayoutParams sideLp = new LinearLayout.LayoutParams(Ui.dp(this, 270), -2);
        sideLp.leftMargin = Ui.dp(this, 24);
        body.addView(side, sideLp);

        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        render(-1);
        if (!rowViews.isEmpty()) rowViews.get(0).requestFocus(); else doneBtn.requestFocus();
    }

    private void addActionGap(View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 12);
        buttonsBar.addView(v, lp);
    }

    private TextView legendLine(String key, String action) {
        TextView t = Ui.text(this, Ui.META, Ui.TEXT_DIM, false, 2);
        t.setText(key + "  ·  " + action);
        t.setPadding(0, 0, 0, Ui.dp(this, 8));
        return t;
    }

    private void confirmMinimal() {
        Choice.confirm(this, "Minimal Home?",
            "Keeps Continue watching and the first two rows, and hides the rest.",
            "Cancel", "Apply", R.drawable.ic_zap, () -> {
                grabbed = -1;
                prefs.minimal(titles, CONTINUE);
                save();
                render(0);
            });
    }

    private void confirmReset() {
        Choice.confirm(this, "Reset Home rows?",
            "Restores every row to its original name, visibility and order.",
            "Cancel", "Reset", R.drawable.ic_rotate_ccw, () -> {
                grabbed = -1;
                prefs.reset();
                customNames.clear();
                save();
                saveNames();
                render(0);
            });
    }

    private void renameRow(String original, int at) {
        String current = RowPrefs.displayName(original, customNames);
        Choice.text(this, "Rename row",
            "Leave empty to restore the original name (" + original + ").",
            current, original, "Save", true,
            InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, null, typed -> {
                if (typed.isEmpty() || typed.equals(original)) customNames.remove(original);
                else customNames.put(original, typed);
                saveNames();
                render(at);
            });
    }

    private void render(int focusRow) {
        list.removeAllViews();
        rowViews.clear();
        List<String> all = prefs.all(titles);
        int visibleCount = 0;
        for (String t : all) if (!prefs.hidden.contains(t)) visibleCount++;
        summaryCount.setText("Visible: " + visibleCount + " of " + all.size());
        grabBanner.setVisibility(grabbed >= 0 ? View.VISIBLE : View.GONE);
        list.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);

        for (int i = 0; i < all.size(); i++) {
            final int at = i;
            final String original = all.get(i);
            final boolean shown = !prefs.hidden.contains(original);
            final boolean isGrabbed = at == grabbed;
            final String shownName = RowPrefs.displayName(original, customNames);
            final boolean renamed = !shownName.equals(original);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setClickable(true);
            row.setLongClickable(true);
            int ph = Ui.dp(this, 14), pv = Ui.dp(this, 12);
            row.setPadding(ph, pv, ph, pv);
            if (isGrabbed) {
                row.setBackground(Ui.round((Ui.ACCENT & 0x00FFFFFF) | 0x4D000000, Ui.dp(this, Ui.RADIUS), Ui.FOCUS, Ui.dp(this, Ui.FOCUS_STROKE)));
            } else {
                row.setBackground(Ui.states(this, 0x00000000, Ui.SURFACE_FOCUS, Ui.dp(this, Ui.RADIUS)));
            }

            // Numbered position badge
            TextView num = Ui.text(this, Ui.SMALL + 1, isGrabbed ? Ui.FOCUS : Ui.TEXT_DIM, true, 1);
            num.setText(String.valueOf(i + 1));
            num.setGravity(Gravity.CENTER);
            num.setBackground(Ui.round(isGrabbed ? Ui.ACCENT : 0x24FFFFFF, Ui.dp(this, 4), 0, 0));
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 24));
            np.rightMargin = Ui.dp(this, 14);
            row.addView(num, np);

            // Title + optional subtitle (addon/type or original name)
            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            TextView nameView = Ui.text(this, Ui.BODY + 1, Ui.FOCUS, true, 1);
            nameView.setText(shownName);
            nameView.setAlpha(shown || isGrabbed ? 1f : Ui.NAV_IDLE_ALPHA);
            textCol.addView(nameView);

            String sub = subtitleFor(original, renamed);
            if (!sub.isEmpty()) {
                TextView subView = Ui.text(this, Ui.SMALL + 1, Ui.TEXT_DIM, false, 1);
                subView.setText(sub);
                subView.setAlpha(shown || isGrabbed ? 0.85f : 0.5f);
                subView.setPadding(0, Ui.dp(this, 2), 0, 0);
                textCol.addView(subView);
            }
            row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1));

            if (!shown) {
                TextView hiddenPill = Ui.text(this, Ui.SMALL, Ui.TEXT_DIM, true, 1);
                hiddenPill.setText("Hidden");
                hiddenPill.setPadding(Ui.dp(this, 8), Ui.dp(this, 3), Ui.dp(this, 8), Ui.dp(this, 3));
                hiddenPill.setBackground(Ui.round(0x26FFFFFF, Ui.dp(this, 4), 0, 0));
                LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
                hp.rightMargin = Ui.dp(this, 12);
                row.addView(hiddenPill, hp);
            }

            if (isGrabbed) {
                TextView moveTag = Ui.text(this, Ui.SMALL + 1, Ui.FOCUS, true, 1);
                moveTag.setText("▲ ▼");
                moveTag.setPadding(Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4));
                moveTag.setBackground(Ui.round(Ui.ACCENT, Ui.dp(this, 4), 0, 0));
                row.addView(moveTag);
            } else {
                ImageView grip = new ImageView(this);
                grip.setImageDrawable(Ui.icon(this, R.drawable.ic_grip_vertical, 18, Ui.TEXT_DIM));
                grip.setAlpha(0.65f);
                row.addView(grip, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
            }

            row.setOnFocusChangeListener((v, has) -> { if (has) reveal(v); });
            Ui.onOk(row, () -> {
                if (grabbed >= 0) {
                    grabbed = -1;
                    render(at);
                    return;
                }
                prefs.toggle(original);
                save();
                render(at);
            });
            row.setOnLongClickListener(v -> {
                if (grabbed >= 0) return true;
                renameRow(original, at);
                return true;
            });

            list.addView(row, new LinearLayout.LayoutParams(-1, -2));
            rowViews.add(row);
        }

        if (focusRow >= 0 && focusRow < rowViews.size()) {
            View v = rowViews.get(focusRow);
            v.post(() -> { v.requestFocus(); reveal(v); });
        }
    }

    private static String subtitleFor(String original, boolean renamed) {
        if (renamed) return "Original: " + original;
        int dot = original.lastIndexOf(" · ");
        if (dot > 0 && dot + 3 < original.length()) return original.substring(dot + 3);
        return "";
    }

    private void reveal(View row) {
        int top = row.getTop() + list.getTop();
        int bottom = top + row.getHeight();
        int room = Ui.dp(this, 40), y = scroll.getScrollY(), h = scroll.getHeight();
        if (h <= 0) return;
        if (top - room < y) scroll.smoothScrollTo(0, Math.max(0, top - room));
        else if (bottom + room > y + h) scroll.smoothScrollTo(0, bottom + room - h);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        int key = e.getKeyCode();
        View f = getCurrentFocus();

        if (grabbed >= 0) {
            switch (key) {
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (grabbed > 0) {
                        prefs.move(titles, grabbed, -1);
                        grabbed--;
                        save();
                        render(grabbed);
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (grabbed < rowViews.size() - 1) {
                        prefs.move(titles, grabbed, 1);
                        grabbed++;
                        save();
                        render(grabbed);
                    }
                    return true;
                case KeyEvent.KEYCODE_BACK:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                    int at = grabbed;
                    grabbed = -1;
                    render(at);
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    return true;
            }
            return super.dispatchKeyEvent(e);
        }

        int idx = rowViews.indexOf(f);
        if (idx >= 0) {
            switch (key) {
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (rowViews.size() > 1) {
                        grabbed = idx;
                        render(idx);
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (idx == 0) { doneBtn.requestFocus(); return true; }
                    rowViews.get(idx - 1).requestFocus();
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (idx < rowViews.size() - 1) rowViews.get(idx + 1).requestFocus();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    return true;
            }
        } else if (f == doneBtn || f == minimalBtn || f == resetBtn) {
            if (key == KeyEvent.KEYCODE_DPAD_DOWN && !rowViews.isEmpty()) {
                rowViews.get(0).requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void save() {
        App.prefs().edit().putString(KEY, prefs.toJson()).apply();
        Features.generation++;
    }

    private void saveNames() {
        App.prefs().edit().putString(NAMES_KEY, RowPrefs.namesToJson(customNames)).apply();
        Features.generation++;
    }
}
