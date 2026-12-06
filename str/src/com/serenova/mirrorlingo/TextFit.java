package com.serenova.mirrorlingo;

import java.util.ArrayList;
import java.util.List;

/**
 * 多行排版：先按宽度折行，再逐级缩小字号，直到所有行都能放进框里。
 * 纯 Java（宽度测量通过接口注入），可以在电脑上直接单测。
 */
public final class TextFit {

    public interface Measure {
        float width(String s, float textSize);
    }

    public static final class Plan {
        public float size;
        public List<String> lines = new ArrayList<>();
        public boolean truncated;
    }

    private TextFit() {}

    public static Plan plan(String text, float maxW, float maxH, float maxSize,
                            float minSize, float lineFactor, Measure m) {
        Plan p = new Plan();
        String s = text == null ? "" : text.trim();
        if (s.isEmpty() || maxW <= 0 || maxH <= 0) {
            p.size = minSize;
            p.lines.add(s);
            return p;
        }
        float size = maxSize;
        while (size > minSize) {
            List<String> lines = wrap(s, maxW, size, m);
            if (lines.size() * size * lineFactor <= maxH) {
                p.size = size;
                p.lines = lines;
                return p;
            }
            size -= Math.max(0.6f, size * 0.06f);
        }
        p.size = minSize;
        p.lines = wrap(s, maxW, minSize, m);
        int maxLines = Math.max(1, (int) (maxH / (minSize * lineFactor)));
        if (p.lines.size() > maxLines) {
            p.lines = new ArrayList<>(p.lines.subList(0, maxLines));
            String last = p.lines.get(maxLines - 1);
            if (!last.endsWith("…")) p.lines.set(maxLines - 1, last + "…");
            p.truncated = true;
        }
        return p;
    }

    public static List<String> wrap(String text, float maxW, float size, Measure m) {
        List<String> out = new ArrayList<>();
        String s = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) {
            out.add("");
            return out;
        }
        String[] words = s.split(" ");
        StringBuilder line = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            String cand = line.length() == 0 ? w : line + " " + w;
            if (m.width(cand, size) <= maxW) {
                line.setLength(0);
                line.append(cand);
                continue;
            }
            if (line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
            }
            if (m.width(w, size) <= maxW) {
                line.append(w);
                continue;
            }
            // 单个词超过一行宽，才按字符拆
            StringBuilder part = new StringBuilder();
            for (int i = 0; i < w.length(); i++) {
                String c = String.valueOf(w.charAt(i));
                if (part.length() == 0 || m.width(part.toString() + c, size) <= maxW) {
                    part.append(c);
                } else {
                    out.add(part.toString());
                    part.setLength(0);
                    part.append(c);
                }
            }
            if (part.length() > 0) line.append(part);
        }
        if (line.length() > 0) out.add(line.toString());
        if (out.isEmpty()) out.add(s);
        return out;
    }
}
