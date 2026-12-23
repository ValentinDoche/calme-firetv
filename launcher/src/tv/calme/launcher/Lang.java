package tv.calme.launcher;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.text.format.DateFormat;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Langue de l'interface : celle de la Fire TV par defaut, ou celle choisie dans les reglages. */
final class Lang {

    /** Langues traduites (res/values-xx). L'anglais sert de repli. */
    static final List<String> CODES = Arrays.asList("fr", "en", "es", "it", "de");
    static final String[] NAMES = {"Fran\u00e7ais", "English", "Espa\u00f1ol", "Italiano", "Deutsch"};

    static Locale locale(Context c) {
        String chosen = Apps.prefs(c).getString("lang", "");
        if (CODES.contains(chosen)) return new Locale(chosen);
        Locale system = Resources.getSystem().getConfiguration().locale;
        return CODES.contains(system.getLanguage()) ? system : Locale.ENGLISH;
    }

    /** Contexte dont les textes sont dans la langue voulue. A appeler dans attachBaseContext. */
    static Context wrap(Context base) {
        Locale l = locale(base);
        // TextClock ecrit les jours et les mois dans la langue par defaut du processus.
        Locale.setDefault(l);
        Configuration conf = new Configuration(base.getResources().getConfiguration());
        conf.setLocale(l);
        return base.createConfigurationContext(conf);
    }

    /** Format de date longue propre a la langue, annee sur quatre chiffres. */
    static String datePattern(Locale l) {
        return DateFormat.getBestDateTimePattern(l, "EEEEdMMMMyyyy").replaceAll("y+", "yyyy");
    }
}
