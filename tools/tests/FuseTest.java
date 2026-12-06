import com.serenova.mirrorlingo.Blocks;
import java.util.List;

public class FuseTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    public static void main(String[] a){
        // 同一行两段相邻英文
        int[][] r1={{100,100,200,140},{210,102,320,142}};
        String[] t1={"Hello","world"};
        List<Blocks.Block> b1=Blocks.group(r1,t1,1000,2222);
        check("同行碎片融合为一块", b1.size()==1, "blocks="+b1.size());
        check("融合框覆盖首段左边到末段右边", b1.get(0).l==100 && b1.get(0).r==320, "l="+b1.get(0).l+" r="+b1.get(0).r);
        check("文本拼接正确", b1.get(0).text.equals("Hello world"), b1.get(0).text);

        // 不同行不融合
        int[][] r2={{100,100,200,140},{100,200,300,240}};
        String[] t2={"one","two"};
        check("不同行不融合", Blocks.group(r2,t2,1000,2222).size()==2, "");

        // 横向间隔过大（不同栏）不融合
        int[][] r3={{100,100,200,140},{500,100,600,140}};
        String[] t3={"left","right"};
        check("跨栏不融合", Blocks.group(r3,t3,1000,2222).size()==2, "");

        // 中文碎片不加空格
        int[][] r4={{100,300,200,340},{205,300,320,340}};
        String[] t4={"电池","充电"};
        List<Blocks.Block> b4=Blocks.group(r4,t4,1000,2222);
        check("中文碎片直接拼接", b4.get(0).text.equals("电池充电"), b4.get(0).text);

        // 多行 + 碎片：先融合行，再合并块
        int[][] r5={{100,500,180,540},{190,500,300,540},{100,552,310,592}};
        String[] t5={"Hey!","Did you","hear that?"};
        List<Blocks.Block> b5=Blocks.group(r5,t5,1000,2222);
        check("碎片+多行合成一个气泡块", b5.size()==1 && b5.get(0).text.contains("Did you"), "blocks="+b5.size()+" text="+b5.get(0).text);

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
