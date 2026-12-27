package com.ev.octave;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Sony's control protocol, second version: WH-1000XM5 and XM6, WF-1000XM4 and XM5, LinkBuds.
 * Learned from the notes and code of XM Control, https://github.com/7rulnik/xm-control (MIT, Copyright (c) 2026 7rulnik).
 *
 * A message is 3e, then type, turn, length in four bytes, payload and the sum of all those, then 3c. The bytes 3c to 3e are escaped inside.
 * Both sides wait for a receipt after every message, and the turn goes back and forth between 0 and 1.
 */
final class Sony extends Headset {
    static final String SERVICE = "956c7b26-d49a-4ba8-b03f-b17d393cb6e2";
    static final int CANCELLING = 0, AMBIENT = 1, NOTHING = 2;
    private static final int START = 0x3e, END = 0x3c, ESCAPE = 0x3d;
    private static final int RECEIPT = 0x01, COMMAND = 0x0c, COMMAND_2 = 0x0e;

    /** The equalizer of the XM6: ten sliders with 13 places each, the middle one is flat. Others have fewer sliders, at other pitches. */
    private static final int SLIDERS = 10, MIDDLE = 6;

    private final boolean overEar;
    /** The ways of asking for noise control, by model. The first one that is answered is kept. */
    private final int[] ways;
    private int way, kind;
    private boolean windByte, voice, greeted;
    private long askedAt;
    private int turn;
    private final ByteArrayOutputStream in = new ByteArrayOutputStream();
    private boolean reading;

    Sony(Wire wire, boolean overEar) {
        super(wire);
        this.overEar = overEar;
        ways = overEar ? new int[]{0x19, 0x17, 0x15} : new int[]{0x17, 0x15, 0x19};
        least = 1;
        most = 20;
    }

    static boolean overEar(String name) { return name != null && (name.startsWith("WH-") || name.startsWith("ULT WEAR")); }

    @Override boolean strict() { return true; }
    @Override boolean levelCounts() { return mode == AMBIENT; }

    @Override synchronized void start() throws IOException { ask(new Ask("hello", 0x00, 0x00)); }

    @Override synchronized void refresh(boolean battery) throws IOException {
        if (!greeted) return;
        if (battery) {
            if (overEar) ask(new Ask("battery", 0x22, 0x00));
            else { ask(new Ask("battery", 0x22, 0x09)); ask(new Ask("case", 0x22, 0x0a)); }
        }
        if (kind != 0) ask(new Ask("noise?", 0x66, kind));
        if (told != null && !java.util.Arrays.equals(told, inside)) askSound();
    }

    private void askWay() throws IOException { askedAt = wire.now(); ask(new Ask("noise?", 0x66, ways[way])); }

    @Override synchronized void tick() throws IOException {
        super.tick();
        if (greeted && kind == 0 && way < ways.length && !busy("noise?") && wire.now() - askedAt > PATIENCE_MS && ++way < ways.length) askWay();
    }

    @Override synchronized void choose(int id) throws IOException { if (kind == 0) return; mode = id; tell(); }

    @Override synchronized void setLevel(int v) throws IOException { if (kind == 0) return; level = within(v, least, most); tell(); }

    /** Sent as a curve of the person's own (a0), which changes none of the ready-made sounds in Sony's app. A step up or down is taken for a decibel; Sony doesn't say. */
    @Override synchronized void setSound(int[] levels) throws IOException {
        if (!keeps) return;
        int[] m = new int[4 + SLIDERS];
        m[0] = 0x58; m[1] = 0x04; m[2] = 0xa0; m[3] = SLIDERS;
        for (int i = 0; i < SLIDERS; i++) m[4 + i] = MIDDLE + within(levels[i], -MIDDLE, MIDDLE);
        told = levels.clone();
        ask(new Ask("sound", m));
        askSound();
    }

    private void askSound() throws IOException { ask(new Ask("sound?", 0x56, 0x04)); }

    private void tell() throws IOException {
        int on = mode == NOTHING ? 0 : 1, outside = mode == AMBIENT ? 1 : 0, much = within(level, least, most), v = voice ? 1 : 0;
        ask(kind == 0x19 ? new Ask("noise", 0x68, kind, 1, on, outside, v, much, 0, 0)
                : windByte ? new Ask("noise", 0x68, kind, 1, on, outside, 2, v, much) : new Ask("noise", 0x68, kind, 1, on, outside, v, much));
        wire.changed();
    }

    // ---------- Messages ----------

    @Override byte[] frame(Ask a) { return frame(COMMAND, turn, a.what); }

