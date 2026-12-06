package com.serenova.mirrorlingo;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 简易启动动画：logo 弹入 + 名称淡入，然后进入主界面。 */
public class SplashActivity extends Activity {

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean jumped;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        setContentView(build());

        main.postDelayed(new Runnable() {
            @Override public void run() { go(); }
        }, 1150);
    }

    private View build() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Ui.BG);

        LinearLayout col = Ui.col(this);
        col.setGravity(Gravity.CENTER_HORIZONTAL);

        final TextView logo = Ui.tv(this, "译", 34, Color.WHITE, true);
        logo.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF4C8DFF, 0xFF1B4FD8});
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(Ui.dp(this, 1.5f), 0x55FFFFFF);
        logo.setBackground(bg);
        logo.setAlpha(0f);
        logo.setScaleX(0.55f);
        logo.setScaleY(0.55f);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                Ui.dp(this, 84), Ui.dp(this, 84));
        col.addView(logo, llp);

        final TextView title = Ui.tv(this, "镜译", 22, Ui.TEXT, true);
        title.setGravity(Gravity.CENTER);
        title.setAlpha(0f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 18);
        col.addView(title, tlp);

        final TextView sub = Ui.tv(this, "MirrorLingo · 屏幕 / 漫画实时翻译", 12, Ui.DIM, false);
        final TextView author = Ui.tv(this, "镜译 MirrorLingo · 作者 静元子SereNova · AI 合作开发", 11, 0xFF6F7B8F, false);
        sub.setAlpha(0f);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 6);
        col.addView(sub, slp);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = Ui.dp(this, 10);
        col.addView(author, alp);

        final View line = new View(this);
        GradientDrawable lg = new GradientDrawable();
        lg.setColor(0xFF3D7BFF);
        lg.setCornerRadius(Ui.dp(this, 2));
        line.setBackground(lg);
        line.setAlpha(0f);
        final LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(Ui.dp(this, 0), Ui.dp(this, 2));
        lineLp.topMargin = Ui.dp(this, 22);
        col.addView(line, lineLp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.CENTER;
        root.addView(col, clp);

        TextView footer = Ui.tv(this, "1.0.1", 11, 0xFF4D5769, false);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        flp.bottomMargin = Ui.dp(this, 40);
        root.addView(footer, flp);

        // 动画：logo 弹入 → 标题/副标题淡入 → 蓝线展开
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(520).setInterpolator(new DecelerateInterpolator(1.6f)).start();
        title.animate().alpha(1f).setStartDelay(180).setDuration(420).start();
        sub.animate().alpha(1f).setStartDelay(300).setDuration(420).start();
        main.postDelayed(new Runnable() {
            @Override public void run() {
                line.setAlpha(1f);
                line.animate().setDuration(0).start();
                android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(0, Ui.dp(SplashActivity.this, 64));
                va.setDuration(360);
                va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                    @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                        lineLp.width = (int) a.getAnimatedValue();
                        line.setLayoutParams(lineLp);
                    }
                });
                va.start();
            }
        }, 380);
        return root;
    }

    private void go() {
        if (jumped) return;
        jumped = true;
        Intent i = new Intent(this, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override public void onBackPressed() {
        go();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        main.removeCallbacksAndMessages(null);
    }
}
