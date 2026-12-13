package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Stremio's episode watched bitfield (state.watched): "<last video id>:<length>:<base64 of zlib deflated bits>"
 * over the episodes in Stremio's order (stremio-core meta_item.rs: by season and episode, specials last, each id once),
 * LSB-first per byte, anchored on the last watched video when written so new episodes after it don't move the marks.
 * When a stored string can't be parsed or anchored, isWritable() is false so callers never overwrite it.
 */
public final class WatchedBits {
    private static final int MAX_BYTES = 256 * 1024;

    private final List<String> videoIds;
    private final Map<String, Integer> index;
    private final boolean[] bits;
    private final boolean writable;

    private WatchedBits(List<String> videoIds, boolean[] bits, boolean writable) {
        this.videoIds = videoIds;
        this.bits = bits;
        this.writable = writable;
        this.index = new HashMap<>(videoIds.size() * 2);
        for (int i = 0; i < videoIds.size(); i++) index.put(videoIds.get(i), i);
    }

    public static WatchedBits fromMeta(String encoded, MetaItem meta) {
        Set<String> ids = new LinkedHashSet<>();
        if (meta != null) for (Video v : Sources.episodes(meta)) {
            if (!v.numbered) return new WatchedBits(new ArrayList<>(), new boolean[0], false);      // order unknown: never write
            ids.add(v.id);
        }
        return parse(encoded, new ArrayList<>(ids));
    }

    /** Parses a stored state.watched string against videoIds in Stremio's order. */
    public static WatchedBits parse(String encoded, List<String> videoIds) {
        List<String> ids = videoIds == null ? Collections.emptyList() : new ArrayList<>(videoIds);
        boolean[] bits = new boolean[ids.size()];
        if (encoded == null || encoded.trim().isEmpty()) return new WatchedBits(ids, bits, !ids.isEmpty());

        String s = encoded.trim();
        int lastColon = s.lastIndexOf(':');
        if (lastColon <= 0) return new WatchedBits(ids, bits, false);
        int prevColon = s.lastIndexOf(':', lastColon - 1);
        if (prevColon <= 0) return new WatchedBits(ids, bits, false);

        String anchorId = s.substring(0, prevColon);
        String lenStr = s.substring(prevColon + 1, lastColon);
        String b64 = s.substring(lastColon + 1);
        int anchorLen;
        try {
            anchorLen = Integer.parseInt(lenStr);
        } catch (NumberFormatException e) {
            return new WatchedBits(ids, bits, false);
        }
        if (anchorLen <= 0 || b64.isEmpty()) return new WatchedBits(ids, bits, false);

        int anchorIdx = ids.indexOf(anchorId);
        if (anchorIdx < 0) return new WatchedBits(ids, bits, false);

        byte[] raw;
        try {
            byte[] compressed = Base64.getDecoder().decode(b64);
            raw = inflate(compressed, Math.min(MAX_BYTES, Math.max(1024, (anchorLen + 7) / 8 + 64)));
        } catch (Exception e) {
            return new WatchedBits(ids, bits, false);
        }

        // Shift from the stored anchor index (anchorLen - 1) to its current index in videoIds.
        int offset = (anchorLen - 1) - anchorIdx;
        for (int i = 0; i < ids.size(); i++) {
            int oldIdx = i + offset;
            if (oldIdx < 0 || oldIdx >= anchorLen) continue;
            int byteIdx = oldIdx >>> 3;
            if (byteIdx < raw.length && (raw[byteIdx] & (1 << (oldIdx & 7))) != 0) bits[i] = true;
        }
        return new WatchedBits(ids, bits, true);
    }

    /** True when the stored string was empty or understood and anchored; false means never overwrite. */
    public boolean isWritable() { return writable; }

    public boolean isWatched(String videoId) {
        Integer i = index.get(videoId);
        return i != null && bits[i];
    }

    public void setWatched(String videoId, boolean watched) {
        if (!writable) return;
        Integer i = index.get(videoId);
        if (i != null) bits[i] = watched;
    }

    public void setAll(List<String> ids, boolean watched) {
        if (!writable || ids == null) return;
        for (String id : ids) setWatched(id, watched);
    }

    public Set<String> watchedIds() {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < videoIds.size(); i++) if (bits[i]) out.add(videoIds.get(i));
        return out;
    }

    /** Encodes back to Stremio's "<last watched id>:<its position>:<base64>" string; null if not writable or nothing is watched. */
    public String encode() {
        if (!writable || videoIds.isEmpty()) return null;
        int n = videoIds.size(), last = n - 1;
        while (last >= 0 && !bits[last]) last--;
        if (last < 0) return null;
        byte[] raw = new byte[(n + 7) >>> 3];
        for (int i = 0; i < n; i++) {
            if (bits[i]) raw[i >>> 3] |= (byte) (1 << (i & 7));
        }
        byte[] compressed = deflate(raw);
        String b64 = Base64.getEncoder().encodeToString(compressed);
        return videoIds.get(last) + ":" + (last + 1) + ":" + b64;
    }

    private static byte[] deflate(byte[] input) {
        Deflater d = new Deflater();
        try {
            d.setInput(input);
            d.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(16, input.length));
            byte[] buf = new byte[256];
            while (!d.finished()) {
                int n = d.deflate(buf);
                if (n > 0) out.write(buf, 0, n);
            }
            return out.toByteArray();
        } finally {
            d.end();
        }
    }

    private static byte[] inflate(byte[] input, int maxOut) throws DataFormatException {
        Inflater inf = new Inflater();
        try {
            inf.setInput(input);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(maxOut, Math.max(16, input.length * 2)));
            byte[] buf = new byte[256];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0) {
                    if (inf.needsInput() || inf.needsDictionary()) throw new DataFormatException("Truncated zlib stream");
                } else {
                    if (out.size() + n > maxOut) throw new DataFormatException("Inflated data too large");
                    out.write(buf, 0, n);
                }
            }
            return out.toByteArray();
        } finally {
            inf.end();
        }
    }
}
