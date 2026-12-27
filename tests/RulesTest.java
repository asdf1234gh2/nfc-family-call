package cn.tapfamily.local;

import java.util.Arrays;

public final class RulesTest {
    private static int count;
    private static void check(boolean value,String why){
        count++;
        if(!value)throw new AssertionError(why);
    }
    private static boolean original(int l,int t,int r,int b,int ll,int tt,int rr,int bb){
        return Rules.completeRow(Rules.Section.CONTACTS,586,l,t,r,b,ll,tt,rr,bb);
    }
    public static void main(String[] args){
        backAndRotation();
        String hash=String.join("",java.util.Collections.nCopies(64,"a"));
        for(int combo=0;combo<64;combo++){
            boolean armed=(combo&1)!=0, rehearsal=(combo&2)!=0, correct=(combo&4)!=0,
                    sheet=(combo&8)!=0, safe=(combo&16)!=0, sent=(combo&32)!=0;
            Rules.DialRequest request=new Rules.DialRequest();
            if(sent && !request.take(true,false,true,true,true))throw new AssertionError("first submit");
            boolean result=request.take(armed,rehearsal,Rules.sameIdentity(hash,correct?hash:hash.substring(1)+"b"),
                    sheet,safe);
            check(result==(combo==29),"dial mask "+combo);
            // A separate, valid NFC event must work immediately, whatever
            // happened to the last one. There is no delay or clock in this test.
            check(new Rules.DialRequest().take(true,false,true,true,true),"next tap after "+combo);
        }
        for(String invalid:Arrays.asList(null,""," ","X","a\nb","群聊(2)","A  B","1234567890123","---","../","😀家人")){
            check(Rules.name(invalid).isEmpty(),"reject "+invalid);
        }
        for(String okay:Arrays.asList("Friend_01","妈妈","爸爸手机","家人 01","A-b.2","儿子微信","女儿视频")){
            check(Rules.name(" "+okay+" ").equals(okay),"accept "+okay);
        }
        check(Rules.volume(0,160)==128,"media 128/160");
        check(Rules.volume(1,9)==7,"voice 7/9");
        check(Rules.volume(6,6)==6,"fixed");
        Rules.DialRequest first=new Rules.DialRequest(),second=new Rules.DialRequest();
        check(first.take(true,false,true,true,true),"first presentation");
        check(!first.take(true,false,true,true,true),"no duplicated gesture in one job");
        check(second.take(true,false,true,true,true),"another presentation, no wait");
        check(!first.take(true,false,true,true,true),"old callback cannot replay after another tap");
        check(!second.take(true,false,true,true,true),"second request cannot replay either");
        check(!Rules.sameIdentity(null,hash),"no digest");
        check(!Rules.sameIdentity("",""),"uninitialized");
        check(!Rules.sameIdentity("abc","abc"),"short digest");
        for(Rules.Operation op:Rules.Operation.values()){
            boolean call=op==Rules.Operation.CALL;
            check(op.demo()!=call,"every other mode is a rehearsal: "+op);
            check(op.permitted(true,true)==call,"enabled card use: "+op);
            check(!op.permitted(true,false),"incomplete live card: "+op);
            check(op.permitted(false,true)!=call,"paused card: "+op);
            check(op.permitted(false,false)==(op==Rules.Operation.ENROLL),"blank card: "+op);
            check(!op.preferDesktop(false),"no unpaired shortcuts: "+op);
            check(op.preferDesktop(true)==(call||op==Rules.Operation.VERIFY||op==Rules.Operation.VERIFY_CARD),
                    "shortcut during routine operation: "+op);
        }
        String other=hash.substring(1)+"b";
        for(int flags=0;flags<32;flags++){
            boolean checked=(flags&1)!=0,live=(flags&2)!=0,writing=(flags&4)!=0;
            String saved=(flags&8)!=0?other:hash,observed=(flags&16)!=0?other:hash;
            check(Rules.canPair(checked,live,writing,saved,hash,observed)==(flags==1),"pair flags "+flags);
        }
        check(Rules.canPair(true,false,false,"",hash,hash),"new pair on paused legacy card");
        check(!Rules.canPair(true,false,false,"","",""),"no two blank values");
        check(!Rules.canPair(true,false,false,"",hash,other),"different desktop person");
        check(Rules.shortcutLabel("Friend_01","Friend_01","Friend_01"),"exact shortcut");
        check(!Rules.shortcutLabel("Friend_01","Friend_011","Friend_01"),"shortcut suffix");
        check(!Rules.shortcutLabel("Friend_01","Friend_01","Friend_011"),"different shortcut description");
        check(!Rules.shortcutLabel("Friend_01",null,"Friend_01"),"no label");
        check(!Rules.shortcutLabel("Friend_01","Friend_01",null),"no shortcut description");
        check(!Rules.shortcutLabel("Friend_01","friend_01","friend_01"),"shortcut case");
        check(!Rules.shortcutLabel("","",""),"blank shortcut");
        check(original(228,568,397,619,228,568,397,619),"full result");
        check(!original(228,568,338,609,228,568,397,619),"Friend cannot select Friend_01");
        check(!original(369,568,397,609,228,568,397,619),"suffix must not select entire row");
        check(!original(228,568,397,619,228,555,397,651),"unexpected second line");
        check(!original(228,568,397,619,212,568,397,619),"extra prefix");
        check(!original(228,568,397,619,228,568,433,619),"extra trailing characters");
        check(!original(228,712,397,763,228,712,397,763),"wrong section");
        check(Rules.badge(255,68,71),"red dot");
        check(!Rules.badge(20,193,96),"do not lose selected tab");
        check(!Rules.badge(23,23,23),"black glyph");
        check(Rules.navigation(4,true,true,true)==Rules.Route.SEARCH,"main");
        check(Rules.navigation(3,true,true,true)==Rules.Route.SEARCH,"one label obscured");
        check(Rules.navigation(4,true,false,true)==Rules.Route.FIRST_TAB,"contacts or discover");
        check(Rules.navigation(4,true,false,false)==Rules.Route.FIRST_TAB,"me");
        check(Rules.navigation(4,true,true,false)==Rules.Route.WAIT,"missing search");
        check(Rules.navigation(2,true,true,true)==Rules.Route.WAIT,"incomplete tab bar");
        check(Rules.navigation(3,false,false,true)==Rules.Route.WAIT,"missing first tab");
        Rules.Section normal=Rules.section(90,0),freq=Rules.section(0,92);
        check(normal==Rules.Section.CONTACTS && freq==Rules.Section.FREQUENT,"known headings");
        check(Rules.section(89,81)==Rules.Section.UNKNOWN,"ambiguous heading");
        check(Rules.section(63,69)==Rules.Section.UNKNOWN,"other sections");
        check(Rules.validSection(normal,94,0,false,true,false),"single ordinary contact");
        check(Rules.validSection(freq,94,86,true,true,false),"one frequent contact");
        check(!Rules.validSection(freq,94,0,false,true,false),"no contact type");
        check(!Rules.validSection(freq,94,60,true,true,false),"not a person");
        check(!Rules.validSection(freq,94,92,false,true,false),"unrelated label");
        check(!Rules.validSection(normal,96,88,true,true,false),"extra subtitle");
        for(Rules.Section section:Arrays.asList(normal,freq)){
            boolean frequent=section==freq; int score=frequent?91:0;
            check(!Rules.validSection(section,98,score,frequent,false,false),"multiple results");
            check(!Rules.validSection(section,98,score,frequent,true,true),"second group");
            check(!Rules.validSection(section,70,score,frequent,true,false),"poor name score");
        }
        check(Rules.completeRow(freq,586,228,533,397,584,228,533,397,584),"frequent matching row");
        check(Rules.completeRow(freq,604,228,551,397,602,228,551,397,602),"translated matching row");
        check(!Rules.completeRow(freq,586,228,533,397,584,228,533,453,584),"partial frequent name");
        check(!Rules.completeRow(freq,586,228,533,397,584,228,533,397,649),"subtitle not separated");
        check(!Rules.completeRow(freq,586,228,568,397,619,228,568,397,619),"wrong layout");
        check(Rules.hex(new byte[]{0,1,127,-1}).equals("00017fff"),"encoding");
        System.out.println("PASS  "+count+" checks, including 64 dial decisions and 64 immediate new requests");
    }
    private static void backAndRotation(){
        for(boolean viaStandby:new boolean[]{false,true}){
            check(Rules.Mode.HOME.parent(viaStandby,false,false)==(viaStandby?Rules.Mode.WAIT:null),
                    "standby origin");
            check(Rules.Mode.WAIT.parent(viaStandby,false,false)==Rules.Mode.HOME,"leave standby");
            check(Rules.Mode.DETAIL.parent(viaStandby,true,false)==Rules.Mode.HOME,"card to list");
            check(Rules.Mode.EDIT.parent(viaStandby,false,false)==Rules.Mode.HOME,"new card to list");
            check(Rules.Mode.EDIT.parent(viaStandby,true,false)==Rules.Mode.DETAIL,"rename to detail");
            check(Rules.Mode.EDIT.parent(viaStandby,true,true)==Rules.Mode.CHECK,"recover to read-only");
            check(Rules.Mode.WRITE.parent(viaStandby,false,false)==Rules.Mode.EDIT,"write to draft");
            check(Rules.Mode.TEST.parent(viaStandby,true,false)==Rules.Mode.DETAIL,"test to detail");
            check(Rules.Mode.CHECK.parent(viaStandby,false,false)==Rules.Mode.HOME,"read to list");
            check(Rules.Mode.CHECK.parent(viaStandby,true,false)==Rules.Mode.DETAIL,"recheck to detail");
        }
        Rules.PortraitGate gate=new Rules.PortraitGate();
        check(gate.ready(0,false),"no extra delay in portrait");
        gate.changed(20);
        check(!gate.ready(250,false),"stale portrait frame");
        check(!gate.ready(1000,true),"landscape still blocked");
        check(!gate.ready(10000,true) && gate.waiting(),"never act on landscape");
        check(!gate.ready(10499,false),"wait for layout to settle");
        gate.changed(10499);
        check(!gate.ready(10500,false),"multiple changes require stable layout");
        check(gate.ready(10999,false) && !gate.waiting(),"resume existing step");
        check(gate.ready(11000,false),"no wait after it settles");
        gate.changed(11000);
        check(new Rules.PortraitGate().ready(11001,false),"no delay across jobs");
        check(Rules.cardProblem(true,false,false).contains("未读到"),"empty read");
        check(Rules.cardProblem(false,false,false).contains("绑定记录"),"unknown binding");
        check(Rules.cardProblem(false,true,false).contains("编号不符"),"wrong UID");
        check(Rules.cardProblem(false,true,true).contains("未启用"),"paused card");
    }
}



