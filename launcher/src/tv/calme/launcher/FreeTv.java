package tv.calme.launcher;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

/**
 * Free TV (OQEE) sur Fire OS 6 : une chaine lancee depuis sa page « Pour vous », qui joue deja un
 * apercu, a souvent le son sans l'image. Depuis le Guide TV, l'image est toujours la. Calme ouvre
 * donc l'application sur le guide, avec l'adresse qu'elle prevoit pour ca.
 */
final class FreeTv {

    static final String PKG = "net.oqee.androidtv.amazon";
    static final String GUIDE = "https://oq.ee/home/epg";

    /** L'ouverture sur le guide pour Free TV, sinon l'ouverture normale de l'appli. */
    static Intent intent(Context c, Intent normal) {
        if (normal.getComponent() == null || !PKG.equals(normal.getComponent().getPackageName())) return normal;
        Intent guide = new Intent(Intent.ACTION_VIEW, Uri.parse(GUIDE))
                .setPackage(PKG)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return guide.resolveActivity(c.getPackageManager()) != null ? guide : normal;
    }
}
