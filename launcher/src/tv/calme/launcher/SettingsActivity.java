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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Reglages : panneau a droite, l'accueil reste visible a gauche et change en direct. */
public class SettingsActivity extends Activity implements AppMenu.Host {

    static final int PAGE_MAIN = 0, PAGE_APPS = 1;

    SharedPreferences prefs;
    Ui ui;
    final Handler h = new Handler(Looper.getMainLooper());
    LinearLayout content;
    ScrollView scroll;
    TextView titleView, subtitleView;
    int page = PAGE_MAIN;
    String focusKey;

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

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
        h.postDelayed(blurTick, 1500);
        if (page == PAGE_APPS) showApps();
    }

    @Override
    protected void onPause() {
        visible = false;
        h.removeCallbacks(blurTick);
        super.onPause();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        FileBrowser.onPermission(this, request, results);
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
        begin(PAGE_MAIN, getString(R.string.settings), getString(R.string.settings_hint));

        content.addView(ui.header(getString(R.string.appearance)));
        final List<String> wallValues = new ArrayList<String>();
        final List<String> wallNames = new ArrayList<String>();
        wallValues.add("#none");
        wallNames.add(getString(R.string.wall_gradient));
        for (int i = 0; i < Walls.IDS.length; i++) {
            wallValues.add("@" + Walls.IDS[i]);
            wallNames.add(getString(Walls.NAMES[i]));
        }
        File base = getExternalFilesDir(null);
        if (base != null && (new File(base, "wallpaper.jpg").exists() || new File(base, "wallpaper.png").exists())) {
            wallValues.add("#legacy");
            wallNames.add(getString(R.string.wall_sent));
        }
        for (String f : Apps.images(this, "wallpapers")) {
            wallValues.add(f);
            wallNames.add(f.replaceAll("\\.[A-Za-z]+$", ""));
        }
        String currentWall = prefs.getString("wallpaper", wallValues.contains("#legacy") ? "#legacy" : Walls.DEFAULT);
        final Ui.Row[] wall = new Ui.Row[1];
        wall[0] = cycle(getString(R.string.wallpaper), wallNames.toArray(new String[0]), wallValues.indexOf(currentWall),
                new Choice() {
                    @Override
                    public void pick(int index) {
                        prefs.edit().putString("wallpaper", wallValues.get(index)).apply();
                        wall[0].setNote(Walls.credit(wallValues.get(index)));
                    }
                });
        wall[0].setNote(Walls.credit(currentWall));
        content.addView(wall[0]);
        content.addView(cycleInt(getString(R.string.dim), "scrim", 1,
                new String[]{getString(R.string.dim_low), getString(R.string.dim_mid), getString(R.string.dim_high)}, new int[]{0, 1, 2}));
        String font = prefs.getString("font", "");
        String fontName = Fonts.NAMES[Math.max(0, Arrays.asList(Fonts.IDS).indexOf(font))];
        Ui.Row fontRow = ui.row(getString(R.string.font), fontName, null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                choose(getString(R.string.font), "font", Fonts.IDS, Fonts.NAMES);
            }
        });
        content.addView(fontRow);
        content.addView(cycleInt(getString(R.string.clock_pos), "clockTop", 150,
                new String[]{getString(R.string.pos_top), getString(R.string.pos_high), getString(R.string.pos_mid), getString(R.string.pos_center)}, new int[]{70, 150, 270, 360}));
        content.addView(cycleInt(getString(R.string.clock_size), "clockSize", 176,
                new String[]{getString(R.string.size_small), getString(R.string.size_normal), getString(R.string.size_large), getString(R.string.size_xl)}, new int[]{130, 176, 230, 290}));
        content.addView(toggle(getString(R.string.time_format), "clock24", true, "24 h", "12 h"));
        content.addView(toggle(getString(R.string.date), "showDate", true, getString(R.string.shown_f), getString(R.string.hidden_f)));
        final Ui.Row iconSize = cycleInt(getString(R.string.icon_size), "tileSize", 132,
                new String[]{getString(R.string.icons_small), getString(R.string.icons_normal), getString(R.string.icons_large)}, new int[]{108, 132, 160});
        boolean big = prefs.getBoolean("big", true);
        Ui.Row bigRow = cycle(getString(R.string.big), new String[]{getString(R.string.big_on), getString(R.string.big_off)}, big ? 0 : 1, new Choice() {
            @Override
            public void pick(int index) {
                prefs.edit().putBoolean("big", index == 0).apply();
                // En grand, la taille des icones est calculee pour remplir la largeur.
                iconSize.setVisibility(index == 0 ? View.GONE : View.VISIBLE);
            }
        });
        content.addView(bigRow);
        iconSize.setVisibility(big ? View.GONE : View.VISIBLE);
        content.addView(iconSize);
        content.addView(toggle(getString(R.string.app_names), "showLabels", true, getString(R.string.shown_p), getString(R.string.hidden_p)));

        content.addView(ui.header(getString(R.string.weather)));
        final Ui.Row[] city = new Ui.Row[1];
        city[0] = ui.row(getString(R.string.city), prefs.getString("city", getString(R.string.city_none)), null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                askCity(city[0]);
            }
        });
        content.addView(city[0]);
        content.addView(toggle(getString(R.string.weather_line), "weatherOn", true, getString(R.string.shown_f), getString(R.string.hidden_f)));

        content.addView(ui.header(getString(R.string.apps)));
        content.addView(ui.row(getString(R.string.manage_apps), getString(R.string.manage_apps_sub),
                null, Ui.TEXT, new Runnable() {
                    @Override
                    public void run() {
                        focusKey = null;
                        showApps();
                    }
                }));
        content.addView(ui.row(getString(R.string.home_order), getString(R.string.home_order_sub), null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                prefs.edit().remove("order").apply();
                toast(getString(R.string.order_reset));
            }
        }));

        content.addView(ui.header(getString(R.string.home_button)));
        content.addView(toggle(getString(R.string.mask_amazon), "maskOn", true, getString(R.string.yes), getString(R.string.no)));

        if (Tailscale.installed(this)) {
            content.addView(ui.header("Tailscale"));
            content.addView(toggle(getString(R.string.tailscale_boot), Tailscale.PREF, false, getString(R.string.yes), getString(R.string.no)));
        }

        // Sans l'autorisation donnee par ADB, le reglage n'aurait aucun effet.
        if (Zoom.allowed(this)) {
            content.addView(cycleInt(getString(R.string.freetv_zoom), Zoom.PREF, Zoom.DEFAULT,
                    new String[]{"100 %", "125 %", "150 %"}, new int[]{100, 125, 150}));
        }

        content.addView(ui.header(getString(R.string.tv_tcl)));
        final Ui.Row[] tv = new Ui.Row[1];
        String tvIp = Tuner.ip(this);
        tv[0] = ui.row(getString(R.string.tv_search), tvIp.length() > 0 ? tvIp : getString(R.string.tv_none), null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                tv[0].setValue(getString(R.string.searching));
                Tuner.WORK.execute(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = Tuner.find(getApplicationContext()) != null;
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                String ip = Tuner.ip(SettingsActivity.this);
                                tv[0].setValue(ip.length() > 0 ? ip : getString(R.string.tv_none));
                                toast(getString(ok ? R.string.tv_found : R.string.tv_missing));
                            }
                        });
                    }
                });
            }
        });
        content.addView(tv[0]);

        content.addView(ui.header(getString(R.string.system)));
        final int lang = Lang.CODES.indexOf(prefs.getString("lang", ""));
        Ui.Row langRow = ui.row(getString(R.string.language),
                lang < 0 ? getString(R.string.language_auto) : Lang.NAMES[lang], null, Ui.TEXT, new Runnable() {
                    @Override
                    public void run() {
                        String[] ids = new String[Lang.NAMES.length + 1], names = new String[ids.length];
                        ids[0] = "";
                        names[0] = getString(R.string.language_auto);
                        for (int i = 1; i < ids.length; i++) {
                            ids[i] = Lang.CODES.get(i - 1);
                            names[i] = Lang.NAMES[i - 1];
                        }
                        choose(getString(R.string.language), "lang", ids, names);
                    }
                });
        content.addView(langRow);
        content.addView(ui.row(getString(R.string.fire_settings), null, null, Ui.TEXT, new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(new Intent(Settings.ACTION_SETTINGS));
                } catch (Throwable t) {
                    toast(getString(R.string.unavailable));
                }
            }
        }));
        String version = "";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable ignored) {
        }
        content.addView(ui.row(getString(R.string.version), "Calme " + version, null, Ui.DIM, null));
        ("lang".equals(focusPref) ? langRow : "font".equals(focusPref) ? fontRow : wall[0]).requestFocus();
        focusPref = null;
    }

    /** Reglage a retrouver sous le focus quand l'ecran se recree (langue, police). */
    static String focusPref;

    /** Liste a choix unique. Les polices sont chacune ecrites dans leur propre style. */
    void choose(String title, final String pref, String[] ids, String[] names) {
        LinearLayout col = ui.column();
        TextView t = ui.text(title, 32, Ui.TEXT);
        t.setTypeface(Ui.light());
        t.setPadding(ui.px(26), ui.px(14), ui.px(26), ui.px(18));
        col.addView(t);
        final android.app.Dialog[] box = new android.app.Dialog[1];
        final String current = prefs.getString(pref, "");
        View selected = null;
        for (int i = 0; i < ids.length; i++) {
            final String id = ids[i];
            Ui.Row r = ui.row(names[i], id.equals(current) ? "\u2713" : null, null, Ui.TEXT, new Runnable() {
                @Override
                public void run() {
                    box[0].dismiss();
                    if (id.equals(current)) return;
                    focusPref = pref;
                    // L'accueil, derriere, se recree de son cote en voyant changer ce reglage.
                    prefs.edit().putString(pref, id).apply();
                    recreate();
                }
            });
            if (pref.equals("font")) {
                r.title.setTypeface(Fonts.load(this, id, "regular"));
                if (!id.equals(current)) {
                    r.value.setTypeface(Fonts.load(this, id, "regular"));
                    r.setValue("12:34");
                }
            }
            col.addView(r);
            if (id.equals(current)) selected = r;
        }
        box[0] = ui.card(this, col, 620);
        box[0].show();
        if (selected != null) selected.requestFocus();
    }

    void askCity(final Ui.Row row) {
        ui.prompt(this, getString(R.string.city_prompt), prefs.getString("city", ""), getString(R.string.city_remove), new Ui.TextResult() {
            @Override
            public void done(final String value) {
                if (value == null || value.length() == 0) {
                    prefs.edit().remove("city").remove("lat").remove("lon").remove("wx").remove("wx2").remove("wxTime").apply();
                    row.setValue(getString(R.string.city_none));
                    return;
                }
                row.setValue(getString(R.string.searching));
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = Net.setCity(prefs, value, Lang.locale(SettingsActivity.this).getLanguage());
                        if (ok) Net.fetchWeather(prefs);
                        h.post(new Runnable() {
                            @Override
                            public void run() {
                                row.setValue(prefs.getString("city", getString(R.string.city_none)));
                                if (!ok) toast(getString(R.string.city_unknown, value));
                            }
                        });
                    }
                }).start();
            }
        });
    }

    // ------------------------------------------------------------------ page Applications

    void showApps() {
        begin(PAGE_APPS, getString(R.string.apps), getString(R.string.apps_hint));
        content.addView(ui.note(getString(R.string.loading)));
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
        subtitleView.setText(getString(R.string.apps_count, shown, all.size()) + " " + getString(R.string.apps_hint));
        View toFocus = null;
        boolean[] passes = {true, false};
        for (boolean pass : passes) {
            boolean headerDone = false;
            for (final Apps.App a : all) {
                if (a.shown != pass) continue;
                if (!headerDone) {
                    content.addView(ui.header(getString(pass ? R.string.on_home : R.string.hidden_apps)));
                    headerDone = true;
                }
                final Ui.Row row = ui.row(a.label, a.shown ? getString(R.string.shown_f) : getString(R.string.hidden_f), a.tile,
                        a.shown ? Ui.TEXT : Ui.DIM, new Runnable() {
                            @Override
                            public void run() {
                                if (Apps.CALME.equals(a.key)) {
                                    toast(getString(R.string.always_visible));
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
