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
 * Commande Tailscale avec les ordres qu'il prevoit pour l'automatisation :
 * - connexion au demarrage de la Stick (le VPN permanent d'Android lance bien son service sur
 *   Fire OS 6, mais le VPN reste coupe) ;
 * - coupure pendant les applis qui refusent de marcher avec un VPN, puis reconnexion au retour.
 */
final class Tailscale {

    static final String PKG = "com.tailscale.ipn";
    static final String PREF = "tailscaleBoot";
    /** Vrai tant que Calme a coupe le VPN pour une appli. Enregistre : Calme peut etre ferme entre-temps. */
    static final String PAUSED = "tailscalePaused";
    /** OQEE by Free affiche des erreurs en boucle des qu'un VPN est actif. */
    static final String NO_VPN = "net.oqee.";

    static final long RETRY_MS = 6000;
    /** Au-dela, on n'insiste plus : la Stick n'a sans doute pas de reseau. */
    static final long GIVE_UP_MS = 240000;
    static final long CUT_CHECK_MS = 150;
    /** L'appli est ouverte de toute facon apres ce delai. */
    static final long CUT_MAX_MS = 6000;
    /** Une connexion deja demandee peut encore aboutir : le VPN doit rester coupe ce temps-la. */
    static final long CUT_STABLE_MS = 3000;

    static final Handler H = new Handler(Looper.getMainLooper());
    static boolean started;
    static Runnable connecting, cutting;

    static boolean installed(Context c) {
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /** Appele au demarrage seulement : un arret fait a la main ensuite est respecte. */
    static void boot(Context app) {
        if (started || !Apps.prefs(app).getBoolean(PREF, false) || !installed(app)) return;
        started = true;
        if (cutting == null) connect(app);
    }

    /** Ouvre l'appli, apres avoir coupe le VPN si elle ne le supporte pas. */
    static void open(Context c, Intent intent, final Runnable launch) {
        String pkg = intent.getComponent() != null ? intent.getComponent().getPackageName() : intent.getPackage();
        // Une ouverture en attente est remplacee par la nouvelle.
        if (cutting != null) {
            H.removeCallbacks(cutting);
            cutting = null;
        }
        if (pkg == null || !pkg.startsWith(NO_VPN) || !(connecting != null || vpnUp())) {
            launch.run();
            return;
        }
        cut(c.getApplicationContext(), pkg, launch);
    }

    /** Une appli sans VPN a ete ouverte autrement que par sa tuile (Alexa, applis recentes...). */
    static void openedElsewhere(final Context app) {
        H.postDelayed(new Runnable() {
            @Override
            public void run() {
                MainActivity m = MaskService.home();
                // Calme est devant : l'appli a deja ete quittee, ou sa tuile s'en occupe.
                if (m != null && m.resumed || cutting != null || !(connecting != null || vpnUp())) return;
                cut(app, NO_VPN, null);
            }
        }, 800);
    }

    static void cut(final Context app, String pkg, final Runnable launch) {
        final boolean pending = connecting != null;
        if (pending) {
            H.removeCallbacks(connecting);
            connecting = null;
        }
        Apps.prefs(app).edit().putBoolean(PAUSED, true).apply();
        log("coupure pour " + pkg);
        send(app, "DISCONNECT_VPN");
        final long start = SystemClock.elapsedRealtime();
        cutting = new Runnable() {
            long downSince;
            long lastOrder = start;

            @Override
            public void run() {
                long now = SystemClock.elapsedRealtime();
                if (vpnUp()) {
                    downSince = 0;
                    if (now - lastOrder > 1500) {
                        lastOrder = now;
                        send(app, "DISCONNECT_VPN");
                    }
                } else if (downSince == 0) {
                    downSince = now;
                }
                boolean cut = downSince != 0 && now - downSince >= (pending ? CUT_STABLE_MS : 0);
                if (cut || now - start > CUT_MAX_MS) {
                    log((cut ? "coupe" : "toujours actif") + " apres " + (now - start) + " ms");
                    cutting = null;
                    if (launch != null) launch.run();
                    return;
                }
                H.postDelayed(this, CUT_CHECK_MS);
            }
        };
        H.postDelayed(cutting, CUT_CHECK_MS);
    }

    /** Retour sur l'accueil : rend le VPN, seulement si c'est Calme qui l'avait coupe. */
    static void resume(Context c) {
        Context app = c.getApplicationContext();
        if (cutting == null && connecting == null && Apps.prefs(app).getBoolean(PAUSED, false)) connect(app);
    }

    static void connect(final Context app) {
        if (connecting != null) return;
        final long start = SystemClock.elapsedRealtime();
        connecting = new Runnable() {
            int up;

            @Override
            public void run() {
                if (vpnUp()) {
                    // Deux controles de suite, au cas ou la premiere connexion retomberait.
                    if (++up >= 2) {
                        finish("connecte");
                        return;
                    }
                } else {
                    up = 0;
                    if (SystemClock.elapsedRealtime() - start > GIVE_UP_MS) {
                        finish("abandon");
                        return;
                    }
                    log("ordre de connexion");
                    send(app, "CONNECT_VPN");
                }
                H.postDelayed(this, RETRY_MS);
            }

            void finish(String result) {
                log(result);
                connecting = null;
                if (up >= 2) Apps.prefs(app).edit().remove(PAUSED).apply();
            }
        };
        H.post(connecting);
    }

    static void send(Context app, String order) {
        app.sendBroadcast(new Intent(PKG + "." + order)
                .setClassName(PKG, PKG + ".IPNReceiver")
                .addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES));
    }

    static void log(String s) {
        BootReceiver.log("Tailscale : " + s);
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
