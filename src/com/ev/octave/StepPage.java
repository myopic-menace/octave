package com.ev.octave;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

/** In step: how fast he walks, and the songs whose beat falls on his steps ({@link Step}). */
final class StepPage extends Page implements Learn.Listener {
    static final String NAME = "In step", SAYS = "Songs that match your steps";
    private static final String[] WALKS = {"Easy", "Brisk", "Fast", "Run"};
    private static final int[] PACES = {100, 115, 130, 165};
    /** A tap this long after the last one starts over. */
    private static final long PAUSE_MS = 2000;
    private static final double SOONEST = 6, LATEST = 25;

    private final ListView list;
    private final LinearLayout head;
    private final TextView number, unit, sense, tap, play, learning, more, count, none;
    private final TextView[] walks = new TextView[WALKS.length];
    private final LinearLayout learn;
    private final Songs songs = new Songs() {
        @Override void tapped(int i) { go(i); }
    };
    private final List<Long> taps = new ArrayList<Long>();
    private int pace;
    private boolean exact;
    private Library drawn;
    private int drawnLeft = -1;

    StepPage(final MainActivity a) {
        super(a);
        setBackground(new Backdrop());
        setClickable(true); // nothing underneath can be tapped through it
        list = list();
        head = column(a);
        LinearLayout bar = new LinearLayout(a);
        ImageView back = icon(a, Ic.BACK, Ui.TEXT, 46, "Back", new Runnable() { @Override public void run() { a.back(); } });
        back.setBackground(Ui.glassCircle());
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(back);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -2, 1f);
        tl.leftMargin = Ui.dp(14);
        bar.addView(title(a, NAME), tl);
        head.addView(bar);

        LinearLayout card = column(a);
        card.setBackground(Ui.glassCard(Ui.R_CARD));
        card.setPadding(Ui.dp(16), Ui.dp(18), Ui.dp(16), Ui.dp(18));
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(round(Ic.MINUS, "One step a minute less", -1));
        LinearLayout middle = column(a);
        middle.setGravity(Gravity.CENTER_HORIZONTAL);
        number = Ui.tabular(Ui.text(a, "", 46, Ui.TEXT, Ui.LIGHT));
        number.setGravity(Gravity.CENTER);
        unit = Ui.text(a, "steps a minute", 13.5f, Ui.TEXT2, Ui.REG);
        unit.setGravity(Gravity.CENTER);
        middle.addView(number);
        middle.addView(unit, under(2));
        row.addView(middle, new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(round(Ic.PLUS, "One step a minute more", 1));
        card.addView(row);
        LinearLayout chips = new LinearLayout(a);
        for (int i = 0; i < WALKS.length; i++) {
            final int p = PACES[i];
            TextView t = Ui.oneLine(Ui.text(a, WALKS[i], 14, Ui.TEXT, Ui.SEMI), 0.6f);
            t.setGravity(Gravity.CENTER);
            t.setContentDescription(WALKS[i] + ", " + p + " steps a minute");
            t.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
            tap(t, new Runnable() { @Override public void run() { set(p); } });
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, Ui.dp(44), 1f);
            if (i > 0) cp.leftMargin = Ui.dp(8);
            chips.addView(t, cp);
            walks[i] = t;
        }
        card.addView(chips, under(18));
        LinearLayout find = new LinearLayout(a);
        sense = button("Count steps");
        tap = button("Tap along");
        tap.setContentDescription("Tap along: tap here with each step");
        tap(sense, new Runnable() { @Override public void run() { if (walk == null) sense(); else quiet(); } });
        tap(tap, new Runnable() { @Override public void run() { tapped(); } });
        find.addView(sense, new LinearLayout.LayoutParams(0, Ui.dp(54), 1f));
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(0, Ui.dp(54), 1f);
        fl.leftMargin = Ui.dp(12);
        find.addView(tap, fl);
        card.addView(find, under(14));
        head.addView(card, under(18));

