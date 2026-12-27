package cn.tapfamily.local;

import java.security.MessageDigest;
import java.util.List;
import java.util.ArrayList;

/**
 * One ephemeral WeChat window. Inspect toolbar, contacts, single-person
 * info and action areas. Reference coordinates use a 1272 px portrait width.
 * Text is rendered from the configured name using the local Android fonts.
 */
final class WxFrame {
    static final int INK=0, GREEN=1, SOFT=2, NAV=3, FAINT=4;
    static final int BASE=1272;
    static final int MASK_H=32;
    final WxPixels image;
    final int width, height, bottom;
    final float scale;

    WxFrame(WxPixels b) {this(b,b.getWidth()/(float)BASE);}
    boolean portrait() { return width>=720 && bottom>=2350 && bottom<=3200; }
    int p(int i) { return Math.round(i*scale); }

    static final class Shape {
        int l,t,r,b;
        int count;
        int w(){return r-l;}
        int h(){return b-t;}
        int cx(){return (l+r)/2;}
        int cy(){return (t+b)/2;}
        boolean has(){return count>5 && w()>=2 && h()>=2;}
        byte[] bits;
        Shape(int[] rgb,int width,int height,int mode,boolean lightText) {
            l=width;t=height;r=b=0;
            boolean[] pixels=new boolean[width*height];
            for(int y=0,i=0;y<height;y++) for(int x=0;x<width;x++,i++) {
                int c=rgb[i],red=(c>>16)&255,g=(c>>8)&255,blue=c&255;
                boolean ink;
                if(mode==NAV && Rules.badge(red,g,blue))continue;
                if(mode==GREEN) ink=g-red>52 && g-blue>18 && g>110;
                else {
                    int val=(red*3+g*6+blue)/10;
                    boolean soft=mode==SOFT || mode==NAV;
                    ink=lightText?val>(soft?79:106):val<(mode==FAINT?217:soft?187:158);
                }
                if(ink){
                    pixels[i]=true; count++;
                    if(y<t)t=y;if(y>=b)b=y+1;if(x<l)l=x;if(x>=r)r=x+1;
                }
            }
            if(!has())return;
            int mw=Math.min(768,Math.max(2,Math.round(MASK_H*w()/(float)h())));
            bits=new byte[mw*MASK_H];
            for(int y=0;y<MASK_H;y++)
                for(int x=0;x<mw;x++){
                    int j=(t+(2*y+1)*h()/(MASK_H*2))*width+l+(2*x+1)*w()/(mw*2);
                    if(pixels[j])bits[y*mw+x]=1;
                }
        }

        // Dice overlap on tightly bounded glyphs allows different font sizes.
        int match(Shape ref) {
            if(bits==null || ref.bits==null)return 0;
            int m=bits.length/MASK_H,n=ref.bits.length/MASK_H;
            if(Math.abs(m-n)>Math.max(3,Math.max(m,n)*0.16f))return 0;
            int best=0;
            for(int dy=-1;dy<=1;dy++) for(int dx=-1;dx<=1;dx++){
                int union=0,same=0;
                for(int y=0;y<MASK_H;y++)for(int x=0;x<m;x++){
                    int rx=(2*x+1)*n/(2*m)+dx,ry=y+dy;
                    int a=bits[y*m+x];
                    int b=rx<0||rx>=n||ry<0||ry>=MASK_H?0:ref.bits[ry*n+rx];
                    union+=a+b;
                    same+=a&b;
                }
                if(union>0)best=Math.max(best,200*same/union);
            }
            return best;
        }

        int score(String expected) {
            if(!has() || expected.isEmpty())return 0;
            return Math.max(match(WxPixels.font(expected,false)),match(WxPixels.font(expected,true)));
        }
    }

