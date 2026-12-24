package com.ev.octave;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Reads and changes what a music file says about itself: MP3 (ID3v2), FLAC, Ogg Vorbis and Opus, and MP4.
 * Everything it doesn't know is kept as it was, and the sound is never touched. A file it can't follow to the end is
 * refused with an IOException and left alone. Pure Java, tested by test/TagsTest.java.
 */
abstract class Tags {
    static final int TITLE = 0, ARTIST = 1, ALBUM = 2, ALBUM_ARTIST = 3, YEAR = 4, NUMBER = 5, WORDS = 6, DISC = 7, FIELDS = 8;

    /** Room left behind the tag when a file has to be written anew, so that the next change fits in place. */
    private static final int SPARE = 4096;
    private static final int MOST = 32 << 20;

    /** Null when the song doesn't say. */
    abstract String get(int field);
    /** It names more than one, such as two artists. {@link #get} gives the first, and {@link #set} would lose the others. */
    abstract boolean several(int field);
    /** Null takes the field out. */
    abstract void set(int field, String value);
    abstract boolean hasPicture();
    /** The front cover as it lies in the file; null when there is none, or none that can be followed. */
    abstract byte[] picture();
    /** A JPEG or PNG for the front; null takes all pictures out. */
    abstract void setPicture(byte[] image);
    /** Changes the file where it is when the new tag fits. Otherwise writes all of it to `to` and returns true. */
    abstract boolean save(RandomAccessFile f, File to) throws IOException;

    /** Whether files of this {@link Track#type} can be changed. */
    static boolean can(String type) {
        return type.equals("MP3") || type.equals("FLAC") || type.equals("OGG") || type.equals("OPUS") || type.equals("M4A") || type.equals("MP4") || type.equals("M4B");
    }

    static Tags open(RandomAccessFile f) throws IOException {
        try {
            FileChannel c = f.getChannel();
            byte[] head = bytes(c, 0, 12);
            long from = 0;
            if (is(head, 0, "ID3")) {
                from = 10L + synchsafe(head, 6) + (head[3] == 4 && (head[5] & 0x10) != 0 ? 10 : 0);
                if (!is(bytes(c, from, 4), 0, "fLaC")) return new Id3(c, from);
                head = bytes(c, from, 12);
            }
            if (is(head, 0, "fLaC")) return new Flac(c, from);
            if (is(head, 0, "OggS")) return new Ogg(c);
            if (is(head, 4, "ftyp")) return new Mp4(c);
            if (head.length > 1 && (head[0] & 255) == 255 && (head[1] & 0xE0) == 0xE0 && (head[1] & 6) != 0) return new Id3(c, 0);
        } catch (RuntimeException e) { throw new IOException("damaged", e); }
        throw new IOException("not a kind that can be changed");
    }

    /** What a file says, in the order of the fields. */
    static String[] read(File file) throws IOException {
        RandomAccessFile f = new RandomAccessFile(file, "r");
        try {
            Tags t = open(f);
            String[] out = new String[FIELDS];
            for (int i = 0; i < FIELDS; i++) out[i] = t.get(i);
            return out;
        } catch (RuntimeException e) { throw new IOException("damaged", e); }
        finally { f.close(); }
    }

    static boolean several(File file, int field) throws IOException {
        RandomAccessFile f = new RandomAccessFile(file, "r");
        try { return open(f).several(field); } catch (RuntimeException e) { throw new IOException("damaged", e); } finally { f.close(); }
    }

    static boolean pictured(File file) throws IOException {
        RandomAccessFile f = new RandomAccessFile(file, "r");
        try { return open(f).hasPicture(); } finally { f.close(); }
    }

    /** The picture in a file, when it is a JPEG or PNG; otherwise null. */
    static byte[] picture(File file) throws IOException {
        RandomAccessFile f = new RandomAccessFile(file, "r");
        try {
            byte[] b = open(f).picture();
            return b != null && b.length > 100 && (b[0] == (byte) 0xFF && b[1] == (byte) 0xD8 || b[0] == (byte) 0x89 && b[1] == 'P') ? b : null;
        } catch (RuntimeException e) { throw new IOException("damaged", e); }
        finally { f.close(); }
    }

    /** Leaves the picture as it is. */
    static final byte[] KEEP = {};

    /**
     * Sets the fields where `which` is true, and the picture unless it is {@link #KEEP}. A file that has to grow is
     * written next to the old one, read back, and only then takes its place.
     */
    static void write(File file, boolean[] which, String[] values, byte[] picture) throws IOException {
        File next = new File(file.getParentFile(), ".octave-" + Integer.toHexString(file.getName().hashCode()) + ".tmp");
        boolean grown;
        RandomAccessFile f = new RandomAccessFile(file, "rw");
        try {
            Tags t = open(f);
            for (int i = 0; i < which.length; i++) if (which[i]) t.set(i, values[i]);
            if (picture != KEEP) t.setPicture(picture);
            grown = t.save(f, next);
            if (!grown) f.getFD().sync();
        } catch (RuntimeException e) { next.delete(); throw new IOException("damaged", e); }
        catch (IOException e) { next.delete(); throw e; }
        finally { f.close(); }
        if (!grown) return;
        try {
            String[] now = read(next);
            for (int i = 0; i < which.length; i++) if (which[i] && !same(now[i], values[i])) throw new IOException("did not read back");
            if (picture != KEEP && pictured(next) != (picture != null)) throw new IOException("the picture did not read back");
            if (!next.renameTo(file)) throw new IOException("could not take its place");
        } catch (IOException e) { next.delete(); throw e; }
    }

