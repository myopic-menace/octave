package com.ev.octave;

import android.app.Application;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import static org.robolectric.Shadows.shadowOf;

/** Draws the home screen widget. Unlike ScreensTest it needs the app's resources: com/android/tools/test_config.properties has to point at build/base.apk. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w412dp-h915dp-xhdpi", shadows = {ScreensTest.Thumbs.class, WidgetTest.Widgets.class, PlayerServiceTest.Gapless.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WidgetTest {
    private final ScreensTest t = new ScreensTest();
    private MainActivity a;
    private Application app;
    @After public void after() throws Exception { t.after(); }

    /** The widget in its three shapes, as a launcher shows it. */
    @Test public void widget() throws Exception {
        LAST = PART = null;
        t.open(true, false);
        a = t.a; app = t.app;
        ShadowAppWidgetManager m = shadowOf(android.appwidget.AppWidgetManager.getInstance(app));
        int[][] sizes = {{372, 176}, {372, 84}, {170, 170}, {280, 140}};
        int id = m.createWidget(Widget.class, R.layout.widget_card);
        for (int n = 0; n < sizes.length; n++) {
            android.os.Bundle o = new android.os.Bundle();
            o.putInt("appWidgetMinWidth", sizes[n][0]); o.putInt("appWidgetMaxHeight", sizes[n][1]); o.putInt("appWidgetMinHeight", sizes[n][1]); o.putInt("appWidgetMaxWidth", sizes[n][0]);
            android.appwidget.AppWidgetManager.getInstance(app).updateAppWidgetOptions(id, o);
            if (n == 0) { new Widget().onUpdate(app, android.appwidget.AppWidgetManager.getInstance(app), new int[]{id}); for (int k = 0; LAST == null && k < 100; k++) Thread.sleep(50); // it reads the cover on a thread of its own
                picture(m, id, sizes[n], "widget-new"); }
            a.playAll(t.songs(n % 2 == 0 ? 1 : 2, 8), 0, false); t.idle(400); a.player.seek(90000); t.idle(5500);
            picture(m, id, sizes[n], "widget-" + n);
        }
        android.os.Bundle glass = android.appwidget.AppWidgetManager.getInstance(app).getAppWidgetOptions(id);
        glass.putBoolean("duskfall_glass", true);
        android.appwidget.AppWidgetManager.getInstance(app).updateAppWidgetOptions(id, glass);
        Look.set(a, true, false); a.restyle(); t.idle(300);
        picture(m, id, sizes[0], "widget-glass");
        Assert.assertEquals("TalkBack reads the song", a.player.current().title, buttonSays(R.id.title));
        Assert.assertFalse("words are pictures in Jost", letters(LAST.apply(launcher(), new FrameLayout(app))));
        Assert.assertEquals("Prism draws the card", View.GONE, LAST.apply(app, new FrameLayout(app)).findViewById(R.id.edge).getVisibility());
        Look.set(a, false, true); a.restyle(); t.idle(300);
        picture(m, id, sizes[sizes.length - 1], "widget-look");
        Look.set(a, true, false); a.restyle();
        a.player.toggle(); t.idle(300);
        Assert.assertEquals("Play", buttonSays(R.id.play));
    }
    /** While the player starts, and if it is closed before it knows the songs, the widget keeps the last song. */
    @Test public void keepsTheSongWhileStarting() throws Exception {
        t.open(true, false); a = t.a; app = t.app;
        shadowOf(android.appwidget.AppWidgetManager.getInstance(app)).createWidget(Widget.class, R.layout.widget_card);
        a.playAll(t.songs(2, 8), 0, false); t.idle(400);
        String title = a.player.current().title;
        a.player.pause(false); t.idle(300);
        a.onStop(); t.life.destroy();
        Assert.assertEquals(title, buttonSays(R.id.title));
        org.robolectric.android.controller.ServiceController<PlayerService> next = Robolectric.buildService(PlayerService.class).create();
        Assert.assertEquals("starting", title, buttonSays(R.id.title));
        next.destroy();
        Assert.assertEquals("closed at once", title, buttonSays(R.id.title));
        t.life = Robolectric.buildService(PlayerService.class).create(); t.idle(500);
        Assert.assertEquals("started", title, buttonSays(R.id.title));
    }
    String buttonSays(int view) { return String.valueOf(LAST.apply(app, new FrameLayout(app)).findViewById(view).getContentDescription()); }
    static RemoteViews LAST, PART;
    @Implements(android.appwidget.AppWidgetManager.class)
    public static class Widgets extends ShadowAppWidgetManager {
        @Implementation protected void updateAppWidget(int id, RemoteViews v) { LAST = v; PART = null; super.updateAppWidget(id, v); }
        @Implementation protected void partiallyUpdateAppWidget(int id, RemoteViews v) { PART = v; }
    }
    /** As launchers do it: the app's layouts, but none of its fonts or code. */
    android.content.Context launcher() {
        return new android.view.ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault) { @Override public boolean isRestricted() { return true; } };
    }
    /** Letters in a TextView would not be Jost there. */
    static boolean letters(View v) {
        if (v instanceof TextView) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (letters(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }
    void picture(ShadowAppWidgetManager m, int id, int[] size, String name) throws Exception {
        View v = LAST.apply(launcher(), new FrameLayout(app));
        if (PART != null) PART.reapply(app, v);
        int w = Ui.dp(size[0]), h = Ui.dp(size[1]);
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Path p = new Path(); p.addRoundRect(0, 0, w, h, Ui.dp(24), Ui.dp(24), Path.Direction.CW); c.clipPath(p); // software drawing leaves out clipToOutline
        v.draw(c);
        try (FileOutputStream o = new FileOutputStream(ScreensTest.OUT + "/" + name + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }
}
