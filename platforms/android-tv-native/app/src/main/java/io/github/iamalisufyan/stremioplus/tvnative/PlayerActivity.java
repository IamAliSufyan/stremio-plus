package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Sources;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Video;
import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Progress;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamUrl;
import io.github.iamalisufyan.stremioplus.tvnative.net.Http;
import io.github.iamalisufyan.stremioplus.tvnative.ui.ListAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.SeekSpeed;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TimeBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The player. Media3 draws the video straight onto the screen (no copies). The remote works like
 * on most TV apps: OK pauses and plays, Left/Right skip 10 s (holding goes faster), Up/Down move
 * into the buttons (Left/Right between them, Up back out), Back hides the bar and then leaves.
 * While playing, the only work besides the video is the bar's clock (only when shown) and a
 * progress save every 30 s.
 */
public final class PlayerActivity extends Activity {
    private static final long HIDE_AFTER = 4000, SAVE_EVERY = 30000;
    private Playback request;
    private ExoPlayer player;
    private FrameLayout controls;
    private FrameLayout root;
    private TextView status, subtitles, posText, durText, titleText;
    private LinearLayout buttons;
    private TextView playButton;
    private boolean showingPause = true;
    private View tracksFrom;   // the button that opened audio or subtitles, focused again when they close
    private TimeBar bar;
    private FrameLayout tracksPanel;
    private ListAdapter<Choice> choices;
    private RecyclerView choiceList;
    private long seekTarget = C.TIME_UNSET;
    private long savedPos = -1;
    private boolean started, stopped;
    private final PlayerSound sound = new PlayerSound();
    // Next episode: the card near the end of an episode, its countdown and the source picked for it.
    private LinearLayout nextCard;
    private TextView nextTitle, nextCount;
    private Video nextVideo;
    private StreamItem nextStream;
    private boolean nextAsked, nextCancelled;
    private int countdown;
    private static final long NEXT_AT = 30000;   // the card shows this long before the end
    private final Runnable nextCheck = this::nextCheck;
    private final Runnable nextTick = this::nextTick;

