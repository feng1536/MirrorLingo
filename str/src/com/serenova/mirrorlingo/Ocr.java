package com.serenova.mirrorlingo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.util.Log;

import com.googlecode.tesseract.android.ResultIterator;
import com.googlecode.tesseract.android.TessBaseAPI;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Tesseract 封装：负责把训练数据复制到私有目录并做整屏识别。 */
public class Ocr {

    private static final String TAG = "Ocr";
    public static final String[] LANGS = {"eng", "chi_sim", "jpn", "kor", "fra", "deu", "spa", "rus", "jpn_vert", "chi_sim_vert"};

    public static String modelFor(String ocrPref, String src) {
        if ("eng".equals(ocrPref)) return "eng";
        if ("chi".equals(ocrPref)) return "chi_sim";
        switch (src == null ? "auto" : src) {
            case "en": return "eng";
            case "zh": return "chi_sim";
            case "ja": return "jpn";
            case "ko": return "kor";
            case "fr": return "fra";
            case "de": return "deu";
            case "es": return "spa";
            case "ru": return "rus";
            default: return "chi_sim+eng";
        }
    }

    public static class Line {
        public String text;
        public Rect box;
        public int conf;
        public Line(String t, Rect b, int c) { text = t; box = b; conf = c; }
    }

    private final Context ctx;
    private TessBaseAPI api;
    private String curLang;

    public Ocr(Context ctx) { this.ctx = ctx.getApplicationContext(); }

    public static File tessDir(Context c) { return new File(c.getFilesDir(), "tessdata"); }

    /** 首次使用把 assets 里的训练数据摊到私有目录。 */
    public static void prepareAssets(Context c) throws Exception {
        File dir = tessDir(c);
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("无法创建数据目录");
        for (String lang : LANGS) {
            File f = new File(dir, lang + ".traineddata");
            if (f.exists() && f.length() > 1024 * 1024) continue;
            InputStream in = c.getAssets().open("tessdata/" + lang + ".traineddata");
            OutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            out.close();
            in.close();
            Log.i(TAG, "copied " + lang + " " + f.length());
        }
    }

    public synchronized void ensure(String lang) throws Exception {
        if (api != null && lang.equals(curLang)) return;
        if (api != null) {
            try { api.recycle(); } catch (Exception ignored) {}
            api = null;
        }
        File dir = tessDir(ctx);
        if (!new File(dir, lang + ".traineddata").exists()) {
            prepareAssets(ctx);
        }
        TessBaseAPI t = new TessBaseAPI();
        boolean ok = t.init(ctx.getFilesDir().getAbsolutePath() + "/", lang);
        if (!ok) {
            t.recycle();
            throw new Exception("OCR 初始化失败：" + lang);
        }
        t.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
        t.setVariable("preserve_interword_spaces", "1");
        t.setVariable("user_defined_dpi", "160");
        api = t;
        curLang = lang;
        Log.i(TAG, "ocr ready " + lang);
        try { Logx.i("ocr", "引擎版本 " + t.getVersion()); } catch (Throwable ignored) {}
    }

    public static String langFor(String ocrPref, String dir) {
        return modelFor(ocrPref, "auto");
    }

    public static class AutoResult {
        public List<Line> lines = new ArrayList<>();
        public String src = "en";
    }

    /** 自动识别：先按中英混合认，再按脚本/置信度决定是否换日韩俄模型重试。 */
    public synchronized AutoResult recognizeAuto(Bitmap bmp, java.util.List<android.graphics.Rect> exclude) throws Exception {
        AutoResult r = new AutoResult();
        List<Line> base = recognize(bmp, "chi_sim+eng", exclude);
        String src = TextUtil.detectScript(joinText(base));
        int baseScore = score(base);
        Logx.i("ocr", "auto 脚本判断 " + src + " score=" + baseScore);

        if ("ja".equals(src) || "ko".equals(src) || "ru".equals(src)) {
            List<Line> alt = recognize(bmp, modelFor(null, src), exclude);
            if (score(alt) >= baseScore) {
                r.lines = alt;
                r.src = src;
                return r;
            }
        }
        // 中文模型可能把日文/韩文误当成汉字，置信度低时用日/韩模型再试
        if (baseScore == 0 || avgConf(base) < 58) {
            List<Line> ja = recognize(bmp, "jpn", exclude);
            if (score(ja) > baseScore * 1.15) {
                List<Line> ko = recognize(bmp, "kor", exclude);
                if (score(ko) > score(ja)) {
                    r.lines = ko; r.src = "ko"; return r;
                }
                r.lines = ja; r.src = "ja"; return r;
            }
        }
        r.lines = base;
        r.src = src;
        return r;
    }

