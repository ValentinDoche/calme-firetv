package tv.calme.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Ecran d'accueil : fond d'ecran, grande horloge centree, date, meteo, une rangee d'applis. */
public class MainActivity extends Activity
        implements SharedPreferences.OnSharedPreferenceChangeListener, AppMenu.Host {

    static final long WEATHER_MAX_AGE_MS = 20 * 60 * 1000L;

    /** Vue de l'accueil, recopiee par les reglages pour leur fond floute. */
    static java.lang.ref.WeakReference<View> rootRef;
    /** L'accueil en cours, pour le masque du bouton Home (fond seul, puis fondu du contenu). */
    static java.lang.ref.WeakReference<MainActivity> selfRef;
    LinearLayout bottomBox;

    /** Dessine le fond d'ecran et son voile, sans horloge ni tuiles. */
    void drawBackdrop(android.graphics.Canvas c) {
        background.draw(c);
        scrim.draw(c);
    }

    /** Cache horloge, date, meteo et tuiles, le temps que le masque soit retire. */
    void hideContent() {
        centerBox.animate().cancel();
        bottomBox.animate().cancel();
        centerBox.setAlpha(0f);
        bottomBox.setAlpha(0f);
    }

    /** Fait apparaitre le contenu en fondu. */
    void fadeContent() {
        if (centerBox.getAlpha() >= 1f && bottomBox.getAlpha() >= 1f) return;
        centerBox.animate().alpha(1f).setDuration(450).start();
        bottomBox.animate().alpha(1f).setStartDelay(120).setDuration(450).start();
    }

    long pausedAt;

    /** Vrai si l'accueil Calme etait devant au moment de l'appui sur Home (Fire OS vient de le recouvrir). */
    boolean wasFront() {
        return resumed || android.os.SystemClock.elapsedRealtime() - pausedAt < 1000;
    }

    /** Selectionne la premiere tuile, sans animation. */
    void focusFirst() {
        loading.hide();
        Ui.closeCard();
        if (movingKey != null) {
            endMove();
            populateRow();
        }
        if (row.getChildCount() == 0) return;
        row.getChildAt(0).requestFocus();
        scroller.scrollTo(0, 0);
        for (int i = 0; i < row.getChildCount(); i++) {
            View frame = ((LinearLayout) row.getChildAt(i)).getChildAt(0);
            frame.animate().cancel();
            frame.setScaleX(i == 0 ? focusScale() : 1f);
            frame.setScaleY(i == 0 ? focusScale() : 1f);
        }
    }

    SharedPreferences prefs;
    Ui ui;
    final Handler h = new Handler(Looper.getMainLooper());

    ImageView background;
    View scrim;
    LinearLayout centerBox;
    TextClock clockView, dateView;
    TextView weatherView, hintView;
    LinearLayout row;
    HorizontalScrollView scroller;

    final List<Apps.App> shown = new ArrayList<Apps.App>();
    String wallpaperLoaded;
    String focusedKey;
    String movingKey;
    boolean resumed;
    boolean savingOrder;

    final BroadcastReceiver packageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadApps();
        }
    };

    /** Au demarrage, le stockage (icones et fonds personnels) arrive parfois apres l'accueil. */
    final BroadcastReceiver storageReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            loadWallpaper();
            loadApps();
        }
    };

    final Runnable weatherTick = new Runnable() {
        @Override
        public void run() {
            if (!resumed) return;
            refreshWeather(false);
            h.postDelayed(this, WEATHER_MAX_AGE_MS);
        }
    };

    final Runnable reloadApps = new Runnable() {
        @Override
        public void run() {
            loadApps();
        }
    };

    // ------------------------------------------------------------------ cycle de vie

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(Lang.wrap(base));
    }

    Locale shownLocale;

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        // La langue de la Fire TV a change pendant que l'accueil tournait.
        if (!Lang.locale(this).equals(shownLocale)) recreate();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = Apps.prefs(this);
        ui = new Ui(this);
        shownLocale = Lang.locale(this);
        buildUi();
        applyLook();

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        registerReceiver(packageReceiver, f);
        IntentFilter storage = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        storage.addDataScheme("file");
        registerReceiver(storageReceiver, storage);
        prefs.registerOnSharedPreferenceChangeListener(this);

        loadApps();
        // Pas apres un recreate() : l'ancienne commande annulerait le reglage qui vient de changer.
        if (savedInstanceState == null) handleIntent(getIntent());
        MaskService.sync(this);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        FileBrowser.onPermission(this, request, results);
    }

    @Override
    protected void onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(this);
        unregisterReceiver(packageReceiver);
        unregisterReceiver(storageReceiver);
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        MaskService.homeShown();
        Zoom.reset(this);
        Tailscale.resume(this);
        // Le masque voit les vrais appuis sur Home. Sans lui, le retour de Calme devant en tient lieu.
        if (!MaskService.active(this)) Tuner.home(this);
        loadWallpaper();
        h.removeCallbacks(weatherTick);
        weatherTick.run();
    }

    @Override
    protected void onPause() {
        resumed = false;
        h.removeCallbacks(openSettings);
        loading.hide();
        pausedAt = android.os.SystemClock.elapsedRealtime();
        h.removeCallbacks(weatherTick);
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        // L'accueil ne se ferme pas.
    }

    /** Reglages possibles depuis le PC, par ADB. */
    void handleIntent(Intent intent) {
        if (intent == null) return;
        final String city = intent.getStringExtra("city");
        if (city != null && city.trim().length() > 0) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    if (Net.setCity(prefs, city.trim(), shownLocale.getLanguage())) Net.fetchWeather(prefs);
                }
            }).start();
        }
        String app = intent.getStringExtra("app");
        SharedPreferences.Editor ed = prefs.edit();
        if (app != null) {
            if (intent.hasExtra("name")) {
                String n = intent.getStringExtra("name");
                if (n == null || n.length() == 0) ed.remove("name:" + app);
                else ed.putString("name:" + app, n);
            }
            if (intent.hasExtra("icon")) {
                String ic = intent.getStringExtra("icon");
                if (ic == null || ic.length() == 0) ed.remove("icon:" + app);
                else ed.putString("icon:" + app, ic);
            }
        }
        try {
            if (intent.hasExtra("clockTop")) ed.putInt("clockTop", Integer.parseInt(intent.getStringExtra("clockTop")));
            if (intent.hasExtra("clockSize")) ed.putInt("clockSize", Integer.parseInt(intent.getStringExtra("clockSize")));
        } catch (Throwable ignored) {
        }
        if (intent.hasExtra("wallpaper")) ed.putString("wallpaper", intent.getStringExtra("wallpaper"));
        if (intent.hasExtra("lang")) ed.putString("lang", intent.getStringExtra("lang"));
        if (intent.hasExtra("font")) ed.putString("font", intent.getStringExtra("font"));
        ed.apply();
        if (intent.hasExtra("reload")) {
            wallpaperLoaded = null;
            loadWallpaper();
            loadApps();
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        if (key == null) return;
        if (key.equals("wx2") || key.equals("weatherOn") || key.equals("city")) {
            showWeather();
        } else if (key.equals("clockTop") || key.equals("clockSize") || key.equals("clock24")
                || key.equals("showDate") || key.equals("scrim")) {
            applyLook();
        } else if (key.equals("big")) {
            applyLook();
            h.removeCallbacks(reloadApps);
            h.postDelayed(reloadApps, 60);
        } else if (key.equals("lang") || key.equals("font")) {
            recreate();
        } else if (key.equals("maskOn")) {
            MaskService.sync(this);
        } else if (key.equals("wallpaper")) {
            loadWallpaper();
        } else if (key.equals("order") && savingOrder) {
            // Changement fait ici meme : rien a recharger.
        } else if (key.equals(Tuner.IP) || key.equals("order") || key.equals("hidden") || key.equals("extra") || key.equals("tileSize")
                || key.equals("showLabels") || key.startsWith("name:") || key.startsWith("icon:")) {
            h.removeCallbacks(reloadApps);
            h.postDelayed(reloadApps, 60);
        }
    }

    // ------------------------------------------------------------------ interface

    int px(float units) {
        return ui.px(units);
    }

    void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setClipChildren(false);

        background = new ImageView(this);
        background.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(background, new FrameLayout.LayoutParams(-1, -1));

        scrim = new View(this);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        centerBox = new LinearLayout(this);
        centerBox.setOrientation(LinearLayout.VERTICAL);
        centerBox.setGravity(Gravity.CENTER_HORIZONTAL);
        root.addView(centerBox, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));

        clockView = new TextClock(this);
        clockView.setFontFeatureSettings("lnum");
        clockView.setTextColor(Color.WHITE);
        clockView.setIncludeFontPadding(false);
        clockView.setLetterSpacing(0.02f);
        clockView.setShadowLayer(px(18), 0, px(2), 0x66000000);
        centerBox.addView(clockView, new LinearLayout.LayoutParams(-2, -2));

        dateView = new TextClock(this);
        String datePattern = Lang.datePattern(shownLocale);
        dateView.setFormat24Hour(datePattern);
        dateView.setFormat12Hour(datePattern);
        dateView.setFontFeatureSettings("lnum");
        dateView.setTextColor(0xF0FFFFFF);
        dateView.setLetterSpacing(0.05f);
        dateView.setShadowLayer(px(10), 0, px(1), 0x80000000);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-2, -2);
        dlp.topMargin = px(14);
        centerBox.addView(dateView, dlp);

        weatherView = new TextView(this);
        weatherView.setFontFeatureSettings("lnum");
        weatherView.setTextColor(0xD9FFFFFF);
        weatherView.setLetterSpacing(0.04f);
        weatherView.setShadowLayer(px(10), 0, px(1), 0x80000000);
        weatherView.setVisibility(View.GONE);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(-2, -2);
        wlp.topMargin = px(16);
        centerBox.addView(weatherView, wlp);

        LinearLayout bottom = new LinearLayout(this);
        bottomBox = bottom;
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setClipChildren(false);

        hintView = ui.text("\u2190 \u2192  " + getString(R.string.move) + "          OK  " + getString(R.string.confirm), 24, Ui.TEXT);
        hintView.setGravity(Gravity.CENTER);
        hintView.setBackground(ui.round(0xCC101824, 26));
        hintView.setPadding(px(34), px(16), px(34), px(16));
        hintView.setVisibility(View.INVISIBLE);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(-2, -2);
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        bottom.addView(hintView, hlp);

        scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setClipChildren(false);
        scroller.setClipToPadding(false);
        scroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroller.setFillViewport(true);
        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPadding(px(46), px(44), px(46), px(26));
        scroller.addView(row, new FrameLayout.LayoutParams(-2, -2));
        bottom.addView(scroller, new LinearLayout.LayoutParams(-1, -2));

        root.addView(bottom, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(root);
        rootRef = new java.lang.ref.WeakReference<View>(root);
        selfRef = new java.lang.ref.WeakReference<MainActivity>(this);
    }

    /** Applique les reglages d'apparence (horloge, date, voile). */
    void applyLook() {
        boolean big = big();
        int top = prefs.getInt("clockTop", 150);
        float clock = prefs.getInt("clockSize", 176);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) centerBox.getLayoutParams();
        // En grand, les icones prennent le bas de l'ecran : l'horloge remonte et reste au-dessus.
        lp.topMargin = px(big ? top * 0.4f : top);
        centerBox.setLayoutParams(lp);
        clockView.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(big ? Math.min(clock * 1.15f, 240) : clock));
        dateView.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(big ? 52 : 34));
        weatherView.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(big ? 46 : 28));
        weatherView.setTextColor(big ? Color.WHITE : 0xD9FFFFFF);
        setFont(clockView, Fonts.clock, big);
        setFont(dateView, Ui.light(), big);
        setFont(weatherView, Ui.light(), big);
        String format = prefs.getBoolean("clock24", true) ? "HH:mm" : "h:mm";
        clockView.setFormat24Hour(format);
        clockView.setFormat12Hour(format);
        dateView.setVisibility(prefs.getBoolean("showDate", true) ? View.VISIBLE : View.GONE);
        int level = prefs.getInt("scrim", 1);
        int[] colors = level == 0 ? new int[]{0x26000000, 0x00000000, 0x00000000, 0x80000000}
                : level == 2 ? new int[]{0x80000000, 0x4D000000, 0x66000000, 0xD9000000}
                : new int[]{0x40000000, 0x00000000, 0x14000000, 0xB0000000};
        scrim.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, colors));
        showWeather();
    }

    void loadWallpaper() {
        File base = getExternalFilesDir(null);
        File legacy = new File(base, "wallpaper.jpg");
        if (!legacy.exists()) legacy = new File(base, "wallpaper.png");
        String choice = prefs.getString("wallpaper", legacy.exists() ? "#legacy" : Walls.DEFAULT);
        final String asset = choice.startsWith("@") ? "wallpapers/" + choice.substring(1) + ".jpg" : null;
        final File file = "#legacy".equals(choice) ? legacy : new File(new File(base, "wallpapers"), choice);
        final String id = asset != null ? asset : file.exists() ? file.getPath() + "@" + file.lastModified() : "none";
        if (id.equals(wallpaperLoaded)) return;
        wallpaperLoaded = id;
        if (id.equals("none")) {
            background.setImageDrawable(null);
            background.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xFF0A1830, 0xFF163E63, 0xFF0B2338, 0xFF060B14}));
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    final Bitmap b;
                    if (asset != null) {
                        java.io.InputStream in = getAssets().open(asset);
                        b = BitmapFactory.decodeStream(in);
                        in.close();
                    } else {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(file.getPath(), o);
                        int targetW = getResources().getDisplayMetrics().widthPixels;
                        int sample = 1;
                        while (o.outWidth / (sample * 2) >= targetW) sample *= 2;
                        o = new BitmapFactory.Options();
                        o.inSampleSize = sample;
                        b = BitmapFactory.decodeFile(file.getPath(), o);
                    }
                    if (b == null) return;
                    h.post(new Runnable() {
                        @Override
                        public void run() {
                            // Un autre fond a pu etre choisi pendant le chargement.
                            if (id.equals(wallpaperLoaded)) background.setImageBitmap(b);
                        }
                    });
                } catch (Throwable ignored) {
                }
            }
        }).start();
    }

    // ------------------------------------------------------------------ applis

    /** Grand affichage : icones sur presque toute la largeur, textes gros et gras. */
    boolean big() {
        return prefs.getBoolean("big", true);
    }

    /** Agrandissement de la tuile selectionnee : discret en grand, pour ne pas mordre sur les voisines. */
    float focusScale() {
        return big() ? 1.06f : 1.13f;
    }

    static void setFont(TextView t, android.graphics.Typeface thin, boolean bold) {
        if (bold) t.setTypeface(Fonts.regular, android.graphics.Typeface.BOLD);
        else t.setTypeface(thin, android.graphics.Typeface.NORMAL);
    }

    /** Espace entre deux tuiles. */
    int gap() {
        return px(big() ? 36 : 24);
    }

    /** Nombre de tuiles de l'accueil, dont depend leur taille en grand. */
    volatile int tiles = 5;

    int tileSize() {
        if (!big()) return px(prefs.getInt("tileSize", 132));
        // Au-dela de 7 tuiles, la rangee defile plutot que de rapetisser encore.
        int n = Math.max(4, Math.min(7, tiles));
        int room = getResources().getDisplayMetrics().widthPixels - 2 * px(46);
        return Math.min(px(340), room / n - gap());
    }

    void loadApps() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                int size = tileSize();
                List<Apps.App> found = Apps.home(MainActivity.this, size);
                tiles = found.size();
                if (tileSize() != size) found = Apps.home(MainActivity.this, tileSize());
                final List<Apps.App> list = found;
                h.post(new Runnable() {
                    @Override
                    public void run() {
                        shown.clear();
                        shown.addAll(list);
                        populateRow();
                    }
                });
            }
        }).start();
    }

    void populateRow() {
        row.removeAllViews();
        View toFocus = null;
        boolean movingStillThere = false;
        for (Apps.App e : shown) {
            View tile = makeTileView(e);
            row.addView(tile);
            if (e.key.equals(focusedKey)) toFocus = tile;
            if (e.key.equals(movingKey)) movingStillThere = true;
        }
        if (!movingStillThere) endMove();
        if (toFocus == null && row.getChildCount() > 0) toFocus = row.getChildAt(0);
        if (toFocus != null) toFocus.requestFocus();
    }

    View makeTileView(final Apps.App e) {
        final int size = tileSize();
        final int radius = Math.round(size * 0.2f);
        final boolean moving = e.key.equals(movingKey);

        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setFocusable(true);
        tile.setFocusableInTouchMode(true);
        tile.setClipChildren(false);
        tile.setClipToPadding(false);
        tile.setTag(e);
        tile.setLayoutParams(new LinearLayout.LayoutParams(size + gap(), -2));

        final FrameLayout frame = new FrameLayout(this);
        frame.setClipChildren(false);
        // Le contour deborde de 5 unites et recouvre le bord de l'icone de 2 unites : aucun vide entre eux.
        int stroke = px(big() ? 18 : 7), pad = stroke - Math.max(2, px(2));
        if (moving) frame.setTranslationY(-px(22));
        boolean shaped = Apps.isShaped(e.tile);

        final View border;
        ImageView icon = new ImageView(this);
        icon.setImageBitmap(e.tile);
        if (shaped) {
            // Icone avec sa propre forme : le contour blanc est sa silhouette, un peu agrandie.
            ImageView halo = new ImageView(this);
            halo.setScaleType(ImageView.ScaleType.FIT_XY);
            halo.setImageBitmap(Apps.halo(e.tile));
            border = halo;
            frame.addView(border, new FrameLayout.LayoutParams(size + pad * 2, size + pad * 2, Gravity.CENTER));
            frame.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
        } else {
            // Coins arrondis dans l'image meme : ils restent justes quand le masque recopie l'ecran.
            icon.setImageBitmap(Apps.rounded(e.tile, 0.2f));
            frame.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
            border = new View(this);
            GradientDrawable ring = new GradientDrawable();
            ring.setColor(Color.TRANSPARENT);
            ring.setCornerRadius(radius + pad);
            ring.setStroke(stroke, Color.WHITE);
            border.setBackground(ring);
            frame.addView(border, new FrameLayout.LayoutParams(size + pad * 2, size + pad * 2, Gravity.CENTER));
        }
        border.setVisibility(View.INVISIBLE);
        tile.addView(frame, new LinearLayout.LayoutParams(size + pad * 2, size + pad * 2));

        final TextView label = new TextView(this);
        label.setText(e.label);
        setFont(label, Fonts.regular, big());
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(big() ? 36 : 21));
        label.setTextColor(Color.WHITE);
        final float dim = big() ? 0.9f : 0.72f;
        label.setAlpha(dim);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        label.setShadowLayer(px(6), 0, px(1), 0xA0000000);
        label.setVisibility(prefs.getBoolean("showLabels", true) ? View.VISIBLE : View.GONE);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(size + px(18), -2);
        llp.topMargin = px(big() ? 18 : 10);
        tile.addView(label, llp);

        tile.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                float s = hasFocus ? focusScale() : 1f;
                frame.animate().scaleX(s).scaleY(s).setDuration(130).start();
                border.setVisibility(hasFocus ? View.VISIBLE : View.INVISIBLE);
                label.setAlpha(hasFocus ? 1f : dim);
                if (hasFocus) focusedKey = e.key;
            }
        });
        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (movingKey == null) open(e);
            }
        });
        tile.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (movingKey == null) AppMenu.show(MainActivity.this, ui, e, true, MainActivity.this);
                return true;
            }
        });
        tile.setOnKeyListener(new View.OnKeyListener() {
            @Override
            public boolean onKey(View v, int keyCode, KeyEvent event) {
                boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
                if (e.key.equals(movingKey)) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        if (down) moveBy(e, keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
                        return true;
                    }
                    if (Ui.isOk(keyCode) || keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_MENU) {
                        if (!down) {
                            endMove();
                            populateRow();
                        }
                        return true;
                    }
                    return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN;
                }
                if (keyCode == KeyEvent.KEYCODE_MENU) {
                    if (!down) AppMenu.show(MainActivity.this, ui, e, true, MainActivity.this);
                    return true;
                }
                return false;
            }
        });
        return tile;
    }

    /** Une appli a ete ouverte : le demarrage ne doit plus ramener Calme devant. */
    static boolean used;

    void open(final Apps.App e) {
        used = true;
        if (Tuner.KEY.equals(e.key)) {
            openTuner(e);
            return;
        }
        final Intent intent = FreeTv.intent(this, e.intent);
        Tailscale.open(this, intent, new Runnable() {
            @Override
            public void run() {
                try {
                    Zoom.open(MainActivity.this, intent);
                    startActivity(intent);
                } catch (Throwable t) {
                    Zoom.reset(MainActivity.this);
                    Toast.makeText(MainActivity.this, getString(R.string.cannot_open, e.label), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    static final long HOLD_MS = 3000;
    /** Les reglages viennent de s'ouvrir par la touche Menu : son relachement ne doit rien faire. */
    boolean menuHeld;

    final Runnable openSettings = new Runnable() {
        @Override
        public void run() {
            menuHeld = true;
            startActivity(new Intent(MainActivity.this, SettingsActivity.class));
        }
    };

    /** Touche Menu maintenue 3 secondes : ouvre les reglages, meme quand leur tuile est masquee. */
    boolean holdMenu(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            if (event.getRepeatCount() == 0) {
                menuHeld = false;
                h.removeCallbacks(openSettings);
                if (!loading.shown() && movingKey == null) h.postDelayed(openSettings, HOLD_MS);
            }
            return false;
        }
        h.removeCallbacks(openSettings);
        boolean held = menuHeld;
        menuHeld = false;
        return held;
    }

    final Loading loading = new Loading(this);

    void openTuner(Apps.App e) {
        View tile = row.findViewWithTag(e);
        if (loading.shown() || tile == null) return;
        loading.show(((LinearLayout) tile).getChildAt(0), e.label, new Runnable() {
            @Override
            public void run() {
                final View mine = loading.box;
                Tuner.open(MainActivity.this, new Runnable() {
                    @Override
                    public void run() {
                        // Ferme par Retour puis rouvert : la premiere demande ne ferme pas le nouvel ecran.
                        if (loading.box == mine) loading.hide();
                    }
                }, new Runnable() {
                    @Override
                    public void run() {
                        if (loading.box == mine) loading.showHelp();
                    }
                });
            }
        });
    }

    /** Pendant le chargement ou l'aide, les tuiles ne repondent pas. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_MENU && holdMenu(event)) return true;
        if (!loading.shown()) return super.dispatchKeyEvent(event);
        loading.key(event);
        return true;
    }

    // ------------------------------------------------------------------ deplacement d'une tuile

    @Override
    public void startMove(Apps.App app) {
        movingKey = app.key;
        focusedKey = app.key;
        hintView.setVisibility(View.VISIBLE);
        populateRow();
    }

    void endMove() {
        movingKey = null;
        hintView.setVisibility(View.INVISIBLE);
    }

    void moveBy(Apps.App e, int delta) {
        int from = shown.indexOf(e), to = from + delta;
        if (from < 0 || to < 0 || to >= shown.size()) return;
        shown.remove(from);
        shown.add(to, e);
        List<String> keys = new ArrayList<String>();
        for (Apps.App a : shown) keys.add(a.key);
        savingOrder = true;
        prefs.edit().putString("order", TextUtils.join("\n", keys)).commit();
        savingOrder = false;
        focusedKey = e.key;
        populateRow();
    }

    @Override
    public void changed() {
        loadApps();
    }

    // ------------------------------------------------------------------ meteo

    void showWeather() {
        String line = Net.line(this, prefs);
        boolean on = prefs.getBoolean("weatherOn", true) && prefs.getString("lat", null) != null && line != null;
        weatherView.setText(line == null ? "" : line);
        weatherView.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    void refreshWeather(boolean force) {
        showWeather();
        if (prefs.getString("lat", null) == null || !prefs.getBoolean("weatherOn", true)) return;
        if (!force && prefs.contains("wx2") && System.currentTimeMillis() - prefs.getLong("wxTime", 0) < WEATHER_MAX_AGE_MS) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Net.fetchWeather(prefs);
            }
        }).start();
    }
}
