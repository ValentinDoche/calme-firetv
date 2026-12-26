package tv.calme.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * La tele n'a pas repondu : explique comment passer sur la TNT avec sa propre telecommande.
 * Le dessin reprend la disposition des touches de la telecommande TCL ; les numeros suivent les etapes.
 */
final class TvHelp {

    /** A la place d'un numero : la touche Home de la telecommande Fire TV. */
    static final int HOME = -1;
    static final int BACK = 0xFF0A1626, YELLOW = 0xFFFFD23F, KEY = 0xFF3A3F47, DARK = 0xFF14181E;

    static void fill(Loading l, FrameLayout box) {
        MainActivity a = l.a;
        box.removeAllViews();
        box.setBackgroundColor(BACK);

        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = l.text(a.getString(R.string.help_title), 80);
        title.setGravity(Gravity.START);
        list.addView(title, row(a, 0));
        int[] steps = {R.string.help_1, R.string.help_2, R.string.help_3, R.string.help_4};
        for (int i = 0; i < steps.length; i++) list.addView(line(l, i + 1, steps[i], 58), row(a, i == 0 ? 44 : 32));
        View rule = new View(a);
        rule.setBackgroundColor(0xFF6B85AD);
        LinearLayout.LayoutParams rl = row(a, 40);
        rl.height = a.px(4);
        list.addView(rule, rl);
        list.addView(line(l, HOME, R.string.help_back, 46), row(a, 30));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(a.px(1130), -1);
        lp.leftMargin = a.px(100);
        box.addView(list, lp);

        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(a.px(520), -1, Gravity.END);
        rp.rightMargin = a.px(100);
        box.addView(new Drawing(a, 0), rp);
    }

    static View line(Loading l, int number, int text, int size) {
        MainActivity a = l.a;
        LinearLayout line = new LinearLayout(a);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(new Drawing(a, number), new LinearLayout.LayoutParams(a.px(110), a.px(110)));
        TextView t = l.text(a.getString(text), size);
        t.setSingleLine(false);
        t.setGravity(Gravity.START);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.leftMargin = a.px(36);
        line.addView(t, tp);
        return line;
    }

    static LinearLayout.LayoutParams row(MainActivity a, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = a.px(top);
        return p;
    }

    /** Une pastille numerotee, ou la telecommande entiere (numero 0). */
    static final class Drawing extends View {
        final int number;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF r = new RectF();

        Drawing(Context c, int number) {
            super(c);
            this.number = number;
        }

        @Override
        protected void onDraw(Canvas c) {
            if (number == HOME) {
                home(c, getWidth());
                return;
            }
            if (number > 0) {
                badge(c, number, getWidth() / 2f, getHeight() / 2f, getWidth() / 2f);
                return;
            }
            // Unites : pixels de la telecommande reelle vue de face, 262 de large. Haut et bas coupes.
            float s = getWidth() / 262f;
            c.translate(0, getHeight() / 2f - 662 * s);
            c.scale(s, s);
            p.setStyle(Paint.Style.FILL);
            p.setColor(DARK);
            c.drawRect(8, 300, 254, 1100, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3);
            p.setColor(0xFF6B85AD);
            c.drawLine(8, 300, 8, 1100, p);
            c.drawLine(254, 300, 254, 1100, p);

            key(c, 61, 483, 54, 130, KEY);
            key(c, 134, 447, 54, 54, KEY);
            key(c, 134, 519, 54, 54, KEY);
            key(c, 207, 483, 54, 130, KEY);
            text(c, "+", 61, 450, 40, 0xFF9AA4B2);
            text(c, "\u2212", 61, 518, 40, 0xFF9AA4B2);
            text(c, "P", 207, 483, 28, 0xFF9AA4B2);
            // Touches claires, comme sur la vraie.
            key(c, 61, 590, 54, 50, 0xFF8D949E);
            key(c, 207, 590, 54, 50, 0xFF8D949E);
            key(c, 61, 736, 54, 50, 0xFF8D949E);
            key(c, 61, 806, 54, 34, KEY);
            key(c, 134, 836, 54, 92, KEY);
            key(c, 207, 806, 54, 34, KEY);
            key(c, 61, 862, 54, 34, KEY);
            key(c, 207, 862, 54, 34, KEY);
            text(c, "EXIT", 61, 806, 17, 0xFF9AA4B2);
            text(c, "GUIDE", 134, 836, 16, 0xFF9AA4B2);
            text(c, "TEXT", 207, 806, 17, 0xFF9AA4B2);

            // Etape 3 : les quatre fleches. Etape 4 : OK, au milieu. Etape 2 : Source, en bas a droite.
            key(c, 134, 590, 54, 50, YELLOW);
            key(c, 134, 736, 54, 50, YELLOW);
            key(c, 57, 663, 46, 54, YELLOW);
            key(c, 211, 663, 46, 54, YELLOW);
            arrow(c, 134, 594, 0);
            arrow(c, 211, 663, 90);
            arrow(c, 134, 732, 180);
            arrow(c, 57, 663, 270);
            key(c, 134, 663, 74, 62, YELLOW);
            text(c, "OK", 134, 663, 34, DARK);
            key(c, 207, 738, 58, 54, YELLOW);
            source(c, 207, 738);
            badge(c, 2, 238, 768, 19);
            badge(c, 3, 134, 558, 19);
            badge(c, 4, 172, 632, 19);
        }

