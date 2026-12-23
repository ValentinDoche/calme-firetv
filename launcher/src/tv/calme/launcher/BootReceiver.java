package tv.calme.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Relance le masque de l'accueil Amazon au demarrage de la Stick. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        MaskService.sync(context);
    }
}
