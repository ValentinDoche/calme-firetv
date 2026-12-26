package tv.calme.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Tuile « Tuner » : met une tele TCL (Smart TV 3.0) sur ses chaines TNT, par le reseau local. Au
 * premier appui sur Home ensuite, ramene la tele sur la Stick (HDMI 2). La tele n'a pas de commande
 * directe pour ca : il faut parcourir ses menus, dans leur disposition d'origine.
 */
final class Tuner {

    static final String KEY = "#tuner";
    static final String IP = "tvIp";
    /** Vrai depuis l'ouverture du tuner par Calme jusqu'au retour sur la Stick. */
    static final String ON = "tvOnTuner";

    static final int KEY_PORT = 4123, APP_PORT = 6553, SHOT_PORT = 9999;
    static final String[] TO_STICK = {"BACK", "BACK", "RIGHT", "RIGHT", "UP", "RIGHT", "DOWN", "DOWN", "OK"};
    static final long MENU_MS = 1500, KEY_MS = 400;
    static final String CHANNEL = "1";
    static final long CHANNEL_MS = 3000;
    /** Au reveil, le Wi-Fi met quelques secondes a revenir. */
    static final long WAIT_MS = 45000;
    static final int GW = 32, GH = 18;

    static final Handler H = new Handler(Looper.getMainLooper());
    static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    static volatile boolean returning;
    /** Le retour sur la Stick attend une tele qui ne repond pas. */
    static volatile boolean waiting;
    static boolean booted;
    /** Numero de la derniere demande de TNT, change quand on quitte l'ecran de chargement. */
    static volatile int request;

    static String ip(Context c) {
        return Apps.prefs(c).getString(IP, "");
    }

    static void log(String s) {
        Log.i("Calme", "tele : " + s);
    }

    /**
     * La Stick vient de demarrer. La tele est peut-etre restee sur le tuner : on le garde en memoire
     * pour le prochain Home, sauf sans le masque, ou l'ouverture de Calme passerait pour un appui.
     */
    static void boot(Context app) {
        if (booted) return;
        booted = true;
        if (!MaskService.active(app)) Apps.prefs(app).edit().remove(ON).apply();
    }

    // ------------------------------------------------------------------ vers le tuner

