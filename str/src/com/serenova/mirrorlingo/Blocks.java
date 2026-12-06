package com.serenova.mirrorlingo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 把 OCR 切碎的单行合并成「对话块 / 气泡块」。
 * 漫画里一句台词常被切成 2~4 行，逐行翻译和排版会碎成一片；
 * 先按位置和重叠度聚成块，再整段翻译、按块排版。
 *
 * 纯 Java 实现，方便在电脑上直接跑单元测试。
 */
public final class Blocks {

    public static class Block {
        public int l, t, r, b;
        public String text;
        public int lineCount;
        public int lineHeight = 20;
        public float avgGap = -1f;

        public Block(int l, int t, int r, int b, String text) {
            this.l = l;
            this.t = t;
            this.r = r;
            this.b = b;
            this.text = text;
            this.lineCount = 1;
            this.lineHeight = height();
        }

        public int width() { return Math.max(1, r - l); }
        public int height() { return Math.max(1, b - t); }
        public int centerX() { return (l + r) / 2; }
    }

    private Blocks() {}

    private static final class Line {
        int l, t, r, b;
        String text;
        Line(int l, int t, int r, int b, String text) {
            this.l = l; this.t = t; this.r = r; this.b = b; this.text = text;
        }
        int width() { return Math.max(1, r - l); }
        int height() { return Math.max(1, b - t); }
        int centerX() { return (l + r) / 2; }
    }

