package tv.calme.launcher;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;

import java.io.BufferedReader;
import java.io.InputStreamReader;

/**
 * Masque de l'accueil Amazon. Fire OS ouvre toujours son accueil quand on appuie sur Home, avant
 * que Launcher Manager n'ouvre Calme. Ce service repere l'appui dans le journal systeme et pose
 * aussitot une image de l'accueil Calme par-dessus, retiree des que Calme est devant.
 * Il signale aussi l'ouverture de Free TV, pour couper le VPN meme sans passer par sa tuile.
 * Enfin il corrige un Retour de Free TV (voir FreeTv.fixReturn). Necessite READ_LOGS et l'affichage par-dessus (donnes par ADB).
 */
public class MaskService extends Service implements Runnable {

    // Le filtre -e de logcat porte sur le message. La ligne du systeme arrive en premier.
    static final String FILTER = "sendHomePressedIntent|HOME_PRESSED|START u0 .*cmp=net\\.oqee\\.|"
            + FreeTv.WRONG_RETURN;
    /** Au lancement, logcat redonne une ancienne ligne : elle ne compte ni pour Free TV ni pour la tele. */
    static final long REPLAY_MS = 1000;
    /** Pendant le demarrage, le systeme ouvre son accueil comme si on avait appuye sur Home. */
    static final long BOOT_MS = 60000;
    static final long MAX_SHOWN_MS = 2500;

    static MaskService instance;
    final Handler h = new Handler(Looper.getMainLooper());
    volatile boolean stop;
    volatile Process proc;
    Thread thread;
    WindowManager wm;
    ImageView mask;
    /** Home presse depuis Calme : le masque montre tout l'accueil, premiere tuile selectionnee, sans fondu. */
    boolean fullMask;
    Bitmap bitmap;

    static boolean allowed(Context c) {
        return c.checkCallingOrSelfPermission("android.permission.READ_LOGS") == PackageManager.PERMISSION_GRANTED
                && Settings.canDrawOverlays(c);
    }

    static boolean active(Context c) {
        return Apps.prefs(c).getBoolean("maskOn", true) && allowed(c);
    }

    /** Demarre ou arrete le service selon le reglage et les autorisations. */
    static void sync(Context c) {
        Intent i = new Intent(c, MaskService.class);
        if (active(c)) c.startService(i);
        else c.stopService(i);
    }

    /** Appele quand un ecran de Calme est revenu devant : le masque n'a plus lieu d'etre. */
    static void homeShown() {
        final MaskService s = instance;
        if (s == null || s.mask == null) return;
        // Le masque ne montre que le fond d'ecran : le contenu attend, puis arrive en fondu.
        MainActivity m = home();
        if (m != null && !s.fullMask) m.hideContent();
        s.h.removeCallbacks(s.hide);
        s.h.postDelayed(s.hide, 300);
    }

    static boolean shown() {
        return instance != null && instance.mask != null;
    }

    static MainActivity home() {
        MainActivity m = MainActivity.selfRef == null ? null : MainActivity.selfRef.get();
        return m == null || m.isDestroyed() ? null : m;
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        wm = (WindowManager) getApplicationContext().getSystemService(Context.WINDOW_SERVICE);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, new Notification.Builder(this)
                .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
                .setContentTitle("Calme")
                .setContentText(getString(R.string.mask_active))
                .setPriority(Notification.PRIORITY_MIN)
                .build());
        if (thread == null) {
            thread = new Thread(this, "calme-mask");
            thread.start();
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stop = true;
        instance = null;
        Process p = proc;
        if (p != null) p.destroy();
        hide.run();
        super.onDestroy();
    }

    final Runnable show = new Runnable() {
        @Override
        public void run() {
            h.removeCallbacks(hide);
            if (mask == null) {
                MainActivity home = home();
                fullMask = home != null && home.wasFront();
                if (fullMask) home.focusFirst();
                View src = home == null ? null : home.background;
                ImageView v = new ImageView(MaskService.this);
                v.setBackgroundColor(0xFF000000);
                v.setScaleType(ImageView.ScaleType.FIT_XY);
                if (src != null && src.getWidth() > 0) {
                    try {
                        if (bitmap == null || bitmap.getWidth() != src.getWidth()
                                || bitmap.getHeight() != src.getHeight()) {
                            bitmap = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
                        }
                        if (fullMask) MainActivity.rootRef.get().draw(new Canvas(bitmap));
                        else home.drawBackdrop(new Canvas(bitmap));
                        v.setImageBitmap(bitmap);
                    } catch (Throwable ignored) {
                    }
                }
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1,
                        WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_FULLSCREEN,
                        PixelFormat.OPAQUE);
                lp.windowAnimations = 0;
                try {
                    wm.addView(v, lp);
                    mask = v;
                    Log.i("Calme", fullMask ? "masque pose (accueil entier)" : "masque pose");
                } catch (Throwable t) {
                    Log.w("Calme", "masque impossible : " + t);
                }
            }
            h.postDelayed(hide, MAX_SHOWN_MS);
        }
    };

    final Runnable hide = new Runnable() {
        @Override
        public void run() {
            h.removeCallbacks(this);
            if (mask == null) return;
            try {
                wm.removeView(mask);
            } catch (Throwable ignored) {
            }
            mask = null;
            Log.i("Calme", "masque retire");
            MainActivity m = home();
            if (m != null) m.fadeContent();
        }
    };

    @Override
    public void run() {
        while (!stop) {
            try {
                proc = Runtime.getRuntime().exec(new String[]{"logcat", "-b", "main", "-b", "system",
                        "-b", "events", "-v", "tag", "-T", "1", "-e", FILTER});
                BufferedReader in = new BufferedReader(new InputStreamReader(proc.getInputStream()), 1024);
                String line;
                long last = 0;
                long begin = SystemClock.elapsedRealtime();
                while (!stop && (line = in.readLine()) != null) {
                    if (line.indexOf(FreeTv.WRONG_RETURN) >= 0) {
                        if (SystemClock.elapsedRealtime() - begin > REPLAY_MS) FreeTv.fixReturn(getApplicationContext());
                        continue;
                    }
                    if (line.indexOf("cmp=" + Tailscale.NO_VPN) >= 0) {
                        if (SystemClock.elapsedRealtime() - begin > REPLAY_MS) {
                            FreeTv.started(getApplicationContext(), line);
                            Tailscale.openedElsewhere(getApplicationContext());
                        }
                        continue;
                    }
                    if (line.indexOf("sendHomePressedIntent") < 0 && line.indexOf("HOME_PRESSED") < 0) continue;
                    long now = SystemClock.elapsedRealtime();
                    if (now - last < 1500) continue;
                    last = now;
                    h.postAtFrontOfQueue(show);
                    if (now - begin > REPLAY_MS && now > BOOT_MS) Tuner.home(getApplicationContext());
                }
            } catch (Throwable ignored) {
            } finally {
                Process p = proc;
                if (p != null) p.destroy();
            }
            if (!stop) SystemClock.sleep(2000);
        }
    }
}
