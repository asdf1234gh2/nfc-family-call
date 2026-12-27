package cn.tapfamily.local;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.HashMap;

/** Desktop fixtures. Only compiled by test.ps1, never shipped in the APK. */
final class WxPixels {
    final BufferedImage image;
    final Graphics2D g;
    final static int DARK=0xff191919,WHITE=0xffffffff,RED=0xffff4247,GREEN=0xff07c160;
    static final HashMap<String,WxFrame.Shape> fonts=new HashMap<>();
    WxPixels(int w,int h){
        image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        clear();
    }
    void clear(){rect(0,0,getWidth(),getHeight(),WHITE);}
    int getWidth(){return image.getWidth();}
    int getHeight(){return image.getHeight();}
    int getPixel(int x,int y){return image.getRGB(x,y);}
    void getPixels(int[] px,int offset,int stride,int x,int y,int w,int h){
        image.getRGB(x,y,w,h,px,offset,stride);
    }
    void rect(int x,int y,int w,int h,int c){g.setColor(new Color(c));g.fillRect(x,y,w,h);}
    void dot(int x,int y,int radius,int c){g.setColor(new Color(c));g.fillOval(x-radius,y-radius,radius*2,radius*2);}
    static WxFrame.Shape font(String text,boolean bold){
        String key=(bold?"bold":"regular")+text;
        if(fonts.containsKey(key))return fonts.get(key);
        WxPixels canvas=new WxPixels(1050,108);
        Font face=new Font("Microsoft YaHei",bold?Font.BOLD:Font.PLAIN,56);
        if(face.canDisplayUpTo(text)>=0)throw new AssertionError("Chinese font unavailable");
        canvas.g.setFont(face);canvas.g.setColor(Color.BLACK);
        canvas.g.drawString(text,16,77);canvas.g.dispose();
        WxFrame.Shape s=new WxFrame.Shape(canvas.image.getRGB(0,0,1050,108,null,0,1050),1050,108,WxFrame.INK,false);
        fonts.put(key,s);
        return s;
    }
    int word(String text,int x,int cy,int h,int c,boolean centered){
        WxFrame.Shape s=font(text,false);
        int cols=s.bits.length/WxFrame.MASK_H,w=Math.round(cols*h/(float)WxFrame.MASK_H);
        int left=centered?x-w/2:x;
        for(int j=0;j<h;j++)for(int i=0;i<w;i++){
            int row=(2*j+1)*WxFrame.MASK_H/(2*h),col=(2*i+1)*cols/(2*w);
            if(s.bits[row*cols+col]!=0)image.setRGB(left+i,cy-h/2+j,c);
        }
        return w;
    }
}

