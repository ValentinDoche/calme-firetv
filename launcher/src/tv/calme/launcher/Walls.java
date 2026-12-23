package tv.calme.launcher;

/** Fonds d'ecran livres avec Calme (assets/wallpapers). Sources et liens : ATTRIBUTIONS.md. */
final class Walls {
    static final String DEFAULT = "@mountains";
    static final String[] IDS = {"mountains", "neon", "liquid", "ink", "earth", "moon", "stars", "galaxy"};
    static final int[] NAMES = {R.string.wall_mountains, R.string.wall_neon, R.string.wall_liquid, R.string.wall_ink,
            R.string.wall_earth, R.string.wall_moon, R.string.wall_stars, R.string.wall_galaxy};
    static final String[] AUTHORS = {"Patrick Fore", "kevin laminto", "Pawel Czerwinski", "Pawel Czerwinski",
            "Carl Wang", "Stephen Walker", "Dns Dgn", "Shot by Cerqueira"};

    /** Mention affichee sous le choix du fond, vide pour le degrade et les images personnelles. */
    static String credit(String choice) {
        for (int i = 0; i < IDS.length; i++) {
            if (choice.equals("@" + IDS[i])) return "by " + AUTHORS[i] + " \u00b7 Unsplash";
        }
        return "";
    }
}
