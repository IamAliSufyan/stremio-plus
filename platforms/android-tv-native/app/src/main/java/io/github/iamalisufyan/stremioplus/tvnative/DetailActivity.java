package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.Layout;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.Features;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryEdit;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.data.Similar;
import io.github.iamalisufyan.stremioplus.tvnative.data.SourceText;
import io.github.iamalisufyan.stremioplus.tvnative.data.SourceTools;
import io.github.iamalisufyan.stremioplus.tvnative.data.Sources;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Video;
import io.github.iamalisufyan.stremioplus.tvnative.data.WatchedBits;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.ListAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Skeleton;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** A movie or series: picture, details, Play; series also get seasons and episodes. Sources open on the right. */
public final class DetailActivity extends Activity {
    private String type, id;
    private MetaItem meta;
    private ImageView backdrop, logo;
    private TextView title, metaLine, description, play, sourcesButton, startOverButton, trailerButton, libButton, resume;
    private boolean libBusy;
    private String shownLogo, shownPic;
    private LinearLayout content, seriesBox, similarBox, peopleBox;
    private TextView similarTitle;
    private View similarSkeleton;
    private RecyclerView peopleList;
    private ListAdapter<String> people;
    private List<String> shownPeople;
    private List<Integer> shownSeasons;
    /** Episodes, on their own screen as on Netflix: seasons on the left, episodes listed on the right. */
    private FrameLayout episodesView;
    private TextView episodesButton, eTitle, eMeta;
    private ImageView eLogo;
    private RecyclerView similarList;
    private android.widget.ScrollView scroll;
    private boolean similarAsked;
    private ListAdapter<Integer> seasons;
    private ListAdapter<Video> episodes;
    private RecyclerView episodeList, seasonList;
    private boolean suppressSeasonFocus, compactEpisodes;
    private WatchedBits watchedBits;
    /** The episode that last had focus in the season shown (Right from the seasons goes back to it). */
    private int lastEpisode;
    private FrameLayout panelOverlay, panel;
    private TextView panelTitle, panelMessage;
    private View sourceSkeleton;
    private ListAdapter<StreamItem> sources;
    private RecyclerView sourceList;
    private View opener;
    private Video panelVideo;
    private boolean panelStartOver;
    private Future<?> sourcesJob, instantJob;
    private int seasonShown = Integer.MIN_VALUE;
    private long lastPlay;
    /** Everything the addons sent for the open video; the list shows it sorted, filtered and searched. */
    private List<StreamItem> allSources = new ArrayList<>();
    private TextView sortButton, filterButton, searchButton, searchClearButton;
    private LinearLayout quickBar;
    private final List<TextView> quickPills = new ArrayList<>();
    private final String[] quickModes = {"all", "4k", "1080p", "direct"};
    private String sourceQuick = "all", sourceQuery = "";
    private String sourceSort;
    private final java.util.Set<String> sourceFilters = new java.util.LinkedHashSet<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Store.addons.isEmpty()) {
            // Android closed the app in the background and reopened this page alone: start again from Home.
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            finish();
            return;
        }
        Intent i = getIntent();
        autoPlay = i.getBooleanExtra("play", false);
        type = i.getStringExtra("type");
        id = i.getStringExtra("id");
        meta = new MetaItem(id, type, i.getStringExtra("name"), i.getStringExtra("poster"), i.getStringExtra("background"),
            null, null, null, null, null);
        buildViews();
        showMeta();
        loadMeta();
    }

    private void buildViews() {
        int w = getResources().getDisplayMetrics().widthPixels, h = getResources().getDisplayMetrics().heightPixels;
        FrameLayout root = new FrameLayout(this);
        // Ambient BG2 -> BG gradient shows cleanly whenever a wide backdrop is missing or disabled.
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{Ui.BG2, Ui.BG}));
        backdrop = new ImageView(this);
        backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
        View fade = new View(this);
        fade.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.BG, 0xD90C0B11, 0x330C0B11}));
        root.addView(fade, new FrameLayout.LayoutParams(-1, -1));
        View fadeBottom = new View(this);
        fadeBottom.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{Ui.BG, 0x000C0B11}));
        root.addView(fadeBottom, new FrameLayout.LayoutParams(-1, h / 2, Gravity.BOTTOM));

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(this, Ui.EDGE);
        content.setPadding(pad, Ui.dp(this, 48), 0, Ui.dp(this, 32));
        content.setClipChildren(false);
        content.setClipToPadding(false);
        // The title's logo, as on Netflix; its name until the logo comes, or when it has none.
        FrameLayout heading = new FrameLayout(this);
        title = Ui.text(this, Ui.HERO + 6, Ui.FOCUS, true, 2);
        heading.addView(title, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        logo = new ImageView(this);
        logo.setAdjustViewBounds(true);
        logo.setMaxWidth(Ui.dp(this, 380));
        logo.setMaxHeight(Ui.dp(this, 120));
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        heading.addView(logo, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
        metaLine = Ui.text(this, Ui.META, Ui.TEXT_DIM, true, 1);
        metaLine.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 10));
        description = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 3);
        description.setLineSpacing(0, 1.3f);
        description.setBackground(Ui.fill(this, 0x00000000, Ui.FOCUS, Ui.RADIUS));
        description.setTextColor(Ui.onFocus(Ui.TEXT_DIM));
        description.setPadding(Ui.dp(this, 6), Ui.dp(this, 4), Ui.dp(this, 6), Ui.dp(this, 4));
        description.setFocusable(false);
        description.setClickable(false);
        description.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        Ui.onOk(description, () -> {
            if (meta.description != null && !meta.description.isEmpty())
                Choice.read(this, meta.name != null ? meta.name : "Synopsis", meta.description);
        });
        content.addView(heading, new LinearLayout.LayoutParams(w / 2, Ui.dp(this, 120)));
        content.addView(metaLine, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(w * 45 / 100, -2);
        descLp.leftMargin = -Ui.dp(this, 6);
        content.addView(description, descLp);
        textSkeleton = Skeleton.lines(this);
        content.addView(textSkeleton, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, Ui.dp(this, 24), pad, Ui.dp(this, 10));
        play = Ui.button(this, "Play", R.drawable.ic_play, true);
        Ui.onOk(play, () -> playPressed(false));
        play.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(play, new LinearLayout.LayoutParams(-2, -2));

        sourcesButton = Ui.button(this, "Sources", R.drawable.ic_list_video, false);
        Ui.onOk(sourcesButton, () -> openPrimarySources(false, sourcesButton));
        sourcesButton.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(sourcesButton, buttonMargin());

        startOverButton = Ui.button(this, "Start over", R.drawable.ic_rotate_ccw, false);
        startOverButton.setVisibility(View.GONE);
        Ui.onOk(startOverButton, () -> playPressed(true));
        startOverButton.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(startOverButton, buttonMargin());

        episodesButton = Ui.button(this, "Episodes", R.drawable.ic_list_video, false);
        episodesButton.setVisibility(View.GONE);
        Ui.onOk(episodesButton, this::openEpisodes);
        episodesButton.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(episodesButton, buttonMargin());

        trailerButton = Ui.button(this, "Trailer", R.drawable.ic_clapperboard, false);
        trailerButton.setVisibility(View.GONE);
        Ui.onOk(trailerButton, this::openTrailer);
        trailerButton.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(trailerButton, buttonMargin());

        libButton = Ui.button(this, "Add to Library", R.drawable.ic_plus, false);
        Ui.onOk(libButton, this::toggleLibrary);
        libButton.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(libButton, buttonMargin());
        // With every button shown, or larger text on the TV, the row is wider than the screen: it scrolls to the focused one.
        HorizontalScrollView buttonRow = new HorizontalScrollView(this);
        buttonRow.setHorizontalScrollBarEnabled(false);
        buttonRow.setFocusable(false);
        buttonRow.setClipChildren(false);
        buttonRow.setClipToPadding(false);
        buttonRow.addView(buttons);
        content.addView(buttonRow, new LinearLayout.LayoutParams(-1, -2));

        resume = Ui.text(this, Ui.META, Ui.TEXT_DIM, false, 1);
        resume.setPadding(0, 0, pad, Ui.dp(this, 8));
        resume.setVisibility(View.GONE);
        content.addView(resume, new LinearLayout.LayoutParams(-1, -2));

        // More like this, as the mod adds it to Stremio's title page.
        similarBox = new LinearLayout(this);
        similarBox.setOrientation(LinearLayout.VERTICAL);
        similarBox.setVisibility(View.GONE);
        similarBox.setClipChildren(false);
        similarBox.setClipToPadding(false);
        similarBox.setPadding(0, Ui.dp(this, 16), 0, 0);
        similarTitle = Ui.text(this, Ui.ROW, Ui.FOCUS, true, 1);
        similarBox.addView(similarTitle, new LinearLayout.LayoutParams(-1, -2));
        similarTitle.setText("More like this");
        similarSkeleton = Skeleton.footerRow(this, 6, 110, 8, 0);
        similarBox.addView(similarSkeleton, new LinearLayout.LayoutParams(-1, -2));
        Skeleton.show(similarSkeleton, false);
        similarList = new RecyclerView(this);
        similarList.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        similarList.setItemAnimator(null);
        similarList.setClipChildren(false);
        similarList.setClipToPadding(false);
        similarList.setPadding(0, Ui.dp(this, 10), pad, Ui.dp(this, 10));
        similarBox.addView(similarList, new LinearLayout.LayoutParams(-1, -2));
        content.addView(similarBox, new LinearLayout.LayoutParams(-1, -2));

        // Cast & director chips below More like this (at most 8, zero network).
        peopleBox = new LinearLayout(this);
        peopleBox.setOrientation(LinearLayout.VERTICAL);
        peopleBox.setVisibility(View.GONE);
        peopleBox.setClipChildren(false);
        peopleBox.setClipToPadding(false);
        peopleBox.setPadding(0, Ui.dp(this, 18), 0, Ui.dp(this, 24));
        TextView peopleTitle = Ui.text(this, Ui.ROW, Ui.FOCUS, true, 1);
        peopleBox.addView(peopleTitle, new LinearLayout.LayoutParams(-1, -2));
        peopleTitle.setText("Cast & Crew");
        peopleList = new RecyclerView(this);
        peopleList.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        peopleList.setItemAnimator(null);
        peopleList.setClipChildren(false);
        peopleList.setClipToPadding(false);
        peopleList.setPadding(0, Ui.dp(this, 10), pad, Ui.dp(this, 6));
        people = new ListAdapter<>(parent -> {
            TextView chip = Ui.filterChip(this, 0);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(this, 8);
            chip.setLayoutParams(lp);
            return chip;
        }, (v, name, p) -> ((TextView) v).setText(name), (name, p) -> openPersonSearch(name));
        people.onFocus = (name, p) -> scrollIntoView(peopleBox);
        peopleList.setAdapter(people);
        peopleBox.addView(peopleList, new LinearLayout.LayoutParams(-1, -2));
        content.addView(peopleBox, new LinearLayout.LayoutParams(-1, -2));

        scroll = new android.widget.ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setFillViewport(true);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        buildEpisodes(w, h);

        // Sources, on the right, over a 0x80000000 backdrop dim scrim with a 1 dp left border.
        panelOverlay = new FrameLayout(this);
        panelOverlay.setBackgroundColor(0x80000000);
        panelOverlay.setVisibility(View.GONE);
        panelOverlay.setClickable(true);
        panelOverlay.setFocusable(false);

        panel = new FrameLayout(this);
        panel.setBackgroundColor(0xFA121022);
        View leftBorder = new View(this);
        leftBorder.setBackgroundColor(Ui.BORDER);
        panel.addView(leftBorder, new FrameLayout.LayoutParams(Ui.dp(this, 1), -1, Gravity.START));

        LinearLayout pbox = new LinearLayout(this);
        pbox.setOrientation(LinearLayout.VERTICAL);
        pbox.setPadding(Ui.dp(this, 28), Ui.dp(this, 32), Ui.dp(this, 28), 0);
        TextView heading2 = Ui.text(this, Ui.SMALL, Ui.TEXT_DIM, true, 1);
        heading2.setLetterSpacing(0.12f);
        heading2.setPadding(0, 0, 0, Ui.dp(this, 6));
        pbox.addView(heading2, new LinearLayout.LayoutParams(-1, -2));
        heading2.setText("SOURCES");
        panelTitle = Ui.text(this, 20, Ui.FOCUS, true, 2);
        pbox.addView(panelTitle, new LinearLayout.LayoutParams(-1, -2));
        pbox.addView(sourceToolbar(), new LinearLayout.LayoutParams(-1, -2));
        pbox.addView(buildQuickBar(), new LinearLayout.LayoutParams(-1, -2));
        panelMessage = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 3);
        panelMessage.setPadding(0, Ui.dp(this, 12), 0, 0);
        pbox.addView(panelMessage, new LinearLayout.LayoutParams(-1, -2));
        sourceSkeleton = Skeleton.sources(this, 4);
        pbox.addView(sourceSkeleton, new LinearLayout.LayoutParams(-1, -2));
        Skeleton.show(sourceSkeleton, false);

        sourceList = new RecyclerView(this);
        sourceList.setLayoutManager(new LinearLayoutManager(this));
        sourceList.setItemAnimator(null);
        sourceList.setClipToPadding(false);
        sourceList.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 32));
        sources = new ListAdapter<>(parent -> sourceRow(), (v, s, p) -> {
            LinearLayout outer = (LinearLayout) v;
            LinearLayout row = (LinearLayout) outer.getChildAt(0);
            TextView dl = (TextView) outer.getChildAt(1);
            dl.setTag(s);
            Ui.setIcon(dl, Downloads.get().of(panelVideoId()) != null ? R.drawable.ic_check : R.drawable.ic_download);
            dl.setAlpha(outer.isFocused() || dl.isFocused() ? 1f : 0.45f);
            String line1 = oneLine(s.name);
            ((TextView) row.getChildAt(0)).setText(formatSourceLine1(line1, SourceText.badges(s)));
            SourceText st = SourceText.parse(s.title);
            TextView t = (TextView) row.getChildAt(1);
            t.setText(st.lines.isEmpty() ? "" : st.lines.get(0));
            t.setVisibility(st.lines.isEmpty() ? View.GONE : View.VISIBLE);
            LinearLayout chips = (LinearLayout) row.getChildAt(2);
            chips.removeAllViews();
            for (SourceText.Chip c : st.chips) {
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
                cp.rightMargin = Ui.dp(this, 14);
                chips.addView(Ui.chip(this, c.text, chipIcon(c.kind)), cp);
            }
            chips.setVisibility(st.chips.isEmpty() ? View.GONE : View.VISIBLE);
            TextView addon = (TextView) row.getChildAt(3);
            boolean showAddon = SourceText.showAddon(line1, s.addonName);
            addon.setText(showAddon ? s.addonName : "");
            addon.setVisibility(showAddon ? View.VISIBLE : View.GONE);
        }, (s, p) -> playSource(s, panelVideo, panelStartOver));
        sourceList.setAdapter(sources);
        pbox.addView(sourceList, new LinearLayout.LayoutParams(-1, -1));
        panel.addView(pbox, new FrameLayout.LayoutParams(-1, -1));
        panelOverlay.addView(panel, new FrameLayout.LayoutParams(w * 2 / 5, -1, Gravity.END));
        root.addView(panelOverlay, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        play.requestFocus();
    }

    private void buildEpisodes(int w, int h) {
        episodesView = new FrameLayout(this);
        episodesView.setVisibility(View.GONE);
        episodesView.setClickable(true);
        episodesView.setFocusable(false);               // it must never take the focus from the lists
        // The title's picture stays on the right; the left fades to the page colour.
        episodesView.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Ui.BG, 0xF50C0B11, 0xB30C0B11}));
        int pad = Ui.dp(this, Ui.EDGE);
        seriesBox = new LinearLayout(this);
        seriesBox.setOrientation(LinearLayout.HORIZONTAL);
        seriesBox.setPadding(pad, Ui.dp(this, 40), 0, 0);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        FrameLayout heading = new FrameLayout(this);
        eTitle = Ui.text(this, Ui.TITLE, Ui.FOCUS, true, 2);
        heading.addView(eTitle, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        eLogo = new ImageView(this);
        eLogo.setAdjustViewBounds(true);
        eLogo.setMaxWidth(Ui.dp(this, 220));
        eLogo.setMaxHeight(Ui.dp(this, 64));
        eLogo.setScaleType(ImageView.ScaleType.FIT_START);
        heading.addView(eLogo, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START));
        left.addView(heading, new LinearLayout.LayoutParams(-1, Ui.dp(this, 64)));
        eMeta = Ui.text(this, Ui.META, Ui.TEXT_DIM, true, 1);
        eMeta.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 22));
        left.addView(eMeta, new LinearLayout.LayoutParams(-1, -2));
        seasonList = new RecyclerView(this);
        seasonList.setLayoutManager(new LinearLayoutManager(this));
        seasonList.setItemAnimator(null);
        seasons = new ListAdapter<>(parent -> {
            LinearLayout r = new LinearLayout(this);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setFocusable(true);
            r.setClickable(true);
            r.setMinimumHeight(Ui.dp(this, 32));
            int ph = Ui.dp(this, 12);
            r.setPadding(ph, 0, ph, 0);
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
            lp.bottomMargin = Ui.dp(this, 2);
            r.setLayoutParams(lp);
            TextView name = Ui.text(this, Ui.BODY, Ui.FOCUS, true, 1);
            name.setTextColor(Ui.onFocus(Ui.FOCUS));
            name.setDuplicateParentStateEnabled(true);
            r.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
            TextView count = Ui.text(this, Ui.SMALL, Ui.FOCUS, false, 1);
            count.setTextColor(Ui.onFocus(Ui.TEXT_DIM));
            count.setDuplicateParentStateEnabled(true);
            r.addView(count, new LinearLayout.LayoutParams(-2, -2));
            return r;
        }, (v, season, p) -> {
            LinearLayout r = (LinearLayout) v;
            int n = 0;
            for (Video e : Sources.episodes(meta)) if (e.season == season) n++;
            ((TextView) r.getChildAt(0)).setText(season == 0 ? "Specials" : "Season " + season);
            TextView count = (TextView) r.getChildAt(1);
            count.setText(n == 1 ? "1 episode" : n + " episodes");
            count.setTextColor(Ui.onFocus(season == seasonShown ? 0xCCFFFFFF : Ui.TEXT_DIM));
            // The season shown sits in a grey bar; the focused one turns white.
            r.setBackground(seasonFill(season));
        }, (season, p) -> focusEpisode(0));
        seasons.onFocus = (season, p) -> { if (!suppressSeasonFocus) showSeason(season); };
        seasonList.setAdapter(seasons);
        left.addView(seasonList, new LinearLayout.LayoutParams(-1, -2));
        seriesBox.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 260), -1));

        episodeList = new RecyclerView(this);
        episodeList.setLayoutManager(new LinearLayoutManager(this));
        episodeList.setItemAnimator(null);
        episodeList.setClipToPadding(false);                           // the bottom padding is most of a screen: rows must draw in it
        episodeList.setPadding(0, Ui.dp(this, 16), pad, h * 3 / 5);
        episodes = buildEpisodeAdapter(false);
        episodeList.setAdapter(episodes);

        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -1, 1);
        elp.leftMargin = Ui.dp(this, 48);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        seasonBar = new LinearLayout(this);
        seasonBar.setGravity(Gravity.CENTER_VERTICAL);
        seasonButton = Ui.button(this, "Download", R.drawable.ic_download, false);
        Ui.onOk(seasonButton, this::downloadSeason);
        seasonBar.addView(seasonButton, new LinearLayout.LayoutParams(-2, -2));
        if (!Features.on("seasonDownload")) seasonButton.setVisibility(View.GONE);

        unwatchedButton = Ui.button(this, "Jump to unwatched", R.drawable.ic_arrow_right, false);
        unwatchedButton.setVisibility(View.GONE);
        Ui.onOk(unwatchedButton, this::jumpToUnwatched);
        seasonBar.addView(unwatchedButton, buttonMargin());

        seasonNote = Ui.text(this, Ui.SMALL, Ui.TEXT_DIM, false, 1);
        seasonNote.setPadding(Ui.dp(this, 14), 0, 0, 0);
        seasonBar.addView(seasonNote, new LinearLayout.LayoutParams(0, -2, 1));
        seasonBar.setPadding(0, 0, pad, Ui.dp(this, 8));
        seasonBar.setVisibility(seasonButton.getVisibility());
        right.addView(seasonBar, new LinearLayout.LayoutParams(-1, -2));

        right.addView(episodeList, new LinearLayout.LayoutParams(-1, 0, 1));
        seriesBox.addView(right, elp);
        episodesView.addView(seriesBox, new FrameLayout.LayoutParams(-1, -1));
        ((FrameLayout) scroll.getParent()).addView(episodesView, new FrameLayout.LayoutParams(-1, -1));
    }

    private ListAdapter<Video> buildEpisodeAdapter(boolean compact) {
        int ew = Ui.dp(this, compact ? 148 : 228), eh = Ui.dp(this, compact ? 84 : 128);
        ListAdapter<Video> adapter = new ListAdapter<>(parent -> episodeRow(ew, eh, compact), (v, e, p) -> {
            LinearLayout row = (LinearLayout) v;
            FrameLayout thumb = (FrameLayout) row.getChildAt(0);
            Images.load((ImageView) thumb.getChildAt(0), e.thumbnail, ew);
            ((TextView) thumb.getChildAt(2)).setText("Episode " + e.episode);

            LibraryItem item = Store.libraryItem(id);
            boolean watched = isEpisodeWatched(e.id, item);
            thumb.getChildAt(3).setVisibility(watched ? View.VISIBLE : View.GONE);

            EpisodeProgressBar bar = (EpisodeProgressBar) thumb.getChildAt(4);
            float prog = item != null && e.id.equals(item.videoId) && item.timeOffset > 0 && item.duration > 0
                ? (float) (item.timeOffset / item.duration) : 0f;
            bar.setProgress(prog);
            bar.setVisibility(prog > 0f ? View.VISIBLE : View.GONE);

            LinearLayout text = (LinearLayout) row.getChildAt(1);
            LinearLayout titleRow = (LinearLayout) text.getChildAt(0);
            ((TextView) titleRow.getChildAt(0)).setText(e.title == null ? "Episode " + e.episode : e.title);
            Download dl = finishedDownload(e.id);
            titleRow.getChildAt(1).setVisibility(dl != null ? View.VISIBLE : View.GONE);

            TextView about = (TextView) text.getChildAt(1);
            about.setText(e.overview == null ? "" : e.overview);
            about.setVisibility(e.overview == null ? View.GONE : View.VISIBLE);
            TextView when = (TextView) text.getChildAt(2);
            String date = Sources.formatDate(e.released);
            // Cinemeta gives one length for the whole series (meta.runtime), not one per episode.
            CharSequence line = Ui.metaLine(date, meta.runtime, Ratings.label(e.rating));
            when.setText(line);
            when.setVisibility(line.length() == 0 ? View.GONE : View.VISIBLE);
        }, (e, p) -> {
            Download dl = finishedDownload(e.id);
            if (dl != null) { DownloadsActivity.play(this, dl); return; }
            RecyclerView.ViewHolder vh = episodeList.findViewHolderForAdapterPosition(p);
            openSources(e, vh == null ? null : vh.itemView, false);
        });
        adapter.onFocus = (e, p) -> lastEpisode = p;
        adapter.onLongClick = (e, p) -> episodeActions(e);
        return adapter;
    }

    /** The season shown as one download + Jump to unwatched: sits above the episodes. */
    private LinearLayout seasonBar;
    private TextView seasonButton, unwatchedButton, seasonNote;

    private Download finishedDownload(String videoId) {
        Download d = Downloads.get().of(videoId);
        return d != null && Download.DONE.equals(d.status) && d.file != null && new File(d.file).exists() ? d : null;
    }

    private boolean isEpisodeWatched(String videoId, LibraryItem item) {
        if (watchedBits != null && watchedBits.isWritable()) return watchedBits.isWatched(videoId);
        // Stored bitfield unreadable: fall back to local knowledge without overwriting it.
        return item != null && item.watched && videoId.equals(item.videoId) && item.timeOffset <= 0;
    }

    private Set<String> currentWatchedIds() {
        LibraryItem item = Store.libraryItem(id);
        if (watchedBits != null && watchedBits.isWritable()) return watchedBits.watchedIds();
        Set<String> local = new HashSet<>();
        if (item != null && item.watched && item.videoId != null && item.timeOffset <= 0) local.add(item.videoId);
        return local;
    }

    private void updateUnwatchedButton() {
        List<Video> seasonEps = new ArrayList<>();
        for (int i = 0; i < episodes.getItemCount(); i++) seasonEps.add(episodes.get(i));
        int idx = Sources.firstUnwatched(seasonEps, currentWatchedIds());
        unwatchedButton.setVisibility(idx >= 0 ? View.VISIBLE : View.GONE);
        boolean anyBar = seasonButton.getVisibility() == View.VISIBLE || unwatchedButton.getVisibility() == View.VISIBLE;
        seasonBar.setVisibility(anyBar ? View.VISIBLE : View.GONE);
    }

    private void jumpToUnwatched() {
        List<Video> seasonEps = new ArrayList<>();
        for (int i = 0; i < episodes.getItemCount(); i++) seasonEps.add(episodes.get(i));
        int idx = Sources.firstUnwatched(seasonEps, currentWatchedIds());
        if (idx >= 0) focusEpisode(idx);
    }

    private void episodeActions(Video ep) {
        if (watchedBits == null || !watchedBits.isWritable()) return;
        boolean epWatched = watchedBits.isWatched(ep.id);
        List<String> seasonIds = new ArrayList<>();
        boolean allSeasonWatched = true;
        for (Video v : Sources.episodes(meta)) {
            if (v.season != seasonShown) continue;
            seasonIds.add(v.id);
            if (!watchedBits.isWatched(v.id)) allSeasonWatched = false;
        }
        final boolean markEp = !epWatched;
        final boolean markSeason = !allSeasonWatched;
        List<String> options = Arrays.asList(
            markEp ? "Mark episode watched" : "Mark episode not watched",
            markSeason ? "Mark season watched" : "Mark season not watched");
        String heading = "S" + ep.season + " E" + ep.episode + (ep.title == null ? "" : " · " + ep.title);
        Choice.show(this, heading, options, -1, idx -> {
            List<String> ids = idx == 0 ? Arrays.asList(ep.id) : seasonIds;
            boolean mark = idx == 0 ? markEp : markSeason;
            App.io().execute(() -> {
                boolean ok;
                try {
                    // Change the marks as they are now on the account, not as they were when the page opened.
                    JSONObject item = Store.api().libraryItem(id);
                    JSONObject changed = LibraryEdit.markEpisodes(item, meta, ids, mark, System.currentTimeMillis());
                    ok = changed != null;
                    if (ok) {
                        Store.api().putLibraryItem(changed);
                        Store.library = LibraryItem.replace(Store.library, LibraryItem.parse(changed));
                    }
                } catch (Exception e) { ok = false; }
                boolean done = ok;
                App.main(() -> {
                    if (isFinishing()) return;
                    if (!done) { Choice.notice(this, "Couldn't save it", "The episode marks were not changed. Try again."); return; }
                    showMeta();
                });
            });
        });
    }

    private void seasonLabel() {
        boolean had = SeasonDownload.allHad(meta, seasonShown);
        seasonButton.setText(had ? SeasonDownload.name(seasonShown) + " is in Downloads" : "Download " + SeasonDownload.name(seasonShown));
        Ui.setIcon(seasonButton, had ? R.drawable.ic_check : R.drawable.ic_download);
    }

    private void downloadSeason() {
        int season = seasonShown;
        if (SeasonDownload.allHad(meta, season)) { startActivity(new Intent(this, DownloadsActivity.class)); return; }
        SeasonDownload.start(this, meta, season, sourceSort, sourceFilters, count -> {
            if (season != seasonShown) return;
            seasonLabel();
            seasonNote.setText(count == 1 ? "1 episode added. See it in Downloads." : count + " episodes added. See them in Downloads.");
        });
    }

    private void openEpisodes() {
        if (meta.videos.isEmpty()) return;
        eTitle.setText(meta.name);
        eTitle.setVisibility(View.VISIBLE);
        Images.load(eLogo, meta.logoImage(), Ui.dp(this, 220), ok -> eTitle.setVisibility(ok ? View.INVISIBLE : View.VISIBLE));
        int count = Sources.episodes(meta).size();
        eMeta.setText(Ui.metaLine(meta.releaseInfo, count == 1 ? "1 episode" : count + " episodes"));

        // Select and scroll to the target season BEFORE showing episodesView so position 0 never fires a spurious focus switch.
        suppressSeasonFocus = true;
        LibraryItem item = Store.libraryItem(id);
        int targetSeason = Sources.initialSeason(meta, item);
        Video next = Sources.nextEpisode(meta, item);
        showSeason(targetSeason);
        int sIdx = seasons.indexOf(targetSeason);
        if (sIdx >= 0) seasonList.scrollToPosition(sIdx);

        episodesView.setVisibility(View.VISIBLE);
        scroll.setVisibility(View.INVISIBLE);           // only the title's picture stays behind the list
        int at = 0;
        for (int i = 0; next != null && i < episodes.getItemCount(); i++) if (episodes.get(i).id.equals(next.id)) at = i;
        focusEpisode(at);
        seasonList.post(() -> suppressSeasonFocus = false);
    }

    private void closeEpisodes() {
        episodesView.setVisibility(View.GONE);
        scroll.setVisibility(View.VISIBLE);
        episodesButton.requestFocus();
    }

    /** One episode: its picture with "Episode N", watched check & progress bar, then title, Downloaded badge, overview and date. */
    private View episodeRow(int w, int h, boolean compact) {
        LinearLayout row = new LinearLayout(this);
        row.setFocusable(true);
        row.setClickable(true);
        int rp = Ui.dp(this, 8);
        row.setPadding(rp, rp, rp, rp);
        row.setBackground(Ui.fill(this, 0x00000000, 0x14FFFFFF, Ui.RADIUS));
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, compact ? 6 : 12);
        row.setLayoutParams(lp);
        View card = episodeCard(w, h);
        card.setDuplicateParentStateEnabled(true);          // the white outline follows the row's focus
        row.addView(card, new LinearLayout.LayoutParams(w, h));
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(Ui.dp(this, 16), Ui.dp(this, 2), 0, 0);
        text.setDuplicateParentStateEnabled(true);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setDuplicateParentStateEnabled(true);
        TextView epTitle = Ui.text(this, Ui.BODY, Ui.FOCUS, true, 1);
        epTitle.setTextColor(new ColorStateList(
            new int[][]{{android.R.attr.state_focused}, {}},
            new int[]{Ui.FOCUS, 0xBFFFFFFF}));
        epTitle.setDuplicateParentStateEnabled(true);
        titleRow.addView(epTitle, new LinearLayout.LayoutParams(0, -2, 1));

        TextView dlBadge = Ui.text(this, Ui.SMALL - 1, Ui.FOCUS, true, 1);
        int bh = Ui.dp(this, 7), bv = Ui.dp(this, 2);
        dlBadge.setPadding(bh, bv, bh, bv);
        dlBadge.setBackground(Ui.round(Ui.ACTION, Ui.dp(this, 4), 0, 0));
        dlBadge.setVisibility(View.GONE);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.leftMargin = Ui.dp(this, 8);
        titleRow.addView(dlBadge, dlp);
        dlBadge.setText("Downloaded");
        text.addView(titleRow, new LinearLayout.LayoutParams(-1, -2));

        TextView about = Ui.text(this, 13, Ui.TEXT_DIM, false, compact ? 1 : 3);
        about.setLineSpacing(Ui.dp(this, 3), 1f);
        about.setPadding(0, Ui.dp(this, compact ? 4 : 6), 0, 0);
        text.addView(about, new LinearLayout.LayoutParams(-1, -2));
        TextView when = Ui.text(this, Ui.SMALL, Ui.NAV_IDLE, false, 1);
        when.setPadding(0, Ui.dp(this, compact ? 4 : 8), 0, 0);
        text.addView(when, new LinearLayout.LayoutParams(-1, -2));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private View episodeCard(int w, int h) {
        FrameLayout card = new FrameLayout(this);
        int r = Ui.dp(this, Ui.CARD_RADIUS);
        card.setBackground(Ui.round(Ui.BG2, r, 0, 0));
        card.setForeground(Ui.focusRing(this, Ui.CARD_RADIUS));
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), r); }
        });
        card.setClipToOutline(true);
        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        card.addView(img, new FrameLayout.LayoutParams(-1, -1));
        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE60C0B11, 0x000C0B11}));
        card.addView(scrim, new FrameLayout.LayoutParams(-1, h / 2, Gravity.BOTTOM));
        TextView label = Ui.text(this, 13, Ui.FOCUS, true, 2);
        int p = Ui.dp(this, 10);
        label.setPadding(p, p, p, Ui.dp(this, 12));
        card.addView(label, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));

        int ws = Ui.dp(this, 18);
        FrameLayout watchedPill = new FrameLayout(this);
        watchedPill.setBackground(Ui.round(0xCC0C0B11, ws / 2, 0, 0));
        ImageView check = new ImageView(this);
        check.setImageDrawable(Ui.icon(this, R.drawable.ic_check, 11, Ui.FOCUS));
        watchedPill.addView(check, new FrameLayout.LayoutParams(Ui.dp(this, 11), Ui.dp(this, 11), Gravity.CENTER));
        watchedPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(ws, ws, Gravity.TOP | Gravity.START);
        wp.setMargins(Ui.dp(this, 6), Ui.dp(this, 6), 0, 0);
        card.addView(watchedPill, wp);

        EpisodeProgressBar bar = new EpisodeProgressBar(this);
        bar.setVisibility(View.GONE);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(-1, Ui.dp(this, 4), Gravity.BOTTOM);
        bp.setMargins(Ui.dp(this, 6), 0, Ui.dp(this, 6), Ui.dp(this, 5));
        card.addView(bar, bp);
        return card;
    }

    /** Contrast-safe 4 dp episode progress bar with zero allocations in onDraw. */
    private static final class EpisodeProgressBar extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF box = new RectF();
        private float progress;
        EpisodeProgressBar(android.content.Context c) { super(c); }
        void setProgress(float p) {
            float clamped = Math.max(0f, Math.min(1f, p));
            if (clamped != progress) { progress = clamped; invalidate(); }
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            box.set(0, 0, w, h);
            paint.setColor(0x99000000);
            c.drawRoundRect(box, h, h, paint);
            paint.setColor(0x4DFFFFFF);
            c.drawRoundRect(box, h, h, paint);
            box.right = w * progress;
            paint.setColor(Ui.ACCENT);
            c.drawRoundRect(box, h, h, paint);
        }
    }

    /** A source: its details (OK plays it) and, reached with Right, a download button. */
    private View sourceRow() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.HORIZONTAL);
        outer.setGravity(Gravity.CENTER_VERTICAL);
        int p = Ui.dp(this, 16);
        outer.setPadding(0, 0, Ui.dp(this, 12), 0);
        outer.setBackground(Ui.states(this, Ui.SURFACE, Ui.SURFACE_FOCUS, Ui.dp(this, Ui.RADIUS)));
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 8);
        outer.setLayoutParams(lp);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(p, Ui.dp(this, 12), p, Ui.dp(this, 12));
        outer.addView(row, new LinearLayout.LayoutParams(0, -2, 1));
        TextView dl = Ui.button(this, "", R.drawable.ic_download, false);
        dl.setContentDescription("Download");
        dl.setAlpha(0.45f);
        Ui.onOk(dl, () -> { if (dl.getTag() instanceof StreamItem) download((StreamItem) dl.getTag(), dl); });
        dl.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_DPAD_LEFT) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) outer.requestFocus();
            return true;
        });
        View.OnFocusChangeListener syncDlAlpha = (v, has) -> dl.setAlpha(outer.isFocused() || dl.isFocused() ? 1f : 0.45f);
        outer.setOnFocusChangeListener(syncDlAlpha);
        dl.setOnFocusChangeListener(syncDlAlpha);
        outer.addView(dl, new LinearLayout.LayoutParams(-2, -2));
        if (!Features.on("sourceDownload")) dl.setVisibility(View.GONE);
        outer.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_DPAD_RIGHT || !outer.isFocused() || dl.getVisibility() != View.VISIBLE) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) dl.requestFocus();
            return true;
        });
        TextView titleLine = Ui.text(this, Ui.BODY, Ui.FOCUS, true, 2);       // source name + inline badges
        titleLine.setLineSpacing(Ui.dp(this, 4), 1f);
        row.addView(titleLine, new LinearLayout.LayoutParams(-1, -2));
        TextView t = Ui.text(this, 13, Ui.TEXT_DIM, false, 1);                // file name, one dim line
        t.setPadding(0, Ui.dp(this, 5), 0, 0);
        row.addView(t, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout chips = new LinearLayout(this);                          // seeders, size, source... with icons
        chips.setPadding(0, Ui.dp(this, 8), 0, 0);
        row.addView(chips, new LinearLayout.LayoutParams(-1, -2));
        TextView a = Ui.text(this, Ui.SMALL, Ui.NAV_IDLE, false, 1);          // which addon
        a.setPadding(0, Ui.dp(this, 8), 0, 0);
        a.setCompoundDrawablesRelative(Ui.icon(this, R.drawable.ic_list_video, 13, Ui.NAV_IDLE), null, null, null);
        a.setCompoundDrawablePadding(Ui.dp(this, 5));
        row.addView(a, new LinearLayout.LayoutParams(-1, -2));
        return outer;
    }

    /** Formats line 1 as source name + inline pill badges drawn via ReplacementSpan (one TextView, zero extra views). */
    private CharSequence formatSourceLine1(String name, List<SourceText.Badge> badges) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (name != null && !name.isEmpty()) sb.append(name);
        float d = getResources().getDisplayMetrics().density;
        for (SourceText.Badge b : badges) {
            if (sb.length() > 0) sb.append(' ');
            int start = sb.length();
            sb.append(b.label);
            sb.setSpan(new BadgeSpan(d, b.heavy), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    /** Compact inline pill badge for source rows; amber for weak-TV warnings, neutral translucent otherwise. */
    private static final class BadgeSpan extends ReplacementSpan {
        private final float padH, padV, radius, textSize;
        private final int bg, fg;
        private final RectF box = new RectF();

        BadgeSpan(float d, boolean heavy) {
            this.padH = 6 * d;
            this.padV = 2 * d;
            this.radius = 4 * d;
            this.textSize = 11 * d;
            this.bg = heavy ? 0x4DF59E0B : 0x26FFFFFF;
            this.fg = heavy ? 0xFFFBBF24 : Ui.FOCUS;
        }

        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            float old = paint.getTextSize();
            paint.setTextSize(textSize);
            int w = Math.round(paint.measureText(text, start, end) + 2 * padH);
            paint.setTextSize(old);
            return w;
        }

        @Override public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            float oldSize = paint.getTextSize();
            int oldColor = paint.getColor();
            paint.setTextSize(textSize);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float tw = paint.measureText(text, start, end);
            float h = fm.descent - fm.ascent + 2 * padV;
            float cy = (top + bottom) / 2f;
            box.set(x, cy - h / 2f, x + tw + 2 * padH, cy + h / 2f);
            paint.setColor(bg);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.setColor(fg);
            canvas.drawText(text, start, end, x + padH, box.top + padV - fm.ascent, paint);
            paint.setTextSize(oldSize);
            paint.setColor(oldColor);
        }
    }

    private static int chipIcon(int kind) {
        switch (kind) {
            case SourceText.SEEDERS: return R.drawable.ic_user;
            case SourceText.SIZE: return R.drawable.ic_hard_drive;
            case SourceText.LANGUAGE: return R.drawable.ic_globe;
            case SourceText.AUDIO: return R.drawable.ic_volume_1;
            default: return R.drawable.ic_server;
        }
    }

    private static String oneLine(String s) { return s == null ? "" : s.replace('\n', ' ').trim(); }

    // ---- Details --------------------------------------------------------------------------

    private boolean metaDone;
    /** Stands in for the description until the details are in. */
    private View textSkeleton;
    /** Opened from Home's hero Play button: open the sources as soon as the details are in. */
    private boolean autoPlay;

    private void loadMeta() {
        App.io().execute(() -> {
            for (Addon a : Store.addons) {
                if (!a.servesMeta(type, id)) continue;
                try {
                    MetaItem m = Store.api().meta(a, type, id);
                    Ratings.remember(java.util.Collections.singletonList(m));
                    App.main(() -> { metaDone = true; meta = merge(m, meta); showMeta(); });
                    return;
                } catch (Exception ignored) { }
            }
            App.main(() -> { metaDone = true; showMeta(); });
        });
    }

    /** The full meta, falling back to what the poster already had. */
    private static MetaItem merge(MetaItem full, MetaItem from) {
        MetaItem m = new MetaItem(full.id, full.type, full.name != null && !full.name.isEmpty() ? full.name : from.name,
            full.poster != null ? full.poster : from.poster, full.background != null ? full.background : from.background,
            full.logo, full.description, full.releaseInfo, full.imdbRating, full.runtime);
        m.videos.addAll(full.videos);
        m.genres.addAll(full.genres);
        m.trailers.addAll(full.trailers);
        m.cast.addAll(full.cast);
        m.director.addAll(full.director);
        return m;
    }

    private LinearLayout.LayoutParams buttonMargin() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = Ui.dp(this, 8);
        return lp;
    }

    private void scrollIntoView(View section) {
        scroll.post(() -> {
            int bottom = section.getBottom() + Ui.dp(this, 24);
            int target = Math.max(0, bottom - scroll.getHeight());
            scroll.smoothScrollTo(0, target);
        });
    }

    private void showNote(String msg) {
        if (msg == null || msg.isEmpty()) { resume.setText(""); resume.setVisibility(View.GONE); }
        else { resume.setText(msg); resume.setVisibility(View.VISIBLE); }
    }

    private void showMeta() {
        title.setText(meta.name);
        String lg = meta.logoImage();
        if (lg != null && !lg.equals(shownLogo)) {
            shownLogo = lg;
            Images.load(logo, lg, Ui.dp(this, 380), ok -> title.setVisibility(ok ? View.INVISIBLE : View.VISIBLE), true);
        }
        metaLine.setText(Ui.metaLine(meta.releaseInfo, meta.runtime, meta.genreLine(), Ratings.of(meta)));
        description.setText(meta.description == null ? "" : meta.description);
        boolean waiting = !metaDone && meta.description == null;
        description.setVisibility(waiting ? View.GONE : View.VISIBLE);
        if (waiting != (textSkeleton.getTag() != null)) Skeleton.show(textSkeleton, waiting);
        else if (!waiting) textSkeleton.setVisibility(View.GONE);
        // Synopsis is focusable only when truncated past 3 lines.
        description.post(() -> {
            Layout l = description.getLayout();
            boolean cut = description.getVisibility() == View.VISIBLE && l != null && l.getLineCount() > 0
                && l.getEllipsisCount(l.getLineCount() - 1) > 0;
            description.setFocusable(cut);
            description.setClickable(cut);
        });
        String pic = meta.wideImage();
        if (pic != null && !pic.equals(shownPic) && Store.backdropsOn()) {
            shownPic = pic;
            Images.load(backdrop, pic, getResources().getDisplayMetrics().widthPixels / 2, null, true);
        }
        if (metaDone && !similarAsked) loadSimilar();
        if (metaDone && autoPlay) { autoPlay = false; play.post(() -> playPressed(false)); }

        String yt = meta.trailerId();
        trailerButton.setVisibility(yt != null && canOpenTrailer(yt) ? View.VISIBLE : View.GONE);

        List<String> crew = meta.people(8);
        if (!crew.isEmpty()) {
            if (!crew.equals(shownPeople)) people.set(shownPeople = crew);      // the same names again would lose the focus
            peopleBox.setVisibility(View.VISIBLE);
        } else {
            peopleBox.setVisibility(View.GONE);
        }

        LibraryItem item = Store.libraryItem(id);
        watchedBits = WatchedBits.fromMeta(item == null ? null : item.watchedBits, meta);
        boolean inLib = item != null && !item.removed;
        if (!libBusy) { libButton.setText(inLib ? "In Library" : "Add to Library"); Ui.setIcon(libButton, inLib ? R.drawable.ic_check : R.drawable.ic_plus); }
        boolean series = !meta.videos.isEmpty() && "series".equals(type);
        if (series) {
            Video next = Sources.nextEpisode(meta, item);
            boolean resumes = next != null && item != null && next.id.equals(item.videoId) && item.timeOffset >= 1000;
            if (next == null) play.setText("Play");
            else if (resumes) play.setText("Resume S" + next.season + " E" + next.episode + " · " + clock((long) item.timeOffset));
            else play.setText("Play S" + next.season + " E" + next.episode);
            startOverButton.setVisibility(resumes ? View.VISIBLE : View.GONE);
            showSeasons(next);
            if (episodesView.getVisibility() == View.VISIBLE) {
                episodes.notifyItemRangeChanged(0, episodes.getItemCount());     // rows stay in place, so the focus does too
                updateUnwatchedButton();
            }
        } else {
            boolean resumes = item != null && item.timeOffset >= 1000;
            play.setText(resumes ? "Resume · " + clock((long) item.timeOffset) : "Play");
            startOverButton.setVisibility(resumes ? View.VISIBLE : View.GONE);
        }
    }

    private boolean canOpenTrailer(String ytId) {
        Intent i = trailerIntent(ytId);
        return i.resolveActivity(getPackageManager()) != null;
    }

    private static Intent trailerIntent(String ytId) {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + ytId));
    }

    private void openTrailer() {
        String yt = meta.trailerId();
        if (yt == null) return;
        try { startActivity(trailerIntent(yt)); } catch (Exception ignored) { }
    }

    private void openPersonSearch(String name) {
        startActivity(new Intent(this, BrowseActivity.class)
            .putExtra(BrowseActivity.MODE, BrowseActivity.SEARCH)
            .putExtra(BrowseActivity.QUERY, name));
    }

    private void loadSimilar() {
        similarAsked = true;
        if (!Features.on("similar")) return;
        if (!meta.imdb() || !("movie".equals(type) || "series".equals(type))) return;
        MetaItem me = meta;
        List<String> urls = Similar.urls(me);
        if (urls.isEmpty()) return;
        similarTitle.setText("More like this");
        similarBox.setVisibility(View.VISIBLE);
        similarList.setVisibility(View.GONE);
        Skeleton.show(similarSkeleton, true);
        App.io().execute(() -> {
            List<List<MetaItem>> lists = new ArrayList<>();
            List<Future<List<MetaItem>>> jobs = new ArrayList<>();
            for (String u : urls) jobs.add(App.io().submit(() -> Api.metasAt(u, 8000)));
            for (Future<List<MetaItem>> j : jobs) { try { lists.add(j.get(10, java.util.concurrent.TimeUnit.SECONDS)); } catch (Exception ignored) { } }
            for (List<MetaItem> l : lists) Ratings.remember(l);
            List<MetaItem> picks = Similar.pick(me, lists);
            App.main(() -> {
                if (isFinishing()) return;
                Skeleton.show(similarSkeleton, false);
                if (picks.isEmpty()) { similarBox.setVisibility(View.GONE); return; }
                similarList.setVisibility(View.VISIBLE);
                similarList.setAdapter(new io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter(this, 0,
                    new io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows.Row("More like this", picks, null),
                    new io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter.Listener() {
                        @Override public void onFocus(int row, int position, MetaItem item) {
                            String yr = item.releaseInfo != null && item.releaseInfo.length() >= 4 ? item.releaseInfo.substring(0, 4) : null;
                            similarTitle.setText("More like this  ·  " + item.name + (yr != null ? " (" + yr + ")" : ""));
                            scrollIntoView(similarBox);
                        }
                        @Override public void onOpen(int row, int position, MetaItem item) {
                            long now = android.os.SystemClock.uptimeMillis();
                            if (now - lastPlay < 1000) return;
                            lastPlay = now;
                            startActivity(new Intent(DetailActivity.this, DetailActivity.class)
                                .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
                                .putExtra("poster", item.poster).putExtra("background", item.background));
                        }
                        @Override public boolean onLongPress(int row, int position, MetaItem item) {
                            Choice.cardActions(DetailActivity.this, item, null);
                            return true;
                        }
                    }, 110));
            });
        });
    }

    private void toggleLibrary() {
        if (libBusy) return;
        LibraryItem item = Store.libraryItem(id);
        boolean add = item == null || item.removed;
        libBusy = true;
        libButton.setText(add ? "Adding…" : "Removing…");
        App.io().execute(() -> {
            boolean ok;
            try {
                JSONObject changed = LibraryEdit.setAdded(Store.api().libraryItem(id), meta, add, System.currentTimeMillis());
                Store.api().putLibraryItem(changed);
                Store.library = LibraryItem.replace(Store.library, LibraryItem.parse(changed));
                ok = true;
            } catch (Exception e) { ok = false; }
            boolean done = ok;
            App.main(() -> {
                libBusy = false;
                showMeta();
                if (!done) showNote(add ? "Couldn't add it. Try again." : "Couldn't remove it. Try again.");
            });
        });
    }

    private void showSeasons(Video next) {
        List<Integer> list = Sources.seasons(meta);
        if (!list.equals(shownSeasons)) seasons.set(shownSeasons = list);
        episodesButton.setVisibility(View.VISIBLE);
        if (seasonShown == Integer.MIN_VALUE && !list.isEmpty()) showSeason(Sources.initialSeason(meta, Store.libraryItem(id)));
    }

    private void showSeason(int season) {
        if (season == seasonShown) return;
        seasonShown = season;
        List<Video> list = new ArrayList<>();
        for (Video v : Sources.episodes(meta)) if (v.season == season) list.add(v);
        boolean wantCompact = list.size() >= 30;
        if (wantCompact != compactEpisodes) {
            compactEpisodes = wantCompact;
            episodes = buildEpisodeAdapter(compactEpisodes);
            episodeList.setAdapter(episodes);
        }
        episodes.set(list);
        lastEpisode = 0;
        seasonLabel();
        updateUnwatchedButton();
        seasonNote.setText("");
        // Only the colours change: redrawing the list here would drop the focus from the season being moved to.
        for (int i = 0; i < seasonList.getChildCount(); i++) {
            View row = seasonList.getChildAt(i);
            int p = seasonList.getChildAdapterPosition(row);
            if (p >= 0) {
                int s = seasons.get(p);
                row.setBackground(seasonFill(s));
                if (row instanceof LinearLayout && ((LinearLayout) row).getChildCount() >= 2) {
                    ((TextView) ((LinearLayout) row).getChildAt(1)).setTextColor(Ui.onFocus(s == seasonShown ? 0xCCFFFFFF : Ui.TEXT_DIM));
                }
            }
        }
        episodeList.scrollToPosition(0);
    }

    private android.graphics.drawable.Drawable seasonFill(int season) {
        return Ui.fill(this, season == seasonShown ? Ui.NAV_CURRENT : 0x00000000, Ui.FOCUS, Ui.RADIUS);
    }

    private void focusEpisode(int at) {
        RecyclerView.ViewHolder on = episodeList.findViewHolderForAdapterPosition(at);
        if (on != null && on.itemView.getTop() >= 0 && on.itemView.getBottom() <= episodeList.getHeight()) { on.itemView.requestFocus(); return; }
        ((LinearLayoutManager) episodeList.getLayoutManager()).scrollToPositionWithOffset(at, 0);
        episodeList.post(() -> {
            RecyclerView.ViewHolder h = episodeList.findViewHolderForAdapterPosition(at);
            if (h != null) h.itemView.requestFocus();
        });
    }

    static String clock(long ms) {
        long s = ms / 1000, h = s / 3600, m = s % 3600 / 60;
        s %= 60;
        return h > 0 ? String.format(java.util.Locale.US, "%d:%02d:%02d", h, m, s) : String.format(java.util.Locale.US, "%d:%02d", m, s);
    }

    // ---- Sources ---------------------------------------------------------------------------

    private void playPressed(boolean startOver) {
        if ("series".equals(type)) {
            if (meta.videos.isEmpty()) {
                if (metaDone) { showNote("Couldn't find episodes. Trying again…"); metaDone = false; loadMeta(); }
                else showNote("Getting episodes…");
                return;
            }
            Video next = Sources.nextEpisode(meta, Store.libraryItem(id));
            if (Store.instantPlay()) instantPlay(next, startOver, startOver ? startOverButton : play);
            else openSources(next, startOver ? startOverButton : play, startOver);
        } else {
            if (Store.instantPlay()) instantPlay(null, startOver, startOver ? startOverButton : play);
            else openSources(null, startOver ? startOverButton : play, startOver);
        }
    }

    private void openPrimarySources(boolean startOver, View from) {
        if ("series".equals(type)) {
            if (meta.videos.isEmpty()) {
                if (metaDone) { showNote("Couldn't find episodes. Trying again…"); metaDone = false; loadMeta(); }
                else showNote("Getting episodes…");
                return;
            }
            openSources(Sources.nextEpisode(meta, Store.libraryItem(id)), from, startOver);
        } else {
            openSources(null, from, startOver);
        }
    }

    /** Instant Play: asks the user's own addons for up to 4 s, picks the best fit, or falls back to the Sources panel. */
    private void instantPlay(Video video, boolean startOver, View from) {
        if (instantJob != null) instantJob.cancel(true);
        String videoId = video == null ? id : video.id;
        String prefQ = App.prefs().getString("preferredQuality", "");
        String prefLangRaw = App.prefs().getString("preferredLanguages", "");
        List<String> prefLangs = new ArrayList<>();
        for (String l : prefLangRaw.split("[,\\n]")) if (!l.trim().isEmpty()) prefLangs.add(l.trim());

        AtomicBoolean finished = new AtomicBoolean(false);
        AtomicReference<List<StreamItem>> latest = new AtomicReference<>(Collections.emptyList());
        Choice.Progress prog = Choice.progress(this, meta.name != null ? meta.name : "Instant Play",
            "Picking a source from your addons…", () -> {
                finished.set(true);
                if (instantJob != null) instantJob.cancel(true);
            });

        Runnable finish = () -> {
            if (!finished.compareAndSet(false, true)) return;
            if (instantJob != null) instantJob.cancel(true);
            if (isFinishing() || isDestroyed()) return;
            prog.close();
            List<StreamItem> loaded = latest.get();
            StreamItem pick = SourceTools.pickBest(loaded, prefQ, prefLangs);
            if (pick != null) { allSources = loaded; playSource(pick, video, startOver); }
            else openSources(video, from, startOver);
        };
        App.mainDelayed(finish, 4000);
        instantJob = App.io().submit(() -> Sources.load(Store.api(), Store.addons, type, videoId, (list, done) -> {
            if (finished.get()) return;
            latest.set(list);
            if (done) App.main(finish);
        }));
    }

    private void openSources(Video video, View from, boolean startOver) {
        opener = from;
        panelVideo = video;
        panelStartOver = startOver;
        String videoId = video == null ? id : video.id;
        panelTitle.setText(video == null ? meta.name : "S" + video.season + " E" + video.episode + (video.title == null ? "" : " · " + video.title));
        panelMessage.setText("");
        panelMessage.setVisibility(View.GONE);
        sources.set(new ArrayList<>());
        allSources = new ArrayList<>();
        sourceQuery = "";
        sourceQuick = "all";
        sourceLabels();
        styleQuickBar();
        Skeleton.show(sourceSkeleton, true);
        sourceList.setVisibility(View.GONE);
        panelOverlay.setVisibility(View.VISIBLE);
        content.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        episodesView.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);     // a list update in the panel must not move focus to a season
        panel.setFocusable(true);
        panel.requestFocus();
        if (sourcesJob != null) sourcesJob.cancel(true);
        sourcesJob = App.io().submit(() -> Sources.load(Store.api(), Store.addons, type, videoId, (list, done) -> App.main(() -> {
            if (panelOverlay.getVisibility() != View.VISIBLE || panelVideo != video) return;
            if (list.isEmpty()) {
                if (done) {
                    Skeleton.show(sourceSkeleton, false);
                    panelMessage.setText("No sources found in your addons. Press Back to return.");
                    panelMessage.setVisibility(View.VISIBLE);
                }
                return;
            }
            Skeleton.show(sourceSkeleton, false);
            sourceList.setVisibility(View.VISIBLE);
            allSources = list;
            showSources(true);
        })));
    }

    /** Applies quick pill, sort, filters and search to allSources. takeFocus: move focus into the list (first load). */
    private void showSources(boolean takeFocus) {
        if (allSources.isEmpty()) return;
        List<StreamItem> quick = SourceTools.quickFilter(allSources, sourceQuick);
        List<StreamItem> list = SourceTools.sort(SourceTools.filter(quick, sourceFilters, sourceQuery), sourceSort);
        boolean filtering = !sourceFilters.isEmpty() || !sourceQuery.trim().isEmpty() || !"all".equals(sourceQuick);
        panelMessage.setText(list.isEmpty() ? "No sources match. Change the filters or the search."
            : list.size() + " of " + allSources.size() + " sources");
        panelMessage.setVisibility(filtering || list.isEmpty() ? View.VISIBLE : View.GONE);
        if (sameAsShown(list)) return;     // nothing new (the final update): redrawing would drop the focus
        // A slower addon's sources go above in addon order: keep focus on the source that had it.
        View f = sourceList.getFocusedChild();
        int at = f == null ? -1 : sourceList.getChildAdapterPosition(f);
        StreamItem focused = at >= 0 && at < sources.getItemCount() ? sources.get(at) : null;
        boolean inList = f != null;
        sources.set(list);
        if (list.isEmpty()) return;
        int want = focused == null ? 0 : Math.max(0, list.indexOf(focused));
        sourceList.scrollToPosition(want);
        if (!takeFocus && !inList) return;      // focus is on the toolbar: leave it there
        sourceList.post(() -> {
            RecyclerView.ViewHolder h = sourceList.findViewHolderForAdapterPosition(want);
            if (h != null) h.itemView.requestFocus();
        });
    }

    private View sourceToolbar() {
        sourceSort = App.prefs().getString("sources.sort", "");        // "" = the addons' own order
        if (sourceSort.isEmpty()) sourceSort = null;
        String saved = App.prefs().getString("sources.filters", "");
        for (String f : saved.split("\n")) if (!f.isEmpty()) sourceFilters.add(f);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, Ui.dp(this, 14), 0, 0);
        sortButton = Ui.dropdown(Ui.filterChip(this, R.drawable.ic_arrow_down_wide_narrow));
        filterButton = Ui.dropdown(Ui.filterChip(this, R.drawable.ic_list_filter));
        Ui.onOk(sortButton, this::pickSourceSort);
        Ui.onOk(filterButton, this::pickSourceFilters);

        searchButton = Ui.filterChip(this, R.drawable.ic_search);
        searchButton.setContentDescription("Search sources");
        searchButton.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 12), 0);
        searchButton.setCompoundDrawablePadding(0);
        Ui.onOk(searchButton, this::openSourceSearch);

        searchClearButton = Ui.filterChip(this, R.drawable.ic_x);
        searchClearButton.setContentDescription("Clear search");
        searchClearButton.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 10), 0);
        searchClearButton.setCompoundDrawablePadding(0);
        searchClearButton.setVisibility(View.GONE);
        Ui.onOk(searchClearButton, () -> {
            sourceQuery = "";
            sourceLabels();
            showSources(false);
            searchButton.requestFocus();
        });

        bar.addView(sortButton, new LinearLayout.LayoutParams(-2, -2));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2);
        fp.leftMargin = Ui.dp(this, 8);
        bar.addView(filterButton, fp);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.leftMargin = Ui.dp(this, 8);
        bar.addView(searchButton, sp);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
        cp.leftMargin = Ui.dp(this, 6);
        bar.addView(searchClearButton, cp);
        sourceLabels();
        if (!Features.on("sourceTools")) { sourceSort = null; sourceFilters.clear(); bar.setVisibility(View.GONE); }
        return bar;
    }

    private View buildQuickBar() {
        quickBar = new LinearLayout(this);
        quickBar.setOrientation(LinearLayout.HORIZONTAL);
        quickBar.setPadding(0, Ui.dp(this, 10), 0, 0);
        String[] labels = {"All", "4K", "1080p", "Direct"};
        for (int i = 0; i < labels.length; i++) {
            final String mode = quickModes[i];
            TextView pill = Ui.filterChip(this, 0);
            pill.setMinHeight(Ui.dp(this, 30));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            quickBar.addView(pill, lp);
            pill.setText(labels[i]);
            Ui.onOk(pill, () -> {
                sourceQuick = mode;
                styleQuickBar();
                showSources(false);
            });
            quickPills.add(pill);
        }
        styleQuickBar();
        return quickBar;
    }

    private void styleQuickBar() {
        for (int i = 0; i < quickPills.size(); i++) {
            Ui.setChipActive(quickPills.get(i), quickModes[i].equals(sourceQuick));
        }
    }

    private void openSourceSearch() {
        Choice.text(this, "Search sources", "Filter by release name, group, or codec.", sourceQuery, "e.g. 1080p x265", "Search", null, q -> {
            sourceQuery = q;
            sourceLabels();
            showSources(false);
        });
    }

    private void sourceLabels() {
        int at = Arrays.asList(SourceTools.SORT_IDS).indexOf(sourceSort);
        sortButton.setText(at < 0 ? "Sort" : SourceTools.SORT_SHORT[at]);
        Ui.setIcon(sortButton, at < 0 ? R.drawable.ic_arrow_down_wide_narrow : R.drawable.ic_check);
        Ui.setChipActive(sortButton, at >= 0);
        filterButton.setText(sourceFilters.isEmpty() ? "Filters" : "Filters · " + sourceFilters.size());
        Ui.setIcon(filterButton, sourceFilters.isEmpty() ? R.drawable.ic_list_filter : R.drawable.ic_check);
        Ui.setChipActive(filterButton, !sourceFilters.isEmpty());
        boolean hasQuery = !sourceQuery.trim().isEmpty();
        Ui.setChipActive(searchButton, hasQuery);
        searchClearButton.setVisibility(hasQuery ? View.VISIBLE : View.GONE);
    }

    private void pickSourceSort() {
        List<String> options = new ArrayList<>();
        options.add("Addon order");
        options.addAll(Arrays.asList(SourceTools.SORT_LABELS));
        int now = Arrays.asList(SourceTools.SORT_IDS).indexOf(sourceSort) + 1;
        Choice.show(this, "Sort sources", options, now, i -> {
            sourceSort = i == 0 ? null : SourceTools.SORT_IDS[i - 1];
            App.prefs().edit().putString("sources.sort", sourceSort == null ? "" : sourceSort).apply();
            sourceLabels();
            showSources(false);
        });
    }

    private void pickSourceFilters() {
        List<SourceTools.Chip> chips = SourceTools.chips(allSources, sourceFilters);
        if (chips.isEmpty()) { panelMessage.setText("Nothing to filter by in these sources."); panelMessage.setVisibility(View.VISIBLE); return; }
        List<String> labels = new ArrayList<>();
        boolean[] on = new boolean[chips.size()];
        for (int i = 0; i < chips.size(); i++) {
            SourceTools.Chip c = chips.get(i);
            labels.add(c.group.equals("Languages") ? c.label + "  ·  Language" : c.label);
            on[i] = sourceFilters.contains(c.id);
        }
        Choice.multi(this, "Filter sources", labels, on, (i, isOn) -> {
            if (isOn) sourceFilters.add(chips.get(i).id); else sourceFilters.remove(chips.get(i).id);
            App.prefs().edit().putString("sources.filters", String.join("\n", sourceFilters)).apply();
            sourceLabels();
            showSources(false);
        });
    }

    private boolean sameAsShown(List<StreamItem> list) {
        if (list.size() != sources.getItemCount()) return false;
        for (int i = 0; i < list.size(); i++) if (list.get(i) != sources.get(i)) return false;
        return true;
    }

    private void closeSources() {
        if (sourcesJob != null) sourcesJob.cancel(true);
        Skeleton.show(sourceSkeleton, false);
        panelOverlay.setVisibility(View.GONE);
        panel.setFocusable(false);
        content.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        episodesView.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (opener != null && opener.isAttachedToWindow()) opener.requestFocus();
        else if (episodesView.getVisibility() == View.VISIBLE) focusEpisode(lastEpisode);
        else play.requestFocus();
    }

    private String panelVideoId() { return panelVideo == null ? id : panelVideo.id; }

    /** Starts downloading this source (once per video: a second press opens Downloads). */
    private void download(StreamItem s, TextView button) {
        if (Downloads.get().of(panelVideoId()) != null) { startActivity(new Intent(this, DownloadsActivity.class)); return; }
        Video v = panelVideo;
        Runnable add = () -> {
            Downloads.get().add(meta, panelVideoId(), v == null ? null : Download.episodeLabel(v.season, v.episode), s);
            Ui.setIcon(button, R.drawable.ic_check);
            for (int i = 0; i < sourceList.getChildCount(); i++) {
                View row = sourceList.getChildAt(i);
                if (row instanceof LinearLayout && ((LinearLayout) row).getChildCount() == 2)
                    Ui.setIcon((TextView) ((LinearLayout) row).getChildAt(1), R.drawable.ic_check);
            }
            panelMessage.setText("Downloading. See it in Downloads, at the top of the page.");
            panelMessage.setVisibility(View.VISIBLE);
        };
        if (s.infoHash == null) { add.run(); return; }
        Server.ensureRunning(this, add, () -> {
            panelMessage.setText("Stremio's streaming server isn't running, so torrents can't be downloaded now.");
            panelMessage.setVisibility(View.VISIBLE);
        });
    }

    private void playSource(StreamItem s, Video video, boolean startOver) {
        String videoId = video == null ? id : video.id;
        LibraryItem item = Store.libraryItem(id);
        long resumeMs = !startOver && item != null && item.timeOffset > 0 && (video == null || videoId.equals(item.videoId)) ? (long) item.timeOffset : 0;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastPlay < 1500) return;          // a double OK must not open two players
        lastPlay = now;
        Playback.current = new Playback(meta, videoId, s, resumeMs, allSources);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    private void focusCurrentSeason() {
        int at = seasons.indexOf(seasonShown);
        RecyclerView.ViewHolder h = at < 0 ? null : seasonList.findViewHolderForAdapterPosition(at);
        if (h != null) h.itemView.requestFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        boolean panelOpen = panelOverlay.getVisibility() == View.VISIBLE;
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && !panelOpen && episodesView.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_UP) closeEpisodes();
            return true;
        }
        // Seasons and episodes: Right goes to the episode last focused in this season, Left to the season shown,
        // whatever lines up on screen (the episode list may be scrolled far from the season rows).
        if (e.getAction() == KeyEvent.ACTION_DOWN && !panelOpen && episodesView.getVisibility() == View.VISIBLE) {
            View f = getCurrentFocus();
            int code = e.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT && f != null && f.getParent() == seasonList && episodes.getItemCount() > 0) {
                focusEpisode(Math.min(lastEpisode, episodes.getItemCount() - 1));
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT && f != null && f.getParent() == episodeList) {
                focusCurrentSeason();
                return true;
            }
            // The season bar (Download Season + Jump to unwatched), above the first episode.
            boolean up = code == KeyEvent.KEYCODE_DPAD_UP;
            if (up && f != null && f.getParent() == episodeList && episodeList.getChildAdapterPosition(f) == 0 && seasonBar.getVisibility() == View.VISIBLE) {
                if (seasonButton.getVisibility() == View.VISIBLE) seasonButton.requestFocus();
                else if (unwatchedButton.getVisibility() == View.VISIBLE) unwatchedButton.requestFocus();
                return true;
            }
            if (f == seasonButton) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) { focusCurrentSeason(); return true; }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    if (unwatchedButton.getVisibility() == View.VISIBLE) unwatchedButton.requestFocus();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) { focusEpisode(0); return true; }
                if (up) return true;
            }
            if (f == unwatchedButton) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    if (seasonButton.getVisibility() == View.VISIBLE) seasonButton.requestFocus();
                    else focusCurrentSeason();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) { focusEpisode(0); return true; }
                if (up || code == KeyEvent.KEYCODE_DPAD_RIGHT) return true;
            }
            // The ends of both lists: stay put instead of jumping into the other list.
            if (f != null && (f.getParent() == seasonList || f.getParent() == episodeList)) {
                RecyclerView in = (RecyclerView) f.getParent();
                int p = in.getChildAdapterPosition(f);
                if (code == KeyEvent.KEYCODE_DPAD_UP && p == 0) return true;
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && p == in.getAdapter().getItemCount() - 1) return true;
            }
        }
        // Sources panel: Up from item 0 always goes to Sort; Back closes the panel.
        if (panelOpen && e.getAction() == KeyEvent.ACTION_DOWN) {
            View f = getCurrentFocus();
            int code = e.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_UP && f != null) {
                View row = f.getParent() == sourceList ? f : (f.getParent() instanceof View && ((View) f.getParent()).getParent() == sourceList ? (View) f.getParent() : null);
                if (row != null && sourceList.getChildAdapterPosition(row) == 0) {
                    if (sortButton.getVisibility() == View.VISIBLE) sortButton.requestFocus();
                    else if (!quickPills.isEmpty()) quickPills.get(0).requestFocus();
                    return true;
                }
                if (f.getParent() == quickBar && sortButton.getVisibility() == View.VISIBLE) {
                    sortButton.requestFocus();
                    return true;
                }
            }
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && panelOpen) {
            if (e.getAction() == KeyEvent.ACTION_UP) closeSources();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    private final Runnable libraryCame = this::showMeta;

    @Override protected void onStart() {
        super.onStart();
        Store.onLibrary = libraryCame;
    }

    @Override protected void onStop() {
        super.onStop();
        if (Store.onLibrary == libraryCame) Store.onLibrary = null;
    }

    @Override protected void onRestart() {
        super.onRestart();
        showMeta();          // progress may have changed in the player
    }
}
