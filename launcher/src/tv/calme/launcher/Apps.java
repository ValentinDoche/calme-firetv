package tv.calme.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.text.TextUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Liste des applis, etat affiche ou masque, noms et icones personnalises, dessin des tuiles. */
final class Apps {
    static final String FIRE = "#parametres";
    static final String CALME = "#reglages";
    static final int GLASS = 0xD91A2433;

    static class App {
        String key;
        String label;
        String original;
        boolean leanback;
        boolean system;
        boolean special;
        boolean shown;
        Intent intent;
        Bitmap tile;
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("calme", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ liste

    /** Toutes les applis lancables, plus les deux tuiles internes, par ordre alphabetique. */
    static List<App> all(Context ctx, int size) {
        SharedPreferences prefs = prefs(ctx);
        PackageManager pm = ctx.getPackageManager();
        Set<String> hidden = prefs.getStringSet("hidden", new HashSet<String>());
        Set<String> extra = prefs.getStringSet("extra", new HashSet<String>());
        Set<String> seen = new HashSet<String>();
        List<App> list = new ArrayList<App>();

        String[] categories = {Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER};
        for (int ci = 0; ci < categories.length; ci++) {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(categories[ci]);
            for (ResolveInfo ri : pm.queryIntentActivities(q, 0)) {
                ActivityInfo ai = ri.activityInfo;
                if (ai == null || ai.packageName.equals(ctx.getPackageName())) continue;
                if (!seen.add(ai.packageName)) continue;
                App a = new App();
                a.key = ai.packageName;
                a.original = String.valueOf(ri.loadLabel(pm));
                a.label = a.original;
                a.leanback = ci == 0;
                a.system = (ai.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
                a.shown = a.leanback ? !hidden.contains(a.key) : extra.contains(a.key);
                a.intent = new Intent(Intent.ACTION_MAIN).addCategory(categories[ci])
                        .setClassName(ai.packageName, ai.name)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                Drawable d = null;
                try {
                    if (ai.getIconResource() != 0) {
                        d = sharpIcon(pm, ai);
                        if (d == null) d = ai.loadIcon(pm);
                    }
                    if (d == null) d = ai.loadBanner(pm);
                    if (d == null) d = ai.applicationInfo.loadBanner(pm);
                    if (d == null) d = ai.loadIcon(pm);
                } catch (Throwable ignored) {
                }
                a.tile = makeTile(d, size);
                applyOverrides(ctx, prefs, a, size);
                list.add(a);
            }
        }

        App fire = new App();
        fire.key = FIRE;
        fire.original = ctx.getString(R.string.tile_fire);
        fire.label = fire.original;
        fire.special = true;
        fire.shown = !hidden.contains(FIRE);
        fire.tile = makeGlyphTile(size, 0);
        fire.intent = new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        applyOverrides(ctx, prefs, fire, size);
        list.add(fire);

        // Seulement quand une tele TCL a ete trouvee dans les reglages.
        if (Tuner.ip(ctx).length() > 0) {
            App tuner = new App();
            tuner.key = Tuner.KEY;
            tuner.original = ctx.getString(R.string.tuner);
            tuner.label = tuner.original;
            tuner.special = true;
            tuner.shown = !hidden.contains(Tuner.KEY);
            tuner.tile = makeGlyphTile(size, 2);
            applyOverrides(ctx, prefs, tuner, size);
            list.add(tuner);
        }

        App calme = new App();
        calme.key = CALME;
        calme.original = ctx.getString(R.string.settings);
        calme.label = calme.original;
        calme.special = true;
        // Masquee, elle s'ouvre encore : touche Menu maintenue 3 secondes sur l'accueil.
        calme.shown = !hidden.contains(CALME);
        calme.tile = makeGlyphTile(size, 1);
        calme.intent = new Intent(ctx, SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        applyOverrides(ctx, prefs, calme, size);
        list.add(calme);

        Collections.sort(list, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                if (a.special != b.special) return a.special ? 1 : -1;
                if (a.special) return a.key.compareTo(b.key);
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return list;
    }

    /** Applis de l'ecran d'accueil, dans l'ordre choisi. */
    static List<App> home(Context ctx, int size) {
        List<App> list = new ArrayList<App>();
        for (App a : all(ctx, size)) if (a.shown) list.add(a);
        final List<String> order = Arrays.asList(TextUtils.split(prefs(ctx).getString("order", ""), "\n"));
        final List<App> alpha = new ArrayList<App>(list);
        Collections.sort(list, new Comparator<App>() {
            @Override
            public int compare(App a, App b) {
                int ia = order.indexOf(a.key), ib = order.indexOf(b.key);
                if (ia >= 0 && ib >= 0) return ia - ib;
                if (ia >= 0) return -1;
                if (ib >= 0) return 1;
                return alpha.indexOf(a) - alpha.indexOf(b);
            }
        });
        return list;
    }

    static void setShown(Context ctx, App a, boolean shown) {
        SharedPreferences prefs = prefs(ctx);
        String pref = (a.leanback || a.special) ? "hidden" : "extra";
        Set<String> set = new HashSet<String>(prefs.getStringSet(pref, new HashSet<String>()));
        boolean inSet = "hidden".equals(pref) ? !shown : shown;
        if (inSet) set.add(a.key);
        else set.remove(a.key);
        prefs.edit().putStringSet(pref, set).apply();
        a.shown = shown;
    }

    // ------------------------------------------------------------------ noms et icones personnalises

    /** Dossier des icones personnalisees : /sdcard/Android/data/tv.calme.launcher/files/icons */
    static File dir(Context ctx, String name) {
        File base = ctx.getExternalFilesDir(null);
        if (base == null) return null;
        File dir = new File(base, name);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    static boolean isImage(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp");
    }

    static List<String> images(Context ctx, String dirName) {
        List<String> files = new ArrayList<String>();
        File dir = dir(ctx, dirName);
        if (dir != null && dir.list() != null) {
            for (String n : dir.list()) if (isImage(n)) files.add(n);
        }
        Collections.sort(files, String.CASE_INSENSITIVE_ORDER);
        return files;
    }

    /** Icone choisie dans le menu, sinon fichier nomme comme le paquet de l'appli. */
    static File customIconFile(Context ctx, SharedPreferences prefs, String key) {
        File dir = dir(ctx, "icons");
        if (dir == null) return null;
        String chosen = prefs.getString("icon:" + key, null);
        if (chosen != null) {
            if (chosen.length() == 0) return null;
            File f = new File(dir, chosen);
            return f.exists() ? f : null;
        }
        for (String ext : new String[]{".png", ".jpg", ".jpeg", ".webp"}) {
            File f = new File(dir, key + ext);
            if (f.exists()) return f;
        }
        return null;
    }

    static void applyOverrides(Context ctx, SharedPreferences prefs, App a, int size) {
        String name = prefs.getString("name:" + a.key, null);
        if (name != null && name.length() > 0) a.label = name;
        File f = customIconFile(ctx, prefs, a.key);
        if (f != null) {
            Bitmap custom = makeCustomTile(f, size);
            if (custom != null) a.tile = custom;
        }
    }

    // ------------------------------------------------------------------ dessin des tuiles

    /** Image personnalisee : recadree au centre pour remplir la tuile carree. */
    static Bitmap makeCustomTile(File f, int size) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= size) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap src = BitmapFactory.decodeFile(f.getPath(), o);
            if (src == null) return null;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            if (src.hasAlpha() && Color.alpha(src.getPixel(1, 1)) < 240) c.drawColor(GLASS);
            float scale = Math.max((float) size / src.getWidth(), (float) size / src.getHeight());
            float w = src.getWidth() * scale, h = src.getHeight() * scale;
            RectF dst = new RectF((size - w) / 2f, (size - h) / 2f, (size + w) / 2f, (size + h) / 2f);
            c.drawBitmap(src, null, dst, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Icone dans la plus grande definition fournie par l'appli (le systeme prend celle de l'ecran). */
    static Drawable sharpIcon(PackageManager pm, ActivityInfo ai) {
        try {
            return pm.getResourcesForApplication(ai.applicationInfo)
                    .getDrawableForDensity(ai.getIconResource(), 640, null);
        } catch (Throwable t) {
            return null;
        }
    }

    /** Dessine l'icone d'une appli dans une tuile carree. */
    static Bitmap makeTile(Drawable d, int size) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        if (d == null) {
            c.drawColor(GLASS);
            return out;
        }
        int iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight();
        if (iw <= 0 || ih <= 0) {
            iw = size;
            ih = size;
        }
        float ratio = (float) iw / ih;
        if (ratio > 1.25f) {
            // Banniere large : ajustee en largeur, bandes de la couleur du bord.
            int h = Math.max(1, Math.round(size / ratio));
            Bitmap tmp = Bitmap.createBitmap(size, h, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, size, h);
            d.draw(new Canvas(tmp));
            int edge = tmp.getPixel(Math.min(3, size - 1), Math.min(3, h - 1));
            c.drawColor(Color.alpha(edge) > 200 ? edge : GLASS);
            c.drawBitmap(tmp, 0, (size - h) / 2f, null);
            return out;
        }
        Bitmap tmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, size, size);
        d.draw(new Canvas(tmp));
        int m = Math.max(2, size / 40), far = size - 1 - m, mid = size / 2;
        int[][] probes = {{m, m}, {far, m}, {m, far}, {far, far}, {mid, m}, {mid, far}, {m, mid}, {far, mid}};
        boolean opaque = true;
        for (int[] p : probes) {
            if (Color.alpha(tmp.getPixel(p[0], p[1])) < 240) {
                opaque = false;
                break;
            }
        }
        if (opaque) {
            c.drawBitmap(tmp, 0, 0, null);
        } else {
            // Icone a fond transparent : pas de boite. On retire ses marges vides et elle
            // occupe toute la tuile, avec sa propre forme.
            int[] px = new int[size * size];
            tmp.getPixels(px, 0, size, 0, 0, size, size);
            int l = size, t = size, r = -1, b = -1;
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    if ((px[y * size + x] >>> 24) > 200) { // ignore les ombres portees
                        if (x < l) l = x;
                        if (x > r) r = x;
                        if (y < t) t = y;
                        if (y > b) b = y;
                    }
                }
            }
            if (r < l || b < t) {
                c.drawBitmap(tmp, 0, 0, null);
                return out;
            }
            float w = r - l + 1, h = b - t + 1;
            // Icone presque carree et pleine : elle couvre toute la tuile et deborde un peu,
            // pour que son bord adouci passe sous le contour. Sinon elle est ajustee entiere.
            int ix = Math.round(w / 16), iy = Math.round(h / 16);
            boolean full = Math.max(w, h) / Math.min(w, h) < 1.12f
                    && Color.alpha(px[(t + iy) * size + l + ix]) >= 200
                    && Color.alpha(px[(t + iy) * size + r - ix]) >= 200
                    && Color.alpha(px[(b - iy) * size + l + ix]) >= 200
                    && Color.alpha(px[(b - iy) * size + r - ix]) >= 200;
            float k = full ? size / Math.min(w, h) * 1.03f : size / Math.max(w, h);
            c.translate(size / 2f - (l + w / 2f) * k, size / 2f - (t + h / 2f) * k);
            c.scale(k, k);
            d.setBounds(0, 0, size, size);
            d.draw(c);
        }
        return out;
    }

