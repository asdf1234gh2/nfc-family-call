package cn.tapfamily.local;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.*;
import android.os.Bundle;
import java.util.Collections;
import java.util.List;

/**
 * Isolated test-only package. Renders synthetic controls using Android's
 * actual font rasterizer. No accessibility service, screenshots or UI input.
 */
public final class FontRunner extends Instrumentation {
    private static final String[][] PAIRS={
        {"女儿小雨","女儿小雪"},{"爸爸","妈妈"},{"妈妈","爸爸"},{"大儿子","二儿子"},
        {"二女儿微信","三女儿微信"},{"家人 01","家人 02"},{"Friend_01","Friend_5"},
        {"Friend_5","Friend_01"},{"三女儿微信","二女儿微信"},{"女儿小雪","女儿小雨"},
        {"Friend_A","Friend_01"},{"儿子小王","儿子小玉"},{"家人一号","家人二号"},{"老大","老二"}
    };
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
    private Canvas canvas;
    private WxFrame frame;
    private int titles,wrongBlocked,ambiguous,menus,voiceBlocked;

    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle result=new Bundle();
        Bitmap image=Bitmap.createBitmap(1272,2800,Bitmap.Config.ARGB_8888);
        boolean ok=false;
        try{
            canvas=new Canvas(image);
            canvas.drawColor(Color.WHITE);
            frame=new WxFrame(new WxPixels(image));
            for(int weight:new int[]{400,500,700}){
                paint.setTypeface(Typeface.create(Typeface.DEFAULT,weight,false));
                for(int i=0;i<=32;i++){
                    for(String[] pair:PAIRS)title(pair[0],pair[1],43.5f+i*1.42f);
                    menu(i,false);
                    menu(i,true);
                }
            }
            if(ambiguous==0)throw new AssertionError("no ambiguous fixtures reproduced");
            result.putString("stream","\nPASS Android fonts: titles="+titles+
                    " wrong labels blocked="+wrongBlocked+" overlapping comparisons="+ambiguous+
                    " video menus="+menus+" reversed menus blocked="+voiceBlocked+"\n");
            ok=true;
        }catch(Throwable t){
            result.putString("stream","\nFAIL "+android.util.Log.getStackTraceString(t)+"\n");
        }finally{
            image.recycle();
            WxPixels.clear();
        }
        finish(ok?Activity.RESULT_OK:Activity.RESULT_CANCELED,result);
    }
    private int draw(String text,int x,int y,float size){
        paint.setColor(0xff191919);
        paint.setTextSize(size);
        Rect bounds=new Rect();paint.getTextBounds(text,0,text.length(),bounds);
        canvas.drawText(text,x-bounds.centerX(),y-bounds.centerY(),paint);
        return bounds.width();
    }
    private void title(String seen,String other,float size){
        paint.setColor(Color.WHITE);canvas.drawRect(0,115,1272,326,paint);
        paint.setColor(0xff191919);
        for(int dy=-26;dy<=26;dy++){
            int x=51+Math.abs(dy);
            canvas.drawRect(x,224+dy,x+4,225+dy,paint);
        }
        for(int x=1150;x<=1194;x+=22)canvas.drawCircle(x,224,5,paint);
        draw(seen,636,224,size);
        List<String> none=Collections.emptyList();
        if(frame.checkTitle(seen,none)!=WxFrame.Title.MATCH)
            throw new AssertionError("actual title "+seen+" at "+size);
        titles++;
        boolean overlap=frame.checkTitle(other,none)==WxFrame.Title.MATCH;
        WxFrame.Title real=frame.checkTitle(seen,Collections.singletonList(other));
        WxFrame.Title wrong=frame.checkTitle(other,Collections.singletonList(seen));
        if(wrong==WxFrame.Title.MATCH || (overlap && (real!=WxFrame.Title.AMBIGUOUS ||
                wrong!=WxFrame.Title.AMBIGUOUS)) || (!overlap && real!=WxFrame.Title.MATCH))
            throw new AssertionError("cross-card decision "+seen+" vs "+other+" at "+size);
        if(overlap)ambiguous++;
        wrongBlocked++;
    }
    private void menu(int i,boolean reversed){
        float size=47.5f+i*1.33f;
        paint.setColor(Color.WHITE);canvas.drawRect(0,2000,1272,2800,paint);
        int a=2310-Math.round(122f*i/32),gap=171+Math.round(42f*i/32);
        int b=a+gap,c=b+gap+29;
        int width=draw(reversed?"语音通话":"视频通话",670,a,size);
        draw(reversed?"视频通话":"语音通话",670,b,size);
        draw("取消",636,c,size);
        int icon=670-width/2-90;
        canvas.drawRect(icon,a-19,icon+61,a+20,paint);
        canvas.drawRect(icon,b-21,icon+51,b+23,paint);
        WxFrame.Choice choice=frame.choice();
        if(reversed){
            if(choice.ok())throw new AssertionError("voice was first at "+size);
            voiceBlocked++;
        }else{
            if(!choice.ok() || Math.abs(choice.first-a)>3 || Math.abs(choice.firstX-670)>4)
                throw new AssertionError("video at "+size+" "+choice);
            menus++;
        }
    }
}


