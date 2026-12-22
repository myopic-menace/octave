package com.ev.octave;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;

/**
 * Bose's control protocol, as the QuietComfort Ultra (2nd Gen) earbuds and headphones speak it.
 * Learned from the notes and code of bosectl, https://github.com/aaronsb/bosectl (MIT, Copyright (c) 2026 Aaron Bockelie).
 *
 * A message is block, function, what to do, length and payload. Quiet, Aware and the rest are modes; how much of the outside
 * comes in is a level from 0, all quiet, to 10, and can be moved in any mode.
 */
final class Bose extends Headset {
    /** The plain serial service. Some models answer on Bose's own one instead. */
    static final String SERVICE = "00001101-0000-1000-8000-00805f9b34fb", OWN_SERVICE = "00000000-deca-fade-deca-deafdecacaff";
    private static final int GET = 1, SET_GET = 2, STATUS = 3, ERROR = 4, BEGIN = 5, RESULT = 6, PROCESSING = 7;
    private static final int MODES = 31;
    private static final String[] BUILT_IN = {"Quiet", "Aware", "Immersion", "Cinema"};

    private byte[] in = new byte[0];
    /** The live settings as last read: level, automatic, spatial, wind, cancelling. */
    private byte[] live;

    Bose(Wire wire) { super(wire); most = 10; }

    @Override boolean levelCounts() { return level != UNKNOWN; }

    @Override synchronized void start() throws IOException {
        ask(new Ask("battery", 2, 2, GET, 0));
        ask(new Ask("modes", MODES, 1, BEGIN, 0));
        refresh(false);
    }

    @Override synchronized void refresh(boolean battery) throws IOException {
        if (battery) ask(new Ask("battery", 2, 2, GET, 0));
        ask(new Ask("mode?", MODES, 3, GET, 0));
        ask(new Ask("level?", MODES, 10, GET, 0));
    }

    @Override synchronized void choose(int id) throws IOException {
        mode = id;
        ask(new Ask("mode", MODES, 3, BEGIN, 2, id, 0)); // 0: without saying the name aloud
        ask(new Ask("level?", MODES, 10, GET, 0));       // every mode brings its own level
        wire.changed();
    }

    /** With noise cancelling off or the wind setting on the level can't be heard, so moving it sets those too. */
    @Override synchronized void setLevel(int v) throws IOException {
        if (live == null) return;
        level = within(v, least, most);
        ask(new Ask("level", MODES, 10, SET_GET, 5, level, 0, live[2], 0, 1));
        wire.changed();
    }

    @Override byte[] frame(Ask a) { return a.what; }

    @Override synchronized void received(byte[] b, int count) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        all.write(in, 0, in.length);
        all.write(b, 0, count);
        in = all.toByteArray();
        int at = 0;
        while (in.length - at >= 4 && in.length - at >= 4 + u(in[at + 3])) {
            int end = at + 4 + u(in[at + 3]);
            message(u(in[at]), u(in[at + 1]), u(in[at + 2]) & 0x0f, Arrays.copyOfRange(in, at + 4, end));
            at = end;
        }
        in = Arrays.copyOfRange(in, at, in.length);
    }

    private void message(int block, int function, int op, byte[] p) throws IOException {
        heard = true;
        boolean refused = op == ERROR;
        if (op != STATUS && op != RESULT && op != PROCESSING && !refused) return;
        if (!refused) read(block, function, p);
        Ask s = sent();
        if (s == null || u(s.what[0]) != block || u(s.what[1]) != function) return;
        boolean told = s.kind.equals("mode") || s.kind.equals("level");
        answered();
        if (refused && told) refresh(false); // show what is true again
    }

    private void read(int block, int function, byte[] p) {
        if (block == 2 && function == 2) battery(p);
        else if (block == MODES && function == 3 && p.length > 0) { if (!queued("mode")) mode = u(p[0]); }
        else if (block == MODES && function == 6) named(p);
        else if (block == MODES && function == 10 && p.length >= 5) { live = p; if (!queued("level")) level = within(u(p[0]), least, most); }
        else return;
        wire.changed();
    }

    /** Four bytes for each part: percent, two unused, and which part. Headphones have a single one, numbered 0. */
    private void battery(byte[] p) {
        if (p.length < 4) { if (p.length > 0) whole = percent(u(p[0])); return; }
        for (int i = 0; i + 3 < p.length; i += 4) {
            int v = percent(u(p[i]));
            switch (u(p[i + 3])) {
                case 0: whole = v; break;
                case 1: right = v; break;
                case 2: left = v; break;
                case 3: box = v; break;
                default: // 4 is both earbuds together
            }
        }
    }

    /** One mode with its name. The first four are built in; the others count once they were set up in the Bose app. */
    private void named(byte[] p) {
        if (p.length < 38) return;
        int id = u(p[0]), end = 6;
        while (end < 38 && p[end] != 0) end++;
        String name = new String(p, 6, end - 6, java.nio.charset.StandardCharsets.UTF_8).trim();
        if (id < BUILT_IN.length && name.isEmpty()) name = BUILT_IN[id];
        if (name.isEmpty() || id >= BUILT_IN.length && (p[4] == 0 || name.equals("None"))) return;
        int kind = id == 0 ? QUIET : id == 1 ? OUTSIDE : id < BUILT_IN.length ? AROUND : OWN, at = 0;
        while (at < modes.size() && modes.get(at).id < id) at++;
        if (at < modes.size() && modes.get(at).id == id) modes.set(at, new Mode(id, kind, name)); else modes.add(at, new Mode(id, kind, name));
    }
}
