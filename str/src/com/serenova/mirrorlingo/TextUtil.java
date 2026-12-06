package com.serenova.mirrorlingo;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.Color;

/** 文本与图像的小工具。 */
public final class TextUtil {

    private TextUtil() {}

    public static boolean isCjk(char c) {
        return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF)
                || (c >= 0xF900 && c <= 0xFAFF);
    }

    public static float cjkRatio(String s) {
        if (s == null || s.isEmpty()) return 0f;
        int cjk = 0, letters = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isCjk(c)) cjk++;
            else if (Character.isLetter(c)) letters++;
        }
        int total = cjk + letters;
        return total == 0 ? 0f : (float) cjk / total;
    }

    /** 返回 "zh-en" 或 "en-zh"：按中英文字符数量谁占多数判断。 */
    public static String detectDir(String text) {
        if (text == null) return "en-zh";
        int cjk = 0, latin = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isCjk(c)) cjk++;
            else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
        }
        if (cjk == 0 && latin == 0) return "en-zh";
        return cjk >= latin ? "zh-en" : "en-zh";
    }

    /** 按文字脚本判断源语言：ja / ko / ru / zh / en。 */
    public static String detectScript(String text) {
        if (text == null) return "en";
        int kana = 0, hangul = 0, cyr = 0, cjk = 0, latin = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= 0x3040 && c <= 0x30FF)) kana++;
            else if ((c >= 0xAC00 && c <= 0xD7AF) || (c >= 0x1100 && c <= 0x11FF)) hangul++;
            else if (c >= 0x0400 && c <= 0x04FF) cyr++;
            else if (isCjk(c)) cjk++;
            else if (Character.isLetter(c)) latin++;
        }
        if (kana > 2) return "ja";
        if (hangul > 2) return "ko";
        if (cyr > 2 && cyr >= cjk && cyr * 2 >= latin) return "ru";
        return cjk >= latin ? "zh" : "en";
    }

    /** 只判断源语言是中文还是英文（用于 auto 模式）。 */
    public static String detectSource(String text) {
        if (text == null) return "en";
        int cjk = 0, latin = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isCjk(c)) cjk++;
            else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
        }
        return cjk >= latin ? "zh" : "en";
    }

    public static String resolveDir(String pref, String sample) {
        if ("en-zh".equals(pref) || "zh-en".equals(pref)) return pref;
        return detectDir(sample);
    }

    public static String clean(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n' || c == '\r' || c == '\t') { sb.append(' '); continue; }
            if (c < 0x20 || c == 0x7F) continue;
            if (c == '\uFFFD') continue;
            sb.append(c);
        }
        String out = sb.toString().replaceAll("\\s{2,}", " ").trim();
        return out;
    }

    /** 全是符号/空白的行没有翻译价值。 */
    public static boolean isNoise(String s) {
        if (s == null) return true;
        String t = s.trim();
        if (t.isEmpty()) return true;
        int meaningful = 0;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (Character.isLetterOrDigit(c) || isCjk(c)) meaningful++;
        }
        return meaningful == 0 || (t.length() <= 2 && meaningful < 2);
    }

    public static String truncate(String s, int max) {
        if (s == null) return "";
        if (s.length() <= max) return s;
        return s.substring(0, max - 1) + "…";
    }

    /** 8x8 平均哈希，用来判断画面是否变化。 */
    public static long averageHash(Bitmap bmp) {
        if (bmp == null) return 0L;
        Bitmap small = Bitmap.createScaledBitmap(bmp, 8, 8, true);
        int[] px = new int[64];
        small.getPixels(px, 0, 8, 0, 0, 8, 8);
        if (small != bmp) small.recycle();
        long sum = 0;
        int[] gray = new int[64];
        for (int i = 0; i < 64; i++) {
            int c = px[i];
            int g = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
            gray[i] = g;
            sum += g;
        }
        long avg = sum / 64;
        long hash = 0L;
        for (int i = 0; i < 64; i++) {
            if (gray[i] >= avg) hash |= (1L << i);
        }
        return hash;
    }

    /** 忽略自家悬浮窗区域后的画面哈希。 */
    public static final class Hash {
        public long bits;
        public long mask;
    }

    public static Hash averageHash(Bitmap bmp, java.util.List<Rect> ignore) {
        Hash h = new Hash();
        if (bmp == null) return h;
        Bitmap small = Bitmap.createScaledBitmap(bmp, 8, 8, true);
        int[] px = new int[64];
        small.getPixels(px, 0, 8, 0, 0, 8, 8);
        if (small != bmp) small.recycle();
        int[] gray = new int[64];
        boolean[] skip = new boolean[64];
        float sx = bmp.getWidth() / 8f, sy = bmp.getHeight() / 8f;
        for (int i = 0; i < 64; i++) {
            int c = px[i];
            gray[i] = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
            int cx = (int) ((i % 8 + 0.5f) * sx);
            int cy = (int) ((i / 8 + 0.5f) * sy);
            if (ignore != null) {
                for (Rect r : ignore) {
                    if (r != null && r.contains(cx, cy)) { skip[i] = true; break; }
                }
            }
            if (skip[i]) h.mask |= (1L << i);
        }
        long sum = 0;
        int n = 0;
        for (int i = 0; i < 64; i++) {
            if (!skip[i]) { sum += gray[i]; n++; }
        }
        if (n == 0) return h;
        long avg = sum / n;
        for (int i = 0; i < 64; i++) {
            if (!skip[i] && gray[i] >= avg) h.bits |= (1L << i);
        }
        return h;
    }

    public static int hamming(Hash a, Hash b) {
        return Long.bitCount((a.bits ^ b.bits) & ~(a.mask | b.mask));
    }

    public static int hamming(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    public static String dirLabel(String dir) {
        return "zh-en".equals(dir) ? "中 → 英" : "英 → 中";
    }
}
