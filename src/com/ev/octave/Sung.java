package com.ev.octave;

/** Finds a song by a line that is sung in it. Pure Java, tested by test/SungTest.java. */
final class Sung {
    private Sung() {}

    /** Where the words are in a song. */
    static final class Place {
        /** The line, or as much of the next one as was asked for too. */
        final String line;
        /** When it is sung; -1 where the words have no times. */
        final long ms;
        Place(String line, long ms) { this.line = line; this.ms = ms; }
    }

    private static String bare(String s) { return Groups.bare(Groups.plain(s)).trim().replaceAll("\\s+", " "); }

    /** All the words in a row, so that a search can run on over the end of a line. */
    static String bare(Lyrics l) {
        StringBuilder b = new StringBuilder(" ");
        for (Lyrics.Line x : l.lines) { String s = bare(x.text); if (!s.isEmpty()) b.append(s).append(' '); }
        return b.toString();
    }

    /** What to look for in {@link #bare(Lyrics)}; null when it is too short to say anything. It has to start with a whole word; the last one may be half typed. */
    static String look(String typed) {
        String s = bare(typed);
        boolean letters = true; // a few signs say more in Japanese than in English
        for (int i = 0; i < s.length(); i++) letters &= s.charAt(i) < 0x2E80;
        return s.length() < (letters ? 4 : 2) ? null : " " + s;
    }

    static Place find(Lyrics l, String look) {
        if (l == null || look == null) return null;
        int at = bare(l).indexOf(look);
        if (at < 0) return null;
        int end = at + look.length(), from = 0;
        String line = null;
        long ms = -1;
        for (Lyrics.Line x : l.lines) {
            String s = bare(x.text);
            if (s.isEmpty()) continue;
            int to = from + s.length() + 1; // with the space before it
            if (line == null && at < to) { line = x.text; ms = x.ms; }
            else if (line != null && from < end - 1) line += " / " + x.text;
            if (line != null && end <= to) break;
            from = to;
        }
        return line == null ? null : new Place(line, ms);
    }
}
