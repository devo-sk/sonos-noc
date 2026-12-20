package sk.devo.app.sonosnoc;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Material 3 building blocks drawn with platform classes only. */
final class Ui {
    final Context c;
    final boolean dark;
    final int bg, surface, surfaceHigh, text, subtle, outline, primary, onPrimary,
            container, onContainer, secondary, onSecondary;

    Ui(Context c) {
        this.c = c;
        dark = (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        // Material You: wallpaper colors on Android 12+, baseline M3 palette otherwise
        primary = pick("accent1_200", "accent1_600", 0xFFD0BCFF, 0xFF6750A4);
        onPrimary = pick("accent1_800", "accent1_0", 0xFF381E72, 0xFFFFFFFF);
        container = pick("accent1_700", "accent1_100", 0xFF4F378B, 0xFFEADDFF);
        onContainer = pick("accent1_100", "accent1_900", 0xFFEADDFF, 0xFF21005D);
        secondary = pick("accent2_700", "accent2_100", 0xFF4A4458, 0xFFE8DEF8);
        onSecondary = pick("accent2_100", "accent2_900", 0xFFE8DEF8, 0xFF1D192B);
        bg = pick("neutral1_900", "neutral1_10", 0xFF141218, 0xFFFEF7FF);
        surface = mix(bg, primary, dark ? 0.06f : 0.05f);
        surfaceHigh = mix(bg, primary, dark ? 0.12f : 0.10f);
        text = pick("neutral1_100", "neutral1_900", 0xFFE6E0E9, 0xFF1D1B20);
        subtle = pick("neutral2_200", "neutral2_700", 0xFFCAC4D0, 0xFF49454F);
        outline = pick("neutral2_400", "neutral2_500", 0xFF938F99, 0xFF79747E);
    }

    private int pick(String night, String day, int nightFallback, int dayFallback) {
        if (Build.VERSION.SDK_INT >= 31) {
            int id = c.getResources().getIdentifier("system_" + (dark ? night : day), "color", "android");
            if (id != 0) return c.getColor(id);
        }
        return dark ? nightFallback : dayFallback;
    }

    private static int mix(int a, int b, float t) {
        int r = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) {
            int x = (a >> s) & 255, y = (b >> s) & 255;
            r |= Math.round(x + (y - x) * t) << s;
        }
        return r;
    }

    int dp(float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    GradientDrawable shape(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    /** Background with a touch ripple. */
    void press(View v, int color, float radius, Runnable action) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf((text & 0xFFFFFF) | 0x33000000),
                shape(color, radius), shape(0xFFFFFFFF, radius)));
        v.setClickable(true);
        v.setFocusable(true);
        final Runnable r = action;
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View x) { r.run(); }
        });
    }

    TextView label(String s, float sp, int color, boolean medium) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (medium) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    TextView button(String s, int fill, int ink, float radius, Runnable action) {
        TextView t = label(s, 16, ink, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(56));
        t.setPadding(dp(20), dp(8), dp(20), dp(8));
        press(t, fill, radius, action);
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card(int color) {
        LinearLayout l = column();
        l.setBackground(shape(color, 28));
        l.setPadding(dp(20), dp(20), dp(20), dp(20));
        return l;
    }

    static void add(LinearLayout parent, View child, int topMargin) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = topMargin;
        parent.addView(child, p);
    }

    /** Adds equally wide children side by side. */
    void split(LinearLayout row, View a, View b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        row.addView(a, p);
        LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(0, -2, 1);
        q.leftMargin = dp(8);
        row.addView(b, q);
    }

    /** M3 dialog with title, content and text buttons. */
    Dialog dialog(String title, View content, final Runnable ok) {
        return dialog(title, content, "OK", ok);
    }

    Dialog dialog(String title, View content, String okLabel, final Runnable ok) {
        final Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = card(surfaceHigh);
        if (title != null) add(box, label(title, 24, text, false), 0);
        add(box, content, title != null ? dp(20) : 0);
        LinearLayout buttons = row();
        buttons.setGravity(Gravity.END);
        buttons.addView(button(c.getString(R.string.cancel), 0, primary, 28, new Runnable() {
            public void run() { d.dismiss(); }
        }));
        buttons.addView(button(okLabel, 0, primary, 28, new Runnable() {
            public void run() {
                d.dismiss();
                ok.run();
            }
        }));
        add(box, buttons, dp(12));
        d.setContentView(box);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        int screen = c.getResources().getDisplayMetrics().widthPixels;
        d.getWindow().setLayout(Math.min(dp(360), screen - dp(32)), ViewGroup.LayoutParams.WRAP_CONTENT);
        return d;
    }

    /** Material 3 switch. */
    static final class M3Switch extends CompoundButton {
        private final Ui ui;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        M3Switch(Ui ui) {
            super(ui.c);
            this.ui = ui;
            setClickable(true);
            setFocusable(true);
        }

        @Override
        protected void onMeasure(int w, int h) {
            setMeasuredDimension(ui.dp(52), ui.dp(48));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean on = isChecked();
            float top = (getHeight() - ui.dp(32)) / 2f, r = ui.dp(16), mid = getHeight() / 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(on ? ui.primary : ui.surfaceHigh);
            canvas.drawRoundRect(0, top, ui.dp(52), top + ui.dp(32), r, r, paint);
            if (!on) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(ui.dp(2));
                paint.setColor(ui.outline);
                canvas.drawRoundRect(ui.dp(1), top + ui.dp(1), ui.dp(51), top + ui.dp(31), r, r, paint);
                paint.setStyle(Paint.Style.FILL);
            }
            paint.setColor(on ? ui.onPrimary : ui.outline);
            canvas.drawCircle(on ? ui.dp(36) : ui.dp(16), mid, ui.dp(on ? 12 : 8), paint);
        }
    }
}
