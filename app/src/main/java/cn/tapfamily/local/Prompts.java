package cn.tapfamily.local;
import android.content.Context;
import android.media.*;

/** Offline, generic Mandarin prompts. No microphone or network permission. */
final class Prompts {
    private static MediaPlayer playing;
    static void stop(){
        if(playing!=null){
            try{playing.release();}catch(RuntimeException ignored){}
            playing=null;
        }
    }
    static void play(Context ctx,int raw){
        Context c=ctx.getApplicationContext();
        if(!new CardStore(c).prefs.getBoolean("prompts",true))return;
        if(c.getSystemService(AudioManager.class).getMode()!=AudioManager.MODE_NORMAL)return;
        stop();
        try{
            AudioAttributes attr=new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
            MediaPlayer mp=MediaPlayer.create(c,raw,attr,0);if(mp==null)return;
            playing=mp;mp.setVolume(.70f,.70f);
            mp.setOnCompletionListener(done->{if(playing==done)stop();});
            mp.setOnErrorListener((s,i,a)->{if(playing==s)stop();return true;});
            mp.start();
        }catch(RuntimeException ignored){stop();}
    }
    private Prompts(){}
}

