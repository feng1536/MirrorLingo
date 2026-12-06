package com.serenova.mirrorlingo;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** DeepSeek（OpenAI 兼容）翻译客户端。 */
public final class DeepSeek {

    public static class Result {
        public boolean ok;
        public String error;
        public List<String> lines = new ArrayList<>();
    }

    private DeepSeek() {}

    public static String langName(String code) {
        switch (code == null ? "" : code) {
            case "en": return "English";
            case "ja": return "日本語";
            case "ko": return "한국어";
            case "fr": return "français";
            case "de": return "Deutsch";
            case "es": return "español";
            case "ru": return "русский";
            case "zh":
            default: return "简体中文";
        }
    }

    private static String systemPrompt(String src, String dst) {
        String target = langName(dst);
        return "把输入里的每一行翻译成" + target + "（源语言：" + langName(src) + "）。"
                + "输入是 JSON {\"lines\":[...]}，只输出 JSON {\"lines\":[...]}，"
                + "长度必须与输入一致，每行都要有译文；专有名词、数字、网址、代码保持原样；不要解释。";
    }

    private static final java.util.concurrent.ExecutorService POOL =
            java.util.concurrent.Executors.newFixedThreadPool(2);

    /** 分块并发：超过 12 行时拆成两块并行请求，整体延迟接近减半。 */
    public static Result translate(Context ctx, List<String> lines, String dir) {
        String src = "zh-en".equals(dir) ? "zh" : "en";
        String dst = "zh-en".equals(dir) ? "en" : "zh";
        return translate(ctx, lines, src, dst);
    }

    public static Result translate(Context ctx, List<String> lines, String src, String dst) {
        Result r = new Result();
        String key = Prefs.key(ctx);
        if (key.isEmpty()) {
            r.error = "未填写 DeepSeek API Key";
            return r;
        }
        if (lines.isEmpty()) {
            r.ok = true;
            return r;
        }
        if (lines.size() <= 12) {
            return translateOnce(ctx, lines, src, dst);
        }
        int mid = lines.size() / 2;
        try {
            final Context c0 = ctx;
            final List<String> part1 = new ArrayList<>(lines.subList(0, mid));
            final List<String> part2 = new ArrayList<>(lines.subList(mid, lines.size()));
            final String d = dst;
            final String s0 = src;
            java.util.concurrent.Future<Result> f1 = POOL.submit(new java.util.concurrent.Callable<Result>() {
                @Override public Result call() { return translateOnce(c0, part1, s0, d); }
            });
            java.util.concurrent.Future<Result> f2 = POOL.submit(new java.util.concurrent.Callable<Result>() {
                @Override public Result call() { return translateOnce(c0, part2, s0, d); }
            });
            Result r1 = f1.get(70, java.util.concurrent.TimeUnit.SECONDS);
            Result r2 = f2.get(70, java.util.concurrent.TimeUnit.SECONDS);
            if (!r1.ok) return r1;
            if (!r2.ok) return r2;
            r.lines = new ArrayList<>(r1.lines);
            r.lines.addAll(r2.lines);
            r.ok = r.lines.size() == lines.size();
            if (!r.ok) r.error = "分块翻译返回行数不一致";
            return r;
        } catch (Exception e) {
            r.error = "并发翻译失败：" + e.getMessage();
            return r;
        }
    }

    public static void warmUp(Context ctx) {
        String key = Prefs.key(ctx);
        if (key.isEmpty()) return;
        final Context c = ctx;
        POOL.submit(new Runnable() {
            @Override public void run() {
                try {
                    List<String> one = new ArrayList<>();
                    one.add("ok");
                    translateOnce(c, one, "en", "zh");
                } catch (Throwable ignored) {}
            }
        });
    }

