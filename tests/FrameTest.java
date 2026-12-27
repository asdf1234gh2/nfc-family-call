package cn.tapfamily.local;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import static cn.tapfamily.local.WxPixels.*;

/** Synthetic windows, no screenshots, card data, real contact photos or network. */
public final class FrameTest {
    static int count;
    static final String NAME="Amy_8";
    static final WxPixels p=new WxPixels(1272,2800);
    static final WxFrame frame=new WxFrame(p);
    static boolean exactTitle(String name){
        return frame.checkTitle(name,Collections.emptyList())==WxFrame.Title.MATCH;
    }
    static void check(boolean ok,String test){
        count++;
        if(!ok)throw new AssertionError(test);
    }
    static void tabs(int active,boolean lens){
        p.clear();
        int i=0;
        for(String label:new String[]{"微信","通讯录","发现","我"}){
            p.word(label,159+318*i,2700,35,i==active?GREEN:DARK,true);i++;
        }
        if(lens){
            p.dot(1053,213,24,DARK);p.dot(1053,213,19,WHITE);
            for(int delta=0;delta<14;delta++)p.rect(1066+delta,226+delta,5,5,DARK);
        }
    }
    static void back(int cy){
        for(int i=-26;i<=26;i++)p.rect(51+Math.abs(i),cy+i,4,1,DARK);
    }
    static void chat(boolean badge){
        p.clear();back(217);
        for(int x=1159;x<=1203;x+=22)p.dot(x,219,5,DARK);
        if(badge){p.dot(1207,195,12,RED);p.dot(134,217,30,0xffd9d9d9);p.word("9",134,217,36,DARK,true);}
        p.word(NAME,636,218,52,DARK,true);
        for(int x:new int[]{1069,1196}){p.dot(x,2655,43,DARK);p.dot(x,2655,37,WHITE);}
        p.rect(1193,2634,6,42,DARK);p.rect(1175,2652,42,6,DARK);
    }
    static WxFrame.Contact result(boolean frequent,int dy,String type,boolean extra,boolean multi){
        p.clear();back(249);
        p.rect(127,172,1095,155,0xffeeeeee);
        p.word(frequent?"最常使用":"联系人",53,430+dy,40,0xff737373,false);
        p.rect(51,523+dy,127,127,0xff153a62);
        int cy=(frequent?558:593)+dy;
        int w=p.word(NAME,228,cy,51,GREEN,false);
        if(extra)p.word("a",228+w+7,cy,35,DARK,false);
        if(!type.isEmpty())p.word(type,228,630+dy,41,0xff737373,false);
        if(multi)p.word(NAME,228,797+dy,51,GREEN,false);
        p.rect(0,(multi?893:689)+dy,1272,27,0xffededed);
        return frame.contact(NAME);
    }
    static String proof(WxFrame.Contact c,MessageDigest digest){
        frame.contactProof(digest,c);
        return Rules.hex(digest.digest());
    }
    static void person(int avatarColor,int shift){
        p.clear();back(217);p.word("聊天信息",636,219,51,DARK,true);
        p.rect(44,383+shift,178,178,avatarColor);
        p.word(NAME,133,604+shift,35,0xffb2b2b2,true);
        int c=0xffb2b2b2;
        p.rect(310,383+shift,178,178,c);p.rect(313,386+shift,172,172,WHITE);
        p.rect(364,470+shift,71,4,c);p.rect(397,437+shift,4,71,c);
    }
    static WxFrame.Choice menu(boolean big,boolean voiceFirst){
        p.clear();
        int a=big?2188:2272,b=big?2399:2451,c=big?2642:2657;
        int size=big?82:48,center=big?672:667;
        p.word(voiceFirst?"语音通话":"视频通话",center,a,size,DARK,true);
        p.word(voiceFirst?"视频通话":"语音通话",center,b,size,DARK,true);
        p.word("取消",636,c,size,DARK,true);
        int icon=big?396:476;
        p.rect(icon,a-19,big?66:56,39,DARK);
        p.rect(icon,b-21,51,44,DARK);
        return frame.choice();
    }
    static String photo(int dx,boolean changed){
        p.clear();
        for(int y=0;y<158;y++)for(int x=0;x<158;x++){
            int value=(int)Math.round(115+40*Math.sin((changed?y:x)*.19)+32*Math.cos(y*.13)+15*Math.sin(x*.07+y*.17));
            p.image.setRGB(30+x,30+y,0xff000000|(value<<16)|(value<<8)|value);
        }
        return Avatar.signature(p,33+dx,33+dx,185+dx,185+dx);
    }
    static void largeWindows(MessageDigest digest){
        p.clear();
        int i=0;
        for(String s:new String[]{"微信","通讯录","发现","我"}){
            p.word(s,159+i*318,2685,49,i==0?GREEN:DARK,true);
            p.dot(159+i*318,2582,53,DARK);i++;
        }
        p.dot(214,2549,32,RED);
        p.dot(1014,226,28,DARK);p.dot(1014,226,22,WHITE);
        for(i=0;i<17;i++)p.rect(1030+i,242+i,6,6,DARK);
        check(frame.route().route==Rules.Route.SEARCH,"large tabs with unread count");
        p.clear();back(268);
        p.rect(149,178,1062,179,0xffeeeeee);
        p.word("最常使用",65,468,67,0xff737373,false);
        p.rect(60,591,150,150,0xff154369);
        p.word(NAME,269,621,85,GREEN,false);
        p.word("联系人",269,732,66,0xff737373,false);
        p.rect(0,784,1272,32,0xffededed);
        check(frame.contact(NAME)!=null,"large frequent row");
        p.clear();back(239);
        p.rect(119,166,1100,143,0xffeeeeee);
        p.word("最常使用",49,405,36,0xff737373,false);
        p.rect(46,490,116,114,0xff153a64);
        p.word(NAME,207,521,46,GREEN,false);
        p.word("联系人",208,586,36,0xff737373,false);
        p.rect(0,639,1272,25,0xffededed);
        check(frame.contact(NAME)!=null,"compact heading separate from avatar");
        p.clear();back(231);
        for(int x=1139;x<=1191;x+=26)p.dot(x,233,6,DARK);
        p.word(NAME,636,235,62,DARK,true);
        for(int x:new int[]{1067,1195}){p.dot(x,2618,43,DARK);p.dot(x,2618,37,WHITE);}
        check(exactTitle(NAME) && frame.readyPlus(),"large chat bar");
        p.clear();
        p.word("相册",203,2203,56,0xff737373,true);
        p.word("视频通话",779,2203,58,0xff737373,true);
        p.rect(727,2008,109,60,DARK);
        check(frame.videoButton()!=null,"large video icon");
        p.clear();back(231);p.word("聊天信息",636,234,59,DARK,true);
        p.rect(52,426,179,179,0xff542189);
        p.word("Friend...",142,665,47,0xffb2b2b2,true);
        p.rect(336,426,179,179,0xffb2b2b2);p.rect(339,429,173,173,WHITE);
        p.rect(390,513,71,4,0xffb2b2b2);p.rect(423,480,4,71,0xffb2b2b2);
        check(!frame.personProof("Friend_01",digest).isEmpty(),"secondary caption with ellipsis");
        check(frame.personProof("Amy_8",digest).isEmpty(),"wrong secondary caption");
        WxPixels hint=new WxPixels(1120,628);
        hint.word("微信可设置字体大小",560,146,56,DARK,true);
        hint.word("暂不设置",280,532,54,DARK,true);
        check(WxFrame.fontHint(hint,1272)==null,"do not dismiss unknown message");
        hint.word("前往设置",840,532,54,DARK,true);
        int[] skip=WxFrame.fontHint(hint,1272);
        check(skip!=null && Math.abs(skip[0]-280)<3 && Math.abs(skip[1]-532)<3,"known font suggestion only");
    }
    public static void main(String[] args)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        for(int active=0;active<4;active++){
            tabs(active,active!=3);
            Rules.Route expected=active==0?Rules.Route.SEARCH:Rules.Route.FIRST_TAB;
            check(frame.route().route==expected,"tab "+active);
            for(int r:new int[]{12,23,33}){
                p.dot(1208,178,r,RED);p.dot(206,2604,r,RED);p.dot(838,2602,r,RED);
                p.word("9",206,2604,19,WHITE,true);
                check(frame.route().route==expected,"decorations "+active+"/"+r);
            }
        }
        tabs(0,false);
        check(frame.route().route==Rules.Route.WAIT,"no lens");
        p.rect(1030,190,55,55,DARK);
        check(frame.route().route==Rules.Route.WAIT,"not a magnifier");
        p.clear();
        check(frame.route().route==Rules.Route.WAIT,"unexpected window");
        for(boolean badge:new boolean[]{false,true}){
            chat(badge);
            check(frame.route().route==Rules.Route.CLOSE_CHAT,"chat navigation");
            check(exactTitle(NAME) && frame.readyPlus(),"chat label and actions");
            check(!exactTitle("Different"),"unrelated chat");
            check(frame.checkTitle(NAME,Arrays.asList("大儿子","妈妈",NAME))==WxFrame.Title.MATCH,
                    "another label or second card for same contact");
            check(frame.checkTitle("妈妈",Arrays.asList(NAME,"爸爸"))==WxFrame.Title.MISSING,
                    "cannot switch to the other card");
        }
        for(int size:new int[]{41,53,69,84}){
            chat(true);
            p.rect(244,149,784,143,WHITE);
            p.word("二女儿微信",636,218,size,DARK,true);
            check(exactTitle("二女儿微信"),"requested title at "+size);
            check(exactTitle("三女儿微信"),"fixture reproduces ambiguous whole line at "+size);
            for(String name:new String[]{"二女儿微信","三女儿微信"})
                check(frame.checkTitle(name,Arrays.asList("爸爸","二女儿微信","三女儿微信"))==WxFrame.Title.AMBIGUOUS,
                        "reject both directions at "+size);
            check(frame.checkTitle("二女儿微信",Arrays.asList("爸爸","妈妈"))==WxFrame.Title.MATCH,
                    "unrelated active cards at "+size);
        }
        for(int dx:new int[]{0,291,-291})for(int dy:new int[]{0,48,-48}){
            p.clear();
            p.word("相册",196,2281+dy,35,0xff737373,true);
            p.word("视频通话",778+dx,2281+dy,35,0xff737373,true);
            check(frame.videoButton()==null,"label alone cannot dial");
            p.rect(732+dx,2126+dy,93,52,DARK);
            WxFrame.Shape hit=frame.videoButton();
            check(hit!=null && Math.abs(hit.cx()-778-dx)<3,"video column "+dx+" shift "+dy);
        }
        WxFrame.Contact normal=result(false,0,"",false,false);
        check(normal!=null,"classic result");
        String first=proof(normal,digest);
        for(int dy:new int[]{0,-12,15}){
            WxFrame.Contact freq=result(true,dy,"联系人",false,false);
            check(freq!=null,"frequent contact dy="+dy);
            check(proof(freq,digest).equals(first),"only normalize validated type");
            p.rect(51,523+dy,127,127,0xff503117);
            check(!proof(freq,digest).equals(first),"different contact avatar");
        }
        check(result(true,0,"群聊",false,false)==null,"frequent group");
        check(result(true,0,"",false,false)==null,"missing type");
        check(result(false,0,"联系人",false,false)==null,"unexpected type");
        for(boolean frequent:new boolean[]{true,false}){
            String label=frequent?"联系人":"";
            check(result(frequent,0,label,true,false)==null,"partial result");
            check(result(frequent,0,label,false,true)==null,"two rows");
            result(frequent,0,label,false,false);
            p.word("联系人",54,767,40,0xff737373,false);
            check(frame.contact(NAME)==null,"additional contact section");
        }
        person(0xff457599,0);
        check(frame.route().route==Rules.Route.CLOSE_INFO,"info");
        String saved=frame.personProof(NAME,digest);
        check(saved.length()==64,"single chat proof");
        check(frame.personProof("Different",digest).isEmpty(),"wrong chat info");
        person(0xff457599,11);
        check(saved.equals(frame.personProof(NAME,digest)),"aligned single chat");
        person(0xff202080,0);
        check(!saved.equals(frame.personProof(NAME,digest)),"avatar has changed");
        person(WHITE,0);
        check(frame.personProof(NAME,digest).isEmpty(),"avatar still loading");
        person(DARK,0);
        p.rect(279,336,260,250,DARK);
        check(frame.personProof(NAME,digest).isEmpty(),"second member disallowed");
        WxPixels menu=new WxPixels(477,741);
        menu.rect(0,0,477,741,0xff4d4d4d);
        menu.word("发起群聊",180,112,50,WHITE,false);
        check(!WxFrame.quickMenu(menu,1272),"not enough menu labels");
        menu.word("添加朋友",180,292,50,WHITE,false);
        check(WxFrame.quickMenu(menu,1272),"shortcut menu");
        largeWindows(digest);
        for(boolean big:new boolean[]{true,false}){
            WxFrame.Choice chosen=menu(big,false);
            check(chosen.ok(),"verified call menu "+chosen);
            check(Math.abs(chosen.first-(big?2188:2272))<4 && Math.abs(chosen.firstX-670)<10,"actual video center");
            check(!menu(big,true).ok(),"voice at top");
        }
        String a=photo(0,false),b=photo(1,false),c=photo(0,true);
        check(a.length()==70 && Avatar.close(a,b),"small resampling difference");
        check(!Avatar.close(a,c),"changed avatar");
        p.clear();
        check(Avatar.signature(p,0,0,152,152).isEmpty(),"unloaded avatar");
        check(!Avatar.close("",""),"no blank avatar match");
        String exact=String.join("",java.util.Collections.nCopies(64,"e")),other=exact.substring(1)+"1";
        check(!Rules.samePerson("",other,a,b),"missing original proof");
        check(Rules.samePerson(exact,other,a,b),"font resize with unchanged avatar");
        check(!Rules.samePerson(exact,other,a,c),"changed profile");
        check(!Rules.canPair(true,false,false,exact,other,exact,a,b),"mismatched search and shortcut");
        System.out.println("PASS  "+count+" synthetic window checks");
    }
}


