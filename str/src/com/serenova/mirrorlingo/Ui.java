package com.serenova.mirrorlingo;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 一套轻量的界面构件，避免引入 AndroidX。 */
public final class Ui {

    public static final int BG = 0xFF0B0E13;
    public static final int CARD = 0xFF151A22;
    public static final int CARD2 = 0xFF1C2230;
    public static final int TEXT = 0xFFE9EEF7;
    public static final int DIM = 0xFF8B96A8;
    public static final int ACCENT = 0xFF3D7BFF;
    public static final int GREEN = 0xFF2ED3A0;
    public static final int WARN = 0xFFFFB020;
    public static final int RED = 0xFFFF5C5C;
    public static final int LINE = 0xFF242C3A;

    private Ui() {}

    public static int dp(Context c, float v) {
        float d = c.getResources().getDisplayMetrics().density;
        return (int) (v * d + 0.5f);
    }

    public static GradientDrawable bg(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusDp);
        return g;
    }

    public static GradientDrawable bg(int color, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = bg(color, radiusDp);
        if (strokeDp > 0) g.setStroke((int) strokeDp, strokeColor);
        return g;
    }

    public static GradientDrawable gradient(int start, int end, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{start, end});
        g.setCornerRadius(radiusDp);
        return g;
    }

    public static TextView tv(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    public static TextView label(Context c, CharSequence s, float sp) {
        return tv(c, s, sp, DIM, false);
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static View space(Context c, int dp) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, dp)));
        return v;
    }

    public static View gap(Context c, int dp) {
        return space(c, dp);
    }

    public static View divider(Context c) {
        View v = new View(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.6f)));
        lp.topMargin = dp(c, 12);
        lp.bottomMargin = dp(c, 12);
        v.setLayoutParams(lp);
        v.setBackgroundColor(LINE);
        return v;
    }

    public static void pad(View v, int l, int t, int r, int b) {
        v.setPadding(l, t, r, b);
    }

    public static void margins(View v, int l, int t, int r, int b) {
        ViewGroup.LayoutParams p = v.getLayoutParams();
        if (p instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) p;
            m.setMargins(l, t, r, b);
            v.setLayoutParams(m);
        }
    }

    public static TextView pill(Context c, String text, int color, boolean filled) {
        TextView t = tv(c, text, 11, filled ? Color.WHITE : color, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 9), dp(c, 4), dp(c, 9), dp(c, 4));
        if (filled) {
            t.setBackground(bg(color, dp(c, 30)));
        } else {
            GradientDrawable g = bg(0x00000000, dp(c, 30), color, 1);
            t.setBackground(g);
        }
        return t;
    }

    public static EditText field(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setTextSize(14);
        e.setTextColor(TEXT);
        e.setHintTextColor(0xFF6B7688);
        e.setBackground(bg(CARD2, dp(c, 12), LINE, 1));
        e.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        e.setSingleLine(true);
        e.setIncludeFontPadding(false);
        return e;
    }

    public static TextView button(Context c, String text, int fill, int textColor) {
        TextView t = tv(c, text, 14, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(bg(fill, dp(c, 14)));
        t.setPadding(dp(c, 16), dp(c, 12), dp(c, 16), dp(c, 12));
        t.setClickable(true);
        return t;
    }

    public static TextView sectionTitle(Context c, String text) {
        TextView t = tv(c, text, 12, 0xFF6F7B8F, true);
        t.setLetterSpacing(0.08f);
        return t;
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(bg(CARD, dp(c, 20), LINE, 1));
        l.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        return l;
    }

    public static TextView chip(Context c, String text) {
        TextView t = tv(c, text, 13, DIM, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
        t.setBackground(bg(CARD2, dp(c, 12)));
        t.setClickable(true);
        return t;
    }

    public static void setChipSelected(TextView t, boolean selected, int accent) {
        Context c = t.getContext();
        t.setTextColor(selected ? Color.WHITE : DIM);
        t.setBackground(selected
                ? bg(accent, dp(c, 12))
                : bg(CARD2, dp(c, 12), LINE, 1));
    }

    public static void setSwitchLook(android.widget.Switch s) {
        s.setTextSize(14);
        s.setTextColor(TEXT);
        s.setShowText(false);
    }
}
