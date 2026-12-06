package com.serenova.mirrorlingo;

/**
 * 按颜色区域找译文框：从文字框四周的背景色开始做区域生长，
 * 遇到明显色差（气泡描边、图案边缘）就停，得到的连通区域就是气泡/文字块的范围。
 * 找不到干净区域（文字直接压在图案上）时返回 null，调用方退回按字号框定。
 *
 * 纯 Java（int[] 像素数组），可以在电脑上直接单测。
 */
public final class RegionFinder {

    private RegionFinder() {}

    /**
     * @param px   整张图 ARGB 像素
     * @param w,h  图像尺寸
     * @param l,t,r,b 文字框（像素）
     * @param bg   背景色（文字框四周采样得到）
     * @param tol  颜色容差（三通道差的绝对值之和）
     * @param maxArea 区域面积上限（像素），超过视为“漏到整页背景”，放弃
     * @return {l,t,r,b} 或 null
     */
    public static int[] grow(int[] px, int w, int h, int l, int t, int r, int b,
                             int bg, int tol, int maxArea) {
        int bw = r - l, bh = b - t;
        if (px == null || w <= 0 || h <= 0 || bw <= 0 || bh <= 0) return null;

        int wx = Math.max(0, l - Math.max(8, bw));
        int wy = Math.max(0, t - Math.max(8, bh));
        int wx2 = Math.min(w, r + Math.max(8, bw));
        int wy2 = Math.min(h, b + Math.max(8, bh));
        int ww = wx2 - wx, wh = wy2 - wy;
        if (ww <= 0 || wh <= 0) return null;

        boolean[] vis = new boolean[ww * wh];
        int[] stack = new int[Math.min(ww * wh, 200000)];
        int sp = 0;
        int bgR = (bg >> 16) & 0xFF, bgG = (bg >> 8) & 0xFF, bgB = bg & 0xFF;

        // 文字框四周的种子点
        for (int x = l; x <= r; x += 3) {
            sp = seed(px, w, h, wx, wy, ww, wh, x, t - 2, bgR, bgG, bgB, tol, vis, stack, sp);
            sp = seed(px, w, h, wx, wy, ww, wh, x, b + 2, bgR, bgG, bgB, tol, vis, stack, sp);
        }
        for (int y = t; y <= b; y += 3) {
            sp = seed(px, w, h, wx, wy, ww, wh, l - 2, y, bgR, bgG, bgB, tol, vis, stack, sp);
            sp = seed(px, w, h, wx, wy, ww, wh, r + 2, y, bgR, bgG, bgB, tol, vis, stack, sp);
        }

        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE;
        int maxX = -1, maxY = -1;
        int area = 0;

        while (sp > 0) {
            int idx = stack[--sp];
            int x = wx + idx % ww;
            int y = wy + idx / ww;
            if (x < minX) minX = x;
            if (y < minY) minY = y;
            if (x > maxX) maxX = x;
            if (y > maxY) maxY = y;
            area++;
            if (area > maxArea) return null;

            sp = push(px, w, h, wx, wy, ww, wh, x - 1, y, bgR, bgG, bgB, tol, vis, stack, sp);
            sp = push(px, w, h, wx, wy, ww, wh, x + 1, y, bgR, bgG, bgB, tol, vis, stack, sp);
            sp = push(px, w, h, wx, wy, ww, wh, x, y - 1, bgR, bgG, bgB, tol, vis, stack, sp);
            sp = push(px, w, h, wx, wy, ww, wh, x, y + 1, bgR, bgG, bgB, tol, vis, stack, sp);
        }

        if (area < 40) return null;
        int rl = minX, rt = minY, rr = maxX + 1, rb = maxY + 1;
        // 区域顶到搜索窗边缘 = 已经漏到整页背景，放弃
        if (rl <= wx + 1 || rt <= wy + 1 || rr >= wx2 - 1 || rb >= wy2 - 1) return null;
        // 区域在自身外接矩形里的占比：真气泡/色块接近 1，噪声或漏色会明显偏低
        long rectArea = (long) (rr - rl) * (rb - rt);
        if (rectArea <= 0 || (double) area / rectArea < 0.72) return null;
        // 必须包住文字框，且不能比文字框大太多（避免框到整页背景）
        if (rl > l + 4 || rt > t + 4 || rr < r - 4 || rb < b - 4) return null;
        int boxArea = bw * bh;
        if (boxArea > 0 && area > boxArea * 10) return null;
        return new int[]{rl, rt, rr, rb};
    }

    private static int seed(int[] px, int w, int h, int wx, int wy, int ww, int wh,
                            int x, int y, int bgR, int bgG, int bgB, int tol,
                            boolean[] vis, int[] stack, int sp) {
        return push(px, w, h, wx, wy, ww, wh, x, y, bgR, bgG, bgB, tol, vis, stack, sp);
    }

    private static int push(int[] px, int w, int h, int wx, int wy, int ww, int wh,
                            int x, int y, int bgR, int bgG, int bgB, int tol,
                            boolean[] vis, int[] stack, int sp) {
        if (x < wx || y < wy || x >= wx + ww || y >= wy + wh) return sp;
        int idx = (y - wy) * ww + (x - wx);
        if (idx < 0 || idx >= vis.length || vis[idx]) return sp;
        int c = px[y * w + x];
        int dr = Math.abs(((c >> 16) & 0xFF) - bgR);
        int dg = Math.abs(((c >> 8) & 0xFF) - bgG);
        int db = Math.abs((c & 0xFF) - bgB);
        if (dr + dg + db > tol) return sp;
        vis[idx] = true;
        if (sp < stack.length) stack[sp++] = idx;
        return sp;
    }
}
