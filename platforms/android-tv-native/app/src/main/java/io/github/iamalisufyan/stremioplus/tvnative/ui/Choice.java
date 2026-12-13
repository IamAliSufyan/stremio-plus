package io.github.iamalisufyan.stremioplus.tvnative.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import io.github.iamalisufyan.stremioplus.tvnative.App;
import io.github.iamalisufyan.stremioplus.tvnative.DetailActivity;
import io.github.iamalisufyan.stremioplus.tvnative.R;
import io.github.iamalisufyan.stremioplus.tvnative.Store;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryEdit;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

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
        box.setBackground(Ui.panel(a, Ui.PANEL, Ui.PANEL_RADIUS));
        TextView t = Ui.text(a, Ui.TITLE - 4, Ui.FOCUS, true, 1);
        t.setText(title);
        t.setPadding(Ui.dp(a, 12), 0, 0, Ui.dp(a, 12));
        box.addView(t);

        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, Ui.dp(a, 10), 0);

        TextView clearRow = optionRow(a, "Clear all", false);
        clearRow.setCompoundDrawablesRelative(Ui.icon(a, R.drawable.ic_rotate_ccw, 18, Ui.onFocus(Ui.TEXT_DIM)), null, null, null);
        clearRow.setTextColor(Ui.onFocus(Ui.TEXT_DIM));
        clearRow.setVisibility(anyOn(on) ? View.VISIBLE : View.GONE);
        list.addView(clearRow, new LinearLayout.LayoutParams(-1, -2));

        TextView[] rows = new TextView[options.size()];
        Runnable[] marks = new Runnable[options.size()];
        for (int i = 0; i < options.size(); i++) {
            final int at = i;
            TextView o = optionRow(a, options.get(i), false);
            Runnable mark = () -> o.setCompoundDrawablesRelative(
                Ui.icon(a, R.drawable.ic_check, 18, on[at] ? Ui.onFocus(Ui.FOCUS) : ColorStateList.valueOf(0)), null, null, null);
            mark.run();
            Ui.onOk(o, () -> {
                on[at] = !on[at];
                mark.run();
                toggled.toggled(at, on[at]);
                clearRow.setVisibility(anyOn(on) ? View.VISIBLE : View.GONE);
            });
            rows[i] = o;
            marks[i] = mark;
            list.addView(o, new LinearLayout.LayoutParams(-1, -2));
        }
        Ui.onOk(clearRow, () -> {
            for (int i = 0; i < on.length; i++) {
                if (!on[i]) continue;
                on[i] = false;
                marks[i].run();
                toggled.toggled(i, false);
            }
            // Move focus to the first option before hiding Clear all so focus never jumps out.
            if (rows.length > 0) rows[0].requestFocus();
            clearRow.setVisibility(View.GONE);
        });

        ScrollView sv = new ScrollView(a);
        sv.addView(list);
        box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        TextView footer = Ui.text(a, Ui.SMALL + 1, Ui.TEXT_DIM, false, 1);
        footer.setText("Press Back to close");
        footer.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), 0, 0);
        box.addView(footer);

        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        int rowCount = options.size() + (anyOn(on) ? 1 : 0);
        if (w != null) w.setLayout(Ui.dp(a, 470), Math.min(Ui.dp(a, 116) + rowCount * Ui.dp(a, 42), Ui.dp(a, 490)));
        if (rows.length > 0) rows[0].requestFocus();
    }

    private static boolean anyOn(boolean[] on) {
        for (boolean b : on) if (b) return true;
        return false;
    }

    private static TextView optionRow(Activity a, String label, boolean strong) {
        TextView o = Ui.text(a, 17, Ui.FOCUS, strong, 1);
        o.setText(label);
        o.setFocusable(true);
        o.setClickable(true);
        o.setGravity(Gravity.CENTER_VERTICAL);
        o.setPadding(Ui.dp(a, 12), Ui.dp(a, 10), Ui.dp(a, 16), Ui.dp(a, 10));
        o.setBackground(Ui.fill(a, 0x00000000, Ui.FOCUS, Ui.RADIUS));
        o.setTextColor(Ui.onFocus(Ui.FOCUS));
        o.setCompoundDrawablePadding(Ui.dp(a, 12));
        return o;
    }

    /** Something to read, with one button to close it. */
    public static void notice(Activity a, String title, String message) { confirm(a, title, message, "OK", null, 0, null); }

    /** A long text shown whole (a synopsis): Up and Down scroll it when it doesn't fit, OK or Back closes it. */
    public static void read(Activity a, String title, String text) {
        Dialog d = new Dialog(a);
        TextView m = message(a, d, title, text);
        m.setMaxLines(Integer.MAX_VALUE);
        LinearLayout box = (LinearLayout) m.getParent();
        box.removeView(m);
        ScrollView sv = new ScrollView(a) {
            @Override protected void onMeasure(int w, int h) {
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(Ui.dp(a, 300), View.MeasureSpec.AT_MOST));
            }
        };
        sv.setFocusable(false);
        sv.setVerticalFadingEdgeEnabled(true);                          // shows that there is more to read
        sv.setFadingEdgeLength(Ui.dp(a, 24));
        m.setPadding(0, 0, 0, 0);
        sv.addView(m);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(a, 8);
        lp.bottomMargin = Ui.dp(a, 20);
        box.addView(sv, lp);
        TextView ok = Ui.button(a, "OK", false);
        Ui.onOk(ok, d::dismiss);
        box.addView(ok, new LinearLayout.LayoutParams(-2, -2));
        d.setOnKeyListener((x, code, e) -> {
            int way = code == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 0;
            if (way == 0) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) sv.smoothScrollBy(0, way * Ui.dp(a, 80));
            return true;
        });
        open(a, d, ok);
    }

    /** A job the person waits for: a line that changes, and Cancel (or Back) to stop it. */
    public static final class Progress {
        private final Dialog d;
        private final TextView text;
        private Progress(Dialog d, TextView text) { this.d = d; this.text = text; }
        public boolean open() { return d.isShowing(); }
        public void line(String s) { text.setText(s); }
        /** Finished: closes it without calling onCancel. */
        public void close() { d.setOnCancelListener(null); d.dismiss(); }
    }

    public static Progress progress(Activity a, String title, String line, Runnable onCancel) {
        Dialog d = new Dialog(a);
        TextView m = message(a, d, title, line);
        TextView stop = Ui.button(a, "Cancel", false);
        Ui.onOk(stop, d::cancel);
        d.setOnCancelListener(x -> onCancel.run());
        LinearLayout row = new LinearLayout(a);
        row.addView(stop);
        ((LinearLayout) m.getParent()).addView(row);
        open(a, d, stop);
        return new Progress(d, m);
    }

    /** Asks before something that can't be undone: the safe button is focused, so one stray OK does nothing. */
    public static void confirm(Activity a, String title, String message, String safe, String act, int actIcon, Runnable onAct) {
        confirm(a, title, message, safe, null, act, actIcon, onAct);
    }

    /** Same, with an optional action on the safe button (Back still cancels without running either). */
    public static void confirm(Activity a, String title, String message, String safe, Runnable onSafe, String act, int actIcon, Runnable onAct) {
        Dialog d = new Dialog(a);
        TextView m = message(a, d, title, message);
        LinearLayout row = new LinearLayout(a);
        TextView keep = Ui.button(a, safe, false);
        Ui.onOk(keep, () -> { d.dismiss(); if (onSafe != null) onSafe.run(); });
        row.addView(keep);
        if (act != null) {
            TextView go = Ui.button(a, act, actIcon, false);
            Ui.onOk(go, () -> { d.dismiss(); if (onAct != null) onAct.run(); });
            LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
            gp.leftMargin = Ui.dp(a, 12);
            row.addView(go, gp);
        }
        ((LinearLayout) m.getParent()).addView(row);
        open(a, d, keep);
    }

    /** The dialog's box with its title and message; the buttons are added under them. */
    private static TextView message(Activity a, Dialog d, String title, String message) {
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 24);
        box.setPadding(p, p, p, p);
        box.setBackground(Ui.panel(a, Ui.PANEL, Ui.PANEL_RADIUS));
        TextView t = Ui.text(a, Ui.TITLE - 4, Ui.FOCUS, true, 2);
        t.setText(title);
        box.addView(t);
        TextView m = Ui.text(a, 16, Ui.TEXT_DIM, false, 8);
        m.setText(message);
        m.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 20));
        box.addView(m);
        d.setContentView(box);
        return m;
    }

    private static void open(Activity a, Dialog d, TextView focus) {
        Window w = d.getWindow();
        if (w != null) w.setBackgroundDrawableResource(android.R.color.transparent);
        d.show();
        if (w != null) w.setLayout(Ui.dp(a, 440), -2);
        focus.requestFocus();
    }

    public static Dialog show(Activity a, String title, List<String> options, int selected, Picked picked) {
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(a, 20);
        box.setPadding(p, p, p, p);
        box.setBackground(Ui.panel(a, Ui.PANEL, Ui.PANEL_RADIUS));
        TextView t = Ui.text(a, Ui.TITLE - 4, Ui.FOCUS, true, 1);
        t.setText(title);
        t.setPadding(Ui.dp(a, 12), 0, 0, Ui.dp(a, 12));
        box.addView(t);
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, Ui.dp(a, 10), 0);
        TextView focus = null;
        for (int i = 0; i < options.size(); i++) {
            final int at = i;
            TextView o = optionRow(a, options.get(i), i == selected);
            if (selected >= 0) {
                o.setCompoundDrawablesRelative(Ui.icon(a, R.drawable.ic_check, 18, i == selected ? Ui.onFocus(Ui.FOCUS) : ColorStateList.valueOf(0)), null, null, null);
            }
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
        if (w != null) w.setLayout(Ui.dp(a, 470), Math.min(Ui.dp(a, 80) + options.size() * Ui.dp(a, 42), Ui.dp(a, 470)));
        if (focus != null) focus.requestFocus();
        return d;
    }

    public interface Typed { void typed(String text); }

    public static void text(Activity a, String title, String message, String act, Runnable onCancel, Typed typed) {
        text(a, title, message, null, null, act, onCancel, typed);
    }

    /** One line of text; the TV keyboard opens only on OK, and Back closes the keyboard before the dialog. */
    public static void text(Activity a, String title, String message, String initialText, String hint, String act, Runnable onCancel, Typed typed) {
        text(a, title, message, initialText, hint, act, false, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, onCancel, typed);
    }

    /** Same, with control over empty submission and InputType (e.g. email or hidden password). */
    public static void text(Activity a, String title, String message, String initialText, String hint, String act,
                            boolean allowEmpty, int inputType, Runnable onCancel, Typed typed) {
        InputMethodManager imm = (InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE);
        boolean[] imeOpen = {false};
        EditText[] fieldRef = new EditText[1];
        Dialog d = new Dialog(a) {
            @Override public void onBackPressed() {
                if (imeOpen[0] && fieldRef[0] != null && imm != null) {
                    imeOpen[0] = false;
                    if (imm.hideSoftInputFromWindow(fieldRef[0].getWindowToken(), 0)) return;
                }
                super.onBackPressed();
            }
        };
        LinearLayout box = (LinearLayout) message(a, d, title, message).getParent();
        EditText in = new EditText(a);
        fieldRef[0] = in;
        in.setSingleLine(true);
        in.setInputType(inputType);
        in.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        in.setShowSoftInputOnFocus(false);
        in.setTextSize(17);
        in.setTypeface(Ui.font(false));
        in.setTextColor(Ui.FOCUS);
        if (hint != null) { in.setHint(hint); in.setHintTextColor(Ui.NAV_IDLE); }
        if (initialText != null && !initialText.isEmpty()) { in.setText(initialText); in.setSelection(initialText.length()); }
        int ph = Ui.dp(a, 12), pv = Ui.dp(a, 10);
        in.setPadding(ph, pv, ph, pv);
        in.setBackground(Ui.states(a, Ui.SURFACE, Ui.SURFACE_FOCUS, Ui.dp(a, Ui.RADIUS)));
        Ui.onOk(in, () -> {
            if (imm != null) {
                imm.showSoftInput(in, InputMethodManager.SHOW_IMPLICIT);
                imeOpen[0] = true;
            }
        });
        in.setOnFocusChangeListener((v, has) -> {
            if (!has && imeOpen[0] && imm != null) {
                imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
                imeOpen[0] = false;
            }
        });
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(-1, -2);
        ip.bottomMargin = Ui.dp(a, 20);
        box.addView(in, ip);
        Runnable done = () -> {
            String t = in.getText().toString().trim();
            if (!allowEmpty && t.isEmpty()) return;
            if (imm != null) imm.hideSoftInputFromWindow(in.getWindowToken(), 0);
            imeOpen[0] = false;
            d.dismiss();
            typed.typed(t);
        };
        in.setOnEditorActionListener((v, action, e) -> { if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) done.run(); return true; });
        LinearLayout row = new LinearLayout(a);
        TextView cancel = Ui.button(a, "Cancel", false), go = Ui.button(a, act, false);
        Ui.onOk(cancel, d::cancel);
        Ui.onOk(go, done);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.leftMargin = Ui.dp(a, 12);
        row.addView(go);
        row.addView(cancel, gp);
        box.addView(row);
        if (onCancel != null) d.setOnCancelListener(x -> onCancel.run());
        if (d.getWindow() != null) d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        open(a, d, in);
    }

    /** Long-press OK menu for poster cards: Play, Library add/remove, Watched (movies), and Continue watching removal. */
    public static void cardActions(Activity a, MetaItem item, Runnable afterChange) {
        if (item == null) return;
        LibraryItem lib = Store.libraryItem(item.id);
        boolean inLibrary = lib != null && !lib.removed;
        boolean watched = lib != null && lib.watched;
        boolean inContinue = lib != null && lib.timeOffset > 0 && (!lib.removed || lib.temp);
        boolean isSeries = "series".equals(item.type);

        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        names.add("Play");
        actions.add(() -> a.startActivity(new Intent(a, DetailActivity.class)
            .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
            .putExtra("poster", item.poster).putExtra("background", item.background)
            .putExtra("play", true)));

        names.add(inLibrary ? "Remove from library" : "Add to library");
        actions.add(() -> editLibrary(a, item,
            raw -> LibraryEdit.setAdded(raw, item, !inLibrary, System.currentTimeMillis()), afterChange));

        if (!isSeries) {
            names.add(watched ? "Mark not watched" : "Mark watched");
            actions.add(() -> editLibrary(a, item,
                raw -> LibraryEdit.setWatched(raw, item, !watched, System.currentTimeMillis()), afterChange));
        }

        if (inContinue) {
            names.add("Remove from Continue watching");
            actions.add(() -> editLibrary(a, item,
                raw -> LibraryEdit.clearProgress(raw, item, System.currentTimeMillis()), afterChange));
        }

        show(a, item.name != null ? item.name : "", names, -1, i -> actions.get(i).run());
    }

    private static void editLibrary(Activity a, MetaItem item, Function<JSONObject, JSONObject> edit, Runnable afterChange) {
        App.io().execute(() -> {
            boolean ok;
            try {
                JSONObject changed = edit.apply(Store.api().libraryItem(item.id));
                Store.api().putLibraryItem(changed);
                Store.library = LibraryItem.replace(Store.library, LibraryItem.parse(changed));
                ok = true;
            } catch (Exception e) { ok = false; }
            boolean done = ok;
            App.main(() -> {
                if (a.isFinishing()) return;
                if (done) {
                    if (afterChange != null) afterChange.run();
                } else {
                    notice(a, item.name != null ? item.name : "Library", "Couldn't save that change. Try again.");
                }
            });
        });
    }
}
