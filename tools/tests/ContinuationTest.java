import com.serenova.mirrorlingo.Blocks;
import java.util.List;

public class ContinuationTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    public static void main(String[] a){
        // 宽行 + 左对齐短尾行 → 应合并
        int[][] r1={{100,100,600,140},{100,150,250,190}};
        String[] t1={"Running. Return to the home screen and tap the bubble","for more options."};
        List<Blocks.Block> b1=Blocks.group(r1,t1,1000,2222);
        check("左对齐短尾行合并", b1.size()==1, "blocks="+b1.size());
        check("框覆盖到最后一行右边界内", b1.get(0).l==100 && b1.get(0).b==190, "l="+b1.get(0).l+" b="+b1.get(0).b);

        // 宽行 + 右对齐短尾行 → 应合并
        int[][] r2={{100,300,600,340},{450,350,600,390}};
        String[] t2={"A long first line of the paragraph","the end."};
        check("右对齐短尾行合并", Blocks.group(r2,t2,1000,2222).size()==1, "");

        // 宽行 + 居中/不对齐短行 → 不合并
        int[][] r3={{100,500,600,540},{300,550,450,590}};
        String[] t3={"A long first line of the paragraph","short bit"};
        check("不对齐短行不合并", Blocks.group(r3,t3,1000,2222).size()==2, "");

        // 行距过大时不合并（段落之间）
        int[][] r4={{100,700,600,740},{100,830,250,870}};
        String[] t4={"paragraph one line","next"};
        check("行距过大即使对齐也不合并", Blocks.group(r4,t4,1000,2222).size()==2, "");

        // 左右并排气泡不应因对齐误合并
        int[][] r5={{60,900,300,940},{500,900,760,940}};
        String[] t5={"left bubble","right bubble"};
        check("并排气泡不合并", Blocks.group(r5,t5,1000,2222).size()==2, "");

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