    private static boolean same(String a, String b) { return (a == null ? "" : a).equals(b == null ? "" : b.trim()); }

    // ---------- Bytes ----------

    static byte[] bytes(FileChannel f, long at, long n) throws IOException {
        if (n < 0 || n > MOST) throw new IOException("too large");
        ByteBuffer b = ByteBuffer.allocate((int) Math.min(n, Math.max(0, f.size() - at)));
        while (b.hasRemaining()) if (f.read(b, at + b.position()) < 0) break;
        return b.array();
    }

    /** As {@link #bytes}, for something that has to be there in full. */
    static byte[] all(FileChannel f, long at, long n) throws IOException {
        byte[] b = bytes(f, at, n);
        if (b.length != n) throw new IOException("cut off");
        return b;
    }

    static void put(FileChannel f, long at, byte[] what) throws IOException {
        ByteBuffer b = ByteBuffer.wrap(what);
        while (b.hasRemaining()) f.write(b, at + b.position());
    }

    static void copy(FileChannel f, long from, long to, FileChannel out) throws IOException {
        while (from < to) {
            long n = f.transferTo(from, to - from, out);
            if (n <= 0) throw new IOException("cut off");
            from += n;
        }
    }

    static boolean is(byte[] b, int at, String s) {
        if (at < 0 || at + s.length() > b.length) return false;
        for (int i = 0; i < s.length(); i++) if ((b[at + i] & 255) != s.charAt(i)) return false;
        return true;
    }

    static int be(byte[] b, int at, int n) { int v = 0; for (int i = 0; i < n; i++) v = v << 8 | b[at + i] & 255; return v; }
    static void be(ByteArrayOutputStream o, int v, int n) { for (int i = n - 1; i >= 0; i--) o.write(v >> 8 * i); }
    static int synchsafe(byte[] b, int at) { return (b[at] & 127) << 21 | (b[at + 1] & 127) << 14 | (b[at + 2] & 127) << 7 | b[at + 3] & 127; }
    static void synchsafe(ByteArrayOutputStream o, int v) { for (int i = 21; i >= 0; i -= 7) o.write(v >> i & 127); }
    static void add(ByteArrayOutputStream o, byte[] b) { o.write(b, 0, b.length); }
    static byte[] latin(String s) { return s.getBytes(StandardCharsets.ISO_8859_1); }
    static byte[] utf8(String s) { return s.getBytes(StandardCharsets.UTF_8); }
    static String mime(byte[] image) { return image.length > 3 && image[0] == (byte) 0x89 && image[1] == 'P' ? "image/png" : "image/jpeg"; }
    /** "2019" of "2019-04-12". */
    static String year(String s) { return s != null && s.length() > 4 && s.substring(0, 4).matches("\\d{4}") ? s.substring(0, 4) : s; }
    /** "3" of "03/12". */
    static String number(String s) {
        if (s == null) return null;
        int slash = s.indexOf('/');
        s = (slash < 0 ? s : s.substring(0, slash)).trim().replaceFirst("^0+(?=\\d)", "");
        return s.isEmpty() || s.equals("0") ? null : s;
    }
    /** These are written as "3" or "3/12". */
    static boolean counts(int field) { return field == NUMBER || field == DISC; }
    static String filled(String s) { return s == null || s.trim().isEmpty() ? null : s.trim(); }

    // ---------- ID3v2, in front of MP3s ----------

    private static final class Id3 extends Tags {
        private static final String[] NEW = {"TIT2", "TPE1", "TALB", "TPE2", "TDRC", "TRCK", "USLT", "TPOS"}, OLD = {"TIT2", "TPE1", "TALB", "TPE2", "TYER", "TRCK", "USLT", "TPOS"}, OLDEST = {"TT2", "TP1", "TAL", "TP2", "TYE", "TRK", "ULT", "TPA"};

        private static final class Frame {
            final String id;
            int flags;
            byte[] data;
            Frame(String id, int flags, byte[] data) { this.id = id; this.flags = flags; this.data = data; }
        }

        private final List<Frame> frames = new ArrayList<Frame>();
        private int version = 3, revision, flags;
        /** Where the sound starts. */
        private final long sound;

        Id3(FileChannel f, long sound) throws IOException {
            this.sound = sound;
            if (sound == 0) { fromTheEnd(f); return; }
            if (sound > f.size()) throw new IOException("cut off");
            byte[] h = all(f, 0, 10);
            version = h[3];
            revision = h[4];
            if (version < 2 || version > 4) throw new IOException("ID3 2." + version);
            flags = h[5] & 0x20; // the rest is not needed once it is written plainly
            if (version == 2 && (h[5] & 0x40) != 0) throw new IOException("compressed");
            byte[] b = all(f, 10, synchsafe(h, 6));
            boolean stuffed = (h[5] & 0x80) != 0;
            if (stuffed && version < 4) b = joined(b);
            int at = 0, head = version == 2 ? 6 : 10;
            if (version > 2 && (h[5] & 0x40) != 0) at = version == 4 ? synchsafe(b, 0) : be(b, 0, 4) + 4;
            while (at + head <= b.length && b[at] != 0) {
                int name = version == 2 ? 3 : 4, from = at + head;
                for (int i = 0; i < name; i++) if (!(b[at + i] >= 'A' && b[at + i] <= 'Z' || b[at + i] >= '0' && b[at + i] <= '9' || i == 3 && b[at + i] == ' ')) throw new IOException("lost the way at " + at);
                int size = version == 2 ? be(b, at + 3, 3) : version == 4 ? synchsafe(b, at + 4) : be(b, at + 4, 4);
                int whole = version == 4 ? be(b, at + 4, 4) : size;
                if (whole > size && whole <= b.length - from && !frame(b, from + size) && frame(b, from + whole)) size = whole; // iTunes wrote it the old way
                if (size < 0 || size > b.length - from) throw new IOException("a frame runs over");
                byte[] d = Arrays.copyOfRange(b, from, from + size);
                int extra = version == 2 ? 0 : be(b, at + 8, 2);
                if (version == 4) {
                    if (stuffed || (extra & 2) != 0) { d = (extra & 1) != 0 && d.length >= 4 ? cat(Arrays.copyOf(d, 4), joined(Arrays.copyOfRange(d, 4, d.length))) : joined(d); extra &= ~2; }
                    if ((extra & 13) == 1 && d.length >= 4) { d = Arrays.copyOfRange(d, 4, d.length); extra &= ~1; }
                }
                frames.add(new Frame(new String(b, at, name, StandardCharsets.ISO_8859_1), extra, d));
                at = from + size;
            }
            for (int i = at; i < b.length; i++) if (b[i] != 0) throw new IOException("something behind the frames");
        }

