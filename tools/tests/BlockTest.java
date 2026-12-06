import com.serenova.mirrorlingo.Blocks;
import java.util.List;

public class BlockTest {
    static int fail = 0;
    static void check(String name, boolean cond, String detail) {
        System.out.println((cond ? "PASS  " : "FAIL  ") + name + (detail.isEmpty() ? "" : "  " + detail));
        if (!cond) fail++;
    }
    public static void main(String[] args) {
        // 1) 一个气泡内 3 行，同一横坐标范围
        int[][] r1 = {{100,100,400,140},{100,150,420,190},{110,200,380,240}};
        String[] t1 = {"Hey! Did you hear","that strange noise","outside last night?"};
        List<Blocks.Block> b1 = Blocks.group(r1, t1, 1000, 2222);
        check("气泡内 3 行合并成 1 块", b1.size()==1, "blocks="+b1.size());
        check("合并文本包含全部内容", b1.get(0).text.contains("strange") && b1.get(0).text.contains("night"), b1.get(0).text);
        check("合并框覆盖三行", b1.get(0).t==100 && b1.get(0).b==240, "t="+b1.get(0).t+" b="+b1.get(0).b);

        // 2) 左右两个气泡同一高度，不应合并
        int[][] r2 = {{60,300,300,340},{500,300,760,340}};
        String[] t2 = {"No... I was asleep.","Then who turned on the light?"};
        List<Blocks.Block> b2 = Blocks.group(r2, t2, 1000, 2222);
        check("左右气泡不合并", b2.size()==2, "blocks="+b2.size());

        // 3) 上下两个段落，间距很大
        int[][] r3 = {{80,500,700,540},{80,760,700,800}};
        String[] t3 = {"First paragraph line.","Second paragraph line."};
        List<Blocks.Block> b3 = Blocks.group(r3, t3, 1000, 2222);
        check("大间距不合并", b3.size()==2, "blocks="+b3.size());

        // 4) 逐行模式
        List<Blocks.Block> b4 = Blocks.perLine(r1, t1);
        check("逐行模式保持 3 块", b4.size()==3, "blocks="+b4.size());

        // 5) 倾斜/轻微错位仍合并
        int[][] r5 = {{100,900,300,940},{90,950,310,990},{120,1000,290,1040}};
        String[] t5 = {"line one","line two","line three"};
        List<Blocks.Block> b5 = Blocks.group(r5, t5, 1000, 2222);
        check("轻微错位仍合并", b5.size()==1, "blocks="+b5.size());

        // 6) 超长列不会被合成一个巨块（高度上限 42%）
        int[][] r6 = new int[20][];
        String[] t6 = new String[20];
        for (int i=0;i<20;i++) { r6[i]=new int[]{100, 100+i*60, 800, 140+i*60}; t6[i]="line "+i; }
        List<Blocks.Block> b6 = Blocks.group(r6, t6, 1000, 2222);
        boolean heightOk = true;
        for (Blocks.Block b : b6) if (b.b-b.t > 2222*0.42f + 10) heightOk = false;
        check("超长内容被切成多块", b6.size()>1 && heightOk, "blocks="+b6.size());

        System.out.println(fail==0 ? "ALL PASS" : (fail+" FAILED"));
        if (fail>0) System.exit(1);
    }
}
