package cn.tapfamily.local;

/**
 * Compares relative brightness in the same single-person avatar across
 * WeChat size settings. Never stores a bitmap or a grid of pixel values.
 */
final class Avatar {
    private static final int N=9;
    private static final int[] FROM={0,0,0,1},TO={1,N,N+1,N};

    static String signature(WxPixels frame,int left,int top,int right,int bottom){
        int w=right-left,h=bottom-top;
        if(w<N*4 || h<N*4 || left<0 || top<0 || right>frame.getWidth() || bottom>frame.getHeight())return "";
        int[] rgb=new int[w*h],cells=new int[N*N],sizes=new int[N*N];
        frame.getPixels(rgb,0,w,left,top,w,h);
        int sr=0,sg=0,sb=0;
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){
            int i=(y*N/h)*N+x*N/w,c=rgb[y*w+x];
            int r=(c>>16)&255,g=(c>>8)&255,b=c&255;
            sr+=r;sg+=g;sb+=b;
            cells[i]+=3*r+6*g+b;sizes[i]++;
        }
        for(int i=0;i<cells.length;i++)cells[i]/=sizes[i];
        byte[] code=new byte[35];
        code[0]=(byte)(sr/(w*h));code[1]=(byte)(sg/(w*h));code[2]=(byte)(sb/(w*h));
        int k=0,distinct=0;
        for(int y=0;y<N-1;y++)for(int x=0;x<N-1;x++){
            int base=y*N+x;
            for(int d=0;d<4;d++,k++){
                int delta=cells[base+FROM[d]]-cells[base+TO[d]];
                if(Math.abs(delta)>=100)distinct++;
                if(delta>0)code[3+k/8]|=1<<(k%8);
            }
        }
        return distinct>=52?Rules.hex(code):"";
    }
    static boolean close(String a,String b){
        if(a==null || b==null || !a.matches("[a-f0-9]{70}") || !b.matches("[a-f0-9]{70}"))return false;
        int changes=0;
        for(int i=0;i<70;i+=2){
            int x=Integer.parseInt(a.substring(i,i+2),16),y=Integer.parseInt(b.substring(i,i+2),16);
            if(i<6){
                if(Math.abs(x-y)>7)return false;
            }else changes+=Integer.bitCount(x^y);
        }
        return changes<=18;
    }
    private Avatar(){}
}

