package com.autoremind.gateway;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.SystemClock;

/** Optional screen-lock check. The app locks again after 30 seconds in the background. */
final class AppLock {
    private static final long GRACE_MILLIS = 30_000;
    private static boolean unlocked;
    private static long leftAt;
    private AppLock() { }

    static boolean enabled(Context context) { return new ReminderStore(context).lockEnabled(); }

    /** Without a screen lock there is nothing to check against, so the app stays usable. */
    static boolean required(Context context) {
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return !unlocked && enabled(context) && keyguard != null && keyguard.isDeviceSecure();
    }

    static void unlocked() { unlocked = true; }
    static void onStop() { leftAt = SystemClock.elapsedRealtime(); }
    static void onStart() {
        if (leftAt != 0 && SystemClock.elapsedRealtime() - leftAt > GRACE_MILLIS) unlocked = false;
        leftAt = 0;
    }
}