    private static String joinText(List<Line> lines) {
        StringBuilder sb = new StringBuilder();
        for (Line l : lines) sb.append(l.text).append(' ');
        return sb.toString();
    }

    private static int score(List<Line> lines) {
        if (lines.isEmpty()) return 0;
        int total = 0;
        for (Line l : lines) total += l.conf;
        return lines.size() * (total / lines.size());
    }

    private static int avgConf(List<Line> lines) {
        if (lines.isEmpty()) return 0;
        int total = 0;
        for (Line l : lines) total += l.conf;
        return total / lines.size();
    }

    public synchronized List<Line> recognize(Bitmap bmp, String lang) throws Exception {
        return recognize(bmp, lang, null);
    }

    /** exclude 为需要跳过的区域（屏幕坐标系的矩形），用于排除自家悬浮窗。 */
    public synchronized List<Line> recognize(Bitmap bmp, String lang, java.util.List<android.graphics.Rect> exclude) throws Exception {
        return recognize(bmp, lang, exclude, -1);
    }

    /** psm 大于 0 时覆盖页面分割模式（如竖排用 PSM_SINGLE_BLOCK_VERT_TEXT=5）。 */
    public synchronized List<Line> recognize(Bitmap bmp, String lang, java.util.List<android.graphics.Rect> exclude, int psm) throws Exception {
        Logx.i("ocr", "开始 " + bmp.getWidth() + "x" + bmp.getHeight() + " lang=" + lang
                + " mem(native=" + (android.os.Debug.getNativeHeapAllocatedSize() / 1048576)
                + "M java=" + ((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1048576) + "M)");
        ensure(lang);
        if (psm > 0) api.setPageSegMode(psm);
        Logx.i("ocr", "init 完成 psm=" + psm);

        List<Line> normal = recognizePass(bmp, exclude, false);
        int totalConf = 0;
        for (Line l : normal) totalConf += l.conf;
        int avg = normal.isEmpty() ? 0 : totalConf / normal.size();
        Logx.i("ocr", "正向识别 " + normal.size() + " 行 平均置信度 " + avg);

        List<Line> result = normal;
        // 行数少或置信度低时，说明灰度把文字和底色混在一起了，反过来再认一遍
        if (normal.size() < 10 || avg < 55) {
            List<Line> inverted = recognizePass(bmp, exclude, true);
            Logx.i("ocr", "反向识别 " + inverted.size() + " 行");
            result = merge(normal, inverted);
        }
        java.util.Collections.sort(result, new java.util.Comparator<Line>() {
            @Override public int compare(Line a, Line b) {
                if (a.box == null || b.box == null) return 0;
                int ay = a.box.top / 12, by = b.box.top / 12;
                if (ay != by) return ay - by;
                return a.box.left - b.box.left;
            }
        });
        Logx.i("ocr", "最终 " + result.size() + " 行");
        return result;
    }

    private List<Line> recognizePass(Bitmap bmp, java.util.List<android.graphics.Rect> exclude, boolean invert) {
        List<Line> out = new ArrayList<>();
        Bitmap input = bmp;
        try {
            input = enhance(bmp, invert);
        } catch (Throwable t) {
            Logx.e("ocr", "预处理失败，用原图", t);
            input = bmp;
        }
        try {
            api.setImage(input);
            String whole = api.getUTF8Text();
            ResultIterator it = api.getResultIterator();
            if (it != null) {
                it.begin();
                int guard = 0;
                do {
                    String text = TextUtil.clean(it.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE));
                    if (text.isEmpty() || TextUtil.isNoise(text)) continue;
                    int conf = (int) it.confidence(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE);
                    Rect box = it.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE);
                    if (box == null || box.width() < 6 || box.height() < 6) continue;
                    if (conf < 36) continue;
                    if (!looksLikeText(text)) continue;
                    if (isExcluded(box, exclude)) continue;
                    out.add(new Line(text, box, conf));
                    guard++;
                } while (guard < 80 && it.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE));
            }
            if (out.isEmpty() && whole != null) {
                for (String line : whole.split("\n")) {
                    String t2 = TextUtil.clean(line);
                    if (t2.isEmpty() || TextUtil.isNoise(t2)) continue;
                    out.add(new Line(t2, null, 80));
                }
            }
            api.clear();
        } finally {
            if (input != bmp) input.recycle();
        }
        return out;
    }

    /** 合并两次识别结果：位置重叠的保留置信度更高的一条。 */
    private static List<Line> merge(List<Line> a, List<Line> b) {
        List<Line> out = new ArrayList<>(a);
        for (Line line : b) {
            boolean dup = false;
            for (Line have : out) {
                if (have.box == null || line.box == null) continue;
                Rect inter = new Rect(have.box);
                if (!inter.intersect(line.box)) continue;
                long ia = (long) inter.width() * inter.height();
                long minArea = Math.min((long) have.box.width() * have.box.height(),
                        (long) line.box.width() * line.box.height());
                if (minArea > 0 && ia * 100 / minArea > 55) {
                    dup = true;
                    break;
                }
            }
            if (!dup) out.add(line);
        }
        return out;
    }

    /** 过滤纯符号、乱码和 1~2 个字符的低置信度碎片。 */
    private static boolean looksLikeText(String s) {
        int letters = 0, symbols = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) letters++;
            else if (!Character.isWhitespace(c)) symbols++;
        }
        if (letters < 2) return false;
        if (s.length() >= 4 && symbols * 100 / Math.max(1, s.length()) > 45) return false;
        return true;
    }

    private static boolean isExcluded(android.graphics.Rect box, java.util.List<android.graphics.Rect> exclude) {
        if (exclude == null || exclude.isEmpty()) return false;
        int cx = box.centerX(), cy = box.centerY();
        for (android.graphics.Rect r : exclude) {
            if (r == null) continue;
            if (r.contains(cx, cy)) return true;
            android.graphics.Rect inter = new android.graphics.Rect(box);
            if (inter.intersect(r)) {
                long a = (long) inter.width() * inter.height();
                long b = (long) box.width() * box.height();
                if (b > 0 && a * 100 / b >= 45) return true;
            }
        }
        return false;
    }

    /** 灰度 + 2%~98% 对比度拉伸：屏幕文字和漫画对白都会更清楚。 */
    private static Bitmap enhance(Bitmap src, boolean invert) {
        int w = src.getWidth(), h = src.getHeight();
        int step = Math.max(1, (int) Math.sqrt((double) w * h / 400000.0));
        int[] hist = new int[256];
        int total = 0;
        for (int y = 0; y < h; y += step) {
            for (int x = 0; x < w; x += step) {
                int c = src.getPixel(x, y);
                int g = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
                hist[g]++;
                total++;
            }
        }
        if (total == 0) return src;
        int lo = 0, hi = 255, acc = 0;
        int lowCut = (int) (total * 0.02f);
        for (int i = 0; i < 256; i++) {
            acc += hist[i];
            if (acc >= lowCut) { lo = i; break; }
        }
        acc = 0;
        for (int i = 255; i >= 0; i--) {
            acc += hist[i];
            if (acc >= lowCut) { hi = i; break; }
        }
        if (hi - lo < 24) { lo = 0; hi = 255; }
        int span = Math.max(1, hi - lo);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        int[] row = new int[w];
        int[] lut = new int[256];
        for (int i = 0; i < 256; i++) {
            int v = (i - lo) * 255 / span;
            lut[i] = Math.max(0, Math.min(255, v));
        }
        for (int y = 0; y < h; y++) {
            src.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int c = row[x];
                int g = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000;
                int v = lut[g];
                if (invert) v = 255 - v;
                row[x] = 0xFF000000 | (v << 16) | (v << 8) | v;
            }
            out.setPixels(row, 0, w, 0, y, w, 1);
        }
        return out;
    }

    public synchronized void close() {
        if (api != null) {
            try { api.recycle(); } catch (Exception ignored) {}
            api = null;
            curLang = null;
        }
    }
}
