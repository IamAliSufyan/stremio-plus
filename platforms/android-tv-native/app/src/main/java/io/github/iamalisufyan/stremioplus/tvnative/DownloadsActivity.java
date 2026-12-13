package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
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
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.DownloadTools;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.ListAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TopBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Every download: progress, smoothed ETA, collapsible series groups; OK gives Play, Pause, Resume or Delete. */
public final class DownloadsActivity extends Activity {
    private TopBar bar;
    private LinearLayout emptyBox, headerBox, actionsRow;
    private TextView emptySpace, folderBtn;
    private TextView headerSummary, pauseAllBtn, resumeAllBtn, clearDoneBtn;
    private RecyclerView list;
    private ListAdapter<DownloadTools.Entry> rows;
    private final Set<String> expandedSeries = new HashSet<>();
    private List<DownloadTools.Entry> currentEntries = new ArrayList<>();
    private DownloadTools.Summary lastSummary;
    private volatile long freeBytes = -1;
    private volatile String folderName = "Internal storage";
    private long lastOpen;
    private final Runnable refresh = this::refresh;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.BG);
        bar = new TopBar(this, TopBar.DOWNLOADS, this::focusContent);
        root.addView(bar.view);
        int pad = Ui.dp(this, Ui.EDGE);

        // ---- Empty state ----
        emptyBox = new LinearLayout(this);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyBox.setPadding(pad, Ui.dp(this, 88), pad, Ui.dp(this, 32));
        ImageView emptyIcon = new ImageView(this);
        emptyIcon.setImageDrawable(Ui.icon(this, R.drawable.ic_download, 48, Ui.TEXT_DIM));
        emptyIcon.setAlpha(0.45f);
        emptyBox.addView(emptyIcon, new LinearLayout.LayoutParams(Ui.dp(this, 48), Ui.dp(this, 48)));
        TextView emptyTitle = Ui.text(this, Ui.TITLE - 2, Ui.FOCUS, true, 1);
        emptyTitle.setText("Nothing downloaded yet");
        emptyTitle.setGravity(Gravity.CENTER);
        emptyTitle.setPadding(0, Ui.dp(this, 16), 0, 0);
        emptyBox.addView(emptyTitle);
        TextView emptyHint = Ui.text(this, Ui.BODY + 1, Ui.TEXT_DIM, false, 2);
        emptyHint.setGravity(Gravity.CENTER);
        emptyHint.setText("Highlight a source and press Right for Download.");
        emptyHint.setPadding(0, Ui.dp(this, 8), 0, 0);
        emptyBox.addView(emptyHint);
        emptySpace = Ui.text(this, Ui.META, Ui.NAV_IDLE, false, 1);
        emptySpace.setPadding(0, Ui.dp(this, 10), 0, 0);
        emptySpace.setGravity(Gravity.CENTER);
        emptyBox.addView(emptySpace);
        folderBtn = Ui.button(this, "Download folder settings", R.drawable.ic_settings, false);
        Ui.onOk(folderBtn, () -> startActivity(new Intent(this, SettingsActivity.class)
            .putExtra(SettingsActivity.EXTRA_SECTION, SettingsActivity.SECTION_DOWNLOADS)));
        LinearLayout.LayoutParams fbp = new LinearLayout.LayoutParams(-2, -2);
        fbp.topMargin = Ui.dp(this, 22);
        emptyBox.addView(folderBtn, fbp);
        root.addView(emptyBox, new LinearLayout.LayoutParams(-1, -2));

        // ---- Non-empty header & bulk actions ----
        headerBox = new LinearLayout(this);
        headerBox.setOrientation(LinearLayout.VERTICAL);
        headerBox.setPadding(pad, Ui.dp(this, 20), pad, Ui.dp(this, 8));
        headerSummary = Ui.text(this, Ui.META + 1, Ui.TEXT_DIM, false, 1);
        headerBox.addView(headerSummary);
        actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(-1, -2);
        arp.topMargin = Ui.dp(this, 12);
        pauseAllBtn = Ui.filterChip(this, R.drawable.ic_pause);
        pauseAllBtn.setText("Pause all");
        Ui.onOk(pauseAllBtn, () -> Downloads.get().pauseAll());
        resumeAllBtn = Ui.filterChip(this, R.drawable.ic_play);
        resumeAllBtn.setText("Resume all");
        Ui.onOk(resumeAllBtn, this::resumeAll);
        clearDoneBtn = Ui.filterChip(this, R.drawable.ic_trash);
        clearDoneBtn.setText("Clear completed");
        Ui.onOk(clearDoneBtn, this::confirmClearCompleted);
        addActionChip(pauseAllBtn);
        addActionChip(resumeAllBtn);
        addActionChip(clearDoneBtn);
        headerBox.addView(actionsRow, arp);
        root.addView(headerBox, new LinearLayout.LayoutParams(-1, -2));

        // ---- List ----
        list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setItemAnimator(null);
        list.setClipToPadding(false);
        list.setPadding(pad, Ui.dp(this, 12), pad, Ui.dp(this, 48));
        rows = new ListAdapter<>(parent -> row(this), (v, e, p) -> bind(v, e, true), (e, p) -> onRowOk(e));
        list.setAdapter(rows);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        show(null);
        focusContent();
    }

    private void addActionChip(TextView chip) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = Ui.dp(this, 10);
        actionsRow.addView(chip, lp);
    }

    @Override protected void onStart() {
        super.onStart();
        Downloads.get().listen(refresh);
        refreshFreeSpace();
        show(null);
    }

    @Override protected void onStop() {
        Downloads.get().unlisten(refresh);
        super.onStop();
    }

    private void refreshFreeSpace() {
        App.io().execute(() -> {
            long free = Downloads.get().freeSpaceBytes();
            String label = Downloads.get().folderLabel();
            App.main(() -> {
                if (isFinishing()) return;
                freeBytes = free;
                folderName = label;
                updateSpaceText();
            });
        });
    }

    private void updateSpaceText() {
        String freeStr = freeBytes >= 0 ? Download.bytes(freeBytes) + " free" : "";
        emptySpace.setText(freeStr.isEmpty() ? folderName : folderName + " · " + freeStr);
        if (lastSummary != null && lastSummary.count > 0) {
            String countStr = lastSummary.count == 1 ? "1 download" : lastSummary.count + " downloads";
            String usedStr = Download.bytes(lastSummary.usedBytes) + " used";
            headerSummary.setText(freeStr.isEmpty() ? countStr + " · " + usedStr : countStr + " · " + usedStr + " · " + freeStr);
        }
    }

    private void show(String keepKey) {
        List<Download> all = Downloads.get().list();
        String focusedKey = keepKey;
        int focusedPos = -1;
        if (focusedKey == null) {
            View focused = list.getFocusedChild();
            if (focused != null) {
                focusedPos = list.getChildAdapterPosition(focused);
                if (focusedPos >= 0 && focusedPos < currentEntries.size()) {
                    focusedKey = currentEntries.get(focusedPos).key;
                }
            }
        }
        boolean wasInActions = actionsRow.hasFocus();
        View focusedAction = wasInActions ? getCurrentFocus() : null;

        lastSummary = DownloadTools.summarize(all);
        currentEntries = DownloadTools.buildEntries(all, expandedSeries);
        rows.set(currentEntries);

        boolean empty = all.isEmpty();
        emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
        headerBox.setVisibility(empty ? View.GONE : View.VISIBLE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);

        if (!empty) {
            pauseAllBtn.setVisibility(lastSummary.activeCount > 0 ? View.VISIBLE : View.GONE);
            resumeAllBtn.setVisibility(lastSummary.resumableCount > 0 ? View.VISIBLE : View.GONE);
            clearDoneBtn.setVisibility(lastSummary.doneCount > 0 ? View.VISIBLE : View.GONE);
            boolean anyAction = lastSummary.activeCount > 0 || lastSummary.resumableCount > 0 || lastSummary.doneCount > 0;
            actionsRow.setVisibility(anyAction ? View.VISIBLE : View.GONE);
        }
        updateSpaceText();

        if (empty) {
            if (!bar.view.hasFocus()) folderBtn.requestFocus();
            return;
        }
        if (wasInActions) {
            if (focusedAction != null && focusedAction.getVisibility() == View.VISIBLE) focusedAction.requestFocus();
            else {
                View firstAct = firstVisibleAction();
                if (firstAct != null) firstAct.requestFocus(); else focusRow(0);
            }
            return;
        }
        if (focusedKey != null) {
            int match = indexOfKey(focusedKey);
            if (match >= 0) { focusRow(match); return; }
            if (focusedPos >= 0 && !currentEntries.isEmpty()) {
                focusRow(Math.min(focusedPos, currentEntries.size() - 1));
            }
        }
    }

    private int indexOfKey(String key) {
        for (int i = 0; i < currentEntries.size(); i++) {
            if (key.equals(currentEntries.get(i).key)) return i;
        }
        return -1;
    }

    private View firstVisibleAction() {
        for (int i = 0; i < actionsRow.getChildCount(); i++) {
            View v = actionsRow.getChildAt(i);
            if (v.getVisibility() == View.VISIBLE) return v;
        }
        return null;
    }

    private void focusContent() {
        // The list first: one stray OK must never land on "Clear completed". Up from the first row goes to the actions.
        if (currentEntries.isEmpty()) folderBtn.requestFocus(); else focusRow(0);
    }

    private void focusRow(int position) {
        list.post(() -> {
            RecyclerView.ViewHolder h = list.findViewHolderForAdapterPosition(position);
            if (h != null) h.itemView.requestFocus();
            else if (position >= 0 && position < currentEntries.size()) {
                list.scrollToPosition(position);
                list.post(() -> {
                    RecyclerView.ViewHolder h2 = list.findViewHolderForAdapterPosition(position);
                    if (h2 != null) h2.itemView.requestFocus(); else bar.currentItem().requestFocus();
                });
            } else bar.currentItem().requestFocus();
        });
    }

    /** Progress updates text and bar in place; rebuilds only when items or group membership changed. */
    private void refresh() {
        List<Download> all = Downloads.get().list();
        DownloadTools.Summary nextSum = DownloadTools.summarize(all);
        List<DownloadTools.Entry> nextEntries = DownloadTools.buildEntries(all, expandedSeries);
        boolean actionsChanged = lastSummary == null
            || (nextSum.activeCount > 0) != (lastSummary.activeCount > 0)
            || (nextSum.resumableCount > 0) != (lastSummary.resumableCount > 0)
            || (nextSum.doneCount > 0) != (lastSummary.doneCount > 0);
        if (actionsChanged || !sameKeys(currentEntries, nextEntries)) {
            refreshFreeSpace();
            show(null);
            return;
        }
        lastSummary = nextSum;
        currentEntries = nextEntries;
        updateSpaceText();
        for (int i = 0; i < list.getChildCount(); i++) {
            View v = list.getChildAt(i);
            int p = list.getChildAdapterPosition(v);
            if (p >= 0 && p < currentEntries.size()) bind(v, currentEntries.get(p), false);
        }
    }

    private static boolean sameKeys(List<DownloadTools.Entry> a, List<DownloadTools.Entry> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!a.get(i).key.equals(b.get(i).key)) return false;
        return true;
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
        text.setPadding(Ui.dp(c, 18), 0, Ui.dp(c, 12), 0);
        text.addView(Ui.text(c, Ui.BODY + 2, Ui.FOCUS, true, 1));                      // title
        TextView status = Ui.text(c, Ui.META, Ui.TEXT_DIM, false, 2);
        status.setPadding(0, Ui.dp(c, 6), 0, 0);
        text.addView(status);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, Ui.dp(c, 3));
        bp.topMargin = Ui.dp(c, 10);
        text.addView(new Bar(c), bp);
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView chevron = new ImageView(c);
        chevron.setVisibility(View.GONE);
        row.addView(chevron, new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));
        return row;
    }

    private void bind(View v, DownloadTools.Entry e, boolean full) {
        LinearLayout row = (LinearLayout) v;
        RecyclerView.LayoutParams lp = (RecyclerView.LayoutParams) row.getLayoutParams();
        int indent = e.isChild ? Ui.dp(this, 28) : 0;
        if (lp.leftMargin != indent) { lp.leftMargin = indent; row.setLayoutParams(lp); }

        ImageView poster = (ImageView) row.getChildAt(0);
        LinearLayout text = (LinearLayout) row.getChildAt(1);
        TextView titleView = (TextView) text.getChildAt(0);
        TextView statusView = (TextView) text.getChildAt(1);
        Bar b = (Bar) text.getChildAt(2);
        ImageView chevron = (ImageView) row.getChildAt(2);

        if (e.isGroup) {
            if (full) Images.load(poster, e.poster, Ui.dp(this, 52));
            titleView.setText(e.seriesName);
            statusView.setText(DownloadTools.groupStatus(e.episodes));
            float prog = DownloadTools.groupProgress(e.episodes);
            b.setVisibility(prog >= 0 ? View.VISIBLE : View.GONE);
            if (prog >= 0) {
                boolean anyRunning = false;
                for (Download ep : e.episodes) if (Download.RUNNING.equals(ep.status)) { anyRunning = true; break; }
                b.set(prog, anyRunning);
            }
            chevron.setVisibility(View.VISIBLE);
            chevron.setImageDrawable(Ui.icon(this, e.expanded ? R.drawable.ic_chevron_down : R.drawable.ic_chevron_right, 20, Ui.TEXT_DIM));
        } else {
            Download d = e.download;
            if (full) Images.load(poster, d.poster, Ui.dp(this, 52));
            titleView.setText(e.isChild && d.label != null ? d.label : d.title());
            statusView.setText(statusLine(d));
            boolean showBar = !Download.DONE.equals(d.status) && d.total > 0;
            b.setVisibility(showBar ? View.VISIBLE : View.GONE);
            if (showBar) b.set((float) d.downloaded / d.total, Download.RUNNING.equals(d.status));
            chevron.setVisibility(View.GONE);
        }
    }

    private static String statusLine(Download d) {
        String of = d.total > 0 ? Download.bytes(d.downloaded) + " of " + Download.bytes(d.total) : Download.bytes(d.downloaded);
        switch (d.status) {
            case Download.RUNNING:
                if (d.downloaded == 0 && d.speed == 0) return "Starting…";
                if (d.speed <= 0) return of + " · waiting for data";
                String eta = d.total > d.downloaded ? DownloadTools.etaText(d.total - d.downloaded, d.smoothSpeed) : "";
                return of + " · " + Download.bytes(d.speed) + "/s" + (eta.isEmpty() ? "" : " · " + eta);
            case Download.QUEUED: return "Waiting · starts when the one before it is done";
            case Download.PAUSED: return "Paused · " + of;
            case Download.WAITING: return d.error + " " + of;
            case Download.FAILED: return d.error != null ? d.error : "Stopped";
            default: return Download.bytes(d.total) + " · Downloaded";
        }
    }

    // ---- Actions ------------------------------------------------------------------------------

    private void onRowOk(DownloadTools.Entry e) {
        if (e.isGroup) {
            if (!expandedSeries.remove(e.seriesMetaId)) expandedSeries.add(e.seriesMetaId);
            show(e.key);
            return;
        }
        act(e.download);
    }

    private void resumeAll() {
        Downloads dl = Downloads.get();
        if (lastSummary != null && lastSummary.resumableNeedsServer) {
            Server.ensureRunning(this, dl::resumeAll, dl::resumeAll);
        } else {
            dl.resumeAll();
        }
    }

    private void confirmClearCompleted() {
        Choice.confirm(this, "Clear completed downloads?",
            "Removes finished downloads from this list. Keep the video files on storage, or delete them too?",
            "Keep files", () -> Downloads.get().clearCompleted(false),
            "Delete files", R.drawable.ic_trash, () -> Downloads.get().clearCompleted(true));
    }

    private void act(Download d) {
        List<String> names = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        Downloads dl = Downloads.get();
        if (Download.DONE.equals(d.status)) { names.add("Play"); actions.add(() -> play(this, d)); }
        if (d.active()) { names.add("Pause"); actions.add(() -> dl.pause(d)); }
        if (Download.PAUSED.equals(d.status) || Download.FAILED.equals(d.status) || Download.WAITING.equals(d.status)) {
            names.add("Resume");
            // A torrent needs the streaming server, which the TV stops when it sleeps.
            actions.add(() -> { if (d.createUrl == null) dl.resume(d); else Server.ensureRunning(this, () -> dl.resume(d), () -> dl.resume(d)); });
        }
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
            Choice.notice(a, "File not found", "This video isn't there any more, or its drive isn't connected.");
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
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            int key = e.getKeyCode();
            View f = getCurrentFocus();
            if (key == KeyEvent.KEYCODE_DPAD_DOWN && bar.contains(f)) {
                focusContent();
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_DOWN && actionsRow.hasFocus()) {
                if (!currentEntries.isEmpty()) focusRow(0);
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_UP && (actionsRow.hasFocus() || f == folderBtn)) {
                bar.currentItem().requestFocus();
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_UP && list.hasFocus()) {
                View focused = list.getFocusedChild();
                if (focused != null && list.getChildAdapterPosition(focused) == 0) {
                    View firstAct = firstVisibleAction();
                    if (firstAct != null) firstAct.requestFocus(); else bar.currentItem().requestFocus();
                    return true;
                }
            }
            if (key == KeyEvent.KEYCODE_BACK && !bar.contains(f)) {
                bar.currentItem().requestFocus();
                return true;
            }
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                long now = SystemClock.uptimeMillis();
                if (now - lastOpen < 400) return true;
                lastOpen = now;
            }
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
