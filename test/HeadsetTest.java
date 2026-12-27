package com.ev.octave;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sony and Bose against made-up headphones that answer the way the real ones were recorded doing.
 * Run: javac -d /tmp/th src/com/ev/octave/{Headset,Sony,Bose}.java test/HeadsetTest.java && java -cp /tmp/th com.ev.octave.HeadsetTest
 */
public class HeadsetTest {
    static void is(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
    static void same(Object want, Object got, String what) { is(want.equals(got), what + ": wanted " + want + ", got " + got); }
    static byte[] un(String hex) { hex = hex.replace(" ", ""); byte[] b = new byte[hex.length() / 2]; for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16); return b; }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02x", x)); return s.toString(); }

    static class Line implements Headset.Wire {
        final List<String> out = new ArrayList<String>();
        long now = 1000;
        int changes;
        @Override public void write(byte[] b) { out.add(hex(b)); }
        @Override public void changed() { changes++; }
        @Override public long now() { return now; }
        String take() { String s = String.join(" ", out); out.clear(); return s; }
    }

    static void hear(Headset h, String hex) throws IOException { byte[] b = un(hex); h.received(b, b.length); }

    // ---------- Sony ----------

    /** Confirms what was sent and then gives the answers; checks every receipt. Returns the payloads asked for. */
    static final class FakeSony {
        final Line line = new Line();
        final Sony s;
        int turn = 0;
        final java.util.Map<String, String> answers = new java.util.HashMap<String, String>();
        final List<String> asked = new ArrayList<String>();
        FakeSony(boolean overEar) { s = new Sony(line, overEar); }

        void says(String payload) throws IOException {
            hear(s, hex(Sony.frame(0x0c, turn, un(payload))));
            is(line.out.contains(hex(Sony.frame(0x01, 1 - turn, new byte[0]))), "a receipt for " + payload);
            line.out.remove(hex(Sony.frame(0x01, 1 - turn, new byte[0])));
            turn = 1 - turn;
        }

        void run() throws IOException {
            while (!line.out.isEmpty()) {
                is(line.out.size() == 1, "one request at a time: " + line.out);
                byte[] f = un(line.out.remove(0));
                String p = hex(Arrays.copyOfRange(f, 7, f.length - 2));
                asked.add(p);
                hear(s, hex(Sony.frame(0x01, 1 - f[2], new byte[0])));
                if (answers.containsKey(p)) says(answers.get(p));
            }
        }
        String names() { StringBuilder b = new StringBuilder(); for (Headset.Mode m : s.modes) b.append(m.name).append(m.id == s.mode ? "* " : " "); return b.toString().trim(); }
    }

