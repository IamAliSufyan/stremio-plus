package io.github.iamalisufyan.stremioplus.tvnative.data;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A source's text split as the Mac sources list shows it: plain lines (the file name), and the
 * facts addons write with emoji (👤 149 💾 1.41 GB ⚙️ YTS) as chips that get an icon each.
 */
public final class SourceText {
    public static final int SEEDERS = 1, SIZE = 2, SOURCE = 3, LANGUAGE = 4, AUDIO = 5;
    private static final Pattern MARK = Pattern.compile("(👤|👥|💾|📦|⚙️?|🌐|🌍|🔊)");

    public static final class Chip {
        public final int kind; public final String text;
        Chip(int kind, String text) { this.kind = kind; this.text = text; }
    }

    public final List<String> lines = new ArrayList<>();
    public final List<Chip> chips = new ArrayList<>();

    public static SourceText parse(String text) {
        SourceText t = new SourceText();
        if (text == null) return t;
        for (String line : text.split("\n")) {
            Matcher m = MARK.matcher(line);
            if (!m.find()) { if (!line.trim().isEmpty()) t.lines.add(line.trim()); continue; }
            String before = line.substring(0, m.start()).trim();
            if (!before.isEmpty()) t.lines.add(before);
            int kind = kind(m.group(1)), from = m.end();
            while (m.find()) {
                add(t, kind, line.substring(from, m.start()));
                kind = kind(m.group(1));
                from = m.end();
            }
            add(t, kind, line.substring(from));
        }
        return t;
    }

    private static void add(SourceText t, int kind, String text) {
        String s = text.trim();
        if (!s.isEmpty()) t.chips.add(new Chip(kind, s));
    }

    private static int kind(String mark) {
        switch (mark.replace("️", "")) {
            case "👤": case "👥": return SEEDERS;
            case "💾": case "📦": return SIZE;
            case "🌐": case "🌍": return LANGUAGE;
            case "🔊": return AUDIO;
            default: return SOURCE;
        }
    }
}
