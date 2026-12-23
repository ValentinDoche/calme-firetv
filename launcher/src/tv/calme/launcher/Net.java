package tv.calme.launcher;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

/**
 * Acces reseau. Deux usages :
 * 1. Meteo, via Open-Meteo (sans compte).
 * 2. Service "telecommande" local de la Fire TV (127.0.0.1:8080), qui sait ouvrir une appli a tout moment.
 *    C'est le seul moyen d'afficher l'accueil tout de suite apres un appui sur Home.
 */
final class Net {

    static class Reply {
        int code;
        String body = "";

        boolean ok() {
            return code >= 200 && code < 300;
        }
    }

    // ------------------------------------------------------------------ meteo

    /** Cherche la ville et enregistre son nom et ses coordonnees. Bloquant. */
    static boolean setCity(SharedPreferences prefs, String name) {
        try {
            String json = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=fr&name="
                    + URLEncoder.encode(name, "UTF-8"));
            JSONArray results = new JSONObject(json).optJSONArray("results");
            if (results == null || results.length() == 0) return false;
            JSONObject r = results.getJSONObject(0);
            prefs.edit()
                    .putString("city", r.getString("name"))
                    .putString("lat", String.valueOf(r.getDouble("latitude")))
                    .putString("lon", String.valueOf(r.getDouble("longitude")))
                    .remove("wx").remove("wxTime").apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Met a jour la ligne meteo enregistree. Bloquant. */
    static void fetchWeather(SharedPreferences prefs) {
        String lat = prefs.getString("lat", null), lon = prefs.getString("lon", null);
        if (lat == null || lon == null) return;
        try {
            String json = get("https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&current=temperature_2m,weather_code"
                    + "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1");
            JSONObject o = new JSONObject(json);
            JSONObject cur = o.getJSONObject("current");
            JSONObject daily = o.getJSONObject("daily");
            long t = Math.round(cur.getDouble("temperature_2m"));
            long max = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0));
            long min = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0));
            String line = prefs.getString("city", "") + "  \u00b7  " + t + "\u00b0 "
                    + describe(cur.getInt("weather_code")) + "  \u00b7  max " + max + "\u00b0  min " + min + "\u00b0";
            prefs.edit().putString("wx", line).putLong("wxTime", System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
            // Pas de reseau : on garde la derniere valeur.
        }
    }

    static String describe(int code) {
        if (code == 0) return "D\u00e9gag\u00e9";
        if (code == 1) return "Peu nuageux";
        if (code == 2) return "Partiellement nuageux";
        if (code == 3) return "Couvert";
        if (code == 45 || code == 48) return "Brouillard";
        if (code >= 51 && code <= 57) return "Bruine";
        if (code >= 61 && code <= 67) return "Pluie";
        if (code >= 71 && code <= 77) return "Neige";
        if (code >= 80 && code <= 82) return "Averses";
        if (code == 85 || code == 86) return "Averses de neige";
        if (code >= 95) return "Orage";
        return "";
    }

    static String get(String address) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(10000);
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            return read(c.getInputStream());
        } finally {
            c.disconnect();
        }
    }

    static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toString("UTF-8");
    }

    // ------------------------------------------------------------------ service telecommande de la Fire TV

    static final String API = "https://127.0.0.1:8080/v1/FireTV";
    static final String API_KEY = "0987654321";
    static SSLSocketFactory localFactory;

    /** Le service local utilise un certificat auto-signe : on ne l'accepte que pour 127.0.0.1. */
    static synchronized SSLSocketFactory localFactory() throws Exception {
        if (localFactory == null) {
            TrustManager[] tm = {new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String authType) {
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            }};
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, tm, new SecureRandom());
            localFactory = ctx.getSocketFactory();
        }
        return localFactory;
    }

    static Reply postLocal(String path, String token, String body) {
        Reply r = postLocalOnce(path, token, body);
        if (r.code == 0) {
            // Service endormi : on le reveille puis on reessaie une fois.
            wake();
            try {
                Thread.sleep(1500);
            } catch (InterruptedException ignored) {
            }
            r = postLocalOnce(path, token, body);
        }
        return r;
    }

    static Reply postLocalOnce(String path, String token, String body) {
        Reply r = new Reply();
        HttpsURLConnection c = null;
        try {
            c = (HttpsURLConnection) new URL(API + path).openConnection();
            c.setSSLSocketFactory(localFactory());
            c.setHostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) {
                    return "127.0.0.1".equals(hostname);
                }
            });
            c.setConnectTimeout(4000);
            c.setReadTimeout(8000);
            c.setRequestMethod("POST");
            c.setRequestProperty("x-api-key", API_KEY);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (token != null) c.setRequestProperty("x-client-token", token);
            byte[] data = (body == null ? "" : body).getBytes("UTF-8");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(data.length);
            OutputStream out = c.getOutputStream();
            out.write(data);
            out.close();
            r.code = c.getResponseCode();
            r.body = read(r.ok() ? c.getInputStream() : c.getErrorStream());
        } catch (Throwable t) {
            r.body = String.valueOf(t);
        } finally {
            if (c != null) c.disconnect();
        }
        return r;
    }

    static void wake() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("http://127.0.0.1:8009/apps/FireTVRemote").openConnection();
            c.setConnectTimeout(3000);
            c.setReadTimeout(3000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(0);
            c.getOutputStream().close();
            c.getResponseCode();
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** Fait afficher le code de jumelage a 4 chiffres par la Fire TV. */
    static Reply requestPin(String friendlyName) {
        return postLocal("/pin/display", null, "{\"friendlyName\":\"" + friendlyName + "\"}");
    }

    /** Verifie le code saisi. Renvoie le jeton, ou null. */
    static String verifyPin(String pin) {
        Reply r = postLocal("/pin/verify", null, "{\"pin\":\"" + pin + "\"}");
        if (!r.ok()) return null;
        try {
            String token = new JSONObject(r.body).optString("description", "");
            return token.length() == 0 || token.contains(" ") ? null : token;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Ouvre une appli par le service telecommande. */
    static Reply launch(String token, String pkg) {
        return postLocal("/app/" + pkg, token, null);
    }
}
