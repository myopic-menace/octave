package com.ev.octave;

import java.io.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/**
 * Run: javac -d /tmp/yt src/com/ev/octave/Lyrics.java test/LyricsTest.java && java -cp /tmp/yt com.ev.octave.LyricsTest [folder]
 * The folder can hold real files whose lyrics are "First line\nSecond line", for example made with ffmpeg.
 */
public class LyricsTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!want.equals(got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static String show(Lyrics l) {
        if (l == null) return "none";
        StringBuilder s = new StringBuilder(l.timed ? "timed" : "plain");
        for (Lyrics.Line x : l.lines) s.append('|').append(l.timed ? x.ms + " " : "").append(x.text);
        return s.toString();
    }
    static Lyrics file(byte[] b) throws IOException {
        Path p = Files.createTempFile("ly", ".bin");
        Files.write(p, b);
        try (FileChannel f = FileChannel.open(p)) { return Lyrics.read(f); } finally { Files.delete(p); }
    }
    static byte[] cat(byte[]... all) { ByteArrayOutputStream o = new ByteArrayOutputStream(); for (byte[] b : all) o.write(b, 0, b.length); return o.toByteArray(); }
    static byte[] b(int... v) { byte[] o = new byte[v.length]; for (int i = 0; i < v.length; i++) o[i] = (byte) v[i]; return o; }
    static byte[] s(String t) { return t.getBytes(StandardCharsets.ISO_8859_1); }
    static byte[] size(int n, boolean safe) { return safe ? b(n >> 21 & 127, n >> 14 & 127, n >> 7 & 127, n & 127) : b(n >> 24, n >> 16, n >> 8, n); }
    static byte[] tag(int version, int flags, byte[] body) { return cat(s("ID3"), b(version, 0, flags), size(body.length, true), body, new byte[64]); }
    static byte[] frame(int version, String id, byte[] d) { return cat(s(id), size(d.length, version == 4), b(0, 0), d); }

    public static void main(String[] a) throws Exception {
        eq("none", show(Lyrics.of(" \n\n")), "empty");
        eq("plain|One||Two", show(Lyrics.of("\nOne\r\n\r\nTwo\n")), "plain");
        eq("plain|[Chorus]|One", show(Lyrics.of("[Chorus]\nOne")), "a heading is not a time");
        eq("timed|1000 A|2500 B|61050 A", show(Lyrics.of("[ar:Someone]\n[00:01.00][01:01.05]A\n[00:02.5]<00:02.50>B")), "times");
        eq("timed|500 A|1500 B", show(Lyrics.of("[offset:+500]\n[00:01]A\n[00:02]B")), "offset");
        eq("plain|[Chorus: Ines Vale]|One|[Verse 2: Both]|Two", show(Lyrics.of("[ti:Song]\n[Chorus: Ines Vale]\nOne\n[Verse 2: Both]\nTwo\n[length: 3:10]")), "who sings stays, what the file says about itself goes");
        eq("timed|1000 A|2000 B|61000 A", show(Lyrics.of("[00:01.00] [01:01.00] A\n[00:02.00] B")), "a space between two times");
        Lyrics l = Lyrics.of("[00:01]A\n[00:02]B");
        eq("-1 0 1 1", l.at(0) + " " + l.at(1500) + " " + l.at(2000) + " " + l.at(99999), "which line");

        byte[] latin = cat(b(0), s("eng"), b(0), s("Caf\u00e9\nTwo"));
        for (int v : new int[]{3, 4}) {
            byte[] pic = frame(v, "APIC", new byte[300]);
            eq("plain|Caf\u00e9|Two", show(file(tag(v, 0, cat(pic, frame(v, "USLT", latin))))), "ID3 2." + v);
            eq("plain|Caf\u00e9|Two", show(file(tag(v, 0, cat(pic, frame(v, "USLT", cat(b(1), s("eng"), b(255, 254, 0, 0, 255, 254), "Caf\u00e9\nTwo".getBytes(StandardCharsets.UTF_16LE))))))), "UTF-16 in 2." + v);
            byte[] sung = cat(b(0), s("eng"), b(2, 1, 0), s("Hel"), b(0), size(1000, false), s("lo"), b(0), size(1200, false), s("\nYou"), b(0), size(3000, false));
            eq("timed|1000 Hello|3000 You", show(file(tag(v, 0, cat(frame(v, "USLT", latin), frame(v, "SYLT", sung))))), "sung lines win in 2." + v);
        }
        StringBuilder many = new StringBuilder("First"); for (int i = 0; i < 40; i++) many.append("\nLine ").append(i);
        byte[] longer = cat(b(0), s("eng"), b(0), s(many.toString()));
        for (int pad : new int[]{0, 64}) eq("Line 39", file(cat(s("ID3"), b(4, 0, 0), size(20 + longer.length + 3 + pad, true), s("USLT"), size(longer.length, false), b(0, 0), longer, s("TIT2"), size(3, true), b(0, 0), s("\0Hi"), new byte[pad])).lines.get(40).text, "sizes as old iTunes wrote them");
        eq("plain|Caf\u00e9|Two", show(file(tag(2, 0, cat(s("ULT"), b(0, 0, latin.length), latin)))), "ID3 2.2");
        eq("none", show(file(tag(3, 0, frame(3, "TIT2", s("\0Title"))))), "no words");
        eq("none", show(file(b(1, 2, 3))), "not music");
        eq("none", show(file(cat(s("ID3"), b(3, 0, 0, 1, 1, 1, 1), s("USLT")))), "cut off");

        java.util.Random r = new java.util.Random(7); // damaged files must end quietly, not hang or crash
        byte[] good = tag(3, 0, cat(frame(3, "APIC", new byte[40]), frame(3, "USLT", latin)));
        java.util.List<byte[]> seeds = new java.util.ArrayList<byte[]>();
        seeds.add(good);
        if (a.length > 0) for (File f : new File(a[0]).listFiles()) {
            byte[] raw = Files.readAllBytes(f.toPath());
            eq("plain|First line|Second line", show(file(raw)), f.getName());
            seeds.add(raw);
        }
        for (byte[] seed : seeds) for (int i = 0; i < 400; i++) {
            byte[] bad = seed.clone();
            for (int k = 0; k < 1 + i % 8; k++) bad[r.nextInt(Math.min(bad.length, 2000))] = (byte) r.nextInt();
            file(java.util.Arrays.copyOf(bad, 1 + r.nextInt(bad.length)));
            checks++;
        }
        // a small file next to the song
        Path d = Files.createTempDirectory("ly"); File song = d.resolve("a.b.wav").toFile(); Files.write(song.toPath(), s("RIFFxxxxWAVE"));
        eq("a.b.lrc", Lyrics.beside(song).getName(), "its name"); eq("none", show(Lyrics.of(song)), "nothing there");
        Files.write(Lyrics.beside(song).toPath(), "[re:Octave]\n[00:01.00]Größe\n[00:02.00]B\n".getBytes("UTF-8")); eq("timed|1000 Größe|2000 B", show(Lyrics.of(song)), "next to it");
        Files.write(Lyrics.beside(song).toPath(), "Größe".getBytes("windows-1252")); eq("plain|Größe", show(Lyrics.of(song)), "from an old program");
        Lyrics in = Lyrics.of("Inside"); eq("plain|Inside", show(Lyrics.with(in, song)), "its own first"); Files.write(Lyrics.beside(song).toPath(), "[00:01]A\n[00:02]B".getBytes()); eq("timed|1000 A|2000 B", show(Lyrics.with(in, song)), "but not when the other has times");
        System.out.println(checks + " lyrics checks passed");
    }
}