        play = Ui.oneLine(Ui.primary(a, "Play"), 0.6f);
        tap(play, new Runnable() { @Override public void run() { go(0); } });
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, Ui.dp(54));
        pl.topMargin = Ui.dp(18);
        head.addView(play, pl);
        exact = player() == null || player().exact();
        View match = Sheet.toggleRow(a, "Match the beat exactly", "Songs play up to 8% faster or slower. Off leaves them as they are, and fewer fit.", exact, new Sheet.OnToggle() { @Override public void toggled(boolean on) { exact = on; take(); } });
        match.setContentDescription("Match the beat exactly. Songs play up to 8% faster or slower. Off leaves them as they are, and fewer fit.");
        Lines.hold(match, ((LinearLayout) ((LinearLayout) match).getChildAt(0)).getChildAt(1));
        match.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        head.addView(match, under(12));

        learn = new LinearLayout(a);
        learn.setGravity(Gravity.CENTER_VERTICAL);
        learning = Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG);
        learning.setLineSpacing(Ui.dp(3), 1f);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(0, -2, 1f);
        ll.rightMargin = Ui.dp(14);
        learn.addView(learning, ll);
        more = Ui.text(a, "", 14, Ui.MINT_SOFT, Ui.MED);
        more.setGravity(Gravity.CENTER_VERTICAL);
        more.setMinHeight(Ui.dp(44));
        tap(more, new Runnable() { @Override public void run() { Learn l = Learn.get(a); l.ask(!l.asked()); } });
        learn.addView(more, new LinearLayout.LayoutParams(-2, -2));
        head.addView(learn, under(12));
        none = Ui.text(a, "", 15, Ui.TEXT2, Ui.REG);
        none.setLineSpacing(Ui.dp(4), 1f);
        head.addView(none, under(12));
        count = line(Ui.text(a, "", 13.5f, Ui.TEXT2, Ui.REG));
        LinearLayout.LayoutParams nl = under(14);
        nl.bottomMargin = Ui.dp(8);
        head.addView(count, nl);
        list.addHeaderView(head, null, false);
        list.setAdapter(songs);
        addView(list, new LayoutParams(-1, -1));
        pace = player() == null ? Step.USUAL : player().pace();
        show();
    }

    /** One of two next to each other. */
    private TextView button(String label) {
        TextView t = Ui.outline(a, label, Ui.TEXT);
        t.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        t.setTextSize(12.5f);
        return Ui.oneLine(t, 0.5f);
    }

    private ImageView round(int icon, String label, final int by) {
        ImageView iv = icon(a, icon, Ui.TEXT, 52, label, new Runnable() { @Override public void run() { set(pace + by); } });
        iv.setBackground(Ui.glassCircle());
        iv.setOnLongClickListener(new OnLongClickListener() { @Override public boolean onLongClick(View v) { set(pace + 10 * by); return true; } });
        return iv;
    }

    @Override void room(int top, int bottom) {
        super.room(top, bottom);
        list.setPadding(Ui.dp(20), 0, Ui.dp(20), bottom + Ui.dp(12));
        head.setPadding(0, top + Ui.dp(14), 0, 0);
    }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); Learn.get(a).listen(this); }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); Learn.get(a).unlisten(this); quiet(); removeCallbacks(take); }

    @Override public void learned() {
        int left = Learn.get(a).left();
        // the list stays still while he looks at it, unless it has little in it
        if (left == 0 && drawnLeft != 0 || songs.songs.size() < 12 && left != drawnLeft) fill();
        show();
    }

    @Override void refresh() {
        if (library() != drawn) {
            if (player() != null && drawn == null) { pace = player().pace(); }
            fill();
        }
        show();
        songs.notifyDataSetChanged();
    }

    private void fill() {
        drawn = library();
        drawnLeft = Learn.get(a).left();
        songs.set(player() == null || drawn == null ? new ArrayList<Track>() : player().stepSongs());
    }

    private void show() {
        String n = String.valueOf(pace);
        if (!n.contentEquals(number.getText())) number.setText(n);
        number.setContentDescription(n + " steps a minute");
        for (int i = 0; i < walks.length; i++) {
            boolean on = PACES[i] == pace;
            if (walks[i].getBackground() != null && walks[i].isSelected() == on) continue;
            walks[i].setSelected(on);
            walks[i].setTextColor(on ? Ui.INK : Ui.TEXT);
            walks[i].setBackground(on ? Ui.auroraPill() : Ui.chip());
        }
        int fits = songs.songs.size(), left = Learn.get(a).left(), all = tracks().size();
        play.setVisibility(fits > 0 ? VISIBLE : GONE);
        count.setVisibility(fits > 0 ? VISIBLE : GONE);
        count.setText(Groups.count(fits, "song") + (fits == 1 ? " fits" : " fit"));
        learn.setVisibility(left > 0 ? VISIBLE : GONE);
        boolean on = Learn.get(a).asked();
        if (left > 0) {
            String known = Groups.number(Math.max(0, all - left)) + " of " + Groups.count(all, "song");
            learning.setText(on ? "Listening. " + known + " known" : "Knows the beat of " + known);
            learning.setContentDescription(learning.getText() + ". " + (on ? "It is listening to the others now, while it is open or plays music." : "It listens to the others while your phone charges."));
            more.setText(on ? "Later" : "Listen now");
            more.setContentDescription(on ? "Wait for the charger" : "Listen to them now");
        }
        none.setVisibility(fits == 0 ? VISIBLE : GONE);
        none.setText(all == 0 ? "There is no music on this phone yet." : left > 0 ? "Songs show up here as soon as Octave knows one with this beat." : "None of your songs has a clear beat at this pace. Try a few steps more or less" + (exact ? "." : ", or let Octave match the beat."));
    }

    private void go(int start) {
        if (player() == null || songs.songs.isEmpty()) return;
        quiet();
        removeCallbacks(take);
        a.walk(songs.songs, start);
    }

    private void set(int p) {
        p = Math.max(Step.LEAST, Math.min(Step.MOST, p));
        if (p == pace) return;
        pace = p;
        show();
        removeCallbacks(take);
        postDelayed(take, 500); // while he taps on, the music doesn't change each time
    }

    private final Runnable take = new Runnable() { @Override public void run() { take(); } };
    private void take() {
        removeCallbacks(take);
        if (player() == null) return;
        int was = player().pace();
        songs.set(player().setPace(pace, exact));
        if (pace != was && player().inStep() && player().playing() && !songs.songs.isEmpty() && !songs.songs.contains(player().current())) Ui.toast(a, "In step from the next song on");
        drawn = library();
        show();
    }

    // ---------- Finding the pace ----------

    private void tapped() {
        long now = SystemClock.uptimeMillis();
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        if (!taps.isEmpty() && now - taps.get(taps.size() - 1) > PAUSE_MS) taps.clear();
        taps.add(now);
        int p = Step.tapped(taps);
        tap.setText("Keep tapping");
        removeCallbacks(rest);
        postDelayed(rest, PAUSE_MS);
        if (p > 0) set(p);
    }
    private final Runnable rest = new Runnable() { @Override public void run() { tap.setText("Tap along"); } };

    private Step.Walk walk;
    private int before;
    private final SensorEventListener feels = new SensorEventListener() {
        @Override public void onSensorChanged(SensorEvent e) { if (walk != null) walk.add(e.timestamp, e.values[0], e.values[1], e.values[2]); }
        @Override public void onAccuracyChanged(Sensor s, int i) {}
    };

    private void sense() {
        SensorManager m = (SensorManager) a.getSystemService(Context.SENSOR_SERVICE);
        Sensor s = m == null ? null : m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s == null || !m.registerListener(feels, s, SensorManager.SENSOR_DELAY_GAME)) { Ui.toast(a, "This phone can’t feel steps. Tap along instead."); return; }
        walk = new Step.Walk();
        since = SystemClock.uptimeMillis();
        before = 0;
        sense.setText("Stop");
        unit.setText("Walk, phone in hand or pocket");
        postDelayed(ask, 1000);
    }

    /** Once a second: two answers in a row that agree are his pace. */
    private final Runnable ask = new Runnable() { @Override public void run() {
        if (walk == null) return;
        int p = walk.seconds() < SOONEST - 1 ? 0 : walk.pace(6);
        if (p >= Step.LEAST && p <= Step.MOST && Math.abs(p - before) <= 2 && walk.seconds() >= SOONEST) {
            quiet();
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            set(p);
            Ui.toast(a, "You take " + p + " steps a minute");
            return;
        }
        before = p;
        if (SystemClock.uptimeMillis() - since > LATEST * 1000) { quiet(); Ui.toast(a, "No even steps yet. Try again while you walk, or tap along."); return; }
        postDelayed(this, 1000);
    } };
    private long since;

    private void quiet() {
        if (walk == null) return;
        walk = null;
        removeCallbacks(ask);
        ((SensorManager) a.getSystemService(Context.SENSOR_SERVICE)).unregisterListener(feels);
        sense.setText("Count steps");
        unit.setText("steps a minute");
    }
}
