import com.serenova.mirrorlingo.TextFit;

public class TruncTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    static final TextFit.Measure M = new TextFit.Measure(){
        public float width(String s,float size){float w=0;for(int i=0;i<s.length();i++){char c=s.charAt(i);w+=(c>0x2E80)?size:size*0.58f;}return w;}
    };
    public static void main(String[] a){
        String longText="The offline engine uses the built-in English-Chinese dictionary for word by word and phrase matching without internet it gives suggested translation and a long sentence word order";
        TextFit.Plan p=TextFit.plan(longText, 60, 30, 20, 9, 1.12f, M);
        check("超小框会截断并加省略号", p.truncated && p.lines.get(p.lines.size()-1).endsWith("…"), "lines="+p.lines.size()+" last="+p.lines.get(p.lines.size()-1));
        int maxLines=Math.max(1,(int)(30/(9*1.12f)));
        check("行数不超过可容纳上限", p.lines.size()<=maxLines, "lines="+p.lines.size()+" max="+maxLines);

        TextFit.Plan p2=TextFit.plan("Hello", 300, 100, 20, 9, 1.12f, M);
        check("正常内容不截断", !p2.truncated, "");

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
