package com.ev.octave;

/** What a song is like: its beat, how much happens in it and the color of its sound. {@link Pulse} finds it out; Octave keeps it. Pure Java. */
final class Feel {
    static final int BANDS = 24;
    /** From here on a beat is clear enough to walk to. With 999 songs whose tempo people had tapped, 99 of 100 above it were right, counting half and double as right. */
    static final double CLEAR = 0.4;

    /** Beats a minute. Only worth something when {@link #clear} is high. */
    final double tempo;
    /** 0 for no beat at all, 1 for a drum machine. */
    final double clear;
    /** How many notes and drums start in a second. */
    final double busy;
    /** Decibels in each band against the song's middle, and how much they move there. */
    final double[] tone, moves;

    Feel(double tempo, double clear, double busy, double[] tone, double[] moves) {
        this.tempo = tempo;
        this.clear = clear;
        this.busy = busy;
        this.tone = tone;
        this.moves = moves;
    }

    boolean beat() { return clear >= CLEAR && tempo > 0; }

    /** 0 for the same, about 1 for two songs that have nothing to do with each other. By this alone, 47 of 100 of the ten nearest among 999 songs of ten kinds were of the same kind; 10 would be chance. */
    double far(Feel o) {
        double tones = 0, move = 0;
        for (int i = 0; i < BANDS; i++) {
            tones += (tone[i] - o.tone[i]) * (tone[i] - o.tone[i]);
            move += (moves[i] - o.moves[i]) * (moves[i] - o.moves[i]);
        }
        double d = 0.3 * Math.sqrt(tones / BANDS) / 6 + 0.3 * Math.sqrt(move / BANDS) / 3
            + 0.15 * Math.min(1, Math.abs(clear - o.clear) / 0.3) + 0.1 * Math.min(1, Math.abs(busy - o.busy) / 1.5);
        double sure = Math.min(1, Math.min(clear, o.clear) / CLEAR);
        return d + 0.15 * (sure * apart(tempo, o.tempo) + (1 - sure) * 0.5);
    }

    /** From 0 to 1; half and double the tempo feel the same. */
    private static double apart(double a, double b) {
        if (a <= 0 || b <= 0) return 0.5;
        double o = Math.log(a / b) / Math.log(2);
        return 2 * Math.abs(o - Math.rint(o));
    }

    private static final int VERSION = 1;

    /** To keep one with every song, in 54 bytes. */
    byte[] pack() {
        byte[] out = new byte[6 + 2 * BANDS];
        int t = (int) Math.round(tempo * 100);
        out[0] = VERSION;
        out[1] = (byte) (t >> 8);
        out[2] = (byte) t;
        out[3] = (byte) Math.round(Math.max(0, Math.min(1, clear)) * 100);
        out[4] = (byte) Math.min(127, Math.round(busy * 10));
        for (int i = 0; i < BANDS; i++) {
            out[6 + i] = (byte) Math.max(-127, Math.min(127, Math.round(tone[i] * 2)));
            out[6 + BANDS + i] = (byte) Math.max(0, Math.min(127, Math.round(moves[i] * 4)));
        }
        return out;
    }

    /** Null for anything else, also from a later version. */
    static Feel unpack(byte[] b) {
        if (b == null || b.length != 6 + 2 * BANDS || b[0] != VERSION) return null;
        double[] tone = new double[BANDS], moves = new double[BANDS];
        for (int i = 0; i < BANDS; i++) { tone[i] = b[6 + i] / 2.0; moves[i] = b[6 + BANDS + i] / 4.0; }
        return new Feel(((b[1] & 255) << 8 | b[2] & 255) / 100.0, b[3] / 100.0, b[4] / 10.0, tone, moves);
    }
}
