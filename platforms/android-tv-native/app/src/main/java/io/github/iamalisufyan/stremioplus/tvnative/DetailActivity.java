package io.github.iamalisufyan.stremioplus.tvnative;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import io.github.iamalisufyan.stremioplus.tvnative.data.Addon;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryEdit;
import io.github.iamalisufyan.stremioplus.tvnative.data.LibraryItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Ratings;
import io.github.iamalisufyan.stremioplus.tvnative.data.MetaItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Server;
import io.github.iamalisufyan.stremioplus.tvnative.data.Download;
import io.github.iamalisufyan.stremioplus.tvnative.data.Api;
import io.github.iamalisufyan.stremioplus.tvnative.data.Similar;
import io.github.iamalisufyan.stremioplus.tvnative.data.SourceText;
import io.github.iamalisufyan.stremioplus.tvnative.data.SourceTools;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Choice;
import io.github.iamalisufyan.stremioplus.tvnative.data.Sources;
import io.github.iamalisufyan.stremioplus.tvnative.data.StreamItem;
import io.github.iamalisufyan.stremioplus.tvnative.data.Video;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Images;
import io.github.iamalisufyan.stremioplus.tvnative.ui.ListAdapter;
import io.github.iamalisufyan.stremioplus.tvnative.ui.Ui;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;

/** A movie or series: picture, details, Play; series also get seasons and episodes. Sources open on the right. */
public final class DetailActivity extends Activity {
    private String type, id;
    private MetaItem meta;
    private ImageView backdrop, logo;
    private TextView title, metaLine, description, play, libButton, resume;
    private boolean libBusy;
    private String shownLogo, shownPic;
    private LinearLayout content, seriesBox, similarBox;
    /** Episodes, on their own screen as on Netflix: seasons on the left, episodes listed on the right. */
    private FrameLayout episodesView;
    private TextView episodesButton, eTitle, eMeta;
    private ImageView eLogo;
    private RecyclerView similarList;
    private android.widget.ScrollView scroll;
    private boolean similarAsked;
    private ListAdapter<Integer> seasons;
    private ListAdapter<Video> episodes;
    private RecyclerView episodeList;
    private FrameLayout panel;
    private TextView panelTitle, panelMessage;
    private ListAdapter<StreamItem> sources;
    private RecyclerView sourceList;
    private View opener;
    private Video panelVideo;
    private Future<?> sourcesJob;
    private int seasonShown = Integer.MIN_VALUE;
    private long lastPlay;
    /** Everything the addons sent for the open video; the list shows it sorted, filtered and searched. */
    private List<StreamItem> allSources = new ArrayList<>();
    private TextView sortButton, filterButton;
    private android.widget.EditText sourceSearch;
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
        root.setBackgroundColor(Ui.BG);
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
        content.setPadding(pad, Ui.dp(this, 48), 0, Ui.dp(this, 24));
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
        content.addView(heading, new LinearLayout.LayoutParams(w / 2, Ui.dp(this, 120)));
        content.addView(metaLine);
        content.addView(description, new LinearLayout.LayoutParams(w * 45 / 100, -2));

        LinearLayout buttons = new LinearLayout(this);
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.setPadding(0, Ui.dp(this, 24), 0, Ui.dp(this, 20));
        play = Ui.button(this, "Play", R.drawable.ic_play, true);
        Ui.onOk(play, this::playPressed);
        play.setOnFocusChangeListener((v, has) -> { if (has) scroll.smoothScrollTo(0, 0); });
        buttons.addView(play);
        episodesButton = Ui.button(this, "Episodes", R.drawable.ic_list_video, false);
        episodesButton.setVisibility(View.GONE);
        Ui.onOk(episodesButton, this::openEpisodes);
        LinearLayout.LayoutParams ebp = new LinearLayout.LayoutParams(-2, -2);
        ebp.leftMargin = Ui.dp(this, 8);
        buttons.addView(episodesButton, ebp);
        libButton = Ui.button(this, "Add to Library", R.drawable.ic_plus, false);
        Ui.onOk(libButton, this::toggleLibrary);
        LinearLayout.LayoutParams lbp = new LinearLayout.LayoutParams(-2, -2);
        lbp.leftMargin = Ui.dp(this, 8);
        buttons.addView(libButton, lbp);
        resume = Ui.text(this, Ui.META, Ui.TEXT_DIM, false, 1);
        resume.setPadding(Ui.dp(this, 20), 0, 0, 0);
        buttons.addView(resume);
        content.addView(buttons);

