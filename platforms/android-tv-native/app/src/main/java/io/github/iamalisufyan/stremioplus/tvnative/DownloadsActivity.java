package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.ListAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.List;

/** Every download: progress and speed while it runs; OK gives Play, Pause, Resume or Delete. */
public final class DownloadsActivity extends Activity {
    private TopBar bar;
    private RecyclerView list;
    private ListAdapter<Download> rows;
    private TextView empty;
    private long lastOpen;
    private final Runnable refresh = this::refresh;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, TopBar.DOWNLOADS, null);
        root.addView(bar.view);
        int pad = Ui.dp(this, Ui.EDGE);

        empty = Ui.text(this, 17, Ui.TEXT_DIM, false, 3);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(pad, Ui.dp(this, 120), pad, 0);
        empty.setText("Nothing downloaded yet.\nOn a title's sources, press ▶ on a source to download it.");
        root.addView(empty, new LinearLayout.LayoutParams(-1, -2));

        list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setItemAnimator(null);
        list.setClipToPadding(false);
        list.setPadding(pad, Ui.dp(this, 24), pad, Ui.dp(this, 48));
        rows = new ListAdapter<>(parent -> row(this), (v, d, p) -> bind(v, d, true), (d, p) -> act(d));
        list.setAdapter(rows);
        root.addView(list, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        show();
        focusFirst();
    }

    @Override protected void onStart() { super.onStart(); Downloads.get().listen(refresh); show(); }
    @Override protected void onStop() { Downloads.get().unlisten(refresh); super.onStop(); }

    private void show() {
        List<Download> all = Downloads.get().list();
        rows.set(all);
        empty.setVisibility(all.isEmpty() ? View.VISIBLE : View.GONE);
        list.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
        if (all.isEmpty() && !bar.view.hasFocus()) bar.currentItem().requestFocus();
    }

    private void focusFirst() {
        list.post(() -> {
            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(0);
            if (h != null) h.itemView.requestFocus(); else bar.currentItem().requestFocus();
        });
    }

    /** Progress only changes the text and bar of the rows on screen; the list is rebuilt when one is added or removed. */
    private void refresh() {
        List<Download> all = Downloads.get().list();
        if (all.size() != rows.getItemCount()) { show(); return; }
        for (int i = 0; i < list.getChildCount(); i++) {
            View v = list.getChildAt(i);
            int p = list.getChildAdapterPosition(v);
            if (p >= 0 && p < all.size()) bind(v, rows.get(p), false);
        }
    }

    // ---- A row ----------------------------------------------------------------------------------

    private static View row(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(c, 12);
        row.setPadding(p, p, Ui.dp(c, 20), p);
        row.setBackground(Ui.states(c, Ui.SURFACE, Ui.SURFACE_FOCUS, Ui.dp(c, Ui.RADIUS)));
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(c, 8);
        row.setLayoutParams(lp);
        ImageView poster = new ImageView(c);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(Ui.round(Ui.BG2, Ui.dp(c, Ui.CARD_RADIUS), 0, 0));
        poster.setClipToOutline(true);
        row.addView(poster, new LinearLayout.LayoutParams(Ui.dp(c, 52), Ui.dp(c, 78)));
        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(Ui.dp(c, 18), 0, 0, 0);
        text.addView(Ui.text(c, Ui.BODY + 2, Ui.FOCUS, true, 1));                      // title
        TextView status = Ui.text(c, Ui.META, Ui.TEXT_DIM, false, 2);
        status.setPadding(0, Ui.dp(c, 6), 0, 0);
        text.addView(status);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 3));
        bp.topMargin = Ui.dp(c, 10);
        text.addView(new Bar(c), bp);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private void bind(View v, Download d, boolean full) {
        LinearLayout row = (LinearLayout) v;
        if (full) Images.load((ImageView) row.getChildAt(0), d.poster, Ui.dp(this, 52));
        LinearLayout text = (LinearLayout) row.getChildAt(1);
        ((TextView) text.getChildAt(0)).setText(d.title());
        ((TextView) text.getChildAt(1)).setText(statusLine(d));
        Bar b = (Bar) text.getChildAt(2);
        boolean showBar = !Download.DONE.equals(d.status) && d.total > 0;
        b.setVisibility(showBar ? View.VISIBLE : View.GONE);
        if (showBar) b.set((float) d.downloaded / d.total, Download.RUNNING.equals(d.status));
    }

    private static String statusLine(Download d) {
        String of = d.total > 0 ? Download.bytes(d.downloaded) + " of " + Download.bytes(d.total) : Download.bytes(d.downloaded);
        switch (d.status) {
            case Download.RUNNING:
                if (d.downloaded == 0 && d.speed == 0) return "Starting…";
                return of + (d.speed > 0 ? " · " + Download.bytes(d.speed) + "/s" : " · waiting for data");
            case Download.QUEUED: return "Waiting · starts when the one before it is done";
            case Download.PAUSED: return "Paused · " + of;
            case Download.FAILED: return d.error != null ? d.error : "Stopped";
            default: return Download.bytes(d.total) + " · Downloaded";
        }
    }

    // ---- Actions ------------------------------------------------------------------------------

    private void act(Download d) {
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        Downloads dl = Downloads.get();
        if (Download.DONE.equals(d.status)) { names.add("Play"); actions.add(() -> play(this, d)); }
        if (d.active()) { names.add("Pause"); actions.add(() -> dl.pause(d)); }
        if (Download.PAUSED.equals(d.status) || Download.FAILED.equals(d.status)) { names.add("Resume"); actions.add(() -> dl.resume(d)); }
        names.add("Delete");
        actions.add(() -> confirmDelete(d));
        Choice.show(this, d.title(), names, -1, i -> actions.get(i).run());
    }

    private void confirmDelete(Download d) {
        Choice.confirm(this, "Delete this download?",
            Download.DONE.equals(d.status) ? "The video is removed from the TV." : "What was downloaded so far is removed.",
            "Keep", "Delete", R.drawable.ic_trash, () -> Downloads.get().remove(d));
    }

    /** Plays a finished download in the app's player, with progress saved to the title as usual. */
    static void play(Activity a, Download d) {
        if (d.file == null || !new java.io.File(d.file).exists()) {
            new AlertDialog.Builder(a).setTitle("File not found").setMessage("This video is no longer on the TV.")
                .setPositiveButton("OK", null).show();
            return;
        }
        MetaItem meta = MetaCache.cached(d.type, d.metaId);
        if (meta == null) meta = new MetaItem(d.metaId, d.type, d.name, d.poster, null, null, null, null, null, null);
        io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem item = Store.libraryItem(d.metaId);
        long resumeMs = item != null && item.timeOffset > 0 && d.videoId.equals(item.videoId) ? (long) item.timeOffset : 0;
        Playback.current = new Playback(meta, d.videoId, Downloads.source(d), resumeMs);
        a.startActivity(new Intent(a, PlayerActivity.class));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getKeyCode() == KeyEvent.KEYCODE_DPAD_DOWN && bar.contains(getCurrentFocus())) {
            if (rows.getItemCount() > 0) focusFirst();
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN && (e.getKeyCode() == KeyEvent.KEYCODE_DPAD_CENTER || e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
            long now = SystemClock.uptimeMillis();
            if (now - lastOpen < 400) return true;
            lastOpen = now;
        }
        return super.dispatchKeyEvent(e);
    }

    /** A thin progress bar, accent while running, dim when paused. */
    private static final class Bar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float part;
        private boolean on;
        Bar(Context c) { super(c); }
        void set(float p, boolean running) {
            float q = Math.max(0, Math.min(1, p));
            if (q == part && running == on) return;
            part = q; on = running;
            invalidate();
        }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight();
            box.set(0, 0, getWidth(), h);
            paint.setColor(0x33FFFFFF);
            c.drawRoundRect(box, h, h, paint);
            box.right = getWidth() * part;
            paint.setColor(on ? Ui.ACCENT : Ui.TEXT_DIM);
            c.drawRoundRect(box, h, h, paint);
        }
    }
}
