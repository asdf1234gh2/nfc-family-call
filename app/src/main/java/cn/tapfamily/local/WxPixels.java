package cn.tapfamily.local;

import android.graphics.*;
import android.util.LruCache;
import cn.tapfamily.local.WxFrame.Shape;

/** Only the lifetime of one captured WeChat window. Cache fonts, never images. */
final class WxPixels {
    private final Bitmap image;
    private static final LruCache<String,Shape> fonts=new LruCache<>(48);
    WxPixels(Bitmap image){this.image=image;}
    int getWidth(){return image.getWidth();}
    int getHeight(){return image.getHeight();}
    int getPixel(int x,int y){return image.getPixel(x,y);}
    void getPixels(int[] px,int offset,int stride,int x,int y,int w,int h){
        image.getPixels(px,offset,stride,x,y,w,h);
    }
    static void clear(){fonts.evictAll();}
    static Shape font(String text,boolean bold){
        String key=(bold?"b":"r")+text;
        Shape cached=fonts.get(key);
        if(cached!=null)return cached;
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        paint.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        paint.setTextSize(56);
        int w=Math.min(2048,(int)Math.ceil(paint.measureText(text))+32),h=104;
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);canvas.drawColor(Color.WHITE);paint.setColor(Color.BLACK);
        canvas.drawText(text,14,74,paint);
        int[] a=new int[w*h];b.getPixels(a,0,w,0,0,w,h);b.recycle();
        Shape shape=new Shape(a,w,h,WxFrame.INK,false);
        fonts.put(key,shape);return shape;
    }
}

