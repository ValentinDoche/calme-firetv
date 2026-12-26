package tv.calme.launcher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;

/**
 * Free TV (OQEE) sur Fire OS 6 : une chaine lancee depuis sa page « Pour vous », qui joue deja un
 * apercu, a souvent le son sans l'image. Depuis le Guide TV, l'image est toujours la. Calme ouvre
 * donc l'application sur le guide, avec l'adresse qu'elle prevoit pour ca.
 */
final class FreeTv {

    static final String PKG = "net.oqee.androidtv.amazon";
    static final String GUIDE = "https://oq.ee/home/epg";

    /**
     * Ligne du journal « events » : le lecteur se ferme et decouvre la page principale de Free TV.
     * C'est normal pour une chaine lancee dans Free TV, pas pour une chaine lancee depuis l'appli TV :
     * si Free TV etait deja ouvert, il s'intercale entre le lecteur et la liste des chaines.
     */
    static final String WRONG_RETURN = "RealMainActivity,finishActivity";
    /** Vrai si la derniere ouverture de Free TV vient de l'appli TV. */
    static volatile boolean fromChannels;
    /** Vrai apres un retour corrige : Free TV est reste ouvert sous la liste des chaines. */
    static volatile boolean underChannels;

    /** @param line « START u0 {... cmp=net.oqee...} from uid N ». */
    static void started(Context c, String line) {
        int at = line.lastIndexOf("from uid ");
        if (at < 0) return;
        String uid = line.substring(at + 9).split(" ")[0];
        // Free TV ouvre ensuite son lecteur lui-meme : cela ne change pas d'ou vient la demande.
        if (uid.equals(uid(c, PKG))) return;
        fromChannels = uid.equals(uid(c, Tailscale.CHANNELS));
        underChannels = false;
    }

    static String uid(Context c, String pkg) {
        try {
            return String.valueOf(c.getPackageManager().getApplicationInfo(pkg, 0).uid);
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /**
     * Retour a montre la page principale de Free TV : ramene la liste des chaines. Un Retour de plus,
     * depuis la liste, retombe sur Free TV : ramene alors l'accueil.
     */
    static void fixReturn(Context c) {
        if (!fromChannels && !underChannels) return;
        boolean list = fromChannels;
        fromChannels = false;
        underChannels = list;
        Log.i("Calme", "Free TV : retour vers " + (list ? "TV" : "l'accueil"));
        try {
            String pkg = list ? Tailscale.CHANNELS : c.getPackageName();
            c.startActivity(new Intent(Intent.ACTION_MAIN)
                    .setClassName(pkg, pkg + ".MainActivity")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException e) {
            Log.w("Calme", "retour impossible : " + e);
        }
    }

    /** L'ouverture sur le guide pour Free TV, sinon l'ouverture normale de l'appli. */
    static Intent intent(Context c, Intent normal) {
        if (normal.getComponent() == null || !PKG.equals(normal.getComponent().getPackageName())) return normal;
        Intent guide = new Intent(Intent.ACTION_VIEW, Uri.parse(GUIDE))
                .setPackage(PKG)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return guide.resolveActivity(c.getPackageManager()) != null ? guide : normal;
    }
}
