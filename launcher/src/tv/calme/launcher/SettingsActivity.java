package tv.calme.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/** Reglages : panneau a droite, l'accueil reste visible a gauche et change en direct. */
public class SettingsActivity extends Activity implements AppMenu.Host {

    static final int PAGE_MAIN = 0, PAGE_APPS = 1, PAGE_HOME = 2;

    SharedPreferences prefs;
    Ui ui;
    final Handler h = new Handler(Looper.getMainLooper());
    LinearLayout content;
    ScrollView scroll;
    TextView titleView, subtitleView;
    int page = PAGE_MAIN;
    String focusKey;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Apps.prefs(this);
        ui = new Ui(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0x00000000, 0x33000000, 0x99000000}));

        LinearLayout panel = ui.column();
        blurBg = new BlurBg(ui.px(36));
        panel.setBackground(blurBg);
        panelView = panel;
        panel.setPadding(ui.px(30), ui.px(46), ui.px(30), 0);

        titleView = ui.text("", 46, Ui.TEXT);
        titleView.setTypeface(Ui.light());
        titleView.setPadding(ui.px(26), 0, ui.px(26), 0);
        panel.addView(titleView);
        subtitleView = ui.text("", 21, Ui.FAINT);
        subtitleView.setPadding(ui.px(26), ui.px(10), ui.px(26), ui.px(8));
        panel.addView(subtitleView);

        scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, ui.px(40));
        content = ui.column();
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        root.addView(panel, new FrameLayout.LayoutParams(ui.px(780), -1, Gravity.END));
        setContentView(root);
        showMain();
        prefs.registerOnSharedPreferenceChangeListener(blurListener);
    }

    // ------------------------------------------------------------------ flou sous le panneau

    View panelView;
    BlurBg blurBg;
    boolean visible;

    final Runnable blurTick = new Runnable() {
        @Override
        public void run() {
            h.removeCallbacks(this);
            if (!visible) return;
            refreshBlur();
            h.postDelayed(this, 20000);
        }
    };

    final SharedPreferences.OnSharedPreferenceChangeListener blurListener =
            new SharedPreferences.OnSharedPreferenceChangeListener() {
                @Override
                public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
                    // Laisse l'accueil se redessiner (fond d'ecran, tuiles) avant de le recopier.
                    h.removeCallbacks(blurTick);
                    h.postDelayed(blurTick, 450);
                }
            };

    /** Recopie l'accueil en petit sous le panneau, puis le floute. */
    void refreshBlur() {
        View src = MainActivity.rootRef == null ? null : MainActivity.rootRef.get();
        if (src == null || src.getWidth() == 0 || panelView.getWidth() == 0) return;
        try {
            int s = 8;
            int w = src.getWidth() / s, hgt = src.getHeight() / s;
            Bitmap full = Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(full);
            c.drawColor(0xFF000000);
            c.scale(1f / s, 1f / s);
            src.draw(c);
            int left = Math.min(w - 1, panelView.getLeft() / s);
            int cw = Math.max(1, Math.min(w - left, panelView.getWidth() / s));
            int[] px = new int[cw * hgt];
            full.getPixels(px, 0, cw, left, 0, cw, hgt);
            full.recycle();
            for (int pass = 0; pass < 3; pass++) boxBlur(px, cw, hgt, 5);
            blurBg.set(Bitmap.createBitmap(px, cw, hgt, Bitmap.Config.ARGB_8888));
        } catch (Throwable ignored) {
        }
    }

    static void boxBlur(int[] px, int w, int hgt, int r) {
        int[] tmp = new int[px.length];
        for (int dir = 0; dir < 2; dir++) {
            int lines = dir == 0 ? hgt : w, len = dir == 0 ? w : hgt, step = dir == 0 ? 1 : w;
            int[] from = dir == 0 ? px : tmp, to = dir == 0 ? tmp : px;
            for (int l = 0; l < lines; l++) {
                int base = dir == 0 ? l * w : l;
                int sr = 0, sg = 0, sb = 0;
                for (int i = -r; i <= r; i++) {
                    int p = from[base + Math.max(0, Math.min(len - 1, i)) * step];
                    sr += (p >> 16) & 255;
                    sg += (p >> 8) & 255;
                    sb += p & 255;
                }
                int n = 2 * r + 1;
                for (int i = 0; i < len; i++) {
                    to[base + i * step] = 0xFF000000 | ((sr / n) << 16) | ((sg / n) << 8) | (sb / n);
                    int out = from[base + Math.max(0, i - r) * step];
                    int in = from[base + Math.min(len - 1, i + r + 1) * step];
                    sr += ((in >> 16) & 255) - ((out >> 16) & 255);
                    sg += ((in >> 8) & 255) - ((out >> 8) & 255);
                    sb += (in & 255) - (out & 255);
                }
            }
        }
    }

    /** Fond du panneau : image floutee de l'accueil, voile sombre, coins arrondis a gauche. */
    static class BlurBg extends Drawable {
        final float radius;
        final Paint image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final Matrix matrix = new Matrix();
        Bitmap bitmap;

        BlurBg(float radius) {
            this.radius = radius;
            tint.setColor(Ui.CARD);
        }

        void set(Bitmap b) {
            bitmap = b;
            image.setShader(new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            tint.setColor(0x8C101824);
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            RectF b = new RectF(getBounds());
            path.reset();
            path.addRoundRect(b, new float[]{radius, radius, 0, 0, 0, 0, radius, radius}, Path.Direction.CW);
            if (bitmap != null) {
                matrix.setScale(b.width() / bitmap.getWidth(), b.height() / bitmap.getHeight());
                matrix.postTranslate(b.left, b.top);
                image.getShader().setLocalMatrix(matrix);
                canvas.drawPath(path, image);
            }
            canvas.drawPath(path, tint);
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        visible = true;
        MaskService.homeShown();
        panelView.post(blurTick);
        if (page == PAGE_APPS) showApps();
    }

    @Override
    protected void onPause() {
        visible = false;
        h.removeCallbacks(blurTick);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(blurListener);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (page != PAGE_MAIN) showMain();
        else finish();
    }

    void begin(int newPage, String title, String subtitle) {
        page = newPage;
        titleView.setText(title);
        subtitleView.setText(subtitle);
        content.removeAllViews();
        scroll.scrollTo(0, 0);
    }

    void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ lignes a valeur

    /** Ligne dont OK ou Droite passe a la valeur suivante, Gauche a la precedente. */
    Ui.Row cycle(String title, final String[] names, final int start, final Choice choice) {
        final int[] index = {Math.max(0, start)};
        final Ui.Row[] row = new Ui.Row[1];
        final Runnable next = new Runnable() {
            @Override
            public void run() {
                index[0] = (index[0] + 1) % names.length;
                row[0].setValue(names[index[0]]);
                choice.pick(index[0]);
            }
        };
        row[0] = ui.row(title, names[index[0]], null, Ui.TEXT, next);
        row[0].setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent e) {
                if (keyCode != KeyEvent.KEYCODE_DPAD_LEFT && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT) return false;
                if (e.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) next.run();
                    else {
                        index[0] = (index[0] + names.length - 1) % names.length;
                        row[0].setValue(names[index[0]]);
                        choice.pick(index[0]);
                    }
                }
                return true;
            }
        });
        return row[0];
    }

    interface Choice {
        void pick(int index);
    }

    Ui.Row cycleInt(String title, final String pref, int def, String[] names, final int[] values) {
        int current = prefs.getInt(pref, def), start = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == current) start = i;
        return cycle(title, names, start, new Choice() {
            @Override
            public void pick(int index) {
                prefs.edit().putInt(pref, values[index]).apply();
            }
        });
    }

    Ui.Row toggle(String title, final String pref, boolean def, String on, String off) {
        return cycle(title, new String[]{on, off}, prefs.getBoolean(pref, def) ? 0 : 1, new Choice() {
            @Override
            public void pick(int index) {
                prefs.edit().putBoolean(pref, index == 0).apply();
            }
        });
    }

    // ------------------------------------------------------------------ page principale

    void showMain() {
        begin(PAGE_MAIN, "R\u00e9glages", "OK ou \u2190 \u2192 pour changer une valeur. L'accueil se met \u00e0 jour en direct.");

        content.addView(ui.header("Apparence"));
        final List<String> wallValues = new ArrayList<String>();
        final List<String> wallNames = new ArrayList<String>();
        wallValues.add("#none");
        wallNames.add("D\u00e9grad\u00e9 bleu");
        File base = getExternalFilesDir(null);
        if (base != null && (new File(base, "wallpaper.jpg").exists() || new File(base, "wallpaper.png").exists())) {
            wallValues.add("#legacy");
            wallNames.add("Image envoy\u00e9e");
        }
        for (String f : Apps.images(this, "wallpapers")) {
            wallValues.add(f);
            wallNames.add(f.replaceAll("\\.[A-Za-z]+$", ""));
        }
        String currentWall = prefs.getString("wallpaper", wallValues.contains("#legacy") ? "#legacy" : "#none");
        Ui.Row first = cycle("Fond d'\u00e9cran", wallNames.toArray(new String[0]), wallValues.indexOf(currentWall),
                new Choice() {
                    @Override
                    public void pick(int index) {
                        prefs.edit().putString("wallpaper", wallValues.get(index)).apply();
                    }
                });
        content.addView(first);
        content.addView(cycleInt("Assombrir le fond", "scrim", 1,
                new String[]{"L\u00e9ger", "Moyen", "Fort"}, new int[]{0, 1, 2}));
        content.addView(cycleInt("Position de l'horloge", "clockTop", 150,
                new String[]{"Tout en haut", "Haute", "Moyenne", "Centr\u00e9e"}, new int[]{70, 150, 270, 360}));
        content.addView(cycleInt("Taille de l'horloge", "clockSize", 176,
                new String[]{"Petite", "Normale", "Grande", "Tr\u00e8s grande"}, new int[]{130, 176, 230, 290}));
        content.addView(toggle("Format de l'heure", "clock24", true, "24 h", "12 h"));
        content.addView(toggle("Date", "showDate", true, "Affich\u00e9e", "Masqu\u00e9e"));
        content.addView(cycleInt("Taille des ic\u00f4nes", "tileSize", 132,
                new String[]{"Petites", "Normales", "Grandes"}, new int[]{108, 132, 160}));
        content.addView(toggle("Noms des applis", "showLabels", true, "Affich\u00e9s", "Masqu\u00e9s"));

        content.addView(ui.header("M\u00e9t\u00e9o"));
        final Ui.Row[] city = new Ui.Row[1];
        city[0] = ui.row("Ville", prefs.getString("city", "Non d\u00e9finie"), null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                askCity(city[0]);
            }
        });
        content.addView(city[0]);
        content.addView(toggle("Ligne m\u00e9t\u00e9o", "weatherOn", true, "Affich\u00e9e", "Masqu\u00e9e"));

        content.addView(ui.header("Applications"));
        content.addView(ui.row("G\u00e9rer les applis", "Afficher, masquer, d\u00e9sinstaller",
                null, Ui.TEXT, new Runnable() {
                    @Override
                    public void run() {
                        focusKey = null;
                        showApps();
                    }
                }));
        content.addView(ui.row("Ordre de l'accueil", "Remettre l'ordre alphab\u00e9tique", null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                prefs.edit().remove("order").apply();
                toast("Ordre alphab\u00e9tique r\u00e9tabli");
            }
        }));

        content.addView(ui.header("Bouton Home"));
        content.addView(toggle("Masquer l'accueil Amazon", "maskOn", true, "Oui", "Non"));

        content.addView(ui.header("Syst\u00e8me"));
        content.addView(ui.row("Param\u00e8tres Fire TV", null, null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Throwable t) {
                    toast("Indisponible");
                }
            }
        }));
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
        }
        content.addView(ui.row("Version", "Calme " + version, null, Ui.DIM, null));
        first.requestFocus();
    }

    void askCity(final Ui.Row row) {
        ui.prompt(this, "Ville pour la m\u00e9t\u00e9o", prefs.getString("city", ""), "Retirer la ville", new Ui.TextResult() {
            @Override
            public void done(final String value) {
                if (value == null || value.length() == 0) {
                    prefs.edit().remove("city").remove("lat").remove("lon").remove("wx").remove("wxTime").apply();
                    row.setValue("Non d\u00e9finie");
                    return;
                }
                row.setValue("Recherche\u2026");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = Net.setCity(prefs, value);
                        if (ok) Net.fetchWeather(prefs);
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                row.setValue(prefs.getString("city", "Non d\u00e9finie"));
                                if (!ok) toast("Ville introuvable : " + value);
                            }
                        });
                    }
                }).start();
            }
        });
    }

    // ------------------------------------------------------------------ page Applications

    void showApps() {
        begin(PAGE_APPS, "Applications", "OK : afficher ou masquer. Appui long : renommer, ic\u00f4ne, d\u00e9sinstaller.");
        content.addView(ui.note("Chargement\u2026"));
        final int size = ui.px(60);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Apps.App> all = Apps.all(SettingsActivity.this, size);
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        if (page == PAGE_APPS) fillApps(all);
                    }
                });
            }
        }).start();
    }

    void fillApps(List<Apps.App> all) {
        content.removeAllViews();
        int shown = 0;
        for (Apps.App a : all) if (a.shown) shown++;
        subtitleView.setText(shown + " sur l'accueil, " + all.size() + " au total. OK : afficher ou masquer. "
                + "Appui long : autres actions.");
        View toFocus = null;
        boolean[] passes = {true, false};
        for (boolean pass : passes) {
            boolean headerDone = false;
            for (final Apps.App a : all) {
                if (a.shown != pass) continue;
                if (!headerDone) {
                    content.addView(ui.header(pass ? "Sur l'accueil" : "Masqu\u00e9es"));
                    headerDone = true;
                }
                final Ui.Row row = ui.row(a.label, a.shown ? "Affich\u00e9e" : "Masqu\u00e9e", a.tile,
                        a.shown ? Ui.TEXT : Ui.DIM, new Runnable() {
                            @Override
                            public void run() {
                                if (Apps.CALME.equals(a.key)) {
                                    toast("Cette tuile reste toujours visible.");
                                    return;
                                }
                                focusKey = a.key;
                                Apps.setShown(SettingsActivity.this, a, !a.shown);
                                showApps();
                            }
                        });
                row.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        focusKey = a.key;
                        AppMenu.show(SettingsActivity.this, ui, a, false, SettingsActivity.this);
                        return true;
                    }
                });
                row.setOnKeyListener(new View.OnKeyListener() {
                    @Override
                    public boolean onKey(View v, int keyCode, KeyEvent e) {
                        if (keyCode != KeyEvent.KEYCODE_MENU) return false;
                        if (e.getAction() == KeyEvent.ACTION_UP) {
                            focusKey = a.key;
                            AppMenu.show(SettingsActivity.this, ui, a, false, SettingsActivity.this);
                        }
                        return true;
                    }
                });
                content.addView(row);
                if (a.key.equals(focusKey)) toFocus = row;
            }
        }
        if (toFocus == null && content.getChildCount() > 1) toFocus = content.getChildAt(1);
        if (toFocus != null) toFocus.requestFocus();
    }

    @Override
    public void startMove(Apps.App app) {
    }

    @Override
    public void changed() {
        if (page == PAGE_APPS) showApps();
    }
}
