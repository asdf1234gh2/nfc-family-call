package cn.tapfamily.local;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.accessibilityservice.InputMethod;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.hardware.HardwareBuffer;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.SurroundingText;
import java.security.*;
import java.util.ArrayList;
import cn.tapfamily.local.Rules.Operation;

/**
 * A short, explicitly started operation. No persistent screen polling.
 * No global key listener, clipboard, OCR upload, or background UI capture.
 */
public final class FamilyService extends AccessibilityService {
    static FamilyService instance;
    static final String WX=Rules.WECHAT;
    static final String LAUNCHER="com.android.launcher";
    static final String WIFI_OPLUS="com.oplus.wirelesssettings", WIFI_ANDROID="com.android.settings";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Device phone;
    private CardStore store;
    private Job job;
    private AfterCall watcher;
    private boolean returnToStandby;
    private int orientation;
    private enum Step {NETWORK, WIFI, RETURN, LAUNCHER, HOME, SEARCH, RESULT, CHAT, INFO, VERIFIED, PANEL, CHOICE}
    private static final class Job {
        final String id,name;
        final CardStore.Card card;
        final ArrayList<String> otherNames=new ArrayList<>();
        final Operation operation;
        final boolean demo,pairing,checkPerson;
        final long start=SystemClock.elapsedRealtime();
        long since=start;
        Step step=Step.NETWORK;
        final Rules.DialRequest dial=new Rules.DialRequest();
        final Rules.PortraitGate portrait=new Rules.PortraitGate();
        int orientationKey;
        boolean wifiTapped,wifiPage,typed;
        int backs,changed,reads,failures;
        String stableKey="";
        boolean direct,fontHintHandled;
        String proof="",reason="",viaSearch="",avatar="";
        int window;
        MessageDigest digest;
        Job(CardStore.Card card,Operation operation,int orientationKey){
            this.card=card;this.id=card.id;this.name=card.name;this.operation=operation;
            this.orientationKey=orientationKey;
            demo=operation.demo();pairing=operation==Operation.PAIR;
            checkPerson=pairing || card.hasPerson() || operation==Operation.ENROLL;
            try{digest=MessageDigest.getInstance("SHA-256");}
            catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
        }
        long age(){return SystemClock.elapsedRealtime()-since;}
        void step(Step target){
            since=SystemClock.elapsedRealtime();step=target;stableKey="";failures=0;reason="";
            Log.i("FamilyFlow","phase "+target);
        }
    }

