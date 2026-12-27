package cn.tapfamily.local;

import java.util.Locale;

/** Decisions shared by the Android implementation and the host-side tests. */
final class Rules {
    static final int EXPECTED_WECHAT = 3240;
    static final String WECHAT = "com.tencent.mm";
    static final String MIME = "application/vnd.cn.tapfamily.card";
    enum Mode {
        HOME, EDIT, WRITE, CHECK, TEST, WAIT, BUSY, DETAIL;
        // Side swipes, three-button Back and the page's own Back button must agree.
        // Only a root HOME may leave the activity. A BUSY request is cancelled by the caller.
        Mode parent(boolean fromStandby,boolean hasCard,boolean restoring){
            switch(this){
                case HOME:return fromStandby ? WAIT : null;
                case TEST:return DETAIL;
                case WRITE:return EDIT;
                case EDIT:if(restoring)return CHECK;
                    return hasCard ? DETAIL : HOME;
                case CHECK:return hasCard ? DETAIL : HOME;
                default:return HOME;
            }
        }
    }

    // Keep per-operation orientation state. Never share a delay with the next card.
    static final class PortraitGate {
        private long resumeAt=-1;
        boolean waiting(){return resumeAt>=0;}
        void changed(long now){
            resumeAt=now+500;
        }
        boolean ready(long now,boolean landscape){
            if(landscape){changed(now);return false;}
            if(now<resumeAt)return false;
            resumeAt=-1;
            return true;
        }
    }
    static String cardProblem(boolean blank,boolean known,boolean uidMatches){
        if(blank)return "未读到联系卡内容，请移开后重新贴稳，或用只读检查确认";
        if(!known)return "本机没有这张卡的绑定记录，请先用只读检查";
        if(!uidMatches)return "卡片编号不符，已停止";
        return "这张卡未启用，请家属在卡片详情中核对";
    }
    enum Operation {
        CALL, VERIFY_CARD, VERIFY, PAIR, ENROLL, SEARCH_CHECK;
        boolean demo(){return this!=CALL;}
        boolean permitted(boolean live,boolean checked){
            if(this==CALL)return checked && live;
            return !live && (this==ENROLL || checked);
        }
        boolean preferDesktop(boolean paired){
            return paired && (this==CALL || this==VERIFY_CARD || this==VERIFY);
        }
    }

    static String name(String input) {
        if(input==null)return "";
        String s=input.trim();
        // A short, distinctive remark avoids truncation in the title bar.
        if(!s.matches("[A-Za-z0-9\\u3400-\\u9fff_. -]{2,12}"))return "";
        if(!s.matches(".*[A-Za-z0-9\\u3400-\\u9fff].*"))return "";
        if(s.contains("  "))return "";
        return s;
    }
    static int volume(int minimum, int maximum) {
        return Math.max(minimum,Math.min(maximum,Math.round(maximum*.80f)));
    }
    static String hex(byte[] bytes) {
        StringBuilder s=new StringBuilder(bytes.length*2);
        for(byte value:bytes) s.append(String.format(Locale.ROOT,"%02x",value&255));
        return s.toString();
    }
    static boolean sameIdentity(String stored,String observed) {
        return stored!=null && stored.matches("[0-9a-f]{64}") && stored.equals(observed);
    }
    static boolean samePerson(String saved,String observed,String avatar,String seenAvatar){
        if(sameIdentity(saved,observed))return true;
        return saved!=null && observed!=null && saved.matches("[0-9a-f]{64}") &&
                observed.matches("[0-9a-f]{64}") && Avatar.close(avatar,seenAvatar);
    }
    static boolean canPair(boolean checked,boolean live,boolean writing,String current,String search,String pin){
        return canPair(checked,live,writing,current,search,pin,"","");
    }
    static boolean canPair(boolean checked,boolean live,boolean writing,String current,String search,String pin,
                           String avatar,String seen){
        return checked && !live && !writing && sameIdentity(search,pin) &&
                (current.isEmpty() || samePerson(current,pin,avatar,seen));
    }
    static boolean shortcutLabel(String name,CharSequence text,CharSequence description){
        return !name.isEmpty() && text!=null && description!=null &&
                name.contentEquals(text) && name.contentEquals(description);
    }
    enum Route { SEARCH, FIRST_TAB, CLOSE_SEARCH, CLOSE_CHAT, CLOSE_INFO, CLOSE_SHEET, CLOSE_MENU, WAIT }
    enum Section { CONTACTS, FREQUENT, UNKNOWN }
    static boolean badge(int red,int green,int blue){
        return red>154 && red-green>55 && red-blue>45;
    }
    static Route navigation(int labels,boolean firstLabel,boolean firstActive,boolean searchIcon){
        // The title, unread count, menu icon and any decorations may all change.
        if(labels<3 || !firstLabel)return Route.WAIT;
        if(!firstActive)return Route.FIRST_TAB;
        return searchIcon ? Route.SEARCH : Route.WAIT;
    }
    static Section section(int contacts,int frequent){
        if(contacts>=71 && frequent<71)return Section.CONTACTS;
        if(frequent>=71 && contacts<71)return Section.FREQUENT;
        return Section.UNKNOWN;
    }
    static boolean validSection(Section section,int nameScore,int typeScore,boolean typeAligned,
                                boolean single,boolean otherContacts){
        if(!single || otherContacts || nameScore<76)return false;
        if(section==Section.CONTACTS)return typeScore==0 && !typeAligned;
        return section==Section.FREQUENT && typeScore>=73 && typeAligned;
    }
    static boolean completeRow(Section section,int center,int l,int t,int r,int b,
                               int rowL,int rowT,int rowR,int rowB){
        // Green is only the search term. A suffix, prefix or secondary line
        // in a different color means this is not a full-name match.
        int target=center+(section==Section.FREQUENT?-28:4);
        return section!=Section.UNKNOWN && l>=196 && l<=289 && r>l && r<1235 &&
                b-t>=26 && b-t<=104 && Math.abs((t+b)/2-target)<=25
                && Math.abs(rowL-l)<=6 && Math.abs(rowR-r)<=6 &&
                Math.abs(rowT-t)<=8 && Math.abs(rowB-b)<=8;
    }
    // This state belongs to one NFC request. A new tap gets a fresh instance.
    static final class DialRequest {
        private boolean submitted;
        boolean take(boolean armed,boolean rehearsal,boolean identity,
                     boolean correctSheet,boolean safeDevice) {
            if(submitted || !armed || rehearsal || !identity || !correctSheet || !safeDevice)return false;
            submitted=true;
            return true;
        }
    }
    private Rules(){}
}

