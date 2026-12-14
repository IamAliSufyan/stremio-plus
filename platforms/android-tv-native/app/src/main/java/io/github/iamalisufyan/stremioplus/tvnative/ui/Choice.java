package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.content.res.ColorStateList;
import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.R;

import java.util.List;

/** A short list to pick one from with the remote (genre, decade, catalog…); the current one has a check. */
public final class Choice {
    private Choice() {}

    public interface Picked { void picked(int index); }
    public interface Toggled { void toggled(int index, boolean on); }

    /** Several can be on (filter chips): OK ticks or unticks and the list stays open; Back closes it. */
    public static void multi(Activity a, String title, List<String> options, boolean[] on, Toggled toggled) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 20);
        box.setPadding(p, p, p, p);
        box.setBackground(Ui.round(0xFF16142B, Ui.dp(a, 8), 0, 0));
        TextView t = Ui.text(a, Ui.TITLE - 4, Ui.FOCUS, true, 1);
        t.setText(title);
        t.setPadding(Ui.dp(a, 12), 0, 0, Ui.dp(a, 12));
        box.addView(t);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < options.size(); i++) {
            final int at = i;
            TextView o = Ui.text(a, 17, Ui.FOCUS, false, 1);
            o.setText(options.get(i));
            o.setFocusable(true);
            o.setClickable(true);
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
            o.setBackground(Ui.fill(a, 0x00000000, Ui.FOCUS, Ui.RADIUS));
            o.setTextColor(Ui.onFocus(Ui.FOCUS));
            o.setCompoundDrawablePadding(Ui.dp(a, 12));
            Runnable mark = () -> o.setCompoundDrawablesRelative(Ui.icon(a, R.drawable.ic_check, 18, on[at] ? Ui.onFocus(Ui.FOCUS) : ColorStateList.valueOf(0)), null, null, null);
            mark.run();
            Ui.onOk(o, () -> { on[at] = !on[at]; mark.run(); toggled.toggled(at, on[at]); });
            list.addView(o, new LinearLayout.LayoutParams(-1, -2));
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        if (w != null) w.setLayout(Ui.dp(a, 360), Math.min(Ui.dp(a, 80) + options.size() * Ui.dp(a, 42), Ui.dp(a, 470)));
        if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
    }

    /** Asks before something that can't be undone: the safe button is focused, so one stray OK does nothing. */
    public static void confirm(Activity a, String title, String message, String safe, String act, int actIcon, Runnable onAct) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 24);
        box.setPadding(p, p, p, p);
        box.setBackground(Ui.round(0xFF16142B, Ui.dp(a, 8), 0, 0));
        TextView t = Ui.text(a, Ui.TITLE - 4, Ui.FOCUS, true, 2);
        t.setText(title);
        box.addView(t);
        TextView m = Ui.text(a, 16, Ui.TEXT_DIM, false, 3);
        m.setText(message);
        m.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 20));
        box.addView(m);
        LinearLayout row = new LinearLayout(a);
        TextView keep = Ui.button(a, safe, false);
        TextView go = Ui.button(a, act, actIcon, false);
        Ui.onOk(keep, d::dismiss);
        Ui.onOk(go, () -> { d.dismiss(); onAct.run(); });
        row.addView(keep);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.leftMargin = Ui.dp(a, 12);
        row.addView(go, gp);
        box.addView(row);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        if (w != null) w.setLayout(Ui.dp(a, 420), -2);
        keep.requestFocus();
    }

    public static void show(Activity a, String title, List<String> options, int selected, Picked picked) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 20);
        box.setPadding(p, p, p, p);
        box.setBackground(Ui.round(0xFF16142B, Ui.dp(a, 8), 0, 0));
        TextView t = Ui.text(a, Ui.TITLE - 4, Ui.FOCUS, true, 1);
        t.setText(title);
        t.setPadding(Ui.dp(a, 12), 0, 0, Ui.dp(a, 12));
        box.addView(t);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        TextView focus = null;
        for (int i = 0; i < options.size(); i++) {
            final int at = i;
            TextView o = Ui.text(a, 17, Ui.FOCUS, i == selected, 1);
            o.setText(options.get(i));
            o.setFocusable(true);
            o.setClickable(true);
            o.setGravity(Gravity.CENTER_VERTICAL);
            o.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
            o.setBackground(Ui.fill(a, 0x00000000, Ui.FOCUS, Ui.RADIUS));
            o.setTextColor(Ui.onFocus(Ui.FOCUS));
            o.setCompoundDrawablesRelative(Ui.icon(a, R.drawable.ic_check, 18, i == selected ? Ui.onFocus(Ui.FOCUS) : ColorStateList.valueOf(0)), null, null, null);
            o.setCompoundDrawablePadding(Ui.dp(a, 12));
            Ui.onOk(o, () -> { d.dismiss(); picked.picked(at); });
            list.addView(o, new LinearLayout.LayoutParams(-1, -2));
            if (focus == null || i == selected) focus = o;
        }
        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, -2));
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
        }
        d.show();
        if (w != null) w.setLayout(Ui.dp(a, 360), Math.min(Ui.dp(a, 80) + options.size() * Ui.dp(a, 42), Ui.dp(a, 470)));
        if (focus != null) focus.requestFocus();
    }
}
