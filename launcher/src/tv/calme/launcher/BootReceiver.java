package tv.calme.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.util.Log;

/**
 * Demarrage de la Stick : relance le masque et ouvre Calme sans attendre Launcher Manager, que
 * Fire OS previent une vingtaine de secondes apres avoir affiche l'accueil Amazon.
 */
public class BootReceiver extends BroadcastReceiver {

    /** Au-dela, le demarrage est fini : on ne ramene plus Calme devant. */
    static final long BOOT_WINDOW_MS = 75000;
    static final long CHECK_MS = 1000;
    static boolean opening;

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        log(intent.getAction());
        if (Build.VERSION.SDK_INT >= 24 && !app.getSystemService(UserManager.class).isUserUnlocked()) {
            // Trop tot : les activites et les reglages ne sont pas encore accessibles.
            app.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    app.unregisterReceiver(this);
                    log(i.getAction());
                    start(app);
                }
            }, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
            return;
        }
        start(app);
    }

    static void start(final Context app) {
        MaskService.sync(app);
        Zoom.reset(app);
        Tailscale.boot(app);
        Tuner.boot(app);
        if (opening || !Apps.prefs(app).getBoolean("maskOn", true)) return;
        opening = true;
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            int front;

            @Override
            public void run() {
                if (MainActivity.used || SystemClock.elapsedRealtime() > BOOT_WINDOW_MS) return;
                MainActivity m = MaskService.home();
                // L'accueil Amazon peut encore passer devant : on verifie trois fois de suite.
                if (m != null && m.resumed) {
                    if (++front >= 3) return;
                } else {
                    front = 0;
                    log("ouverture de Calme");
                    try {
                        app.startActivity(new Intent(app, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    } catch (RuntimeException e) {
                        log("refusee : " + e);
                    }
                }
                h.postDelayed(this, CHECK_MS);
            }
        });
    }

    static void log(String s) {
        Log.i("Calme", "demarrage " + SystemClock.elapsedRealtime() + " ms : " + s);
    }
}
