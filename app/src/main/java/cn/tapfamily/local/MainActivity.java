package cn.tapfamily.local;

import android.app.*;
import android.content.*;
import android.nfc.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static cn.tapfamily.local.Page.*;
import cn.tapfamily.local.Rules.Mode;
import cn.tapfamily.local.Rules.Operation;

public final class MainActivity extends Activity {
    private static WeakReference<MainActivity> visible=new WeakReference<>(null);
    static boolean foreground(){return visible.get()!=null;}
    static void updateIfVisible(){MainActivity a=visible.get();if(a!=null)a.finished();}
    static void serviceChanged(){
        MainActivity a=visible.get();
        if(a==null || !a.resumed)return;
        if(a.mode==Mode.HOME)a.main();
        else if(a.mode==Mode.WAIT && a.message!=null && !a.reading)
            a.message.setText(FamilyService.instance==null?"视频辅助正在重新连接":"把卡靠近手机背面");
    }
    private Mode mode=Mode.HOME;
    private NfcAdapter nfc;
    private CardStore store;
    private Device phone;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler ui=new Handler(Looper.getMainLooper());
    private String current="",pendingName="",recoveryUid="";
    private EditText nameInput;
    private boolean fromStandby;
    private Tag launchedTag,nearby;
    private boolean resumed,reading,readerSet,wasAway,waitingBefore,starting,liveRequest;
    private int readerEpoch=0,actionNumber=0;
    private TextView message;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,this::back);
        nfc=NfcAdapter.getDefaultAdapter(this);
        store=new CardStore(this);phone=new Device(this);
        if(saved!=null){restorePage(saved);return;}
        main();
        consume(getIntent());
    }
    @Override protected void onSaveInstanceState(Bundle out){
        out.putString("page",mode.name());
        out.putString("card",current);
        out.putBoolean("fromStandby",fromStandby);
        if(mode==Mode.EDIT && nameInput!=null){
            out.putString("draft",nameInput.getText().toString());
            out.putString("recoveryUid",recoveryUid);
        }else if(mode==Mode.WRITE){
            out.putString("draft",pendingName);
            out.putBoolean("writing",reading);
        }
        super.onSaveInstanceState(out);
    }
    private void restorePage(Bundle saved){
        // A replacement activity can restore navigation, never replay a tag, write or call.
        current=saved.getString("card","");
        fromStandby=saved.getBoolean("fromStandby");
        CardStore.Card c=store.get(current);
        Mode previous;
        try{previous=Mode.valueOf(saved.getString("page","HOME"));}
        catch(IllegalArgumentException ignored){previous=Mode.HOME;}
        switch(previous){
            case WAIT:
                if(canWait()){standbyPage();return;}
                break;
            case DETAIL:case TEST:
                if(c!=null){detail(current);return;}
                break;
            case EDIT:{
                String uid=saved.getString("recoveryUid","");
                if(!uid.isEmpty() && !current.isEmpty() && c==null)
                    c=new CardStore.Card(current,uid,"","",false);
                if(current.isEmpty() || c!=null){edit(c,saved.getString("draft",""));return;}
                break;
            }
            case WRITE:
                if(saved.getBoolean("writing")){reader(null);return;}
                edit(null,saved.getString("draft",""));return;
            case CHECK:reader(null);return;
            case BUSY:
                if(c!=null && !c.live){detail(current);return;}
                break;
            default:break;
        }
        main();
    }
    private boolean canWait(){
        return nfc!=null && nfc.isEnabled() && store.list().stream().anyMatch(c->c.live);
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        if(NfcAdapter.ACTION_NDEF_DISCOVERED.equals(intent.getAction())){
            consume(intent);
        }else if(mode==Mode.BUSY && !starting && !serviceBusy()){
            finished();
        }
    }
    private void consume(Intent intent){
        if(!NfcAdapter.ACTION_NDEF_DISCOVERED.equals(intent.getAction()))return;
        Tag tag=intent.getParcelableExtra(NfcAdapter.EXTRA_TAG,Tag.class);
        setIntent(new Intent(this,MainActivity.class));
        if(tag==null || tag.getId()==null || starting || serviceBusy() || reading || !phone.unlocked())return;
        if(resumed && mode!=Mode.WAIT && mode!=Mode.HOME)return;
        if(!resumed && mode!=Mode.WAIT)mode=Mode.HOME;
        launchedTag=tag;
        if(resumed)receive();
    }
    private void receive(){
        Tag tag=launchedTag;launchedTag=null;
        if(tag==null)return;
        handle(tag,true,readerEpoch);
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;visible=new WeakReference<>(this);
        if(launchedTag!=null){receive();return;}
        if(mode==Mode.BUSY && wasAway && !serviceBusy() && !starting)finished();
        else if(mode==Mode.HOME)main();
        else if(mode==Mode.DETAIL)detail(current);
        wasAway=false;
        if(mode!=Mode.BUSY)enable();
    }
    @Override protected void onPause(){
        resumed=false;visible.clear();wasAway=true;
        if(readerSet && nearby!=null)releaseTag(nearby);
        if(starting){actionNumber++;starting=false;store.status("操作被中断，未拨出");}
        disable();super.onPause();
    }
    @Override protected void onDestroy(){
        ui.removeCallbacksAndMessages(null);io.shutdown();super.onDestroy();
    }
    // Some system builds still dispatch the legacy Back key.
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed(){back();}
    private void back(){
        if(reading)return;
        if(mode==Mode.BUSY){stop();return;}
        Mode previous=mode.parent(fromStandby,!current.isEmpty(),!recoveryUid.isEmpty());
        if(previous==null){finish();return;}
        switch(previous){
            case DETAIL:detail(current);break;
            case EDIT:edit(null,pendingName);break;
            case CHECK:current="";reader(null);break;
            case WAIT:
                fromStandby=false;
                if(canWait() && FamilyService.instance!=null)standbyPage();else main();
                break;
            default:main();break;
        }
    }
    private boolean serviceBusy(){return FamilyService.instance!=null && FamilyService.instance.busy();}
    private void releaseTag(Tag tag){
        // End communication with this physical presentation only. No minimum
        // out-of-range time, no timer shared with the next tap or another card.
        if(nearby==tag)nearby=null;
        if(nfc!=null)try{nfc.ignore(tag,0,null,null);}catch(RuntimeException ignored){}
    }
    private void disable(){
        readerEpoch++;
        nearby=null;
        if(nfc!=null && readerSet)try{nfc.disableReaderMode(this);}catch(RuntimeException ignored){}
        readerSet=false;
    }
    private void enable(){
        if(!resumed || nfc==null || !nfc.isEnabled() || readerSet || mode==Mode.BUSY || reading)return;
        int epoch=++readerEpoch;
        Bundle options=new Bundle();
        options.putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY,230);
        try{
            nfc.enableReaderMode(this,tag->ui.post(()->{
                if(!resumed || epoch!=readerEpoch)return;
                nearby=tag;
                android.util.Log.i("FamilyFlow","RF detected in "+mode);
                handle(tag,false,epoch);
            }),NfcCards.FLAGS,options);
            readerSet=true;
        }catch(RuntimeException e){store.status("NFC 未就绪，请重新开启 NFC");}
    }
    private void restartReader(){
        if(readerSet && nearby!=null && (mode==Mode.CHECK || mode==Mode.WRITE || mode==Mode.TEST)){
            // Reconnect to the live tag. NfcCards checks the current NDEF
            // message again and will not write based on a cached message.
            handle(nearby,false,readerEpoch);
            return;
        }
        if(!readerSet){enable();return;}
        if(mode!=Mode.WAIT){disable();enable();}
    }
    private void handle(Tag tag,boolean external,int epoch){
        if(!resumed || reading || starting || serviceBusy() || epoch!=readerEpoch || tag==null || tag.getId()==null)return;
        final Mode before=mode;
        final boolean call=external || before==Mode.WAIT;
        if(!call && before!=Mode.CHECK && before!=Mode.WRITE && before!=Mode.TEST)return;
        final String name=before==Mode.WRITE?pendingName:null;
        reading=true;
        if(!external && message!=null)message.setText(name!=null?"正在写入，请勿移动":"正在核对卡片");
        io.execute(()->{
            NfcCards.Result result=null;String problem="";
            try{result=NfcCards.read(tag,store,name);}
            catch(IOException ex){
                String s=ex.getMessage();
                problem=s!=null && s.matches(".*[一-龥].*")?s:"请移开卡片，再靠近手机背面";
            }catch(Exception ex){problem="没有读到有效卡片，请重新靠近";}
            final NfcCards.Result actual=result;final String error=problem;
            ui.post(()->{
                reading=false;
                if(isDestroyed() || !resumed || mode!=before || epoch!=readerEpoch)return;
                if(actual==null){
                    nearby=null;
                    android.util.Log.i("FamilyFlow","RF could not verify");
                    if(before==Mode.WRITE && error.contains("复查")){
                        mode=Mode.CHECK;pendingName="";
                        if(message!=null)message.setText(error);
                        ui.postDelayed(()->{if(resumed && mode==Mode.CHECK)restartReader();},600);
                        return;
                    }
                    phone.vibrate(false);store.status(error);
                    if(external){standby();if(message!=null)message.setText(error);}
                    else if(message!=null)message.setText(error);
                    return;
                }
                android.util.Log.i("FamilyFlow","RF verified "+before+" blank="+actual.blank);
                store.status(actual.info);
                if(!call){
                    if(before==Mode.TEST){
                        CardStore.Card check=store.get(current);
                        if(check==null || !check.checked() || !current.equals(actual.id) || !check.uid.equals(actual.uid)){
                            if(message!=null)message.setText("卡片不符，请换回指定的卡");
                            return;
                        }
                        start(check,Operation.VERIFY_CARD);return;
                    }
                    phone.vibrate(true);
                    if(!actual.blank && store.get(actual.id)==null)recover(actual);
                    else if(!actual.blank)detail(actual.id);
                    else if(message!=null)message.setText(actual.info);
                    return;
                }
                CardStore.Card c=store.get(actual.id);
                if(c==null || !c.live || !c.uid.equals(actual.uid)){
                    store.status(Rules.cardProblem(actual.blank,c!=null,c!=null && c.uid.equals(actual.uid)));
                    if(external)main();else if(message!=null)message.setText(store.status());
                    return;
                }
                releaseTag(tag);
                start(c,Operation.CALL);
            });
        });
    }
    private void page(Mode next){
        mode=next;message=null;nameInput=null;recoveryUid="";
        boolean awake=next==Mode.WAIT||next==Mode.BUSY||next==Mode.WRITE||next==Mode.CHECK||next==Mode.TEST;
        if(awake)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        WindowManager.LayoutParams attrs=getWindow().getAttributes();
        attrs.screenBrightness=next==Mode.WAIT?.17f:WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(attrs);
    }
    private void main(){
        page(Mode.HOME);current="";
        Page p=new Page(this);p.brand();
        List<CardStore.Card> cards=store.list();
        int count=0;for(CardStore.Card c:cards)if(c.live)count++;
        boolean ready=nfc!=null && nfc.isEnabled() && FamilyService.instance!=null;
        LinearLayout status=p.card(GREEN);
        p.text(status,count>0&&ready?"联系卡已就绪":"准备联系卡",23,WHITE,true,0);
        p.text(status,store.status(),15,0xFFE1FFF4,false,9);
        if(count>0)p.button(status,"进入守候页",WHITE,GREEN,15,this::standby);
        if(count>0)p.text(status,"请在守候页或手机桌面碰卡。",14,0xFFE1FFF4,false,11);
        LinearLayout hardware=p.card(WHITE);
        boolean enabled=nfc!=null&&nfc.isEnabled();
        boolean large=getResources().getConfiguration().fontScale>=1.25f;
        p.text(hardware,(enabled?"NFC 已开":"NFC 未开")+(large?"\n":"   ·   ")+(FamilyService.instance!=null?"视频辅助已连接":"视频辅助未连接"),16,ready?GREEN:AMBER,true,0);
        p.text(hardware,phone.summary(),15,DIM,false,8);
        if(!enabled)p.secondary(hardware,"开启 NFC",()->startActivity(new Intent(Settings.ACTION_NFC_SETTINGS)));
        if(FamilyService.instance==null)p.secondary(hardware,"设置视频辅助",this::access);
        p.text(p.body,"家人的卡  "+cards.size(),20,INK,true,20);
        if(cards.isEmpty())p.text(p.body,"一张卡对应一个微信备注，写好后先演练。",15,DIM,false,7);
        for(CardStore.Card c:cards){
            LinearLayout card=p.card(WHITE);
            p.text(card,c.name,21,INK,true,0);
            p.text(card,"尾号 "+c.suffix()+(large?"\n":"   ·   ")+(c.live?(c.paired()?"桌面直达已启用":"碰卡拨视频"):c.checked()?"演练通过，待启用":"尚未启用"),15,c.live?GREEN:AMBER,false,7);
            p.secondary(card,"管理这张卡",()->detail(c.id));
        }
        p.primary(p.body,"＋  制作联系卡",()->edit(null));
        LinearLayout actions=p.row(p.body,10);
        p.plain(actions,"只读检查",()->reader(null));
        p.plain(actions,"使用说明",this::help);
        boolean prompts=store.prefs.getBoolean("prompts",true);
        p.plain(p.body,"普通话提示  ·  "+(prompts?"已开启":"已关闭"),()->{
            store.prefs.edit().putBoolean("prompts",!prompts).apply();
            if(prompts)Prompts.stop();else Prompts.play(this,R.raw.ready);
            main();
        });
        p.show();enable();
    }
    private void access(){
        new AlertDialog.Builder(this).setTitle("开启视频辅助")
            .setMessage("用于手部操作困难的家人。仅在碰卡或演练时操作系统 WLAN 开关、查找桌面同名快捷方式或在微信搜索框填入备注、核对好友并选择视频通话。只在本机处理微信画面，不截取桌面，不保存截图，不上传。\n\n请进入“已下载的应用”，开启“碰卡找家人 · 视频辅助”。")
            .setPositiveButton("前往设置",(d,w)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
            .setNegativeButton("取消",null).show();
    }
    private void help(){
        new AlertDialog.Builder(this).setTitle("怎样使用")
            .setMessage("1. 给微信好友设置简短、不重名的备注，推荐 2 至 5 个字。写入一张空白 NDEF 卡，做一次不拨出的演练。\n\n2. 可在好友资料右上角菜单选择“添加到桌面”，将图标单独放在桌面主页。回到卡片页点“设置桌面直达”，确认两次打开的好友一致。\n\n3. 移开卡片再启用。手机亮屏解锁，进入守候页，靠近卡片，振动后拿开。请勿常贴。\n\n4. 自动开启 Wi-Fi，媒体和通话音量约 80%。通话结束后，拿开卡片再碰就能再次拨打。字号变更后可暂停此卡，用实体卡验证。微信改版、头像或备注变化请重新核对。\n\n只在触发时查询同名桌面控件、WLAN 开关和微信界面。不联网、不保存截图。卸载会清除本机绑定。")
            .setPositiveButton("知道了",null).setNeutralButton("辅助设置",(d,w)->access()).show();
    }

    private void edit(CardStore.Card old){edit(old,old==null?"":old.name);}
    private void edit(CardStore.Card old,String draft){
        page(Mode.EDIT);Page p=new Page(this);p.brand();
        current=old==null?"":old.id;
        if(old!=null && store.get(old.id)==null)recoveryUid=old.uid;
        p.title(old==null?"制作联系卡":"更换联系人","先在微信为家人设置唯一的短备注。多张卡的备注要有明显区别，尽量别只改一个数字或字母。");
        LinearLayout box=p.card(WHITE);p.text(box,"微信备注",16,INK,true,0);
        EditText entry=p.input(box,draft);nameInput=entry;
        p.text(box,"大字模式建议 2 至 5 个字，支持中文、英文、数字、短横线、下划线、点和空格。",14,DIM,false,10);
        p.text(p.body,old==null?"卡里只写入随机编号和应用标记。已有内容的卡不会被改写。":"更换后原联系人将停用。无需改写实体卡，重新演练后才能启用。",15,DIM,false,16);
        p.primary(p.body,old==null?"准备写入空白卡":"保存并暂停实拨",()->{
            String name=Rules.name(entry.getText().toString());
            if(name.isEmpty()){entry.setError("请使用 2 至 12 个简单字符");return;}
            getSystemService(InputMethodManager.class).hideSoftInputFromWindow(entry.getWindowToken(),0);
            if(old==null){reader(name);return;}
            if(store.bind(old.id,old.uid,name)){store.status("已更换联系人，请重新演练");detail(old.id);}
        });
        p.plain(p.body,"返回",this::back);
        p.show();
    }
    private void reader(String name){
        if(nfc==null||!nfc.isEnabled()){store.status("请先开启 NFC");main();return;}
        pendingName=name;
        page(name==null?Mode.CHECK:Mode.WRITE);
        Page p=new Page(this);p.brand();
        p.title(name==null?"只读检查":"写卡给 "+name,name==null?"不会拨号，也不会改写卡片。":"请只放一张空白卡，写入后会立即读回核对。");
        LinearLayout box=p.card(GREEN);
        message=p.text(box,"请将卡片贴近手机背面",22,WHITE,true,12);
        p.text(box,"如果已经贴着，请移开再靠近。",15,0xFFCCF2E9,false,16);
        p.plain(p.body,name==null?"返回":"返回修改备注",this::back);
        p.show();restartReader();
    }
    private void recover(NfcCards.Result result){
        new AlertDialog.Builder(this).setTitle("恢复联系卡")
                .setMessage("卡片是本应用的格式，但本机没有绑定记录。可重新指定微信联系人，实体卡内容不会改变。")
                .setPositiveButton("指定联系人",(d,w)->edit(new CardStore.Card(result.id,result.uid,"","",false)))
                .setNegativeButton("取消",null).show();
    }
    private void testCard(CardStore.Card c){
        if(FamilyService.instance==null){access();return;}
        page(Mode.TEST);current=c.id;
        Page p=new Page(this);p.brand();
        p.title("用实体卡验证",c.name+"  ·  仅演练，不拨号");
        LinearLayout box=p.card(GREEN);
        message=p.text(box,"请将尾号 "+c.suffix()+" 的卡靠近手机",22,WHITE,true,10);
        p.text(box,"会再次核对卡号、头像和微信聊天标题。",15,WHITE,false,14);
        p.plain(p.body,"返回",this::back);
        p.show();restartReader();
    }
    private void detail(String id){
        CardStore.Card c=store.get(id);
        if(c==null){main();return;}
        current=id;page(Mode.DETAIL);
        Page p=new Page(this);p.brand();
        p.title(c.name,"尾号 "+c.suffix()+"  ·  "+(c.paired()?"桌面直达":"微信视频"));
        LinearLayout box=p.card(c.live?GREEN:WHITE);
        p.text(box,c.live?"碰卡拨号已启用":c.checked()?"演练通过，待家属确认":"当前不会拨号",20,c.live?WHITE:INK,true,0);
        p.text(box,store.status(),15,c.live?WHITE:DIM,false,8);
        if(c.live){
            p.button(box,"暂停这张卡",WHITE,GREEN,15,()->{
                store.activate(c.id,false);store.status("已暂停，碰卡不会拨号");detail(id);
            });
        }else if(c.checked()){
            p.primary(box,"确认联系人并启用",()->new AlertDialog.Builder(this)
                .setTitle("确认联系 "+c.name+"？")
                .setMessage("请确认演练打开的是正确的微信好友。启用后，这张卡靠近已解锁的手机会自动拨出视频。\n\n现在只启用，不会立即拨号。请先移开卡片。")
                .setPositiveButton("确认启用",(d,w)->{
                    if(store.activate(c.id,true)){store.status("已启用，请移开卡片再碰");detail(id);}
                }).setNegativeButton("取消",null).show());
        }
        if(store.pending(id)){
            p.primary(p.body,"只读检查写卡结果",()->reader(null));
        }else if(!c.live){
            if(c.checked()){
                p.secondary(p.body,"用实体卡验证 · 不拨出",()->testCard(c));
                p.secondary(p.body,c.paired()?"验证微信搜索 · 不拨出":"核对原联系人 · 不拨出",()->{
                    if(FamilyService.instance==null){access();return;}
                    CardStore.Card saved=store.get(id);
                    if(saved!=null && saved.checked() && !saved.live)start(saved,Operation.SEARCH_CHECK);
                });
                if(c.paired())p.secondary(p.body,"验证日常直达 · 不拨出",()->{
                    if(FamilyService.instance==null){access();return;}
                    start(c,Operation.VERIFY);
                });
                p.secondary(p.body,c.paired()?"复核桌面直达 · 不拨出":"设置桌面直达 · 不拨出",()->{
                    if(FamilyService.instance==null){access();return;}
                    new AlertDialog.Builder(this).setTitle("核对 "+c.name+" 的快捷方式")
                        .setMessage("请在微信好友资料的右上角菜单选择“添加到桌面”，把快捷方式单独放在桌面主页。\n\n将从微信搜索和桌面的同名图标分别打开好友，核对两边的备注、聊天标题和单人头像。通过后使用这份新校验，旧绑定仍保留。\n\n仅查看桌面同名控件，不截图。请看清两次打开的好友，完成后仍需另行启用。")
                        .setPositiveButton("开始核对",(d,w)->start(c,Operation.PAIR))
                        .setNegativeButton("取消",null).show();
                });
            }
            p.primary(p.body,c.checked()?"更新头像校验 · 不拨出":"开始演练 · 不拨出",()->{
                if(FamilyService.instance==null){access();return;}
                if(!c.checked()){start(c,Operation.ENROLL);return;}
                new AlertDialog.Builder(this).setTitle("重新核对 "+c.name+"？")
                        .setMessage("仅在确认好友更换头像等情况时使用。成功后会更新联系人校验并改用微信搜索，桌面直达需再次设置。中途停止将保留原校验。")
                        .setPositiveButton("开始演练",(d,w)->start(c,Operation.ENROLL))
                        .setNegativeButton("取消",null).show();
            });
            p.text(p.body,"演练将打开 Wi-Fi，把媒体和通话音量调至约 80%，在微信里查找并核对家人，停在实际拨号之前。",15,DIM,false,12);
        }else{
            p.text(p.body,"通话结束或操作停止后，拿开卡片再碰即可拨打。需要重新演练或换人时，请先暂停此卡。",15,DIM,false,12);
        }
        if(!c.live && !store.pending(id))p.secondary(p.body,"更换联系人",()->edit(c));
        p.plain(p.body,"返回联系卡列表",this::back);
        if(!c.live)p.button(p.body,"解除本机绑定",BG,AMBER,12,()->new AlertDialog.Builder(this)
            .setTitle("解除与 "+c.name+" 的绑定？")
            .setMessage("这张卡将无法在本机拨号。卡片内容保留，可通过只读检查重新绑定。")
            .setPositiveButton("解除绑定",(d,w)->{store.remove(id);store.status("已解除本机绑定");main();})
            .setNegativeButton("取消",null).show());
        p.show();enable();
    }
    private void standby(){
        if(FamilyService.instance==null){main();access();return;}
        if(nfc==null||!nfc.isEnabled()){store.status("请先开启 NFC");main();return;}
        standbyPage();
    }
    private void standbyPage(){
        boolean large=getResources().getConfiguration().fontScale>=1.25f;
        page(Mode.WAIT);current="";fromStandby=false;Page p=new Page(this);
        p.scroller.setBackgroundColor(0xFF073D34);
        p.text(p.body,"碰卡找家人",18,0xFFC5F9E7,true,large?10:24);
        ImageView logo=new ImageView(this);logo.setImageResource(R.drawable.ic_app);
        int logoSize=p.dp(large?68:105);
        LinearLayout.LayoutParams mark=new LinearLayout.LayoutParams(logoSize,logoSize);
        mark.topMargin=p.dp(large?21:58);p.body.addView(logo,mark);
        message=p.text(p.body,large?"把卡靠近\n手机背面":"把卡靠近手机背面",31,WHITE,true,large?15:29);
        p.text(p.body,large?"振动后拿开卡片\n等待微信视频":"手机振动后拿开卡片\n手机会帮你打微信视频",22,0xFFE2FFF3,false,18);
        p.body.addView(new Space(this),new LinearLayout.LayoutParams(-1,p.dp(large?12:54),1));
        p.text(p.body,large?"保持亮屏，请留意电量。":"守候时保持亮屏，请留意电量。",14,0xFFD5F0E9,false,15);
        p.button(p.body,"家属管理",0xFF22594F,WHITE,14,()->{fromStandby=true;main();});
        p.show();restartReader();
    }
    private void start(CardStore.Card c,Operation operation){
        if(c==null || starting || serviceBusy())return;
        boolean demo=operation.demo();
        liveRequest=!demo;
        if(nearby!=null)releaseTag(nearby);
        waitingBefore=mode==Mode.WAIT;
        current=c.id;
        page(Mode.BUSY);
        Page p=new Page(this);p.brand();
        p.title(demo?"演练视频通话":"正在联系家人",demo?"本次不会拨出":"可以拿开卡片了");
        LinearLayout box=p.card(GREEN);
        p.text(box,c.name,29,WHITE,true,8);
        p.text(box,"正在检查 Wi-Fi 和音量",18,WHITE,false,12);
        p.button(p.body,"取消",WHITE,AMBER,20,this::stop);p.show();
        phone.vibrate(true);
        starting=true;
        final int serial=++actionNumber;
        ui.postDelayed(()->beginWhenReady(c,operation,serial,0),demo?550:1580);
    }
    private void beginWhenReady(CardStore.Card c,Operation operation,int serial,int retry){
        if(serial!=actionNumber || !resumed || !starting)return;
        FamilyService svc=FamilyService.instance;
        if(svc==null && retry<24){
            ui.postDelayed(()->beginWhenReady(c,operation,serial,retry+1),300);return;
        }
        starting=false;
        if(svc==null || svc.busy()){store.status("辅助服务尚未就绪，请检查无障碍设置");finished();return;}
        svc.begin(c,operation,waitingBefore);
    }
    private void stop(){
        starting=false;actionNumber++;
        if(serviceBusy())FamilyService.instance.cancel();
        else {store.status("已取消，未拨出");finished();}
    }
    private void finished(){
        if(!resumed || mode!=Mode.BUSY)return;
        starting=false;
        if(waitingBefore || liveRequest){
            waitingBefore=false;
            standby();
            if(message!=null){
                TextView old=message;
                old.setText(store.status());
                ui.postDelayed(()->{
                    if(mode==Mode.WAIT && old==message && !reading)old.setText("把卡靠近手机背面");
                },8500);
            }
        }else if(!current.isEmpty())detail(current);
        else main();
        liveRequest=false;
    }
}

