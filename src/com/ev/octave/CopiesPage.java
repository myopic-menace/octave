package com.ev.octave;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Songs that are there more than once: the copies below each other with a play button on each, the best sound to stay
 * and the others to go, a tap to choose another, and one question that names every file, as Everett picked it in the
 * lyrics and copies lab on 24 December 2026.
 */
final class CopiesPage extends WorkPage {
    /** Copies of one song, the best first. */
    private static final class Same {
        final List<Twins.Copy> all;
        /** Which one stays; -1: all of them. */
        int keep = -1;
        Same(List<Twins.Copy> all) { this.all = all; }
        String key() { List<String> k = new ArrayList<String>(); for (Twins.Copy c : all) k.add(c.t.key); java.util.Collections.sort(k); return android.text.TextUtils.join("\n", k); }
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private final TextView count;
    private final Rows rows = new Rows();
    private List<Same> found;
    private Library from;
    private volatile boolean gone;
    private boolean red;
    private int looking;
    private final Listen listen = new Listen();
    private final SharedPreferences both;
    /** Which one stays, by the songs it is about. Nothing goes that wasn't tapped. */
    private final Map<String, Integer> picked = new java.util.HashMap<String, Integer>();

    CopiesPage(MainActivity a) {
        super(a, "Find duplicates");
        both = a.getSharedPreferences("bothCopies", Context.MODE_PRIVATE);
        count = Ui.text(a, "", 14, Ui.TEXT2, Ui.REG);
        count.setGravity(Gravity.CENTER_VERTICAL);
        count.setMinHeight(Ui.dp(48));
        head.addView(count);
        list.setAdapter(rows);
        look();
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); gone = true; listen.stop(); }
    @Override protected void onWindowVisibilityChanged(int v) { super.onWindowVisibilityChanged(v); if (v != VISIBLE) listen.stop(); }

    @Override void refresh() {
        if (FileJob.now != null) { watch(); return; }
        if (player() != null && player().playing()) listen.stop(); // the music was started again
        if (library() != from) look(); else show();
    }

    private void look() {
        final Library l = from = library();
        final int mine = ++looking;
        final List<Track> all = tracks();
        final Context c = a.getApplicationContext();
        show();
        WORK.execute(new Runnable() { @Override public void run() {
            final List<Same> out = find(c, all);
            MAIN.post(new Runnable() { @Override public void run() {
                if (gone || mine != looking) return;
                for (Same s : out) if (picked.containsKey(s.key())) s.keep = picked.get(s.key());
                found = out;
                show();
            } });
        } });
    }

    /** Off the main thread: the files themselves are opened, but only of songs that look alike. */
    private static List<Same> find(Context c, List<Track> all) {
        List<Same> out = new ArrayList<Same>();
        Map<Long, String> paths = Lookup.paths(c);
        for (List<Track> some : Twins.alike(all)) {
            List<Twins.Copy> copies = new ArrayList<Twins.Copy>();
            for (Track t : some) { String p = paths.get(t.id); if (p != null && new File(p).exists()) copies.add(copy(t, new File(p))); }
            for (List<Twins.Copy> x : Twins.copies(copies)) out.add(new Same(x));
        }
        return out;
    }

    /** How many songs have copies, but for those where all are to stay. */
    static int count(Context c, List<Track> all) {
        SharedPreferences both = c.getSharedPreferences("bothCopies", Context.MODE_PRIVATE);
        int n = 0;
        for (Same s : find(c, all)) if (!both.contains(s.key())) n++;
        return n;
    }

    private static Twins.Copy copy(Track t, File f) {
        Twins.Copy c = new Twins.Copy(t);
        c.size = f.length();
        c.holds = Tags.can(t.type);
        if (c.holds) try { c.album = Tags.read(f)[Tags.ALBUM]; c.art = Tags.pictured(f); } catch (IOException e) { c.holds = false; }
        if (!c.holds) c.album = t.album.equals("Unknown album") || t.album.equals(Groups.folderName(t.folder)) ? null : t.album;
        c.words = Lyrics.of(f) != null;
        sound.read(c, f);
        return c;
    }

