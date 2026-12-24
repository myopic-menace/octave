package com.ev.octave;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The words saved inside a music file: MP3 (ID3v2), FLAC, Ogg and Opus, and MP4. Pure Java, tested by test/LyricsTest.java. */
final class Lyrics {
    static final class Line {
        /** When it is sung, or -1 where the file has no times. */
        final long ms;
        final String text;
        Line(long ms, String text) { this.ms = ms; this.text = text; }
    }

    final List<Line> lines;
    final boolean timed;

    private Lyrics(List<Line> lines, boolean timed) { this.lines = lines; this.timed = timed; }

    /** The line being sung at this time; -1 before the first one or without times. */
    int at(long ms) {
        int i = -1;
        if (timed) while (i + 1 < lines.size() && lines.get(i + 1).ms <= ms) i++;
        return i;
    }

    /** As text again, with its times in front where it has them. */
    String text() {
        StringBuilder b = new StringBuilder();
        for (Line l : lines) {
            if (b.length() > 0) b.append('\n');
            if (timed) b.append(String.format(Locale.ROOT, "[%02d:%02d.%02d]", l.ms / 60000, l.ms / 1000 % 60, l.ms % 1000 / 10));
            b.append(l.text);
        }
        return b.toString();
    }

    /** The first line that is sung. */
    String first() { for (Line l : lines) if (!l.text.isEmpty()) return l.text; return ""; }

    // ---------- Text ----------

    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern WORD_STAMP = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");
    private static final Pattern OFFSET = Pattern.compile("\\[offset:\\s*([+-]?\\d{1,7})\\s*\\]", Pattern.CASE_INSENSITIVE);
    /** What LRC files say about themselves. Not "[Chorus: Ines Vale]", which belongs to the words. */
    private static final Pattern LABEL = Pattern.compile("\\[(?:#|ar|al|ti|au|lr|by|re|ve|offset|length|la|id|tool|total|sign|hash|qq|kana|key|encoding|language)\\s*:.*\\]", Pattern.CASE_INSENSITIVE);

