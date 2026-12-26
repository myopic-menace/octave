package com.ev.octave;

/** Run: tools/checks/plain.sh */
public class SungTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    public static void main(String[] a) {
        Lyrics l = Lyrics.of("[00:10.00]The ferry leaves at night\n[00:14.50]Don’t wait for me\n[00:18.00]\n[00:20.00]I’ll be on the pier (ooh)\n[00:24.00]The ferry leaves again");
        String all = Sung.bare(l);
        is(all.equals(" the ferry leaves at night dont wait for me ill be on the pier ooh the ferry leaves again "), all);
        Sung.Place p = Sung.find(l, Sung.look("dont WAIT"));
        is(p.ms == 14500 && p.line.equals("Don’t wait for me"), "a line");
        p = Sung.find(l, Sung.look("wait for me, I'll be"));
        is(p.ms == 14500 && p.line.equals("Don’t wait for me / I’ll be on the pier (ooh)"), "over the end of a line: " + p.line);
        p = Sung.find(l, Sung.look("the ferry leaves ag"));
        is(p.ms == 24000 && p.line.equals("The ferry leaves again"), "the last line, half typed");
        is(Sung.find(l, Sung.look("the ferry")).ms == 10000, "the first line");
        is(Sung.find(l, Sung.look("erry leaves")) == null, "not from the middle of a word");
        is(Sung.look("the") == null && Sung.look("  ") == null && Sung.look("?!...") == null && Sung.look("love") != null && Sung.look("夜の") != null, "too short");
        p = Sung.find(Lyrics.of("One line\nAnother line"), Sung.look("another"));
        is(p.ms == -1 && p.line.equals("Another line"), "without times");
        is(Sung.find(null, " x") == null && Sung.find(l, null) == null, "nothing");
        // every place a word starts is found, and with its own line
        String[] w = all.trim().split(" ");
        for (int i = 0; i < w.length; i++) for (int k = i + 1; k <= w.length; k++) {
            String s = Sung.look(String.join(" ", java.util.Arrays.copyOfRange(w, i, k)));
            is(s == null || Sung.find(l, s) != null, "found " + s);
        }
        System.out.println("Sung checks passed");
    }
}
