package tv.calme.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/** Menu d'une appli (appui long ou touche Menu) : deplacer, renommer, icone, masquer, desinstaller, infos. */
final class AppMenu {

    interface Host {
        /** Demarre le deplacement de la tuile sur l'accueil. */
        void startMove(Apps.App app);

        /** Quelque chose a change : recharger la liste. */
        void changed();
    }

    static void show(final Activity a, final Ui ui, final Apps.App app, final boolean onHome, final Host host) {
        LinearLayout col = ui.column();
        final Dialog[] box = new Dialog[1];

        // En-tete : icone, nom, identifiant.
        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(ui.px(18), ui.px(10), ui.px(18), ui.px(24));
        head.addView(thumb(a, ui, app.tile, 104));
        LinearLayout names = ui.column();
        TextView name = ui.text(app.label, 34, Ui.TEXT);
        name.setTypeface(Ui.light());
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        names.addView(name);
        String sub = app.special ? a.getString(R.string.calme_tile) : app.key;
        if (!app.label.equals(app.original)) sub = app.original + "  \u00b7  " + sub;
        TextView id = ui.text(sub, 20, Ui.FAINT);
        id.setSingleLine(true);
        id.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        id.setPadding(0, ui.px(8), 0, 0);
        names.addView(id);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, -2, 1);
        nlp.leftMargin = ui.px(26);
        head.addView(names, nlp);
        col.addView(head);

        if (onHome) {
            col.addView(ui.row(a.getString(R.string.move), "\u2190 \u2192", ui.glyph(Ui.G_MOVE, Ui.TEXT), Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    box[0].dismiss();
                    host.startMove(app);
                }
            }));
        }
        col.addView(ui.row(a.getString(R.string.rename), null, ui.glyph(Ui.G_EDIT, Ui.TEXT), Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                box[0].dismiss();
                rename(a, ui, app, host);
            }
        }));
        col.addView(ui.row(a.getString(R.string.change_icon), null, ui.glyph(Ui.G_IMAGE, Ui.TEXT), Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                box[0].dismiss();
                chooseIcon(a, ui, app, host);
            }
        }));
        final boolean shown = app.shown;
        col.addView(ui.row(shown ? a.getString(R.string.hide_home) : a.getString(R.string.show_home), null,
                ui.glyph(shown ? Ui.G_HIDE : Ui.G_SHOW, Ui.TEXT), Ui.TEXT, new Runnable() {
                    @Override
                    public void run() {
                        box[0].dismiss();
                        Apps.setShown(a, app, !shown);
                        if (shown && onHome) {
                            Toast.makeText(a, Apps.CALME.equals(app.key) ? a.getString(R.string.settings_hidden)
                                        : a.getString(R.string.app_hidden, app.label),
                                    Toast.LENGTH_LONG).show();
                        }
                        host.changed();
                    }
                }));
        if (!app.special) {
            col.addView(ui.row(a.getString(R.string.app_info), null, ui.glyph(Ui.G_INFO, Ui.TEXT), Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    box[0].dismiss();
                    try {
                        a.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + app.key)));
                    } catch (Throwable t) {
                        Toast.makeText(a, a.getString(R.string.unavailable), Toast.LENGTH_LONG).show();
                    }
                }
            }));
            if (!app.system) {
                col.addView(ui.row(a.getString(R.string.uninstall), null, ui.glyph(Ui.G_TRASH, Ui.DANGER), Ui.DANGER, new Runnable() {
                    @Override
                    public void run() {
                        box[0].dismiss();
                        try {
                            a.startActivity(new Intent(Intent.ACTION_UNINSTALL_PACKAGE,
                                    Uri.parse("package:" + app.key)));
                        } catch (Throwable t) {
                            Toast.makeText(a, a.getString(R.string.unavailable), Toast.LENGTH_LONG).show();
                        }
                    }
                }));
            }
        }

        box[0] = ui.card(a, col, 760);
        box[0].show();
        if (col.getChildCount() > 1) col.getChildAt(1).requestFocus();
    }

    static void rename(final Activity a, Ui ui, final Apps.App app, final Host host) {
        ui.prompt(a, a.getString(R.string.rename_app, app.original), app.label, a.getString(R.string.name_reset), new Ui.TextResult() {
            @Override
            public void done(String value) {
                SharedPreferences.Editor ed = Apps.prefs(a).edit();
                if (value == null || value.length() == 0 || value.equals(app.original)) ed.remove("name:" + app.key);
                else ed.putString("name:" + app.key, value);
                ed.apply();
                host.changed();
            }
        });
    }

    static void chooseIcon(final Activity a, final Ui ui, final Apps.App app, final Host host) {
        final List<String> files = Apps.images(a, "icons");
        LinearLayout col = ui.column();
        TextView t = ui.text(a.getString(R.string.icon_of, app.label), 32, Ui.TEXT);
        t.setTypeface(Ui.light());
        t.setPadding(ui.px(26), ui.px(14), ui.px(26), ui.px(18));
        col.addView(t);
        final Dialog[] box = new Dialog[1];
        col.addView(ui.row(a.getString(R.string.icon_original), null, null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                box[0].dismiss();
                Apps.prefs(a).edit().putString("icon:" + app.key, "").apply();
                host.changed();
            }
        }));
        col.addView(ui.row(a.getString(R.string.browse), a.getString(R.string.browse_sub),
                ui.glyph(Ui.G_FOLDER, Ui.TEXT), Ui.TEXT, new Runnable() {
                    @Override
                    public void run() {
                        box[0].dismiss();
                        FileBrowser.open(a, ui, new FileBrowser.Picked() {
                            @Override
                            public void done(String name) {
                                Apps.prefs(a).edit().putString("icon:" + app.key, name).apply();
                                host.changed();
                            }
                        });
                    }
                }));
        if (files.isEmpty()) {
            col.addView(ui.note(a.getString(R.string.no_images)));
        }
        File dir = Apps.dir(a, "icons");
        int size = ui.px(64);
        for (final String f : files) {
            Bitmap preview = Apps.makeCustomTile(new File(dir, f), size);
            col.addView(ui.row(f, null, preview, Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    box[0].dismiss();
                    Apps.prefs(a).edit().putString("icon:" + app.key, f).apply();
                    host.changed();
                }
            }));
        }
        box[0] = ui.card(a, col, 760);
        box[0].show();
    }

    static ImageView thumb(Activity a, final Ui ui, Bitmap tile, final int units) {
        ImageView iv = new ImageView(a);
        iv.setImageBitmap(tile);
        iv.setScaleType(ImageView.ScaleType.FIT_XY);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), ui.px(units * 0.2f));
            }
        });
        iv.setClipToOutline(true);
        iv.setLayoutParams(new LinearLayout.LayoutParams(ui.px(units), ui.px(units)));
        return iv;
    }
}