    /** Plain words, or words with [1:23.45] in front of each line. Null when there is nothing to show. */
    static Lyrics of(String s) {
        if (s == null) return null;
        String[] rows = s.replace("\uFEFF", "").replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        Matcher o = OFFSET.matcher(s);
        long shift = o.find() ? Long.parseLong(o.group(1).replace("+", "")) : 0;
        List<Line> timed = new ArrayList<Line>(), plain = new ArrayList<Line>();
        for (String r : rows) {
            r = r.trim();
            Matcher m = STAMP.matcher(r);
            List<Long> at = new ArrayList<Long>();
            int end = 0;
            while (m.find() && r.substring(end, m.start()).trim().isEmpty()) { // a chorus can carry several times
                String f = m.group(3);
                long part = f == null ? 0 : Math.round(Integer.parseInt(f) * 1000 / Math.pow(10, f.length()));
                at.add(Math.max(0, (Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2))) * 1000L + part - shift));
                end = m.end();
            }
            String text = WORD_STAMP.matcher(r.substring(end)).replaceAll("").trim();
            for (long ms : at) timed.add(new Line(ms, text));
            if (at.isEmpty() && LABEL.matcher(r).matches()) continue;
            plain.add(new Line(-1, text));
        }
        return timed.size() > 1 ? timed(timed) : plain(plain);
    }

    private static Lyrics timed(List<Line> l) {
        Collections.sort(l, new Comparator<Line>() { @Override public int compare(Line a, Line b) { return Long.compare(a.ms, b.ms); } });
        for (Line x : l) if (!x.text.isEmpty()) return new Lyrics(l, true);
        return null;
    }

    private static Lyrics plain(List<Line> l) {
        while (!l.isEmpty() && l.get(0).text.isEmpty()) l.remove(0);
        while (!l.isEmpty() && l.get(l.size() - 1).text.isEmpty()) l.remove(l.size() - 1);
        return l.isEmpty() ? null : new Lyrics(l, false);
    }

    // ---------- Files ----------

    /** The small file with the words that can lie next to a song: the same name, ending in .lrc. */
    static File beside(File song) { String n = song.getName(); int dot = n.lastIndexOf('.'); return new File(song.getParentFile(), (dot < 0 ? n : n.substring(0, dot)) + ".lrc"); }

    /** The words in the song, or in the file next to it where that one knows the times and the song doesn't. Null when there are none. */
    static Lyrics of(File song) {
        Lyrics in = null;
        try {
            FileInputStream f = new FileInputStream(song);
            try { in = read(f.getChannel()); } finally { f.close(); }
        } catch (IOException e) { /* then there is only the other one */ }
        return with(in, song);
    }
    static Lyrics with(Lyrics in, File song) {
        if (in != null && in.timed) return in;
        Lyrics next = null;
        try { next = of(written(beside(song))); } catch (IOException e) { /* there is none, or Octave may not read it */ }
        return next != null && (in == null || next.timed) ? next : in;
    }
    /** What is written in a small text file. */
    static String written(File f) throws IOException {
        if (f.length() > 1 << 20) throw new IOException("too large");
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] b = bytes(in.getChannel(), 0, f.length());
            if (b.length > 1 && (b[0] == (byte) 0xFF && b[1] == (byte) 0xFE || b[0] == (byte) 0xFE && b[1] == (byte) 0xFF)) return new String(b, StandardCharsets.UTF_16);
            String s = new String(b, StandardCharsets.UTF_8);
            return s.indexOf('\uFFFD') < 0 ? s : new String(b, Charset.forName("windows-1252")); // from an old program
        } finally { in.close(); }
    }

    /** Large enough for a tag with several big pictures in it; anything larger is damaged. */
    private static final int MOST = 32 << 20;

    /** Null when the file holds no words. A damaged file reads as one without words. */
    static Lyrics read(FileChannel f) throws IOException {
        try {
            byte[] head = bytes(f, 0, 12);
            long from = 0;
            Lyrics found = null;
            if (is(head, 0, "ID3")) {
                int size = synchsafe(head, 6);
                found = id3(bytes(f, 10, size), head[3], head[5]);
                from = 10L + size;
                if (found != null) return found;
                head = bytes(f, from, 12); // FLAC files can start with one too
            }
            if (is(head, 0, "fLaC")) return flac(f, from + 4);
            if (is(head, 0, "OggS")) return ogg(f, from);
            if (is(head, 4, "ftyp")) return mp4(f, 0, f.size(), 0);
            return null;
        } catch (RuntimeException e) { // cut off or damaged
            return null;
        }
    }

    private static byte[] bytes(FileChannel f, long at, long n) throws IOException {
        if (n < 0 || n > MOST) throw new IllegalArgumentException("too large");
        ByteBuffer b = ByteBuffer.allocate((int) Math.min(n, Math.max(0, f.size() - at)));
        while (b.hasRemaining()) if (f.read(b, at + b.position()) < 0) break;
        return b.array();
    }

    private static boolean is(byte[] b, int at, String s) {
        if (at + s.length() > b.length) return false;
        for (int i = 0; i < s.length(); i++) if ((b[at + i] & 255) != s.charAt(i)) return false;
        return true;
    }

    private static int be(byte[] b, int at, int n) { int v = 0; for (int i = 0; i < n; i++) v = v << 8 | b[at + i] & 255; return v; }
    private static int synchsafe(byte[] b, int at) { return (b[at] & 127) << 21 | (b[at + 1] & 127) << 14 | (b[at + 2] & 127) << 7 | b[at + 3] & 127; }

    // ID3v2, in front of MP3s

    private static Lyrics id3(byte[] b, int version, int flags) {
        if ((flags & 0x80) != 0 && version < 4) b = joined(b, 0, b.length);
        int at = 0, head = version == 2 ? 6 : 10;
        if ((flags & 0x40) != 0 && version > 2) at = version == 4 ? synchsafe(b, 0) : be(b, 0, 4) + 4;
        Lyrics words = null;
        while (at + head <= b.length && b[at] != 0) {
            int size = version == 2 ? be(b, at + 3, 3) : version == 4 ? synchsafe(b, at + 4) : be(b, at + 4, 4);
            int from = at + head, whole = version == 4 ? be(b, at + 4, 4) : size;
            if (whole > size && whole <= b.length - from && !frame(b, from + size) && frame(b, from + whole)) size = whole; // iTunes wrote it the old way
            int to = from + size;
            if (size < 0 || to > b.length) break;
            boolean sung = is(b, at, version == 2 ? "SLT" : "SYLT"), text = is(b, at, version == 2 ? "ULT" : "USLT");
            boolean named = version > 2 && is(b, at, "TXXX"); // what ffmpeg writes: a name, then the text
            if (sung || text || named) {
                int extra = version == 2 ? 0 : b[at + 9];
                boolean packed = version == 4 ? (extra & 12) != 0 : (extra & 0xC0) != 0; // compressed or encrypted, which nobody does
                byte[] d = java.util.Arrays.copyOfRange(b, from + (version == 4 && (extra & 1) != 0 ? 4 : 0), to);
                if (version == 4 && ((extra & 2) != 0 || (flags & 0x80) != 0)) d = joined(d, 0, d.length);
                Lyrics l = packed ? null : sung ? sylt(d) : text ? uslt(d, 4) : txxx(d);
                if (l != null && l.timed) return l;
                if (words == null) words = l;
            }
            at = to;
        }
        return words;
    }

    /** Whether a frame, the empty space after the last one or the end is here. */
    private static boolean frame(byte[] b, int at) {
        if (at >= b.length) return at == b.length;
        if (b[at] == 0) return at + 1 == b.length || b[at + 1] == 0;
        for (int i = 0; i < 4; i++) if (at + i >= b.length || !(b[at + i] >= 'A' && b[at + i] <= 'Z' || b[at + i] >= '0' && b[at + i] <= '9')) return false;
        return true;
    }

    /** Takes out the zero byte that some tags carry after every 255. */
    private static byte[] joined(byte[] b, int from, int to) {
        byte[] out = new byte[to - from];
        int n = 0;
        for (int i = from; i < to; i++) {
            out[n++] = b[i];
            if (b[i] == (byte) 255 && i + 1 < to && b[i + 1] == 0) i++;
        }
        return java.util.Arrays.copyOf(out, n);
    }

    private static Charset charset(int code) {
        return code == 0 ? Charset.forName("windows-1252") : code == 1 ? StandardCharsets.UTF_16 : code == 2 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8;
    }

    /** Where the text that starts here ends, not counting the zeros that close it. */
    private static int end(byte[] d, int at, boolean wide) {
        if (!wide) { while (at < d.length && d[at] != 0) at++; return at; }
        while (at + 1 < d.length && (d[at] != 0 || d[at + 1] != 0)) at += 2;
        return Math.min(at, d.length);
    }

    private static Lyrics txxx(byte[] d) {
        String name = new String(d, 1, end(d, 1, d[0] == 1 || d[0] == 2) - 1, charset(d[0])).toUpperCase(Locale.ROOT);
        return name.startsWith("LYRICS") || name.startsWith("UNSYNCEDLYRICS") || name.startsWith("SYNCEDLYRICS") || name.equals("USLT") ? uslt(d, 1) : null;
    }

    /** A description starts at `at`; the words follow it. */
    private static Lyrics uslt(byte[] d, int at) {
        boolean wide = d[0] == 1 || d[0] == 2;
        int from = Math.min(d.length, end(d, at, wide) + (wide ? 2 : 1));
        return of(new String(d, from, d.length - from, charset(d[0])));
    }

    private static Lyrics sylt(byte[] d) {
        if (d[4] != 2) return null; // counted in MPEG frames
        boolean wide = d[0] == 1 || d[0] == 2;
        int step = wide ? 2 : 1, at = end(d, 6, wide) + step;
        StringBuilder line = new StringBuilder();
        List<Line> out = new ArrayList<Line>();
        long began = 0;
        while (at < d.length) { // each piece is a line or a syllable; a line break in front starts a new line
            int to = end(d, at, wide);
            if (to + step + 4 > d.length) break;
            String s = new String(d, at, to - at, charset(d[0])).replace("\uFEFF", "").replace('\r', '\n');
            long ms = be(d, to + step, 4) & 0xFFFFFFFFL;
            if (s.startsWith("\n") || line.length() == 0) {
                if (line.length() > 0) out.add(new Line(began, line.toString().trim()));
                line.setLength(0);
                began = ms;
            }
            line.append(s.replace("\n", ""));
            if (s.length() > 1 && s.endsWith("\n")) { out.add(new Line(began, line.toString().trim())); line.setLength(0); }
            at = to + step + 4;
        }
        if (line.length() > 0) out.add(new Line(began, line.toString().trim()));
        return out.isEmpty() ? null : out.size() == 1 ? of(out.get(0).text) : timed(out);
    }

    // FLAC, Ogg Vorbis and Opus all carry the same list of NAME=value

    private static Lyrics flac(FileChannel f, long at) throws IOException {
        while (true) {
            byte[] h = bytes(f, at, 4);
            int size = be(h, 1, 3);
            if ((h[0] & 127) == 4) return comments(bytes(f, at + 4, size), 0);
            if (h[0] < 0) return null; // the last one
            at += 4 + size;
        }
    }

    /** The comments are the second packet, which can run over many pages. */
    private static Lyrics ogg(FileChannel f, long at) throws IOException {
        java.io.ByteArrayOutputStream packet = new java.io.ByteArrayOutputStream();
        int seen = 0, serial = 0;
        boolean first = true;
        while (packet.size() < MOST) {
            byte[] h = bytes(f, at, 27);
            if (!is(h, 0, "OggS")) return null;
            int n = h[26] & 255, mine = be(h, 14, 4), size = 0;
            byte[] parts = bytes(f, at + 27, n);
            for (byte p : parts) size += p & 255;
            if (first) { serial = mine; first = false; }
            if (mine == serial) {
                byte[] body = bytes(f, at + 27 + n, size);
                int from = 0;
                for (byte p : parts) {
                    int len = p & 255;
                    if (seen == 1) packet.write(body, from, len);
                    from += len;
                    if (len < 255 && ++seen == 2) {
                        byte[] b = packet.toByteArray();
                        return is(b, 0, "OpusTags") ? comments(b, 8) : is(b, 1, "vorbis") ? comments(b, 7) : null;
                    }
                }
            }
            at += 27 + n + size;
        }
        return null;
    }

    private static Lyrics comments(byte[] b, int at) {
        ByteBuffer d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        d.position(at);
        d.position(d.getInt() + d.position());
        int n = d.getInt();
        Lyrics words = null;
        for (int i = 0; i < n; i++) {
            int size = d.getInt(), from = d.position();
            d.position(from + size);
            int eq = from;
            while (eq < from + size && b[eq] != '=') eq++;
            if (eq == from + size) continue;
            String name = new String(b, from, eq - from, StandardCharsets.US_ASCII).toUpperCase(Locale.ROOT).replace(" ", "");
            if (!name.equals("LYRICS") && !name.equals("UNSYNCEDLYRICS") && !name.equals("SYNCEDLYRICS")) continue;
            Lyrics l = of(new String(b, eq + 1, from + size - eq - 1, StandardCharsets.UTF_8));
            if (l != null && l.timed) return l;
            if (words == null) words = l;
        }
        return words;
    }

    // MP4: boxes inside boxes

    private static final String[] WAY = {"moov", "udta", "meta", "ilst", "\u00A9lyr", "data"};

    private static Lyrics mp4(FileChannel f, long at, long end, int depth) throws IOException {
        while (at + 8 <= end) {
            byte[] h = bytes(f, at, 16);
            long size = be(h, 0, 4) & 0xFFFFFFFFL;
            int head = 8;
            if (size == 1) { size = ByteBuffer.wrap(h).getLong(8); head = 16; }
            if (size == 0) size = end - at;
            if (size < head || at + size > end) return null;
            if (is(h, 4, WAY[depth])) {
                long from = at + head;
                if (depth == WAY.length - 1) return of(new String(bytes(f, from + 8, size - head - 8), StandardCharsets.UTF_8));
                if (depth == 2 && !is(bytes(f, from, 8), 4, "hdlr")) from += 4; // most files put a version first
                Lyrics l = mp4(f, from, at + size, depth + 1);
                if (l != null) return l;
            }
            at += size;
        }
        return null;
    }
}