    /** Vrai si la tuile a des zones transparentes (icone avec sa propre forme). */
    static boolean isShaped(Bitmap tile) {
        // Sondes un peu en retrait du bord : une ombre douce ou un coin arrondi ne compte pas.
        int s = tile.getWidth(), m = Math.max(2, s / 16), far = s - 1 - m, mid = s / 2;
        int[][] probes = {{mid, m}, {mid, far}, {m, mid}, {far, mid}, {m, m}, {far, m}, {m, far}, {far, far}};
        int clear = 0;
        for (int[] p : probes) if (Color.alpha(tile.getPixel(p[0], p[1])) < 128) clear++;
        return clear >= 2;
    }

    /** Silhouette blanche de la tuile, affichee derriere elle quand elle a le focus. */
    static Bitmap halo(Bitmap tile) {
        Bitmap out = Bitmap.createBitmap(tile.getWidth(), tile.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        Bitmap alpha = tile.extractAlpha();
        new Canvas(out).drawBitmap(alpha, 0, 0, p);
        alpha.recycle();
        return out;
    }

    /** Tuiles internes : 0 = parametres du systeme (curseurs), 1 = reglages du launcher (soleil), 2 = tuner (tele). */
    static Bitmap makeGlyphTile(int size, int kind) {
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(GLASS);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.WHITE);
        p.setStrokeWidth(size * 0.045f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float s = size;
        if (kind == 0) {
            float[] ys = {0.34f, 0.50f, 0.66f};
            float[] knobs = {0.62f, 0.40f, 0.56f};
            for (int i = 0; i < 3; i++) {
                p.setStyle(Paint.Style.STROKE);
                c.drawLine(s * 0.28f, s * ys[i], s * 0.72f, s * ys[i], p);
                p.setStyle(Paint.Style.FILL);
                p.setColor(0xFF1A2433);
                c.drawCircle(s * knobs[i], s * ys[i], s * 0.075f, p);
                p.setColor(Color.WHITE);
                p.setStyle(Paint.Style.STROKE);
                c.drawCircle(s * knobs[i], s * ys[i], s * 0.055f, p);
            }
        } else if (kind == 2) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeJoin(Paint.Join.ROUND);
            c.drawRoundRect(new RectF(s * 0.26f, s * 0.40f, s * 0.74f, s * 0.72f), s * 0.05f, s * 0.05f, p);
            c.drawLine(s * 0.50f, s * 0.40f, s * 0.38f, s * 0.27f, p);
            c.drawLine(s * 0.50f, s * 0.40f, s * 0.62f, s * 0.27f, p);
        } else {
            p.setStyle(Paint.Style.STROKE);
            c.drawCircle(s / 2, s / 2, s * 0.13f, p);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI * 2 * i / 8;
                float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
                c.drawLine(s / 2 + cos * s * 0.22f, s / 2 + sin * s * 0.22f,
                        s / 2 + cos * s * 0.29f, s / 2 + sin * s * 0.29f, p);
            }
        }
        return out;
    }

    /** Copie de l'image avec des coins arrondis (rayon en part de la largeur). */
    static Bitmap rounded(Bitmap b, float ratio) {
        Bitmap out = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP,
                android.graphics.Shader.TileMode.CLAMP));
        float r = b.getWidth() * ratio;
        new android.graphics.Canvas(out).drawRoundRect(
                new android.graphics.RectF(0, 0, b.getWidth(), b.getHeight()), r, r, p);
        return out;
    }
}
