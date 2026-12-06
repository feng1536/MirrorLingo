package com.serenova.mirrorlingo;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 悬浮气泡、译文面板和原位覆盖层。 */
public class Overlay {

    public interface Callback {
        void onTranslateNow();
        void onToggleAuto();
        void onToggleInPlace();
        void onOpenSettings();
        void onStopService();
        void onTogglePause();
        void onAdjustFont(int delta);
        void onAdjustBox(int delta);
        void onAdjustAlpha(int delta);
        void onClearTranslations();
    }

    private final Context ctx;
    private final WindowManager wm;
    private final Callback cb;
    private final Handler main = new Handler(Looper.getMainLooper());

    private TextView bubble;
    private WindowManager.LayoutParams bubbleLp;

    private FrameLayout panelHost;
    private LinearLayout panelCard;
    private LinearLayout panelItems;
    private ScrollView panelScroll;
    private TextView panelPill;
    private TextView panelNote;
    private TextView panelTitle;
    private List<String> lastOrig = new ArrayList<>();
    private List<String> lastTrans = new ArrayList<>();

    private LinearLayout menu;
    private long menuShownAt;

    private InPlaceView inplace;
    private boolean inPlaceOn;

    private int screenW;
    private int screenH;

    public Overlay(Context ctx, Callback cb) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        this.cb = cb;
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
    }

    public int screenWidth() { return screenW; }
    public int screenHeight() { return screenH; }

    public void refreshScreenSize() {
        DisplayMetrics dm = new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(dm);
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
    }

    private int dp(float v) { return Ui.dp(ctx, v); }

    // ---------------- 气泡 ----------------

    public void showBubble() {
        if (bubble != null) {
            if (bubble.getParent() == null) {
                try { wm.addView(bubble, bubbleLp); } catch (Exception ignored) {}
            }
            return;
        }
        bubble = new TextView(ctx);
        bubble.setText("译");
        bubble.setTextSize(20);
        bubble.setTextColor(Color.WHITE);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF3D7BFF, 0xFF1B4FD8});
        bg.setShape(GradientDrawable.OVAL);
        bg.setStroke(dp(1.5f), 0x55FFFFFF);
        bubble.setBackground(bg);
        bubble.setElevation(dp(10));

        bubbleLp = new WindowManager.LayoutParams(dp(58), dp(58),
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        bubbleLp.gravity = Gravity.TOP | Gravity.START;
        bubbleLp.x = screenW - dp(74);
        bubbleLp.y = (int) (screenH * 0.62f);

        final float slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        final int[] start = new int[2];
        final float[] down = new float[2];
        final boolean[] moved = new boolean[1];
        final boolean[] longFired = new boolean[1];
        final Runnable longPress = new Runnable() {
            @Override public void run() {
                longFired[0] = true;
                showMenu();
            }
        };

        bubble.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        start[0] = bubbleLp.x;
                        start[1] = bubbleLp.y;
                        down[0] = e.getRawX();
                        down[1] = e.getRawY();
                        moved[0] = false;
                        longFired[0] = false;
                        v.setAlpha(0.75f);
                        main.postDelayed(longPress, 520);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dx = e.getRawX() - down[0];
                        float dy = e.getRawY() - down[1];
                        if (!moved[0] && Math.hypot(dx, dy) > slop) {
                            moved[0] = true;
                            main.removeCallbacks(longPress);
                        }
                        if (moved[0]) {
                            bubbleLp.x = (int) (start[0] + dx);
                            bubbleLp.y = (int) (start[1] + dy);
                            clampBubble();
                            try { wm.updateViewLayout(bubble, bubbleLp); } catch (Exception ignored) {}
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        main.removeCallbacks(longPress);
                        v.setAlpha(1f);
                        if (!moved[0] && !longFired[0]) {
                            cb.onTranslateNow();
                        } else if (moved[0]) {
                            snapBubble();
                        }
                        return true;
                }
                return false;
            }
        });

        try {
            wm.addView(bubble, bubbleLp);
        } catch (Exception e) {
            bubble = null;
            throw new RuntimeException("悬浮窗权限不可用，请在设置里允许显示在其他应用上层");
        }
    }

    private void clampBubble() {
        bubbleLp.x = Math.max(0, Math.min(bubbleLp.x, screenW - bubbleLp.width));
        bubbleLp.y = Math.max(dp(4), Math.min(bubbleLp.y, screenH - bubbleLp.height - dp(4)));
    }

    private void snapBubble() {
        clampBubble();
        int left = bubbleLp.x;
        int right = screenW - bubbleLp.width;
        bubbleLp.x = left + bubbleLp.width / 2 < screenW / 2 ? dp(6) : right - dp(6);
        try { wm.updateViewLayout(bubble, bubbleLp); } catch (Exception ignored) {}
    }

    public void setBubbleText(final String s) {
        main.post(new Runnable() {
            @Override public void run() {
                if (bubble != null) bubble.setText(s);
            }
        });
    }

    public void removeBubble() {
        if (bubble != null && bubble.getParent() != null) {
            try { wm.removeView(bubble); } catch (Exception ignored) {}
        }
        bubble = null;
    }

    private void bringBubbleToFront() {
        if (bubble == null) return;
        try {
            if (bubble.getParent() != null) wm.removeView(bubble);
            wm.addView(bubble, bubbleLp);
        } catch (Exception ignored) {}
    }

    // ---------------- 菜单 ----------------

    public void showMenu() {
        hideMenu();
        final LinearLayout m = Ui.col(ctx);
        m.setBackground(Ui.bg(0xF21A2130, dp(16), 0xFF2E3849, 1));
        m.setPadding(dp(4), dp(6), dp(4), dp(6));
        m.setElevation(dp(12));

        addMenuItem(m, "立即翻译", new Runnable() { public void run() { hideMenu(); cb.onTranslateNow(); } });
        addMenuItem(m, paused ? "继续翻译" : "暂停翻译",
                new Runnable() { public void run() { hideMenu(); cb.onTogglePause(); } });
        addMenuItem(m, "清除译文", new Runnable() { public void run() { hideMenu(); cb.onClearTranslations(); } });
        addMenuItem(m, Prefs.autoScan(ctx) ? "自动扫描：开" : "自动扫描：关",
                new Runnable() { public void run() { hideMenu(); cb.onToggleAuto(); } });
        addMenuItem(m, "字体 " + pct(Prefs.fontScale(ctx)) + "  ＋",
                new Runnable() { public void run() { cb.onAdjustFont(+1); showMenuAgain(); } });
        addMenuItem(m, "字体 " + pct(Prefs.fontScale(ctx)) + "  －",
                new Runnable() { public void run() { cb.onAdjustFont(-1); showMenuAgain(); } });
        addMenuItem(m, "框大小 " + pct(Prefs.boxScale(ctx)) + "  ＋",
                new Runnable() { public void run() { cb.onAdjustBox(+1); showMenuAgain(); } });
        addMenuItem(m, "框大小 " + pct(Prefs.boxScale(ctx)) + "  －",
                new Runnable() { public void run() { cb.onAdjustBox(-1); showMenuAgain(); } });
        addMenuItem(m, "透明度 " + pct(Prefs.boxAlpha(ctx)) + "  ＋",
                new Runnable() { public void run() { cb.onAdjustAlpha(+1); showMenuAgain(); } });
        addMenuItem(m, "透明度 " + pct(Prefs.boxAlpha(ctx)) + "  －",
                new Runnable() { public void run() { cb.onAdjustAlpha(-1); showMenuAgain(); } });
        addMenuItem(m, Prefs.inPlace(ctx) ? "原位覆盖：开" : "原位覆盖：关",
                new Runnable() { public void run() { hideMenu(); cb.onToggleInPlace(); } });
        addMenuItem(m, "打开设置", new Runnable() { public void run() { hideMenu(); cb.onOpenSettings(); } });
        addMenuItem(m, "关闭翻译", new Runnable() { public void run() { hideMenu(); cb.onStopService(); } });

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(176), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        int x = bubbleLp.x;
        int y = bubbleLp.y + dp(64);
        if (y + dp(520) > screenH) y = Math.max(dp(8), bubbleLp.y - dp(520));
        if (x + dp(176) > screenW) x = screenW - dp(184);
        lp.x = Math.max(dp(4), x);
        lp.y = y;
        try {
            wm.addView(m, lp);
            menu = m;
            menuShownAt = System.currentTimeMillis();
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (System.currentTimeMillis() - menuShownAt >= 7000) hideMenu();
                }
            }, 7200);
        } catch (Exception ignored) {}
    }

    private void addMenuItem(LinearLayout parent, String text, final Runnable action) {
        TextView t = Ui.tv(ctx, text, 14, Ui.TEXT, false);
        t.setPadding(dp(14), dp(11), dp(14), dp(11));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { action.run(); }
        });
        parent.addView(t);
    }

    public void hideMenu() {
        if (menu != null && menu.getParent() != null) {
            try { wm.removeView(menu); } catch (Exception ignored) {}
        }
        menu = null;
    }

    public boolean isMenuShowing() { return menu != null; }

    private boolean paused;

    public void setPaused(boolean p) { paused = p; }

    private static String pct(float v) { return Math.round(v * 100) + "%"; }

    private void showMenuAgain() {
        main.postDelayed(new Runnable() {
            @Override public void run() { showMenu(); }
        }, 30);
    }

    public void invalidateInPlace() {
        if (inplace != null) inplace.invalidate();
    }

    /** 手动清除屏幕上的所有译文（原位框 + 底部面板），气泡保留。 */
    public void clearTranslations() {
        hidePanel();
        hideInPlace();
        inPlaceOn = false;
    }

    // ---------------- 结果面板 ----------------

    private void ensurePanel() {
        if (panelHost != null) return;
        panelHost = new FrameLayout(ctx);
        panelHost.setPadding(dp(10), dp(10), dp(10), dp(10));

        panelCard = Ui.col(ctx);
        panelCard.setBackground(Ui.bg(0xF5161D29, dp(20), 0xFF2A3344, 1));
        panelCard.setPadding(dp(16), dp(14), dp(16), dp(10));
        panelCard.setElevation(dp(14));

        LinearLayout head = Ui.row(ctx);
        panelTitle = Ui.tv(ctx, "屏幕翻译", 14, Ui.TEXT, true);
        head.addView(panelTitle);
        panelPill = Ui.pill(ctx, "DeepSeek", Ui.ACCENT, false);
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pillLp.leftMargin = dp(8);
        head.addView(panelPill, pillLp);
        View flex = new View(ctx);
        head.addView(flex, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView close = Ui.tv(ctx, "×", 22, Ui.DIM, false);
        close.setPadding(dp(10), dp(0), dp(4), dp(0));
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { hidePanel(); }
        });
        head.addView(close);
        panelCard.addView(head);

        panelNote = Ui.tv(ctx, "", 11, Ui.DIM, false);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteLp.topMargin = dp(4);
        noteLp.leftMargin = dp(2);
        panelCard.addView(panelNote, noteLp);

        panelScroll = new ScrollView(ctx);
        panelScroll.setVerticalScrollBarEnabled(false);
        panelScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        panelItems = Ui.col(ctx);
        panelScroll.addView(panelItems, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = dp(8);
        panelCard.addView(panelScroll, scrollLp);

        LinearLayout foot = Ui.row(ctx);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(8);
        TextView copy = Ui.tv(ctx, "复制全部", 12, Ui.ACCENT, true);
        copy.setPadding(dp(8), dp(8), dp(14), dp(8));
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { copyAll(); }
        });
        foot.addView(copy);
        TextView again = Ui.tv(ctx, "重新识别", 12, Ui.DIM, true);
        again.setPadding(dp(8), dp(8), dp(8), dp(8));
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cb.onTranslateNow(); }
        });
        foot.addView(again);
        View flex2 = new View(ctx);
        foot.addView(flex2, new LinearLayout.LayoutParams(0, 1, 1f));
        TextView inPlace = Ui.tv(ctx, Prefs.inPlace(ctx) ? "原位：开" : "原位：关", 12, Ui.DIM, true);
        inPlace.setPadding(dp(8), dp(8), dp(8), dp(8));
        inPlace.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cb.onToggleInPlace(); }
        });
        foot.addView(inPlace);
        panelCard.addView(foot, footLp);

        panelHost.addView(panelCard, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM;
        lp.y = dp(12);
        try {
            wm.addView(panelHost, lp);
        } catch (Exception e) {
            panelHost = null;
            return;
        }
        bringBubbleToFront();
    }

    public void showResult(List<String> orig, List<String> trans, String engineLabel,
                           int engineColor, String note) {
        ensurePanel();
        if (panelHost == null) return;
        lastOrig = new ArrayList<>(orig);
        lastTrans = new ArrayList<>(trans);

        panelPill.setText(engineLabel);
        panelPill.setTextColor(engineColor);
        GradientDrawable pg = Ui.bg(0x00000000, dp(30), engineColor, 1);
        panelPill.setBackground(pg);
        panelNote.setText(note);

        panelItems.removeAllViews();
        int count = Math.min(orig.size(), trans.size());
        for (int i = 0; i < count; i++) {
            String o = orig.get(i);
            String t = trans.get(i);
            if (o == null || o.trim().isEmpty()) continue;
            LinearLayout item = Ui.col(ctx);
            item.setPadding(0, dp(9), 0, dp(11));
            TextView ot = Ui.tv(ctx, o, 12, 0xFF7C8799, false);
            ot.setMaxLines(3);
            ot.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.addView(ot);
            TextView tt = Ui.tv(ctx, t == null || t.trim().isEmpty() ? "（同原文）" : t, 15, Ui.TEXT, false);
            tt.setLineSpacing(dp(2), 1f);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(4);
            item.addView(tt, tlp);
            panelItems.addView(item);
            if (i < count - 1) {
                View line = new View(ctx);
                line.setBackgroundColor(0xFF232C3A);
                panelItems.addView(line, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1));
            }
        }
        if (panelItems.getChildCount() == 0) {
            TextView empty = Ui.tv(ctx, "没有识别到可翻译的文字", 14, Ui.DIM, false);
            empty.setPadding(0, dp(16), 0, dp(16));
            panelItems.addView(empty);
        }
        fitPanelHeight();
        panelHost.setVisibility(View.VISIBLE);
        bringBubbleToFront();
    }

    private void fitPanelHeight() {
        int maxH = (int) (screenH * 0.44f);
        int width = Math.max(dp(200), screenW - dp(40));
        panelItems.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int h = panelItems.getMeasuredHeight();
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) panelScroll.getLayoutParams();
        lp.height = Math.min(h, maxH);
        panelScroll.setLayoutParams(lp);
    }

    public void showError(String message) {
        ensurePanel();
        if (panelHost == null) return;
        lastOrig = new ArrayList<>();
        lastTrans = new ArrayList<>();
        panelPill.setText("失败");
        panelPill.setTextColor(Ui.RED);
        panelPill.setBackground(Ui.bg(0x00000000, dp(30), Ui.RED, 1));
        panelNote.setText("点气泡再试一次");
        panelItems.removeAllViews();
        TextView t = Ui.tv(ctx, message, 14, 0xFFFFB4B4, false);
        t.setPadding(0, dp(14), 0, dp(14));
        t.setLineSpacing(dp(2), 1f);
        panelItems.addView(t);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) panelScroll.getLayoutParams();
        lp.height = LinearLayout.LayoutParams.WRAP_CONTENT;
        panelScroll.setLayoutParams(lp);
        panelHost.setVisibility(View.VISIBLE);
        bringBubbleToFront();
    }

    public void hidePanel() {
        if (panelHost != null && panelHost.getParent() != null) {
            try { wm.removeView(panelHost); } catch (Exception ignored) {}
        }
        panelHost = null;
        panelCard = null;
        panelScroll = null;
        panelItems = null;
    }

    private void copyAll() {
        if (lastOrig.isEmpty()) return;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lastTrans.size(); i++) {
            if (i < lastOrig.size()) sb.append(lastOrig.get(i)).append('\n');
            sb.append(lastTrans.get(i)).append("\n\n");
        }
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("translation", sb.toString().trim()));
            android.widget.Toast.makeText(ctx, "已复制译文", android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {}
    }

    // ---------------- 原位覆盖 ----------------

    public void showInPlace(List<Rect> boxes, List<String> texts, int bmpW, int bmpH) {
        showInPlace(boxes, texts, bmpW, bmpH, null, 0);
    }

    public void showInPlace(List<Rect> boxes, List<String> texts, int bmpW, int bmpH, Bitmap frame) {
        showInPlace(boxes, texts, bmpW, bmpH, frame, 0);
    }

    public void showInPlace(List<Rect> boxes, List<String> texts, int bmpW, int bmpH,
                            Bitmap frame, int baseLineH) {
        inPlaceOn = true;
        if (inplace == null) {
            inplace = new InPlaceView(ctx);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            try {
                wm.addView(inplace, lp);
            } catch (Exception e) {
                inplace = null;
                return;
            }
        }
        inplace.setData(boxes, texts, bmpW, bmpH, screenW, screenH, frame, baseLineH);
        inplace.setVisibility(View.VISIBLE);
        bringBubbleToFront();
    }

    public void hideInPlace() {
        inPlaceOn = false;
        if (inplace != null && inplace.getParent() != null) {
            try { wm.removeView(inplace); } catch (Exception ignored) {}
        }
        inplace = null;
    }

    public boolean isInPlace() { return inPlaceOn; }

    /** 把自家窗口（气泡/原位译文/面板/菜单）在某一帧坐标系里的矩形收集起来。 */
    public void collectOccluders(int frameW, int frameH, List<Rect> out) {
        float sx = frameW / (float) Math.max(1, screenW);
        float sy = frameH / (float) Math.max(1, screenH);
        if (bubble != null && bubble.getVisibility() == View.VISIBLE && bubbleLp != null) {
            out.add(new Rect((int) (bubbleLp.x * sx), (int) (bubbleLp.y * sy),
                    (int) ((bubbleLp.x + bubbleLp.width) * sx),
                    (int) ((bubbleLp.y + bubbleLp.height) * sy)));
        }
        if (inplace != null && inplace.getVisibility() == View.VISIBLE) {
            inplace.appendOccluders(out, frameW, frameH);
        }
        if (panelHost != null && panelHost.getVisibility() == View.VISIBLE) {
            int[] loc = new int[2];
            panelHost.getLocationOnScreen(loc);
            out.add(new Rect((int) (loc[0] * sx), (int) (loc[1] * sy),
                    (int) ((loc[0] + panelHost.getWidth()) * sx),
                    (int) ((loc[1] + panelHost.getHeight()) * sy)));
        }
        if (menu != null && menu.getVisibility() == View.VISIBLE) {
            int[] loc = new int[2];
            menu.getLocationOnScreen(loc);
            out.add(new Rect((int) (loc[0] * sx), (int) (loc[1] * sy),
                    (int) ((loc[0] + menu.getWidth()) * sx),
                    (int) ((loc[1] + menu.getHeight()) * sy)));
        }
    }

    /** 只隐藏气泡以外的内容（原位译文/面板/菜单），气泡保留转圈提示。 */
    public void setContentHidden(boolean hidden) {
        int vis = hidden ? View.INVISIBLE : View.VISIBLE;
        if (panelHost != null) panelHost.setVisibility(vis);
        if (inplace != null) inplace.setVisibility(vis);
        if (menu != null) menu.setVisibility(vis);
    }

    public void setBubbleHidden(boolean hidden) {
        if (bubble != null) bubble.setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    }

    /** 截屏前把自己的窗口藏起来，避免把自己的译文又识别一遍。 */
    public void setCaptureHidden(boolean hidden) {
        int vis = hidden ? View.INVISIBLE : View.VISIBLE;
        if (bubble != null) bubble.setVisibility(vis);
        if (panelHost != null) panelHost.setVisibility(vis);
        if (inplace != null) inplace.setVisibility(vis);
        if (menu != null) menu.setVisibility(vis);
        if (hidden) hideMenu();
    }

    public void destroy() {
        hideMenu();
        hidePanel();
        hideInPlace();
        removeBubble();
    }

    public void toast(String msg) {
        try {
            android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show();
        } catch (Exception ignored) {}
    }

    // ---------------- 原位绘制的自定义 View ----------------

    private static class InPlaceView extends View {
        private final Paint boxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tmp = new RectF();
        private List<Rect> boxes = new ArrayList<>();
        private List<String> texts = new ArrayList<>();
        private float scaleX = 1f, scaleY = 1f;
        private int srcW = 1, srcH = 1;
        private final int[] loc = new int[2];
        private Bitmap frame;
        private int baseLineH;
        private List<Rect> effBoxes = new ArrayList<>();

        InPlaceView(Context c) {
            super(c);
            boxPaint.setStyle(Paint.Style.FILL);
            textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        }

        void setData(List<Rect> b, List<String> t, int bmpW, int bmpH,
                     int screenW, int screenH, Bitmap frame, int baseLineH) {
            boxes = b;
            texts = t;
            srcW = Math.max(1, bmpW);
            srcH = Math.max(1, bmpH);
            scaleX = screenW / (float) srcW;
            scaleY = screenH / (float) srcH;
            this.frame = frame;
            this.baseLineH = baseLineH;
            effBoxes = new ArrayList<>();
            int[] px = null;
            if (frame != null) {
                try {
                    px = new int[srcW * srcH];
                    frame.getPixels(px, 0, srcW, 0, 0, srcW, srcH);
                } catch (Throwable err) {
                    px = null;
                }
            }
            for (Rect r : boxes) {
                Rect use = r;
                if (px != null && r != null) {
                    try {
                        int bg = sampleBg(r);
                        int boxArea = Math.max(1, r.width() * r.height());
                        int[] g = RegionFinder.grow(px, srcW, srcH, r.left, r.top, r.right, r.bottom,
                                bg, 70, Math.max(4000, boxArea * 9));
                        if (g != null) use = new Rect(g[0], g[1], g[2], g[3]);
                    } catch (Throwable ignored) {}
                }
                effBoxes.add(use);
            }
            invalidate();
        }

        void appendOccluders(List<Rect> out, int frameW, int frameH) {
            float kx = frameW / (float) srcW;
            float ky = frameH / (float) srcH;
            for (int i = 0; i < boxes.size(); i++) {
                Rect r = i < effBoxes.size() && effBoxes.get(i) != null ? effBoxes.get(i) : boxes.get(i);
                if (r == null) continue;
                out.add(new Rect((int) (r.left * kx) - 2, (int) (r.top * ky) - 2,
                        (int) (r.right * kx) + 2, (int) (r.bottom * ky) + 2));
            }
        }

        /** 取文字框四周的底色，漫画气泡通常是白色，网页是页面背景色。 */
        private int sampleBg(Rect r) {
            Bitmap b = frame;
            if (b == null) return 0xFFFFFFFF;
            int l = Math.max(0, r.left - 4), t = Math.max(0, r.top - 4);
            int rr = Math.min(b.getWidth() - 1, r.right + 4);
            int bb = Math.min(b.getHeight() - 1, r.bottom + 4);
            long sr = 0, sg = 0, sb = 0;
            int n = 0;
            int stepX = Math.max(1, (rr - l) / 12);
            int stepY = Math.max(1, (bb - t) / 6);
            for (int x = l; x <= rr; x += stepX) {
                n += add(b, x, t, 0); sr += last[0]; sg += last[1]; sb += last[2];
                n += add(b, x, bb, 0); sr += last[0]; sg += last[1]; sb += last[2];
            }
            for (int y = t; y <= bb; y += stepY) {
                n += add(b, l, y, 0); sr += last[0]; sg += last[1]; sb += last[2];
                n += add(b, rr, y, 0); sr += last[0]; sg += last[1]; sb += last[2];
            }
            if (n == 0) return 0xFFFFFFFF;
            return Color.rgb((int) (sr / n), (int) (sg / n), (int) (sb / n));
        }

        private final int[] last = new int[3];

        private int add(Bitmap b, int x, int y, int unused) {
            if (x < 0 || y < 0 || x >= b.getWidth() || y >= b.getHeight()) return 0;
            int c = b.getPixel(x, y);
            last[0] = Color.red(c);
            last[1] = Color.green(c);
            last[2] = Color.blue(c);
            return 1;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            getLocationOnScreen(loc);
            float offX = loc[0], offY = loc[1];
            float bs = Prefs.boxScale(getContext());
            float srcLine = baseLineH > 0 ? baseLineH * scaleY : Ui.dp(getContext(), 16);
            float padX = Math.max(Ui.dp(getContext(), 4) * bs, srcLine * 0.14f);
            float padY = Math.max(Ui.dp(getContext(), 4) * bs, srcLine * 0.22f);
            int n = Math.min(boxes.size(), texts.size());
            for (int i = 0; i < n; i++) {
                Rect r = i < effBoxes.size() && effBoxes.get(i) != null ? effBoxes.get(i) : boxes.get(i);
                String t = texts.get(i);
                if (r == null || t == null || t.trim().isEmpty()) continue;
                float l = r.left * scaleX - offX;
                float top = r.top * scaleY - offY;
                float rr = r.right * scaleX - offX;
                float b = r.bottom * scaleY - offY;
                float w = Math.max(rr - l, Ui.dp(getContext(), 16));
                float h = Math.max(b - top, Ui.dp(getContext(), 16));
                if (w < Ui.dp(getContext(), 10)) continue;
                tmp.set(l - padX, top - padY, l + w + padX, top + h + padY);

                int bg = sampleBg(r);
                int lum = (Color.red(bg) * 299 + Color.green(bg) * 587 + Color.blue(bg) * 114) / 1000;
                int fg = lum > 145 ? 0xFF15181E : 0xFFF8FAFF;
                // 自动配色：采样出的底色如果和文字对比不够，强制换成高对比的深/浅卡片
                int fgLum = lum > 145 ? 21 : 248;
                if (Math.abs(lum - fgLum) < 95) {
                    boolean lightCard = lum > 128;
                    bg = lightCard ? 0xFFF7F7F7 : 0xFF11151C;
                    fg = lightCard ? 0xFF101418 : 0xFFF8FAFF;
                }
                boxPaint.setColor((bg & 0x00FFFFFF) | 0xFF000000);
                boxPaint.setAlpha((int) (Prefs.boxAlpha(getContext()) * 255));
                canvas.drawRoundRect(tmp, Ui.dp(getContext(), 7), Ui.dp(getContext(), 7), boxPaint);

                textPaint.setColor(fg);
                drawFitted(canvas, tmp, t, baseLineH);
            }
        }

        /** 多行排版 + 自动缩小字号，保证内容框里的字都能显示出来。 */
        private void drawFitted(Canvas canvas, RectF box, String text, int srcLineHeight) {
            float pad = Ui.dp(getContext(), 4);
            float maxW = Math.max(8, box.width() - pad * 2);
            float maxH = Math.max(8, box.height() - pad * 2);
            float fs = Prefs.fontScale(getContext());
            float byLine = srcLineHeight > 0
                    ? srcLineHeight * scaleY * 1.2f * fs
                    : Float.MAX_VALUE;
            float maxSize = Math.min(Math.min(maxH, byLine), Ui.dp(getContext(), 26) * fs);
            // 小框也要有可读下限，避免同一屏里有的字特别小
            maxSize = Math.max(maxSize, Math.min(maxH, Ui.dp(getContext(), 12) * fs));
            TextFit.Plan plan = TextFit.plan(text, maxW, maxH,
                    maxSize,
                    Math.max(6f, Ui.dp(getContext(), 9) * fs * 0.85f), 1.12f,
                    new TextFit.Measure() {
                        @Override public float width(String s, float size) {
                            textPaint.setTextSize(size);
                            return textPaint.measureText(s);
                        }
                    });
            textPaint.setTextSize(plan.size);
            float lh = plan.size * 1.12f;
            float total = plan.lines.size() * lh;
            float y = box.centerY() - total / 2f + lh * 0.78f;
            canvas.save();
            canvas.clipRect(box);
            for (String line : plan.lines) {
                float x = box.left + pad;
                if (plan.lines.size() == 1) {
                    float w = textPaint.measureText(line);
                    if (w < maxW) x = box.centerX() - w / 2f;
                }
                canvas.drawText(line, x, y, textPaint);
                y += lh;
            }
            canvas.restore();
        }
    }
}
