package tv.calme.launcher;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Explorateur d'images : stockage de la Fire TV et cles USB. L'image choisie est copiee dans Calme. */
final class FileBrowser {

    interface Picked {
        /** Nom du fichier copie dans le dossier icons de Calme. */
        void done(String name);
    }

    static final int REQUEST = 7;
    static final int MAX_IMAGES = 300;
    /** Ouverture en attente de la reponse a la demande d'autorisation. */
    static Runnable pending;

    final Activity a;
    final Ui ui;
    final Picked picked;
    final Handler h = new Handler(Looper.getMainLooper());
    final LinearLayout col;
    final Dialog box;
    final List<File> roots;
    /** Dossier affiche, null pour la liste des stockages. */
    File current;
    /** Change a chaque dossier : arrete le chargement des apercus du precedent. */
    volatile int page;

    static void open(final Activity a, final Ui ui, final Picked picked) {
        Runnable go = new Runnable() {
            @Override
            public void run() {
                new FileBrowser(a, ui, picked);
            }
        };
        if (Build.VERSION.SDK_INT < 23 || a.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            go.run();
            return;
        }
        pending = go;
        a.requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, REQUEST);
    }

    /** A appeler depuis onRequestPermissionsResult. */
    static void onPermission(Activity a, int request, int[] results) {
        if (request != REQUEST) return;
        Runnable go = pending;
        pending = null;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            if (go != null) go.run();
        } else {
            Toast.makeText(a, a.getString(R.string.storage_denied), Toast.LENGTH_LONG).show();
        }
    }

    FileBrowser(Activity a, Ui ui, Picked picked) {
        this.a = a;
        this.ui = ui;
        this.picked = picked;
        roots = roots();
        col = ui.column();
        box = ui.card(a, col, 900);
        box.setOnKeyListener(new DialogInterface.OnKeyListener() {
            @Override
            public boolean onKey(DialogInterface d, int keyCode, KeyEvent e) {
                if (keyCode != KeyEvent.KEYCODE_BACK || atTop()) return false;
                if (e.getAction() == KeyEvent.ACTION_UP) up();
                return true;
            }
        });
        box.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                page++;
            }
        });
        show(roots.size() == 1 ? roots.get(0) : null, null);
        box.show();
    }

    /** Stockage interne, puis volumes amovibles lisibles. */
    List<File> roots() {
        List<File> list = new ArrayList<File>();
        list.add(Environment.getExternalStorageDirectory());
        List<File> others = new ArrayList<File>();
        for (File f : a.getExternalFilesDirs(null)) {
            // .../Android/data/tv.calme.launcher/files : la racine est quatre niveaux au-dessus.
            for (int i = 0; i < 4 && f != null; i++) f = f.getParentFile();
            if (f != null) others.add(f);
        }
        File[] volumes = new File("/storage").listFiles();
        if (volumes != null) Collections.addAll(others, volumes);
        for (File f : others) {
            String n = f.getName();
            if (n.equals("emulated") || n.equals("self") || n.startsWith("sdcard")) continue;
            if (f.getPath().startsWith("/storage/emulated") || list.contains(f)) continue;
            if (f.list() != null) list.add(f);
        }
        return list;
    }

    boolean atTop() {
        return current == null || (roots.size() == 1 && roots.contains(current));
    }

    void up() {
        File from = current;
        show(roots.contains(from) ? null : from.getParentFile(), from);
    }

    String title(File dir) {
        if (dir == null) return a.getString(R.string.storage);
        int i = roots.indexOf(dir);
        if (i < 0) return dir.getName();
        return a.getString(i == 0 ? R.string.storage_internal : R.string.storage_usb);
    }

    /** Affiche un dossier. from : dossier quitte, qui garde le focus quand on remonte. */
    void show(final File dir, File from) {
        current = dir;
        final int mine = ++page;
        col.removeAllViews();
        TextView t = ui.text(title(dir), 32, Ui.TEXT);
        t.setTypeface(Ui.light());
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        t.setPadding(ui.px(26), ui.px(14), ui.px(26), ui.px(18));
        col.addView(t);

        View focus = null;
        List<File> dirs = new ArrayList<File>();
        final List<File> images = new ArrayList<File>();
        if (dir == null) {
            dirs.addAll(roots);
        } else {
            if (!atTop()) {
                col.addView(ui.row(a.getString(R.string.folder_up), null, ui.glyph(Ui.G_UP, Ui.DIM), Ui.DIM, new Runnable() {
                    @Override
                    public void run() {
                        up();
                    }
                }));
            }
            File[] all = dir.listFiles();
            if (all != null) {
                for (File f : all) {
                    if (f.getName().startsWith(".")) continue;
                    if (f.isDirectory()) dirs.add(f);
                    else if (Apps.isImage(f.getName())) images.add(f);
                }
            }
            Comparator<File> byName = new Comparator<File>() {
                @Override
                public int compare(File x, File y) {
                    return x.getName().compareToIgnoreCase(y.getName());
                }
            };
            Collections.sort(dirs, byName);
            Collections.sort(images, byName);
        }

        for (final File d : dirs) {
            Ui.Row r = ui.row(title(d), null, ui.glyph(Ui.G_FOLDER, Ui.TEXT), Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    show(d, null);
                }
            });
            col.addView(r);
            if (d.equals(from)) focus = r;
        }

        final int size = ui.px(64);
        Bitmap blank = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        final List<Ui.Row> rows = new ArrayList<Ui.Row>();
        for (final File f : images) {
            if (rows.size() == MAX_IMAGES) break;
            Ui.Row r = ui.row(f.getName(), null, blank, Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    pick(f);
                }
            });
            col.addView(r);
            rows.add(r);
        }
        if (dir != null && images.isEmpty() && dirs.isEmpty()) col.addView(ui.note(a.getString(R.string.folder_empty)));
        if (images.size() > MAX_IMAGES) col.addView(ui.note(a.getString(R.string.folder_limit, MAX_IMAGES)));

        for (int i = 1; focus == null && i < col.getChildCount(); i++) {
            if (col.getChildAt(i).isFocusable()) focus = col.getChildAt(i);
        }
        if (focus != null) focus.requestFocus();

        if (rows.isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                for (int i = 0; i < rows.size() && page == mine; i++) {
                    final Bitmap b = Apps.makeCustomTile(images.get(i), size);
                    final Ui.Row r = rows.get(i);
                    if (b == null) continue;
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            r.image.setImageBitmap(b);
                        }
                    });
                }
            }
        }).start();
    }

    void pick(final File f) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String name = null;
                try {
                    if (Apps.makeCustomTile(f, 64) != null) name = copy(f);
                } catch (IOException ignored) {
                }
                final String result = name;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (result == null) {
                            Toast.makeText(a, a.getString(R.string.image_bad), Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!box.isShowing()) return;
                        box.dismiss();
                        picked.done(result);
                    }
                });
            }
        }).start();
    }

    /** Copie l'image dans le dossier icons, sans ecraser une autre image du meme nom. */
    String copy(File f) throws IOException {
        File dir = Apps.dir(a, "icons");
        if (dir == null) throw new IOException("stockage absent");
        if (f.getParentFile().getCanonicalPath().equals(dir.getCanonicalPath())) return f.getName();
        String name = f.getName();
        int dot = name.lastIndexOf('.');
        File out = new File(dir, name);
        for (int i = 2; out.exists() && !same(f, out); i++) {
            out = new File(dir, name.substring(0, dot) + "-" + i + name.substring(dot));
        }
        if (out.exists()) return out.getName();
        InputStream in = new FileInputStream(f);
        try {
            OutputStream os = new FileOutputStream(out);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                os.close();
            }
        } catch (IOException e) {
            out.delete();
            throw e;
        } finally {
            in.close();
        }
        return out.getName();
    }

    static boolean same(File x, File y) throws IOException {
        if (x.length() != y.length()) return false;
        InputStream i = new java.io.BufferedInputStream(new FileInputStream(x), 65536);
        InputStream j = new java.io.BufferedInputStream(new FileInputStream(y), 65536);
        try {
            int b;
            while ((b = i.read()) >= 0) if (b != j.read()) return false;
            return true;
        } finally {
            i.close();
            j.close();
        }
    }
}
