package tv.calme.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * Connecte Tailscale au demarrage de la Stick, avec l'ordre qu'il prevoit pour l'automatisation.
 * Le VPN permanent d'Android lance bien son service sur Fire OS 6, mais le VPN reste coupe.
 */
final class Tailscale {

    static final String PKG = "com.tailscale.ipn";
    static final String PREF = "tailscaleBoot";
    static final long RETRY_MS = 6000;
    /** Au-dela, on n'insiste plus : la Stick n'a sans doute pas de reseau. */
    static final long GIVE_UP_MS = 240000;
    static boolean started;

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Appele au demarrage seulement : un arret fait a la main ensuite est respecte. */
    static void boot(final Context app) {
        if (started || !Apps.prefs(app).getBoolean(PREF, false) || !installed(app)) return;
        started = true;
        final Handler h = new Handler(Looper.getMainLooper());
        h.post(new Runnable() {
            int up;

            @Override
            public void run() {
                if (vpnUp()) {
                    // Deux controles de suite, au cas ou la premiere connexion retomberait.
                    if (++up >= 2) {
                        BootReceiver.log("Tailscale connecte");
                        return;
                    }
                } else {
                    up = 0;
                    if (SystemClock.elapsedRealtime() > GIVE_UP_MS) {
                        BootReceiver.log("Tailscale : abandon");
                        return;
                    }
                    BootReceiver.log("Tailscale : ordre de connexion");
                    app.sendBroadcast(new Intent(PKG + ".CONNECT_VPN")
                            .setClassName(PKG, PKG + ".IPNReceiver")
                            .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES));
                }
                h.postDelayed(this, RETRY_MS);
            }
        });
    }

    static boolean vpnUp() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            while (all != null && all.hasMoreElements()) {
                NetworkInterface n = all.nextElement();
                if (n.getName().matches("tun[0-9]+") && n.isUp()) return true;
            }
        } catch (java.net.SocketException ignored) {
        }
        return false;
    }
}
