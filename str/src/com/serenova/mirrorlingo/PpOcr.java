package com.serenova.mirrorlingo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * PP-OCR 引擎：DBNet 检测 + CTC 识别。
 * 检测模型共用；识别模型按语言加载，日语/韩语/拉丁/西里尔可在设置里按需下载。
 */
public class PpOcr {

    private static final String DIR = "ppocr";
    private static final String BASE = "https://modelscope.cn/models/RapidAI/RapidOCR/resolve/master/onnx/";

    public static final class Pack {
        public final String code;
        public final String label;
        public final String recFile;
        public final String keyFile;
        public final String url;
        public final int sizeMb;
        public final boolean bundled;

        Pack(String code, String label, String recFile, String keyFile, String url, int sizeMb, boolean bundled) {
            this.code = code; this.label = label; this.recFile = recFile;
            this.keyFile = keyFile; this.url = url; this.sizeMb = sizeMb; this.bundled = bundled;
        }
    }

    private static final Map<String, Pack> PACKS = new LinkedHashMap<>();
    static {
        PACKS.put("ch", new Pack("ch", "中文/英文", "rec_ch.onnx", "ppocr_keys_v1.txt", null, 11, true));
        PACKS.put("ja", new Pack("ja", "日语", "rec_ja.onnx", "dict/japan_dict.txt",
                "PP-OCRv4/rec/japan_PP-OCRv4_rec_mobile.onnx", 9, false));
        PACKS.put("ko", new Pack("ko", "韩语", "rec_ko.onnx", "dict/korean_dict.txt",
                "PP-OCRv4/rec/korean_PP-OCRv4_rec_mobile.onnx", 23, false));
        PACKS.put("latin", new Pack("latin", "拉丁语系（法/德/西等）", "rec_latin.onnx", "dict/latin_dict.txt",
                "PP-OCRv4/rec/latin_PP-OCRv3_rec_mobile.onnx", 9, false));
        PACKS.put("cyrillic", new Pack("cyrillic", "西里尔（俄语等）", "rec_cyrillic.onnx", "dict/cyrillic_dict.txt",
                "PP-OCRv4/rec/cyrillic_PP-OCRv3_rec_mobile.onnx", 9, false));
    }

    public static Pack packForSource(String src) {
        switch (src == null ? "" : src) {
            case "ja": return PACKS.get("ja");
            case "ko": return PACKS.get("ko");
            case "fr": case "de": case "es": return PACKS.get("latin");
            case "ru": return PACKS.get("cyrillic");
            case "zh": case "en": default: return PACKS.get("ch");
        }
    }

    public static Map<String, Pack> packs() { return PACKS; }

    public static File packFile(Context ctx, Pack p) { return new File(new File(ctx.getFilesDir(), DIR), p.recFile); }

    public static boolean hasPack(Context ctx, String code) {
        Pack p = PACKS.get(code);
        if (p == null) return false;
        if (p.bundled) return true;
        File f = packFile(ctx, p);
        return f.exists() && f.length() > 1000000;
    }

    public interface DownloadListener { void progress(int percent, boolean done, String error); }

