import com.serenova.mirrorlingo.TextFit;
import java.util.List;

public class TextFitTest {
    static int fail = 0;
    static void check(String n, boolean c, String d) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n + (d.isEmpty() ? "" : "  " + d));
        if (!c) fail++;
    }
    static final TextFit.Measure M = new TextFit.Measure() {
        public float width(String s, float size) {
            float w = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                w += (c > 0x2E80) ? size : size * 0.58f;
            }
            return w;
        }
    };
    public static void main(String[] a) {
        TextFit.Plan p1 = TextFit.plan("Hello there", 400, 120, 24, 9, 1.12f, M);
        check("短句单行且用最大字号", p1.lines.size() == 1 && p1.size == 24, "size=" + p1.size + " lines=" + p1.lines.size());

        String longEn = "The battery is charging quickly. To save power, turn off background apps and reduce the screen brightness.";
        TextFit.Plan p2 = TextFit.plan(longEn, 220, 140, 24, 9, 1.12f, M);
        boolean fits = p2.lines.size() * p2.size * 1.12f <= 140 + 0.01f;
        check("长英文自动折行并放进框", p2.lines.size() > 1 && fits, "size=" + p2.size + " lines=" + p2.lines.size());
        check("行内不出现空串", !p2.lines.contains(""), "");

        String longZh = "电池充电很快为了节省电力关闭后台应用并降低屏幕亮度一次充满电通常需要大约九十分钟";
        TextFit.Plan p3 = TextFit.plan(longZh, 180, 120, 22, 9, 1.12f, M);
        boolean fits3 = p3.lines.size() * p3.size * 1.12f <= 120 + 0.01f;
        check("中文无空格也能折行", p3.lines.size() > 2 && fits3, "size=" + p3.size + " lines=" + p3.lines.size());

        TextFit.Plan p4 = TextFit.plan(longEn, 120, 40, 24, 9, 1.12f, M);
        check("小框会缩到最小字号", p4.size <= 9.5f && !p4.lines.isEmpty(), "size=" + p4.size);

        TextFit.Plan p5 = TextFit.plan("   ", 100, 50, 20, 9, 1.12f, M);
        check("空文本不崩溃", p5.lines.size() == 1, "lines=" + p5.lines.size());

        // 所有行宽度不超过框宽（允许最后一个字符溢出的情况应尽量避免）
        boolean widthOk = true;
        for (String line : p2.lines) if (M.width(line, p2.size) > 220 * 1.02f) widthOk = false;
        check("每行宽度不超框", widthOk, "");

        System.out.println(fail == 0 ? "ALL PASS" : fail + " FAILED");
        if (fail > 0) System.exit(1);
    }
}
