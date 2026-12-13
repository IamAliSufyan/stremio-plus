package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.text.TextOutput;
import androidx.media3.exoplayer.text.TextRenderer;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.PlayerTools;
import io.github.iamalisufyan.stremioplus.tvnative.data.Progress;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.data.Sources;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamUrl;
import io.github.iamalisufyan.stremioplus.tvnative.data.TrackName;
import io.github.iamalisufyan.stremioplus.tvnative.data.Video;
import io.github.iamalisufyan.stremioplus.tvnative.net.Http;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.ListAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.SeekSpeed;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.TimeBar;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

/**
 * The player. Media3 draws the video straight onto the screen (no copies). The remote works like
 * on most TV apps: OK pauses and plays, Left/Right skip by the configured step (holding goes faster),
 * Up/Down move into the buttons (Left/Right between them, Up back out), Back hides the bar and then leaves.
 * While playing, the only work besides the video is the bar's clock (only when shown) and a
 * progress save every 30 s. Panels, error card and seek badge are built lazily when first needed.
 */
public final class PlayerActivity extends Activity {
    private static final long HIDE_AFTER = 4000, SAVE_EVERY = 30000;
    private static final int PANEL_NONE = 0, PANEL_SUBS = 1, PANEL_AUDIO = 2, PANEL_SOURCES = 3, PANEL_EPISODES = 4, PANEL_PLAYBACK = 5;
    private static final int ERR_SERVER = 1, ERR_PLAYBACK = 2;

    private Playback request;
    private ExoPlayer player;
    private SurfaceView surface;
    private FrameLayout controls, root, labelRow;
    private FrameLayout loader, loaderMark;    // while the video loads: the title's logo over its picture
    private ImageView loaderPicture;
    private boolean loading;
    private TextView status, subtitles, posText, durText, titleText, episodeText, buttonLabel;
    private LinearLayout buttons;
    private TextView playButton;
    private boolean showingPause = true;
    private View tracksFrom;                   // the button that opened a panel, focused again when it closes
    private boolean tracksFromError;
    private TimeBar bar;

    // Lazy-built overlays (created only when first shown).
    private LinearLayout tracksPanel;
    private TextView tracksTitle;
    private ListAdapter<Choice> choices;
    private RecyclerView choiceList;
    private int openPanel = PANEL_NONE;

    private LinearLayout errorCard, errorButtons;
    private TextView errorText;
    private String fatalError;
    private int fatalKind;

    private LinearLayout seekBadge;
    private TextView seekDeltaText, seekTargetText;
    private long seekOrigin = C.TIME_UNSET, seekTarget = C.TIME_UNSET;
    private final Runnable hideSeekBadge = () -> { if (seekBadge != null) seekBadge.setVisibility(View.GONE); };

    private long savedPos = -1;
    private boolean started, stopped;
    private final PlayerSound sound = new PlayerSound();
    private DelayedTextRenderer textRenderer;

    // Aspect ratio & playback speed.
    private int videoW, videoH;
    private float pixelRatio = 1f;
    private int aspectMode = PlayerTools.ASPECT_FIT;
    private float playbackSpeed = 1f;

    // Cached sources for the in-player Sources panel.
    private List<StreamItem> cachedSources;
    private boolean sourcesFetching;

    // Next episode: the card near the end of an episode, its countdown and the source picked for it.
    private LinearLayout nextCard;
    private TextView nextHead, nextTitle, nextPlay;
    private Video nextVideo;
    private StreamItem nextStream;
    private List<StreamItem> nextSources;
    private boolean nextAsked, nextCancelled;
    private int countdown;
    private static final long NEXT_AT = 30000;   // the card shows this long before the end
    private final Runnable nextCheck = this::nextCheck;
    private final Runnable nextTick = this::nextTick;

