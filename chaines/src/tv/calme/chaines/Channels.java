package tv.calme.chaines;

/** Les chaines TNT gratuites, et les preferees placees en haut de la page. */
final class Channels {

    /**
     * Numero affiche, nom, identifiant Free TV.
     * Le lien oq.ee attend l'identifiant, pas le numero : « 3 » y designe une chaine pour adultes.
     * Identifiants releves le 24/12/2026 dans https://api.oqee.net/api/v6/service_plan
     */
    static final Object[][] ALL = {
            {1, "TF1", 536}, {2, "France 2", 270}, {3, "France 3", 271}, {4, "France 4", 412},
            {5, "France 5", 272}, {6, "M6", 537}, {7, "Arte", 273}, {8, "LCP", 294},
            {9, "W9", 409}, {10, "TMC", 517}, {11, "TFX", 410}, {12, "Gulli", 557},
            {13, "BFM TV", 429}, {14, "CNews", 559}, {15, "LCI", 107}, {16, "franceinfo", 124},
            {17, "CStar", 558}, {18, "T18", 1304}, {19, "Novo19", 1333}, {20, "TF1 Séries Films", 843},
            {21, "L'Équipe", 844}, {22, "6ter", 845}, {23, "RMC Story", 846}, {24, "RMC Découverte", 847},
            {25, "RMC Life", 848},
    };

    /** Numeros des chaines du haut de la page. */
    static final int[] FAVORITES = {1, 2, 3, 5, 6, 7, 9, 15};

    /** Position dans ALL de la chaine qui porte ce numero. */
    static int indexOf(int number) {
        for (int i = 0; i < ALL.length; i++) {
            if (number(i) == number) return i;
        }
        throw new IllegalArgumentException("chaine " + number);
    }

    static int number(int i) {
        return (Integer) ALL[i][0];
    }

    static String name(int i) {
        return (String) ALL[i][1];
    }

    static int id(int i) {
        return (Integer) ALL[i][2];
    }
}
