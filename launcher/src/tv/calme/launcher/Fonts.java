package tv.calme.launcher;

import android.content.Context;
import android.graphics.Typeface;

/** Police de l'interface : Roboto (celle de la Fire TV) ou une police livree dans assets/fonts. */
final class Fonts {
    static final String[] IDS = {"", "inter", "outfit", "montserrat", "quicksand", "spacegrotesk", "oswald",
            "comfortaa", "playfair"};
    static final String[] NAMES = {"Roboto", "Inter", "Outfit", "Montserrat", "Quicksand", "Space Grotesk", "Oswald",
            "Comfortaa", "Playfair Display"};

    static String loaded;
    /** Horloge, textes fins (date, meteo, titres), textes courants. */
    static Typeface clock, light, regular;

    static void use(Context c) {
        String id = Apps.prefs(c).getString("font", "");
        if (id.equals(loaded)) return;
        Typeface fine = load(c, id, "light"), normal = load(c, id, "regular");
        if (id.length() == 0 || fine == null || normal == null) {
            clock = Typeface.create("sans-serif-thin", Typeface.NORMAL);
            light = Typeface.create("sans-serif-light", Typeface.NORMAL);
            regular = Typeface.DEFAULT;
        } else {
            clock = fine;
            // Graisse 200 : trop maigre pour la date et la meteo vues du canape.
            boolean tooThin = id.equals("outfit") || id.equals("montserrat") || id.equals("oswald");
            light = tooThin ? normal : fine;
            regular = normal;
        }
        loaded = id;
    }

    static Typeface load(Context c, String id, String weight) {
        if (id.length() == 0) return Typeface.DEFAULT;
        try {
            return Typeface.createFromAsset(c.getAssets(), "fonts/" + id + "-" + weight + ".ttf");
        } catch (RuntimeException e) {
            return null;
        }
    }
}