    static byte[] frame(int type, int turn, byte[] payload) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(START);
        int n = payload.length, sum = 0;
        byte[] head = bytes(type, turn, n >>> 24, n >>> 16, n >>> 8, n);
        for (byte b : head) { sum += u(b); put(out, u(b)); }
        for (byte b : payload) { sum += u(b); put(out, u(b)); }
        put(out, sum & 0xff);
        out.write(END);
        return out.toByteArray();
    }

    private static void put(ByteArrayOutputStream out, int v) {
        if (v >= END && v <= START) { out.write(ESCAPE); out.write(v & 0xef); } else out.write(v);
    }

    @Override synchronized void received(byte[] b, int count) throws IOException {
        for (int i = 0; i < count; i++) {
            int v = u(b[i]);
            if (v == START) { in.reset(); reading = true; }
            else if (reading && v == END) { reading = false; message(in.toByteArray()); }
            else if (reading) in.write(v);
        }
    }

    private void message(byte[] raw) throws IOException {
        ByteArrayOutputStream clean = new ByteArrayOutputStream();
        for (int i = 0; i < raw.length; i++) {
            if (u(raw[i]) != ESCAPE) clean.write(raw[i]);
            else if (++i < raw.length) clean.write(u(raw[i]) | 0x10);
            else return;
        }
        byte[] m = clean.toByteArray();
        int sum = 0;
        for (int i = 0; i < m.length - 1; i++) sum += u(m[i]);
        if (m.length < 7 || (sum & 0xff) != u(m[m.length - 1])) return; // damaged; it comes again
        int length = u(m[2]) << 24 | u(m[3]) << 16 | u(m[4]) << 8 | u(m[5]), type = u(m[0]);
        if (length != m.length - 7) return;
        heard = true;
        if (type == RECEIPT) {
            if (sent() != null && u(m[1]) == 1 - turn) { turn = u(m[1]); answered(); }
            return;
        }
        if (type != COMMAND && type != COMMAND_2) return;
        // Every message gets its receipt, wanted or not: earbuds send nothing more until they have it.
        wire.write(frame(RECEIPT, 1 - u(m[1]), new byte[0]));
        if (type == COMMAND) read(java.util.Arrays.copyOfRange(m, 6, m.length - 1));
    }

    private void read(byte[] p) throws IOException {
        if (p.length == 0) return;
        switch (u(p[0])) {
            case 0x01:
                if (greeted) return;
                greeted = true;
                refresh(true);
                askWay();
                ask(new Ask("sliders?", 0x50, 0x04, 0x01));
                return;
            case 0x23:
            case 0x25: battery(p); return;
            case 0x67:
            case 0x69: noise(p); return;
            case 0x51:
                if (keeps || p.length < 4 || u(p[1]) != 0x04 || u(p[2]) != SLIDERS || u(p[3]) != 2 * MIDDLE + 1) return;
                keeps = true;
                askSound();
                return;
            case 0x57:
            case 0x59: sound(p); return;
            default:
        }
    }

    private void battery(byte[] p) {
        if (p.length < 4) return;
        int what = u(p[1]);
        // over-ear headphones answer the earbuds' questions with nonsense, so each kind is only believed where it belongs
        if (what == 0x00 && overEar) { whole = percent(u(p[2])); charging = u(p[3]) == 1; }
        else if ((what == 0x09 || what == 0x01) && !overEar && p.length >= 6) { left = percent(u(p[2])); right = percent(u(p[4])); charging = u(p[3]) == 1 && u(p[5]) == 1; }
        else if (what == 0x0a && !overEar) box = percent(u(p[2]));
        else return;
        wire.changed();
    }

    private void sound(byte[] p) throws IOException {
        if (!keeps || p.length != 4 + SLIDERS || u(p[1]) != 0x04 || u(p[3]) != SLIDERS) return;
        int[] now = new int[SLIDERS];
        for (int i = 0; i < SLIDERS; i++) { now[i] = u(p[4 + i]) - MIDDLE; if (now[i] > MIDDLE) return; }
        if (busy("sound")) { askSound(); return; } // from before the newest sound got there
        inside = now;
        wire.changed();
    }

    private void noise(byte[] p) {
        int k = p.length > 1 ? u(p[1]) : 0;
        boolean known = k == 0x19 && p.length == 9 || (k == 0x17 || k == 0x15) && (p.length == 7 || k == 0x17 && p.length == 8);
        if (!known || u(p[2]) != 1) return; // 0 while a hand covers the cup, or from headphones that don't know this way of asking
        if (kind != 0 && k != kind) return;
        if (modes.isEmpty()) { modes.add(new Mode(CANCELLING, QUIET, "Noise cancelling")); modes.add(new Mode(AMBIENT, OUTSIDE, "Ambient")); modes.add(new Mode(NOTHING, OFF, "Off")); }
        boolean first = kind == 0;
        kind = k;
        windByte = k == 0x17 && p.length == 8;
        int at = k == 0x19 ? 5 : p.length - 2;
        voice = u(p[at]) == 1;
        if (!first && busy("noise")) return;
        mode = u(p[3]) == 0 ? NOTHING : u(p[4]) == 1 ? AMBIENT : CANCELLING;
        level = within(u(p[at + 1]), 0, most);
        wire.changed();
    }
}
