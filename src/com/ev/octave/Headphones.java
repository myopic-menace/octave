package com.ev.octave;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.os.*;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * The control connection to the headphones that are playing. Only one app at a time can hold it, so it is there only
 * between {@link #open} and {@link #close}: the makers' own apps work again as soon as Octave is off the screen.
 * Main thread only; the talking happens on threads of its own.
 */
class Headphones {
    interface Listener { void headphonesChanged(); }

    /** NONE: nothing playing that Octave can talk to. ASK: Android's Bluetooth permission is missing. BUSY: no answer, most likely because another app has the connection. */
    static final int NONE = 0, ASK = 1, CONNECTING = 2, READY = 3, BUSY = 4;
    private static final String TAG = "Octave";
    private static final int ATTEMPTS = 3;
    private static final long TICK_MS = 300, MODE_MS = 5000, BATTERY_MS = 60000;

    private final Context c;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Link link;
    private int state = NONE;
    private String name;

    Headphones(Context c, Listener l) { this.c = c.getApplicationContext(); listener = l; }

    int state() { return state; }
    /** As it is called in Android's Bluetooth settings. */
    String name() { return name; }
    /** What the headphones last said; null until they are READY. Read it with the headset locked. */
    Headset headset() { return state == READY && link != null ? link.talk : null; }

    static boolean allowed(Context c) { return Build.VERSION.SDK_INT < 31 || c.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED; }

    /** Connects to these, or stays connected to them. again: also where they did not answer before. */
    void open(AudioDeviceInfo to, boolean again) {
        if (to == null || !Output.bluetooth(to) || !known(String.valueOf(to.getProductName())) && !allowed(c)) { close(); return; }
        String called = String.valueOf(to.getProductName());
        if (!allowed(c)) { drop(); name = called; set(ASK); return; }
        if (link != null && called.equals(name) && !(link.over && again)) return;
        BluetoothDevice d = find(to, called);
        if (d == null || maker(d) == null) { close(); return; }
        drop();
        name = called;
        link = new Link(d, maker(d));
        set(CONNECTING);
        link.start();
    }

    /** Lets go of the headphones while Octave is off the screen. They stay named, so that nothing jumps when it is back. */
    void rest() { drop(); if (state == READY || state == BUSY) state = CONNECTING; }

    void close() { drop(); name = null; set(NONE); }

    private void drop() { if (link != null) link.end(); link = null; }

    private void set(int s) { if (s == state && s == NONE) return; state = s; listener.headphonesChanged(); }

    void choose(final int mode) { tell(new Order() { @Override public void to(Headset h) throws IOException { h.choose(mode); } }); }
    void setLevel(final int level) { tell(new Order() { @Override public void to(Headset h) throws IOException { h.setLevel(level); } }); }

    void setSound(final int[] levels) { tell(new Order() { @Override public void to(Headset h) throws IOException { h.setSound(levels); } }); }

    private interface Order { void to(Headset h) throws IOException; }
    private void tell(Order o) { if (state == READY && link != null) link.tell(o); }

    /** By name alone, for before the permission is given. */
    static boolean known(String name) { return Sony.overEar(name) || name.startsWith("WF-") || name.startsWith("LinkBuds") || name.contains("Bose"); }

    private static String maker(BluetoothDevice d) {
        ParcelUuid[] all = d.getUuids();
        if (all != null) for (ParcelUuid u : all) {
            if (u.getUuid().toString().equals(Sony.SERVICE)) return "Sony";
            if (u.getUuid().toString().equals(Bose.OWN_SERVICE)) return "Bose";
        }
        String n = d.getName();
        return n == null || !known(n) ? null : n.contains("Bose") ? "Bose" : "Sony";
    }

    /** Android may hide the start of the address from apps, but its end and the name are enough to find the pair again. */
    private BluetoothDevice find(AudioDeviceInfo to, String called) {
        BluetoothManager m = c.getSystemService(BluetoothManager.class);
        BluetoothAdapter a = m == null ? null : m.getAdapter();
        if (a == null || !a.isEnabled()) return null;
        String at = to.getAddress();
        String tail = at != null && at.length() == 17 ? at.substring(12) : null;
        BluetoothDevice byName = null;
        for (BluetoothDevice d : a.getBondedDevices()) {
            boolean same = called.equals(d.getName()) || called.equals(d.getAlias());
            if (tail != null && d.getAddress().endsWith(tail) && maker(d) != null) return d;
            if (same && maker(d) != null) byName = d;
        }
        return byName;
    }

    private final class Link extends Thread {
        private final BluetoothDevice device;
        private final String maker;
        private final HandlerThread mouth = new HandlerThread("headphones out");
        private Handler out;
        private volatile BluetoothSocket socket;
        volatile Headset talk;
        /** Asked to end by Octave, and really over. */
        private volatile boolean ended;
        volatile boolean over;
        private volatile Runnable ticker = new Runnable() { @Override public void run() {} };
        private final Object nap = new Object();

        Link(BluetoothDevice d, String maker) { super("headphones in"); device = d; this.maker = maker; }

        @Override public synchronized void start() { mouth.start(); out = new Handler(mouth.getLooper()); super.start(); }

        void end() {
            ended = true;
            synchronized (nap) { nap.notifyAll(); }
            out.post(new Runnable() { @Override public void run() { shut(); mouth.quitSafely(); } }); // closing can wait on Bluetooth, so not here
        }

        private void shut() { BluetoothSocket s = socket; if (s != null) try { s.close(); } catch (IOException e) { /* it is gone either way */ } }

        void tell(final Order o) {
            final Headset h = talk;
            out.post(new Runnable() { @Override public void run() { try { if (h != null) o.to(h); } catch (IOException e) { shut(); } } });
        }

        @Override public void run() {
            for (int i = 0; i < ATTEMPTS && !ended; i++) {
                if (i > 0) synchronized (nap) { try { if (!ended) nap.wait(1500L * i); } catch (InterruptedException e) { break; } }
                if (ended) break;
                // Bose models differ in where they listen, so its attempts go back and forth between the two
                String service = maker.equals("Sony") ? Sony.SERVICE : i % 2 == 0 ? Bose.SERVICE : Bose.OWN_SERVICE;
                try { if (once(service)) break; } // it worked and then ended: another app has taken over, and taking it back would only start a fight
                catch (IOException e) { Log.i(TAG, "Headphones: " + e.getMessage()); }
                catch (RuntimeException e) { Log.w(TAG, "Headphones", e); break; } // the permission was taken back, or Bluetooth went away
                finally { out.removeCallbacks(ticker); shut(); }
            }
            over = true;
            if (!ended) { say(BUSY); mouth.quitSafely(); }
        }

        /** One connection, until it ends. True if the headphones talked. */
        private boolean once(String service) throws IOException {
            BluetoothSocket s = device.createRfcommSocketToServiceRecord(UUID.fromString(service));
            socket = s;
            if (ended) return false;
            s.connect();
            final OutputStream to = s.getOutputStream();
            Headset.Wire wire = new Headset.Wire() {
                @Override public void write(byte[] b) throws IOException { to.write(b); to.flush(); }
                @Override public void changed() { say(READY); }
                @Override public long now() { return SystemClock.elapsedRealtime(); }
            };
            final Headset h = maker.equals("Sony") ? new Sony(wire, Sony.overEar(device.getName())) : new Bose(wire);
            talk = h;
            h.start();
            ticker = new Runnable() {
                private long modeAt = SystemClock.elapsedRealtime(), batteryAt = modeAt;
                @Override public void run() {
                    try {
                        h.tick();
                        long now = SystemClock.elapsedRealtime();
                        if (now - modeAt >= MODE_MS) { // the buttons on the headphones change it too
                            boolean battery = now - batteryAt >= BATTERY_MS;
                            modeAt = now;
                            if (battery) batteryAt = now;
                            h.refresh(battery);
                        }
                        out.postDelayed(this, TICK_MS);
                    } catch (IOException e) { shut(); }
                }
            };
            out.post(ticker);
            InputStream from = s.getInputStream();
            byte[] b = new byte[1024];
            try { for (int n; (n = from.read(b)) >= 0; ) h.received(b, n); }
            catch (IOException e) { if (!h.heard) throw e; }
            return h.heard;
        }

        private void say(final int s) {
            main.post(new Runnable() { @Override public void run() { if (link == Link.this && !ended) set(s); } });
        }
    }
}
