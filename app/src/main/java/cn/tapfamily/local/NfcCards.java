package cn.tapfamily.local;

import android.nfc.*;
import android.nfc.tech.Ndef;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;

/** Only write a freshly checked blank NDEF tag. No formatting or lock command. */
final class NfcCards {
    static final String PACKAGE="cn.tapfamily.local";
    static final int FLAGS=NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_NFC_B|
            NfcAdapter.FLAG_READER_NFC_F|NfcAdapter.FLAG_READER_NFC_V|NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS;
    static final class Result {
        final String id,uid,info;
        final boolean blank;
        Result(String id,String uid,String info,boolean blank){
            this.id=id;this.uid=uid;this.info=info;this.blank=blank;
        }
    }
    static boolean empty(NdefMessage msg){
        if(msg==null)return true;
        NdefRecord[] records=msg.getRecords();
        return records.length==0 || (records.length==1 && records[0].getTnf()==NdefRecord.TNF_EMPTY
                && records[0].getPayload().length==0);
    }
    static String token(NdefMessage msg){
        if(msg==null)return "";
        NdefRecord[] records=msg.getRecords();
        if(records.length!=2 || !NdefRecord.createApplicationRecord(PACKAGE).equals(records[1]))return "";
        NdefRecord first=records[0];
        if(first.getTnf()!=NdefRecord.TNF_MIME_MEDIA || !Rules.MIME.equals(first.toMimeType())
                || first.getId().length!=0 || first.getPayload().length!=16)return "";
        return Rules.hex(first.getPayload());
    }
    static Result read(Tag tag,CardStore store,String forName) throws IOException, FormatException {
        if(tag==null || tag.getId()==null || tag.getId().length<4)throw new IOException("没有有效卡号");
        String uid=Rules.hex(tag.getId());
        Ndef n=Ndef.get(tag);
        if(n==null)throw new IOException("请用已格式化的空白 NDEF 卡");
        try {
            n.connect();
            NdefMessage before=n.getNdefMessage();
            // A system NFC dispatch can precede a transient empty read. Always require
            // a live result. Never place a call or overwrite a tag based on cached data.
            NdefMessage cached=n.getCachedNdefMessage();
            if(empty(before) && !empty(cached)){
                if(forName!=null || token(cached).isEmpty())
                    throw new IOException("读卡结果不一致，已保留原内容，请移开再贴稳");
                android.os.SystemClock.sleep(90);
                before=n.getNdefMessage();
                if(!token(cached).equals(token(before)))
                    throw new IOException("未稳定读到联系卡，请移开后再贴稳");
            }
            String id=token(before);
            if(!empty(before)){
                if(id.isEmpty())throw new IOException("卡里已有其他内容，已保留原样");
                CardStore.Card card=store.get(id);
                if(card==null){
                    if(forName==null)return new Result(id,uid,"本机没有这张联系卡的绑定记录",false);
                    throw new IOException("这是已制作的联系卡，请从只读检查中恢复绑定");
                }
                if(!uid.equals(card.uid))throw new IOException("卡片编号不符，已停止");
                if(store.pending(id))store.writing(id,false);
                if(forName!=null)throw new IOException("这张卡已绑定，请用空白卡或在列表中改绑");
                return new Result(id,uid,"已识别 "+card.name,false);
            }
            store.clearIncomplete(uid);
            if(forName==null)return new Result("",uid,"空白卡 · "+n.getMaxSize()+" 字节 · "+(n.isWritable()?"可写":"只读"),true);
            if(!n.isWritable())throw new IOException("卡片只读，无法写入");
            byte[] nonce=new byte[16];new SecureRandom().nextBytes(nonce);
            NdefMessage planned=new NdefMessage(NdefRecord.createMime(Rules.MIME,nonce),
                    NdefRecord.createApplicationRecord(PACKAGE));
            if(planned.getByteArrayLength()>n.getMaxSize())throw new IOException("卡片容量不足");
            id=Rules.hex(nonce);
            // Commit the unarmed binding first. A power loss must never produce
            // an activated tag or an unidentifiable card after a successful write.
            if(!store.bind(id,uid,forName))throw new IOException("手机保存失败，未写卡");
            store.writing(id,true);
            try{
                n.writeNdefMessage(planned);
                NdefMessage verified=n.getNdefMessage();
                if(verified==null || !Arrays.equals(planned.toByteArray(),verified.toByteArray()))
                    throw new IOException("读回内容不符");
            }catch(Exception e){
                throw new IOException("请移开再靠近，正在复查写入结果");
            }
            store.writing(id,false);
            return new Result(id,uid,"已写入并读回验证 · "+planned.getByteArrayLength()+" 字节",false);
        }finally{
            try{n.close();}catch(IOException ignored){}
        }
    }
    private NfcCards(){}
}