        /** Une touche ronde avec une maison, comme sur la telecommande Fire TV. */
        void home(Canvas c, float w) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(w / 2, w / 2, w / 2, p);
            p.setColor(DARK);
            c.drawCircle(w / 2, w / 2, w * 0.44f, p);
            Path h = new Path();
            h.moveTo(w * 0.27f, w * 0.5f);
            h.lineTo(w * 0.5f, w * 0.28f);
            h.lineTo(w * 0.73f, w * 0.5f);
            h.moveTo(w * 0.34f, w * 0.45f);
            h.lineTo(w * 0.34f, w * 0.7f);
            h.lineTo(w * 0.66f, w * 0.7f);
            h.lineTo(w * 0.66f, w * 0.45f);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(w * 0.055f);
            p.setStrokeJoin(Paint.Join.ROUND);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFFFFFFFF);
            c.drawPath(h, p);
        }

        void key(Canvas c, float x, float y, float w, float h, int color) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            r.set(x - w / 2, y - h / 2, x + w / 2, y + h / 2);
            c.drawRoundRect(r, 9, 9, p);
        }

        void text(Canvas c, String s, float x, float y, float size, int color) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            p.setTextSize(size);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            c.drawText(s, x, y - (p.ascent() + p.descent()) / 2, p);
        }

        void arrow(Canvas c, float x, float y, float angle) {
            Path t = new Path();
            t.moveTo(0, -12);
            t.lineTo(12, 9);
            t.lineTo(-12, 9);
            t.close();
            c.save();
            c.translate(x, y);
            c.rotate(angle);
            p.setStyle(Paint.Style.FILL);
            p.setColor(DARK);
            c.drawPath(t, p);
            c.restore();
        }

        /** Le signe de la touche Source : une fleche qui entre dans un cadre. */
        void source(Canvas c, float x, float y) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f);
            p.setColor(DARK);
            Path f = new Path();
            f.moveTo(x - 10, y - 7);
            f.lineTo(x - 10, y - 14);
            f.lineTo(x + 17, y - 14);
            f.lineTo(x + 17, y + 14);
            f.lineTo(x - 10, y + 14);
            f.lineTo(x - 10, y + 7);
            f.moveTo(x - 20, y);
            f.lineTo(x + 8, y);
            f.moveTo(x + 1, y - 7);
            f.lineTo(x + 8, y);
            f.lineTo(x + 1, y + 7);
            c.drawPath(f, p);
        }

        void badge(Canvas c, int n, float x, float y, float radius) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            c.drawCircle(x, y, radius, p);
            p.setColor(0xFF174EA6);
            c.drawCircle(x, y, radius * 0.88f, p);
            text(c, String.valueOf(n), x, y, radius * 1.25f, 0xFFFFFFFF);
        }
    }
}
