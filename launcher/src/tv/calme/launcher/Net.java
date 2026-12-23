package tv.calme.launcher;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;


/** Meteo, via Open-Meteo (sans compte). */
final class Net {

    // ------------------------------------------------------------------ meteo

    /** Cherche la ville et enregistre son nom et ses coordonnees. Bloquant. */
    static boolean setCity(SharedPreferences prefs, String name, String lang) {
        try {
            String json = get("https://geocoding-api.open-meteo.com/v1/search?count=1&language=" + lang + "&name="
                    + URLEncoder.encode(name, "UTF-8"));
            JSONArray results = new JSONObject(json).optJSONArray("results");
            if (results == null || results.length() == 0) return false;
            JSONObject r = results.getJSONObject(0);
            prefs.edit()
                    .putString("city", r.getString("name"))
                    .putString("lat", String.valueOf(r.getDouble("latitude")))
                    .putString("lon", String.valueOf(r.getDouble("longitude")))
                    .remove("wx").remove("wx2").remove("wxTime").apply();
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
            // Valeurs brutes : la phrase est composee a l'affichage, dans la langue du moment.
            String line = t + " " + cur.getInt("weather_code") + " " + max + " " + min;
            prefs.edit().remove("wx").putString("wx2", line).putLong("wxTime", System.currentTimeMillis()).apply();
        } catch (Throwable ignored) {
            // Pas de reseau : on garde la derniere valeur.
        }
    }

    /** Ligne meteo dans la langue du contexte, ou null si rien n'est connu. */
    static String line(Context c, SharedPreferences prefs) {
        String raw = prefs.getString("wx2", null);
        if (raw == null) return null;
        String[] v = raw.split(" ");
        int sky = describe(Integer.parseInt(v[1]));
        return prefs.getString("city", "") + "  \u00b7  " + v[0] + "\u00b0 " + (sky == 0 ? "" : c.getString(sky))
                + "  \u00b7  " + c.getString(R.string.wx_line, Integer.parseInt(v[2]), Integer.parseInt(v[3]));
    }

    static int describe(int code) {
        if (code == 0) return R.string.wx_clear;
        if (code == 1) return R.string.wx_mostly_clear;
        if (code == 2) return R.string.wx_partly;
        if (code == 3) return R.string.wx_overcast;
        if (code == 45 || code == 48) return R.string.wx_fog;
        if (code >= 51 && code <= 57) return R.string.wx_drizzle;
        if (code >= 61 && code <= 67) return R.string.wx_rain;
        if (code >= 71 && code <= 77) return R.string.wx_snow;
        if (code >= 80 && code <= 82) return R.string.wx_showers;
        if (code == 85 || code == 86) return R.string.wx_snow_showers;
        if (code >= 95) return R.string.wx_storm;
        return 0;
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
}
