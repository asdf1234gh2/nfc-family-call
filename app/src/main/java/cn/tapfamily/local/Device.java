package cn.tapfamily.local;
import android.Manifest;
import android.app.KeyguardManager;
import android.content.*;
import android.content.pm.*;
import android.content.res.Configuration;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.*;
import android.net.wifi.WifiManager;
import android.os.*;
import android.view.Display;
import android.view.Surface;

final class Device {
    final Context context;
    final AudioManager audio;
    final WifiManager wifi;
    final ConnectivityManager net;
    Device(Context context){
        this.context=context.getApplicationContext();
        audio=this.context.getSystemService(AudioManager.class);
        wifi=this.context.getSystemService(WifiManager.class);
        net=this.context.getSystemService(ConnectivityManager.class);
    }
    boolean wifiOn(){return wifi!=null && wifi.isWifiEnabled();}
    boolean internet(){
        if(net==null)return false;
        NetworkCapabilities caps=net.getNetworkCapabilities(net.getActiveNetwork());
        return caps!=null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }
    boolean unlocked(){
        return context.getSystemService(PowerManager.class).isInteractive() &&
                !context.getSystemService(KeyguardManager.class).isKeyguardLocked();
    }
    boolean landscape(){
        if(context.getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE)
            return true;
        Display d=context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        int rotation=d==null?Surface.ROTATION_0:d.getRotation();
        return rotation==Surface.ROTATION_90 || rotation==Surface.ROTATION_270;
    }
    int orientationKey(){
        Display d=context.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        int rotation=d==null?Surface.ROTATION_0:d.getRotation();
        return (context.getResources().getConfiguration().orientation<<4)|rotation;
    }
    boolean busy(){
        if(audio==null)return true;
        int mode=audio.getMode();
        return mode!=AudioManager.MODE_NORMAL;
    }
    boolean permissions(){
        PackageManager pm=context.getPackageManager();
        return pm.checkPermission(Manifest.permission.CAMERA,Rules.WECHAT)==PackageManager.PERMISSION_GRANTED &&
                pm.checkPermission(Manifest.permission.RECORD_AUDIO,Rules.WECHAT)==PackageManager.PERMISSION_GRANTED;
    }
    boolean compatible(){
        try{
            PackageInfo pkg=context.getPackageManager().getPackageInfo(Rules.WECHAT,0);
            return Rules.EXPECTED_WECHAT==pkg.getLongVersionCode();
        }catch(PackageManager.NameNotFoundException e){return false;}
    }
    int volume(int stream){return audio.getStreamVolume(stream);}
    int max(int stream){return audio.getStreamMaxVolume(stream);}
    int target(int stream){return Rules.volume(audio.getStreamMinVolume(stream),max(stream));}
    String levels(){
        return "媒体 "+volume(3)+"/"+max(3)+"   通话 "+volume(0)+"/"+max(0);
    }
    String summary(){
        return (wifiOn()?"Wi-Fi 已开":"Wi-Fi 已关")+"  ·  "+(internet()?"网络可用":"等待联网")+"\n"+levels();
    }
    void adjust(){
        if(audio==null || audio.isVolumeFixed() || busy())return;
        for(int stream:new int[]{AudioManager.STREAM_MUSIC,AudioManager.STREAM_VOICE_CALL}){
            if(audio.isStreamMute(stream))audio.adjustStreamVolume(stream,AudioManager.ADJUST_UNMUTE,0);
            if(volume(stream)!=target(stream))audio.setStreamVolume(stream,target(stream),0);
        }
    }
    void vibrate(boolean ok){
        Vibrator v=context.getSystemService(VibratorManager.class).getDefaultVibrator();
        if(v!=null && v.hasVibrator()){
            v.vibrate(VibrationEffect.createWaveform(ok?new long[]{0,100,85,140}:new long[]{0,410},-1));
        }
    }
}

