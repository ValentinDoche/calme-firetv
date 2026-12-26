package tv.calme.chaines;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Une seule page : les chaines en gros. OK ouvre la chaine dans Free TV, Retour revient ici. */
public class MainActivity extends Activity {

    static final String FREE_TV = "net.oqee.androidtv.amazon";
    static final String LAST = "last";
    static final int COLUMNS = 4;

    /** Au-dela, Free TV ne s'est pas ouvert : la page redevient utilisable. */
    static final long LOADING_MAX_MS = 20000;
    static final long GROW_MS = 350;

    float u;
    View[] tiles;
    View loading;
    View loadingLabel, loadingWait;
    TextView loadingNumber, loadingName;
    ValueAnimator grow;
    final Runnable hideLoading = new Runnable() {
        @Override
        public void run() {
            if (grow != null) grow.cancel();
            loading.setVisibility(View.GONE);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        // Tailles en pixels d'un ecran 1080p : independantes de la densite et de son zoom.
        u = getResources().getDisplayMetrics().widthPixels / 1920f;

        // En haut les preferees, puis un trait et toutes les chaines. Une preferee est donc la deux fois.
        int favorites = Channels.FAVORITES.length;
        int count = favorites + Channels.ALL.length;
        tiles = new View[count];
        GridLayout top = grid(), all = grid();
        for (int i = 0; i < count; i++) {
            boolean favorite = i < favorites;
            tiles[i] = tile(i, favorite ? Channels.indexOf(Channels.FAVORITES[i]) : i - favorites);
            GridLayout.LayoutParams p = new GridLayout.LayoutParams();
            p.width = px(409);
            p.height = px(290);
            p.setMargins(px(15), px(15), px(15), px(15));
            (favorite ? top : all).addView(tiles[i], p);
        }

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        // Avec la marge des tuiles : 5 % de l'ecran, que certaines teles rognent.
        page.setPadding(px(81), px(50), px(81), px(50));
        page.addView(top);
        View line = new View(this);
        line.setBackgroundColor(0xFFFFFFFF);
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(1728), px(8));
        lp.setMargins(px(15), px(40), 0, px(30));
        page.addView(line, lp);
        TextView title = text(getString(R.string.all), 60, 1);
        title.setGravity(Gravity.START);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.setMargins(px(15), 0, 0, px(20));
        page.addView(title, tp);
        page.addView(all);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF0A1626);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        // Garde la tuile choisie entierement visible, contour compris.
        scroll.setFadingEdgeLength(px(60));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.addView(page);
        FrameLayout root = new FrameLayout(this);
        root.addView(scroll);
        loading = loading();
        root.addView(loading);
        setContentView(root);

