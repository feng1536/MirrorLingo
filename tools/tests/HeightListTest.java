import com.serenova.mirrorlingo.Blocks;

public class HeightListTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    public static void main(String[] a){
        // 大标题 + 正文，左对齐、行距不小：不应合并
        int[][] r1={{100,100,700,160},{100,175,650,200}};
        String[] t1={"翻译引擎","DeepSeek 质量最好，离线用内置词典做逐词建议"};
        check("标题与正文（字号差大）不合并", Blocks.group(r1,t1,1000,2222).size()==2, "");

        // 列表 1. / 2. 行距 1.27 倍行高，左对齐：应合并
        int[][] r2={{100,300,600,330},{100,368,600,398}};
        String[] t2={"1. 填好 DeepSeek API Key","2. 点开始悬浮翻译"};
        check("列表项 1./2. 合并", Blocks.group(r2,t2,1000,2222).size()==1, "");

        // 同高、左对齐、行距 1.5 倍：仍不合并
        int[][] r3={{100,500,600,530},{100,575,600,605}};
        String[] t3={"paragraph line one","paragraph line two"};
        check("行距 1.5 倍不合并", Blocks.group(r3,t3,1000,2222).size()==2, "");

        // 同高、左对齐、行距 1.1 倍：合并
        int[][] r4={{100,700,600,730},{100,733,600,763}};
        check("行距 1.1 倍合并", Blocks.group(r4,new String[]{"a","b"},1000,2222).size()==1, "");

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
