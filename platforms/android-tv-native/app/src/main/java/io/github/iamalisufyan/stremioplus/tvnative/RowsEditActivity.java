package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.data.RowPrefs;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/** Edit home rows, as the mod does it on the Board: untick a row to hide it, arrows to move it. */
public final class RowsEditActivity extends Activity {
    private static final String KEY = "homeRows";
    private RowPrefs prefs;
    private List<String> titles;
    private LinearLayout list;

    public static RowPrefs load() { return RowPrefs.parse(App.prefs().getString(KEY, "{}")); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = load();
        titles = new ArrayList<>(Store.homeTitles);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        int pad = Ui.dp(this, Ui.EDGE);
        root.setPadding(pad, Ui.dp(this, 40), pad, Ui.dp(this, 24));
        TextView title = Ui.text(this, Ui.TITLE + 4, Ui.FOCUS, true, 1);
        title.setText("Home rows");
        root.addView(title);
        TextView explain = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 2);
        explain.setText(titles.isEmpty() ? "Open Home first, then come back here." : "Untick a row to hide it. Use the arrows to move it.");
        explain.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 16));
        root.addView(explain);

        LinearLayout buttons = new LinearLayout(this);
        TextView reset = Ui.button(this, "Reset", R.drawable.ic_rotate_ccw, false);
        TextView done = Ui.button(this, "Done", R.drawable.ic_check, true);
        Ui.onOk(reset, () -> { prefs.reset(); save(); render(-1, 0); });
        Ui.onOk(done, this::finish);
        done.setId(View.generateViewId());
        reset.setId(View.generateViewId());
        doneId = done.getId();
        resetId = reset.getId();
        buttons.addView(done);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-2, -2);
        rp.leftMargin = Ui.dp(this, 12);
        buttons.addView(reset, rp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.bottomMargin = Ui.dp(this, 16);
        root.addView(buttons, bp);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.setClipToPadding(false);
        sv.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 4));
        sv.addView(list);
        root.addView(sv, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        render(-1, 0);
        if (list.getChildCount() > 0) ((LinearLayout) list.getChildAt(0)).getChildAt(0).requestFocus(); else done.requestFocus();
    }

    /** Redraws the rows; focusRow/part say which control to focus after (part 0 name, 1 up, 2 down). */
    private void render(int focusRow, int part) {
        list.removeAllViews();
        List<String> all = prefs.all(titles);
        for (int i = 0; i < all.size(); i++) {
            String t = all.get(i);
            boolean shown = !prefs.hidden.contains(t);
            LinearLayout line = new LinearLayout(this);
            TextView name = Ui.button(this, t, shown ? R.drawable.ic_check : R.drawable.ic_eye_off, false);
            name.setAlpha(shown ? 1f : Ui.NAV_IDLE_ALPHA);
            name.setMinWidth(Ui.dp(this, 420));
            final int at = i;
            Ui.onOk(name, () -> { prefs.toggle(t); save(); render(at, 0); });
            TextView up = Ui.button(this, "", R.drawable.ic_chevron_up, false);
            TextView down = Ui.button(this, "", R.drawable.ic_chevron_down, false);
            up.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10));
            down.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 2), Ui.dp(this, 10));
            up.setContentDescription("Move up");
            down.setContentDescription("Move down");
            up.setVisibility(i == 0 ? View.INVISIBLE : View.VISIBLE);
            down.setVisibility(i == all.size() - 1 ? View.INVISIBLE : View.VISIBLE);
            Ui.onOk(up, () -> { prefs.move(titles, at, -1); save(); render(at - 1, at - 1 == 0 ? 2 : 1); });
            Ui.onOk(down, () -> { prefs.move(titles, at, 1); save(); render(at + 1, at + 1 == all.size() - 1 ? 1 : 2); });
            if (i == 0) {                       // Up from the first row reaches Done / Reset
                name.setNextFocusUpId(doneId);
                down.setNextFocusUpId(resetId);
            }
            line.addView(name);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.leftMargin = Ui.dp(this, 10);
            line.addView(up, lp);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(-2, -2);
            lp2.leftMargin = Ui.dp(this, 8);
            line.addView(down, lp2);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
            ll.bottomMargin = Ui.dp(this, 8);
            list.addView(line, ll);
        }
        if (focusRow >= 0 && focusRow < list.getChildCount()) {
            View v = ((LinearLayout) list.getChildAt(focusRow)).getChildAt(part);
            v.post(v::requestFocus);
        }
    }

    private int doneId, resetId;

    private void save() { App.prefs().edit().putString(KEY, prefs.toJson()).apply(); }
}