    interface Sound { void read(Twins.Copy c, File f); }
    /** Tests bring their own. */
    static Sound sound = new Sound() { @Override public void read(Twins.Copy c, File f) {
        c.lossless = Arrays.asList("FLAC", "WAV", "AIFF", "ALAC", "APE", "WV", "DSF", "DFF").contains(c.kind);
        if (c.kind.equals("M4A") || c.kind.equals("MP4")) { // can hold either
            MediaExtractor x = new MediaExtractor();
            try {
                x.setDataSource(f.getPath());
                for (int i = 0; i < x.getTrackCount(); i++) if ("audio/alac".equals(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME))) { c.lossless = true; c.kind = "ALAC"; }
            } catch (IOException e) { /* it stays what its name says */ } catch (RuntimeException e) { /* the same */ }
            finally { x.release(); }
        }
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(f.getPath());
            c.kbps = Math.round(number(m, MediaMetadataRetriever.METADATA_KEY_BITRATE) / 1000f);
            if (Build.VERSION.SDK_INT >= 31) { c.rate = number(m, MediaMetadataRetriever.METADATA_KEY_SAMPLERATE); c.bits = number(m, MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE); }
        } catch (RuntimeException e) { Log.w("Octave", "Could not look into " + f.getName(), e); }
        finally { try { m.release(); } catch (Exception e) { /* nothing to do about it */ } }
        if (c.kbps == 0 && c.t.durationMs > 0) c.kbps = Math.round(c.size * 8f / c.t.durationMs);
    } };
    private static int number(MediaMetadataRetriever m, int key) { String s = m.extractMetadata(key); try { return s == null ? 0 : Integer.parseInt(s.trim()); } catch (NumberFormatException e) { return 0; } }

    // ---------- What is shown ----------

    private void show() {
        if (FileJob.now != null) return;
        rows.notifyDataSetChanged();
        int n = going();
        count.setText(found == null ? "Looking at your songs" : found.isEmpty() ? "Every song is here once." : Groups.count(found.size(), "song") + " with copies. Tap the one to keep.");
        go.setText(n == 0 ? "Done" : n == 1 ? "Delete 1 copy" : "Delete " + n + " copies");
        if (red == n > 0) return;
        red = n > 0;
        go.setBackground(red ? Ui.glass(Ui.R_PILL, Ui.LOW, 0) : Ui.auroraPill());
    }

    private int going() { int n = 0; if (found != null) for (Same s : found) if (s.keep >= 0) n += s.all.size() - 1; return n; }

    @Override void act() {
        if (FileJob.now != null) return;
        final int n = going();
        if (n == 0) { a.back(); return; }
        final List<FileJob.Twin> all = new ArrayList<FileJob.Twin>();
        final StringBuilder b = new StringBuilder((n == 1 ? "This file is" : "These files are") + " gone for good. Playlists, favorites and play counts go to the copy you keep, and so does what only the deleted copy had, such as artwork or lyrics.");
        for (Same s : found) if (s.keep >= 0) {
            List<Track> go = new ArrayList<Track>();
            for (int i = 0; i < s.all.size(); i++) if (i != s.keep) {
                Twins.Copy c = s.all.get(i);
                go.add(c.t);
                b.append("\n\n").append(c.t.title).append(", ").append(c.name()).append('\n').append(Names.place(c.t.key));
            }
            all.add(new FileJob.Twin(s.all.get(s.keep).t, go));
        }
        a.withFiles(new Runnable() { @Override public void run() {
            a.deleteCopies(n, b, new Runnable() { @Override public void run() { listen.stop(); if (a.copies(all)) watch(); } });
        } });
    }

    /** Keeping them all is remembered, so that Optimize library doesn't bring the same songs up next time. */
    private void keep(Same s, int which) {
        if (FileJob.now != null) return;
        s.keep = which;
        if (which < 0) picked.remove(s.key()); else picked.put(s.key(), which);
        if (which < 0) both.edit().putBoolean(s.key(), true).apply(); else both.edit().remove(s.key()).apply();
        show();
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return found == null ? 0 : found.size(); }
        @Override public Object getItem(int i) { return found.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) { SetRow r = old != null ? (SetRow) old : new SetRow(); r.show(found.get(i)); return r; }
    }

    private final class SetRow extends LinearLayout {
        private final TextView title = line(Ui.text(a, "", 17, Ui.TEXT, Ui.MED)), artist = line(sub()), all = Ui.text(a, "", 14.5f, Ui.MINT, Ui.MED);
        private final LinearLayout cards = column(a);

        SetRow() {
            super(a);
            setOrientation(VERTICAL);
            setPadding(0, Ui.dp(12), 0, Ui.dp(6));
            addView(title);
            addView(artist, under(2));
            addView(cards, under(4));
            all.setGravity(Gravity.CENTER_VERTICAL);
            all.setMinHeight(Ui.dp(48));
            addView(all, new LayoutParams(-2, -2));
        }

        void show(final Same s) {
            Track t = s.all.get(0).t;
            title.setText(Names.name(t)[0]);
            artist.setText(t.artist);
            while (cards.getChildCount() > s.all.size()) cards.removeViewAt(cards.getChildCount() - 1);
            while (cards.getChildCount() < s.all.size()) cards.addView(new Card(), under(8));
            boolean better = false;
            for (Twins.Copy c : s.all) better |= !c.name().equals(s.all.get(0).name());
            for (int i = 0; i < s.all.size(); i++) ((Card) cards.getChildAt(i)).show(s, i, better && s.all.get(i).name().equals(s.all.get(0).name()));
            all.setText(s.all.size() == 2 ? "Keep both" : "Keep all");
            all.setVisibility(s.keep < 0 && both.contains(s.key()) ? GONE : VISIBLE);
            tap(all, new Runnable() { @Override public void run() { keep(s, -1); } });
        }
    }

    private final class Card extends LinearLayout {
        private final Covers.CoverView cover = new Covers.CoverView(a, false, 10);
        private final TextView name = Ui.text(a, "", 15.5f, Ui.TEXT, Ui.MED), where = sub(), more = sub(), mark = Ui.text(a, "", 12.5f, Ui.INK, Ui.SEMI);
        private final ImageView play = icon(a, Ic.PLAY, Ui.TEXT, 46, "Play this copy", new Runnable() { @Override public void run() {} });

        Card() {
            super(a);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(10), Ui.dp(10));
            LayoutParams p = new LayoutParams(Ui.dp(48), Ui.dp(48));
            p.rightMargin = Ui.dp(12);
            addView(cover, p);
            LinearLayout w = column(a);
            w.addView(name);
            w.addView(where, under(2));
            w.addView(more, under(1));
            addView(w, new LayoutParams(0, -2, 1f));
            addView(play);
            mark.setGravity(Gravity.CENTER);
            mark.setPadding(Ui.dp(9), Ui.dp(4), Ui.dp(9), Ui.dp(4));
            p = new LayoutParams(-2, -2);
            p.leftMargin = Ui.dp(4);
            addView(mark, p);
        }

        void show(final Same s, final int i, boolean best) {
            final Twins.Copy c = s.all.get(i);
            boolean stays = s.keep == i;
            cover.show(c.t);
            name.setText(c.name());
            name.setTextColor(best ? Ui.MINT : Ui.TEXT);
            where.setText(Names.place(c.t.folder));
            more.setText(android.text.format.Formatter.formatShortFileSize(a, c.size) + (c.art && c.words ? ", artwork, lyrics" : c.art ? ", artwork" : c.words ? ", lyrics" : ""));
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(Ui.dp(18));
            d.setColor(stays ? 0x12BAF8F0 : 0x0FFFFFFF);
            d.setStroke(Ui.dp(stays ? 2 : 1), stays ? Ui.MINT : 0x22ECF0FF);
            setBackground(d);
            mark.setVisibility(s.keep < 0 ? GONE : VISIBLE);
            mark.setText(stays ? "Keep" : "Delete");
            mark.setTextColor(stays ? Ui.INK : Ui.LOW);
            mark.setBackground(Ui.glass(9, stays ? Ui.MINT : Ui.alpha(Ui.LOW, 0x2B), 0));
            boolean on = listen.now == c.t.id;
            setIcon(play, on ? Ic.PAUSE : Ic.PLAY, on ? Ui.MINT : Ui.TEXT, on ? "Pause" : "Play this copy");
            play.setOnClickListener(new OnClickListener() { @Override public void onClick(View v) { if (FileJob.now == null) listen.toggle(c.t); } });
            setSelected(stays);
            tap(this, new Runnable() { @Override public void run() { keep(s, i); } });
        }
    }

    /** Plays a copy without touching the queue. Another copy of the same song goes on at the same place, so that the two can be compared. */
    private final class Listen implements AudioManager.OnAudioFocusChangeListener {
        long now = -1;
        private Track last;
        private int at;
        private MediaPlayer m;
        private AudioFocusRequest focus;
        /** The headphones are out: nothing goes on through the speaker. */
        private final android.content.BroadcastReceiver unplugged = new android.content.BroadcastReceiver() { @Override public void onReceive(Context c, android.content.Intent i) { stop(); } };

        void toggle(Track t) {
            boolean same = now == t.id;
            stop();
            if (same) return;
            Same a1 = setOf(t);
            final int start = last != null && a1 != null && a1 == setOf(last) ? at : 0;
            if (player() != null && player().playing()) player().pause(false);
            AudioAttributes music = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(music).setOnAudioFocusChangeListener(this).build();
            if (a.getSystemService(AudioManager.class).requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { focus = null; return; }
            final MediaPlayer p = m = new MediaPlayer();
            a.registerReceiver(unplugged, new android.content.IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
            now = t.id;
            last = t;
            try {
                p.setAudioAttributes(music);
                p.setDataSource(a, Library.uri(t.id));
                p.setOnPreparedListener(new MediaPlayer.OnPreparedListener() { @Override public void onPrepared(MediaPlayer x) { if (x != m) return; if (start > 0 && start < x.getDuration() - 1000) x.seekTo(start); x.start(); } });
                p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() { @Override public void onCompletion(MediaPlayer x) { if (x == m) { stop(); at = 0; } } });
                p.setOnErrorListener(new MediaPlayer.OnErrorListener() { @Override public boolean onError(MediaPlayer x, int w, int e) { if (x == m) { stop(); Ui.toast(a, "This copy can’t be played"); } return true; } });
                p.prepareAsync();
            } catch (IOException e) { stop(); Ui.toast(a, "This copy can’t be played"); }
            catch (RuntimeException e) { stop(); Ui.toast(a, "This copy can’t be played"); }
            rows.notifyDataSetChanged();
        }

        private Same setOf(Track t) { if (found != null) for (Same s : found) for (Twins.Copy c : s.all) if (c.t.id == t.id) return s; return null; }

        void stop() {
            if (m == null) return;
            try { at = m.getCurrentPosition(); } catch (RuntimeException e) { at = 0; }
            m.release();
            m = null;
            a.unregisterReceiver(unplugged);
            now = -1;
            if (focus != null) a.getSystemService(AudioManager.class).abandonAudioFocusRequest(focus);
            focus = null;
            rows.notifyDataSetChanged();
        }

        @Override public void onAudioFocusChange(int change) { if (change < 0) stop(); }
    }
}