    private final Runnable hide = () -> { controls.setVisibility(View.GONE); root.requestFocus(); };
    private final Runnable tick = this::tick;
    private final Runnable save = () -> { saveProgress(); App.mainDelayed(this.save, SAVE_EVERY); };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        request = Playback.current;
        if (request == null) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildViews();
        status("Starting…");
        prepare();
    }

    private void buildViews() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        SurfaceView surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        subtitles = Ui.text(this, 26, 0xFFFFFFFF, true, 3);
        subtitles.setGravity(Gravity.CENTER);
        subtitles.setShadowLayer(6, 0, 2, 0xFF000000);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        sp.bottomMargin = Ui.dp(this, 48);
        sp.leftMargin = sp.rightMargin = Ui.dp(this, 96);
        root.addView(subtitles, sp);

        status = Ui.text(this, 20, Ui.TEXT, false, 4);
        status.setGravity(Gravity.CENTER);
        int sPad = Ui.dp(this, 24);
        status.setPadding(sPad, Ui.dp(this, 16), sPad, Ui.dp(this, 16));
        status.setBackground(Ui.round(0xCC0F0D20, Ui.dp(this, 16), 0, 0));
        FrameLayout.LayoutParams stp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        stp.leftMargin = stp.rightMargin = Ui.dp(this, 120);
        root.addView(status, stp);

        // The controls, placed as in Stremio's player: back and title top left; at the bottom the
        // time either side of the progress bar, play/pause on the left and the other buttons on the right.
        controls = new FrameLayout(this);
        int edge = Ui.dp(this, 22);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(edge, Ui.dp(this, 16), edge, Ui.dp(this, 48));
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB3000000, 0x00000000}));
        TextView back = new TextView(this);
        back.setCompoundDrawables(Ui.icon(this, R.drawable.ic_chevron_left, 22, Ui.TEXT), null, null, null);
        top.addView(back);
        titleText = Ui.text(this, 15, Ui.TEXT, false, 1);
        titleText.setPadding(Ui.dp(this, 18), 0, 0, 0);
        top.addView(titleText);
        controls.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(edge, Ui.dp(this, 64), edge, Ui.dp(this, 6));
        box.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        LinearLayout timeline = new LinearLayout(this);
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        posText = Ui.text(this, 13, Ui.TEXT, false, 1);
        timeline.addView(posText);
        bar = new TimeBar(this);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Ui.dp(this, 12), 1);
        bp.leftMargin = bp.rightMargin = Ui.dp(this, 16);
        timeline.addView(bar, bp);
        durText = Ui.text(this, 13, Ui.TEXT, false, 1);
        timeline.addView(durText);
        box.addView(timeline);
        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, Ui.dp(this, 8), 0, 0);
        playButton = barButton(R.drawable.ic_pause, "Pause", () -> {
            player.setPlayWhenReady(!player.getPlayWhenReady());
            showControls(true);
        });
        ((LinearLayout.LayoutParams) playButton.getLayoutParams()).leftMargin = 0;
        buttons.addView(playButton);
        buttons.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("playerDownload") && canDownload()) buttons.addView(barButton(R.drawable.ic_download, "Download", this::askDownload));
        buttons.addView(barButton(R.drawable.ic_captions, "Subtitles", () -> openTracks(true)));
        buttons.addView(barButton(R.drawable.ic_audio_lines, "Audio", () -> openTracks(false)));
        box.addView(buttons);
        controls.addView(box, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        controls.setVisibility(View.GONE);
        root.addView(controls, new FrameLayout.LayoutParams(-1, -1));
        // Holds the focus while no button has it, so the remote's keys come to the player.
        root.setFocusable(true);
        this.root = root;

        // Audio and subtitles, on the right.
        tracksPanel = new FrameLayout(this);
        tracksPanel.setBackgroundColor(0xF20F0D20);
        tracksPanel.setVisibility(View.GONE);
        choiceList = new RecyclerView(this);
        choiceList.setLayoutManager(new LinearLayoutManager(this));
        choiceList.setItemAnimator(null);
        choiceList.setClipToPadding(false);
        int cp = Ui.dp(this, 24);
        choiceList.setPadding(cp, Ui.dp(this, 32), cp, Ui.dp(this, 32));
        choices = new ListAdapter<>(parent -> {
            TextView t = Ui.text(this, 16, Ui.TEXT, false, 2);
            int p = Ui.dp(this, 14);
            t.setPadding(p, Ui.dp(this, 10), p, Ui.dp(this, 10));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(this, 4);
            t.setLayoutParams(lp);
            return t;
        }, (v, c, p) -> {
            TextView t = (TextView) v;
            t.setText(c.header ? c.label : (c.selected ? "✓  " : "     ") + c.label);
            t.setFocusable(!c.header);
            t.setTextColor(c.header ? Ui.TEXT_DIM : Ui.TEXT);
            t.setTextSize(c.header ? 14 : 16);
            t.setBackground(c.header ? null : Ui.states(this, 0x00000000, Ui.SURFACE_FOCUS, Ui.dp(this, 10)));
        }, (c, p) -> {
            if (c.apply == null) return;
            c.apply.run();
            if (c.kind == 0) closeTracks(); else refreshTracks(p);
        });
        choiceList.setAdapter(choices);
        tracksPanel.addView(choiceList, new FrameLayout.LayoutParams(-1, -1));
        int w = getResources().getDisplayMetrics().widthPixels;
        root.addView(tracksPanel, new FrameLayout.LayoutParams(w * 7 / 20, -1, Gravity.END));

        // Next episode, bottom right.
        nextCard = new LinearLayout(this);
        nextCard.setOrientation(LinearLayout.VERTICAL);
        int np = Ui.dp(this, 20);
        nextCard.setPadding(np, Ui.dp(this, 16), np, Ui.dp(this, 16));
        nextCard.setBackground(Ui.round(0xF2121022, Ui.dp(this, Ui.RADIUS + 4), 0, 0));
        TextView nextHead = Ui.text(this, Ui.SMALL, Ui.TEXT_DIM, true, 1);
        nextHead.setText("NEXT EPISODE");
        nextHead.setLetterSpacing(0.12f);
        nextCard.addView(nextHead);
        nextTitle = Ui.text(this, 18, Ui.FOCUS, true, 2);
        nextTitle.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        nextCard.addView(nextTitle);
        nextCount = Ui.button(this, "", R.drawable.ic_play, true);
        nextCard.addView(nextCount, new LinearLayout.LayoutParams(-2, -2));
        TextView nextHint = Ui.text(this, 13, Ui.TEXT_DIM, false, 1);
        nextHint.setText("OK  play now      Back  keep watching");
        nextHint.setPadding(0, Ui.dp(this, 10), 0, 0);
        nextCard.addView(nextHint);
        nextCard.setVisibility(View.GONE);
        FrameLayout.LayoutParams ncp = new FrameLayout.LayoutParams(Ui.dp(this, 380), -2, Gravity.END | Gravity.BOTTOM);
        ncp.rightMargin = Ui.dp(this, Ui.EDGE);
        ncp.bottomMargin = Ui.dp(this, 150);   // clear of the controls bar
        root.addView(nextCard, ncp);
        setContentView(root);

        sound.setNight(App.prefs().getBoolean("player.night", false));
        sound.setVoice(App.prefs().getBoolean("player.voice", false));
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this) {
            @Override protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(android.content.Context c, boolean floatOut, boolean playbackParams) {
                return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(c)
                    .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{sound})
                    .setEnableAudioTrackPlaybackParams(playbackParams)
                    .build();
            }
        }.setEnableDecoderFallback(true);
        player = new ExoPlayer.Builder(this, renderers)
            .setLoadControl(new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 30000, 2000, 4000)
                .setTargetBufferBytes(24 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build())
            .build();
        player.setVideoSurfaceView(surface);
        player.addListener(listener);
        // Two lines in the system log for measuring on a TV: first picture and sound dropouts.
        player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
            @Override public void onRenderedFirstFrame(EventTime t, Object output, long renderTimeMs) { android.util.Log.i("LitePlayer", "first frame"); }
            @Override public void onAudioUnderrun(EventTime t, int bufferSize, long bufferSizeMs, long elapsedSinceLastFeedMs) {
                android.util.Log.i("LitePlayer", "audio underrun " + elapsedSinceLastFeedMs + " ms");
            }
        });
        String name = request.meta.name;
        titleText.setText(name);
    }

    // ---- Starting ---------------------------------------------------------------------------

    private void prepare() {
        StreamUrl.Playable p = StreamUrl.of(request.stream, Server.address());
        if (p.createUrl == null) { App.io().execute(() -> start(p, subtitleList())); return; }
        Server.ensureRunning(this, () -> {
            if (request.stream.fileIdx >= 0) {
                // The file is known: tell the server about the torrent and start at once; the video request waits for it.
                App.slow().execute(() -> { try { Http.postJson(p.createUrl, p.createBody, 60000); } catch (Exception ignored) { } });
                App.io().execute(() -> start(p, subtitleList()));
                return;
            }
            App.io().execute(() -> {
                StreamUrl.Playable ready = p;
                try {
                    JSONObject res = Http.postJson(p.createUrl, p.createBody, 60000);
                    ready = StreamUrl.withFileIdx(p, Math.max(0, res.optInt("guessedFileIdx", 0)));
                } catch (Exception e) { ready = StreamUrl.withFileIdx(p, 0); }
                start(ready, subtitleList());
            });
        }, () -> status(Server.isLocal() && Server.stremioInstalled()
            ? "Stremio's streaming server didn't start.\nOpen the Stremio app once, then try again."
            : Server.isLocal()
            ? "Stremio's streaming server isn't running.\nInstall Stremio from the Play Store, or set a computer in Settings."
            : "Can't reach the streaming server at " + Server.address() + "\nCheck the computer is on, or change it in Settings."));
    }

    /** Subtitles from the user's subtitle addons, asked all at once (4.5 s in all): a few in the TV's language and English. */
    private List<MediaItem.SubtitleConfiguration> subtitleList() {
        List<MediaItem.SubtitleConfiguration> out = new ArrayList<>();
        String type = request.meta.type, vid = request.videoId;
        List<java.util.concurrent.Future<List<String[]>>> asks = new ArrayList<>();
        List<Addon> asked = new ArrayList<>();
        for (Addon a : Store.addons) {
            if (!a.servesSubtitles(type, vid)) continue;
            asked.add(a);
            asks.add(App.slow().submit(() -> Store.api().subtitles(a, type, vid, 4000)));
        }
        String mine = Locale.getDefault().getISO3Language();
        int mineCount = 0, engCount = 0;
        long until = System.currentTimeMillis() + 4500;
        for (int k = 0; k < asks.size(); k++) {
            List<String[]> list;
            try { list = asks.get(k).get(Math.max(1, until - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS); }
            catch (Exception e) { asks.get(k).cancel(true); continue; }
            for (String[] s : list) {
                boolean isMine = s[1].equalsIgnoreCase(mine), isEng = s[1].equalsIgnoreCase("eng");
                if (isMine && mineCount < 3) mineCount++;
                else if (isEng && engCount < 3 && !isMine) engCount++;
                else continue;
                String mime = s[0].toLowerCase(Locale.US).contains(".vtt") ? MimeTypes.TEXT_VTT : MimeTypes.APPLICATION_SUBRIP;
                out.add(new MediaItem.SubtitleConfiguration.Builder(Uri.parse(s[0])).setMimeType(mime).setLanguage(s[1])
                    .setLabel(asked.get(k).name).build());
            }
        }
        return out;
    }

    private void start(StreamUrl.Playable p, List<MediaItem.SubtitleConfiguration> subs) {
        App.main(() -> {
            if (isFinishing() || player == null) return;
            DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setConnectTimeoutMs(30000).setReadTimeoutMs(30000)
                .setAllowCrossProtocolRedirects(true)
                .setDefaultRequestProperties(p.headers);
            // DefaultDataSource reads files (downloads) as well as links.
            player.setMediaSource(new DefaultMediaSourceFactory(new androidx.media3.datasource.DefaultDataSource.Factory(this, http)).createMediaSource(
                new MediaItem.Builder().setUri(p.url).setSubtitleConfigurations(subs).build()), request.resumeMs);
            player.prepare();
            player.setPlayWhenReady(!stopped);      // never start playing while the app is in the background
        });
    }

    private final Player.Listener listener = new Player.Listener() {
        @Override public void onPlaybackStateChanged(int s) {
            if (s == Player.STATE_BUFFERING) status(started ? "Loading…" : "Starting…");
            else if (s == Player.STATE_READY) {
                hideStatus();
                if (!started) { started = true; savedPos = player.getCurrentPosition(); App.mainDelayed(save, SAVE_EVERY); }
            } else if (s == Player.STATE_ENDED) {
                saveProgress();
                if (nextStream != null && !nextCancelled) { playNext(); return; }
                finish();
            }
        }

        @Override public void onPositionDiscontinuity(Player.PositionInfo a, Player.PositionInfo b, int reason) { scheduleNextCheck(); }

        @Override public void onIsPlayingChanged(boolean playing) {
            scheduleNextCheck();
            if (!playing && started && player.getPlaybackState() == Player.STATE_READY) { saveProgress(); showControls(false); }
        }

        @Override public void onPlayerError(PlaybackException e) {
            status("Couldn't play this source. Press Back and try another one.\n(" + e.getErrorCodeName() + ")");
        }

        @Override public void onTracksChanged(Tracks tracks) {
            boolean hasAudio = false, playableAudio = false;
            for (Tracks.Group g : tracks.getGroups()) {
                if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
                hasAudio = true;
                for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) playableAudio = true;
            }
            if (hasAudio && !playableAudio) status("This source's sound can't play on this TV. Try another source.");
        }

        @Override public void onCues(CueGroup cues) {
            StringBuilder s = new StringBuilder();
            for (Cue c : cues.cues) if (c.text != null) s.append(s.length() > 0 ? "\n" : "").append(c.text);
            subtitles.setText(s);
        }
    };

    private void status(String text) { status.setText(text); status.setVisibility(View.VISIBLE); }
    private void hideStatus() { status.setVisibility(View.GONE); }

    // ---- The bar ----------------------------------------------------------------------------

    private void showControls(boolean autoHide) {
        controls.setVisibility(View.VISIBLE);
        App.cancel(hide);
        if (autoHide && player.isPlaying() && !buttons.hasFocus()) App.mainDelayed(hide, HIDE_AFTER);
        App.cancel(tick);
        tick();
    }

    /** Updates the bar once a second, and only while it's shown. */
    private void tick() {
        if (controls.getVisibility() != View.VISIBLE) return;
        long dur = player.getDuration(), pos = seekTarget != C.TIME_UNSET ? seekTarget : player.getCurrentPosition();
        bar.set(pos, player.getBufferedPosition(), dur == C.TIME_UNSET ? 0 : dur);
        posText.setText(DetailActivity.clock(pos));
        durText.setText(dur == C.TIME_UNSET ? "" : DetailActivity.clock(dur));
        boolean pause = player.getPlayWhenReady();
        if (pause != showingPause) {
            showingPause = pause;
            playButton.setCompoundDrawables(Ui.icon(this, pause ? R.drawable.ic_pause : R.drawable.ic_play, 22, Ui.onFocus(Ui.TEXT)), null, null, null);
            playButton.setContentDescription(pause ? "Pause" : "Play");
        }
        App.mainDelayed(tick, 1000);
    }

    // ---- Audio and subtitles ------------------------------------------------------------------

    private static final class Choice {
        final String label; final boolean header, selected; final Runnable apply;
        /** DELAY: ◀ ▶ change it, OK sets it back to 0. STAY: OK keeps the panel open (on/off switches). */
        int kind;
        static final int DELAY = 1, STAY = 2;
        Choice(String label, boolean header, boolean selected, Runnable apply) { this.label = label; this.header = header; this.selected = selected; this.apply = apply; }
        Choice kind(int k) { kind = k; return this; }
    }

    private void addSound(List<Choice> list) {
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("audio")) return;
        list.add(new Choice("SOUND", true, false, null));
        int d = sound.delayMs();
        list.add(new Choice("Audio delay  " + (d > 0 ? "+" : "") + d + " ms  ◀ ▶", false, false, () -> setDelay(0)).kind(Choice.DELAY));
        list.add(new Choice("Night mode", false, App.prefs().getBoolean("player.night", false), () -> {
            boolean on = !App.prefs().getBoolean("player.night", false);
            App.prefs().edit().putBoolean("player.night", on).apply();
            sound.setNight(on);
        }).kind(Choice.STAY));
        boolean voiceOn = App.prefs().getBoolean("player.voice", false);
        list.add(new Choice(sound.voiceApplies() || !sound.working() ? "Dialogue boost" : "Dialogue boost (5.1 only)", false, voiceOn, () -> {
            boolean on = !App.prefs().getBoolean("player.voice", false);
            App.prefs().edit().putBoolean("player.voice", on).apply();
            sound.setVoice(on);
        }).kind(Choice.STAY));
        if (!sound.working()) list.add(new Choice("This sound goes straight to the TV, so these don't apply", true, false, null));
    }

    private void setDelay(int ms) { sound.setDelayMs(Math.max(-5000, Math.min(5000, ms))); }

    /** Redraws the panel after a change, keeping focus on the same line. */
    private void refreshTracks(int at) {
        openTracks(false);
        choiceList.post(() -> {
            RecyclerView.ViewHolder h = choiceList.findViewHolderForAdapterPosition(at);
            if (h != null) h.itemView.requestFocus();
        });
    }

    /** Audio and subtitles in one panel; focus starts on the chosen audio track, or the chosen subtitles. */
    private void openTracks(boolean subs) {
        if (buttons.hasFocus()) tracksFrom = getCurrentFocus();
        List<Choice> list = new ArrayList<>();
        Tracks tracks = player.getCurrentTracks();
        list.add(new Choice("AUDIO", true, false, null));
        addTracks(list, tracks, C.TRACK_TYPE_AUDIO);
        int from = subs ? list.size() : 0;
        list.add(new Choice("SUBTITLES", true, false, null));
        boolean textOn = false;
        for (Tracks.Group g : tracks.getGroups()) if (g.getType() == C.TRACK_TYPE_TEXT && g.isSelected()) textOn = true;
        list.add(new Choice("Off", false, !textOn, () -> player.setTrackSelectionParameters(player.getTrackSelectionParameters()
            .buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build())));
        addTracks(list, tracks, C.TRACK_TYPE_TEXT);
        addSound(list);
        choices.set(list);
        tracksPanel.setVisibility(View.VISIBLE);
        controls.setVisibility(View.GONE);
        if (from > 0) choiceList.scrollToPosition(from);
        choiceList.post(() -> {
            for (int i = from; i < list.size(); i++) {
                if (!list.get(i).selected) continue;
                RecyclerView.ViewHolder h = choiceList.findViewHolderForAdapterPosition(i);
                if (h != null) { h.itemView.requestFocus(); return; }
            }
            RecyclerView.ViewHolder h = choiceList.findViewHolderForAdapterPosition(from + 1);
            if (h != null) h.itemView.requestFocus();
        });
    }

    private void addTracks(List<Choice> list, Tracks tracks, int type) {
        for (Tracks.Group g : tracks.getGroups()) {
            if (g.getType() != type) continue;
            for (int i = 0; i < g.length; i++) {
                if (!g.isTrackSupported(i)) continue;
                Format f = g.getTrackFormat(i);
                int index = i;
                String name = label(f);
                int same = 0;
                for (Choice c : list) if (c.label.equals(name) || c.label.startsWith(name + "  ")) same++;
                if (same > 0) name = name + "  " + (same + 1);
                list.add(new Choice(name, false, g.isTrackSelected(i), () -> player.setTrackSelectionParameters(
                    player.getTrackSelectionParameters().buildUpon().setTrackTypeDisabled(type, false)
                        .setOverrideForType(new TrackSelectionOverride(g.getMediaTrackGroup(), index)).build())));
            }
        }
    }

    private static String label(Format f) {
        StringBuilder s = new StringBuilder();
        if (f.language != null && !f.language.equals("und")) s.append(new Locale(f.language).getDisplayLanguage(Locale.ENGLISH));
        if (f.label != null) s.append(s.length() > 0 ? " · " : "").append(f.label);
        if (f.channelCount > 0) s.append(s.length() > 0 ? " · " : "").append(f.channelCount == 6 ? "5.1" : f.channelCount == 8 ? "7.1" : f.channelCount + " ch");
        String codec = codecName(f.sampleMimeType);
        if (codec != null) s.append(s.length() > 0 ? " · " : "").append(codec);
        return s.length() == 0 ? "Track" : s.toString();
    }

    /** Sound formats by the names people know; nothing for subtitles. */
    private static String codecName(String mime) {
        if (mime == null) return null;
        switch (mime) {
            case MimeTypes.AUDIO_AAC: case MimeTypes.AUDIO_MP4: return "AAC";
            case MimeTypes.AUDIO_AC3: return "Dolby Digital";
            case MimeTypes.AUDIO_E_AC3: case MimeTypes.AUDIO_E_AC3_JOC: return "Dolby Digital Plus";
            case MimeTypes.AUDIO_TRUEHD: return "Dolby TrueHD";
            case MimeTypes.AUDIO_DTS: case MimeTypes.AUDIO_DTS_HD: case MimeTypes.AUDIO_DTS_EXPRESS: return "DTS";
            case MimeTypes.AUDIO_OPUS: return "Opus";
            case MimeTypes.AUDIO_FLAC: return "FLAC";
            case MimeTypes.AUDIO_MPEG: return "MP3";
            default: return mime.startsWith("audio/") ? mime.substring(6).replace("x-", "").toUpperCase(Locale.US) : null;
        }
    }

    private void closeTracks() {
        tracksPanel.setVisibility(View.GONE);
        if (tracksFrom == null) { root.requestFocus(); return; }
        showControls(false);
        tracksFrom.requestFocus();
        tracksFrom = null;
    }

    // ---- The remote -------------------------------------------------------------------------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (tracksPanel.getVisibility() == View.VISIBLE) {
            if (key == KeyEvent.KEYCODE_BACK) { if (!down) closeTracks(); return true; }
            if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                View f = choiceList.getFocusedChild();
                int at = f == null ? -1 : choiceList.getChildAdapterPosition(f);
                if (at >= 0 && choices.get(at).kind == Choice.DELAY) {
                    if (down) { setDelay(sound.delayMs() + (key == KeyEvent.KEYCODE_DPAD_LEFT ? -50 : 50)); refreshTracks(at); }
                    return true;
                }
            }
            return super.dispatchKeyEvent(e);
        }
        if (nextCard.getVisibility() == View.VISIBLE && controls.getVisibility() != View.VISIBLE) {
            if (key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) { if (!down) playNext(); return true; }
            if (key == KeyEvent.KEYCODE_BACK) { if (!down) cancelNext(); return true; }
        }
        if (buttons.hasFocus() && controls.getVisibility() == View.VISIBLE) {
            switch (key) {
                case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER:
                    return super.dispatchKeyEvent(e);
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (down) { root.requestFocus(); showControls(true); }
                    return true;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    return true;
            }
        }
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE:
                if (down && e.getRepeatCount() == 0) {
                    boolean play = key == KeyEvent.KEYCODE_MEDIA_PLAY || key != KeyEvent.KEYCODE_MEDIA_PAUSE && !player.getPlayWhenReady();
                    player.setPlayWhenReady(play);
                    showControls(true);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT: case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_REWIND: case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                if (!started) return true;
                boolean back = key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_MEDIA_REWIND;
                if (down) {
                    // Held: only the bar moves; the video jumps once, when the button is let go.
                    long from = seekTarget != C.TIME_UNSET ? seekTarget : player.getCurrentPosition();
                    long dur = player.getDuration();
                    long to = from + (back ? -1 : 1) * SeekSpeed.stepMs(e.getRepeatCount());
                    seekTarget = Math.max(0, dur == C.TIME_UNSET ? to : Math.min(dur - 1000, to));
                    showControls(false);
                } else if (seekTarget != C.TIME_UNSET) {
                    player.seekTo(seekTarget);
                    seekTarget = C.TIME_UNSET;
                    showControls(true);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP: case KeyEvent.KEYCODE_DPAD_DOWN:
                // Into the buttons, starting on play/pause (as in Stremio's player on the TV).
                if (down && e.getRepeatCount() == 0) {
                    showControls(false);
                    App.cancel(hide);
                    playButton.requestFocus();
                }
                return true;
            case KeyEvent.KEYCODE_BACK:
                if (down) return true;
                if (controls.getVisibility() == View.VISIBLE && started) { App.cancel(hide); controls.setVisibility(View.GONE); root.requestFocus(); return true; }
                finish();
                return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---- Download -------------------------------------------------------------------------------

    /** A round icon button in the player's bar; white when focused, like the top bar's icons. */
    private TextView barButton(int icon, String what, Runnable action) {
        TextView b = new TextView(this);
        b.setCompoundDrawables(Ui.icon(this, icon, 22, Ui.onFocus(Ui.TEXT)), null, null, null);
        int p = Ui.dp(this, 11);
        b.setPadding(p, p, p, p);
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(Ui.fill(this, 0x00000000, Ui.FOCUS, Ui.PILL));
        b.setContentDescription(what);
        Ui.onOk(b, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 12);
        b.setLayoutParams(lp);
        return b;
    }

    /** Not for a video that is already a download (a file on the TV). */
    private boolean canDownload() { return request.stream.url == null || !request.stream.url.startsWith("file:"); }

    private void askDownload() {
        App.cancel(hide);
        io.github.iamalisufyan.stremioplus.tvnative.data.Download had = Downloads.get().of(request.videoId);
        String label = null;
        for (Video v : request.meta.videos) if (v.id.equals(request.videoId)) label = io.github.iamalisufyan.stremioplus.tvnative.data.Download.episodeLabel(v.season, v.episode);
        final String episode = label;
        java.util.List<String> options = java.util.Arrays.asList(had != null ? "Open Downloads" : "Download this video", "Cancel");
        io.github.iamalisufyan.stremioplus.tvnative.ui.Choice.show(this, had != null ? "Already in Downloads" : "Download", options, -1, i -> {
            if (i == 0 && had != null) startActivity(new android.content.Intent(this, DownloadsActivity.class));
            else if (i == 0) { Downloads.get().add(request.meta, request.videoId, episode, request.stream); status("Downloading. See it in Downloads, at the top of Home."); App.mainDelayed(this::hideStatus, 3000); }
            showControls(true);
        });
    }

    // ---- Next episode -------------------------------------------------------------------------

    /** One check, timed for when the card is due: no timer runs during the rest of the episode. */
    private void scheduleNextCheck() {
        App.cancel(nextCheck);
        if (player == null || !player.isPlaying() || nextCancelled || !"series".equals(request.meta.type)) return;
        long dur = player.getDuration();
        if (dur == C.TIME_UNSET) return;
        long left = dur - player.getCurrentPosition();
        App.mainDelayed(nextCheck, Math.max(500, left - NEXT_AT - 20000));    // sources are looked up 20 s before the card
    }

    private void nextCheck() {
        if (player == null || nextCancelled) return;
        long dur = player.getDuration(), left = dur - player.getCurrentPosition();
        if (!nextAsked && left <= NEXT_AT + 25000) {
            nextAsked = true;
            nextVideo = Sources.after(request.meta, request.videoId);
            if (nextVideo == null) return;
            Video v = nextVideo;
            StreamItem was = request.stream;
            App.io().execute(() -> {
                StreamItem pick = Sources.sameKind(was, Sources.load(Store.api(), Store.addons, "series", v.id));
                App.main(() -> { nextStream = pick; scheduleNextCheck(); });
            });
            return;
        }
        if (nextStream == null) return;
        if (left <= NEXT_AT) showNext(); else App.mainDelayed(nextCheck, Math.max(500, left - NEXT_AT));
    }

    private void showNext() {
        if (nextCard.getVisibility() == View.VISIBLE) return;
        nextTitle.setText("S" + nextVideo.season + " E" + nextVideo.episode + (nextVideo.title == null ? "" : " · " + nextVideo.title));
        countdown = 10;
        nextCard.setVisibility(View.VISIBLE);
        nextTick();
    }

    private void nextTick() {
        if (nextCard.getVisibility() != View.VISIBLE) return;
        if (countdown <= 0) { playNext(); return; }
        nextCount.setText("Playing in " + countdown);
        if (player.isPlaying()) countdown--;      // paused: the countdown waits too
        App.mainDelayed(nextTick, 1000);
    }

    private void cancelNext() {
        nextCancelled = true;
        App.cancel(nextTick);
        nextCard.setVisibility(View.GONE);
    }

    private void playNext() {
        if (nextStream == null || isFinishing()) return;
        App.cancel(nextTick);
        saveProgress();
        Playback.current = new Playback(request.meta, nextVideo.id, nextStream, 0);
        startActivity(new android.content.Intent(this, PlayerActivity.class));
        finish();
    }

    // ---- Progress ---------------------------------------------------------------------------

    private void saveProgress() {
        if (!started || player == null) return;
        long pos = player.getCurrentPosition(), dur = player.getDuration();
        if (dur == C.TIME_UNSET || dur <= 0) return;
        long watched = savedPos < 0 ? 0 : Math.max(0, Math.min(pos - savedPos, SAVE_EVERY * 2));
        if (Math.abs(pos - savedPos) < 1000 && savedPos >= 0) return;     // nothing new
        savedPos = pos;
        Playback r = request;
        long now = System.currentTimeMillis();
        // The screens behind read this right away (resume time, next episode); the account is updated after.
        try {
            LibraryItem known = Store.libraryItem(r.meta.id);
            JSONObject local = Progress.apply(known == null ? null : new JSONObject(known.raw.toString()), r.meta, r.videoId, pos, dur, watched, now);
            Store.library = LibraryItem.replace(Store.library, LibraryItem.parse(local));
        } catch (Exception ignored) { }
        App.io().execute(() -> {
            try {
                JSONObject fresh = Store.api().libraryItem(r.meta.id);
                Store.api().putLibraryItem(Progress.apply(fresh, r.meta, r.videoId, pos, dur, watched, now));
            } catch (Exception ignored) { }
        });
    }

    @Override protected void onStart() {
        super.onStart();
        stopped = false;
    }

    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        if (player != null) player.setPlayWhenReady(false);
        if (started) saveProgress();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        App.cancel(hide); App.cancel(tick); App.cancel(save); App.cancel(nextCheck); App.cancel(nextTick);
        if (player != null) { player.removeListener(listener); player.release(); player = null; }
    }
}
