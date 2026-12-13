package io.github.iamalisufyan.stremioplus.tvnative.data;

/** One episode of a series (or the single video of a movie). */
public final class Video {
    public final String id, title, released, thumbnail;
    public final int season, episode;
    /** The episode's description, when the addon gives one. */
    public String overview;
    /** The episode's IMDb rating ("8.6"), when the addon gives one. */
    public String rating;
    /** False when the addon left out the season or episode number: Stremio then orders the videos differently. */
    public boolean numbered = true;

    public Video(String id, String title, int season, int episode, String released, String thumbnail) {
        this.id = id; this.title = title; this.season = season; this.episode = episode;
        this.released = released; this.thumbnail = thumbnail;
    }
}
