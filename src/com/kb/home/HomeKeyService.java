package com.kb.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Fire TV only. Fire OS hard-wires the Home button to Amazon's launcher and refuses to let another app be
 * HOME, so this accessibility service takes the button instead: it swallows the Home key and opens this
 * launcher, and when Amazon's home screen comes forward on its own (boot, waking, backing out of an app)
 * it opens this launcher over it. Off unless switched on per device:
 *   adb shell settings put secure enabled_accessibility_services com.kb.home/com.kb.home.HomeKeyService
 *   adb shell settings put secure accessibility_enabled 1
 * It reads no screen content and handles no key but Home.
 */
public class HomeKeyService extends AccessibilityService {

    private static final String TAG = "KbHome";
    private static final String STOCK = "com.amazon.tv.launcher";
    private static final String STOCK_HOME = "com.amazon.tv.launcher.ui.HomeActivity_vNext";

    private static final long BOOT_WINDOW_MS = 4 * 60 * 1000L;

    /** Set while Amazon's home was opened on purpose from this launcher; cleared when this launcher shows again. */
    static volatile boolean stockAllowed;
    /** Until this uptime, Amazon's home may flash past without being bounced (on the way into its settings). */
    static volatile long graceUntil;

    static void allowStock(boolean allowed) {
        stockAllowed = allowed;
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        Log.i(TAG, "key " + event.getKeyCode() + " action " + event.getAction());
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (event.getAction() == KeyEvent.ACTION_UP) goHome();
        return true;
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return;
        if (stockAllowed) {
            // Leaving Amazon's home for any app ends the visit, so Home from that app comes back here. Home pressed
            // on Amazon's home itself cannot be seen (it changes no window); this launcher is in its app list for that.
            if (!STOCK.contentEquals(String.valueOf(event.getPackageName()))) stockAllowed = false;
            return;
        }
        if (android.os.SystemClock.uptimeMillis() < graceUntil) return;
        // Amazon's Settings live in the same package, so match the home activity itself.
        if (STOCK.contentEquals(String.valueOf(event.getPackageName()))
                && STOCK_HOME.contentEquals(String.valueOf(event.getClassName()))) goHome();
    }

    @Override
    protected void onServiceConnected() {
        // At boot Amazon's home is usually up before this service is, so no window change would follow: go now.
        // Later reconnects (an update, a restart) must not pull the viewer out of whatever is playing.
        boolean boot = android.os.SystemClock.elapsedRealtime() < BOOT_WINDOW_MS;
        Log.i(TAG, "home button service connected, boot=" + boot);
        if (boot) goHome();
    }

    @Override
    public void onInterrupt() {
    }

    private void goHome() {
        try {
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(TAG, "could not open home", e);
        }
    }
}