    /** 下载某个语言的识别模型；回调是后台线程。 */
    public static void download(Context ctx, String code, DownloadListener l) {
        Pack p = PACKS.get(code);
        if (p == null || p.bundled) { l.progress(100, true, null); return; }
        File dir = new File(ctx.getFilesDir(), DIR);
        if (!dir.exists() && !dir.mkdirs()) { l.progress(0, true, "无法创建目录"); return; }
        File tmp = new File(dir, p.recFile + ".tmp");
        File dst = packFile(ctx, p);
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE + p.url).openConnection();
            conn.setConnectTimeout(20000);
            conn.setReadTimeout(60000);
            conn.setRequestProperty("User-Agent", "MirrorLingo");
            int total = conn.getContentLength();
            InputStream in = conn.getInputStream();
            OutputStream out = new FileOutputStream(tmp);
            byte[] buf = new byte[128 * 1024];
            long got = 0;
            int n;
            int last = -1;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                got += n;
                if (total > 0) {
                    int pc = (int) (got * 100 / total);
                    if (pc >= last + 10) { last = pc; l.progress(pc, false, null); }
                }
            }
            out.close();
            in.close();
            if (tmp.length() < 1000000) throw new Exception("下载不完整");
            if (dst.exists()) dst.delete();
            if (!tmp.renameTo(dst)) throw new Exception("保存失败");
            l.progress(100, true, null);
        } catch (Exception e) {
            if (tmp.exists()) tmp.delete();
            l.progress(0, true, e.getMessage() == null ? e.toString() : e.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private OrtEnvironment env;
    private OrtSession det;
    private OrtSession rec;
    private String[] keys;
    private String detInputName;
    private String recInputName;
    private String loadedPack;
    private boolean ready;

    public synchronized void init(Context ctx, String packCode) throws Exception {
        Pack pack = PACKS.get(packCode);
        if (pack == null) pack = PACKS.get("ch");
        if (!hasPack(ctx, pack.code)) throw new Exception("未下载「" + pack.label + "」识别模型");
        if (ready && pack.code.equals(loadedPack)) return;
        long t0 = System.currentTimeMillis();
        File dir = new File(ctx.getFilesDir(), DIR);
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("无法创建模型目录");
        copyAsset(ctx, "ppocr/det.onnx", new File(dir, "det.onnx"));
        copyAsset(ctx, "ppocr/ppocr_keys_v1.txt", new File(dir, "ppocr_keys_v1.txt"));
        copyAsset(ctx, "ppocr/dict/japan_dict.txt", new File(dir, "dict/japan_dict.txt"));
        copyAsset(ctx, "ppocr/dict/korean_dict.txt", new File(dir, "dict/korean_dict.txt"));
        copyAsset(ctx, "ppocr/dict/latin_dict.txt", new File(dir, "dict/latin_dict.txt"));
        copyAsset(ctx, "ppocr/dict/cyrillic_dict.txt", new File(dir, "dict/cyrillic_dict.txt"));
        if (pack.bundled) copyAsset(ctx, "ppocr/" + pack.recFile, new File(dir, pack.recFile));

        keys = readKeys(new File(dir, pack.keyFile));
        if (env == null) env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        int threads = Math.min(4, Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
        opts.setIntraOpNumThreads(threads);
        if (det == null) {
            det = env.createSession(new File(dir, "det.onnx").getAbsolutePath(), opts);
            detInputName = det.getInputNames().iterator().next();
        }
        if (rec != null) { rec.close(); rec = null; }
        rec = env.createSession(new File(dir, pack.recFile).getAbsolutePath(), opts);
        recInputName = rec.getInputNames().iterator().next();
        loadedPack = pack.code;
        ready = true;
        Logx.i("ppocr", "初始化 " + pack.code + " 完成 " + (System.currentTimeMillis() - t0)
                + "ms keys=" + keys.length);
    }

    public boolean isReady() { return ready; }

    public synchronized List<Ocr.Line> recognize(Bitmap bmp) throws Exception {
        long t0 = System.currentTimeMillis();
        List<Rect> boxes = detect(bmp);
        Logx.i("ppocr", "检测到 " + boxes.size() + " 个文本框 " + (System.currentTimeMillis() - t0) + "ms");
        List<Ocr.Line> lines = new ArrayList<>();
        for (Rect box : boxes) {
            Ocr.Line line = recognizeBox(bmp, box);
            if (line != null && line.text != null && !line.text.trim().isEmpty()) lines.add(line);
            if (lines.size() >= 60) break;
        }
        Collections.sort(lines, new Comparator<Ocr.Line>() {
            @Override public int compare(Ocr.Line a, Ocr.Line b) {
                if (a.box == null || b.box == null) return 0;
                int ay = a.box.top / 14, by = b.box.top / 14;
                if (ay != by) return ay - by;
                return a.box.left - b.box.left;
            }
        });
        Logx.i("ppocr", "识别完成 " + lines.size() + " 行 " + (System.currentTimeMillis() - t0) + "ms");
        return lines;
    }

    // ---------------- 检测 ----------------

    private List<Rect> detect(Bitmap bmp) throws Exception {
        int w = bmp.getWidth(), h = bmp.getHeight();
        float scale = Math.min(1f, 960f / Math.max(w, h));
        int dw = Math.max(32, (int) Math.round(w * scale / 32.0) * 32);
        int dh = Math.max(32, (int) Math.round(h * scale / 32.0) * 32);
        Bitmap small = Bitmap.createScaledBitmap(bmp, dw, dh, true);
        int[] px = new int[dw * dh];
        small.getPixels(px, 0, dw, 0, 0, dw, dh);
        if (small != bmp) small.recycle();

        float[] data = new float[3 * dw * dh];
        int area = dw * dh;
        for (int i = 0; i < area; i++) {
            int c = px[i];
            data[i] = (Color.red(c) / 255f - 0.485f) / 0.229f;
            data[area + i] = (Color.green(c) / 255f - 0.456f) / 0.224f;
            data[2 * area + i] = (Color.blue(c) / 255f - 0.406f) / 0.225f;
        }
        long[] shape = {1, 3, dh, dw};
        List<Rect> out;
        try (OnnxTensor input = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)) {
            Map<String, OnnxTensor> feed = new HashMap<>();
            feed.put(detInputName, input);
            try (OrtSession.Result result = det.run(feed)) {
                float[][][][] prob = (float[][][][]) result.get(0).getValue();
                out = dbPostProcess(prob[0][0], dw, dh, w, h);
            }
        }
        return out;
    }

    private List<Rect> dbPostProcess(float[][] prob, int dw, int dh, int ow, int oh) {
        float thresh = 0.22f;
        boolean[] mask = new boolean[dw * dh];
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) mask[y * dw + x] = prob[y][x] > thresh;
        }
        boolean[] seen = new boolean[dw * dh];
        int[] queue = new int[dw * dh];
        List<Rect> boxes = new ArrayList<>();
        float sx = ow / (float) dw, sy = oh / (float) dh;
        for (int start = 0; start < mask.length; start++) {
            if (!mask[start] || seen[start]) continue;
            int head = 0, tail = 0;
            queue[tail++] = start;
            seen[start] = true;
            int minX = dw, minY = dh, maxX = 0, maxY = 0, count = 0;
            float sum = 0;
            while (head < tail) {
                int idx = queue[head++];
                int x = idx % dw, y = idx / dw;
                if (x < minX) minX = x;
                if (y < minY) minY = y;
                if (x > maxX) maxX = x;
                if (y > maxY) maxY = y;
                count++;
                sum += prob[y][x];
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dx = -1; dx <= 1; dx++) {
                        int nx = x + dx, ny = y + dy;
                        if (nx < 0 || ny < 0 || nx >= dw || ny >= dh) continue;
                        int ni = ny * dw + nx;
                        if (mask[ni] && !seen[ni]) { seen[ni] = true; queue[tail++] = ni; }
                    }
                }
                if (count > 200000) break;
            }
            if (count < 5) continue;
            if (sum / count < 0.35f) continue;
            int bw = maxX - minX + 1, bh = maxY - minY + 1;
            if (bw < 5 || bh < 5) continue;
            float padX = Math.max(4f, bw * 0.22f);
            float padY = Math.max(4f, bh * 0.22f);
            int l = (int) Math.max(0, (minX - padX) * sx);
            int t = (int) Math.max(0, (minY - padY) * sy);
            int r = (int) Math.min(ow, (maxX + 1 + padX) * sx);
            int b = (int) Math.min(oh, (maxY + 1 + padY) * sy);
            if (r - l < 6 || b - t < 6) continue;
            boxes.add(new Rect(l, t, r, b));
        }
        List<Rect> merged = new ArrayList<>();
        for (Rect r : boxes) {
            Rect hit = null;
            for (Rect m : merged) {
                int oy = Math.min(m.bottom, r.bottom) - Math.max(m.top, r.top);
                int minH = Math.min(m.height(), r.height());
                int gap = Math.max(m.left, r.left) - Math.min(m.right, r.right);
                if (minH > 0 && oy > minH * 0.5f && gap <= minH) { hit = m; break; }
            }
            if (hit != null) hit.union(r);
            else merged.add(new Rect(r));
        }
        return merged;
    }

    // ---------------- 识别 ----------------

    private Ocr.Line recognizeBox(Bitmap bmp, Rect box) throws Exception {
        int bw = box.width(), bh = box.height();
        if (bw < 6 || bh < 6) return null;
        int w = Math.max(16, Math.round(bw * 48f / bh));
        w = Math.min(w, 480);
        Bitmap crop = Bitmap.createBitmap(bmp, box.left, box.top, bw, bh);
        Bitmap scaled = Bitmap.createScaledBitmap(crop, w, 48, true);
        if (scaled != crop) crop.recycle();
        int[] px = new int[w * 48];
        scaled.getPixels(px, 0, w, 0, 0, w, 48);
        scaled.recycle();

        int area = w * 48;
        float[] data = new float[3 * area];
        for (int i = 0; i < area; i++) {
            int c = px[i];
            data[i] = (Color.red(c) / 255f - 0.5f) / 0.5f;
            data[area + i] = (Color.green(c) / 255f - 0.5f) / 0.5f;
            data[2 * area + i] = (Color.blue(c) / 255f - 0.5f) / 0.5f;
        }
        long[] shape = {1, 3, 48, w};
        String text;
        float conf;
        try (OnnxTensor input = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)) {
            Map<String, OnnxTensor> feed = new HashMap<>();
            feed.put(recInputName, input);
            try (OrtSession.Result result = rec.run(feed)) {
                float[][][] out = (float[][][]) result.get(0).getValue();
                StringBuilder sb = new StringBuilder();
                float sum = 0;
                int count = 0, prev = -1;
                for (int t = 0; t < out[0].length; t++) {
                    float[] row = out[0][t];
                    int best = 0;
                    float bestP = row[0];
                    for (int c = 1; c < row.length; c++) {
                        if (row[c] > bestP) { bestP = row[c]; best = c; }
                    }
                    sum += bestP;
                    count++;
                    if (best != 0 && best != prev) {
                        int ki = best - 1;
                        if (ki >= 0 && ki < keys.length) sb.append(keys[ki]);
                    }
                    prev = best;
                }
                text = sb.toString();
                conf = count > 0 ? sum / count : 0;
            }
        }
        if (text.trim().isEmpty()) return null;
        return new Ocr.Line(text.trim(), new Rect(box), (int) (conf * 100));
    }

    private static void copyAsset(Context ctx, String name, File dst) throws Exception {
        if (dst.exists() && dst.length() > 1024) return;
        File parent = dst.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) throw new Exception("无法创建目录");
        InputStream in = ctx.getAssets().open(name);
        OutputStream out = new FileOutputStream(dst);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.close();
        in.close();
    }

    private static String[] readKeys(File f) throws Exception {
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                new java.io.FileInputStream(f), "UTF-8"));
        List<String> list = new ArrayList<>();
        String line;
        while ((line = r.readLine()) != null) list.add(line.isEmpty() ? " " : line);
        r.close();
        return list.toArray(new String[0]);
    }

    public synchronized void close() {
        try { if (det != null) det.close(); } catch (Exception ignored) {}
        try { if (rec != null) rec.close(); } catch (Exception ignored) {}
        det = null; rec = null; ready = false; loadedPack = null;
    }
}
