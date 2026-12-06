package com.serenova.mirrorlingo;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * PP-OCR（PaddleOCR 移动端）引擎：DBNet 检测 + CTC 识别。
 * 目前内置中文模型（同时覆盖英文），其它语种由 Tesseract 兜底。
 */
public class PpOcr {

    private static final String DIR = "ppocr";
    private static final String[] ASSETS = {"det.onnx", "rec_ch.onnx", "ppocr_keys_v1.txt"};

    private OrtEnvironment env;
    private OrtSession det;
    private OrtSession rec;
    private String[] keys;
    private String detInputName;
    private String recInputName;
    private boolean ready;

    public synchronized void init(Context ctx) throws Exception {
        if (ready) return;
        long t0 = System.currentTimeMillis();
        File dir = new File(ctx.getFilesDir(), DIR);
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("无法创建模型目录");
        for (String name : ASSETS) {
            File f = new File(dir, name);
            if (f.exists() && f.length() > 1024) continue;
            InputStream in = ctx.getAssets().open(DIR + "/" + name);
            OutputStream out = new FileOutputStream(f);
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.close();
            in.close();
        }
        keys = readKeys(new File(dir, "ppocr_keys_v1.txt"));
        env = OrtEnvironment.getEnvironment();
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        int threads = Math.min(4, Math.max(1, Runtime.getRuntime().availableProcessors() - 1));
        opts.setIntraOpNumThreads(threads);
        det = env.createSession(new File(dir, "det.onnx").getAbsolutePath(), opts);
        rec = env.createSession(new File(dir, "rec_ch.onnx").getAbsolutePath(), opts);
        detInputName = det.getInputNames().iterator().next();
        recInputName = rec.getInputNames().iterator().next();
        ready = true;
        Logx.i("ppocr", "初始化完成 " + (System.currentTimeMillis() - t0) + "ms keys=" + keys.length);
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
            if (lines.size() >= 40) break;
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
        List<Rect> out = new ArrayList<>();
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

    /** 简化版 DB 后处理：阈值 + 连通域 + 外接框 + 外扩。 */
    private List<Rect> dbPostProcess(float[][] prob, int dw, int dh, int ow, int oh) {
        float thresh = 0.3f;
        boolean[] mask = new boolean[dw * dh];
        for (int y = 0; y < dh; y++) {
            for (int x = 0; x < dw; x++) {
                mask[y * dw + x] = prob[y][x] > thresh;
            }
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
                        if (mask[ni] && !seen[ni]) {
                            seen[ni] = true;
                            queue[tail++] = ni;
                        }
                    }
                }
                if (count > 200000) break;
            }
            if (count < 8) continue;
            if (sum / count < 0.45f) continue;
            int bw = maxX - minX + 1, bh = maxY - minY + 1;
            if (bw < 6 || bh < 6) continue;
            float padX = Math.max(3f, bw * 0.12f);
            float padY = Math.max(3f, bh * 0.12f);
            int l = (int) Math.max(0, (minX - padX) * sx);
            int t = (int) Math.max(0, (minY - padY) * sy);
            int r = (int) Math.min(ow, (maxX + 1 + padX) * sx);
            int b = (int) Math.min(oh, (maxY + 1 + padY) * sy);
            if (r - l < 8 || b - t < 8) continue;
            boxes.add(new Rect(l, t, r, b));
        }
        // 合并高度重叠且水平相邻的碎片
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
        w = Math.min(w, 320);
        Bitmap crop = Bitmap.createBitmap(bmp, box.left, box.top, bw, bh);
        Bitmap scaled = Bitmap.createScaledBitmap(crop, w, 48, true);
        if (scaled != crop) crop.recycle();
        int[] px = new int[w * 48];
        scaled.getPixels(px, 0, w, 0, 0, w, 48);
        if (scaled != bmp) scaled.recycle();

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
                int count = 0;
                int prev = -1;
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

    private static String[] readKeys(File f) throws Exception {
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                new java.io.FileInputStream(f), "UTF-8"));
        List<String> list = new ArrayList<>();
        String line;
        while ((line = r.readLine()) != null) {
            if (line.isEmpty()) list.add(" ");
            else list.add(line);
        }
        r.close();
        return list.toArray(new String[0]);
    }

    public synchronized void close() {
        try { if (det != null) det.close(); } catch (Exception ignored) {}
        try { if (rec != null) rec.close(); } catch (Exception ignored) {}
        det = null;
        rec = null;
        ready = false;
    }
}
