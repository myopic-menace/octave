package com.ev.octave;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What a pair of headphones says about itself, and what it can be told: battery, noise control and how much of the outside comes in.
 * {@link Sony} and {@link Bose} know the words. Pure Java, tested by test/HeadsetTest.java against made-up headphones; {@link Headphones} brings the Bluetooth.
 *
 * Requests go out one at a time. A second one of the same kind replaces the first while that still waits, so a slider can be dragged freely.
 */
abstract class Headset {
    interface Wire {
        void write(byte[] b) throws IOException;
        /** Something to show has changed. Called with the headset locked, from any thread. */
        void changed();
        long now();
    }

    static final class Mode {
        final int id, kind;
        final String name;
        Mode(int id, int kind, String name) { this.id = id; this.kind = kind; this.name = name; }
    }

    /** What a mode is for, whatever its maker calls it. */
    static final int QUIET = 0, OUTSIDE = 1, OFF = 2, AROUND = 3, OWN = 4;
    static final int UNKNOWN = -1;
    /** How long a request waits for its answer, and how often it is sent. */
    static final long PATIENCE_MS = 1500;
    static final int TRIES = 3;

    /** In percent. Over-ear headphones have only `whole`, earbuds the other three. */
    int whole = UNKNOWN, left = UNKNOWN, right = UNKNOWN, box = UNKNOWN;
    boolean charging;
    final List<Mode> modes = new ArrayList<Mode>();
    /** The id of the mode it is in. */
    int mode = UNKNOWN;
    /** How much of the outside is let in, from {@link #least} to {@link #most}. */
    int level = UNKNOWN;
    int least, most;
    /** Whether they have an equalizer of their own with Octave's ten sliders ({@link Tone#fit}). */
    boolean keeps;
    /** What that equalizer is set to, as they said it last, and what Octave asked for on this connection; null until then. */
    int[] inside, told;
    /** True once it has answered at all. */
    boolean heard;

    final Wire wire;
    private final List<Ask> waiting = new ArrayList<Ask>();
    private Ask sent;
    private long sentAt;
    private int tries;
    private boolean lost;

    static final class Ask {
        final String kind;
        final byte[] what;
        Ask(String kind, int... what) { this.kind = kind; this.what = bytes(what); }
    }

    Headset(Wire wire) { this.wire = wire; }

    // ---------- For the screen ----------

    abstract void choose(int modeId) throws IOException;
    abstract void setLevel(int level) throws IOException;
    /** Gives them a sound to keep, for every app. Only where {@link #keeps} is true. */
    void setSound(int[] levels) throws IOException {}
    /** Whether {@link #level} does anything in the mode it is in now. */
    abstract boolean levelCounts();

    /** The lower earbud, or the headphones; what a single number should say. */
    final synchronized int battery() {
        if (whole != UNKNOWN) return whole;
        if (left == UNKNOWN || right == UNKNOWN) return Math.max(left, right);
        return Math.min(left, right);
    }

    // ---------- For the connection ----------

    abstract void start() throws IOException;
    abstract void received(byte[] b, int count) throws IOException;
    /** Asks again for what the headphones may not tell by themselves. */
    abstract void refresh(boolean battery) throws IOException;
    /** The request as it goes over the air. */
    abstract byte[] frame(Ask a);

    /** Call it a few times a second. */
    synchronized void tick() throws IOException {
        if (sent == null || wire.now() - sentAt < PATIENCE_MS) return;
        if (tries >= TRIES) {
            if (!heard || strict()) { lost = true; throw new IOException("No answer to " + sent.kind); }
            sent = null; // this one is not known here; the rest may be
            next();
        } else transmit();
    }

    /** True where every request has to be confirmed, so that silence means the connection is gone. */
    boolean strict() { return false; }

    final synchronized void ask(Ask a) throws IOException {
        for (int i = 0; i < waiting.size(); i++) if (waiting.get(i).kind.equals(a.kind)) { waiting.set(i, a); return; }
        waiting.add(a);
        next();
    }

    /** True while a request of this kind is on its way, so that an older answer doesn't undo it on the screen. */
    final boolean busy(String kind) {
        return sent != null && sent.kind.equals(kind) || queued(kind);
    }

    /** The same, but only while it still waits for its turn. */
    final boolean queued(String kind) { for (Ask a : waiting) if (a.kind.equals(kind)) return true; return false; }

    final Ask sent() { return sent; }
    final void answered() throws IOException { sent = null; next(); }

    private void next() throws IOException {
        if (sent != null || waiting.isEmpty() || lost) return;
        sent = waiting.remove(0);
        tries = 0;
        transmit();
    }

    private void transmit() throws IOException {
        tries++;
        sentAt = wire.now();
        wire.write(frame(sent));
    }

    static byte[] bytes(int... v) { byte[] b = new byte[v.length]; for (int i = 0; i < v.length; i++) b[i] = (byte) v[i]; return b; }
    static int u(byte b) { return b & 0xff; }
    static int percent(int v) { return v >= 0 && v <= 100 ? v : UNKNOWN; }
    static int within(int v, int low, int high) { return Math.max(low, Math.min(high, v)); }
}