        // More like this, as the mod adds it to Stremio's title page.
        similarBox = new LinearLayout(this);
        similarBox.setOrientation(LinearLayout.VERTICAL);
        similarBox.setVisibility(View.GONE);
        similarBox.setClipChildren(false);
        similarBox.setClipToPadding(false);
        similarBox.setPadding(0, Ui.dp(this, 16), 0, 0);
        TextView similarTitle = Ui.text(this, Ui.ROW, Ui.FOCUS, true, 1);
        similarTitle.setText("More like this");
        similarBox.addView(similarTitle);
        similarList = new RecyclerView(this);
        similarList.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        similarList.setItemAnimator(null);
        similarList.setClipChildren(false);
        similarList.setClipToPadding(false);
        similarList.setPadding(0, Ui.dp(this, 10), pad, Ui.dp(this, 10));
        similarBox.addView(similarList, new LinearLayout.LayoutParams(-1, -2));
        content.addView(similarBox, new LinearLayout.LayoutParams(-1, -2));

        scroll = new android.widget.ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(false);
        scroll.setFillViewport(true);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        buildEpisodes(w, h);

        // Sources, on the right.
        panel = new FrameLayout(this);
        panel.setBackgroundColor(0xFA121022);
        panel.setVisibility(View.GONE);
        LinearLayout pbox = new LinearLayout(this);
        pbox.setOrientation(LinearLayout.VERTICAL);
        pbox.setPadding(Ui.dp(this, 28), Ui.dp(this, 32), Ui.dp(this, 28), 0);
        TextView heading2 = Ui.text(this, Ui.SMALL, Ui.TEXT_DIM, true, 1);
        heading2.setText("SOURCES");
        heading2.setLetterSpacing(0.12f);
        heading2.setPadding(0, 0, 0, Ui.dp(this, 6));
        pbox.addView(heading2);
        panelTitle = Ui.text(this, 20, Ui.FOCUS, true, 2);
        pbox.addView(panelTitle);
        pbox.addView(sourceToolbar(), new LinearLayout.LayoutParams(-1, -2));
        panelMessage = Ui.text(this, Ui.BODY, Ui.TEXT_DIM, false, 3);
        panelMessage.setPadding(0, Ui.dp(this, 16), 0, 0);
        pbox.addView(panelMessage);
        sourceList = new RecyclerView(this);
        sourceList.setLayoutManager(new LinearLayoutManager(this));
        sourceList.setItemAnimator(null);
        sourceList.setClipToPadding(false);
        sourceList.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 32));
        sources = new ListAdapter<>(parent -> sourceRow(), (v, s, p) -> {
            LinearLayout row = (LinearLayout) ((LinearLayout) v).getChildAt(0);
            TextView dl = (TextView) ((LinearLayout) v).getChildAt(1);
            dl.setTag(s);
            Ui.setIcon(dl, Downloads.get().of(panelVideoId()) != null ? R.drawable.ic_check : R.drawable.ic_download);
            ((TextView) row.getChildAt(0)).setText(oneLine(s.name));
            SourceText st = SourceText.parse(s.title);
            TextView t = (TextView) row.getChildAt(1);
            t.setText(String.join("\n", st.lines));
            t.setVisibility(st.lines.isEmpty() ? View.GONE : View.VISIBLE);
            LinearLayout chips = (LinearLayout) row.getChildAt(2);
            chips.removeAllViews();
            for (SourceText.Chip c : st.chips) {
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-2, -2);
                cp.rightMargin = Ui.dp(this, 14);
                chips.addView(Ui.chip(this, c.text, chipIcon(c.kind)), cp);
            }
            chips.setVisibility(st.chips.isEmpty() ? View.GONE : View.VISIBLE);
            ((TextView) row.getChildAt(3)).setText(s.addonName);
        }, (s, p) -> playSource(s));
        sourceList.setAdapter(sources);
        pbox.addView(sourceList, new LinearLayout.LayoutParams(-1, -1));
        panel.addView(pbox, new FrameLayout.LayoutParams(-1, -1));
        root.addView(panel, new FrameLayout.LayoutParams(w * 2 / 5, -1, Gravity.END));
        setContentView(root);
        play.requestFocus();
    }

    private void buildEpisodes(int w, int h) {
        episodesView = new FrameLayout(this);
        episodesView.setVisibility(View.GONE);
        episodesView.setClickable(true);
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
        left.addView(eMeta);
        RecyclerView seasonList = new RecyclerView(this);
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
            r.addView(count);
            return r;
        }, (v, season, p) -> {
            LinearLayout r = (LinearLayout) v;
            int n = 0;
            for (Video e : Sources.episodes(meta)) if (e.season == season) n++;
            ((TextView) r.getChildAt(0)).setText(season == 0 ? "Specials" : "Season " + season);
            ((TextView) r.getChildAt(1)).setText(n == 1 ? "1 episode" : n + " episodes");
            // The season shown sits in a grey bar; the focused one turns white.
            r.setBackground(Ui.fill(this, season == seasonShown ? Ui.NAV_CURRENT : 0x00000000, Ui.FOCUS, Ui.RADIUS));
        }, (season, p) -> focusEpisode(0));
        seasons.onFocus = (season, p) -> showSeason(season);
        seasonList.setAdapter(seasons);
        left.addView(seasonList, new LinearLayout.LayoutParams(-1, -2));
        seriesBox.addView(left, new LinearLayout.LayoutParams(Ui.dp(this, 260), -1));

        episodeList = new RecyclerView(this);
        episodeList.setLayoutManager(new LinearLayoutManager(this));
        episodeList.setItemAnimator(null);
        episodeList.setClipToPadding(false);
        episodeList.setPadding(0, Ui.dp(this, 6), pad, h / 2);
        int ew = Ui.dp(this, 228), eh = Ui.dp(this, 128);
        episodes = new ListAdapter<>(parent -> episodeRow(ew, eh), (v, e, p) -> {
            LinearLayout row = (LinearLayout) v;
            FrameLayout thumb = (FrameLayout) row.getChildAt(0);
            Images.load((ImageView) thumb.getChildAt(0), e.thumbnail, ew);
            ((TextView) thumb.getChildAt(2)).setText("Episode " + e.episode);
            LinearLayout text = (LinearLayout) row.getChildAt(1);
            ((TextView) text.getChildAt(0)).setText(e.title == null ? "Episode " + e.episode : e.title);
            TextView about = (TextView) text.getChildAt(1);
            about.setText(e.overview == null ? "" : e.overview);
            about.setVisibility(e.overview == null ? View.GONE : View.VISIBLE);
            TextView when = (TextView) text.getChildAt(2);
            String date = e.released != null && e.released.length() >= 10 ? e.released.substring(0, 10) : null;
            when.setText(date == null ? "" : date);
            when.setVisibility(date == null ? View.GONE : View.VISIBLE);
        }, (e, p) -> openSources(e, episodeList.findViewHolderForAdapterPosition(p) == null ? null : episodeList.findViewHolderForAdapterPosition(p).itemView));
        episodeList.setAdapter(episodes);
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, -1, 1);
        elp.leftMargin = Ui.dp(this, 48);
        seriesBox.addView(episodeList, elp);
        episodesView.addView(seriesBox, new FrameLayout.LayoutParams(-1, -1));
        ((FrameLayout) scroll.getParent()).addView(episodesView, new FrameLayout.LayoutParams(-1, -1));
    }

    private void openEpisodes() {
        if (meta.videos.isEmpty()) return;
        eTitle.setText(meta.name);
        eTitle.setVisibility(View.VISIBLE);
        Images.load(eLogo, meta.logoImage(), Ui.dp(this, 220), ok -> eTitle.setVisibility(ok ? View.INVISIBLE : View.VISIBLE));
        int count = Sources.episodes(meta).size();
        eMeta.setText(Ui.metaLine(meta.releaseInfo, count == 1 ? "1 episode" : count + " episodes"));
        episodesView.setVisibility(View.VISIBLE);
        scroll.setVisibility(View.INVISIBLE);           // only the title's picture stays behind the list
        // Land on the episode Play would play.
        Video next = Sources.nextEpisode(meta, Store.libraryItem(id));
        if (next != null) showSeason(next.season);
        int at = 0;
        for (int i = 0; next != null && i < episodes.getItemCount(); i++) if (episodes.get(i).id.equals(next.id)) at = i;
        focusEpisode(at);
    }

    private void closeEpisodes() {
        episodesView.setVisibility(View.GONE);
        scroll.setVisibility(View.VISIBLE);
        episodesButton.requestFocus();
    }

    /** One episode: its picture with "Episode N" on it, then its name, description and date. */
    private View episodeRow(int w, int h) {
        LinearLayout row = new LinearLayout(this);
        row.setFocusable(true);
        row.setClickable(true);
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 15);
        row.setLayoutParams(lp);
        View card = episodeCard(w, h);
        card.setDuplicateParentStateEnabled(true);          // the white outline follows the row's focus
        row.addView(card, new LinearLayout.LayoutParams(w, h));
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(Ui.dp(this, 18), Ui.dp(this, 4), 0, 0);
        text.addView(Ui.text(this, Ui.BODY, Ui.FOCUS, true, 1));
        TextView about = Ui.text(this, 13, Ui.TEXT_DIM, false, 3);
        about.setLineSpacing(Ui.dp(this, 3), 1f);
        about.setPadding(0, Ui.dp(this, 6), 0, 0);
        text.addView(about);
        TextView when = Ui.text(this, Ui.SMALL, Ui.NAV_IDLE, false, 1);
        when.setPadding(0, Ui.dp(this, 8), 0, 0);
        text.addView(when);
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
        label.setPadding(p, p, p, p);
        card.addView(label, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        return card;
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
        Ui.onOk(dl, () -> { if (dl.getTag() instanceof StreamItem) download((StreamItem) dl.getTag(), dl); });
        dl.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_DPAD_LEFT) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) outer.requestFocus();
            return true;
        });
        outer.addView(dl, new LinearLayout.LayoutParams(-2, -2));
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("sourceDownload")) dl.setVisibility(View.GONE);
        outer.setOnKeyListener((v, k, e) -> {
            if (k != KeyEvent.KEYCODE_DPAD_RIGHT || !outer.isFocused()) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) dl.requestFocus();
            return true;
        });
        row.addView(Ui.text(this, Ui.BODY, Ui.FOCUS, true, 2));            // the addon's name for it ("Torrentio 1080p")
        TextView t = Ui.text(this, 13, Ui.TEXT_DIM, false, 2);              // the file name
        t.setPadding(0, Ui.dp(this, 5), 0, 0);
        row.addView(t);
        LinearLayout chips = new LinearLayout(this);                        // seeders, size, source... with icons
        chips.setPadding(0, Ui.dp(this, 8), 0, 0);
        row.addView(chips);
        TextView a = Ui.text(this, Ui.SMALL, Ui.NAV_IDLE, false, 1);       // which addon
        a.setPadding(0, Ui.dp(this, 8), 0, 0);
        a.setCompoundDrawablesRelative(Ui.icon(this, R.drawable.ic_list_video, 13, Ui.NAV_IDLE), null, null, null);
        a.setCompoundDrawablePadding(Ui.dp(this, 5));
        row.addView(a);
        return outer;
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
        return m;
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
        String pic = meta.wideImage();
        if (pic != null && !pic.equals(shownPic) && io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("speed:backdrops")) {
            shownPic = pic;
            Images.load(backdrop, pic, getResources().getDisplayMetrics().widthPixels / 2, null, true);
        }
        if (metaDone && !similarAsked) loadSimilar();
        if (metaDone && autoPlay) { autoPlay = false; play.post(this::playPressed); }
        LibraryItem item = Store.libraryItem(id);
        boolean inLib = item != null && !item.removed;
        if (!libBusy) { libButton.setText(inLib ? "In Library" : "Add to Library"); Ui.setIcon(libButton, inLib ? R.drawable.ic_check : R.drawable.ic_plus); }
        boolean series = !meta.videos.isEmpty() && "series".equals(type);
        if (series) {
            Video next = Sources.nextEpisode(meta, item);
            play.setText(next == null ? "Play" : "Play S" + next.season + " E" + next.episode);
            boolean resumes = next != null && item != null && next.id.equals(item.videoId) && item.timeOffset >= 1000;
            resume.setText(resumes ? "Resume from " + clock((long) item.timeOffset) : "");
            showSeasons(next);
        } else {
            boolean resumes = item != null && item.timeOffset >= 1000;
            resume.setText(resumes ? "Resume from " + clock((long) item.timeOffset) : "");
        }
    }

    private void loadSimilar() {
        similarAsked = true;
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("similar")) return;
        if (!meta.imdb() || !("movie".equals(type) || "series".equals(type))) return;
        MetaItem me = meta;
        List<String> urls = Similar.urls(me);
        if (urls.isEmpty()) return;
        App.io().execute(() -> {
            List<List<MetaItem>> lists = new ArrayList<>();
            List<Future<List<MetaItem>>> jobs = new ArrayList<>();
            for (String u : urls) jobs.add(App.io().submit(() -> Api.metasAt(u, 8000)));
            for (Future<List<MetaItem>> j : jobs) { try { lists.add(j.get(10, java.util.concurrent.TimeUnit.SECONDS)); } catch (Exception ignored) { } }
            for (List<MetaItem> l : lists) Ratings.remember(l);
            List<MetaItem> picks = Similar.pick(me, lists);
            App.main(() -> {
                if (isFinishing() || picks.isEmpty()) return;
                similarList.setAdapter(new io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter(this, 0,
                    new io.github.iamalisufyan.stremioplus.tvnative.data.HomeRows.Row("More like this", picks, null),
                    new io.github.iamalisufyan.stremioplus.tvnative.ui.PosterAdapter.Listener() {
                        @Override public void onFocus(int row, int position, MetaItem item) { }
                        @Override public void onOpen(int row, int position, MetaItem item) {
                            long now = android.os.SystemClock.uptimeMillis();
                            if (now - lastPlay < 1000) return;
                            lastPlay = now;
                            startActivity(new Intent(DetailActivity.this, DetailActivity.class)
                                .putExtra("type", item.type).putExtra("id", item.id).putExtra("name", item.name)
                                .putExtra("poster", item.poster).putExtra("background", item.background));
                        }
                    }, 110));
                similarBox.setVisibility(View.VISIBLE);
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
                if (!done) resume.setText(add ? "Couldn't add it. Try again." : "Couldn't remove it. Try again.");
            });
        });
    }

    private void showSeasons(Video next) {
        Map<Integer, Boolean> seen = new LinkedHashMap<>();
        for (Video v : Sources.episodes(meta)) seen.put(v.season, true);
        seasons.set(new ArrayList<>(seen.keySet()));
        episodesButton.setVisibility(View.VISIBLE);
        if (seasonShown == Integer.MIN_VALUE) showSeason(next != null ? next.season : seasons.get(0));
    }

    private void showSeason(int season) {
        if (season == seasonShown) return;
        seasonShown = season;
        List<Video> list = new ArrayList<>();
        for (Video v : Sources.episodes(meta)) if (v.season == season) list.add(v);
        episodes.set(list);
        seasons.notifyDataSetChanged();
        episodeList.scrollToPosition(0);
    }

    private void focusEpisode(int at) {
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

    private void playPressed() {
        if ("series".equals(type)) {
            if (meta.videos.isEmpty()) {
                if (metaDone) { resume.setText("Couldn't load the episodes. Trying again…"); metaDone = false; loadMeta(); }
                else resume.setText("Loading episodes…");
                return;
            }
            openSources(Sources.nextEpisode(meta, Store.libraryItem(id)), play);
        } else {
            openSources(null, play);
        }
    }

    private void openSources(Video video, View from) {
        opener = from;
        panelVideo = video;
        String videoId = video == null ? id : video.id;
        panelTitle.setText(video == null ? meta.name : "S" + video.season + " E" + video.episode + (video.title == null ? "" : " · " + video.title));
        panelMessage.setText("Finding sources…");
        panelMessage.setVisibility(View.VISIBLE);
        sources.set(new ArrayList<>());
        allSources = new ArrayList<>();
        sourceSearch.setText("");
        panel.setVisibility(View.VISIBLE);
        content.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        panel.setFocusable(true);
        panel.requestFocus();
        if (sourcesJob != null) sourcesJob.cancel(true);
        sourcesJob = App.io().submit(() -> Sources.load(Store.api(), Store.addons, type, videoId, (list, done) -> App.main(() -> {
            if (panel.getVisibility() != View.VISIBLE || panelVideo != video) return;
            if (list.isEmpty()) { if (done) panelMessage.setText("No sources found in your addons. Press Back to return."); return; }
            allSources = list;
            showSources(true);
        })));
    }

    /** Applies sort, filters and search to allSources. takeFocus: move focus into the list (first load). */
    private void showSources(boolean takeFocus) {
        if (allSources.isEmpty()) return;
        List<StreamItem> list = SourceTools.sort(SourceTools.filter(allSources, sourceFilters,
            sourceSearch.getText().toString()), sourceSort);
        boolean filtering = !sourceFilters.isEmpty() || sourceSearch.getText().toString().trim().length() > 0;
        panelMessage.setText(list.isEmpty() ? "No sources match. Change the filters or the search."
            : list.size() + " of " + allSources.size() + " sources");
        panelMessage.setVisibility(filtering ? View.VISIBLE : View.GONE);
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
        sourceSort = App.prefs().getString("sources.sort", null);
        String saved = App.prefs().getString("sources.filters", "");
        for (String f : saved.split("\n")) if (!f.isEmpty()) sourceFilters.add(f);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, Ui.dp(this, 14), 0, 0);
        sortButton = Ui.dropdown(Ui.filterChip(this, R.drawable.ic_arrow_down_wide_narrow));
        filterButton = Ui.dropdown(Ui.filterChip(this, R.drawable.ic_list_filter));
        Ui.onOk(sortButton, this::pickSourceSort);
        Ui.onOk(filterButton, this::pickSourceFilters);
        sourceSearch = new android.widget.EditText(this);
        sourceSearch.setSingleLine(true);
        sourceSearch.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        sourceSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        sourceSearch.setHint("Search");
        sourceSearch.setMinWidth(Ui.dp(this, 120));
        sourceSearch.setTextSize(14);
        sourceSearch.setTypeface(Ui.font(false));
        sourceSearch.setTextColor(Ui.FOCUS);
        sourceSearch.setHintTextColor(Ui.NAV_IDLE);
        int sh = Ui.dp(this, 12), sv = Ui.dp(this, 8);
        sourceSearch.setPadding(sh, sv, sh, sv);
        sourceSearch.setCompoundDrawablesRelative(Ui.icon(this, R.drawable.ic_search, 16, Ui.NAV_IDLE), null, null, null);
        sourceSearch.setCompoundDrawablePadding(Ui.dp(this, 8));
        sourceSearch.setBackground(Ui.states(this, Ui.SURFACE, Ui.SURFACE_FOCUS, Ui.dp(this, Ui.RADIUS)));
        sourceSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void afterTextChanged(android.text.Editable e) { showSources(false); }
        });
        sourceSearch.setOnFocusChangeListener((v, has) -> {
            if (!has) ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(v.getWindowToken(), 0);
        });
        bar.addView(sortButton);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(-2, -2);
        fp.leftMargin = Ui.dp(this, 8);
        bar.addView(filterButton, fp);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, -2, 1);
        sp.leftMargin = Ui.dp(this, 8);
        bar.addView(sourceSearch, sp);
        sourceLabels();
        if (!io.github.iamalisufyan.stremioplus.tvnative.data.Features.on("sourceTools")) { sourceSort = null; sourceFilters.clear(); bar.setVisibility(View.GONE); }
        return bar;
    }

    private void sourceLabels() {
        int at = java.util.Arrays.asList(SourceTools.SORT_IDS).indexOf(sourceSort);
        sortButton.setText(at < 0 ? "Sort" : SourceTools.SORT_SHORT[at]);
        Ui.setIcon(sortButton, at < 0 ? R.drawable.ic_arrow_down_wide_narrow : R.drawable.ic_check);
        filterButton.setText(sourceFilters.isEmpty() ? "Filters" : "Filters · " + sourceFilters.size());
        Ui.setIcon(filterButton, sourceFilters.isEmpty() ? R.drawable.ic_list_filter : R.drawable.ic_check);
    }

    private void pickSourceSort() {
        List<String> options = new ArrayList<>();
        options.add("Addon order");
        options.addAll(java.util.Arrays.asList(SourceTools.SORT_LABELS));
        int now = java.util.Arrays.asList(SourceTools.SORT_IDS).indexOf(sourceSort) + 1;
        Choice.show(this, "Sort sources", options, now, i -> {
            sourceSort = i == 0 ? null : SourceTools.SORT_IDS[i - 1];
            App.prefs().edit().putString("sources.sort", sourceSort).apply();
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
            labels.add(c.group.equals("Language") ? c.label + "  (audio or subtitles)" : c.label);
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
        panel.setVisibility(View.GONE);
        panel.setFocusable(false);
        content.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        if (opener != null && opener.isAttachedToWindow()) opener.requestFocus(); else play.requestFocus();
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

    private void playSource(StreamItem s) {
        String videoId = panelVideo == null ? id : panelVideo.id;
        LibraryItem item = Store.libraryItem(id);
        long resumeMs = item != null && item.timeOffset > 0 && (panelVideo == null || videoId.equals(item.videoId)) ? (long) item.timeOffset : 0;
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastPlay < 1500) return;          // a double OK must not open two players
        lastPlay = now;
        Playback.current = new Playback(meta, videoId, s, resumeMs);
        startActivity(new Intent(this, PlayerActivity.class));
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && panel.getVisibility() != View.VISIBLE && episodesView.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_UP) closeEpisodes();
            return true;
        }
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && panel.getVisibility() == View.VISIBLE) {
            if (e.getAction() == KeyEvent.ACTION_UP) closeSources();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onRestart() {
        super.onRestart();
        showMeta();          // progress may have changed in the player
    }
}
