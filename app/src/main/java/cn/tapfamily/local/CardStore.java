package cn.tapfamily.local;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class CardStore {
    static final class Card {
        final String id,uid,name,proof,person,avatar;
        final boolean live,preferDesktop;
        Card(String id,String uid,String name,String proof,boolean live){
            this(id,uid,name,proof,live,"",false,"");
        }
        Card(String id,String uid,String name,String proof,boolean live,String person,boolean preferDesktop,String avatar){
            this.id=id; this.uid=uid; this.name=name; this.proof=proof;
            this.person=person;this.preferDesktop=preferDesktop;this.avatar=avatar;
            this.live=live && checked();
        }
        boolean hasPerson(){return person.matches("[a-f0-9]{64}");}
        boolean paired(){return preferDesktop && hasPerson();}
        boolean checked(){return proof.matches("[a-f0-9]{64}") && (hasPerson() || (!preferDesktop && person.isEmpty()));}
        boolean matches(String seen,String seenAvatar){
            return hasPerson()?Rules.samePerson(person,seen,avatar,seenAvatar):Rules.sameIdentity(proof,seen);
        }
        boolean unchanged(Card other){
            return other!=null && id.equals(other.id) && uid.equals(other.uid) && name.equals(other.name)
                    && proof.equals(other.proof) && person.equals(other.person) && live==other.live
                    && preferDesktop==other.preferDesktop && avatar.equals(other.avatar);
        }
        String suffix(){return id.substring(id.length()-4).toUpperCase(java.util.Locale.ROOT);}
    }
    final SharedPreferences prefs;
    CardStore(Context context){prefs=context.getSharedPreferences("family-cards",Context.MODE_PRIVATE);}
    private static String key(String id){return "card."+id+".";}
    Card get(String id){
        if(id==null || !id.matches("[a-f0-9]{32}"))return null;
        String prefix=key(id);
        String name=Rules.name(prefs.getString(prefix+"name",""));
        String uid=prefs.getString(prefix+"uid","");
        if(name.isEmpty()||uid.isEmpty())return null;
        String person=prefs.getString(prefix+"person","");
        return new Card(id,uid,name,prefs.getString(prefix+"check",""),prefs.getBoolean(prefix+"live",false),
                person,prefs.getBoolean(prefix+"desktop",!person.isEmpty()),prefs.getString(prefix+"avatar",""));
    }
    List<Card> list(){
        List<Card> cards=new ArrayList<>();
        for(String k:prefs.getAll().keySet()){
            if(k.startsWith("card.") && k.endsWith(".name")){
                Card c=get(k.substring(5,k.length()-5));
                if(c!=null)cards.add(c);
            }
        }
        Collections.sort(cards,(a,b)->a.name.compareTo(b.name));
        return cards;
    }
    boolean bind(String id,String uid,String name) {
        if(!id.matches("[a-f0-9]{32}") || uid.isEmpty() || Rules.name(name).isEmpty())return false;
        String k=key(id);
        return prefs.edit().putString(k+"name",Rules.name(name)).putString(k+"uid",uid)
                .remove(k+"check").remove(k+"person").remove(k+"desktop").remove(k+"avatar").remove(k+"live").commit();
    }
    void clearIncomplete(String uid){
        for(Card c:list())if(c.uid.equals(uid) && !c.checked() &&
                prefs.getBoolean(key(c.id)+"writing",false))remove(c.id);
    }
    void writing(String id,boolean value){
        prefs.edit().putBoolean(key(id)+"writing",value).commit();
    }
    boolean pending(String id){return prefs.getBoolean(key(id)+"writing",false);}
    boolean rehearse(Card before,String proof,String avatar){
        if(before.live || !before.unchanged(get(before.id)) || pending(before.id) || !proof.matches("[0-9a-f]{64}"))return false;
        String prefix=key(before.id);
        return prefs.edit().putString(prefix+"check",proof).putString(prefix+"person",proof)
                .putString(prefix+"avatar",avatar).putBoolean(prefix+"desktop",false).putBoolean(prefix+"live",false).commit();
    }
    boolean pair(Card before,String fromSearch,String fromDesktop,String avatar){
        Card now=get(before.id);
        if(!before.unchanged(now) ||
                !Rules.canPair(now.checked(),now.live,pending(now.id),now.person,fromSearch,fromDesktop,
                        now.avatar,avatar))return false;
        return prefs.edit().putString(key(before.id)+"person",fromSearch)
                .putString(key(before.id)+"avatar",now.avatar.isEmpty()?avatar:now.avatar)
                .putBoolean(key(before.id)+"desktop",true).commit();
    }
    // Upgrade only a paused card after an exact match with its saved proof.
    boolean addAvatar(Card before,String proof,String avatar){
        if(!before.unchanged(get(before.id)) || before.live || !before.avatar.isEmpty()
                || !Rules.sameIdentity(before.person,proof) || !avatar.matches("[a-f0-9]{70}"))return false;
        return prefs.edit().putString(key(before.id)+"avatar",avatar).commit();
    }
    boolean activate(String id,boolean enabled) {
        Card c=get(id); if(c==null || (enabled && !c.checked()))return false;
        return prefs.edit().putBoolean(key(id)+"live",enabled).commit();
    }
    boolean remove(String id){
        String k=key(id);
        return prefs.edit().remove(k+"name").remove(k+"uid").remove(k+"check").remove(k+"person").remove(k+"live")
                .remove(k+"avatar").remove(k+"desktop").remove(k+"writing").commit();
    }
    void status(String text){
        prefs.edit().putString("last",text).putLong("when",System.currentTimeMillis()).apply();
    }
    String status(){return prefs.getString("last","请先为家人制作一张联系卡");}
}

