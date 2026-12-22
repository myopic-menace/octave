package com.ev.octave;

import android.annotation.TargetApi;
import android.bluetooth.*;
import android.companion.AssociationInfo;
import android.companion.CompanionDeviceManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.os.*;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.util.List;

/**
 * Full quality over Bluetooth. Songs leave Octave as they are in the file; what thins them out is the codec Android sends them with.
 * This asks Android for the best one the phone and the headphones share: LDAC at its highest rate and without its variable bit rate, else aptX HD
 * where Android had settled for less. Android lets an app do that only for headphones it was linked to ({@link #linked}), and forgets it when they disconnect.
 * Main thread only.
 */
class Quality {
    interface Done { void done(String said); }

    private static final String TAG = "Octave";
    /** LDAC's own setting: 990 kbps held, or as much as the connection carries at the moment, which is Android's choice. */
    static final long LDAC_FULL = 1000, LDAC_VARIABLE = 1003;
    private static final int[] RATES = {BluetoothCodecConfig.SAMPLE_RATE_96000, BluetoothCodecConfig.SAMPLE_RATE_88200, BluetoothCodecConfig.SAMPLE_RATE_48000, BluetoothCodecConfig.SAMPLE_RATE_44100};
    private static final int[] BITS = {BluetoothCodecConfig.BITS_PER_SAMPLE_32, BluetoothCodecConfig.BITS_PER_SAMPLE_24, BluetoothCodecConfig.BITS_PER_SAMPLE_16};
    private static final int TRIES = 4;
    private static final long AGAIN_MS = 1500;

    private final Context c;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private BluetoothA2dp a2dp;
    private boolean asked;
    /** The headphones the music goes to now, as Android names them; null for anything else. */
    private String name;
    /** Already asked for on this connection, so that a phone that keeps its own setting is not asked over and over. */
    private boolean told;
    private Runnable next;

    Quality(Context c, SharedPreferences prefs) { this.c = c; this.prefs = prefs; }

    static boolean possible() { return Build.VERSION.SDK_INT >= 33; }

    /** The music moved. */
    void output(AudioDeviceInfo to) {
        name = to != null && to.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ? String.valueOf(to.getProductName()) : null;
        told = false;
        stop();
        if (on()) apply(null);
    }

    /** The headphones this can be turned on for; null when there are none. */
    String name() { return possible() ? name : null; }

    private String key() { return "full " + name; }
    boolean on() { return name() != null && prefs.getBoolean(key(), false); }

    void set(boolean on, Done then) {
        if (name() == null) return;
        prefs.edit().putBoolean(key(), on).apply();
        told = false;
        stop();
        apply(then);
    }

    void close() {
        stop();
        if (a2dp != null) c.getSystemService(BluetoothManager.class).getAdapter().closeProfileProxy(BluetoothProfile.A2DP, a2dp);
        a2dp = null;
        name = null;
    }

    private void stop() { if (next != null) main.removeCallbacks(next); next = null; }

    // ---------- Asking Android ----------

    /** The headphones themselves; null while Android has not said yet or the permission is missing. */
    BluetoothDevice device() {
        if (name() == null || !Headphones.allowed(c)) return null;
        if (a2dp == null) { reach(); return null; }
        try {
            List<BluetoothDevice> all = a2dp.getConnectedDevices();
            for (BluetoothDevice d : all) if (name.equals(d.getAlias()) || name.equals(d.getName())) return d;
            return all.size() == 1 ? all.get(0) : null;
        } catch (RuntimeException e) { Log.w(TAG, "Bluetooth", e); return null; }
    }