    Shape region(int l,int t,int r,int b,int mode){
        l=Math.max(0,p(l)); t=Math.max(0,p(t));
        r=Math.min(width,p(r)); b=Math.min(height,p(b));
        if(l>=r || t>=b)return new Shape(new int[0],0,0,mode,false);
        int w=r-l,h=b-t;
        int[] a=new int[w*h];image.getPixels(a,0,w,l,t,w,h);
        int luminance=0;
        for(int i=0;i<9;i++)luminance+=(a[(h*i/9)*w]>>8)&255;
        Shape s=new Shape(a,w,h,mode,luminance<9*100);
        if(s.has()) { s.l=Math.round((s.l+l)/scale);s.t=Math.round((s.t+t)/scale);
            s.r=Math.round((s.r+l)/scale);s.b=Math.round((s.b+t)/scale); }
        return s;
    }
    Shape box(int l,int t,int r,int b){return region(l,t,r,b,INK);}
    // Segment a column into horizontal bands. The physical row locations and
    // text sizes come from the current frame, independent of font settings.
    List<Shape> textBands(int l,int t,int r,int b){
        List<Shape> result=new ArrayList<>();
        int left=p(l),top=p(t),w=p(r)-left,h=p(b)-top;
        if(w<=0 || h<=0 || left<0 || top<0 || left+w>width || top+h>height)return result;
        int[] block=new int[w*h];
        image.getPixels(block,0,w,left,top,w,h);
        boolean dark=((block[0]>>8)&255)<100;
        int start=-1,last=-1;
        for(int y=0;y<h;y++){
            int n=0;
            for(int x=0;x<w;x++){
                int c=block[y*w+x];
                int level=(((c>>16)&255)*3+((c>>8)&255)*6+(c&255))/10;
                if((c>>>24)>196 && (dark?level>106:level<158))n++;
            }
            if(n>=2 && n<w*.94f){if(start<0)start=y;last=y;}
            if(start>=0 && (y-last>=p(12) || y==h-1)){
                if(last-start>=p(21) && last-start<=p(103)){
                    int y0=Math.round((top+start)/scale),y1=Math.round((top+last+1)/scale);
                    result.add(box(l,y0-3,r,y1+3));
                }
                start=-1;
            }
        }
        return result;
    }
    boolean dims(Shape s,int w,int h,int err){
        return s.has() && Math.abs(s.w()-w)<=err && Math.abs(s.h()-h)<=err;
    }
    boolean colorLine(int y,int from,int to,int min,int max){
        if(p(y)<0||p(y)>=height)return false;
        for(int x=from;x<to;x+=19){
            int c=image.getPixel(p(x),p(y));
            int r=(c>>16)&255,g=(c>>8)&255,b=c&255;
            if(r<min||r>max||Math.abs(r-g)>8||Math.abs(r-b)>8)return false;
        }
        return true;
    }

