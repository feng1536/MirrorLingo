import com.serenova.mirrorlingo.Blocks;

public class FontGapTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    public static void main(String[] a){
        // 小字号：行高 20，行距 14 → 合并
        int[][] r1={{100,100,400,120},{100,134,400,154}};
        check("小字号 行距14 合并", Blocks.group(r1,new String[]{"a","b"},1000,2222).size()==1, "");

        // 小字号：行距 30 → 不合并（超过 0.82*20≈19）
        int[][] r2={{100,200,400,220},{100,250,400,270}};
        check("小字号 行距30 不合并", Blocks.group(r2,new String[]{"a","b"},1000,2222).size()==2, "");

        // 大字号：行高 60，行距 42 → 合并（0.82*60≈49）
        int[][] r3={{100,400,500,460},{100,502,500,562}};
        check("大字号 行距42 合并", Blocks.group(r3,new String[]{"a","b"},1000,2222).size()==1, "");

        // 大字号：行距 80 → 不合并
        int[][] r4={{100,700,500,760},{100,840,500,900}};
        check("大字号 行距80 不合并", Blocks.group(r4,new String[]{"a","b"},1000,2222).size()==2, "");

        // 同一绝对行距（30）在小字号下拆开、大字號下合上，说明阈值跟字号走
        int[][] small={{100,1000,400,1020},{100,1050,400,1070}};      // 行高20 间距30
        int[][] big={{100,1200,500,1260},{100,1290,500,1350}};        // 行高60 间距30
        boolean s2=Blocks.group(small,new String[]{"a","b"},1000,2222).size()==2;
        boolean b1=Blocks.group(big,new String[]{"a","b"},1000,2222).size()==1;
        check("相同间距随字号变化判断", s2 && b1, "small="+s2+" big="+b1);

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
