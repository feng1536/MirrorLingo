import com.serenova.mirrorlingo.RegionFinder;

public class RegionTest {
    static int fail=0;
    static void check(String n, boolean c, String d){System.out.println((c?"PASS  ":"FAIL  ")+n+(d.isEmpty()?"":"  "+d)); if(!c)fail++;}
    static int[] img(int w,int h,int bg){int[] p=new int[w*h]; for(int i=0;i<p.length;i++)p[i]=bg; return p;}
    static void rect(int[] p,int w,int l,int t,int r,int b,int c){for(int y=t;y<b;y++)for(int x=l;x<r;x++)p[y*w+x]=c;}
    public static void main(String[] a){
        int W=200,H=140;
        // 深色背景 + 白色气泡（40,30)-(160,110)，气泡内有黑色文字
        int[] p1=img(W,H,0xFF202020);
        rect(p1,W,40,30,160,110,0xFFF2F2F2);
        for(int i=0;i<3;i++) rect(p1,W,60,50+i*15,140,56+i*15,0xFF101010);
        int[] box1={62,52,138,88};
        int[] g1=RegionFinder.grow(p1,W,H,box1[0],box1[1],box1[2],box1[3],0xFFF2F2F2,70,9*76*36);
        check("找到白气泡范围", g1!=null, "g="+(g1==null?"null":java.util.Arrays.toString(g1)));
        if(g1!=null){
            check("范围接近气泡边界", Math.abs(g1[0]-40)<=3 && Math.abs(g1[1]-30)<=3 && Math.abs(g1[2]-160)<=3 && Math.abs(g1[3]-110)<=3,
                    java.util.Arrays.toString(g1));
        }

        // 无边界：整页同色，区域会漏到全图，应返回 null（面积超限）
        int[] p2=img(W,H,0xFFF5F5F5);
        rect(p2,W,60,50,140,90,0xFF101010);
        int[] g2=RegionFinder.grow(p2,W,H,62,52,138,88,0xFFF5F5F5,70,9*76*36);
        check("整页白底时不乱框（面积超限返回 null）", g2==null, "g="+(g2==null?"null":java.util.Arrays.toString(g2)));

        // 噪声背景：没有稳定颜色区域
        int[] p3=img(W,H,0xFF202020);
        java.util.Random rnd=new java.util.Random(7);
        for(int i=0;i<p3.length;i++){int v=40+rnd.nextInt(150);p3[i]=0xFF000000|(v<<16)|(v<<8)|v;}
        int[] g3=RegionFinder.grow(p3,W,H,62,52,138,88,0xFF888888,70,9*76*36);
        check("花背景不乱框", g3==null, "g="+(g3==null?"null":java.util.Arrays.toString(g3)));

        System.out.println(fail==0?"ALL PASS":fail+" FAILED");
        if(fail>0)System.exit(1);
    }
}