    Shape nav(int l,int t,int r,int b){return region(l,t,r,b,NAV);}
    Shape search(){return nav(943,137,1118,299);}
    Shape title(){return box(244,149,1028,292);}
    Shape back(){return nav(18,138,110,324);}
    Shape ellipsis(){return nav(1090,196,1258,254);}
    Shape plusBottom(){return nav(1124,bottom-243,1269,bottom-74);}
    static final class Target {
        final Rules.Route route;
        final int x,y;
        Target(Rules.Route route,Shape shape){
            this.route=route;x=shape==null?0:shape.cx();y=shape==null?0:shape.cy();
        }
    }
    private boolean magnifier(Shape icon) {
        if(!dims(icon,59,59,13) || Math.abs(icon.cx()-1037)>46 || Math.abs(icon.cy()-225)>25)return false;
        // The lens has a clear center, a circular rim and a handle at bottom right.
        int x=icon.l,y=icon.t,w=icon.w(),h=icon.h();
        return !nav(x+w/4,y+h/4,x+3*w/5,y+3*h/5).has() &&
                nav(x+w/4,y-1,x+3*w/5,y+h/5).has() &&
                nav(x-1,y+h/4,x+w/5,y+3*h/5).has() &&
                nav(x+4*w/5,y+4*h/5,icon.r+1,icon.b+1).has();
    }
    private Target tabs(){
        // Read the text line below the icons, outside red dots and unread counts.
        String[] labels={"微信","通讯录","发现","我"};
        int b=bottom-56,t=b-81;
        // The selected label may be higher than the default icon baseline.
        // Find the blank band between icons and labels, using the first tab.
        Shape baseline=nav(54,bottom-132,263,b);
        if(!baseline.has())return null;
        int top=baseline.b;
        for(int y=baseline.b-1;y>=bottom-168;y-=3){
            if(y<baseline.b-19 && !nav(54,y-7,263,y+1).has())break;
            top=y;
        }
        t=top-2;
        int count=0;
        Shape first=null;
        for(int i=0;i<4;i++){
            int center=BASE*(2*i+1)/8;
            Shape title=nav(center-115,t,center+115,b);
            if(Math.abs(title.cx()-center)>22 || title.score(labels[i])<68)continue;
            if(i==0)first=title;
            count++;
        }
        if(first==null || count<3)return null;
        boolean active=region(first.l-3,t,first.r+3,b,GREEN).score(labels[0])>=65;
        Shape lens=search();
        Rules.Route route=Rules.navigation(count,true,active,magnifier(lens));
        return new Target(route,route==Rules.Route.FIRST_TAB?first:lens);
    }
    // This menu may be a separate, much smaller application window. Only
    // dismiss a positively identified WeChat menu, never a permission dialog.
    static boolean quickMenu(WxPixels image,int displayWidth){
        float scale=displayWidth/(float)BASE;
        int w=Math.round(image.getWidth()/scale),h=Math.round(image.getHeight()/scale);
        if(w<430 || w>540 || h<690 || h>980)return false;
        WxFrame menu=new WxFrame(image,scale);
        return menu.nav(164,60,w-21,161).score("发起群聊")>=71 &&
                menu.nav(164,240,w-21,341).score("添加朋友")>=71;
    }
    static int[] fontHint(WxPixels image,int displayWidth){
        float scale=displayWidth/(float)BASE;
        int w=Math.round(image.getWidth()/scale),h=Math.round(image.getHeight()/scale);
        if(w<935 || w>1190 || h<490 || h>960)return null;
        WxFrame dialog=new WxFrame(image,scale);
        Shape title=dialog.box(40,54,w-40,219);
        Shape skip=dialog.box(13,h-173,w/2-9,h-29);
        Shape settings=dialog.box(w/2+9,h-173,w-13,h-29);
        if(title.score("微信可设置字体大小")<70 || skip.score("暂不设置")<72 ||
                settings.score("前往设置")<72 || Math.abs(skip.cy()-settings.cy())>8 ||
                Math.abs(skip.cx()-w/4)>32 || Math.abs(settings.cx()-3*w/4)>32)return null;
        return new int[]{dialog.p(skip.cx()),dialog.p(skip.cy())};
    }
    private WxFrame(WxPixels image,float scale){
        this.image=image;width=image.getWidth();height=image.getHeight();
        this.scale=scale;bottom=Math.round(height/scale);
    }
    Target route(){
        if(!portrait())return new Target(Rules.Route.WAIT,null);
        Target tabs=tabs();
        if(tabs!=null)return tabs;
        if(searchPage())return new Target(Rules.Route.CLOSE_SEARCH,back());
        if(chat())return new Target(Rules.Route.CLOSE_CHAT,back());
        Shape arrow=back();
        if(dims(arrow,30,56,13) && Math.abs(arrow.cy()-224)<18){
            Shape s=title();
            if(Math.abs(s.cx()-636)<30 && Math.abs(s.cy()-225)<21){
                for(String page:new String[]{"聊天信息","设置","通用","界面与显示","朋友设置","朋友权限","个人信息","新的朋友","标签","群聊","通讯录管理","朋友圈","收藏","我的收藏","表情","查找聊天记录"})
                    if(s.score(page)>=75)return new Target(Rules.Route.CLOSE_INFO,arrow);
            }
        }
        if(choice().ok())return new Target(Rules.Route.CLOSE_SHEET,null);
        return new Target(Rules.Route.WAIT,null);
    }
    boolean searchPage(){
        Shape arrow=back();
        return portrait() && dims(arrow,30,57,13) && Math.abs(arrow.cy()-258)<=20 &&
                (colorLine(187,260,1080,232,247) || colorLine(187,260,1080,22,67));
    }
    static final class Contact {
        final Shape item,type;
        final int offset;
        final Rules.Section section;
        Contact(Shape item,Shape type,int center,Rules.Section section){
            this.item=item;this.type=type;this.offset=center-586;this.section=section;
        }
    }
    private boolean separator(int y){
        return colorLine(y,4,1266,227,244) || colorLine(y,4,1266,0,23);
    }
    private int groupEnd(int heading){
        // Look for a full-width section gap after one and only one row.
        for(int y=heading+216;y<=heading+347;y+=3){
            if(!separator(y) || !separator(y+12))continue;
            while(y>heading+208 && separator(y-1))y--;
            if(separator(y+49) || separator(y-5))return -1;
            return y;
        }
        return -1;
    }
    private boolean secondContactGroup(int divider){
        // A second contacts section (for instance after a frequent hit)
        // makes the result ambiguous. Only read potential heading strips.
        for(int y=divider;y<divider+665;y+=6){
            if(!separator(y) || !separator(y+9))continue;
            Shape label=box(24,y+36,468,y+137);
            if(label.score("联系人")>=71 || label.score("最常使用")>=71)return true;
            y+=118;
        }
        return false;
    }
    Contact contact(String name){
        if(!searchPage())return null;
        List<Shape> headers=textBands(22,362,531,531);
        if(headers.isEmpty())return null;
        Shape heading=headers.get(0);
        Rules.Section section=Rules.section(heading.score("联系人"),heading.score("最常使用"));
        if(section==Rules.Section.UNKNOWN || Math.abs(heading.l-52)>19)return null;
        int end=groupEnd(heading.cy());
        if(end<0)return null;
        int center=end-Math.round((end-heading.cy())*.397f);
        int top=heading.b+20,bottom=end-8;
        boolean frequent=section==Rules.Section.FREQUENT;
        int column=Math.max(174,Math.round(heading.l*3.55f));
        Shape item=region(column,top,1252,bottom,GREEN);
        if(!item.has() || Math.abs(item.l-heading.l*4.25f)>26)return null;
        int split=frequent ? item.b+10 : bottom;
        Shape row=region(column,top,1252,split,SOFT);
        if(!row.has() || !Rules.completeRow(section,center,item.l,item.t,item.r,item.b,
                row.l,row.t,row.r,row.b))return null;
        Shape type=frequent ? region(column,split,1252,bottom,SOFT) : null;
        boolean aligned=type!=null && type.has() && Math.abs(type.l-item.l)<=9 &&
                type.t>item.b+7 && type.cy()-center>=31 && type.cy()-center<=90 &&
                type.h()>=32 && type.h()<=82 && Math.abs(type.w()-3.2f*type.h())<28;
        if(!Rules.validSection(section,item.score(name),type==null?0:type.score("联系人"),
                aligned,end>0,secondContactGroup(end)))return null;
        return new Contact(item,type,center,section);
    }
    boolean chat(){
        Shape a=back(),dots=ellipsis();
        return dims(a,30,56,13) && Math.abs(a.cy()-224)<18 && dims(dots,59,11,10)
                && Math.abs(dots.cy()-a.cy())<9 && Math.abs(dots.cx()-1174)<29;
    }
    enum Title { MISSING, MATCH, AMBIGUOUS }
    private static final int MIN_TITLE_SCORE=77;
    Title checkTitle(String name,List<String> otherNames){
        Shape s=title();
        if(!chat() || Math.abs(s.cx()-636)>=27 || Math.abs(s.cy()-back().cy())>=17
                || s.score(name)<MIN_TITLE_SCORE)return Title.MISSING;
        // One altered stroke can be lost in a whole-line similarity score.
        // Never pick the highest scoring person or switch the requested card.
        for(String other:otherNames){
            if(!name.equals(other) && s.score(other)>=MIN_TITLE_SCORE)return Title.AMBIGUOUS;
        }
        return Title.MATCH;
    }
    boolean readyPlus(){
        Shape plus=plusBottom();
        Shape face=nav(997,bottom-243,1121,bottom-74);
        return dims(plus,86,86,16) && Math.abs(plus.cx()-1196)<21
            && Math.abs(plus.cy()-(bottom-164))<46 && Math.abs(plus.cy()-face.cy())<12
            && dims(face,86,86,17);
    }
    Shape videoButton(){
        // Anchor the video glyph to its own label and the gallery label.
        // No reliance on the slot number or the location of a message badge.
        for(Shape gallery:textBands(76,bottom-685,318,bottom-355)){
            if(gallery.score("相册")<67)continue;
            int y=gallery.cy();
            for(int col=1;col<4;col++){
                int x=gallery.cx()+291*col;
                Shape label=box(x-139,y-53,x+139,y+53);
                if(Math.abs(label.cx()-x)>22 || Math.abs(label.cy()-y)>15 || label.score("视频通话")<70)continue;
                Shape icon=nav(x-77,y-218,x+77,y-68);
                if(dims(icon,101,56,18) && Math.abs(icon.cx()-label.cx())<19
                        && Math.abs(icon.cy()-label.cy()+147)<36)return icon;
            }
        }
        return null;
    }
    // Store only a digest. Quantization discards insignificant color noise.
    private void digest(MessageDigest md,int l,int t,int r,int b,int step,boolean mono){
        for(int y=p(t);y<p(b);y+=step)for(int x=p(l);x<p(r);x+=step){
            int c=image.getPixel(x,y);
            md.update((byte)(mono ? ((c>>8)&255)/128 : ((c>>16)&255)/32));
            if(!mono){md.update((byte)(((c>>8)&255)/32));md.update((byte)((c&255)/32));}
        }
    }
    void contactProof(MessageDigest md,Contact hit){
        int d=hit.offset;
        digest(md,61,534+d,166,638+d,4,false);
        if(hit.type==null){
            digest(md,211,512+d,1190,660+d,2,true);
            return;
        }
        // Version 1.1 hashed this rectangle before WeChat added its gray
        // contact-type label. Only replace that verified label with its local
        // background. Keep the avatar and every other proof sample unchanged.
        Shape type=hit.type;
        int bg=(image.getPixel(p(type.r+12),p(type.cy()))>>8)&255;
        int left=p(type.l-2),right=p(type.r+2),top=p(type.t-2),bottom=p(type.b+2);
        for(int y=p(512+d);y<p(660+d);y+=2)for(int x=p(211);x<p(1190);x+=2){
            boolean label=x>=left && x<right && y>=top && y<bottom;
            md.update((byte)((label?bg:(image.getPixel(x,y)>>8)&255)/128));
        }
    }
    void titleProof(MessageDigest md){digest(md,211,159,1060,278,2,true);}