    /**
     * 同行碎片融合：OCR 常把一行拆成好几段（例如 "Hello" 和 "world" 各成一个框），
     * 这些段横向相邻但没有重叠，后面的按重叠合并就合不到一起，框会碎成小方块。
     * 这里先把同一行、横向相邻的段合起来，用首段左边 + 末段右边作为整行范围。
     */
    static List<Line> fuse(List<Line> lines) {
        List<Line> work = new ArrayList<>(lines);
        Collections.sort(work, new Comparator<Line>() {
            @Override public int compare(Line a, Line b) {
                if (a.t != b.t) return a.t - b.t;
                return a.l - b.l;
            }
        });
        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 6) {
            changed = false;
            for (int i = 0; i < work.size(); i++) {
                Line a = work.get(i);
                for (int j = i + 1; j < work.size(); j++) {
                    Line b = work.get(j);
                    if (b.t > a.b + a.height()) break;
                    if (!sameRow(a, b) || !closeHorizontally(a, b)) continue;
                    a.l = Math.min(a.l, b.l);
                    a.t = Math.min(a.t, b.t);
                    a.r = Math.max(a.r, b.r);
                    a.b = Math.max(a.b, b.b);
                    a.text = join(a.text, b.text);
                    work.remove(j);
                    j--;
                    changed = true;
                }
            }
        }
        return work;
    }

    private static boolean sameRow(Line a, Line b) {
        int overlap = Math.min(a.b, b.b) - Math.max(a.t, b.t);
        int minH = Math.min(a.height(), b.height());
        return minH > 0 && overlap >= minH * 0.45f;
    }

    private static boolean closeHorizontally(Line a, Line b) {
        int gap = Math.max(a.l, b.l) - Math.min(a.r, b.r);
        int h = Math.max(a.height(), b.height());
        // 相邻或轻微重叠；超过 1.2 倍行高视为不同栏
        return gap <= h * 1.2f;
    }

    private static String join(String a, String b) {
        if (a == null || a.isEmpty()) return b;
        if (b == null || b.isEmpty()) return a;
        char last = a.charAt(a.length() - 1);
        char first = b.charAt(0);
        boolean cjk = (last > 0x2E80 && last < 0x9FFF) || (first > 0x2E80 && first < 0x9FFF);
        return cjk ? a + b : a + " " + b;
    }

    /**
     * @param rects  每行 {left, top, right, bottom}，图像坐标
     * @param texts  每行文字
     * @param imgW/imgH 图像尺寸，用于限制单块高度、避免跨栏
     */
    public static List<Block> group(int[][] rects, String[] texts, int imgW, int imgH) {
        List<Line> lines = new ArrayList<>();
        if (rects != null) {
            for (int i = 0; i < rects.length; i++) {
                int[] r = rects[i];
                String t = texts != null && i < texts.length ? texts[i] : "";
                if (r == null || t == null || t.trim().isEmpty()) continue;
                lines.add(new Line(r[0], r[1], r[2], r[3], t.trim()));
            }
        }
        lines = fuse(lines);

        Collections.sort(lines, new Comparator<Line>() {
            @Override public int compare(Line a, Line b) {
                if (a.t != b.t) return a.t - b.t;
                return a.l - b.l;
            }
        });

        List<Block> blocks = new ArrayList<>();
        int maxBlockH = Math.max(60, (int) (imgH * 0.32f));

        for (Line line : lines) {
            Block best = null;
            int bestGap = Integer.MAX_VALUE;
            for (Block b : blocks) {
                int gap = line.t - b.b;
                int lineH = Math.max(8, Math.min(line.height(), b.lineHeight));
                int hMax = Math.max(line.height(), b.lineHeight);
                // 标题和正文的字号差太多，不合成一块（避免译文混在一起）
                if (hMax > lineH * 1.6f) continue;
                // 与块左/右边缘基本对齐的行，允许更大的行距（段落最后一行常常很短）
                boolean leftAligned = Math.abs(line.l - b.l) <= Math.max(8, (int) (b.width() * 0.15f));
                boolean rightAligned = Math.abs(line.r - b.r) <= Math.max(8, (int) (b.width() * 0.15f));
                boolean aligned = leftAligned || rightAligned;

                // 行距阈值随该块自己的字号/实测行距自适应：
                // 大字号宽松、小字号严格；已经有 2 行以上时跟随实际行距
                float ratio = aligned ? 1.3f : 0.7f;
                int maxGap = (int) (lineH * ratio);
                if (b.avgGap >= 0 && b.lineCount >= 2) {
                    maxGap = Math.max(maxGap, (int) (b.avgGap * 2.2f));
                }
                int cap = (int) (lineH * (aligned ? 1.3f : 1.15f));
                maxGap = Math.max(6, Math.min(maxGap, cap));
                if (gap > maxGap || gap < -lineH / 2) continue;

                int ow = Math.min(line.r, b.r) - Math.max(line.l, b.l);
                int minW = Math.min(line.width(), b.width());
                if (ow <= 0 || ow < minW * 0.32f) continue;

                int dc = Math.abs(line.centerX() - b.centerX());
                if (!aligned && dc > Math.max(line.width(), b.width()) * 0.65f) continue;

                int wMax = Math.max(line.width(), b.width());
                int wMin = Math.min(line.width(), b.width());
                // 未对齐时才用宽度差挡碎片；对齐的短行视为续行
                if (!aligned && wMin > 0 && wMax > wMin * 2.4f) continue;

                int newTop = Math.min(b.t, line.t);
                int newBottom = Math.max(b.b, line.b);
                if (newBottom - newTop > maxBlockH) continue;

                if (gap < bestGap) {
                    best = b;
                    bestGap = gap;
                }
            }
            if (best != null) {
                best.l = Math.min(best.l, line.l);
                best.t = Math.min(best.t, line.t);
                best.r = Math.max(best.r, line.r);
                best.b = Math.max(best.b, line.b);
                best.text = best.text + " " + line.text;
                if (best.text.length() > 700) best.text = best.text.substring(0, 700);
                best.lineHeight = (best.lineHeight * best.lineCount + line.height()) / (best.lineCount + 1);
                int mergeGap = Math.max(0, line.t - best.b);
                best.avgGap = best.avgGap < 0 ? mergeGap : (best.avgGap * 0.65f + mergeGap * 0.35f);
                best.lineCount++;
            } else {
                blocks.add(new Block(line.l, line.t, line.r, line.b, line.text));
            }
        }

        Collections.sort(blocks, new Comparator<Block>() {
            @Override public int compare(Block a, Block b) {
                if (a.t != b.t) return a.t - b.t;
                return a.l - b.l;
            }
        });
        return blocks;
    }

    /** 不合并时的退化路径：每行一块。 */
    public static List<Block> perLine(int[][] rects, String[] texts) {
        List<Block> out = new ArrayList<>();
        if (rects == null || rects.length == 0) return out;
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < rects.length; i++) {
            int[] r = rects[i];
            String t = texts != null && i < texts.length ? texts[i] : "";
            if (r == null || t == null || t.trim().isEmpty()) continue;
            lines.add(new Line(r[0], r[1], r[2], r[3], t.trim()));
        }
        for (Line l : fuse(lines)) out.add(new Block(l.l, l.t, l.r, l.b, l.text));
        return out;
    }
}