    private static Result translateOnce(Context ctx, List<String> lines, String src, String dst) {
        Result r = new Result();
        String key = Prefs.key(ctx);
        if (key.isEmpty()) {
            r.error = "未填写 DeepSeek API Key";
            return r;
        }
        if (lines.isEmpty()) {
            r.ok = true;
            return r;
        }
        try {
            JSONArray arr = new JSONArray();
            for (String s : lines) arr.put(s);
            JSONObject payload = new JSONObject();
            payload.put("lines", arr);

            JSONArray messages = new JSONArray();
            messages.put(new JSONObject().put("role", "system").put("content", systemPrompt(src, dst)));
            messages.put(new JSONObject().put("role", "user").put("content", payload.toString()));

            JSONObject body = new JSONObject();
            body.put("model", Prefs.model(ctx));
            body.put("temperature", 0.1);
            body.put("stream", false);
            body.put("messages", messages);
            body.put("max_tokens", 2048);
            try {
                body.put("response_format", new JSONObject().put("type", "json_object"));
            } catch (Exception ignored) {}

            String content = post(ctx, Prefs.base(ctx), key, body.toString());
            r.lines = parseLines(content, lines.size());
            if (r.lines.isEmpty()) {
                r.error = "返回内容无法解析";
                return r;
            }
            r.ok = true;
            return r;
        } catch (Exception e) {
            r.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return r;
        }
    }

    public static Result ping(Context ctx) {
        List<String> one = new ArrayList<>();
        one.add("Screen translation is ready.");
        Result r = translate(ctx, one, "en-zh");
        if (r.ok && !r.lines.isEmpty()) return r;
        return r;
    }

    private static List<String> parseLines(String content, int expected) {
        List<String> out = new ArrayList<>();
        String s = content == null ? "" : content.trim();
        if (s.startsWith("```")) {
            int nl = s.indexOf('\n');
            if (nl > 0) s = s.substring(nl + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
            s = s.trim();
        }
        try {
            int start = s.indexOf('{');
            int end = s.lastIndexOf('}');
            if (start >= 0 && end > start) {
                JSONObject o = new JSONObject(s.substring(start, end + 1));
                JSONArray a = o.optJSONArray("lines");
                if (a != null) {
                    for (int i = 0; i < a.length(); i++) out.add(a.optString(i, ""));
                }
            }
        } catch (Exception ignored) {}
        if (out.isEmpty()) {
            try {
                int start = s.indexOf('[');
                int end = s.lastIndexOf(']');
                if (start >= 0 && end > start) {
                    JSONArray a = new JSONArray(s.substring(start, end + 1));
                    for (int i = 0; i < a.length(); i++) {
                        JSONObject o = a.optJSONObject(i);
                        if (o != null) out.add(o.optString("t", o.optString("translation", "")));
                        else out.add(a.optString(i, ""));
                    }
                }
            } catch (Exception ignored) {}
        }
        if (out.isEmpty()) {
            // 最后兜底：按换行拆
            for (String line : s.split("\n")) {
                String t = TextUtil.clean(line);
                if (!t.isEmpty()) out.add(t);
            }
        }
        // 长度对齐，避免错位
        while (out.size() < expected) out.add("");
        if (out.size() > expected) out = new ArrayList<>(out.subList(0, expected));
        return out;
    }

    private static String post(Context ctx, String endpoint, String key, String body) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(endpoint);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(30000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("Authorization", "Bearer " + key);

            OutputStream os = conn.getOutputStream();
            os.write(body.getBytes(StandardCharsets.UTF_8));
            os.flush();
            os.close();

            int code = conn.getResponseCode();
            InputStream in = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String response = readAll(in);
            if (code != 200) {
                throw new Exception(friendlyError(code, response));
            }
            JSONObject o = new JSONObject(response);
            JSONObject choice = o.optJSONArray("choices") != null && o.optJSONArray("choices").length() > 0
                    ? o.optJSONArray("choices").optJSONObject(0) : null;
            if (choice == null) throw new Exception("接口返回为空");
            JSONObject msg = choice.optJSONObject("message");
            String content = msg == null ? null : msg.optString("content", null);
            if (content == null || content.trim().isEmpty()) throw new Exception("接口没有返回译文");
            return content;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String friendlyError(int code, String response) {
        String detail = TextUtil.truncate(TextUtil.clean(response), 120);
        switch (code) {
            case 401: return "API Key 无效或已失效（401）";
            case 402: return "DeepSeek 账户余额不足（402）";
            case 429: return "请求太频繁，稍后再试（429）";
            case 400: return "请求参数有误（400）：" + detail;
            case 500:
            case 502:
            case 503: return "DeepSeek 服务暂时不可用（" + code + "）";
            default: return "接口错误 " + code + "：" + detail;
        }
    }

    private static String readAll(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }
}
