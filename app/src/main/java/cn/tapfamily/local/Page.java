package cn.tapfamily.local;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

class Page {
    static final int BG=0xFFF2F6F4,INK=0xFF142E29,DIM=0xFF48625C,GRAY=0xFFDDE9E4,
        GREEN=0xFF006653,SOFT=0xFFDDF4EB,WHITE=Color.WHITE,AMBER=0xFF8B470C,PALE=0xFFFFF0DC;
    final Activity context;
    final LinearLayout body;
    final ScrollView scroller;
    Page(Activity context){
        this.context=context;
        scroller=new ScrollView(context);
        scroller.setBackgroundColor(BG);scroller.setFillViewport(true);
        scroller.setClipToPadding(false);
        scroller.setOnApplyWindowInsetsListener((v,insets)->{
            Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
        });
        body=column();
        body.setPadding(dp(20),dp(15),dp(20),dp(34));
        scroller.addView(body,new ScrollView.LayoutParams(-1,-2));
    }
    int dp(int px){return Math.round(context.getResources().getDisplayMetrics().density*px);}
    void show(){context.setContentView(scroller);scroller.requestApplyInsets();}
    LinearLayout column(){LinearLayout ll=new LinearLayout(context);ll.setOrientation(LinearLayout.VERTICAL);return ll;}
    LinearLayout.LayoutParams params(int top){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);return p;
    }
    GradientDrawable shape(int color,int radius){
        GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));return b;
    }
    LinearLayout card(int color){
        LinearLayout ll=column();ll.setBackground(shape(color,22));ll.setPadding(dp(17),dp(16),dp(17),dp(18));
        body.addView(ll,params(13));return ll;
    }
    LinearLayout row(LinearLayout parent,int margin){
        LinearLayout r=column();r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(r,params(margin));return r;
    }
    TextView text(LinearLayout p,String label,int size,int color,boolean bold,int gap){
        TextView v=new TextView(context);v.setText(label);v.setTextSize(TypedValue.COMPLEX_UNIT_SP,size);
        v.setTextColor(color);v.setIncludeFontPadding(false);v.setLineSpacing(dp(3),1);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        v.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        p.addView(v,params(gap));return v;
    }
    void title(String label,String sub){
        text(body,label,28,INK,true,9);
        if(!sub.isEmpty())text(body,sub,15,DIM,false,6);
    }
    void brand(){
        LinearLayout row=row(body,1);ImageView mark=new ImageView(context);mark.setImageResource(R.drawable.ic_app);
        row.addView(mark,new LinearLayout.LayoutParams(dp(31),dp(31)));
        TextView t=text(row,"  碰卡找家人",16,GREEN,true,0);
        t.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));
        TextView small=text(row,"微信视频",13,DIM,false,0);
        small.setLayoutParams(new LinearLayout.LayoutParams(-2,-2));
    }
    Button button(LinearLayout parent,String title,int color,int ink,int top,Runnable run){
        Button b=new Button(context); b.setAllCaps(false);b.setText(title);b.setTextSize(17);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));b.setTextColor(ink);
        b.setMinHeight(dp(53));b.setElevation(0);b.setStateListAnimator(null);
        b.setPadding(dp(9),dp(11),dp(9),dp(11));b.setGravity(Gravity.CENTER);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22003F36),shape(color,15),null));
        b.setOnClickListener(v->run.run());
        if(parent.getOrientation()==LinearLayout.HORIZONTAL){
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);
            if(parent.getChildCount()>0)params.leftMargin=dp(10);
            parent.addView(b,params);
        }else parent.addView(b,params(top));
        return b;
    }
    Button primary(LinearLayout parent,String label,Runnable run){return button(parent,label,GREEN,WHITE,14,run);}
    Button secondary(LinearLayout parent,String label,Runnable run){return button(parent,label,SOFT,GREEN,10,run);}
    Button plain(LinearLayout parent,String label,Runnable run){
        Button b=button(parent,label,WHITE,GREEN,10,run);b.setTextSize(16);return b;
    }
    EditText input(LinearLayout p,String current){
        EditText e=new EditText(context);e.setSingleLine(true);e.setTextSize(20);
        e.setHint("输入唯一的微信备注");e.setText(current);e.setSelection(current.length());
        e.setTextColor(INK);e.setHintTextColor(DIM);e.setPadding(dp(15),dp(15),dp(15),dp(15));
        GradientDrawable b=shape(BG,14);b.setStroke(dp(1),0xFF84AFA2);e.setBackground(b);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(12)});
        p.addView(e,params(10));return e;
    }
}