    @Override protected void onServiceConnected(){
        instance=this;phone=new Device(this);store=new CardStore(this);
        orientation=getResources().getConfiguration().orientation;
        watcher=new AfterCall(phone,()->{
            if(!returnToStandby || job!=null || !phone.unlocked() || MainActivity.foreground())return;
            if(WX.equals(pkg(getRootInActiveWindow())))showMain();
        });
        Log.i("FamilyFlow","connected");
        MainActivity.serviceChanged();
    }
    @Override public void onConfigurationChanged(Configuration config){
        super.onConfigurationChanged(config);
        if(orientation==config.orientation)return;
        orientation=config.orientation;
        Job j=job;
        if(j==null || j.orientationKey==phone.orientationKey())return;
        rotationChanged(j,phone.orientationKey());
    }
    private void rotationChanged(Job j,int key){
        if(j!=job)return;
        j.orientationKey=key;
        j.reads++;
        j.stableKey="";
        j.portrait.changed(SystemClock.elapsedRealtime());
        handler.removeCallbacksAndMessages(null);
        Log.i("FamilyFlow","rotation, recheck "+j.step);
        later(240);
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event){
        if(watcher!=null && event.getEventType()==AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && WX.equals(String.valueOf(event.getPackageName())))
            watcher.window(String.valueOf(event.getClassName()));
    }
    @Override public void onInterrupt(){cancel();}
    @Override public void onDestroy(){
        if(watcher!=null)watcher.cancel();
        if(instance==this){instance=null;MainActivity.serviceChanged();}
        if(job!=null)store.status("辅助服务已中断，请重新碰卡");
        job=null; handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
    boolean busy(){return job!=null;}
    void cancel(){
        if(job==null)return;
        end("已停止，没有重试",false,false);
    }
    private void inputEnabled(boolean enabled) {
        AccessibilityServiceInfo info=getServiceInfo();
        if(info==null)return;
        int old=info.flags;
        if(enabled)info.flags|=AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;
        else info.flags&=~AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR;
        if(old!=info.flags)setServiceInfo(info);
    }
    private static String pkg(AccessibilityNodeInfo n){
        return n==null?"":String.valueOf(n.getPackageName());
    }
    private void later(long delay){
        Job active=job;
        handler.postDelayed(()->{
            if(active!=null && job==active)try{tick();}
            catch(RuntimeException e){Log.w("FamilyFlow","step failed "+e.getClass().getSimpleName());fail("系统暂时无法操作，请重新碰卡");}
        },delay);
    }
    private void fail(String reason){end(reason,false,true);}
    private void end(String reason,boolean ok,boolean returnToApp){
        Job j=job;if(j==null)return;
        Log.i("FamilyFlow",(ok?"done ":"stop ")+j.step+" "+reason);
        job=null;
        handler.removeCallbacksAndMessages(null);
        inputEnabled(false);
        WxPixels.clear();
        store.status(reason);
        phone.vibrate(ok);
        if(!ok && !j.demo && phone.unlocked() && !phone.busy() && returnToApp)
            Prompts.play(this,phone.internet()?R.raw.review:R.raw.offline);
        MainActivity.updateIfVisible();
        if(returnToApp && phone.unlocked()) {
            handler.postDelayed(()->{
                if(job!=null || !phone.unlocked() || phone.busy() || MainActivity.foreground())return;
                String active=pkg(getRootInActiveWindow());
                if(active.equals(WX)||active.equals(getPackageName())||active.equals(WIFI_OPLUS)||active.equals(WIFI_ANDROID)
                        || (j.step==Step.LAUNCHER && LAUNCHER.equals(active)))
                    showMain();
            },330);
        }
    }
    private void showMain(){
        try{
            startActivity(new Intent(this,MainActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }catch(RuntimeException ignored){}
    }
    void begin(CardStore.Card requested,Operation operation,boolean standby){
        if(job!=null)return;
        returnToStandby=standby;
        watcher.cancel();
        job=new Job(requested,operation,phone.orientationKey());
        boolean demo=operation.demo();
        if(!requested.unchanged(store.get(requested.id)) || store.pending(requested.id) ||
                !operation.permitted(requested.live,requested.checked())){
            fail("卡片状态已变化，请家属检查后再试");return;
        }
        // Compare only with this family's other enabled labels. An unfinished
        // or paused card must not disable an existing contact.
        for(CardStore.Card other:store.list()){
            if(other.live && !other.name.equals(requested.name) && !job.otherNames.contains(other.name))
                job.otherNames.add(other.name);
        }
        Log.i("FamilyFlow",demo?"rehearsal "+operation:"NFC request");
        if(!phone.unlocked()||phone.busy()){fail("请先解锁手机或结束当前通话");return;}
        if(!phone.compatible()){fail("请家属核对微信版本，本机适配微信 8.0.81");return;}
        if(!phone.permissions()){fail("请为微信开启摄像头和麦克风使用权限");return;}
        // Set the preferred volume once. The user's volume buttons always remain usable.
        try{phone.adjust();Log.i("FamilyFlow","levels "+phone.levels());}
        catch(RuntimeException e){Log.w("FamilyFlow","volume adjustment unavailable");}
        try{
            if(!demo)Prompts.play(this,R.raw.dialing);
            if(!phone.wifiOn()){
                job.wifiPage=true;job.step(Step.WIFI);
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                later(750);
            }else later(420);
        }catch(RuntimeException e){fail("请检查音量和 WLAN 设置");}
    }

    private void tick(){
        final Job j=job;if(j==null)return;
        if(!phone.unlocked() || phone.busy()){fail("屏幕已锁定或正在通话，已停止");return;}
        long now=SystemClock.elapsedRealtime();
        if(now-j.start>45000){
            fail(j.portrait.waiting()?"请将手机竖起来，再重新碰卡":"等待超时，请重新碰卡");return;
        }
        int orientationKey=phone.orientationKey();
        if(orientationKey!=j.orientationKey){
            rotationChanged(j,orientationKey);
            return;
        }
        boolean turning=j.portrait.waiting();
        if(!j.portrait.ready(now,phone.landscape())){
            j.stableKey="";later(240);return;
        }
        if(turning){
            // Restart only this screen's recognition window. Keep the original
            // operation, its one-shot dial guard and the overall deadline.
            j.reads++;j.since=now;j.failures=0;j.stableKey="";j.reason="";
        }
        if(j.step==Step.WIFI){wifi(j);return;}
        if(j.step==Step.LAUNCHER){launcher(j);return;}
        if(j.step==Step.RETURN){
            if(!MainActivity.foreground()){
                String p=pkg(getRootInActiveWindow());
                if(j.age()>4300){fail("网络设置已结束，请返回碰卡找家人");return;}
                if(j.age()>1200 && j.changed++==0 && (p.equals(WIFI_OPLUS)||p.equals(WIFI_ANDROID)))showMain();
                later(320);return;
            }
            j.step(Step.NETWORK);
        }
        if(j.step==Step.NETWORK){
            if(!phone.wifiOn() || !phone.internet()){
                if(j.age()>16000){fail("没有可用的网络，请家属检查 Wi-Fi");return;}
                later(480);return;
            }
            if(!MainActivity.foreground()){
                if(j.age()>2200){fail("操作被打断，请重新碰卡");return;}
                later(290);return;
            }
            if(j.operation.preferDesktop(j.card.paired()))openDesktop(j);
            else openWeChat(j);
            return;
        }
        if(j.age()>(j.step==Step.HOME?15300:7600)){
            fail(j.reason.isEmpty()?"当前微信页面无法核对，请返回微信首页再试":j.reason);
            return;
        }
        AccessibilityNodeInfo n=getRootInActiveWindow();
        if(n==null || !WX.equals(pkg(n))){
            if(j.direct && j.step==Step.CHAT && j.age()<4500 && (n==null||LAUNCHER.equals(pkg(n)))){later(300);return;}
            if(j.step==Step.HOME && j.age()<4500 && (n==null||getPackageName().equals(pkg(n)))){later(350);return;}
            if(j.step==Step.HOME && j.age()<4500 && LAUNCHER.equals(pkg(n))){later(350);return;}
            if(n==null && j.failures++<2){later(350);return;}
            end("已离开微信，停止操作",false,false);return;
        }
        j.window=n.getWindowId();
        readWindow(j);
    }
    private void openWeChat(Job j){
        Intent launch=getPackageManager().getLaunchIntentForPackage(WX);
        if(launch==null){fail("没有找到微信");return;}
        inputEnabled(true);
        j.step(Step.HOME);
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        later(1060);
    }
    private void openDesktop(Job j){
        j.step(Step.LAUNCHER);
        if(!performGlobalAction(GLOBAL_ACTION_HOME)){fail("系统无法显示桌面，未拨出");return;}
        later(820);
    }
    private void launcher(Job j){
        // Use only the visible launcher controls returned for this exact
        // remark. Do not capture the desktop, scroll, or click by coordinates.
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(!LAUNCHER.equals(pkg(root))){
            if(j.age()<2500 && (root==null || getPackageName().equals(pkg(root)) || WX.equals(pkg(root)))){
                later(280);return;
            }
            end("未进入系统桌面，已停止",false,false);return;
        }
        j.window=root.getWindowId();
        AccessibilityNodeInfo icon=null;
        for(AccessibilityNodeInfo n:root.findAccessibilityNodeInfosByText(j.name)){
            if(!n.isVisibleToUser() || !n.isClickable() || !n.isEnabled() || !LAUNCHER.equals(pkg(n))
                    || n.getWindowId()!=j.window || !"android.widget.TextView".contentEquals(String.valueOf(n.getClassName()))
                    || !Rules.shortcutLabel(j.name,n.getText(),n.getContentDescription()))continue;
            if(icon!=null){fail("桌面有多个同名图标，请只保留一个微信快捷方式");return;}
            icon=n;
        }
        if(icon==null){
            if(j.age()<1900){j.stableKey="";later(350);return;}
            if(j.pairing){fail("请将微信好友快捷方式放在桌面主页，再验证");return;}
            Log.i("FamilyFlow","shortcut absent, use search");
            openWeChat(j);return;
        }
        Rect bounds=new Rect();icon.getBoundsInScreen(bounds);
        if(bounds.isEmpty() || j.age()>4800){fail("桌面图标未稳定，未拨出");return;}
        if(!stable(j,"pin",bounds.centerX(),bounds.centerY()))return;
        AccessibilityNodeInfo active=getRootInActiveWindow();
        if(!LAUNCHER.equals(pkg(active)) || active.getWindowId()!=j.window || !icon.refresh() ||
                !icon.isVisibleToUser() || !Rules.shortcutLabel(j.name,icon.getText(),icon.getContentDescription()) ||
                !icon.performAction(AccessibilityNodeInfo.ACTION_CLICK)){
            fail("无法打开指定的微信快捷方式，已停止");return;
        }
        j.direct=true;
        j.step(Step.CHAT);later(980);
    }
    @SuppressWarnings("deprecation")
    private static boolean unchecked(AccessibilityNodeInfo n){
        return Build.VERSION.SDK_INT>=36 ? n.getChecked()==AccessibilityNodeInfo.CHECKED_STATE_FALSE : !n.isChecked();
    }
    private boolean wifiPkg(String p){return WIFI_OPLUS.equals(p)||WIFI_ANDROID.equals(p);}
    private void wifi(Job j){
        if(j.age()>9600){fail("WLAN 暂时无法开启，请检查系统开关");return;}
        if(MainActivity.foreground()){
            if(phone.wifiOn()){j.step(Step.NETWORK);later(420);return;}
            if(j.age()<2500){later(330);return;}
            fail("未打开系统 WLAN 设置");return;
        }
        AccessibilityNodeInfo root=getRootInActiveWindow();
        if(!wifiPkg(pkg(root))){
            if(phone.wifiOn()&&getPackageName().equals(pkg(root))){j.step(Step.NETWORK);later(300);return;}
            if(j.age()<2600){later(250);return;}
            fail("没有找到系统 WLAN 开关");return;
        }
        if(phone.wifiOn()){
            j.step(Step.RETURN);performGlobalAction(GLOBAL_ACTION_BACK);later(670);return;
        }
        if(!j.wifiTapped){
            ArrayList<AccessibilityNodeInfo> nodes=new ArrayList<>();nodes.add(root);
            for(int i=0;i<nodes.size() && i<90;i++){
                AccessibilityNodeInfo n=nodes.get(i);
                for(int k=0;k<n.getChildCount();k++){AccessibilityNodeInfo child=n.getChild(k);if(child!=null)nodes.add(child);}
                if(!n.isCheckable()||!unchecked(n)||!n.isEnabled()||!n.isVisibleToUser())continue;
                String id=n.getViewIdResourceName();
                if(id==null || !(id.endsWith(":id/switch_widget")||id.endsWith(":id/switch_bar")))continue;
                Rect bounds=new Rect();n.getBoundsInScreen(bounds);
                if(bounds.top>getResources().getDisplayMetrics().heightPixels*0.32)continue;
                AccessibilityNodeInfo row=n.getParent();
                if(row==null)continue;
                if("android:id/widget_frame".equals(row.getViewIdResourceName()))row=row.getParent();
                if(row==null)continue;
                Rect rowBounds=new Rect();row.getBoundsInScreen(rowBounds);
                if(rowBounds.height()>getResources().getDisplayMetrics().heightPixels*.13f)continue;
                boolean title=false;
                for(String term:new String[]{"WLAN","Wi-Fi","使用 WLAN","使用 Wi-Fi"}){
                    for(AccessibilityNodeInfo candidate:row.findAccessibilityNodeInfosByText(term)){
                        if(term.contentEquals(String.valueOf(candidate.getText())))title=true;
                    }
                }
                if(!title || phone.wifiOn())continue;
                AccessibilityNodeInfo click=n.isClickable()?n:row;
                if(click.isClickable() && click.performAction(AccessibilityNodeInfo.ACTION_CLICK)){j.wifiTapped=true;break;}
            }
        }
        later(400);
    }

    private boolean sameWindow(Job j){
        AccessibilityNodeInfo now=getRootInActiveWindow();
        return j==job && !j.portrait.waiting() && !phone.landscape() && phone.unlocked() &&
                !phone.busy() && WX.equals(pkg(now)) && now.getWindowId()==j.window;
    }
    private void readWindow(Job j){
        final int mark=++j.reads;
        handler.postDelayed(()->{
            if(job==j && j.reads==mark)fail("微信窗口读取超时，未重试");
        },3800);
        takeScreenshotOfWindow(j.window,getMainExecutor(),new TakeScreenshotCallback(){
            @Override public void onSuccess(ScreenshotResult result){
                try(HardwareBuffer buffer=result.getHardwareBuffer()){
                    if(job!=j || j.reads!=mark)return;
                    j.reads++; // invalidate the timeout
                    if(!sameWindow(j)){j.stableKey="";later(440);return;}
                    Bitmap hw=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(hw==null){fail("无法识别此微信页面");return;}
                    Bitmap screen=hw.copy(Bitmap.Config.ARGB_8888,false);hw.recycle();
                    try {
                        WxFrame f=new WxFrame(new WxPixels(screen));
                        int realWidth=getResources().getDisplayMetrics().widthPixels;
                        if(!f.portrait() || Math.abs(realWidth-f.width)>4){
                            int[] hint=(j.step==Step.HOME || j.step==Step.CHAT) && !j.fontHintHandled
                                    ? WxFrame.fontHint(f.image,realWidth):null;
                            if(hint!=null){
                                if(!stable(j,"font",hint[0],hint[1]))return;
                                if(!sameWindow(j)){fail("微信提示已变化，未操作");return;}
                                Rect area=new Rect();
                                AccessibilityNodeInfo root=getRootInActiveWindow();
                                if(root==null || root.getWindowId()!=j.window){fail("微信提示已关闭，请重试");return;}
                                root.getBoundsInScreen(area);
                                j.fontHintHandled=true;j.stableKey="";
                                boolean handled=area.width()==f.width && area.height()==f.height ?
                                        gesture(area.left+hint[0],area.top+hint[1]):performGlobalAction(GLOBAL_ACTION_BACK);
                                if(!handled){fail("请先关闭微信字号提示");return;}
                                Log.i("FamilyFlow","dismissed font suggestion");
                                later(780);
                            }else if(j.step==Step.HOME && WxFrame.quickMenu(f.image,realWidth)){
                                navigate(j,f,new WxFrame.Target(Rules.Route.CLOSE_MENU,null));
                            }else waitFor(j,"微信有弹窗或不在全屏，请关闭后再试");
                            return;
                        }
                        view(j,f);
                    }finally{screen.recycle();}
                }catch(RuntimeException ex){
                    Log.w("FamilyFlow","view "+ex.getClass().getSimpleName());
                    if(job==j)fail("识别失败，未拨出");
                }
            }
            @Override public void onFailure(int error){
                if(job!=j || j.reads!=mark)return;
                j.reads++;
                if(error==ERROR_TAKE_SCREENSHOT_SECURE_WINDOW){
                    fail("此页面不允许系统读取，请退出后再试");return;
                }
                if(j.failures++<2){later(580);return;}
                fail("系统暂时无法读取微信窗口");
            }
        });
    }
    private void waitFor(Job j,String reason){
        j.stableKey="";j.reason=reason;later(530);
    }
    private boolean stable(Job j,String kind,int x,int y){
        String key=j.window+"/"+kind+"/"+x+"/"+y;
        if(!j.stableKey.equals(key)){j.stableKey=key;later(360);return false;}
        return true;
    }
    private void navigate(Job j,WxFrame frame,WxFrame.Target target){
        Rules.Route route=target.route;
        if(route==Rules.Route.WAIT){
            waitFor(j,"微信当前页面未识别，请关闭遮挡或回到微信首页");return;
        }
        if(!stable(j,route.name(),target.x,target.y))return;
        if(!sameWindow(j)){waitFor(j,"微信窗口已变化，请稍后再试");return;}
        Log.i("FamilyFlow","navigate "+route);
        int x=frame.p(target.x),y=frame.p(target.y);
        if(route==Rules.Route.SEARCH){
            tap(j,x,y,Step.SEARCH,790);return;
        }
        if(++j.backs>7){fail("微信页面层级过多，请先回到微信首页");return;}
        j.stableKey="";
        boolean close=route==Rules.Route.CLOSE_SHEET || route==Rules.Route.CLOSE_MENU;
        if(!(close ? performGlobalAction(GLOBAL_ACTION_BACK) : gesture(x,y))){
            fail("未能返回微信首页");return;
        }
        later(660);
    }
    private void tap(Job j,int x,int y,Step next,int delay){
        if(!sameWindow(j)){fail("微信页面已发生变化，已停止");return;}
        j.step(next);
        if(!gesture(x,y)){fail("系统未执行此操作，请重试");return;}
        later(delay);
    }
    private boolean gesture(int x,int y){
        Path path=new Path();path.moveTo(x,y);
        GestureDescription gesture=new GestureDescription.Builder().addStroke(
                new GestureDescription.StrokeDescription(path,0,78)).build();
        return dispatchGesture(gesture,null,null);
    }
    private InputMethod.AccessibilityInputConnection searchInput(){
        InputMethod im=getInputMethod();
        if(im==null || !im.getCurrentInputStarted())return null;
        EditorInfo e=im.getCurrentInputEditorInfo();
        if(e==null || !WX.equals(e.packageName) ||
                (e.imeOptions & EditorInfo.IME_MASK_ACTION)!=EditorInfo.IME_ACTION_SEARCH)return null;
        return im.getCurrentInputConnection();
    }
    private String query(InputMethod.AccessibilityInputConnection conn){
        if(conn==null)return null;
        SurroundingText t=conn.getSurroundingText(36,36,0);
        return t==null || t.getText()==null?null:t.getText().toString();
    }
    private void view(Job j,WxFrame f){
        if(j.step==Step.CHAT || j.step==Step.VERIFIED || j.step==Step.PANEL){
            WxFrame.Title title=f.checkTitle(j.name,j.otherNames);
            if(title!=WxFrame.Title.MATCH){
                waitFor(j,title==WxFrame.Title.AMBIGUOUS
                        ?"两张卡的微信备注太相似，请家属改用区别明显的备注"
                        :j.direct?"快捷方式未打开指定好友聊天，已停止":"未能确认完整微信聊天标题，已停止");
                return;
            }
        }
        switch(j.step){
            case HOME:
                navigate(j,f,f.route());
                break;
            case SEARCH:{
                InputMethod.AccessibilityInputConnection conn=searchInput();
                if(!f.searchPage() || conn==null){

                    waitFor(j,"未找到微信搜索框，已停止");break;
                }
                String before=query(conn);
                if(before==null){waitFor(j,"无法核对微信搜索框，已停止");break;}
                if(!before.isEmpty()){
                    fail("搜索框有其他内容，为防选错人已停止");break;
                }
                if(!sameWindow(j)||j.typed){fail("页面已变化，未输入");break;}
                j.typed=true;
                conn.commitText(j.name,1,null);
                j.step(Step.RESULT);later(1130);break;
            }
            case RESULT:{
                String text=f.searchPage()?query(searchInput()):null;
                if(!j.name.equals(text)){
                    waitFor(j,"微信搜索框内容未核对通过，已停止");break;
                }
                WxFrame.Contact hit=f.contact(j.name);
                if(hit==null){
                    waitFor(j,"未找到唯一、完全匹配的联系人，请检查微信备注");break;
                }
                WxFrame.Shape item=hit.item;
                if(!stable(j,hit.section.name(),item.cx(),item.cy()))return;
                Log.i("FamilyFlow","result "+hit.section+" offset="+hit.offset);
                if(!j.checkPerson)f.contactProof(j.digest,hit);
                inputEnabled(false);
                tap(j,f.p(item.cx()),f.p(item.cy()),Step.CHAT,1050);break;
            }
            case CHAT:{
                if(!f.readyPlus()){
                    waitFor(j,"未找到微信聊天页的加号，已停止");break;
                }
                WxFrame.Shape plus=f.plusBottom();
                if(!stable(j,"chat",plus.cx(),plus.cy()))return;
                if(j.checkPerson){
                    WxFrame.Shape dots=f.ellipsis();
                    tap(j,f.p(dots.cx()),f.p(dots.cy()),Step.INFO,740);break;
                }
                f.titleProof(j.digest);j.proof=Rules.hex(j.digest.digest());
                CardStore.Card c=store.get(j.id);
                if(!j.card.unchanged(c) || !Rules.sameIdentity(c.proof,j.proof)){
                    fail("联系人校验不符，请家属核对头像和备注后重新演练");break;
                }
                tap(j,f.p(plus.cx()),f.p(plus.cy()),Step.PANEL,750);break;
            }
            case INFO:{
                String proof=f.personProof(j.name,j.digest);
                if(proof.isEmpty()){waitFor(j,"不能确认单人聊天信息、头像和备注，未拨出");break;}
                WxFrame.Shape arrow=f.back();
                if(!stable(j,proof,arrow.cx(),arrow.cy()))return;
                String avatar=f.avatarSignature();
                if(j.operation!=Operation.ENROLL && j.card.hasPerson() && !j.card.matches(proof,avatar)){
                    fail("头像或备注与原有校验不一致，未拨出");return;
                }
                j.avatar=avatar;
                if(j.pairing && !j.direct){
                    if(!sameWindow(j)){fail("微信窗口已变化，已停止");return;}
                    j.viaSearch=proof;
                    openDesktop(j);return;
                }
                if(j.pairing && !Rules.sameIdentity(j.viaSearch,proof)){
                    fail("桌面快捷方式和微信搜索结果不一致，未启用");return;
                }
                j.proof=proof;
                tap(j,f.p(arrow.cx()),f.p(arrow.cy()),Step.VERIFIED,670);break;
            }
            case VERIFIED:{
                if(!f.readyPlus()){
                    waitFor(j,"返回后未能确认聊天标题或加号");break;
                }
                WxFrame.Shape plus=f.plusBottom();
                if(!stable(j,"verified",plus.cx(),plus.cy()))return;
                tap(j,f.p(plus.cx()),f.p(plus.cy()),Step.PANEL,750);break;
            }
            case PANEL:{
                WxFrame.Shape icon=f.videoButton();
                if(icon==null){
                    waitFor(j,"未找到视频通话入口，已停止");break;
                }
                if(!stable(j,"video",icon.cx(),icon.cy()))return;
                tap(j,f.p(icon.cx()),f.p(icon.cy()),Step.CHOICE,840);break;
            }
            case CHOICE:{
                WxFrame.Choice buttons=f.choice();

                if(!buttons.ok()){waitFor(j,"未同时确认视频、语音及取消选项，已停止");break;}
                if(!stable(j,"choice",buttons.first,buttons.cancel))return;
                if(!sameWindow(j)){fail("通话菜单已变化，请重试");return;}
                Rect area=new Rect();
                AccessibilityNodeInfo dialog=getRootInActiveWindow();
                if(dialog==null || dialog.getWindowId()!=j.window || !WX.equals(pkg(dialog))){
                    fail("通话窗口已变化，未拨出");return;
                }
                dialog.getBoundsInScreen(area);
                if(area.left!=0 || area.top!=0 || area.width()!=f.width || area.height()!=f.height ||
                        !area.contains(f.p(buttons.firstX),f.p(buttons.first))){
                    fail("通话菜单显示范围已变化，未拨出");return;
                }
                if(j.demo){
                    Log.i("FamilyFlow","choice window "+f.width+"x"+f.height+" bounds "+area+" labels "+buttons);
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    CardStore.Card saved=store.get(j.id);
                    if(!j.card.unchanged(saved)){fail("本机绑定已变化");return;}
                    if(j.pairing){
                        if(!j.direct || !store.pair(j.card,j.viaSearch,j.proof,j.avatar)){
                            fail("两次核对不一致，原绑定已保留");return;
                        }
                        end("桌面和微信搜索核对一致，未拨出",true,true);return;
                    }
                    if(j.operation!=Operation.ENROLL){
                        if(!saved.matches(j.proof,j.avatar)){fail("请重新核对联系人");return;}
                        if(saved.hasPerson() && saved.avatar.isEmpty() && !j.avatar.isEmpty() &&
                                store.addAvatar(saved,j.proof,j.avatar))Log.i("FamilyFlow","size independent avatar initialized");
                        end(j.operation==Operation.VERIFY_CARD?"实体卡和联系人核对通过，未拨出":
                                j.direct?"桌面直达核对通过，未拨出":"微信搜索核对通过，未拨出",true,true);
                    }else{
                        if(!store.rehearse(j.card,j.proof,j.avatar)){fail("无法保存演练结果");return;}
                        end("演练通过，已在拨出前停止",true,true);
                    }
                    return;
                }
                submit(j,f,buttons);break;
            }
            default:fail("已停止当前操作");return;
        }
    }

    private void submit(Job j,WxFrame frame,WxFrame.Choice choice){
        CardStore.Card c=store.get(j.id);
        boolean safe=phone.compatible() && phone.permissions() && phone.wifiOn() &&
                phone.internet() && !phone.busy() && sameWindow(j);
        if(!j.card.unchanged(c) || store.pending(j.id) || j.operation!=Operation.CALL
                || !j.dial.take(c.live,j.demo,c.matches(j.proof,j.avatar),choice.ok(),safe)){
            fail("拨号条件已改变，未拨出");return;
        }
        // Only this job's gesture is consumed. A later scan is independent.
        if(!sameWindow(j)||!gesture(frame.p(choice.firstX),frame.p(choice.first))){
            fail("系统未接受视频请求，已停止");return;
        }
        watcher.begin();
        end("已点选微信视频通话，不会自动重拨",true,false);
    }
}

