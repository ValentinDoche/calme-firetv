package tv.calme.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/**
 * La tuile choisie s'agrandit jusqu'a remplir l'ecran, puis un rond tourne : la tele met quelques
 * secondes a changer de source, et bien plus s'il faut la rechercher. Meme aspect que l'appli TV.
 */
final class Loading {

    static final int TILE = 0xFF17202E, FULL = 0xFF174EA6;
    static final long GROW_MS = 350;

    final MainActivity a;
    FrameLayout box;
    ValueAnimator grow;
    /** L'aide remplace le chargement ; elle reste jusqu'a un appui complet sur OK ou Retour. */
    boolean help, pressed;

    Loading(MainActivity a) {
        this.a = a;
    }

    boolean shown() {
        return box != null;
    }

    /** @param tile image de la tuile choisie ; then : appele une fois l'ecran rempli. */
    void show(View tile, String name, final Runnable then) {
        hide();
        final FrameLayout root = (FrameLayout) MainActivity.rootRef.get();
        final int[] from = new int[2], origin = new int[2];
        tile.getLocationInWindow(from);
        root.getLocationInWindow(origin);
        // Taille a l'ecran : la tuile choisie est deja un peu agrandie.
        final float x = from[0] - origin[0], y = from[1] - origin[1];
        final float w = tile.getWidth() * a.focusScale(), h = tile.getHeight() * a.focusScale();

        final GradientDrawable card = new GradientDrawable();
        box = new FrameLayout(a);
        box.setBackground(card);
        final TextView label = text(name, 220);
        box.addView(label, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        final LinearLayout wait = new LinearLayout(a);
        wait.setOrientation(LinearLayout.VERTICAL);
        wait.setGravity(Gravity.CENTER_HORIZONTAL);
        wait.setAlpha(0);
        ProgressBar wheel = new ProgressBar(a);
        wheel.setIndeterminateTintList(ColorStateList.valueOf(0xFFFFFFFF));
        wait.addView(wheel, new LinearLayout.LayoutParams(a.px(150), a.px(150)));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.topMargin = a.px(25);
        wait.addView(text(a.getString(R.string.loading), 64), tp);
        FrameLayout.LayoutParams wp = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
        wp.bottomMargin = a.px(90);
        box.addView(wait, wp);

        final FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Math.round(w), Math.round(h));
        final View view = box;
        final ArgbEvaluator mix = new ArgbEvaluator();
        grow = ValueAnimator.ofFloat(0, 1);
        grow.setDuration(GROW_MS);
        grow.setInterpolator(new DecelerateInterpolator());
        grow.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator v) {
                float t = (Float) v.getAnimatedValue();
                p.leftMargin = Math.round(x * (1 - t));
                p.topMargin = Math.round(y * (1 - t));
                p.width = Math.round(w + (root.getWidth() - w) * t);
                p.height = Math.round(h + (root.getHeight() - h) * t);
                view.setLayoutParams(p);
                card.setColor((Integer) mix.evaluate(t, TILE, FULL));
                card.setCornerRadius(w * 0.2f * (1 - t));
                label.setScaleX(0.4f + 0.6f * t);
                label.setScaleY(0.4f + 0.6f * t);
                label.setTranslationY(-a.px(120) * t);
                wait.setAlpha(Math.max(0, 2 * t - 1));
            }
        });
        grow.addListener(new AnimatorListenerAdapter() {
            boolean cancelled;

            @Override
            public void onAnimationCancel(Animator v) {
                cancelled = true;
            }

            @Override
            public void onAnimationEnd(Animator v) {
                if (!cancelled) then.run();
            }
        });
        root.addView(box, p);
        grow.start();
    }

    void showHelp() {
        if (box == null) return;
        help = true;
        pressed = false;
        TvHelp.fill(this, box);
    }

    /** Retour ferme toujours ; OK ferme l'aide. Un OK deja enfonce quand elle arrive ne compte pas. */
    void key(KeyEvent e) {
        boolean back = e.getKeyCode() == KeyEvent.KEYCODE_BACK;
        if (!back && !(help && Ui.isOk(e.getKeyCode()))) return;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) pressed = true;
        } else if (pressed) {
            hide();
        }
    }

    void hide() {
        help = pressed = false;
        if (box == null) return;
        Tuner.cancel();
        View old = box;
        box = null;
        grow.cancel();
        ((FrameLayout) old.getParent()).removeView(old);
    }

    TextView text(String s, int size) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextColor(0xFFFFFFFF);
        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, a.px(size));
        t.setIncludeFontPadding(false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        return t;
    }
}