    // A verified one-to-one info page has one member followed by the
    // dashed 'add' tile. Use its position as the anchor for both routes.
    private boolean caption(Shape label,String name){
        if(label.score(name)>=68)return true;
        // A large WeChat font abbreviates the caption below the photo. Only
        // this secondary label may be shortened. The chat title on both sides
        // of this page and any search/launcher query must still be complete.
        if(label.w()<126 || label.h()<32)return false;
        for(int i=name.length()-1;i>=2;i--){
            String prefix=name.substring(0,i);
            if(label.score(prefix+"...")>=68 || label.score(prefix+"…")>=68)return true;
        }
        return false;
    }
    private int photoX,photoY,photoRadius;
    String avatarSignature(){
        if(photoX==0 || photoY==0)return "";
        return Avatar.signature(image,p(photoX-photoRadius),p(photoY-photoRadius),
                p(photoX+photoRadius),p(photoY+photoRadius));
    }
    String personProof(String name,MessageDigest md){
        photoX=photoY=0;
        if(!dims(back(),30,56,13) || title().score("聊天信息")<75)return "";
        Shape plus=region(279,336,535,628,SOFT);
        if(!dims(plus,172,172,14) || Math.abs(plus.cx()-394)>43 || Math.abs(plus.cy()-479)>54)return "";
        int x=plus.cx(),y=plus.cy();
        if(!dims(region(x-56,y-55,x+56,y+55,SOFT),71,71,9))return "";
        int cx=Math.round(x/3f);
        Shape label=region(cx-129,y+plus.h()/2+9,cx+129,y+202,FAINT);
        if(!label.has() || Math.abs(label.cx()-cx)>18 || !caption(label,name))return "";
        // The default blank placeholder must not be accepted as a person.
        Shape photo=region(cx-98,y-98,cx+98,y+98,SOFT);
        if(!photo.has() || photo.w()<94 || photo.h()<94 || photo.count<490)return "";
        photoX=cx;photoY=y;photoRadius=Math.round((plus.w()+plus.h())*76f/356);
        md.reset();
        md.update(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        md.update((byte)0);
        digest(md,cx-76,y-76,cx+76,y+76,4,false);
        md.update(label.bits);
        return Rules.hex(md.digest());
    }

    static final class Choice {
        int first,second,cancel,score1,score2,score3,firstX;
        boolean ok(){return score1>=72 && score2>=72 && score3>=68 &&
                Math.abs(second-first-195)<38 && Math.abs(cancel-second-(second-first)-29)<17;}
        @Override public String toString(){
            return first+"/"+second+"/"+cancel+" match "+score1+"/"+score2+"/"+score3;
        }
    }
    private int menuSplit(int[] line){
        int t=p(line[0]-5),h=p(line[1]+5)-t,left=p(331),w=p(608)-left;
        int[] px=new int[w*h];image.getPixels(px,0,w,left,t,w,h);
        boolean dark=((px[0]>>8)&255)<120;
        int begin=-1,end=-1;
        for(int x=0;x<w;x++){
            int count=0;
            for(int y=0;y<h;y++){
                int g=(px[y*w+x]>>8)&255;
                if(dark?g>115:g<151)count++;
            }
            if(count<2)continue;
            if(begin<0)begin=x;
            else if(end-begin>=p(39) && x-end>=p(18))return Math.round((left+(x+end)/2)/scale);
            end=x;
        }
        return -1;
    }
    Choice choice(){
        Choice out=new Choice();
        if(!portrait())return out;
        // A dialog has a different window inset from the activity. Locate the
        // three text bands relative to each other before selecting an option.
        int left=p(510),top=p(bottom-730),w=p(362),h=p(718);
        int[] px=new int[w*h];image.getPixels(px,0,w,left,top,w,h);
        boolean dark=((px[(h-1)*w]>>8)&255)<120;
        List<int[]> bands=new ArrayList<>();int start=-1,last=-1;
        for(int y=0;y<h;y++){
            int n=0;
            for(int x=0;x<w;x++){
                int c=px[y*w+x],g=(c>>8)&255;
                if((c>>>24)>196 && (dark?g>115:g<151))n++;
            }
            if(n>=3 && n<w*0.88f){if(start<0)start=y;last=y;}
            if(start>=0 && (y-last>=p(9)||y==h-1)){
                if(last-start>=p(27) && last-start<=p(102))
                    bands.add(new int[]{Math.round((start+top)/scale),Math.round((last+1+top)/scale)});
                start=-1;
            }
        }
        if(bands.size()!=3)return out;
        int[] a=bands.get(0),b=bands.get(1),c=bands.get(2);
        out.first=(a[0]+a[1])/2;out.second=(b[0]+b[1])/2;out.cancel=(c[0]+c[1])/2;
        if(bottom-out.cancel<38 || bottom-out.cancel>229)return out;
        int split=menuSplit(a);
        if(split<446 || split>570)return out;
        Shape s1=box(split,a[0]-7,927,a[1]+7),s2=box(split,b[0]-7,927,b[1]+7);
        Shape s3=box(340,c[0]-7,929,c[1]+7);
        if(Math.abs(s1.cx()-667)>35 || Math.abs(s2.cx()-667)>35 || Math.abs(s3.cx()-636)>32)return out;
        out.firstX=s1.cx();
        out.score1=s1.score("视频通话");out.score2=s2.score("语音通话");out.score3=s3.score("取消");
        Shape icon=box(332,a[0]-15,split,a[1]+15);
        if(!dims(icon,61,40,17) || Math.abs(icon.cy()-s1.cy())>14)out.score1=0;
        return out;
    }
}

