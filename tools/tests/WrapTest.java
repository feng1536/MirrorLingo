import com.serenova.mirrorlingo.TextFit;
import java.util.*;

public class WrapTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    static final TextFit.Measure M = new TextFit.Measure(){
        public float width(String s,float size){float w=0;for(int i=0;i<s.length();i++){char c=s.charAt(i);w+=(c>0x2E80)?size:size*0.58f;}return w;}
    };
    public static void main(String[] a){
        String en="Translation engine DeepSeek has the best quality offline uses the built in dictionary";
        TextFit.Plan p=TextFit.plan(en,200,200,20,9,1.12f,M);
        boolean noSplit=true;
        Set<String> words=new HashSet<>(Arrays.asList(en.split(" ")));
        for(String line: p.lines){
            for(String w: line.split(" ")) if(!words.contains(w)) noSplit=false;
        }
        check("英文按单词换行，不拆单词", noSplit, "lines="+p.lines);
        check("行数合理", p.lines.size()>=3, "lines="+p.lines.size());

        String longWord="Supercalifragilisticexpialidocious";
        TextFit.Plan p2=TextFit.plan(longWord,120,200,20,9,1.12f,M);
        check("超长单词才按字符拆", p2.lines.size()>1 && p2.lines.get(0).length()<longWord.length(), "lines="+p2.lines);

        String zh="电池充电很快为了节省电力关闭后台应用并降低屏幕亮度";
        TextFit.Plan p3=TextFit.plan(zh,150,120,22,9,1.12f,M);
        check("中文按字折行", p3.lines.size()>2, "lines="+p3.lines.size());

        // 混合：中文 + 英文单词
        String mix="电池 charging quickly 为了节省电力";
        TextFit.Plan p4=TextFit.plan(mix,160,200,20,9,1.12f,M);
        boolean ok=true;
        for(String line: p4.lines) if(line.contains("charg") && !line.contains("charging") && !line.contains("quickly")) ok=false;
        check("中英混合不拆英文词", ok, "lines="+p4.lines);

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
