package cn.tapfamily.local;
import android.app.Activity;
import android.content.Intent;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Bundle;

/** Hand a new NFC discovery to the app whenever it is free to handle it. */
public final class TagEntry extends Activity {
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        try{
            Intent in=getIntent();
            if(b!=null||in==null||!NfcAdapter.ACTION_NDEF_DISCOVERED.equals(in.getAction())
                    || !Rules.MIME.equals(in.getType())
                    || MainActivity.foreground() || (FamilyService.instance!=null && FamilyService.instance.busy()))return;
            // Package replacement can restart RF polling while an old card is
            // still resting against the phone. Never treat it as a fresh tap.
            try{
                long updated=getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime;
                long elapsed=System.currentTimeMillis()-updated;
                if(elapsed>=0 && elapsed<12000)return;
            }catch(android.content.pm.PackageManager.NameNotFoundException ignored){return;}
            Tag t=in.getParcelableExtra(NfcAdapter.EXTRA_TAG,Tag.class);
            Device device=new Device(this);
            if(t==null || t.getId()==null || !device.unlocked() || device.busy())return;
            startActivity(new Intent(this,MainActivity.class).setAction(NfcAdapter.ACTION_NDEF_DISCOVERED)
                    .putExtra(NfcAdapter.EXTRA_TAG,t).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }catch(RuntimeException ignored){}finally{finish();}
    }
}

