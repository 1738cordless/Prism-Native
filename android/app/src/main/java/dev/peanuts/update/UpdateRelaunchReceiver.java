package dev.peanuts.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Relaunches Prism Native into the newly updated version right after an in-app
 * PackageInstaller update completes (MY_PACKAGE_REPLACED).
 */
public final class UpdateRelaunchReceiver extends BroadcastReceiver {
    private static final String PREFS = "prism_update_relaunch";
    private static final String KEY_TS = "pending_at";
    private static final long MAX_AGE_MS = 3 * 60 * 1000L;

    static void markPending(Context c) {
        c.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(KEY_TS, System.currentTimeMillis())
                .commit();
    }

    static void clearPending(Context c) {
        c.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_TS)
                .apply();
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long at = sp.getLong(KEY_TS, 0L);
        sp.edit().remove(KEY_TS).apply();
        if (at <= 0L || System.currentTimeMillis() - at > MAX_AGE_MS) return;
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                context.startActivity(launch);
                Log.i("nxupdate", "relaunched app after in-app update");
            }
        } catch (Throwable t) {
            Log.w("nxupdate", "relaunch after update blocked or failed: " + t);
        }
    }
}