    /** Android's Bluetooth service answers a moment later. */
    void reach() {
        BluetoothManager m = c.getSystemService(BluetoothManager.class);
        BluetoothAdapter a = m == null ? null : m.getAdapter();
        if (a == null || a2dp != null || asked) return;
        asked = a.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
            @Override public void onServiceConnected(int what, BluetoothProfile p) { a2dp = (BluetoothA2dp) p; }
            @Override public void onServiceDisconnected(int what) { a2dp = null; }
        }, BluetoothProfile.A2DP);
    }

    @TargetApi(33) boolean linked(BluetoothDevice d) {
        try {
            for (AssociationInfo i : c.getSystemService(CompanionDeviceManager.class).getMyAssociations())
                if (i.getDeviceMacAddress() != null && i.getDeviceMacAddress().toString().equalsIgnoreCase(d.getAddress())) return true;
        } catch (RuntimeException e) { Log.w(TAG, "No links", e); }
        return false;
    }

    static boolean canLink(Context c) { return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP); }

    BluetoothCodecStatus read(BluetoothDevice d) throws ReflectiveOperationException {
        return (BluetoothCodecStatus) BluetoothA2dp.class.getMethod("getCodecStatus", BluetoothDevice.class).invoke(a2dp, d);
    }

    void write(BluetoothDevice d, BluetoothCodecConfig want) throws ReflectiveOperationException {
        BluetoothA2dp.class.getMethod("setCodecConfigPreference", BluetoothDevice.class, BluetoothCodecConfig.class).invoke(a2dp, d, want);
    }

    /** What the headphones get right now, in words; null when Android doesn't say. */
    String now() {
        BluetoothDevice d = device();
        if (d == null || !linked(d)) return null;
        try {
            BluetoothCodecStatus s = read(d);
            return s == null || s.getCodecConfig() == null ? null : words(s.getCodecConfig());
        } catch (ReflectiveOperationException e) { return null; }
        catch (RuntimeException e) { return null; }
    }

    private void apply(final Done then) { step(then, TRIES); }

    /** Just after connecting Android may not know the codec yet, and a change takes a moment; so this looks again a few times. */
    private void step(final Done then, final int left) {
        next = null;
        String said = null;
        boolean wait = true;
        BluetoothDevice d = device();
        if (d != null) try {
            BluetoothCodecStatus s = read(d);
            BluetoothCodecConfig is = s == null ? null : s.getCodecConfig();
            if (is != null) {
                BluetoothCodecConfig want = told ? null : on() ? best(is, s.getCodecsSelectableCapabilities()) : usual(is);
                told = true;
                if (want != null) write(d, want);
                else { said = words(is); wait = false; }
            }
        } catch (InvocationTargetException e) { // no link: Android refuses
            Log.w(TAG, "Codec", e.getCause());
            wait = false;
        } catch (ReflectiveOperationException e) { // this phone's Android keeps the setting to itself
            Log.w(TAG, "Codec", e);
            wait = false;
        } catch (RuntimeException e) {
            Log.w(TAG, "Codec", e);
            wait = false;
        }
        if (wait && left > 1) {
            next = new Runnable() { @Override public void run() { step(then, left - 1); } };
            main.postDelayed(next, AGAIN_MS);
        } else if (then != null) then.done(said);
    }

    // ---------- Choosing ----------

    private static boolean plain(int type) { return type == BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC || type == BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC || type == BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX; }

    /** What to ask for in place of `is`; null when that is the best already. shared: what the phone and the headphones both can. */
    @TargetApi(33) static BluetoothCodecConfig best(BluetoothCodecConfig is, List<BluetoothCodecConfig> shared) {
        BluetoothCodecConfig can = find(shared, BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC);
        // Newer codecs, such as aptX Adaptive, Android picks by itself and tunes better than an app could.
        if (can == null && plain(is.getCodecType())) can = find(shared, BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD);
        if (can == null) return null;
        boolean ldac = can.getCodecType() == BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC;
        int rate = first(RATES, can.getSampleRate()), bits = first(BITS, can.getBitsPerSample());
        if (is.getCodecType() == can.getCodecType() && is.getSampleRate() == rate && is.getBitsPerSample() == bits && (!ldac || is.getCodecSpecific1() == LDAC_FULL)) return null;
        return new BluetoothCodecConfig.Builder().setCodecType(can.getCodecType()).setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)
            .setSampleRate(rate).setBitsPerSample(bits)
            .setChannelMode((can.getChannelMode() & BluetoothCodecConfig.CHANNEL_MODE_STEREO) != 0 ? BluetoothCodecConfig.CHANNEL_MODE_STEREO : is.getChannelMode())
            .setCodecSpecific1(ldac ? LDAC_FULL : 0).build();
    }

    /** Turned off: LDAC varies with the connection again. Everything else is back to Android's choice at the next connection. */
    @TargetApi(33) static BluetoothCodecConfig usual(BluetoothCodecConfig is) {
        if (is.getCodecType() != BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC) return null;
        return new BluetoothCodecConfig.Builder().setCodecType(is.getCodecType()).setCodecPriority(BluetoothCodecConfig.CODEC_PRIORITY_HIGHEST)
            .setSampleRate(is.getSampleRate()).setBitsPerSample(is.getBitsPerSample()).setChannelMode(is.getChannelMode()).setCodecSpecific1(LDAC_VARIABLE).build();
    }

    private static BluetoothCodecConfig find(List<BluetoothCodecConfig> all, int type) {
        for (BluetoothCodecConfig one : all) if (one.getCodecType() == type) return one;
        return null;
    }

    /** The best of these that is among `can`, where Android keeps several in one number. */
    private static int first(int[] best, int can) { for (int b : best) if ((can & b) != 0) return b; return 0; }

    /** "LDAC, 96 kHz, 990 kbps". The last part only if Android says so. */
    static String words(BluetoothCodecConfig is) {
        String s = called(is), rate = null;
        switch (is.getSampleRate()) {
            case BluetoothCodecConfig.SAMPLE_RATE_44100: rate = "44.1 kHz"; break;
            case BluetoothCodecConfig.SAMPLE_RATE_48000: rate = "48 kHz"; break;
            case BluetoothCodecConfig.SAMPLE_RATE_88200: rate = "88.2 kHz"; break;
            case BluetoothCodecConfig.SAMPLE_RATE_96000: rate = "96 kHz"; break;
            default:
        }
        if (rate != null) s += ", " + rate;
        if (is.getCodecType() == BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC && is.getCodecSpecific1() == LDAC_FULL)
            s += is.getSampleRate() == BluetoothCodecConfig.SAMPLE_RATE_44100 || is.getSampleRate() == BluetoothCodecConfig.SAMPLE_RATE_88200 ? ", 909 kbps" : ", 990 kbps";
        return s;
    }

    private static String called(BluetoothCodecConfig is) {
        switch (is.getCodecType()) {
            case BluetoothCodecConfig.SOURCE_CODEC_TYPE_SBC: return "SBC";
            case BluetoothCodecConfig.SOURCE_CODEC_TYPE_AAC: return "AAC";
            case BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX: return "aptX";
            case BluetoothCodecConfig.SOURCE_CODEC_TYPE_APTX_HD: return "aptX HD";
            case BluetoothCodecConfig.SOURCE_CODEC_TYPE_LDAC: return "LDAC";
            default:
        }
        if (Build.VERSION.SDK_INT >= 35) try { // codecs without a number of their own have a name
            Object type = BluetoothCodecConfig.class.getMethod("getExtendedCodecType").invoke(is);
            if (type != null) return String.valueOf(type.getClass().getMethod("getCodecName").invoke(type));
        } catch (ReflectiveOperationException e) { Log.i(TAG, "No codec name", e); }
        return "Another codec";
    }
}
