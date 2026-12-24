package tv.calme.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;

/**
 * Agrandit Free TV. Fire OS 6 n'a pas de zoom par appli : Calme augmente la densite de tout l'ecran
 * juste avant d'ouvrir Free TV, puis rend la densite normale au retour sur l'accueil. Calme calcule
 * ses tailles en pixels, il ne change donc pas d'aspect. Necessite WRITE_SECURE_SETTINGS (par ADB).
 */
final class Zoom {

    static final String PREF = "freeTvZoom";
    static final int DEFAULT = 150;
    /** Vrai tant que la densite est changee. Enregistre : Calme peut etre ferme entre-temps. */
    static final String ON = "zoomOn";

    static boolean allowed(Context c) {
        return c.checkCallingOrSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    /** Avant l'ouverture d'une appli. */
    static void open(Context c, Intent intent) {
        String pkg = intent.getComponent() != null ? intent.getComponent().getPackageName() : intent.getPackage();
        int percent = Apps.prefs(c).getInt(PREF, DEFAULT);
        if (!FreeTv.PKG.equals(pkg) || percent <= 100 || !allowed(c)) return;
        // Ecrit avant le changement : si Calme s'arrete entre les deux, la densite sera quand meme rendue.
        Apps.prefs(c).edit().putBoolean(ON, true).commit();
        try {
            call("setForcedDisplayDensity", DisplayMetrics.DENSITY_DEVICE_STABLE * percent / 100);
            log(percent + " %");
        } catch (Throwable t) {
            log("refuse : " + t);
        }
    }

    /** Retour sur l'accueil, ou demarrage de la Stick. */
    static void reset(Context c) {
        if (!Apps.prefs(c).getBoolean(ON, false)) return;
        try {
            call("clearForcedDisplayDensity", null);
            Apps.prefs(c).edit().remove(ON).apply();
            log("normal");
        } catch (Throwable t) {
            log("retour refuse : " + t);
        }
    }

    /** Appelle le gestionnaire de fenetres. Android 7.1 ajoute « ForUser » et le numero d'utilisateur. */
    static void call(String name, Integer density) throws Exception {
        IBinder b = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "window");
        Object wm = Class.forName("android.view.IWindowManager$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, b);
        Class<?> k = Class.forName("android.view.IWindowManager");
        try {
            try {
                if (density != null) k.getMethod(name + "ForUser", int.class, int.class, int.class).invoke(wm, 0, density, 0);
                else k.getMethod(name + "ForUser", int.class, int.class).invoke(wm, 0, 0);
            } catch (NoSuchMethodException e) {
                if (density != null) k.getMethod(name, int.class, int.class).invoke(wm, 0, density);
                else k.getMethod(name, int.class).invoke(wm, 0);
            }
        } catch (InvocationTargetException e) {
            throw new Exception(e.getCause());
        }
    }

    static void log(String s) {
        Log.i("Calme", "zoom Free TV : " + s);
    }
}
