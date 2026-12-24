package com.ev.octave;

import org.junit.*;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** Every screen that ScreensTest and FilesTest draw, on a small phone and with larger letters. {@link Looks} says what is wrong. */
public class LooksTest {
    /** In front of the name of every picture. */
    static String kind = "";
    static void with(float letters, String name) { RuntimeEnvironment.setFontScale(letters); kind = name; }
    static void as() { kind = ""; }

    public static class Large extends ScreensTest { @Before public void letters() { with(1.3f, "large-"); } @After public void done() { as(); } }
    /** The largest letters Android offers. */
    public static class Largest extends ScreensTest { @Before public void letters() { with(2f, "largest-"); } @After public void done() { as(); } }
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    public static class Small extends ScreensTest { @Before public void letters() { with(1f, "small-"); } @After public void done() { as(); } }
    public static class LargeFiles extends FilesTest { @Before public void letters() { with(1.3f, "large-"); } @After public void done() { as(); } }
}
