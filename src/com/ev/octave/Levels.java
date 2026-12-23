package com.ev.octave;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Process;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Finds out how loud a song is, and how strong its pitches are, by decoding a few pieces of it. Must run off the main thread. */
final class Levels {
    private Levels() {}
    private static final int PIECES = 6;
    /** AudioFormat has names for these from Android 12 on. */
    private static final int PCM_24 = 21, PCM_32 = 22;
    private static final long PIECE_US = 6000000, GIVE_UP_MS = 20000;

    /** Hears the pieces: first what they are, then every sample. */
    private interface Ear { void starts(int rate, int channels); void add(double x); }

    /** In LUFS; NaN for silence and for files this phone can't decode. Null when the file can't be read just now. */
    static Double measure(Context c, Track t) {
        final Loudness[] l = new Loudness[1];
        Boolean ok = decode(c, t, new Ear() {
            @Override public void starts(int rate, int channels) { l[0] = new Loudness(rate, channels); }
            @Override public void add(double x) { l[0].add(x); }
        });
        return ok == null ? null : !ok || l[0] == null ? Double.NaN : l[0].value();
    }

    /** For {@link Spectrum#louder}; null when it can't be found out. */
    static double[] spectrum(Context c, Track t) {
        final Spectrum[] s = new Spectrum[1];
        Boolean ok = decode(c, t, new Ear() {
            @Override public void starts(int rate, int channels) { s[0] = new Spectrum(rate, channels); }
            @Override public void add(double x) { s[0].add(x); }
        });
        return ok == null || !ok || s[0] == null ? null : s[0].value();
    }

    /** False for files this phone can't decode; null when the file can't be read just now. */
    private static Boolean decode(Context c, Track t, Ear ear) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        MediaExtractor in = new MediaExtractor();
        MediaCodec codec = null;
        try {
            in.setDataSource(c, Library.uri(t.id), null);
            int n = 0;
            while (n < in.getTrackCount() && !String.valueOf(in.getTrackFormat(n).getString(MediaFormat.KEY_MIME)).startsWith("audio/")) n++;
            if (n == in.getTrackCount()) return false;
            MediaFormat f = in.getTrackFormat(n);
            in.selectTrack(n);
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            codec.configure(f, null, null, 0);
            codec.start();
            return read(in, codec, t.durationMs * 1000, ear);
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) {
            Log.w("Octave", "Could not measure " + t.title, e);
            return false;
        } finally {
            if (codec != null) codec.release();
            in.release();
        }
    }

    private static boolean read(MediaExtractor in, MediaCodec codec, long length, Ear ear) {
        boolean started = false;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        boolean whole = length < PIECES * PIECE_US, fed = false, floats = false;
        int piece = 0, bytes = 2;
        long until = whole ? Long.MAX_VALUE : seek(in, length, 0), stop = SystemClock.elapsedRealtime() + GIVE_UP_MS;
        while (SystemClock.elapsedRealtime() < stop) {
            int i = fed ? -1 : codec.dequeueInputBuffer(5000);
            if (i >= 0) {
                if (in.getSampleTime() > until && ++piece < PIECES) until = seek(in, length, piece);
                int n = piece >= PIECES ? -1 : in.readSampleData(codec.getInputBuffer(i), 0);
                fed = n < 0;
                codec.queueInputBuffer(i, 0, Math.max(0, n), fed ? 0 : Math.max(0, in.getSampleTime()), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                if (!fed) in.advance();
            }
            int o = codec.dequeueOutputBuffer(info, 5000);
            if (o < 0) continue;
            if (!started) {
                started = true;
                MediaFormat f = codec.getOutputFormat();
                ear.starts(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                int kind = f.containsKey(MediaFormat.KEY_PCM_ENCODING) ? f.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
                floats = kind == AudioFormat.ENCODING_PCM_FLOAT;
                bytes = kind == PCM_24 ? 3 : kind == PCM_32 ? 4 : 2; // WAV files come out as they are
                if (!floats && bytes == 2 && kind != AudioFormat.ENCODING_PCM_16BIT) return false;
            }
            ByteBuffer b = codec.getOutputBuffer(o).order(ByteOrder.nativeOrder());
            b.position(info.offset);
            b.limit(info.offset + info.size);
            if (floats) while (b.remaining() >= 4) ear.add(b.getFloat());
            else if (bytes == 2) while (b.remaining() >= 2) ear.add(b.getShort() / 32768.0);
            else if (bytes == 4) while (b.remaining() >= 4) ear.add(b.getInt() / 2147483648.0);
            else while (b.remaining() >= 3) ear.add((b.get() & 255 | (b.get() & 255) << 8 | b.get() << 16) / 8388608.0);
            codec.releaseOutputBuffer(o, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        return started;
    }

    /** Goes to the start of a piece and says when it ends. The pieces are spread over the song. */
    private static long seek(MediaExtractor in, long length, int piece) {
        long at = length * (2 * piece + 1) / (2 * PIECES) - PIECE_US / 2;
        in.seekTo(at, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        return at + PIECE_US;
    }
}