    static void sony() throws IOException {
        same("3e010100000000023c", hex(Sony.frame(1, 1, new byte[0])), "receipt");
        same("3e0c000000000200000e3c", hex(Sony.frame(0x0c, 0, un("0000"))), "hello");
        is(Sony.overEar("WH-1000XM6") && !Sony.overEar("WF-1000XM5") && !Sony.overEar(null), "over-ear by name");

        FakeSony x = new FakeSony(true); // a WH-1000XM6
        x.answers.put("0000", "0100030030320000");
        x.answers.put("2200", "23005500");
        x.answers.put("6619", "671901010000050000");
        x.s.start(); x.run();
        same(85, x.s.battery(), "battery"); is(!x.s.charging, "not charging");
        same("Noise cancelling* Ambient Off", x.names(), "modes"); is(!x.s.levelCounts(), "level only in ambient");
        is(!x.s.keeps, "no equalizer of their own that is known"); int[] some = {6, 3, 0, 0, 0, 0, 0, 0, -1, -9};
        x.asked.clear(); x.s.setSound(some); x.run(); same("[]", x.asked.toString(), "so none is sent");
        x.says("51040a0d09"); x.answers.put("5604", "570430" + "0a0606060606060606060c"); x.run();
        is(x.s.keeps, "ten sliders"); same("[0, 0, 0, 0, 0, 0, 0, 0, 0, 6]", Arrays.toString(x.s.inside), "what they are set to");
        x.asked.clear(); x.answers.put("5604", "5704a00a0c090606060606060500");
        x.s.setSound(some); x.run(); same("[5804a00a0c090606060606060500, 5604]", x.asked.toString(), "a curve, within six steps, and asked what became of it");
        same("[6, 3, 0, 0, 0, 0, 0, 0, -1, -6]", Arrays.toString(x.s.inside), "they have it");
        x.asked.clear(); for (int i = 0; i <= 5; i++) x.s.setSound(new int[]{i, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        x.answers.put("5604", "5704a00a0b060606060606060606"); x.run();
        same("5604", x.asked.get(x.asked.size() - 1), "asked last"); is(x.asked.contains("5804a00a0b060606060606060606") && x.asked.size() <= 5, "the first and last of a drag: " + x.asked); same(5, x.s.inside[0], "the last one counts");
        x.says("5904300a0b0b0606060606060606"); same(5, x.s.inside[1], "told by themselves"); x.says("5904000a0b0b06"); same(5, x.s.inside[1], "too short is not believed");
        x.asked.clear(); x.s.refresh(false); x.run(); is(x.asked.contains("5604"), "asked again while it isn't what was sent");
        x.answers.remove("5604"); x.s.told = null;
        x.asked.clear();
        x.s.choose(Sony.AMBIENT); x.run();
        same("[681901010100050000]", x.asked.toString(), "to ambient"); is(x.s.levelCounts(), "level in ambient");
        x.asked.clear();
        for (int i = 6; i <= 20; i++) x.s.setLevel(i); // a drag, faster than the receipts
        x.run();
        same("[681901010100060000, 681901010100140000]", x.asked.toString(), "a drag sends its first and last"); same(20, x.s.level, "level");
        x.says("691901000000140000"); same("Noise cancelling Ambient Off*", x.names(), "the button on the headphones");
        x.says("691900010100140000"); same("Noise cancelling Ambient Off*", x.names(), "a hand over the cup changes nothing");
        x.says("691901010101030000"); same(3, x.s.level, "level told");
        x.asked.clear(); x.s.choose(Sony.NOTHING); x.run(); same("[681901000001030000]", x.asked.toString(), "focus on voice is kept");
        x.says("230962017600"); same(85, x.s.battery(), "nonsense about earbuds is not believed");

        // chunks, noise on the line, a damaged message, escaped bytes
        x.says("23003c00"); same(60, x.s.battery(), "a battery of 3c has to be escaped");
        byte[] f = Sony.frame(0x0c, 0, un("23003200"));
        for (byte b : f) x.s.received(new byte[]{b}, 1);
        same(50, x.s.battery(), "byte by byte"); x.line.take();
        f[f.length - 2]++; x.s.received(f, f.length); same("", x.line.take(), "a damaged message gets no receipt");
        hear(x.s, "3e0c3c3e3c00ff3e3d3c"); same("", x.line.take(), "rubbish");

        // a lost receipt: sent again as it was, then given up
        x.s.choose(Sony.AMBIENT);
        String first = x.line.take();
        x.line.now += 1600; x.s.tick(); same(first, x.line.take(), "again");
        x.line.now += 1600; x.s.tick(); same(first, x.line.take(), "and again");
        x.line.now += 1600;
        try { x.s.tick(); is(false, "silence ends the connection"); } catch (IOException e) { /* right */ }

        FakeSony b = new FakeSony(false); // earbuds that only know the older way
        b.answers.put("0000", "0100030030180000");
        b.answers.put("2209", "230950004b01");
        b.answers.put("220a", "230a3c01");
        b.answers.put("6615", "6715010101010e");
        b.s.start(); b.run();
        same(75, b.s.battery(), "the lower earbud"); same(60, b.s.box, "case"); is(b.s.modes.isEmpty(), "no noise control yet");
        b.line.now += 1600; b.s.tick(); b.run();
        same("Noise cancelling Ambient* Off", b.names(), "found the other way"); same(14, b.s.level, "level");
        b.asked.clear(); b.s.choose(Sony.CANCELLING); b.run(); same("[6815010100010e]", b.asked.toString(), "set the same way");
        b.line.now += 5000; b.s.tick(); same("", b.line.take(), "stops looking");
    }

    // ---------- Bose ----------

    static String mode(int id, String name, boolean own, boolean ready) {
        byte[] p = new byte[52];
        p[0] = 31; p[1] = 6; p[2] = 3; p[3] = 48; p[4] = (byte) id; p[7] = (byte) (own ? 1 : 0); p[8] = (byte) (ready ? 1 : 0);
        byte[] n = name.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        System.arraycopy(n, 0, p, 10, n.length);
        return hex(p);
    }

    static void bose() throws IOException {
        Line line = new Line();
        Bose b = new Bose(line);
        b.start();
        same("02020100", line.take(), "battery first");
        hear(b, "020203103cffff013cffff023cffff0450ffff03"); // as recorded from the earbuds
        same(60, b.battery(), "battery"); same(60, b.left, "left"); same(60, b.right, "right"); same(80, b.box, "case");
        same("1f010500", line.take(), "modes");
        hear(b, "1f010700");
        same("1f030100", line.take(), "which mode");
        hear(b, mode(0, "Quiet", false, false) + mode(1, "Aware", false, false) + mode(2, "Immersion", false, false) + mode(4, "Home", true, true) + mode(5, "None", true, false));
        hear(b, "1f03030100");
        same("1f0a0100", line.take(), "level");
        String level = "1f0a03050500020101";
        for (int i = 0; i < level.length(); i += 2) hear(b, level.substring(i, i + 2));
        StringBuilder names = new StringBuilder();
        for (Headset.Mode m : b.modes) names.append(m.name).append(' ');
        same("Quiet Aware Immersion Home ", names.toString(), "only modes that were set up"); same(0, b.mode, "quiet"); same(5, b.level, "level 5");

        b.choose(1);
        same("1f0305020100", line.take(), "to aware, without a voice"); same(1, b.mode, "shown at once");
        hear(b, "1f03060101"); same("1f0a0100", line.take(), "its level"); hear(b, "1f0a03050a00000001"); same(10, b.level, "level of aware");

        b.setLevel(9); b.setLevel(8); b.setLevel(3);
        same("1f0a02050900000001", line.take(), "the first of a drag");
        hear(b, "1f0a03050900000001"); same(3, b.level, "an answer from the middle of a drag does not move it back");
        same("1f0a02050300000001", line.take(), "the last of a drag");
        hear(b, "1f0a03050300000001"); same("", line.take(), "quiet");

        b.choose(2); line.take(); hear(b, "1f03040108"); // refused
        line.take(); hear(b, "1f0a03050300000001"); same("1f030100", line.take(), "asks what is true"); hear(b, "1f03030101"); same(1, b.mode, "back to aware");
        line.take(); hear(b, "1f0a03050300000001"); line.take();

        // no answer to one thing doesn't stop the rest
        b.refresh(true);
        for (int i = 0; i < 2; i++) { line.now += 1600; b.tick(); same("02020100", line.out.get(line.out.size() - 1), "again"); }
        line.take(); line.now += 1600; b.tick(); same("1f030100", line.take(), "goes on");

        Bose silent = new Bose(line);
        silent.start();
        for (int i = 0; i < 2; i++) { line.now += 1600; silent.tick(); }
        line.now += 1600;
        try { silent.tick(); is(false, "never heard"); } catch (IOException e) { /* right: the other service is tried */ }
    }

    public static void main(String[] a) throws IOException { sony(); bose(); System.out.println("Headset checks passed"); }
}
