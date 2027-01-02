package jp.lds.local;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.os.storage.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.util.Log;
import org.json.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

final class Engine {
    static final String AUTH="com.android.externalstorage.documents";
    static final ReentrantLock LOCK=new ReentrantLock();
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("lds",0);}
    static SharedPreferences ledger(Context c){return c.getSharedPreferences("copies",0);}
    static String rootId(Uri u){return DocumentsContract.getTreeDocumentId(u);}
    static boolean validTree(Context c,Uri u,boolean destination){
        try {
            if(!AUTH.equals(u.getAuthority())||!DocumentsContract.isTreeUri(u))return false;
            String id=rootId(u);int colon=id.indexOf(':');
            if(colon<=0||colon==id.length()-1)return false;
            String volume=id.substring(0,colon);
            if(!destination)return volume.equalsIgnoreCase("primary");
            if(volume.equalsIgnoreCase("primary"))return false;
            StorageManager sm=c.getSystemService(StorageManager.class);
            for(StorageVolume v:sm.getStorageVolumes())if(v.isRemovable()&&volume.equalsIgnoreCase(v.getUuid())&&Environment.MEDIA_MOUNTED.equals(v.getState()))return true;
        }catch(Exception ignored){}
        return false;
    }
    static boolean hasGrant(Context c,Uri u,boolean write){
        for(UriPermission p:c.getContentResolver().getPersistedUriPermissions())if(p.getUri().equals(u)&&p.isReadPermission()&&(!write||p.isWritePermission()))return true;
        return false;
    }
    static boolean configured(Context c){SharedPreferences p=prefs(c);return !p.getString("source","").isEmpty()&&!p.getString("destination","").isEmpty();}
    static class Result {int done,failed;long bytes;String message="";}
    static class Entry {
        String id,name,mime;long size,modified;int flags;
        Entry(Cursor c){id=c.getString(0);name=c.getString(1);mime=c.getString(2);size=c.isNull(3)?-1:c.getLong(3);modified=c.isNull(4)?-1:c.getLong(4);flags=c.getInt(5);}
    }
    static final String[] PROJ={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED,Document.COLUMN_FLAGS};
    static List<Entry> list(ContentResolver cr,Uri tree)throws IOException {
        Uri u=DocumentsContract.buildChildDocumentsUriUsingTree(tree,rootId(tree));ArrayList<Entry> list=new ArrayList<>();
        try(Cursor c=cr.query(u,PROJ,null,null,null)){if(c==null)throw new IOException("フォルダを読み込めません");while(c.moveToNext())list.add(new Entry(c));}
        return list;
    }
    static Entry stat(ContentResolver cr,Uri u)throws IOException{
        try(Cursor c=cr.query(u,PROJ,null,null,null)){if(c==null||!c.moveToFirst())throw new IOException("ファイル情報を取得できません");return new Entry(c);}
    }
    static Uri doc(Uri tree,String id){return DocumentsContract.buildDocumentUriUsingTree(tree,id);}
    static Uri folder(Uri tree){return doc(tree,rootId(tree));}
    static String hex(byte[] a){StringBuilder s=new StringBuilder();for(byte b:a)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    static MessageDigest digest()throws Exception{return MessageDigest.getInstance("SHA-256");}
    static void check(AtomicBoolean stop,SharedPreferences p,long generation)throws InterruptedIOException{
        if(stop.get()||Thread.currentThread().isInterrupted()||p.getLong("generation",0)!=generation)throw new InterruptedIOException("処理を中断しました");
    }
    static String hash(ContentResolver cr,Uri u,long expected,AtomicBoolean stop,SharedPreferences p,long gen)throws Exception{
        MessageDigest md=digest();long total=0;
        try(InputStream in=cr.openInputStream(u)){if(in==null)throw new IOException("読み込みできません");byte[] buf=new byte[65536];int n;
            while((n=in.read(buf))!=-1){check(stop,p,gen);total+=n;if(total>expected)throw new IOException("ファイルサイズが変わりました");md.update(buf,0,n);}}
        if(total!=expected)throw new IOException("ファイルサイズが一致しません");return hex(md.digest());
    }
    static String copy(ContentResolver cr,Uri from,Uri to,long expected,AtomicBoolean stop,SharedPreferences p,long gen)throws Exception{
        MessageDigest md=digest();long total=0;
        try(InputStream in=cr.openInputStream(from);ParcelFileDescriptor fd=cr.openFileDescriptor(to,"w")){
            if(in==null||fd==null)throw new IOException("ファイルを開けません");
            try(FileOutputStream out=new FileOutputStream(fd.getFileDescriptor())){
                byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){check(stop,p,gen);total+=n;if(total>expected)throw new IOException("保存中のファイルです");out.write(buf,0,n);md.update(buf,0,n);}out.flush();out.getFD().sync();
            }
        }
        if(total!=expected)throw new IOException("コピーサイズが一致しません");return hex(md.digest());
    }
    static String key(Uri src,Entry e,Uri dst)throws Exception{
        return hex(digest().digest((src+"\n"+e.id+"\n"+e.size+"\n"+e.modified+"\n"+dst).getBytes("UTF-8")));
    }
    static synchronized void log(Context c,String msg){
        SharedPreferences p=prefs(c);try{JSONArray old=new JSONArray(p.getString("history","[]")),next=new JSONArray();
            next.put(new JSONObject().put("time",System.currentTimeMillis()).put("message",msg));for(int i=0;i<Math.min(old.length(),39);i++)next.put(old.get(i));p.edit().putString("history",next.toString()).apply();
        }catch(Exception ignored){}
    }
    static Result run(Context context,AtomicBoolean stop){
        Context c=context.getApplicationContext();Result r=new Result();if(!LOCK.tryLock()){r.message="別の処理を実行中";return r;}
        SharedPreferences p=prefs(c);long gen=p.getLong("generation",0);
        try{
            if(!configured(c))throw new IOException("移動元とSDカードの保存先を選んでください");
            Uri src=Uri.parse(p.getString("source","")),dst=Uri.parse(p.getString("destination",""));boolean move=p.getBoolean("move",false);
            if(!validTree(c,src,false)||!validTree(c,dst,true)||!hasGrant(c,src,move)||!hasGrant(c,dst,true))throw new IOException("SDカード未装着、またはフォルダの許可がありません");
            ContentResolver cr=c.getContentResolver();
            Entry root=stat(cr,folder(dst));if((root.flags&Document.FLAG_DIR_SUPPORTS_CREATE)==0)throw new IOException("保存先に書き込めません");
            List<Entry> from=list(cr,src);from.sort(Comparator.comparingLong(e->e.modified));
            HashSet<String> names=new HashSet<>();for(Entry e:list(cr,dst))if(e.name!=null)names.add(e.name.toLowerCase(Locale.ROOT));
            long cutoff=p.getBoolean("existing",false)?0:p.getLong("cutoff",System.currentTimeMillis());
            int attempts=0;
            for(Entry e:from){
                check(stop,p,gen);if(!Safety.eligible(e.name,e.mime,e.size,e.modified,cutoff,System.currentTimeMillis()))continue;
                Uri original=doc(src,e.id);Uri temp=null,finalUri=null;boolean verified=false;String k=key(src,e,dst);
                try{
                    String old=ledger(c).getString(k,"");
                    if(!old.isEmpty()){
                        JSONObject record=new JSONObject(old);Uri saved=Uri.parse(record.getString("uri"));String expected=record.getString("sha");
                        Entry savedEntry=null;try{savedEntry=stat(cr,saved);}catch(Exception ignored){}
                        if(savedEntry!=null&&savedEntry.size==e.size){
                            if(!move)continue;
                            // An earlier copy may be reused only after both files are read and verified.
                            if(expected.equals(hash(cr,saved,e.size,stop,p,gen))&&expected.equals(hash(cr,original,e.size,stop,p,gen))){
                                finalUri=saved;verified=true;
                            }
                        }
                    }
                    if(attempts>=30)break;attempts++;
                    if(move&&(e.flags&Document.FLAG_SUPPORTS_DELETE)==0)throw new IOException("元ファイルの削除権限がありません。コピー設定をお試しください");
                    String expectedHash;
                    if(!verified){
                        int n=0;String name;do{name=Safety.unique(e.name,n++);if(n>10000)throw new IOException("同名ファイルが多すぎます");}while(names.contains(name.toLowerCase(Locale.ROOT)));
                        // Temporary output is never used as proof of success.
                        temp=DocumentsContract.createDocument(cr,folder(dst),"application/octet-stream",".lds-part-"+UUID.randomUUID());
                        if(temp==null)throw new IOException("SDカードに書き込めません");
                        expectedHash=copy(cr,original,temp,e.size,stop,p,gen);
                        if(!expectedHash.equals(hash(cr,temp,e.size,stop,p,gen)))throw new IOException("コピーの内容が一致しません");
                        Entry latest=stat(cr,original);if(!Safety.same(e.size,latest.size,e.modified,latest.modified))throw new IOException("元ファイルが変更されました");
                        check(stop,p,gen);
                        finalUri=DocumentsContract.renameDocument(cr,temp,name);if(finalUri==null)throw new IOException("保存名を確定できません");temp=null;
                        Entry destEntry=stat(cr,finalUri);if(!name.equals(destEntry.name)&&names.contains(destEntry.name.toLowerCase(Locale.ROOT)))throw new IOException("保存名を確認できません");
                        names.add(destEntry.name.toLowerCase(Locale.ROOT));
                        if(!expectedHash.equals(hash(cr,finalUri,e.size,stop,p,gen)))throw new IOException("保存後の内容が一致しません");
                        verified=true;
                        if(!ledger(c).edit().putString(k,new JSONObject().put("uri",finalUri.toString()).put("sha",expectedHash).toString()).commit())throw new IOException("処理記録を保存できません");
                    }else expectedHash=new JSONObject(ledger(c).getString(k,"")).getString("sha");
                    if(move){
                        // Reread source and destination and check identity immediately before deletion.
                        if(!expectedHash.equals(hash(cr,original,e.size,stop,p,gen))||!expectedHash.equals(hash(cr,finalUri,e.size,stop,p,gen)))throw new IOException("削除前の照合に失敗しました");
                        Entry latest=stat(cr,original);if(!Safety.same(e.size,latest.size,e.modified,latest.modified))throw new IOException("元ファイルが変更されました");
                        check(stop,p,gen);if(!validTree(c,dst,true))throw new IOException("SDカードが外れています");
                        if(!DocumentsContract.deleteDocument(cr,original))throw new IOException("コピー済みですが元ファイルを削除できません");
                        ledger(c).edit().remove(k).apply();
                    }
                    r.done++;r.bytes+=e.size;log(c,(move?"移動":"コピー")+"： "+e.name);
                }catch(InterruptedIOException x){throw x;}
                catch(Exception x){r.failed++;log(c,"保留： "+e.name+" / "+(x.getMessage()==null?"処理エラー":x.getMessage()));}
                finally{if(temp!=null)try{DocumentsContract.deleteDocument(cr,temp);}catch(Exception ignored){}}
            }
            r.message=r.done+"件"+(move?"移動":"コピー")+"・"+r.failed+"件保留";
        }catch(InterruptedIOException e){r.message="中断しました。元ファイルは照合後のみ削除します。";}
        catch(Exception e){r.failed++;r.message=e.getMessage()==null?"処理できませんでした":e.getMessage();log(c,"エラー： "+r.message);}
        finally{
            synchronized(Engine.class){p.edit().putLong("count",p.getLong("count",0)+r.done).putLong("bytes",p.getLong("bytes",0)+r.bytes).putLong("last",System.currentTimeMillis()).putString("result",r.message).apply();}
            LOCK.unlock();
        }
        return r;
    }
}
