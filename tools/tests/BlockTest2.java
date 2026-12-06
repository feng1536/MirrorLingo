import com.serenova.mirrorlingo.Blocks;
import java.util.List;

public class BlockTest2 {
    static int fail = 0;
    static void check(String n, boolean c, String d) {
        System.out.println((c ? "PASS  " : "FAIL  ") + n + (d.isEmpty() ? "" : "  " + d));
        if (!c) fail++;
    }
    public static void main(String[] a) {
        // 行高 40，行距 12、24、32 分别测试（阈值 0.6*40=24）
        int[][] tight = {{100,100,400,140},{100,152,410,192},{100,204,400,244}};
        String[] tt = {"a","b","c"};
        check("行距 12 合并", Blocks.group(tight, tt, 1000, 2222).size()==1, "");

        int[][] loose = {{100,100,400,140},{100,200,410,240},{100,300,400,340}};
        check("行距 32 不合并（段落间距）", Blocks.group(loose, tt, 1000, 2222).size()==3, "");

        // 宽度差 3 倍不合并
        int[][] wide = {{100,400,600,440},{300,450,450,490}};
        String[] wt = {"this is a long line of text","short"};
        check("宽度差过大不合并", Blocks.group(wide, wt, 1000, 2222).size()==2, "");

        // 合并后行高合理
        List<Blocks.Block> b = Blocks.group(tight, tt, 1000, 2222);
        check("合并块带行高", b.get(0).lineHeight >= 35 && b.get(0).lineHeight <= 45, "lineH="+b.get(0).lineHeight);

        // 原有气泡测试仍正常
        int[][] bub = {{100,100,400,140},{100,150,420,190},{110,200,380,240}};
        String[] bt = {"Hey! Did you hear","that strange noise","outside last night?"};
        List<Blocks.Block> bb = Blocks.group(bub, bt, 1000, 2222);
        check("气泡三行仍合并", bb.size()==1 && bb.get(0).text.contains("night"), "blocks="+bb.size());

        System.out.println(fail==0 ? "ALL PASS" : fail+" FAILED");
        if (fail>0) System.exit(1);
    }
}
