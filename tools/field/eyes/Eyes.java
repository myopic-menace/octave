package field.eyes;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.net.LocalServerSocket;
import android.net.LocalSocket;
import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import org.json.JSONArray;

/** Says what is on the screen, also while it moves, which "uiautomator dump" refuses: one answer for each connection to the socket "eyes". */
public class Eyes extends Instrumentation {
    @Override public void onCreate(Bundle b) { super.onCreate(b); start(); }

    @Override public void onStart() {
        UiAutomation ua = getUiAutomation();
        AccessibilityServiceInfo i = ua.getServiceInfo();
        i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ua.setServiceInfo(i);
        try {
            LocalServerSocket door = new LocalServerSocket("eyes");
            while (true) {
                LocalSocket s = door.accept();
                try {
                    ua.clearCache();
                    JSONArray out = new JSONArray();
                    for (AccessibilityWindowInfo w : ua.getWindows()) walk(w.getRoot(), out, 0);
                    s.getOutputStream().write(out.toString().getBytes("UTF-8"));
                } catch (Exception e) { android.util.Log.w("Eyes", e); }
                s.close();
            }
        } catch (java.io.IOException e) { android.util.Log.e("Eyes", "No socket", e); }
    }

    private static void walk(AccessibilityNodeInfo n, JSONArray out, int depth) {
        if (n == null || depth > 60 || !n.isVisibleToUser()) return;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        out.put(new JSONArray().put(text(n.getText())).put(text(n.getContentDescription())).put(text(n.getClassName())).put(text(n.getPackageName())).put(r.left).put(r.top).put(r.right).put(r.bottom));
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out, depth + 1);
    }
    private static String text(CharSequence s) { return s == null ? "" : s.toString(); }
}