    /** @param done appele quand la tele a change de source ; missing : quand elle n'a pas ete trouvee. */
    static void open(Context c, final Runnable done, final Runnable missing) {
        final Context app = c.getApplicationContext();
        if (returning) {
            (waiting ? missing : done).run();
            return;
        }
        final int mine = ++request;
        WORK.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = mine == request && key(ip(app), "TV");
                if (!ok) {
                    String found = mine == request ? find(app) : null;
                    // La recherche est longue : la tele ne doit pas changer apres un changement d'avis.
                    if (mine != request) {
                        log("demande annulee");
                        return;
                    }
                    ok = found != null && key(found, "TV");
                }
                log(ok ? "tuner demande" : "introuvable");
                if (ok) {
                    Apps.prefs(app).edit().putBoolean(ON, true).apply();
                    // En venant du HDMI, l'ecran reste noir tant qu'aucune chaine n'est choisie.
                    SystemClock.sleep(CHANNEL_MS);
                    log("chaine " + CHANNEL + (key(ip(app), CHANNEL) ? " demandee" : " ratee"));
                    H.postDelayed(done, 1500);
                    return;
                }
                // L'aide fait passer sur la TNT a la main : Home doit quand meme essayer de revenir.
                Apps.prefs(app).edit().putBoolean(ON, true).apply();
                H.post(missing);
            }
        });
    }

    /** Chargement quitte : la demande est abandonnee si la tele n'a pas encore change de source. */
    static void cancel() {
        request++;
    }

    // ------------------------------------------------------------------ retour sur la Stick

    /** Appui sur Home, ou retour de Calme devant : si la tele est sur le tuner, la ramene sur la Stick. */
    static void home(Context c) {
        final Context app = c.getApplicationContext();
        if (returning || !Apps.prefs(app).getBoolean(ON, false)) return;
        returning = true;
        WORK.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    goBack(app);
                } catch (Throwable t) {
                    log("retour rate : " + t);
                } finally {
                    waiting = false;
                    returning = false;
                }
            }
        });
    }

    static void goBack(Context app) {
        long start = SystemClock.elapsedRealtime();
        boolean ready = answers(ip(app));
        boolean waited = !ready, searched = false;
        waiting = !ready;
        while (!ready && SystemClock.elapsedRealtime() - start < WAIT_MS) {
            SystemClock.sleep(1000);
            ready = answers(ip(app));
            // La box a pu donner une autre adresse a la tele.
            if (!ready && !searched && SystemClock.elapsedRealtime() - start > 12000) {
                searched = true;
                ready = find(app) != null;
            }
        }
        waiting = false;
        if (!ready) {
            log("ne repond pas, nouvel essai au prochain Home");
            return;
        }
        if (waited) log("repond apres " + (SystemClock.elapsedRealtime() - start) + " ms");
        String ip = ip(app);
        Boolean shows = showsStick(ip);
        if (waited && shows == null) {
            // Calme n'est plus devant depuis l'appui : ne pas deranger ce qui est a l'ecran.
            log("trop tard, nouvel essai au prochain Home");
            return;
        }
        // Quelqu'un a pu revenir sur la Stick avec la telecommande de la tele : rien a faire alors.
        if (Boolean.TRUE.equals(shows)) {
            log("deja sur la Stick");
            Apps.prefs(app).edit().remove(ON).apply();
            return;
        }
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (!sequence(ip)) {
                log("ne repond plus");
                return;
            }
            Apps.prefs(app).edit().remove(ON).apply();
            log("sequence " + attempt + " finie apres " + (SystemClock.elapsedRealtime() - start) + " ms");
            // L'ecran reste noir quelques secondes pendant le changement d'entree.
            Boolean back = Boolean.FALSE;
            for (int check = 0; check < 5 && Boolean.FALSE.equals(back); check++) {
                SystemClock.sleep(1200);
                back = showsStick(ip);
            }
            // Null : une appli a pu etre ouverte entre-temps, l'image ne se compare plus a l'accueil.
            if (!Boolean.FALSE.equals(back)) return;
        }
    }

    static boolean answers(String ip) {
        try {
            return ip.length() > 0 && ask(ip, "150>>", 1500, 2500).contains("YES");
        } catch (IOException e) {
            return false;
        }
    }

    static boolean sequence(String ip) {
        if (!key(ip, "SMARTTV")) return false;
        SystemClock.sleep(MENU_MS);
        for (String k : TO_STICK) {
            if (!key(ip, k)) return false;
            SystemClock.sleep(KEY_MS);
        }
        return true;
    }

    // ------------------------------------------------------------------ commandes de la tele

    /** Une connexion et un seul envoi par touche ; la tele ne repond jamais. */
    static boolean key(String ip, String name) {
        if (ip == null || ip.length() == 0) return false;
        try (Socket s = new Socket()) {
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(ip, KEY_PORT), 1500);
            s.getOutputStream().write(("<?xml version=\"1.0\" encoding=\"utf-8\"?><root><action name=\"setKey\" "
                    + "eventAction=\"TR_DOWN\" keyCode=\"TR_KEY_" + name + "\" /></root>").getBytes("UTF-8"));
            s.getOutputStream().flush();
            s.shutdownOutput();
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** Protocole de l'appli officielle : longueur sur 4 octets, puis le texte. */
    static String ask(String ip, String text, int connectMs, int readMs) throws IOException {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(ip, APP_PORT), connectMs);
            s.setSoTimeout(readMs);
            byte[] b = text.getBytes("UTF-8");
            DataOutputStream out = new DataOutputStream(s.getOutputStream());
            out.writeInt(b.length);
            out.write(b);
            out.flush();
            DataInputStream in = new DataInputStream(s.getInputStream());
            String head = text.substring(0, text.indexOf(">>") + 2);
            for (int i = 0; i < 8; i++) {
                int n = in.readInt();
                if (n < 0 || n > 65536) throw new IOException("reponse illisible");
                byte[] r = new byte[n];
                in.readFully(r);
                String answer = new String(r, "UTF-8");
                if (answer.startsWith(head)) return answer;
            }
            throw new IOException("pas de reponse");
        }
    }

    // ------------------------------------------------------------------ recherche sur le reseau

    /** Cherche une tele TCL sur le reseau local et retient son adresse. */
    static String find(Context app) {
        // Delais courts, puis longs : une Stick qui demarre ou un Wi-Fi charge repondent lentement.
        String found = scan(700, 1500);
        if (found == null) found = scan(3000, 4000);
        log("recherche : " + (found == null ? "aucune" : "trouvee"));
        if (found != null) Apps.prefs(app).edit().putString(IP, found).apply();
        return found;
    }

    static String scan(final int connectMs, final int readMs) {
        List<Callable<String>> tries = new ArrayList<Callable<String>>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || !n.getName().matches("(wlan|eth)[0-9]+")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address)) continue;
                    String own = a.getHostAddress(), net = own.substring(0, own.lastIndexOf('.') + 1);
                    for (int i = 1; i < 255; i++) {
                        final String ip = net + i;
                        if (ip.equals(own)) continue;
                        tries.add(new Callable<String>() {
                            @Override
                            public String call() {
                                try {
                                    return ask(ip, "150>>", connectMs, readMs).contains("YES") ? ip : null;
                                } catch (IOException e) {
                                    return null;
                                }
                            }
                        });
                    }
                }
            }
        } catch (IOException ignored) {
        }
        String found = null;
        ExecutorService pool = Executors.newFixedThreadPool(32);
        try {
            for (Future<String> f : pool.invokeAll(tries, 35, TimeUnit.SECONDS)) {
                if (found != null || f.isCancelled()) continue;
                try {
                    found = f.get();
                } catch (Exception ignored) {
                    // Un appareil qui repond n'importe quoi ne doit pas arreter la recherche.
                }
            }
        } catch (Exception ignored) {
        } finally {
            pool.shutdownNow();
        }
        return found;
    }

    // ------------------------------------------------------------------ que montre la tele ?

    /** Compare l'image de la tele a l'accueil de Calme. Null si on ne peut pas savoir. */
    static Boolean showsStick(String ip) {
        try {
            long start = SystemClock.elapsedRealtime();
            float[] tv = shot(ip);
            float[] own = own();
            if (tv == null || own == null) return null;
            float diff = 0, mt = 0, mo = 0;
            int n = tv.length;
            for (int i = 0; i < n; i++) {
                diff += Math.abs(tv[i] - own[i]) / n;
                mt += tv[i] / n;
                mo += own[i] / n;
            }
            float cov = 0, vt = 1e-3f, vo = 1e-3f;
            for (int i = 0; i < n; i++) {
                cov += (tv[i] - mt) * (own[i] - mo);
                vt += (tv[i] - mt) * (tv[i] - mt);
                vo += (own[i] - mo) * (own[i] - mo);
            }
            // La ressemblance evite de confondre un fond d'ecran sombre avec une image sombre du tuner.
            float like = cov / (float) Math.sqrt((double) vt * vo);
            boolean same = diff < 25 && like > 0.7f;
            log("image ecart=" + Math.round(diff) + " ressemblance=" + Math.round(like * 100) + "% -> "
                    + (same ? "Stick" : "autre") + " (" + (SystemClock.elapsedRealtime() - start) + " ms)");
            return same;
        } catch (Throwable t) {
            log("image illisible : " + t);
            return null;
        }
    }

    /** Capture de la tele, reduite a une grille (rouge, vert, bleu). */
    static float[] shot(String ip) throws IOException {
        String[] parts = ask(ip, "225>>", 1500, 4000).split(">>");
        String url = parts[parts.length - 1].trim();
        // La tele ne doit donner que sa propre adresse.
        if (!url.startsWith("http://" + ip + ":" + SHOT_PORT + "/")) throw new IOException("adresse inattendue");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(1500);
        c.setReadTimeout(4000);
        byte[] b;
        try {
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream(3700000);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 9000000) throw new IOException("image trop grande");
            }
            b = out.toByteArray();
        } finally {
            c.disconnect();
        }
        // Malgre son nom en .png, c'est un BMP 32 bits.
        if (b.length < 54 || b[0] != 'B' || b[1] != 'M' || (b[28] & 255) != 32) throw new IOException("format inconnu");
        int off = le(b, 10), w = le(b, 18), h = le(b, 22), rows = Math.abs(h);
        if (w <= 0 || rows <= 0 || off < 0 || off + (long) w * rows * 4 > b.length) throw new IOException("image coupee");
        float[] g = new float[GW * GH * 3];
        for (int i = 0, k = 0; i < GW * GH; i++) {
            int x = (2 * (i % GW) + 1) * w / (2 * GW), y = (2 * (i / GW) + 1) * rows / (2 * GH);
            int p = off + ((h > 0 ? rows - 1 - y : y) * w + x) * 4;
            g[k++] = b[p + 2] & 255;
            g[k++] = b[p + 1] & 255;
            g[k++] = b[p] & 255;
        }
        return g;
    }

    static int le(byte[] b, int i) {
        return (b[i] & 255) | (b[i + 1] & 255) << 8 | (b[i + 2] & 255) << 16 | (b[i + 3] & 255) << 24;
    }

    /** L'accueil de Calme, reduit a la meme grille. Null s'il n'est pas devant. */
    static float[] own() throws InterruptedException {
        final float[][] result = new float[1][];
        final CountDownLatch done = new CountDownLatch(1);
        H.post(new Runnable() {
            @Override
            public void run() {
                try {
                    MainActivity m = MaskService.home();
                    View root = m == null || !m.wasFront() && !MaskService.shown() ? null : MainActivity.rootRef.get();
                    if (root == null || root.getWidth() == 0) return;
                    Bitmap full = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(full);
                    c.drawColor(0xFF000000);
                    root.draw(c);
                    float[] g = new float[GW * GH * 3];
                    for (int i = 0, k = 0; i < GW * GH; i++) {
                        int p = full.getPixel((2 * (i % GW) + 1) * full.getWidth() / (2 * GW),
                                (2 * (i / GW) + 1) * full.getHeight() / (2 * GH));
                        g[k++] = p >> 16 & 255;
                        g[k++] = p >> 8 & 255;
                        g[k++] = p & 255;
                    }
                    full.recycle();
                    result[0] = g;
                } catch (Throwable t) {
                    log("accueil illisible : " + t);
                } finally {
                    done.countDown();
                }
            }
        });
        done.await(2, TimeUnit.SECONDS);
        return result[0];
    }
}
