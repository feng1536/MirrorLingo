package com.serenova.mirrorlingo;

import android.content.Context;
import android.content.SharedPreferences;

/** 全部设置项，集中在一处读写。 */
public final class Prefs {

    public static final String ENGINE_DS = "ds";
    public static final String ENGINE_OFFLINE = "offline";
    public static final String ENGINE_AUTO = "auto";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("screentranslate", Context.MODE_PRIVATE);
    }

    public static String engine(Context c) { return sp(c).getString("engine", ENGINE_AUTO); }
    public static void engine(Context c, String v) { sp(c).edit().putString("engine", v).apply(); }

    public static String dir(Context c) { return sp(c).getString("dir", "auto"); }
    public static void dir(Context c, String v) { sp(c).edit().putString("dir", v).apply(); }

    /** 源语言：auto / en / zh / ja / ko / fr / de / es / ru */
    public static String srcLang(Context c) {
        SharedPreferences p = sp(c);
        if (!p.contains("src")) {
            String dir = p.getString("dir", "auto");
            String src = "zh-en".equals(dir) ? "zh" : ("en-zh".equals(dir) ? "en" : "auto");
            String dst = "zh-en".equals(dir) ? "en" : "zh";
            p.edit().putString("src", src).putString("dst", dst).apply();
            return src;
        }
        return p.getString("src", "auto");
    }
    public static void srcLang(Context c, String v) { sp(c).edit().putString("src", v).apply(); }

    /** 目标语言：zh / en / ja / ko / fr / de / es / ru */
    public static String dstLang(Context c) {
        SharedPreferences p = sp(c);
        if (!p.contains("dst")) {
            String dir = p.getString("dir", "auto");
            String dst = "zh-en".equals(dir) ? "en" : "zh";
            p.edit().putString("dst", dst).apply();
            return dst;
        }
        return p.getString("dst", "zh");
    }
    public static void dstLang(Context c, String v) { sp(c).edit().putString("dst", v).apply(); }

    public static String key(Context c) { return sp(c).getString("key", ""); }
    public static void key(Context c, String v) { sp(c).edit().putString("key", v == null ? "" : v.trim()).apply(); }

    public static String model(Context c) {
        String v = sp(c).getString("model", "deepseek-chat");
        return v == null || v.trim().isEmpty() ? "deepseek-chat" : v.trim();
    }
    public static void model(Context c, String v) { sp(c).edit().putString("model", v).apply(); }

    public static String base(Context c) {
        String v = sp(c).getString("base", "https://api.deepseek.com/chat/completions");
        return v == null || v.trim().isEmpty() ? "https://api.deepseek.com/chat/completions" : v.trim();
    }
    public static void base(Context c, String v) { sp(c).edit().putString("base", v).apply(); }

    public static boolean autoScan(Context c) { return sp(c).getBoolean("auto", false); }
    public static void autoScan(Context c, boolean v) { sp(c).edit().putBoolean("auto", v).apply(); }

    public static boolean inPlace(Context c) { return sp(c).getBoolean("inplace", true); }
    public static void inPlace(Context c, boolean v) { sp(c).edit().putBoolean("inplace", v).apply(); }

    public static boolean keepOriginal(Context c) { return sp(c).getBoolean("orig", true); }
    public static void keepOriginal(Context c, boolean v) { sp(c).edit().putBoolean("orig", v).apply(); }

    public static String ocrLang(Context c) { return sp(c).getString("ocr", "auto"); }
    public static void ocrLang(Context c, String v) { sp(c).edit().putString("ocr", v).apply(); }

    public static float fontScale(Context c) {
        float v = sp(c).getFloat("fontScale", 1f);
        return Math.max(0.7f, Math.min(1.6f, v));
    }
    public static void fontScale(Context c, float v) {
        sp(c).edit().putFloat("fontScale", Math.max(0.7f, Math.min(1.6f, v))).apply();
    }

    public static float boxScale(Context c) {
        float v = sp(c).getFloat("boxScale", 1f);
        return Math.max(0.8f, Math.min(1.5f, v));
    }
    public static void boxScale(Context c, float v) {
        sp(c).edit().putFloat("boxScale", Math.max(0.8f, Math.min(1.5f, v))).apply();
    }

    public static float boxAlpha(Context c) {
        float v = sp(c).getFloat("boxAlpha", 1f);
        return Math.max(0f, Math.min(1f, v));
    }
    public static void boxAlpha(Context c, float v) {
        sp(c).edit().putFloat("boxAlpha", Math.max(0f, Math.min(1f, v))).apply();
    }

    /** OCR 引擎：ppocr / tess */
    public static String ocrEngine(Context c) { return sp(c).getString("ocrEngine", "ppocr"); }
    public static void ocrEngine(Context c, String v) { sp(c).edit().putString("ocrEngine", v).apply(); }

    /** 是否显示底部原文/译文结果面板（默认关，只保留原位译文）。 */
    public static boolean showPanel(Context c) { return sp(c).getBoolean("panel", false); }
    public static void showPanel(Context c, boolean v) { sp(c).edit().putBoolean("panel", v).apply(); }

    /** 漫画模式：把 OCR 行合并成对话块再整段翻译/排版。 */
    public static boolean comicMode(Context c) { return sp(c).getBoolean("comic", true); }
    public static void comicMode(Context c, boolean v) { sp(c).edit().putBoolean("comic", v).apply(); }

    public static boolean saveShot(Context c) { return sp(c).getBoolean("shot", true); }
    public static void saveShot(Context c, boolean v) { sp(c).edit().putBoolean("shot", v).apply(); }

    public static boolean assetsReady(Context c) { return sp(c).getBoolean("assets", false); }
    public static void assetsReady(Context c, boolean v) { sp(c).edit().putBoolean("assets", v).apply(); }
}
