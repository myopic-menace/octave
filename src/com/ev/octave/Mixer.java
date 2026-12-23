package com.ev.octave;

import android.media.audiofx.AudioEffect;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.util.Log;

/**
 * Changes the sound of one sound session. Android's DynamicsProcessing takes as many bands as we like, so it can follow
 * the ten sliders; the phone's Equalizer, which mostly has five, stands in where that is missing. Everything here may
 * throw a RuntimeException when the phone has neither.
 */
final class Mixer {
    /** Bands of a sixth of an octave, up to 20 kHz; the last one takes the rest. */
    static final int BANDS = 60;
    /** Android rounds this up to 4096 samples or more, 12 hertz apart, which the lowest sliders need. */
    private static final float FRAME_MS = 50;

    private DynamicsProcessing fine;
    private Equalizer plain;
    private final float[] gains = new float[BANDS];

    Mixer(int session) {
        try {
            DynamicsProcessing.Eq eq = new DynamicsProcessing.Eq(true, true, BANDS);
            for (int b = 0; b < BANDS; b++) eq.setBand(b, new DynamicsProcessing.EqBand(true, b == BANDS - 1 ? 96000 : (float) edge(b + 1), 0));
            fine = new DynamicsProcessing(0, session, new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, BANDS, false, 0, false, 0, false)
                .setPreferredFrameDuration(FRAME_MS).setPreEqAllChannelsTo(eq).build());
        } catch (RuntimeException e) {
            Log.w("Octave", "No fine equalizer", e);
            usePlain(session);
        }
        this.session = session;
    }
    private final int session;

    private void usePlain(int session) {
        if (fine != null) fine.release();
        fine = null;
        plain = new Equalizer(0, session);
    }

    static double edge(int b) { return 20 * Math.pow(2, b / 6.0); }

    /** Only the bands that change are sent, so that a slider can be dragged smoothly. */
    void set(double[] levels) {
        if (fine != null) try {
            for (int b = 0; b < BANDS; b++) {
                float db = (float) Tone.at(levels, edge(b) * Math.pow(2, 1 / 12.0));
                if (db == gains[b]) continue;
                fine.setPreEqBandAllChannelsTo(b, new DynamicsProcessing.EqBand(true, b == BANDS - 1 ? 96000 : (float) edge(b + 1), db));
                gains[b] = db;
            }
            on(fine);
            return;
        } catch (RuntimeException e) {
            Log.w("Octave", "The fine equalizer stopped", e);
            usePlain(session);
        }
        short[] range = plain.getBandLevelRange(); // hundredths of a decibel
        for (short b = 0; b < plain.getNumberOfBands(); b++) {
            double db = Tone.at(levels, plain.getCenterFreq(b) / 1000.0);
            plain.setBandLevel(b, (short) Math.max(range[0], Math.min(range[1], Math.round(db * 100))));
        }
        on(plain);
    }

    private static void on(AudioEffect e) { if (!e.getEnabled() && e.setEnabled(true) != AudioEffect.SUCCESS) throw new IllegalStateException("it stays off"); }

    void release() {
        if (fine != null) fine.release();
        if (plain != null) plain.release();
        fine = null;
        plain = null;
    }
}
