package com.ev.octave;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * Changes real files. Make them with ffmpeg first (any mp3, flac, ogg, opus and m4a), then run:
 * javac -d /tmp/gt src/com/ev/octave/Tags.java src/com/ev/octave/Lyrics.java test/TagsTest.java && java -cp /tmp/gt com.ev.octave.TagsTest FOLDER cover.jpg
 * Without a folder it only makes sure that damaged files are refused and left alone.
 */
public class TagsTest {
    static int checks;
    static void eq(Object want, Object got, String what) { checks++; if (!Objects.equals(want, got)) throw new AssertionError(what + ": wanted " + want + ", got " + got); }
    static final String[] SMALL = {"Kite String", "Ines Vale", "Lanterns", "Ines", "2020", "4", "One\nTwo", "2"}, LARGE = new String[8];
    static final boolean[] ALL = {true, true, true, true, true, true, true, true};

    static void file(File from, byte[] cover, File dir) throws IOException {
        File f = new File(dir, from.getName());
        Files.copy(from.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
        String[] was = Tags.read(f);
        Tags.write(f, ALL, SMALL, Tags.KEEP);
        eq(Arrays.asList(SMALL), Arrays.asList(Tags.read(f)), "small, " + f);
        Tags.write(f, ALL, LARGE, cover);
        eq(Arrays.asList(LARGE), Arrays.asList(Tags.read(f)), "large, " + f);
        eq(true, Tags.pictured(f), "picture, " + f); eq(true, Arrays.equals(cover, Tags.picture(f)), "the same picture, " + f);
        try (java.nio.channels.FileChannel c = java.nio.channels.FileChannel.open(f.toPath())) { Lyrics l = Lyrics.read(c); eq(true, l != null && l.timed, "Lyrics reads them, " + f); eq(LARGE[6], l.text(), "and gives them back, " + f); }
        long size = f.length();
        Tags.write(f, new boolean[]{true, false, false, false, false, false}, new String[]{"Short", null, null, null, null, null}, Tags.KEEP);
        eq("Short", Tags.read(f)[0], "title only"); eq(LARGE[1], Tags.read(f)[1], "the others stay"); eq(true, Tags.pictured(f), "the picture stays");
        if (!f.getName().matches(".*\\.(ogg|opus)")) eq(size, f.length(), "changed in place, " + f);
        Tags.write(f, ALL, was, null);
        eq(Arrays.asList(was), Arrays.asList(Tags.read(f)), "back as it was, " + f); eq(false, Tags.pictured(f), "no picture");
        Tags.write(f, ALL, LARGE, cover); // left like this for another program to read
        // cut off anywhere: refused or changed, but never spoiled by half
        byte[] whole = Files.readAllBytes(from.toPath());
        Random r = new Random(5);
        for (int i = 0; i < 300; i++) {
            byte[] b = whole.clone();
            if (i % 2 == 0) b = Arrays.copyOf(b, r.nextInt(Math.min(b.length, 6000))); else for (int k = 0; k < 3; k++) b[r.nextInt(Math.min(b.length, 3000))] = (byte) r.nextInt();
            File x = new File(dir, "damaged." + f.getName());
            Files.write(x.toPath(), b);
            try { Tags.write(x, ALL, LARGE, cover); eq(LARGE[0], Tags.read(x)[0], "changed after all"); }
            catch (IOException e) { eq(true, Arrays.equals(b, Files.readAllBytes(x.toPath())), "refused and left alone, " + f + " " + i + " " + e); }
            x.delete();
        }
        for (String n : dir.list()) eq(false, n.endsWith(".tmp"), "nothing left behind");
    }

    public static void main(String[] a) throws Exception {
        StringBuilder s = new StringBuilder("Größe – 風 ");
        for (int i = 0; i < 700; i++) s.append("long words ");
        LARGE[0] = s.toString().trim(); LARGE[1] = "Björk"; LARGE[2] = "Ævi"; LARGE[3] = null; LARGE[4] = "1999"; LARGE[5] = "300"; LARGE[7] = "12";
        LARGE[6] = "[00:01.00]Größe – 風\n[00:02.50]" + LARGE[0];
        File dir = Files.createTempDirectory("tags").toFile();
        File bad = new File(dir, "x.mp3");
        for (byte[] b : new byte[][]{{}, {1, 2, 3}, "ID3".getBytes(), "fLaC".getBytes(), "OggS".getBytes(), "\0\0\0\u0018ftypM4A ".getBytes("ISO-8859-1"), "RIFFxxxxWAVEfmt ".getBytes()}) {
            Files.write(bad.toPath(), b);
            try { Tags.write(bad, ALL, SMALL, Tags.KEEP); throw new AssertionError("took " + new String(b)); } catch (IOException e) { eq(true, Arrays.equals(b, Files.readAllBytes(bad.toPath())), "left alone"); }
        }
        // two artists, each on its own: seen, so that nobody writes one over both
        ByteArrayOutputStream id3 = new ByteArrayOutputStream();
        id3.write(new byte[]{'I', 'D', '3', 4, 0, 0, 0, 0, 0, 24, 'T', 'P', 'E', '1', 0, 0, 0, 4, 0, 0, 3, 'A', 0, 'B'}); id3.write(new byte[10]); id3.write(new byte[]{(byte) 0xFF, (byte) 0xFB, (byte) 0x90, 0, 0, 0});
        Files.write(bad.toPath(), id3.toByteArray());
        eq("A", Tags.read(bad)[1], "the first artist"); eq(true, Tags.several(bad, Tags.ARTIST), "two artists"); eq(false, Tags.several(bad, Tags.ALBUM), "no album");
        Tags.write(bad, ALL, SMALL, Tags.KEEP); eq(false, Tags.several(bad, Tags.ARTIST), "one artist");
        if (a.length > 1) {
            File out = new File(a[0], "changed"); out.mkdirs();
            for (File f : new File(a[0]).listFiles()) if (f.isFile() && f.getName().matches(".*\\.(mp3|flac|ogg|opus|m4a)")) file(f, Files.readAllBytes(Paths.get(a[1])), out);
        }
        System.out.println("TagsTest: " + checks + " checks passed");
    }
}