    private final Runnable hide = () -> { hideControls(); root.requestFocus(); };
    private final Runnable tick = this::tick;
    private final Runnable save = () -> { saveProgress(); App.mainDelayed(this.save, SAVE_EVERY); };
    private final Runnable hideStatusRun = this::hideStatus;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        request = Playback.current;
        if (request == null) { finish(); return; }
        if (request.sources != null && !request.sources.isEmpty()) cachedSources = new ArrayList<>(request.sources);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        buildViews();
        showLoader();
        prepare();
    }

    private void buildViews() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF000000);
        root.setClipChildren(true);
        surface = new SurfaceView(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) applyAspect();
        });

        subtitles = Ui.text(this, 26, 0xFFFFFFFF, true, 4);
        subtitles.setGravity(Gravity.CENTER);
        subtitles.setVisibility(View.GONE);
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        sp.bottomMargin = Ui.dp(this, 48);
        sp.leftMargin = sp.rightMargin = Ui.dp(this, 96);
        root.addView(subtitles, sp);
        applySubtitleStyle();

        status = Ui.text(this, 17, Ui.TEXT, false, 4);
        status.setGravity(Gravity.CENTER);
        int sPad = Ui.dp(this, 24);
        status.setPadding(sPad, Ui.dp(this, 16), sPad, Ui.dp(this, 16));
        status.setBackground(Ui.panel(this, Ui.PANEL, Ui.PANEL_RADIUS));
        FrameLayout.LayoutParams stp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        stp.leftMargin = stp.rightMargin = Ui.dp(this, 120);
        status.setVisibility(View.GONE);
        root.addView(status, stp);

        buildLoader(root, root.indexOfChild(status));

        // The controls: what plays at the top left; at the bottom the time either side of the progress
        // bar, a fixed-height label strip for the focused button, play/pause on the left and the other buttons on the right.
        controls = new FrameLayout(this);
        int edge = Ui.dp(this, Ui.EDGE);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(edge, Ui.dp(this, 24), edge, Ui.dp(this, 48));
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xB3000000, 0x00000000}));
        titleText = Ui.text(this, 20, Ui.FOCUS, true, 1);
        titleText.setText(request.meta.name);
        top.addView(titleText);
        episodeText = Ui.text(this, Ui.BODY, Ui.TEXT, false, 1);
        episodeText.setPadding(0, Ui.dp(this, 4), 0, 0);
        for (Video v : request.meta.videos) if (v.id.equals(request.videoId) && "series".equals(request.meta.type)) episodeText.setText(episodeName(v));
        if (episodeText.length() == 0) episodeText.setVisibility(View.GONE);
        top.addView(episodeText);
        controls.addView(top, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(edge, Ui.dp(this, 64), edge, Ui.dp(this, 30));
        box.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x00000000}));
        LinearLayout timeline = new LinearLayout(this);
        timeline.setGravity(Gravity.CENTER_VERTICAL);
        posText = Ui.text(this, 15, Ui.TEXT, true, 1);
        timeline.addView(posText);
        bar = new TimeBar(this);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, Ui.dp(this, 12), 1);
        bp.leftMargin = bp.rightMargin = Ui.dp(this, 16);
        timeline.addView(bar, bp);
        durText = Ui.text(this, 15, Ui.TEXT, true, 1);
        timeline.addView(durText);
        box.addView(timeline);

        labelRow = new FrameLayout(this);
        LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(-1, Ui.dp(this, 22));
        lrp.topMargin = Ui.dp(this, 8);
        buttonLabel = Ui.text(this, 13, Ui.FOCUS, true, 1);
        buttonLabel.setVisibility(View.INVISIBLE);
        labelRow.addView(buttonLabel, new FrameLayout.LayoutParams(-2, -2, Gravity.START | Gravity.BOTTOM));
        box.addView(labelRow, lrp);

        buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, Ui.dp(this, 4), 0, 0);
        playButton = barButton(R.drawable.ic_pause, "Pause", () -> {
            player.setPlayWhenReady(!player.getPlayWhenReady());
            showControls(true);
        });
        ((LinearLayout.LayoutParams) playButton.getLayoutParams()).leftMargin = 0;
        buttons.addView(playButton);
        buttons.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (Features.on("playerDownload") && canDownload()) buttons.addView(barButton(R.drawable.ic_download, "Download", this::askDownload));
        if (!isNoTitleLocal()) buttons.addView(barButton(R.drawable.ic_server, "Sources", () -> openPanel(PANEL_SOURCES)));
        if ("series".equals(request.meta.type) && !request.meta.videos.isEmpty())
            buttons.addView(barButton(R.drawable.ic_list_video, "Episodes", () -> openPanel(PANEL_EPISODES)));
        buttons.addView(barButton(R.drawable.ic_captions, "Subtitles", () -> openPanel(PANEL_SUBS)));
        buttons.addView(barButton(R.drawable.ic_audio_lines, "Audio", () -> openPanel(PANEL_AUDIO)));
        buttons.addView(barButton(R.drawable.ic_settings, "Playback", () -> openPanel(PANEL_PLAYBACK)));
        box.addView(buttons);
        controls.addView(box, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        controls.setVisibility(View.GONE);
        root.addView(controls, new FrameLayout.LayoutParams(-1, -1));
        // Holds the focus while no button has it, so the remote's keys come to the player.
        root.setFocusable(true);
        this.root = root;

        // Next episode, bottom right.
        nextCard = new LinearLayout(this);
        nextCard.setOrientation(LinearLayout.VERTICAL);
        int np = Ui.dp(this, 20);
        nextCard.setPadding(np, Ui.dp(this, 16), np, Ui.dp(this, 16));
        nextCard.setBackground(Ui.panel(this, Ui.PANEL, Ui.PANEL_RADIUS));
        nextHead = Ui.text(this, Ui.META, Ui.TEXT_DIM, true, 1);
        nextCard.addView(nextHead);
        nextTitle = Ui.text(this, 18, Ui.FOCUS, true, 2);
        nextTitle.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 12));
        nextCard.addView(nextTitle);
        nextPlay = Ui.button(this, "Play now", R.drawable.ic_play, true);
        // Bright while OK presses it: the card needs no focus of its own, unless the controls are up.
        nextPlay.setFocusable(false);
        nextPlayBright(true);
        nextCard.addView(nextPlay, new LinearLayout.LayoutParams(-2, -2));
        TextView nextHint = Ui.text(this, 13, Ui.TEXT_DIM, false, 1);
        nextHint.setText("Press Back to keep watching this one");
        nextHint.setPadding(0, Ui.dp(this, 10), 0, 0);
        nextCard.addView(nextHint);
        nextCard.setVisibility(View.GONE);
        FrameLayout.LayoutParams ncp = new FrameLayout.LayoutParams(Ui.dp(this, 380), -2, Gravity.END | Gravity.BOTTOM);
        ncp.rightMargin = Ui.dp(this, Ui.EDGE);
        ncp.bottomMargin = Ui.dp(this, 168);   // clear of the controls bar
        root.addView(nextCard, ncp);
        setContentView(root);

        sound.setNight(App.prefs().getBoolean("player.night", false));
        sound.setVoice(App.prefs().getBoolean("player.voice", false));
        DefaultRenderersFactory renderers = new DefaultRenderersFactory(this) {
            @Override protected androidx.media3.exoplayer.audio.AudioSink buildAudioSink(Context c, boolean floatOut, boolean playbackParams) {
                return new androidx.media3.exoplayer.audio.DefaultAudioSink.Builder(c)
                    .setAudioProcessors(new androidx.media3.common.audio.AudioProcessor[]{sound})
                    .setEnableAudioTrackPlaybackParams(playbackParams)
                    .build();
            }

            @Override protected void buildTextRenderers(Context context, TextOutput output, Looper outputLooper,
                    int extensionRendererMode, ArrayList<Renderer> out) {
                ArrayList<Renderer> temp = new ArrayList<>();
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, temp);
                for (Renderer r : temp) {
                    if (r instanceof TextRenderer) {
                        DelayedTextRenderer d = new DelayedTextRenderer((TextRenderer) r);
                        textRenderer = d;
                        out.add(d);
                    } else {
                        out.add(r);
                    }
                }
            }
        }.setEnableDecoderFallback(true);
        player = new ExoPlayer.Builder(this, renderers)
            .setLoadControl(new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 30000, 2000, 4000)
                .setTargetBufferBytes(24 * 1024 * 1024)
                .setPrioritizeTimeOverSizeThresholds(false)
                .build())
            .build();
        applyDefaultLanguages();
        player.setVideoSurfaceView(surface);
        player.addListener(listener);
        // Two lines in the system log for measuring on a TV: first picture and sound dropouts.
        player.addAnalyticsListener(new androidx.media3.exoplayer.analytics.AnalyticsListener() {
            @Override public void onRenderedFirstFrame(EventTime t, Object output, long renderTimeMs) { android.util.Log.i("LitePlayer", "first frame"); }
            @Override public void onAudioUnderrun(EventTime t, int bufferSize, long bufferSizeMs, long elapsedSinceLastFeedMs) {
                android.util.Log.i("LitePlayer", "audio underrun " + elapsedSinceLastFeedMs + " ms");
            }
        });
    }

    /** Applies saved default audio/subtitle languages; manual overrides in this video win. */
    private void applyDefaultLanguages() {
        String a = Store.audioLang(), s = Store.subLang();
        if (a.isEmpty() && s.isEmpty()) return;
        TrackSelectionParameters.Builder b = player.getTrackSelectionParameters().buildUpon();
        if (!a.isEmpty()) b.setPreferredAudioLanguage(a);
        if (!s.isEmpty()) b.setPreferredTextLanguage(s);
        player.setTrackSelectionParameters(b.build());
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
        }, () -> showError(ERR_SERVER, Server.isLocal() && Server.stremioInstalled()
            ? "Stremio's streaming server didn't start.\nOpen the Stremio app once, then try again."
            : Server.isLocal()
            ? "Stremio's streaming server isn't running.\nInstall Stremio from the Play Store, or set a computer in Settings."
            : "Can't reach the streaming server at " + Server.address() + "\nCheck the computer is on, or change it in Settings."));
    }

    /** Subtitles from the user's subtitle addons, asked all at once (4.5 s in all): preferred language, TV language and English. */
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
        String pref = PlayerTools.iso3(Store.subLang());
        String mine = Locale.getDefault().getISO3Language();
        int prefCount = 0, mineCount = 0, engCount = 0;
        long until = System.currentTimeMillis() + 4500;
        for (int k = 0; k < asks.size(); k++) {
            List<String[]> list;
            try { list = asks.get(k).get(Math.max(1, until - System.currentTimeMillis()), java.util.concurrent.TimeUnit.MILLISECONDS); }
            catch (Exception e) { asks.get(k).cancel(true); continue; }
            for (String[] s : list) {
                boolean isPref = !pref.isEmpty() && s[1].equalsIgnoreCase(pref);
                boolean isMine = s[1].equalsIgnoreCase(mine);
                boolean isEng = s[1].equalsIgnoreCase("eng");
                if (isPref && prefCount < 3) prefCount++;
                else if (isMine && !isPref && mineCount < 3) mineCount++;
                else if (isEng && !isPref && !isMine && engCount < 3) engCount++;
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
            App.cancel(showLoader);
            if (s == Player.STATE_BUFFERING) App.mainDelayed(showLoader, started ? 300 : 0);      // a short skip doesn't flash the logo
            else if (s == Player.STATE_READY) {
                hideLoader();
                if (noSound && !started) soundMessage(); else if (!started) hideStatus();
                if (!started) {
                    started = true;
                    loaderPicture.setTag(null);             // the video itself is behind the logo from now on
                    loaderPicture.setImageDrawable(null);
                    savedPos = player.getCurrentPosition();
                    App.mainDelayed(save, SAVE_EVERY);
                }
            } else if (s == Player.STATE_ENDED) {
                saveProgress();
                if (Store.removeWatched()) {
                    String vid = request.videoId;
                    App.io().execute(() -> Downloads.get().removeIfWatched(vid));
                }
                if (Store.autoNext() && nextStream != null && !nextCancelled) { playNext(); return; }
                finish();
            }
        }

        @Override public void onVideoSizeChanged(VideoSize size) {
            videoW = size.width;
            videoH = size.height;
            pixelRatio = size.pixelWidthHeightRatio > 0 ? size.pixelWidthHeightRatio : 1f;
            applyAspect();
        }

        @Override public void onPositionDiscontinuity(Player.PositionInfo a, Player.PositionInfo b, int reason) { scheduleNextCheck(); }

        @Override public void onIsPlayingChanged(boolean playing) {
            scheduleNextCheck();
            if (!playing && started && player.getPlaybackState() == Player.STATE_READY) { saveProgress(); showControls(false); }
        }

        @Override public void onPlayerError(PlaybackException e) {
            showError(ERR_PLAYBACK, "Couldn't play this source.\n(" + e.getErrorCodeName() + ")");
        }

        @Override public void onTracksChanged(Tracks tracks) {
            boolean hasAudio = false, playableAudio = false;
            for (Tracks.Group g : tracks.getGroups()) {
                if (g.getType() != C.TRACK_TYPE_AUDIO) continue;
                hasAudio = true;
                for (int i = 0; i < g.length; i++) if (g.isTrackSupported(i)) playableAudio = true;
            }
            noSound = hasAudio && !playableAudio;
            if (noSound && started) soundMessage();
        }

        @Override public void onCues(CueGroup cues) {
            StringBuilder s = new StringBuilder();
            for (Cue c : cues.cues) if (c.text != null) s.append(s.length() > 0 ? "\n" : "").append(c.text);
            subtitles.setText(s);
            subtitles.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
        }
    };

    /** The source has sound, but none this TV can play. */
    private boolean noSound;

    private void soundMessage() {
        status("This source's sound can't play on this TV. Try another source.");
        App.cancel(hideStatusRun);
        App.mainDelayed(hideStatusRun, 8000);
    }

    private void status(String text) {
        if (fatalError != null) return;
        status.setText(text);
        status.setVisibility(View.VISIBLE);
        hideLoader();
    }

    private void hideStatus() {
        App.cancel(hideStatusRun);
        status.setVisibility(View.GONE);
        if (fatalError == null) showLoader();
    }

    // ---- Fatal error card (built lazily) ------------------------------------------------------

    private void showError(int kind, String text) {
        fatalKind = kind;
        fatalError = text;
        App.cancel(hide); App.cancel(tick); App.cancel(nextCheck); App.cancel(nextTick); App.cancel(hideStatusRun);
        hideLoader();
        hideControls();
        status.setVisibility(View.GONE);
        nextCard.setVisibility(View.GONE);
        if (tracksPanel != null && tracksPanel.getVisibility() == View.VISIBLE) { tracksFrom = null; tracksFromError = false; closeTracks(); }
        if (errorCard == null) {
            errorCard = new LinearLayout(this);
            errorCard.setOrientation(LinearLayout.VERTICAL);
            errorCard.setGravity(Gravity.CENTER_HORIZONTAL);
            int p = Ui.dp(this, 28);
            errorCard.setPadding(p, p, p, p);
            errorCard.setBackground(Ui.panel(this, Ui.PANEL, Ui.PANEL_RADIUS));

            ImageView icon = new ImageView(this);
            icon.setImageDrawable(Ui.icon(this, R.drawable.ic_triangle_alert, 36, 0xFFF59E0B));
            errorCard.addView(icon, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

            errorText = Ui.text(this, 17, Ui.FOCUS, false, 6);
            errorText.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-1, -2);
            tp.topMargin = Ui.dp(this, 14);
            tp.bottomMargin = Ui.dp(this, 22);
            errorCard.addView(errorText, tp);

            errorButtons = new LinearLayout(this);
            errorButtons.setGravity(Gravity.CENTER);
            errorCard.addView(errorButtons, new LinearLayout.LayoutParams(-2, -2));

            FrameLayout.LayoutParams ep = new FrameLayout.LayoutParams(Ui.dp(this, 520), -2, Gravity.CENTER);
            root.addView(errorCard, ep);
        }
        errorText.setText(text);
        errorButtons.removeAllViews();
        boolean canSwitch = !isNoTitleLocal();
        if (kind == ERR_SERVER) {
            addErrorButton("Open Settings", R.drawable.ic_settings, true, () -> startActivity(new Intent(this, SettingsActivity.class)));
            if (canSwitch) addErrorButton("Choose another source", R.drawable.ic_server, false, this::openSourcesFromError);
            addErrorButton("Back", 0, false, this::finish);
        } else {
            if (canSwitch) addErrorButton("Choose another source", R.drawable.ic_server, true, this::openSourcesFromError);
            addErrorButton("Back", 0, !canSwitch, this::finish);
        }
        errorCard.setVisibility(View.VISIBLE);
        if (errorButtons.getChildCount() > 0) errorButtons.getChildAt(0).requestFocus();
    }

    private void addErrorButton(String label, int iconRes, boolean primary, Runnable action) {
        TextView b = Ui.button(this, label, iconRes, primary);
        Ui.onOk(b, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        if (errorButtons.getChildCount() > 0) lp.leftMargin = Ui.dp(this, 12);
        errorButtons.addView(b, lp);
    }

    private void openSourcesFromError() {
        if (errorCard != null) errorCard.setVisibility(View.GONE);
        tracksFromError = true;
        openPanel(PANEL_SOURCES);
    }

    private boolean isErrorShowing() { return errorCard != null && errorCard.getVisibility() == View.VISIBLE; }

    // ---- Seek badge (built lazily) ------------------------------------------------------------

    private void showSeekBadge(long deltaMs, long targetMs, boolean back) {
        if (seekBadge == null) {
            seekBadge = new LinearLayout(this);
            seekBadge.setOrientation(LinearLayout.VERTICAL);
            seekBadge.setGravity(Gravity.CENTER_HORIZONTAL);
            seekBadge.setPadding(Ui.dp(this, 22), Ui.dp(this, 14), Ui.dp(this, 22), Ui.dp(this, 14));
            seekBadge.setBackground(Ui.panel(this, 0xCC16142B, Ui.PANEL_RADIUS));
            seekDeltaText = Ui.text(this, 22, Ui.FOCUS, true, 1);
            seekBadge.addView(seekDeltaText);
            seekTargetText = Ui.text(this, 14, Ui.TEXT_DIM, false, 1);
            seekTargetText.setPadding(0, Ui.dp(this, 2), 0, 0);
            seekBadge.addView(seekTargetText);
            root.addView(seekBadge, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        }
        App.cancel(hideSeekBadge);
        seekBadge.animate().cancel();
        seekBadge.setAlpha(1f);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) seekBadge.getLayoutParams();
        int edge = Ui.dp(this, 64);
        lp.gravity = Gravity.CENTER_VERTICAL | (back ? Gravity.START : Gravity.END);
        lp.leftMargin = back ? edge : 0;
        lp.rightMargin = back ? 0 : edge;
        seekBadge.setLayoutParams(lp);
        seekDeltaText.setText(PlayerTools.seekDelta(deltaMs));
        seekTargetText.setText(PlayerTools.clock(targetMs));
        seekBadge.setVisibility(View.VISIBLE);
    }

    private void fadeSeekBadge() {
        if (seekBadge == null || seekBadge.getVisibility() != View.VISIBLE) return;
        App.cancel(hideSeekBadge);
        if (!Ui.animationsOn()) { App.mainDelayed(hideSeekBadge, 800); return; }
        seekBadge.animate().cancel();
        seekBadge.animate().alpha(0f).setStartDelay(550).setDuration(250)
            .withEndAction(() -> { if (seekBadge != null) seekBadge.setVisibility(View.GONE); }).start();
    }

    // ---- Aspect ratio & subtitle style --------------------------------------------------------

    private void applyAspect() {
        if (surface == null || root == null) return;
        int cw = root.getWidth(), ch = root.getHeight();
        if (cw <= 0 || ch <= 0) return;
        int[] sz = PlayerTools.aspectSize(cw, ch, videoW, videoH, pixelRatio, aspectMode);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surface.getLayoutParams();
        if (lp.width == sz[0] && lp.height == sz[1]) return;
        lp.width = sz[0];
        lp.height = sz[1];
        surface.setLayoutParams(lp);
    }

    private void applySubtitleStyle() {
        String sizePref = App.prefs().getString("player.subSize", "medium");
        String bgPref = App.prefs().getString("player.subBg", PlayerTools.SUB_BG_NONE);
        subtitles.setTextSize(TypedValue.COMPLEX_UNIT_SP, PlayerTools.subSizeSp(sizePref));
        if (PlayerTools.subBgOn(bgPref)) {
            subtitles.setBackground(Ui.round(0xB3000000, Ui.dp(this, 6), 0, 0));
            subtitles.setPadding(Ui.dp(this, 16), Ui.dp(this, 6), Ui.dp(this, 16), Ui.dp(this, 6));
            subtitles.setShadowLayer(0, 0, 0, 0);
        } else {
            subtitles.setBackground(null);
            subtitles.setPadding(0, 0, 0, 0);
            subtitles.setShadowLayer(6, 0, 2, 0xFF000000);
        }
    }

    // ---- While the video loads ----------------------------------------------------------------

    /** As in Stremio's player: the title's logo slowly pulsing, over its dimmed picture until the video first starts. */
    private void buildLoader(FrameLayout root, int at) {
        loader = new FrameLayout(this);
        loader.setVisibility(View.GONE);
        loaderPicture = new ImageView(this);
        loaderPicture.setScaleType(ImageView.ScaleType.CENTER_CROP);
        loaderPicture.setAlpha(0.35f);
        loader.addView(loaderPicture, new FrameLayout.LayoutParams(-1, -1));
        loaderMark = new FrameLayout(this);
        // The title's name until its logo comes, or when it has none.
        TextView name = Ui.text(this, Ui.HERO, Ui.FOCUS, true, 2);
        name.setText(request.meta.name);
        name.setGravity(Gravity.CENTER);
        name.setShadowLayer(8, 0, 2, 0x99000000);
        loaderMark.addView(name, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        ImageView logo = new ImageView(this);
        logo.setAdjustViewBounds(true);
        logo.setMaxWidth(Ui.dp(this, 380));
        logo.setMaxHeight(Ui.dp(this, 140));
        loaderMark.addView(logo, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        loader.addView(loaderMark, new FrameLayout.LayoutParams(Ui.dp(this, 560), -2, Gravity.CENTER));
        root.addView(loader, at, new FrameLayout.LayoutParams(-1, -1));
        // The same sizes as on the title page, so both are usually in memory already.
        Images.load(logo, request.meta.logoImage(), Ui.dp(this, 380), ok -> name.setVisibility(ok ? View.INVISIBLE : View.VISIBLE), true);
        if (Store.backdropsOn())
            Images.load(loaderPicture, request.meta.wideImage(), getResources().getDisplayMetrics().widthPixels / 2, null, true);
    }

    private final Runnable showLoader = this::showLoader;

    /** Shows the logo if the player is waiting for the video and no message is up. */
    private void showLoader() {
        if (loading || player == null || fatalError != null || status.getVisibility() == View.VISIBLE) return;
        int s = player.getPlaybackState();
        if (s != Player.STATE_BUFFERING && (started || s != Player.STATE_IDLE)) return;
        loading = true;
        loader.setVisibility(View.VISIBLE);
        Skeleton.show(loaderMark, true);
        titleText.setVisibility(View.GONE);       // the logo says it already
    }

    private void hideLoader() {
        App.cancel(showLoader);
        if (!loading) return;
        loading = false;
        loader.setVisibility(View.GONE);
        Skeleton.show(loaderMark, false);
        titleText.setVisibility(View.VISIBLE);
    }

    private static String episodeName(Video v) {
        return "S" + v.season + " E" + v.episode + (v.title == null ? "" : " · " + v.title);
    }

    // ---- The bar ----------------------------------------------------------------------------

    private void hideControls() {
        controls.setVisibility(View.GONE);
        buttonLabel.setVisibility(View.INVISIBLE);
        subtitles.setTranslationY(0);
        nextPlayBright(true);
    }

    private void nextPlayBright(boolean on) {
        nextPlay.setBackground(Ui.round(on ? Ui.FOCUS : Ui.BUTTON, Ui.dp(this, Ui.PILL), 0, 0));
        nextPlay.setTextColor(on ? Ui.ON_FOCUS : Ui.FOCUS);
        nextPlay.setCompoundDrawablesRelative(Ui.icon(this, R.drawable.ic_play, 22, on ? Ui.ON_FOCUS : Ui.FOCUS), null, null, null);
    }

    private void showControls(boolean autoHide) {
        if (fatalError != null) return;
        controls.setVisibility(View.VISIBLE);
        subtitles.setTranslationY(-Ui.dp(this, 88));      // clear of the progress bar and button labels
        nextPlayBright(false);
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
        posText.setText(PlayerTools.clock(pos));
        durText.setText(dur == C.TIME_UNSET ? "" : PlayerTools.remaining(pos, dur));
        boolean pause = player.getPlayWhenReady();
        if (pause != showingPause) {
            showingPause = pause;
            playButton.setCompoundDrawables(Ui.icon(this, pause ? R.drawable.ic_pause : R.drawable.ic_play, 22, Ui.onFocus(Ui.TEXT)), null, null, null);
            playButton.setContentDescription(pause ? "Pause" : "Play");
            if (playButton.isFocused()) showButtonLabel(playButton);
        }
        App.mainDelayed(tick, 1000);
    }

    /** Positions the fixed label strip directly above the focused button without moving any neighbours. */
    private void showButtonLabel(View b) {
        if (b == null || b.getContentDescription() == null) { buttonLabel.setVisibility(View.INVISIBLE); return; }
        String text = b.getContentDescription().toString();
        buttonLabel.setText(text);
        buttonLabel.setVisibility(View.VISIBLE);
        int rowW = labelRow.getWidth();
        if (rowW <= 0) { labelRow.post(() -> showButtonLabel(b)); return; }
        float w = buttonLabel.getPaint().measureText(text);
        float cx = b.getLeft() + b.getWidth() / 2f;
        float tx = Math.max(0f, Math.min(rowW - w, cx - w / 2f));
        buttonLabel.setTranslationX(tx);
    }

    // ---- Slide-over panels (Audio, Subtitles, Sources, Episodes, Playback) --------------------

    private static final class Choice {
        static final int TRACK = 0, STAY = 1, STEP = 2, SWITCH = 3;
        final String label;
        final boolean header, selected;
        final Runnable apply;
        String value, sub;
        int kind;
        boolean switchOn, disabled;
        IntConsumer step;

        Choice(String label, boolean header, boolean selected, Runnable apply) {
            this.label = label; this.header = header; this.selected = selected; this.apply = apply;
        }
        Choice kind(int k) { kind = k; return this; }
        Choice value(String v) { value = v; return this; }
        Choice sub(String s) { sub = s; return this; }
        Choice step(IntConsumer fn) { step = fn; return this; }
        Choice switchState(boolean on) { kind = SWITCH; switchOn = on; return this; }
        Choice disabled(boolean d) { disabled = d; return this; }
    }

    /** Builds the shared panel lazily on first open so nothing extra is allocated during playback. */
    private void ensureTracksPanel() {
        if (tracksPanel != null) return;
        int edge = Ui.dp(this, Ui.EDGE);
        tracksPanel = new LinearLayout(this);
        tracksPanel.setOrientation(LinearLayout.VERTICAL);
        int pp = Ui.dp(this, 20);
        tracksPanel.setPadding(pp, pp, pp, pp);
        tracksPanel.setBackground(Ui.panel(this, Ui.PANEL, Ui.PANEL_RADIUS));
        tracksPanel.setVisibility(View.GONE);
        tracksTitle = Ui.text(this, Ui.TITLE - 4, Ui.FOCUS, true, 1);
        tracksTitle.setPadding(Ui.dp(this, 12), 0, 0, Ui.dp(this, 12));
        tracksPanel.addView(tracksTitle);
        choiceList = new RecyclerView(this);
        choiceList.setLayoutManager(new LinearLayoutManager(this));
        choiceList.setItemAnimator(null);
        choices = new ListAdapter<>(parent -> choiceRow(), (v, c, p) -> bindChoice((LinearLayout) v, c), (c, p) -> {
            if (c.disabled || c.apply == null) return;
            c.apply.run();
            if (c.kind == Choice.TRACK) closeTracks(); else fillPanel(p);
        });
        choiceList.setAdapter(choices);
        tracksPanel.addView(choiceList, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(Ui.dp(this, 440), -2, Gravity.END | Gravity.BOTTOM);
        tp.setMargins(0, edge, edge, edge);
        root.addView(tracksPanel, tp);
    }

    private void openPanel(int which) {
        ensureTracksPanel();
        if (buttons.hasFocus()) tracksFrom = getCurrentFocus();
        openPanel = which;
        switch (which) {
            case PANEL_SUBS: tracksTitle.setText("Subtitles"); break;
            case PANEL_AUDIO: tracksTitle.setText("Audio"); break;
            case PANEL_SOURCES: tracksTitle.setText("Sources"); break;
            case PANEL_EPISODES:
                int s = PlayerTools.currentSeason(request.meta, request.videoId);
                tracksTitle.setText(s == 0 ? "Specials" : "Season " + s);
                break;
            case PANEL_PLAYBACK: tracksTitle.setText("Playback"); break;
        }
        tracksPanel.setVisibility(View.VISIBLE);
        App.cancel(hide);
        hideControls();
        subtitlesBeside(Ui.dp(this, 440));
        fillPanel(-1);
    }

    private void fillPanel(int focusAt) {
        List<Choice> list = new ArrayList<>();
        switch (openPanel) {
            case PANEL_SUBS: fillSubtitles(list); break;
            case PANEL_AUDIO: fillAudio(list); break;
            case PANEL_SOURCES: fillSources(list); break;
            case PANEL_EPISODES: fillEpisodes(list); break;
            case PANEL_PLAYBACK: fillPlayback(list); break;
        }
        choices.set(list);
        int at = focusAt;
        for (int i = 0; at < 0 && i < list.size(); i++) if (list.get(i).selected && !list.get(i).disabled) at = i;
        if (at < 0) {
            for (int i = 0; i < list.size(); i++) if (!list.get(i).header && !list.get(i).disabled) { at = i; break; }
        }
        int focus = Math.max(0, at);
        if (list.isEmpty()) return;
        choiceList.scrollToPosition(Math.max(0, focus - 2));
        choiceList.post(() -> {
            RecyclerView.ViewHolder h = choiceList.findViewHolderForAdapterPosition(focus);
            if (h != null) h.itemView.requestFocus();
        });
    }

    private void fillSubtitles(List<Choice> list) {
        Tracks tracks = player.getCurrentTracks();
        boolean textOn = false;
        for (Tracks.Group g : tracks.getGroups()) if (g.getType() == C.TRACK_TYPE_TEXT && g.isSelected()) textOn = true;
        list.add(new Choice("Off", false, !textOn, () -> player.setTrackSelectionParameters(player.getTrackSelectionParameters()
            .buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build())));
        addTracks(list, tracks, C.TRACK_TYPE_TEXT);
        if (list.size() == 1) list.add(new Choice("This video has no subtitles", true, false, null));

        list.add(new Choice("Subtitle settings", true, false, null));
        if (textOn && textRenderer != null) {
            list.add(new Choice("Subtitle delay", false, false, () -> textRenderer.setDelayMs(0))
                .kind(Choice.STEP)
                .value(PlayerTools.delayLabel(textRenderer.delayMs()))
                .sub("◀ ▶ ±250 ms · OK reset")
                .step(dir -> textRenderer.stepDelay(dir)));
        }
        String sizePref = App.prefs().getString("player.subSize", "medium");
        list.add(new Choice("Text size", false, false, () -> setSubSize(PlayerTools.stepSubSize(sizePref, 1)))
            .kind(Choice.STEP)
            .value("‹  " + PlayerTools.subSizeLabel(sizePref) + "  ›")
            .step(dir -> setSubSize(PlayerTools.stepSubSize(sizePref, dir))));
        String bgPref = App.prefs().getString("player.subBg", PlayerTools.SUB_BG_NONE);
        list.add(new Choice("Background", false, false, () -> setSubBg(PlayerTools.toggleSubBg(bgPref)))
            .kind(Choice.STEP)
            .value("‹  " + PlayerTools.subBgLabel(bgPref) + "  ›")
            .step(dir -> setSubBg(PlayerTools.toggleSubBg(bgPref))));
    }

    private void setSubSize(String pref) {
        App.prefs().edit().putString("player.subSize", pref).apply();
        applySubtitleStyle();
    }

    private void setSubBg(String pref) {
        App.prefs().edit().putString("player.subBg", pref).apply();
        applySubtitleStyle();
    }

    private void fillAudio(List<Choice> list) {
        Tracks tracks = player.getCurrentTracks();
        addTracks(list, tracks, C.TRACK_TYPE_AUDIO);
        if (noSound) list.add(new Choice("This source's sound can't play on this TV", true, false, null));
        addSound(list);
    }

    private void addSound(List<Choice> list) {
        if (noSound || !Features.on("audio")) return;
        boolean working = sound.working();
        list.add(new Choice("Sound settings", true, false, null));
        list.add(new Choice("Audio delay", false, false, () -> setDelay(0))
            .kind(Choice.STEP)
            .value(PlayerTools.delayLabel(sound.delayMs()))
            .sub("◀ ▶ ±50 ms · OK reset")
            .step(dir -> setDelay(sound.delayMs() + (dir < 0 ? -50 : 50)))
            .disabled(!working));
        boolean nightOn = App.prefs().getBoolean("player.night", false);
        list.add(new Choice("Night mode", false, false, () -> {
            boolean on = !App.prefs().getBoolean("player.night", false);
            App.prefs().edit().putBoolean("player.night", on).apply();
            sound.setNight(on);
        }).switchState(working && nightOn).disabled(!working));
        boolean voiceOn = App.prefs().getBoolean("player.voice", false);
        list.add(new Choice(sound.voiceApplies() || !working ? "Dialogue boost" : "Dialogue boost (5.1 only)", false, false, () -> {
            boolean on = !App.prefs().getBoolean("player.voice", false);
            App.prefs().edit().putBoolean("player.voice", on).apply();
            sound.setVoice(on);
        }).switchState(working && voiceOn).disabled(!working));
        if (!working) list.add(new Choice("This sound goes straight to the TV, so these don't apply", true, false, null));
    }

    private void setDelay(int ms) { sound.setDelayMs(Math.max(-5000, Math.min(5000, ms))); }

    private void fillSources(List<Choice> list) {
        if (cachedSources == null && !sourcesFetching) {
            sourcesFetching = true;
            String type = request.meta.type, vid = request.videoId;
            App.io().execute(() -> {
                List<StreamItem> loaded = Sources.load(Store.api(), Store.addons, type, vid);
                App.main(() -> {
                    sourcesFetching = false;
                    cachedSources = loaded;
                    if (!isFinishing() && openPanel == PANEL_SOURCES && tracksPanel != null && tracksPanel.getVisibility() == View.VISIBLE)
                        fillPanel(-1);
                });
            });
        }
        if (cachedSources == null) {
            list.add(new Choice("Finding sources…", true, false, null));
            return;
        }
        if (cachedSources.isEmpty()) {
            list.add(new Choice("No other sources found", true, false, null));
            return;
        }
        for (StreamItem s : cachedSources) {
            boolean cur = PlayerTools.sameStream(s, request.stream);
            list.add(new Choice(PlayerTools.sourceTitle(s), false, cur, () -> switchSource(s))
                .sub(PlayerTools.sourceSubtitle(s)));
        }
    }

    private void switchSource(StreamItem picked) {
        if (PlayerTools.sameStream(picked, request.stream) && fatalError == null) return;
        long pos = started && player != null ? Math.max(0, player.getCurrentPosition()) : request.resumeMs;
        saveProgress();
        Playback.current = new Playback(request.meta, request.videoId, picked, pos, cachedSources);
        startActivity(new Intent(this, PlayerActivity.class));
        finish();
    }

    private void fillEpisodes(List<Choice> list) {
        List<Video> eps = PlayerTools.seasonEpisodes(request.meta, request.videoId);
        if (eps.isEmpty()) {
            list.add(new Choice("No episodes available", true, false, null));
            return;
        }
        for (Video v : eps) {
            boolean cur = v.id.equals(request.videoId);
            String label = "E" + v.episode + (v.title == null || v.title.isEmpty() ? "" : " · " + v.title);
            String date = Sources.formatDate(v.released);
            list.add(new Choice(label, false, cur, () -> {
                if (!cur) switchEpisode(v);
            }).sub(date));
        }
    }

    /** Switches to a chosen episode through the same path as Next episode. */
    private void switchEpisode(Video ep) {
        Download dl = Downloads.get().of(ep.id);
        if (dl != null && Download.DONE.equals(dl.status)) {
            launchEpisode(ep, Downloads.source(dl), null);
            return;
        }
        status("Finding source for " + episodeName(ep) + "…");
        StreamItem was = request.stream;
        App.io().execute(() -> {
            List<StreamItem> loaded = Sources.load(Store.api(), Store.addons, "series", ep.id);
            StreamItem pick = Sources.sameKind(was, loaded);
            App.main(() -> {
                if (isFinishing()) return;
                if (pick == null) {
                    status("No source found for " + episodeName(ep) + ".");
                    App.cancel(hideStatusRun);
                    App.mainDelayed(hideStatusRun, 4000);
                    return;
                }
                launchEpisode(ep, pick, loaded);
            });
        });
    }

    private void fillPlayback(List<Choice> list) {
        list.add(new Choice("Aspect ratio", true, false, null));
        for (int i = 0; i < PlayerTools.ASPECT_LABELS.length; i++) {
            final int mode = i;
            list.add(new Choice(PlayerTools.ASPECT_LABELS[i], false, aspectMode == mode, () -> {
                aspectMode = mode;
                applyAspect();
            }).kind(Choice.STAY));
        }
        list.add(new Choice("Speed", true, false, null));
        for (int i = 0; i < PlayerTools.SPEEDS.length; i++) {
            final float spd = PlayerTools.SPEEDS[i];
            boolean cur = Math.abs(playbackSpeed - spd) < 0.01f;
            list.add(new Choice(PlayerTools.SPEED_LABELS[i], false, cur, () -> {
                playbackSpeed = spd;
                sound.setSpeed(spd);
                if (player != null) player.setPlaybackSpeed(spd);
            }).kind(Choice.STAY));
        }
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

    /** A line of the panel: white with dark text when focused, check for tracks, value for steppers, pill switch for toggles. */
    private LinearLayout choiceRow() {
        LinearLayout row = new LinearLayout(this);
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 14), Ui.dp(this, 10));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setDuplicateParentStateEnabled(true);
        TextView label = Ui.text(this, 17, Ui.FOCUS, false, 2);
        label.setCompoundDrawablePadding(Ui.dp(this, 12));
        label.setGravity(Gravity.CENTER_VERTICAL);
        label.setDuplicateParentStateEnabled(true);
        left.addView(label);
        TextView sub = Ui.text(this, 12, Ui.TEXT_DIM, false, 1);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        sub.setDuplicateParentStateEnabled(true);
        sub.setTextColor(new ColorStateList(new int[][]{{android.R.attr.state_focused}, {}}, new int[]{0x99000000, Ui.TEXT_DIM}));
        sub.setVisibility(View.GONE);
        left.addView(sub);
        row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));

        TextView value = Ui.text(this, 16, Ui.FOCUS, false, 1);
        value.setDuplicateParentStateEnabled(true);
        value.setTextColor(Ui.onFocus(Ui.FOCUS));
        value.setPadding(Ui.dp(this, 8), 0, 0, 0);
        row.addView(value);

        PillSwitch sw = new PillSwitch(this);
        sw.setDuplicateParentStateEnabled(true);
        sw.setVisibility(View.GONE);
        LinearLayout.LayoutParams swp = new LinearLayout.LayoutParams(-2, -2);
        swp.leftMargin = Ui.dp(this, 12);
        row.addView(sw, swp);
        return row;
    }

    private void bindChoice(LinearLayout row, Choice c) {
        LinearLayout left = (LinearLayout) row.getChildAt(0);
        TextView label = (TextView) left.getChildAt(0);
        TextView sub = (TextView) left.getChildAt(1);
        TextView value = (TextView) row.getChildAt(1);
        PillSwitch sw = (PillSwitch) row.getChildAt(2);

        boolean interactive = !c.header && !c.disabled;
        row.setFocusable(interactive);
        row.setClickable(interactive);
        row.setAlpha(c.disabled ? 0.4f : 1f);
        row.setBackground(interactive ? Ui.fill(this, 0x00000000, Ui.FOCUS, Ui.RADIUS) : null);

        label.setText(c.label);
        label.setTextSize(c.header ? Ui.META : 17);
        label.setTypeface(Ui.font(c.header || c.selected));
        label.setTextColor(c.header ? ColorStateList.valueOf(Ui.TEXT_DIM) : Ui.onFocus(Ui.FOCUS));

        boolean showCheckSlot = !c.header && (c.kind == Choice.TRACK || c.kind == Choice.STAY);
        label.setCompoundDrawablesRelative(showCheckSlot
            ? Ui.icon(this, R.drawable.ic_check, 18, c.selected ? Ui.onFocus(Ui.FOCUS) : ColorStateList.valueOf(0))
            : null, null, null, null);

        boolean hasSub = c.sub != null && !c.sub.isEmpty();
        sub.setVisibility(hasSub ? View.VISIBLE : View.GONE);
        if (hasSub) {
            sub.setText(c.sub);
            sub.setPadding(showCheckSlot ? Ui.dp(this, 30) : 0, Ui.dp(this, 2), 0, 0);
        }

        boolean showValue = c.value != null && !c.value.isEmpty();
        value.setVisibility(showValue ? View.VISIBLE : View.GONE);
        if (showValue) value.setText(c.value);

        sw.setVisibility(c.kind == Choice.SWITCH ? View.VISIBLE : View.GONE);
        if (c.kind == Choice.SWITCH) sw.setOn(c.switchOn);
    }

    private static String label(Format f) { return TrackName.of(f.language, f.label, f.channelCount, codecName(f.sampleMimeType)); }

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

    /** Keeps the subtitles clear of an open panel this wide (0: none) on the right. */
    private void subtitlesBeside(int panel) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) subtitles.getLayoutParams();
        lp.leftMargin = Ui.dp(this, panel > 0 ? Ui.EDGE : 96);
        lp.rightMargin = panel > 0 ? panel + Ui.dp(this, Ui.EDGE * 2) : lp.leftMargin;
        subtitles.setLayoutParams(lp);
    }

    private void closeTracks() {
        if (tracksPanel != null) tracksPanel.setVisibility(View.GONE);
        openPanel = PANEL_NONE;
        subtitlesBeside(0);
        if (tracksFromError) {
            tracksFromError = false;
            if (errorCard != null && fatalError != null) {
                errorCard.setVisibility(View.VISIBLE);
                if (errorButtons != null && errorButtons.getChildCount() > 0) errorButtons.getChildAt(0).requestFocus();
                return;
            }
        }
        if (tracksFrom == null) { root.requestFocus(); return; }
        showControls(false);
        tracksFrom.requestFocus();
        tracksFrom = null;
    }

    /** Settings-style pill switch; adapts its off track when the row turns white on focus. */
    private static final class PillSwitch extends View {
        private boolean on;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        PillSwitch(Context c) {
            super(c);
            setMinimumWidth(Ui.dp(c, 44));
            setMinimumHeight(Ui.dp(c, 24));
        }

        void setOn(boolean v) { on = v; invalidate(); }

        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }

        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(getSuggestedMinimumWidth(), getSuggestedMinimumHeight()); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), k = h / 2f - Ui.dp(getContext(), 3);
            boolean focused = false;                      // the row has the focus; its state is copied here
            for (int s : getDrawableState()) if (s == android.R.attr.state_focused) focused = true;
            r.set(0, 0, w, h);
            paint.setColor(on ? Ui.ACCENT : (focused ? 0x40000000 : 0x40FFFFFF));
            c.drawRoundRect(r, h / 2f, h / 2f, paint);
            paint.setColor(0xFFFFFFFF);
            c.drawCircle(on ? w - h / 2f : h / 2f, h / 2f, k, paint);
        }
    }

    // ---- The remote -------------------------------------------------------------------------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (tracksPanel != null && tracksPanel.getVisibility() == View.VISIBLE) {
            if (key == KeyEvent.KEYCODE_BACK) { if (!down) closeTracks(); return true; }
            if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                View f = choiceList.getFocusedChild();
                int at = f == null ? -1 : choiceList.getChildAdapterPosition(f);
                if (at >= 0) {
                    Choice c = choices.get(at);
                    if (c.kind == Choice.STEP && !c.disabled && c.step != null) {
                        if (down) { c.step.accept(key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1); fillPanel(at); }
                        return true;
                    }
                }
            }
            return super.dispatchKeyEvent(e);
        }
        // Fatal error card: Back leaves, Left/Right/OK work on the card's buttons; everything else is blocked.
        if (isErrorShowing()) {
            if (key == KeyEvent.KEYCODE_BACK) { if (!down) finish(); return true; }
            if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
                    || key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER) {
                if (errorButtons != null && !errorButtons.hasFocus() && errorButtons.getChildCount() > 0) {
                    if (down) errorButtons.getChildAt(0).requestFocus();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
            return true;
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
                    if (down) { root.requestFocus(); buttonLabel.setVisibility(View.INVISIBLE); showControls(true); }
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
                    // Held: only the bar and seek badge move; the video jumps once, when the button is let go.
                    if (seekTarget == C.TIME_UNSET) seekOrigin = player.getCurrentPosition();
                    long from = seekTarget != C.TIME_UNSET ? seekTarget : seekOrigin;
                    long dur = player.getDuration();
                    long to = from + (back ? -1 : 1) * SeekSpeed.stepMs(e.getRepeatCount(), Store.skipStep());
                    seekTarget = Math.max(0, dur == C.TIME_UNSET ? to : Math.min(dur - 1000, to));
                    showSeekBadge(seekTarget - seekOrigin, seekTarget, back);
                    showControls(false);
                } else if (seekTarget != C.TIME_UNSET) {
                    player.seekTo(seekTarget);
                    seekTarget = C.TIME_UNSET;
                    seekOrigin = C.TIME_UNSET;
                    fadeSeekBadge();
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
                if (controls.getVisibility() == View.VISIBLE && started) { App.cancel(hide); hideControls(); root.requestFocus(); return true; }
                finish();
                return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---- Download -------------------------------------------------------------------------------

    /** A round icon button in the player's bar; white when focused, shows its label above without moving neighbours. */
    private TextView barButton(int icon, String what, Runnable action) {
        TextView b = new TextView(this);
        b.setCompoundDrawables(Ui.icon(this, icon, 22, Ui.onFocus(Ui.TEXT)), null, null, null);
        int p = Ui.dp(this, 11);
        b.setPadding(p, p, p, p);
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(Ui.fill(this, 0x00000000, Ui.FOCUS, Ui.PILL));
        b.setContentDescription(what);
        b.setOnFocusChangeListener((v, has) -> { if (has) showButtonLabel(v); });
        Ui.onOk(b, action);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 12);
        b.setLayoutParams(lp);
        return b;
    }

    /** Not for a video that is already a download (a file on the TV). */
    private boolean canDownload() { return request.stream.url == null || !request.stream.url.startsWith("file:"); }

    private boolean isNoTitleLocal() { return request.meta.id.startsWith(LocalFiles.NO_TITLE); }

    private void askDownload() {
        App.cancel(hide);
        Download had = Downloads.get().of(request.videoId);
        String label = null;
        for (Video v : request.meta.videos) if (v.id.equals(request.videoId)) label = Download.episodeLabel(v.season, v.episode);
        final String episode = label;
        java.util.List<String> options = java.util.Arrays.asList(had != null ? "Open Downloads" : "Download", "Cancel");
        io.github.iamalisufyan.stremioplus.tvnative.ui.Choice.show(this, had != null ? "Already in Downloads" : "Save to this TV", options, -1, i -> {
            if (i == 0 && had != null) startActivity(new Intent(this, DownloadsActivity.class));
            else if (i == 0) {
                Downloads.get().add(request.meta, request.videoId, episode, request.stream);
                status("Downloading. See it in Downloads, at the top of the page.");
                App.cancel(hideStatusRun);
                App.mainDelayed(hideStatusRun, 3000);
            }
            showControls(true);
        });
    }

    // ---- Next episode -------------------------------------------------------------------------

    /** One check, timed for when the card is due: no timer runs during the rest of the episode. */
    private void scheduleNextCheck() {
        App.cancel(nextCheck);
        if (player == null || !player.isPlaying() || nextCancelled || !Store.autoNext() || !"series".equals(request.meta.type)) return;
        long dur = player.getDuration();
        if (dur == C.TIME_UNSET) return;
        long left = dur - player.getCurrentPosition();
        App.mainDelayed(nextCheck, Math.max(500, left - NEXT_AT - 20000));    // sources are looked up 20 s before the card
    }

    private void nextCheck() {
        if (player == null || nextCancelled || !Store.autoNext()) return;
        long dur = player.getDuration(), left = dur - player.getCurrentPosition();
        if (!nextAsked && left <= NEXT_AT + 25000) {
            nextAsked = true;
            nextVideo = Sources.after(request.meta, request.videoId);
            if (nextVideo == null) return;
            Video v = nextVideo;
            StreamItem was = request.stream;
            App.io().execute(() -> {
                List<StreamItem> loaded = Sources.load(Store.api(), Store.addons, "series", v.id);
                StreamItem pick = Sources.sameKind(was, loaded);
                App.main(() -> { nextSources = loaded; nextStream = pick; scheduleNextCheck(); });
            });
            return;
        }
        if (nextStream == null) return;
        if (left <= NEXT_AT) showNext(); else App.mainDelayed(nextCheck, Math.max(500, left - NEXT_AT));
    }

    private void showNext() {
        if (nextCard.getVisibility() == View.VISIBLE) return;
        nextTitle.setText(episodeName(nextVideo));
        if (!buttons.hasFocus()) hide.run();
        countdown = 10;
        nextCard.setVisibility(View.VISIBLE);
        nextTick();
    }

    private void nextTick() {
        if (nextCard.getVisibility() != View.VISIBLE) return;
        if (countdown <= 0) { playNext(); return; }
        nextHead.setText("Next episode in " + countdown);
        if (player.isPlaying()) countdown--;      // paused: the countdown waits too
        App.mainDelayed(nextTick, 1000);
    }

    private void cancelNext() {
        nextCancelled = true;
        App.cancel(nextTick);
        nextCard.setVisibility(View.GONE);
    }

    private void playNext() {
        if (nextStream == null || nextVideo == null || isFinishing()) return;
        launchEpisode(nextVideo, nextStream, nextSources);
    }

    private void launchEpisode(Video ep, StreamItem stream, List<StreamItem> sources) {
        if (ep == null || stream == null || isFinishing()) return;
        App.cancel(nextTick);
        saveProgress();
        Playback.current = new Playback(request.meta, ep.id, stream, 0, sources);
        startActivity(new Intent(this, PlayerActivity.class));
        finish();
    }

    // ---- Progress ---------------------------------------------------------------------------

    private void saveProgress() {
        if (!started || player == null) return;
        if (isNoTitleLocal()) return;                                     // a file without a title isn't in the account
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

    /** Saved here, not only in onStop: the title page behind reads the progress before this page stops. */
    @Override protected void onPause() {
        super.onPause();
        saveProgress();
    }

    @Override protected void onStop() {
        super.onStop();
        stopped = true;
        if (player != null) player.setPlayWhenReady(false);
        if (started) saveProgress();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        App.cancel(hide); App.cancel(showLoader); App.cancel(tick); App.cancel(save);
        App.cancel(nextCheck); App.cancel(nextTick); App.cancel(hideStatusRun); App.cancel(hideSeekBadge);
        if (seekBadge != null) seekBadge.animate().cancel();
        if (player != null) { player.removeListener(listener); player.release(); player = null; }
    }
}