        private static byte[] cat(byte[] a, byte[] b) { byte[] o = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, o, a.length, b.length); return o; }

        /** Players stop looking at the short tag at the end of the file once there is one in front, so it is taken along. */
        private void fromTheEnd(FileChannel f) throws IOException {
            if (f.size() < 128) return;
            byte[] b = all(f, f.size() - 128, 128);
            if (!is(b, 0, "TAG")) return;
            int[][] at = {{TITLE, 3, 30}, {ARTIST, 33, 30}, {ALBUM, 63, 30}, {YEAR, 93, 4}};
            for (int[] x : at) {
                int end = x[1];
                while (end < x[1] + x[2] && b[end] != 0) end++;
                set(x[0], filled(new String(b, x[1], end - x[1], Charset.forName("windows-1252"))));
            }
            if (b[125] == 0 && b[126] != 0) set(NUMBER, String.valueOf(b[126] & 255));
        }

        private static boolean frame(byte[] b, int at) {
            if (at >= b.length) return at == b.length;
            if (b[at] == 0) return at + 1 == b.length || b[at + 1] == 0;
            for (int i = 0; i < 4; i++) if (at + i >= b.length || !(b[at + i] >= 'A' && b[at + i] <= 'Z' || b[at + i] >= '0' && b[at + i] <= '9')) return false;
            return true;
        }

        /** Takes out the zero byte that some tags carry after every 255. */
        private static byte[] joined(byte[] b) {
            byte[] out = new byte[b.length];
            int n = 0;
            for (int i = 0; i < b.length; i++) { out[n++] = b[i]; if (b[i] == (byte) 255 && i + 1 < b.length && b[i + 1] == 0) i++; }
            return Arrays.copyOf(out, n);
        }

        private String[] ids() { return version == 2 ? OLDEST : version == 3 ? OLD : NEW; }

        @Override String get(int field) {
            if (field == WORDS) { for (Frame x : frames) { String w = words(x); if (w != null) return w; } return null; }
            String s = text(ids()[field]);
            if (s == null && field == YEAR && version > 2) s = text(version == 3 ? "TDRC" : "TYER"); // written by the wrong book, and read by most
            return field == YEAR ? year(s) : counts(field) ? number(s) : s;
        }

        @Override boolean several(int field) {
            if (field == WORDS) return false;
            int n = 0;
            for (Frame x : frames) if (x.id.equals(ids()[field]) && open(x)) for (String s : new String(x.data, 1, x.data.length - 1, charset(x.data[0])).split("\0")) if (filled(s.replace("\uFEFF", "")) != null) n++;
            return n > 1;
        }