        // Fire OS peut fermer cette page pendant la lecture : la derniere chaine est enregistree.
        int last = getPreferences(MODE_PRIVATE).getInt(LAST, 0);
        final View first = tiles[last >= 0 && last < count ? last : 0];
        first.post(new Runnable() {
            @Override
            public void run() {
                first.requestFocus();
            }
        });
    }

    /**
     * Free TV met plusieurs secondes a s'ouvrir la premiere fois : la tuile choisie s'agrandit
     * jusqu'a remplir l'ecran, puis un rond tourne, pour montrer que le clic est pris.
     */
    View loading() {
        FrameLayout box = new FrameLayout(this);
        LinearLayout label = new LinearLayout(this);
        label.setOrientation(LinearLayout.VERTICAL);
        label.setGravity(Gravity.CENTER);
        loadingNumber = text("", 220, 1);
        loadingName = text("", 104, 2);
        label.addView(loadingNumber);
        label.addView(loadingName);
        // Tailles de la tuile x 2 : l'agrandissement part donc de 0,5.
        loadingLabel = label;
        box.addView(label, new FrameLayout.LayoutParams(px(1500), -2, Gravity.CENTER));

        LinearLayout wait = new LinearLayout(this);
        wait.setOrientation(LinearLayout.VERTICAL);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        ProgressBar wheel = new ProgressBar(this);
        wheel.setIndeterminateTintList(ColorStateList.valueOf(0xFFFFFFFF));
        wait.addView(wheel, new LinearLayout.LayoutParams(px(150), px(150)));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = px(25);
        wait.addView(text(getString(R.string.loading), 64, 1), p);
        loadingWait = wait;
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        wp.bottomMargin = px(90);
        box.addView(wait, wp);
        box.setVisibility(View.GONE);
        return box;
    }

    /** Agrandit la tuile jusqu'a l'ecran entier, puis appelle la suite. */
    void showLoading(View tile, int i, final Runnable then) {
        final View root = (View) loading.getParent();
        final int[] from = new int[2], origin = new int[2];
        tile.getLocationInWindow(from);
        root.getLocationInWindow(origin);
        final float x = from[0] - origin[0], y = from[1] - origin[1], w = tile.getWidth(), h = tile.getHeight();
        final GradientDrawable card = new GradientDrawable();
        card.setColor(0xFF174EA6);
        loading.setBackground(card);
        loadingNumber.setText(String.valueOf(Channels.number(i)));
        loadingName.setText(Channels.name(i));
        loadingWait.setAlpha(0);
        final FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) loading.getLayoutParams();
        grow = ValueAnimator.ofFloat(0, 1);
        grow.setDuration(GROW_MS);
        grow.setInterpolator(new DecelerateInterpolator());
        grow.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                float t = (Float) a.getAnimatedValue();
                p.leftMargin = Math.round(x * (1 - t));
                p.topMargin = Math.round(y * (1 - t));
                p.width = Math.round(w + (root.getWidth() - w) * t);
                p.height = Math.round(h + (root.getHeight() - h) * t);
                loading.setLayoutParams(p);
                card.setCornerRadius(px(24) * (1 - t));
                loadingLabel.setScaleX(0.5f + 0.5f * t);
                loadingLabel.setScaleY(0.5f + 0.5f * t);
                loadingLabel.setTranslationY(-px(120) * t);
                loadingWait.setAlpha(Math.max(0, 2 * t - 1));
            }
        });
        grow.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(Animator a) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator a) {
                if (!cancelled) then.run();
            }
        });
        loading.setVisibility(View.VISIBLE);
        loading.postDelayed(hideLoading, LOADING_MAX_MS);
        grow.start();
    }

    /** Free TV couvre la page, ou on y revient : l'ecran de chargement a fini son travail. */
    @Override
    protected void onStop() {
        super.onStop();
        loading.removeCallbacks(hideLoading);
        hideLoading.run();
    }

    /** Pendant le chargement, seul Retour repond : il annule l'attente, sans fermer la page. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (loading.getVisibility() != View.VISIBLE) return super.dispatchKeyEvent(e);
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
            loading.removeCallbacks(hideLoading);
            hideLoading.run();
        }
        return true;
    }

    GridLayout grid() {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(COLUMNS);
        return g;
    }

    /** @param position place sur la page, gardee pour y revenir ; i : chaine dans Channels.ALL. */
    View tile(final int position, final int i) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(px(18), px(12), px(18), px(12));
        box.setFocusable(true);
        box.setClickable(true);

        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, card(0xFF174EA6, true));
        bg.addState(new int[0], card(0xFF1B2C45, false));
        box.setBackground(bg);

        box.addView(text(String.valueOf(Channels.number(i)), 110, 1));
        box.addView(text(Channels.name(i), 52, 2));
        box.setContentDescription(Channels.number(i) + ", " + Channels.name(i));
        box.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open(position, i);
            }
        });
        return box;
    }

    TextView text(String s, int size, int lines) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(0xFFFFFFFF);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(lines);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    GradientDrawable card(int color, boolean focused) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(24));
        g.setStroke(px(focused ? 12 : 4), focused ? 0xFFFFFFFF : 0xFF6B85AD);
        return g;
    }

    void open(int position, int i) {
        if (loading.getVisibility() == View.VISIBLE) return;
        getPreferences(MODE_PRIVATE).edit().putInt(LAST, position).apply();
        // Sans FLAG_ACTIVITY_NEW_TASK : le lecteur s'empile sur cette page, si Free TV le permet.
        final Intent link = new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://oq.ee/channel/" + Channels.id(i) + "/play"))
                .setPackage(FREE_TV);
        showLoading(tiles[position], i, new Runnable() {
            @Override
            public void run() {
                try {
                    startActivity(link);
                } catch (ActivityNotFoundException e) {
                    loading.removeCallbacks(hideLoading);
                    hideLoading.run();
                    Toast.makeText(MainActivity.this, R.string.missing, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    int px(float v) {
        return Math.round(v * u);
    }
}
