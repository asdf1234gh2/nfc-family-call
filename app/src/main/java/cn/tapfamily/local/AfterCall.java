package cn.tapfamily.local;

import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/**
 * Track only the outgoing call initiated here, using OS audio state. The app
 * never captures outgoing or incoming audio. No UI images are taken here.
 */
final class AfterCall implements AudioManager.OnModeChangedListener {
    private final Device phone;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable completion;
    private boolean active,sawCommunication,sawWindow,leaving,volumeSet;
    private long started;
    private int revisions;
    AfterCall(Device phone,Runnable completion){this.phone=phone;this.completion=completion;}
    void begin(){
        cancel();started=SystemClock.elapsedRealtime();active=true;
        sawWindow=sawCommunication=leaving=volumeSet=false;
        try{
            phone.audio.addOnModeChangedListener(phone.context.getMainExecutor(),this);
            onModeChanged(phone.audio.getMode());
            handler.postDelayed(()->{if(active&&!sawCommunication&&!sawWindow)cancel();},45000);
            handler.postDelayed(this::cancel,4L*3600*1000);
        }catch(RuntimeException ignored){cancel();}
    }
    void cancel(){
        if(!active)return;
        active=false;
        handler.removeCallbacksAndMessages(null);
        try{phone.audio.removeOnModeChangedListener(this);}catch(RuntimeException ignored){}
    }
    void window(String activity){
        if(!active || activity==null)return;
        String a=activity.toLowerCase(java.util.Locale.ROOT);
        if(a.contains(".voip.") || a.endsWith(".videoactivity")){
            sawWindow=true;leaving=false;
        }else if(sawWindow && (a.endsWith(".chattingui")||a.endsWith(".launcherui")
                ||a.endsWith(".ftsmainui")) && SystemClock.elapsedRealtime()-started>1200){
            leaving=true;
            handler.postDelayed(()->{if(active && leaving && !phone.busy())complete();},1100);
        }
    }
    @Override public void onModeChanged(int mode){
        if(!active)return;
        if(mode==AudioManager.MODE_IN_CALL || mode==AudioManager.MODE_RINGTONE){cancel();return;}
        final int version=++revisions;
        if(mode==AudioManager.MODE_IN_COMMUNICATION){
            sawCommunication=true;
            // Initialize this route once. Later volume-key adjustments must win.
            if(!volumeSet)handler.postDelayed(()->volume(version),350);
        }else if(mode==AudioManager.MODE_NORMAL && sawCommunication){
            handler.postDelayed(()->{
                if(active && version==revisions && !phone.busy())complete();
            },1700);
        }
    }
    private void volume(int version){
        if(!active||volumeSet||revisions!=version || phone.audio.getMode()!=AudioManager.MODE_IN_COMMUNICATION)return;
        volumeSet=true;
        try{
            int stream=AudioManager.STREAM_VOICE_CALL;
            if(phone.volume(stream)!=phone.target(stream))
                phone.audio.setStreamVolume(stream,phone.target(stream),0);
        }catch(RuntimeException ignored){}
    }
    private void complete(){cancel();completion.run();}
}

