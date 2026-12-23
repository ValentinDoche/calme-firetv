package tv.calme.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Petits composants d'interface communs : cartes, lignes, pictogrammes. */
final class Ui {
    static final int CARD = 0xF4121A26;
    static final int FOCUS = 0x33FFFFFF;
    static final int TEXT = 0xFFFFFFFF;
    static final int DIM = 0xB8FFFFFF;
    static final int FAINT = 0x85FFFFFF;
    static final int DANGER = 0xFFFF8A80;

    static final int G_MOVE = 0, G_EDIT = 1, G_IMAGE = 2, G_HIDE = 3, G_SHOW = 4, G_TRASH = 5, G_INFO = 6,
            G_CHECK = 7, G_NEXT = 8, G_FOLDER = 9, G_UP = 10;

    final Context c;
    final float u;

    Ui(Context c) {
        this.c = c;
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        u = Math.min(m.widthPixels, m.heightPixels) / 1080f;
        Fonts.use(c);
    }

    int px(float v) {
        return Math.round(v * u);
    }

    static Typeface light() {
        return Fonts.light;
    }

    GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(px(radius));
        return g;
    }

    TextView text(CharSequence s, float size, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTypeface(Fonts.regular);
        // Chiffres alignes, pour les polices qui ont des chiffres elzeviriens.
        t.setFontFeatureSettings("lnum");
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView header(String s) {
        TextView t = text(s.toUpperCase(), 19, FAINT);
        t.setLetterSpacing(0.14f);
        t.setPadding(px(26), px(34), px(26), px(12));
        return t;
    }

    TextView note(String s) {
        TextView t = text(s, 22, DIM);
        t.setLineSpacing(px(6), 1f);
        t.setPadding(px(26), px(6), px(26), px(14));
        return t;
    }

    /** Ligne selectionnable : pictogramme facultatif, titre, valeur a droite. */
    static class Row extends LinearLayout {
        TextView title, value, note;
        ImageView image;

        Row(Context c) {
            super(c);
        }

        void setValue(String v) {
            value.setText(v == null ? "" : v);
        }

        /** Petite mention sous la valeur. */
        void setNote(String s) {
            note.setText(s);
            note.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
        }
    }

    Row row(String title, String value, Bitmap icon, int color, final Runnable onClick) {
        final Row r = new Row(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(px(26), px(8), px(26), px(8));
        r.setMinimumHeight(px(84));
        r.setFocusable(true);
        r.setFocusableInTouchMode(true);
        final GradientDrawable on = round(FOCUS, 18);
        r.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean f) {
                v.setBackground(f ? on : null);
            }
        });
        if (icon != null) {
            ImageView iv = new ImageView(c);
            iv.setImageBitmap(icon);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(icon.getWidth(), icon.getHeight());
            ilp.rightMargin = px(24);
            r.addView(iv, ilp);
            r.image = iv;
        }
        r.title = text(title, 27, color);
        r.title.setSingleLine(true);
        r.title.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(r.title, new LinearLayout.LayoutParams(0, -2, 1));
        r.value = text(value == null ? "" : value, 23, DIM);
        r.value.setSingleLine(true);
        r.value.setEllipsize(TextUtils.TruncateAt.END);
        r.value.setGravity(Gravity.END);
        r.value.setMaxWidth(px(380));
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(-2, -2);
        vlp.leftMargin = px(20);
        LinearLayout right = column();
        right.setGravity(Gravity.END);
        right.addView(r.value, new LinearLayout.LayoutParams(-2, -2));
        r.note = text("", 18, FAINT);
        r.note.setSingleLine(true);
        r.note.setVisibility(View.GONE);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(-2, -2);
        nlp.topMargin = px(5);
        right.addView(r.note, nlp);
        r.addView(right, vlp);
        if (onClick != null) {
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onClick.run();
                }
            });
        }
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return r;
    }

    static java.lang.ref.WeakReference<Dialog> lastCard;

    static void closeCard() {
        Dialog d = lastCard == null ? null : lastCard.get();
        try {
            if (d != null && d.isShowing()) d.dismiss();
        } catch (RuntimeException ignored) {
        }
    }

    /** Fenetre plein ecran assombrie, avec une carte centree qui defile si elle est trop haute. */
    Dialog card(Activity a, View content, int widthUnits) {
        Dialog d = new Dialog(a, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xB0000000);
        root.setPadding(0, px(60), 0, px(60));
        ScrollView scroll = new ScrollView(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setBackground(round(CARD, 30));
        scroll.setPadding(px(20), px(20), px(20), px(20));
        scroll.setClipToPadding(false);
        scroll.addView(content, new FrameLayout.LayoutParams(-1, -2));
        root.addView(scroll, new FrameLayout.LayoutParams(px(widthUnits), -2, Gravity.CENTER));
        d.setContentView(root);
        lastCard = new java.lang.ref.WeakReference<Dialog>(d);
        return d;
    }

    interface TextResult {
        /** value == null : retour a la valeur d'origine. */
        void done(String value);
    }

    /** Saisie d'un texte : champ, puis OK, valeur d'origine (facultatif), Annuler. */
    void prompt(Activity a, String title, String initial, String resetLabel, final TextResult cb) {
        LinearLayout col = column();
        TextView t = text(title, 32, TEXT);
        t.setTypeface(light());
        t.setPadding(px(26), px(14), px(26), px(22));
        col.addView(t);

        final EditText in = new EditText(a);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        in.setSingleLine(true);
        in.setText(initial == null ? "" : initial);
        in.setSelection(in.getText().length());
        in.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(30));
        in.setTextColor(TEXT);
        in.setTypeface(Fonts.regular);
        in.setBackground(round(0x26FFFFFF, 16));
        in.setPadding(px(26), px(22), px(26), px(22));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, -2);
        ilp.setMargins(px(10), 0, px(10), px(18));
        col.addView(in, ilp);

        final Dialog d = card(a, col, 820);
        col.addView(row(a.getString(R.string.confirm), null, glyph(G_CHECK, TEXT), TEXT, new Runnable() {
            @Override
            public void run() {
                d.dismiss();
                cb.done(in.getText().toString().trim());
            }
        }));
        if (resetLabel != null) {
            col.addView(row(resetLabel, null, null, TEXT, new Runnable() {
                @Override
                public void run() {
                    d.dismiss();
                    cb.done(null);
                }
            }));
        }
        col.addView(row(a.getString(R.string.cancel), null, null, DIM, new Runnable() {
            @Override
            public void run() {
                d.dismiss();
            }
        }));
        d.show();
        in.requestFocus();
    }

    /** Pictogramme au trait, dessine en code. */
    Bitmap glyph(int kind, int color) {
        int s = px(44);
        Bitmap b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(s * 0.075f);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        switch (kind) {
            case G_MOVE:
                line(path, s, .14f, .5f, .86f, .5f);
                line(path, s, .14f, .5f, .30f, .34f);
                line(path, s, .14f, .5f, .30f, .66f);
                line(path, s, .86f, .5f, .70f, .34f);
                line(path, s, .86f, .5f, .70f, .66f);
                break;
            case G_EDIT:
                line(path, s, .22f, .78f, .70f, .30f);
                line(path, s, .62f, .20f, .80f, .38f);
                line(path, s, .22f, .78f, .24f, .62f);
                line(path, s, .22f, .78f, .38f, .76f);
                break;
            case G_IMAGE:
                c.drawRoundRect(new RectF(s * .14f, s * .22f, s * .86f, s * .78f), s * .08f, s * .08f, p);
                c.drawCircle(s * .36f, s * .42f, s * .05f, p);
                path.moveTo(s * .16f, s * .70f);
                path.lineTo(s * .42f, s * .54f);
                path.lineTo(s * .58f, s * .66f);
                path.lineTo(s * .70f, s * .56f);
                path.lineTo(s * .84f, s * .68f);
                break;
            case G_HIDE:
            case G_SHOW:
                c.drawOval(new RectF(s * .10f, s * .30f, s * .90f, s * .70f), p);
                c.drawCircle(s * .5f, s * .5f, s * .10f, p);
                if (kind == G_HIDE) line(path, s, .20f, .84f, .80f, .16f);
                break;
            case G_TRASH:
                line(path, s, .20f, .28f, .80f, .28f);
                path.moveTo(s * .40f, s * .28f);
                path.lineTo(s * .42f, s * .17f);
                path.lineTo(s * .58f, s * .17f);
                path.lineTo(s * .60f, s * .28f);
                path.moveTo(s * .27f, s * .28f);
                path.lineTo(s * .32f, s * .84f);
                path.lineTo(s * .68f, s * .84f);
                path.lineTo(s * .73f, s * .28f);
                break;
            case G_INFO:
                c.drawCircle(s * .5f, s * .5f, s * .36f, p);
                line(path, s, .5f, .47f, .5f, .70f);
                line(path, s, .5f, .31f, .5f, .32f);
                break;
            case G_CHECK:
                path.moveTo(s * .20f, s * .52f);
                path.lineTo(s * .42f, s * .74f);
                path.lineTo(s * .80f, s * .28f);
                break;
            case G_NEXT:
                path.moveTo(s * .40f, s * .26f);
                path.lineTo(s * .64f, s * .50f);
                path.lineTo(s * .40f, s * .74f);
                break;
            case G_FOLDER:
                path.moveTo(s * .14f, s * .76f);
                path.lineTo(s * .14f, s * .26f);
                path.lineTo(s * .40f, s * .26f);
                path.lineTo(s * .48f, s * .36f);
                path.lineTo(s * .86f, s * .36f);
                path.lineTo(s * .86f, s * .76f);
                path.close();
                break;
            case G_UP:
                line(path, s, .5f, .22f, .5f, .78f);
                line(path, s, .5f, .22f, .28f, .44f);
                line(path, s, .5f, .22f, .72f, .44f);
                break;
            default:
                break;
        }
        c.drawPath(path, p);
        return b;
    }

    static void line(Path path, int s, float x1, float y1, float x2, float y2) {
        path.moveTo(s * x1, s * y1);
        path.lineTo(s * x2, s * y2);
    }

    static boolean isOk(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER
                || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER;
    }
}