        private boolean open(Frame x) { return x.data.length > 1 && (version != 4 || (x.flags & 12) == 0) && (version != 3 || (x.flags & 0xC0) == 0); }
        private static Charset charset(int code) { return code == 0 ? Charset.forName("windows-1252") : code == 1 ? StandardCharsets.UTF_16 : code == 2 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8; }
        /** Behind the text that starts here and the zeros that close it. */
        private static int behind(byte[] d, int at) {
            boolean wide = d[0] == 1 || d[0] == 2;
            while (at < d.length && (d[at] != 0 || wide && at + 1 < d.length && d[at + 1] != 0)) at += wide ? 2 : 1;
            return Math.min(d.length, at + (wide ? 2 : 1));
        }
        /** The words in a frame made for them, or in one that a program has named so; null for any other. */
        private String words(Frame x) {
            boolean named = x.id.equals("TXXX");
            if (!open(x) || !named && !x.id.equals(version == 2 ? "ULT" : "USLT")) return null;
            int from = behind(x.data, named ? 1 : 4);
            Charset c = charset(x.data[0]);
            if (named && !new String(x.data, 1, from - 1, c).replace("\0", "").trim().toUpperCase(Locale.ROOT).matches("(UN)?(SYNCED)?LYRICS.*|USLT")) return null;
            return filled(new String(x.data, from, x.data.length - from, c).replace("\0", ""));
        }
        private void setWords(String value) {
            byte[] tongue = latin("XXX"); // the standard's word for a language that isn't known
            for (int i = frames.size() - 1; i >= 0; i--) if (words(frames.get(i)) != null) {
                Frame x = frames.remove(i);
                if (!x.id.equals("TXXX")) tongue = Arrays.copyOfRange(x.data, 1, 4);
            }
            if (value == null) return;
            byte[] bom = {(byte) 0xFF, (byte) 0xFE}, d;
            if (version == 4) d = cat(cat(cat(new byte[]{3}, tongue), new byte[1]), utf8(value));
            else if (plain(value)) d = cat(cat(cat(new byte[]{0}, tongue), new byte[1]), latin(value));
            else d = cat(cat(cat(cat(new byte[]{1}, tongue), cat(bom, new byte[2])), bom), value.getBytes(StandardCharsets.UTF_16LE));
            frames.add(new Frame(version == 2 ? "ULT" : "USLT", 0, d));
        }
        private static boolean plain(String s) { for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 128) return false; return true; }

        private String text(String id) {
            for (Frame x : frames) if (x.id.equals(id) && open(x)) {
                String s = new String(x.data, 1, x.data.length - 1, charset(x.data[0]));
                int end = s.indexOf(0); // version 2.4 can hold several, one after the other
                return filled(end < 0 ? s : s.substring(0, end));
            }
            return null;
        }

        @Override void set(int field, String value) {
            if (field == WORDS) { setWords(value); return; }
            String id = ids()[field];
            if (field == YEAR && version > 2) drop(version == 3 ? "TDRC" : "TYER");
            Frame at = null;
            for (Frame x : frames) if (x.id.equals(id)) { at = x; break; }
            if (value == null) { drop(id); return; }
            byte[] d;
            if (version == 4) d = cat(new byte[]{3}, utf8(value));
            else {
                d = plain(value) ? cat(new byte[]{0}, latin(value)) : cat(new byte[]{1, (byte) 0xFF, (byte) 0xFE}, value.getBytes(StandardCharsets.UTF_16LE));
            }
            if (at == null) frames.add(new Frame(id, 0, d));
            else {
                at.flags = 0;
                at.data = d;
                for (int i = frames.size() - 1; i >= 0; i--) if (frames.get(i) != at && frames.get(i).id.equals(id)) frames.remove(i);
            }
        }

        private void drop(String id) { for (int i = frames.size() - 1; i >= 0; i--) if (frames.get(i).id.equals(id)) frames.remove(i); }
        private String pictures() { return version == 2 ? "PIC" : "APIC"; }
        @Override byte[] picture() {
            byte[] other = null;
            for (Frame x : frames) if (x.id.equals(pictures()) && open(x)) {
                int at = version == 2 ? 4 : 1;
                if (version > 2) { while (x.data[at] != 0) at++; at++; }
                byte[] b = Arrays.copyOfRange(x.data, behind(x.data, at + 1), x.data.length);
                if (x.data[at] == 3) return b;
                if (other == null) other = b;
            }
            return other;
        }
        @Override boolean hasPicture() { for (Frame x : frames) if (x.id.equals(pictures()) && x.data.length > 100) return true; return false; }

        @Override void setPicture(byte[] image) {
            drop(pictures());
            if (image == null) return;
            String m = mime(image);
            byte[] head = version == 2 ? cat(new byte[]{0}, latin((m.endsWith("png") ? "PNG" : "JPG") + "\u0003\0")) : cat(new byte[]{0}, latin(m + "\0\u0003\0"));
            frames.add(new Frame(pictures(), 0, cat(head, image)));
        }

        @Override boolean save(RandomAccessFile f, File to) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            for (Frame x : frames) {
                add(o, latin(x.id));
                if (version == 2) be(o, x.data.length, 3);
                else { if (version == 4) synchsafe(o, x.data.length); else be(o, x.data.length, 4); be(o, x.flags, 2); }
                add(o, x.data);
            }
            if (o.size() + SPARE >= 1 << 28 || version == 2 && o.size() >= 1 << 24) throw new IOException("too large");
            boolean fits = o.size() + 10 <= sound;
            int size = fits ? (int) sound - 10 : o.size() + SPARE;
            ByteArrayOutputStream tag = new ByteArrayOutputStream();
            add(tag, new byte[]{'I', 'D', '3', (byte) version, (byte) revision, (byte) flags});
            synchsafe(tag, size);
            o.writeTo(tag);
            add(tag, new byte[size - o.size()]);
            if (fits) { put(f.getChannel(), 0, tag.toByteArray()); return false; }
            FileOutputStream out = new FileOutputStream(to);
            try {
                tag.writeTo(out);
                copy(f.getChannel(), sound, f.length(), out.getChannel());
                out.getFD().sync();
            } finally { out.close(); }
            return true;
        }
    }

    // ---------- The list of NAME=value that FLAC, Vorbis and Opus share ----------

    private static final class Comments {
        private static final String[] NAMES = {"TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "DATE", "TRACKNUMBER", "LYRICS", "DISCNUMBER"}, ALSO = {"UNSYNCEDLYRICS", "SYNCEDLYRICS", "UNSYNCED LYRICS"};
        private byte[] vendor = utf8("Octave");
        final List<byte[]> list = new ArrayList<byte[]>();

        Comments() {}
        Comments(byte[] b, int at) throws IOException {
            ByteBuffer d = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            d.position(at);
            vendor = next(d);
            int n = d.getInt();
            for (int i = 0; i < n; i++) list.add(next(d));
        }
        private static byte[] next(ByteBuffer d) throws IOException {
            int n = d.getInt();
            if (n < 0 || n > d.remaining()) throw new IOException("a comment runs over");
            byte[] b = new byte[n];
            d.get(b);
            return b;
        }

        /** The value, or null when this one has another name. */
        private static String value(byte[] c, String name) {
            if (c.length <= name.length() || c[name.length()] != '=' || !new String(c, 0, name.length(), StandardCharsets.ISO_8859_1).toUpperCase(Locale.ROOT).equals(name)) return null;
            return new String(c, name.length() + 1, c.length - name.length() - 1, StandardCharsets.UTF_8);
        }

        private String find(String name) { for (byte[] c : list) { String v = filled(value(c, name)); if (v != null) return v; } return null; }
        boolean several(int field) {
            int n = 0;
            if (field != WORDS) for (byte[] c : list) if (filled(value(c, NAMES[field])) != null || field == ALBUM_ARTIST && filled(value(c, "ALBUM ARTIST")) != null) n++;
            return n > 1;
        }
        String get(int field) {
            String s = find(NAMES[field]);
            if (s == null && field == YEAR) s = find("YEAR");
            if (s == null && field == ALBUM_ARTIST) s = find("ALBUM ARTIST");
            if (field == WORDS) for (String n : ALSO) if (s == null) s = find(n);
            return field == YEAR ? year(s) : counts(field) ? number(s) : s;
        }
        /** Takes out every one with this name and says where the first was. */
        int drop(String name) {
            int at = -1;
            for (int i = list.size() - 1; i >= 0; i--) if (value(list.get(i), name) != null) { list.remove(i); at = i; }
            return at;
        }
        void set(int field, String v) {
            if (field == YEAR) drop("YEAR");
            if (field == ALBUM_ARTIST) drop("ALBUM ARTIST");
            if (field == WORDS) for (String n : ALSO) drop(n);
            int at = drop(NAMES[field]);
            if (v != null) list.add(at < 0 ? list.size() : at, utf8(NAMES[field] + "=" + v));
        }
        boolean has(String name) { return find(name) != null; }

        /** The front of the pictures that lie among the comments. */
        byte[] picture() {
            byte[] other = null;
            for (byte[] c : list) {
                String s = value(c, "METADATA_BLOCK_PICTURE");
                if (s == null) continue;
                byte[] b = java.util.Base64.getMimeDecoder().decode(s);
                if (be(b, 0, 4) == 3) return inBlock(b);
                if (other == null) other = inBlock(b);
            }
            return other;
        }

        void write(ByteArrayOutputStream o) {
            put(o, vendor);
            le(o, list.size());
            for (byte[] c : list) put(o, c);
        }
        private static void le(ByteArrayOutputStream o, int v) { for (int i = 0; i < 4; i++) o.write(v >> 8 * i); }
        private static void put(ByteArrayOutputStream o, byte[] b) { le(o, b.length); add(o, b); }
    }

    /** A front cover the way FLAC holds it; the size is left open, as the format allows. */
    private static byte[] block(byte[] image) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] m = latin(mime(image));
        be(o, 3, 4);
        be(o, m.length, 4);
        add(o, m);
        for (int i = 0; i < 5; i++) be(o, 0, 4); // no description, and nothing said about the size and colors
        be(o, image.length, 4);
        add(o, image);
        return o.toByteArray();
    }

    /** The picture out of such a block. */
    private static byte[] inBlock(byte[] b) {
        int at = 8 + be(b, 4, 4);
        at += 4 + be(b, at, 4) + 16;
        return Arrays.copyOfRange(b, at + 4, at + 4 + be(b, at, 4));
    }

    private static final class Flac extends Tags {
        private static final int PADDING = 1, COMMENTS = 4, PICTURE = 6;
        private final long start;
        private long sound;
        private final List<Integer> types = new ArrayList<Integer>();
        private final List<byte[]> blocks = new ArrayList<byte[]>();
        private Comments words = new Comments();

        Flac(FileChannel f, long at) throws IOException {
            start = at;
            at += 4;
            boolean last = false, had = false;
            while (!last) {
                byte[] h = all(f, at, 4);
                int type = h[0] & 127, size = be(h, 1, 3);
                last = h[0] < 0;
                if (type == 127 || types.isEmpty() && !had && type != 0) throw new IOException("damaged");
                byte[] b = type == PADDING ? null : all(f, at + 4, size);
                if (type == COMMENTS && !had) { words = new Comments(b, 0); had = true; types.add(type); blocks.add(null); }
                else if (type != PADDING && type != COMMENTS) { types.add(type); blocks.add(b); }
                at += 4 + size;
            }
            if (!had) { types.add(1, COMMENTS); blocks.add(1, null); }
            sound = at;
            byte[] first = all(f, at, 2);
            if ((first[0] & 255) != 255 || (first[1] & 0xFC) != 0xF8) throw new IOException("no sound where it should start");
        }

        @Override String get(int field) { return words.get(field); }
        @Override boolean several(int field) { return words.several(field); }
        @Override void set(int field, String v) { words.set(field, v); }
        @Override byte[] picture() {
            byte[] other = null;
            for (int i = 0; i < types.size(); i++) if (types.get(i) == PICTURE) { if (be(blocks.get(i), 0, 4) == 3) return inBlock(blocks.get(i)); if (other == null) other = inBlock(blocks.get(i)); }
            return other != null ? other : words.picture();
        }
        @Override boolean hasPicture() { return types.contains(PICTURE) || words.has("METADATA_BLOCK_PICTURE") || words.has("COVERART"); }
        @Override void setPicture(byte[] image) {
            for (int i = types.size() - 1; i >= 0; i--) if (types.get(i) == PICTURE) { types.remove(i); blocks.remove(i); }
            words.drop("METADATA_BLOCK_PICTURE");
            words.drop("COVERART");
            if (image != null) { types.add(PICTURE); blocks.add(block(image)); }
        }

        @Override boolean save(RandomAccessFile f, File to) throws IOException {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            add(o, latin("fLaC"));
            for (int i = 0; i < types.size(); i++) {
                byte[] b = blocks.get(i);
                if (types.get(i) == COMMENTS) { ByteArrayOutputStream c = new ByteArrayOutputStream(); words.write(c); b = c.toByteArray(); }
                if (b.length >= 1 << 24) throw new IOException("too large");
                o.write(types.get(i));
                be(o, b.length, 3);
                add(o, b);
            }
            long room = sound - start - o.size() - 4; // what an empty block could fill
            boolean fits = room >= 0 && room < 1 << 24;
            int spare = fits ? (int) room : SPARE;
            o.write(0x80 | PADDING);
            be(o, spare, 3);
            add(o, new byte[spare]);
            if (fits) { put(f.getChannel(), start, o.toByteArray()); return false; }
            FileOutputStream out = new FileOutputStream(to);
            try {
                copy(f.getChannel(), 0, start, out.getChannel());
                o.writeTo(out);
                copy(f.getChannel(), sound, f.length(), out.getChannel());
                out.getFD().sync();
            } finally { out.close(); }
            return true;
        }
    }

    private static final class Ogg extends Tags {
        private static final String PICTURE = "METADATA_BLOCK_PICTURE";
        private final boolean opus;
        private final int serial;
        /** Where the pages with the headers start and end, and how many there are. */
        private final long from, sound;
        private final int pages;
        private final Comments words;
        /** What stands behind the comments in Opus files, and the third header of Vorbis. */
        private final byte[] setup;

        Ogg(FileChannel f) throws IOException {
            byte[] h = all(f, 0, 27);
            serial = be(h, 14, 4);
            int n = h[26] & 255, size = 0;
            byte[] parts = all(f, 27, n);
            for (byte p : parts) size += p & 255;
            byte[] id = all(f, 27 + n, size);
            opus = is(id, 0, "OpusHead");
            if (!opus && !is(id, 1, "vorbis") || size >= 255 || n != 1) throw new IOException("another kind of Ogg");
            long at = from = 27 + n + size;
            List<byte[]> packets = new ArrayList<byte[]>();
            ByteArrayOutputStream packet = new ByteArrayOutputStream();
            int count = 0, want = opus ? 1 : 2;
            while (packets.size() < want) {
                h = all(f, at, 27);
                if (!is(h, 0, "OggS") || be(h, 14, 4) != serial) throw new IOException("mixed with something else");
                n = h[26] & 255;
                size = 0;
                parts = all(f, at + 27, n);
                for (byte p : parts) size += p & 255;
                byte[] body = all(f, at + 27 + n, size);
                int off = 0;
                for (byte p : parts) {
                    int len = p & 255;
                    if (packets.size() == want) throw new IOException("sound on the page of the headers");
                    packet.write(body, off, len);
                    off += len;
                    if (len < 255) { packets.add(packet.toByteArray()); packet.reset(); }
                }
                if (packet.size() > MOST) throw new IOException("too large");
                at += 27 + n + size;
                count++;
            }
            sound = at;
            pages = count;
            byte[] c = packets.get(0);
            if (!is(c, opus ? 0 : 1, opus ? "OpusTags" : "vorbis")) throw new IOException("no comments");
            words = new Comments(c, opus ? 8 : 7);
            setup = opus ? null : packets.get(1);
        }

        @Override String get(int field) { return words.get(field); }
        @Override boolean several(int field) { return words.several(field); }
        @Override void set(int field, String v) { words.set(field, v); }
        @Override byte[] picture() { return words.picture(); }
        @Override boolean hasPicture() { return words.has(PICTURE) || words.has("COVERART"); }
        @Override void setPicture(byte[] image) {
            words.drop(PICTURE);
            words.drop("COVERART");
            if (image != null) words.list.add(utf8(PICTURE + "=" + java.util.Base64.getEncoder().encodeToString(block(image))));
        }

        @Override boolean save(RandomAccessFile file, File to) throws IOException {
            FileChannel f = file.getChannel();
            ByteArrayOutputStream c = new ByteArrayOutputStream();
            add(c, opus ? latin("OpusTags") : latin("\u0003vorbis"));
            words.write(c);
            if (!opus) c.write(1);
            List<byte[]> made = pages(opus ? new byte[][]{c.toByteArray()} : new byte[][]{c.toByteArray(), setup});
            FileOutputStream out = new FileOutputStream(to);
            try {
                copy(f, 0, from, out.getChannel());
                for (byte[] p : made) out.write(p);
                int shift = made.size() - pages;
                if (shift == 0) copy(f, sound, f.size(), out.getChannel());
                else {
                    java.io.BufferedOutputStream o = new java.io.BufferedOutputStream(out, 1 << 16);
                    long at = sound, end = f.size();
                    while (at < end) { // each page carries its number, so all that follow are numbered again
                        byte[] h = bytes(f, at, 27 + 255);
                        if (h.length < 27 || !is(h, 0, "OggS")) throw new IOException("lost the way");
                        int size = 27 + (h[26] & 255);
                        if (be(h, 14, 4) != serial) { o.flush(); copy(f, at, end, out.getChannel()); break; } // another song behind this one
                        for (int i = 27; i < 27 + (h[26] & 255); i++) size += h[i] & 255;
                        byte[] p = all(f, at, size);
                        int number = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN).getInt(18) + shift;
                        ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN).putInt(18, number);
                        seal(p);
                        o.write(p);
                        at += size;
                    }
                    o.flush();
                }
                out.getFD().sync();
            } finally { out.close(); }
            return true;
        }

        private List<byte[]> pages(byte[][] packets) {
            List<byte[]> out = new ArrayList<byte[]>();
            ByteArrayOutputStream table = new ByteArrayOutputStream(), body = new ByteArrayOutputStream();
            boolean open = false, goesOn = false, ended = false;
            for (byte[] p : packets) for (int at = 0; at <= p.length; at += 255) {
                if (table.size() == 255) { out.add(page(table, body, goesOn, ended, out.size() + 1)); goesOn = open; ended = false; }
                int n = Math.min(255, p.length - at);
                table.write(n);
                body.write(p, at, n);
                open = n == 255;
                if (!open) ended = true;
            }
            out.add(page(table, body, goesOn, ended, out.size() + 1));
            return out;
        }

        private byte[] page(ByteArrayOutputStream table, ByteArrayOutputStream body, boolean goesOn, boolean ended, int number) {
            ByteBuffer b = ByteBuffer.allocate(27 + table.size() + body.size()).order(ByteOrder.LITTLE_ENDIAN);
            b.put(latin("OggS")).put((byte) 0).put((byte) (goesOn ? 1 : 0)).putLong(ended ? 0 : -1);
            b.order(ByteOrder.BIG_ENDIAN).putInt(serial).order(ByteOrder.LITTLE_ENDIAN).putInt(number).putInt(0).put((byte) table.size());
            b.put(table.toByteArray()).put(body.toByteArray());
            table.reset();
            body.reset();
            seal(b.array());
            return b.array();
        }

        private static final int[] CRC = new int[256];
        static { for (int i = 0; i < 256; i++) { int r = i << 24; for (int k = 0; k < 8; k++) r = r < 0 ? r << 1 ^ 0x04C11DB7 : r << 1; CRC[i] = r; } }
        private static void seal(byte[] p) {
            for (int i = 22; i < 26; i++) p[i] = 0;
            int r = 0;
            for (byte x : p) r = r << 8 ^ CRC[(r >>> 24 ^ x) & 255];
            for (int i = 0; i < 4; i++) p[22 + i] = (byte) (r >> 8 * i);
        }
    }

    // ---------- MP4: boxes inside boxes ----------

    private static final class Box {
        final String type;
        byte[] data;
        Box(String type, byte[] data) { this.type = type; this.data = data; }

        static List<Box> of(byte[] b, int at) throws IOException {
            List<Box> out = new ArrayList<Box>();
            while (at < b.length) {
                if (b.length - at < 8) { for (int i = at; i < b.length; i++) if (b[i] != 0) throw new IOException("damaged"); break; } // four zeros can end a list
                int size = be(b, at, 4);
                if (size == 0 && b.length - at == 4) break;
                if (size < 8 || size > b.length - at) throw new IOException("damaged");
                out.add(new Box(new String(b, at + 4, 4, StandardCharsets.ISO_8859_1), Arrays.copyOfRange(b, at + 8, at + size)));
                at += size;
            }
            return out;
        }
        static Box find(List<Box> l, String type) { for (Box b : l) if (b.type.equals(type)) return b; return null; }
        static byte[] join(byte[] head, List<Box> l) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            add(o, head);
            for (Box b : l) { be(o, b.data.length + 8, 4); add(o, latin(b.type)); add(o, b.data); }
            return o.toByteArray();
        }
    }

    private static final class Mp4 extends Tags {
        private static final String[] NAMES = {"\u00A9nam", "\u00A9ART", "\u00A9alb", "aART", "\u00A9day", "trkn", "\u00A9lyr", "disk"};
        private static final byte[] NOTHING = {};
        private final long at;
        /** Where the moov box ends, and where the empty space behind it does. */
        private final long end, free;
        private final List<Box> moov, udta, meta, ilst;
        private final byte[] metaHead;

        Mp4(FileChannel f) throws IOException {
            long p = 0, size = f.size(), found = -1, foundEnd = -1, room = -1;
            while (p < size) {
                byte[] h = all(f, p, Math.min(16, size - p));
                if (h.length < 8) break;
                long n = be(h, 0, 4) & 0xFFFFFFFFL;
                if (n == 1) { if (h.length < 16) throw new IOException("cut off"); n = ByteBuffer.wrap(h).getLong(8); }
                if (n == 0) n = size - p;
                if (n < 8 || n > size - p) throw new IOException("cut off");
                if (is(h, 4, "moof") || is(h, 4, "sidx")) throw new IOException("in fragments");
                if (is(h, 4, "moov")) {
                    if (found >= 0 || be(h, 0, 4) < 8) throw new IOException("damaged");
                    found = p;
                    room = foundEnd = p + n;
                } else if ((is(h, 4, "free") || is(h, 4, "skip")) && room == p) room = p + n;
                p += n;
            }
            if (found < 0) throw new IOException("no moov");
            at = found;
            end = foundEnd;
            free = room;
            moov = Box.of(all(f, at + 8, end - at - 8), 0);
            Box u = Box.find(moov, "udta");
            udta = u == null ? new ArrayList<Box>() : Box.of(u.data, 0);
            Box m = Box.find(udta, "meta");
            int head = m == null || !is(m.data, 4, "hdlr") ? 4 : 0; // most files put a version first
            metaHead = m == null ? new byte[4] : Arrays.copyOf(m.data, head);
            meta = m == null ? new ArrayList<Box>() : Box.of(m.data, head);
            Box i = Box.find(meta, "ilst");
            ilst = i == null ? new ArrayList<Box>() : Box.of(i.data, 0);
        }

        private byte[] value(String type) throws IOException {
            Box b = Box.find(ilst, type);
            Box d = b == null ? null : Box.find(Box.of(b.data, 0), "data");
            return d == null || d.data.length <= 8 ? null : Arrays.copyOfRange(d.data, 8, d.data.length);
        }

        @Override String get(int field) {
            byte[] v;
            try { v = value(NAMES[field]); } catch (IOException e) { return null; }
            if (v == null) return null;
            if (counts(field)) return v.length < 4 || be(v, 2, 2) == 0 ? null : String.valueOf(be(v, 2, 2));
            String s = filled(new String(v, StandardCharsets.UTF_8));
            return field == YEAR ? year(s) : s;
        }

        @Override boolean several(int field) {
            int n = 0;
            for (Box b : ilst) if (b.type.equals(NAMES[field])) try { for (Box d : Box.of(b.data, 0)) if (d.type.equals("data")) n++; } catch (IOException e) { /* not one that can be read */ }
            return n > 1;
        }

        private void put(String type, int kind, byte[] value) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            be(o, kind, 4);
            be(o, 0, 4);
            add(o, value);
            byte[] d = Box.join(NOTHING, java.util.Collections.singletonList(new Box("data", o.toByteArray())));
            Box b = Box.find(ilst, type);
            if (b == null) ilst.add(new Box(type, d)); else b.data = d;
        }

        private void drop(String type) { for (int i = ilst.size() - 1; i >= 0; i--) if (ilst.get(i).type.equals(type)) ilst.remove(i); }

        @Override void set(int field, String v) {
            if (v == null) { drop(NAMES[field]); return; }
            if (!counts(field)) { put(NAMES[field], 1, utf8(v)); return; }
            byte[] n = null;
            try { n = value(NAMES[field]); } catch (IOException e) { /* made anew */ }
            if (n == null || n.length < 6) n = new byte[field == DISC ? 6 : 8];
            int k = Integer.parseInt(v);
            n[2] = (byte) (k >> 8);
            n[3] = (byte) k;
            put(NAMES[field], 0, n);
        }

        @Override byte[] picture() { try { return value("covr"); } catch (IOException e) { return null; } }
        @Override boolean hasPicture() { try { return value("covr") != null; } catch (IOException e) { return false; } }
        @Override void setPicture(byte[] image) { if (image == null) drop("covr"); else put("covr", mime(image).endsWith("png") ? 14 : 13, image); }

        private static void into(List<Box> l, String type, byte[] data) { Box b = Box.find(l, type); if (b == null) l.add(new Box(type, data)); else b.data = data; }

        @Override boolean save(RandomAccessFile file, File to) throws IOException {
            FileChannel f = file.getChannel();
            if (Box.find(meta, "hdlr") == null) meta.add(0, new Box("hdlr", latin("\0\0\0\0\0\0\0\0mdirappl\0\0\0\0\0\0\0\0\0")));
            into(meta, "ilst", Box.join(NOTHING, ilst));
            for (int i = meta.size() - 1; i >= 0; i--) if (meta.get(i).type.equals("free")) meta.remove(i);
            into(udta, "meta", Box.join(metaHead, meta));
            into(moov, "udta", Box.join(NOTHING, udta));
            byte[] m = Box.join(NOTHING, moov);
            long room = free - at - 8 - m.length;
            if (room == 0 || room >= 8) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                box(o, m, "moov");
                if (room > 0) { if (room > MOST) throw new IOException("too large"); box(o, new byte[(int) room - 8], "free"); }
                Tags.put(f, at, o.toByteArray());
                return false;
            }
            long shift = 8 + m.length + 8 + SPARE - (free - at);
            if (free < f.size()) move(moov, free, shift);
            m = Box.join(NOTHING, moov);
            FileOutputStream out = new FileOutputStream(to);
            try {
                copy(f, 0, at, out.getChannel());
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                box(o, m, "moov");
                box(o, new byte[SPARE], "free");
                o.writeTo(out);
                copy(f, free, f.size(), out.getChannel());
                out.getFD().sync();
            } finally { out.close(); }
            return true;
        }

        private static void box(ByteArrayOutputStream o, byte[] d, String type) { be(o, d.length + 8, 4); add(o, latin(type)); add(o, d); }

        /** The places of the sound are counted from the start of the file, so those behind the tag move along with it. */
        private static void move(List<Box> l, long after, long by) throws IOException {
            for (Box b : l) {
                if (b.type.equals("trak") || b.type.equals("mdia") || b.type.equals("minf") || b.type.equals("stbl")) {
                    List<Box> in = Box.of(b.data, 0);
                    move(in, after, by);
                    b.data = Box.join(NOTHING, in);
                } else if (b.type.equals("stco") || b.type.equals("co64")) {
                    boolean wide = b.type.equals("co64");
                    ByteBuffer d = ByteBuffer.wrap(b.data);
                    int n = d.getInt(4);
                    for (int i = 0; i < n; i++) {
                        int p = 8 + i * (wide ? 8 : 4);
                        long v = wide ? d.getLong(p) : d.getInt(p) & 0xFFFFFFFFL;
                        if (v < after) continue;
                        v += by;
                        if (!wide && v > 0xFFFFFFFFL) throw new IOException("too large");
                        if (wide) d.putLong(p, v); else d.putInt(p, (int) v);
                    }
                }
            }
        }
    }
}
