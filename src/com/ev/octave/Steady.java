package com.ev.octave;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keeps Octave going while it searches online or changes files, also when another app is open or the screen is off.
 * Without it Android stops an app soon after it leaves the screen, unless it plays music. Shows how far it is, with a
 * Stop button. Everything here belongs to the main thread.
 */
public final class Steady extends Service {
    private static final class Work {
        String title, text = "";
        /** Which page to open with a tap: "optimize", or null. */
        String page;
        int done, total;
        /** Null when it can't be stopped halfway. */
        Runnable stop;
    }

    static final int NOTE = 7, ENDED = 8;
    static final String PAGE = "page";
    private static final String CHANNEL = "working", STOP = "com.ev.octave.STOP_WORK";
    /** Android gives this kind of work six hours a day. */
    private static final long LONGEST_MS = 6L * 3600 * 1000;
    private static final Map<Object, Work> WORKS = new LinkedHashMap<Object, Work>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Steady running;
    private static long told;
    /** Octave is on the screen, so nobody needs to be told that something is ready. */
    static boolean seen;

    /** Android allows the start only while Octave is on the screen or plays; otherwise the work goes on as long as it can. */
    static void on(Context c, Object who, String title, String page, Runnable stop) {
        Work w = new Work();
        w.title = title;
        w.page = page;
        w.stop = stop;
        boolean first = WORKS.isEmpty();
        WORKS.put(who, w);
        c.getSystemService(NotificationManager.class).cancel(ENDED);
        if (running != null) { running.show(); return; }
        if (first) try { c.startForegroundService(new Intent(c, Steady.class)); } catch (RuntimeException e) { Log.w("Octave", "Android refused to keep the work going", e); }
    }

    static void say(Object who, String text, int done, int total) {
        Work w = WORKS.get(who);
        if (w == null) return;
        w.text = text;
        w.done = done;
        w.total = total;
        long now = SystemClock.elapsedRealtime();
        if (running == null) return;
        MAIN.removeCallbacks(LATER);
        if (now - told < 1000) MAIN.postDelayed(LATER, 1000 - (now - told)); // Android drops notes that come faster
        else LATER.run();
    }
    /** Also when nothing more is said, the last word gets there: "Waiting for a connection" can stand for minutes. */
    private static final Runnable LATER = new Runnable() { @Override public void run() {
        if (running == null || WORKS.isEmpty()) return;
        told = SystemClock.elapsedRealtime();
        running.show();
    } };

    /** Its page is open, so the note that it is ready has done its work. */
    static void read(Context c) { c.getSystemService(NotificationManager.class).cancel(ENDED); }

    /** ready: what to say when Octave isn't on the screen; null for nothing. */
    static void off(Context c, Object who, String ready) {
        Work w = WORKS.remove(who);
        if (w == null) return;
        if (ready != null && !seen) try {
            channel(c);
            c.getSystemService(NotificationManager.class).notify(ENDED, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(w.title).setContentText(ready).setContentIntent(open(c, w.page)).setAutoCancel(true).build());
        } catch (RuntimeException e) { Log.w("Octave", "Could not say that it is ready", e); }
        if (running == null) return; // it ends by itself once Android has started it
        if (WORKS.isEmpty()) running.end(); else running.show();
    }

    private static void channel(Context c) {
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Searching and changing songs", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }

    private static PendingIntent open(Context c, String page) {
        Intent i = new Intent(c, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        if (page != null) i.putExtra(PAGE, page);
        return PendingIntent.getActivity(c, page == null ? 20 : page.hashCode(), i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private PowerManager.WakeLock awake;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        running = this;
        channel(this);
        awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Octave:work");
        awake.setReferenceCounted(false);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        // whoever starts this is promised a note within seconds, even if the work is over already
        try { startForeground(NOTE, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC); } catch (RuntimeException e) { Log.w("Octave", "Android refused to keep the work going", e); }
        if (i != null && STOP.equals(i.getAction())) stopAll();
        if (WORKS.isEmpty()) end(); else awake.acquire(LONGEST_MS);
        return START_NOT_STICKY;
    }

    private static void stopAll() { for (Work w : new ArrayList<Work>(WORKS.values())) if (w.stop != null) w.stop.run(); }

    /** Android 15 and later: the six hours are over. Android ends an app that goes on. */
    public void onTimeout(int id, int type) { stopAll(); end(); }

    private void end() {
        if (awake.isHeld()) awake.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (running == this) running = null;
    }

    @Override public void onDestroy() {
        if (awake.isHeld()) awake.release();
        if (running == this) running = null;
        super.onDestroy();
    }

    private void show() { getSystemService(NotificationManager.class).notify(NOTE, note()); }

    private Notification note() {
        Work w = null;
        for (Work x : WORKS.values()) w = x; // the latest
        Notification.Builder b = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(w == null ? getString(R.string.app_name) : w.title).setContentText(w == null ? "" : w.text)
            .setContentIntent(open(this, w == null ? null : w.page)).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false).setCategory(Notification.CATEGORY_PROGRESS);
        if (w != null) b.setProgress(Math.max(0, w.total), w.done, w.total <= 0);
        if (w != null && w.stop != null) b.addAction(new Notification.Action.Builder(null, "Stop", PendingIntent.getService(this, 21, new Intent(this, Steady.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)).build());
        return b.build();
    }
}
