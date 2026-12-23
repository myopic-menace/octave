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

/** Finds out how loud a song is by decoding a few pieces of it. Must run off the main thread. */
final class Levels {
    private Levels() {}
    private static final int PIECES = 6;
    /** AudioFormat has names for these from Android 12 on. */
    private static final int PCM_24 = 21, PCM_32 = 22;
    private static final long PIECE_US = 6000000, GIVE_UP_MS = 20000;

    /** In LUFS; NaN for silence and for files this phone can't decode. Null when the file can't be read just now. */
    static Double measure(Context c, Track t) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        MediaExtractor in = new MediaExtractor();
        MediaCodec codec = null;
        try {
            in.setDataSource(c, Library.uri(t.id), null);
            int n = 0;
            while (n < in.getTrackCount() && !String.valueOf(in.getTrackFormat(n).getString(MediaFormat.KEY_MIME)).startsWith("audio/")) n++;
            if (n == in.getTrackCount()) return Double.NaN;
            MediaFormat f = in.getTrackFormat(n);
            in.selectTrack(n);
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME));
            codec.configure(f, null, null, 0);
            codec.start();
            return read(in, codec, t.durationMs * 1000);
        } catch (IOException e) {
            return null;
        } catch (RuntimeException e) {
            Log.w("Octave", "Could not measure " + t.title, e);
            return Double.NaN;
        } finally {
            if (codec != null) codec.release();
            in.release();
        }
    }

    private static double read(MediaExtractor in, MediaCodec codec, long length) {
        Loudness loud = null;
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
            if (loud == null) {
                MediaFormat f = codec.getOutputFormat();
                loud = new Loudness(f.getInteger(MediaFormat.KEY_SAMPLE_RATE), f.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                int kind = f.containsKey(MediaFormat.KEY_PCM_ENCODING) ? f.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
                floats = kind == AudioFormat.ENCODING_PCM_FLOAT;
                bytes = kind == PCM_24 ? 3 : kind == PCM_32 ? 4 : 2; // WAV files come out as they are
                if (!floats && bytes == 2 && kind != AudioFormat.ENCODING_PCM_16BIT) return Double.NaN;
            }
            ByteBuffer b = codec.getOutputBuffer(o).order(ByteOrder.nativeOrder());
            b.position(info.offset);
            b.limit(info.offset + info.size);
            if (floats) while (b.remaining() >= 4) loud.add(b.getFloat());
            else if (bytes == 2) while (b.remaining() >= 2) loud.add(b.getShort() / 32768.0);
            else if (bytes == 4) while (b.remaining() >= 4) loud.add(b.getInt() / 2147483648.0);
            else while (b.remaining() >= 3) loud.add((b.get() & 255 | (b.get() & 255) << 8 | b.get() << 16) / 8388608.0);
            codec.releaseOutputBuffer(o, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        return loud == null ? Double.NaN : loud.value();
    }

    /** Goes to the start of a piece and says when it ends. The pieces are spread over the song. */
    private static long seek(MediaExtractor in, long length, int piece) {
        long at = length * (2 * piece + 1) / (2 * PIECES) - PIECE_US / 2;
        in.seekTo(at, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
        return at + PIECE_US;
    }
}
