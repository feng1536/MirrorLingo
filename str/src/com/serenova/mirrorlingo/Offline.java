package com.serenova.mirrorlingo;

import android.content.Context;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 离线建议翻译：基于内置词典做逐词 / 短语对照。
 * 不是整句机器翻译，用于没有网络或不想消耗额度时快速理解屏幕内容。
 */
public final class Offline {

    private static volatile Map<String, String> en;
    private static volatile Map<String, String> zh;
    private static volatile boolean loading;

    private Offline() {}

    public static boolean ready() { return en != null && zh != null; }

    public static int enSize() { Map<String, String> m = en; return m == null ? 0 : m.size(); }
    public static int zhSize() { Map<String, String> m = zh; return m == null ? 0 : m.size(); }

    public static synchronized void load(Context ctx) throws Exception {
        if (ready()) return;
        loading = true;
        try {
            Map<String, String> e = new HashMap<>(70000);
            readAsset(ctx, "dict/en.tsv", e);
            Map<String, String> z = new HashMap<>(40000);
            readAsset(ctx, "dict/zh.tsv", z);
            en = e;
            zh = z;
        } finally {
            loading = false;
        }
    }

    private static void readAsset(Context ctx, String name, Map<String, String> out) throws Exception {
        BufferedReader r = new BufferedReader(new InputStreamReader(ctx.getAssets().open(name), "UTF-8"), 64 * 1024);
        String line;
        int guard = 0;
        while ((line = r.readLine()) != null && guard < 200000) {
            guard++;
            int tab = line.indexOf('\t');
            if (tab <= 0 || tab >= line.length() - 1) continue;
            String k = line.substring(0, tab).trim();
            String v = line.substring(tab + 1).trim();
            if (k.isEmpty() || v.isEmpty()) continue;
            out.put(k, v);
        }
        r.close();
    }

    public static String translate(Context ctx, String text, String dir) throws Exception {
        load(ctx);
        if ("zh-en".equals(dir)) return toEnglish(text);
        return toChinese(text);
    }

    // ---------------- 英 → 中 ----------------

    private static final java.util.regex.Pattern WORD =
            java.util.regex.Pattern.compile("[A-Za-z]+(?:['’][A-Za-z]+)?");

    private static String toChinese(String text) {
        Map<String, String> dict = en;
        if (dict == null) return text;
        List<String> toks = tokenize(text);
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < toks.size()) {
            String t = toks.get(i);
            if (!WORD.matcher(t).matches()) {
                appendToken(sb, t);
                i++;
                continue;
            }
            String phrase = null;
            int used = 1;
            for (int n = 3; n >= 2 && phrase == null; n--) {
                if (i + n > toks.size()) continue;
                StringBuilder p = new StringBuilder();
                boolean ok = true;
                for (int k = 0; k < n; k++) {
                    String x = toks.get(i + k);
                    if (!WORD.matcher(x).matches()) { ok = false; break; }
                    if (k > 0) p.append(' ');
                    p.append(x);
                }
                if (!ok) continue;
                String v = dict.get(p.toString().toLowerCase());
                if (v != null) { phrase = v; used = n; }
            }
            if (phrase == null) {
                String v = lookupEn(dict, t);
                phrase = v != null ? v : t;
            }
            appendToken(sb, phrase);
            i += used;
        }
        return finish(sb);
    }

    private static String lookupEn(Map<String, String> dict, String word) {
        String k = word.toLowerCase();
        String v = dict.get(k);
        if (v != null) return v;
        int len = k.length();
        if (k.endsWith("ies") && len > 4) {
            v = dict.get(k.substring(0, len - 3) + "y");
            if (v != null) return v;
        }
        if (k.endsWith("es") && len > 3) {
            v = dict.get(k.substring(0, len - 2));
            if (v != null) return v;
        }
        if (k.endsWith("s") && len > 2) {
            v = dict.get(k.substring(0, len - 1));
            if (v != null) return v;
        }
        if (k.endsWith("ing") && len > 4) {
            String b = k.substring(0, len - 3);
            v = dict.get(b);
            if (v == null) v = dict.get(b + "e");
            if (v == null && b.length() > 2) v = dict.get(b.substring(0, b.length() - 1));
            if (v != null) return v;
        }
        if (k.endsWith("ed") && len > 3) {
            String b = k.substring(0, len - 2);
            v = dict.get(b);
            if (v == null) v = dict.get(b + "e");
            if (v != null) return v;
        }
        return null;
    }

    private static List<String> tokenize(String text) {
        List<String> out = new ArrayList<>();
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                int j = i;
                while (j < n && (Character.isLetterOrDigit(text.charAt(j))
                        || text.charAt(j) == '\'' || text.charAt(j) == '’')) j++;
                out.add(text.substring(i, j));
                i = j;
            } else if (Character.isWhitespace(c)) {
                i++;
            } else {
                out.add(String.valueOf(c));
                i++;
            }
        }
        return out;
    }

    private static void appendToken(StringBuilder sb, String t) {
        if (t == null || t.isEmpty()) return;
        if (t.length() == 1 && !Character.isLetterOrDigit(t.charAt(0))) {
            sb.append(t);
            return;
        }
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != ' ') sb.append(' ');
        sb.append(t);
    }

    private static String finish(StringBuilder sb) {
        String s = sb.toString().replaceAll("\\s+", " ").trim();
        return TextUtil.truncate(s, 800);
    }

    // ---------------- 中 → 英 ----------------

    private static String toEnglish(String text) {
        Map<String, String> dict = zh;
        if (dict == null) return text;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        int n = text.length();
        while (i < n) {
            char c = text.charAt(i);
            if (TextUtil.isCjk(c)) {
                String found = null;
                int used = 1;
                int max = Math.min(4, n - i);
                for (int len = max; len >= 2; len--) {
                    String sub = text.substring(i, i + len);
                    boolean allCjk = true;
                    for (int k = 0; k < sub.length(); k++) {
                        if (!TextUtil.isCjk(sub.charAt(k))) { allCjk = false; break; }
                    }
                    if (!allCjk) continue;
                    String v = dict.get(sub);
                    if (v != null) { found = v; used = len; break; }
                }
                if (found != null) {
                    appendToken(sb, found);
                    i += used;
                } else {
                    sb.append(c);
                    i++;
                }
                continue;
            }
            if (Character.isLetterOrDigit(c)) {
                int j = i;
                while (j < n && (Character.isLetterOrDigit(text.charAt(j)) || text.charAt(j) == '\'')) j++;
                appendToken(sb, text.substring(i, j));
                i = j;
                continue;
            }
            if (!Character.isWhitespace(c)) sb.append(c);
            i++;
        }
        return finish(sb);
    }
}
