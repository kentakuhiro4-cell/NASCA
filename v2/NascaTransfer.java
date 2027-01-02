package jp.familyalbum.nas;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.os.storage.*;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import org.json.*;
import java.io.*;
import java.nio.channels.FileChannel;
import java.security.*;
import java.util.*;

final class NascaTransfer {
    static final long MAX_FILE=1024L*1024*1024;
    static final int MAX_CHUNK=4*1024*1024;
    static final long RESERVE=16L*1024*1024;
    private final Context context;
    private final ContentResolver cr;
    private final SharedPreferences prefs;
    private final Uri tree;
    private final Uri root;
    private final String rootId;
    static final class Failure extends Exception {
        final int code;
        Failure(int code,String message){super(message);this.code=code;}
    }
    static class Folder {
        final String id,name,doc;
        final Uri uri;
        Folder(String name,String doc,Uri uri){this.id=AlbumService.hash(uri.toString());this.name=name;this.doc=doc;this.uri=uri;}
        JSONObject json()throws JSONException{return new JSONObject().put("id",id).put("name",name);}
    }
    NascaTransfer(Context c){
        context=c;cr=c.getContentResolver();prefs=c.getSharedPreferences("album",0);
        Uri t=null,r=null;String d="";
        try{
            String s=prefs.getString("writeRoot","");
            if(!s.isEmpty()){
                Uri a=Uri.parse(s);String b=DocumentsContract.getTreeDocumentId(a);
                if(!"com.android.externalstorage.documents".equals(a.getAuthority())||
                   !(b.toUpperCase(Locale.ROOT).endsWith(":NASCA")||b.toUpperCase(Locale.ROOT).endsWith("/NASCA")))throw new Exception();
                for(String legacy:prefs.getStringSet("roots",Collections.emptySet()))if(MainActivity.overlap(a,Uri.parse(legacy)))throw new Exception();
                boolean grant=false;
                for(android.content.UriPermission p:cr.getPersistedUriPermissions())if(a.equals(p.getUri())&&p.isReadPermission()&&p.isWritePermission())grant=true;
                if(!grant)throw new Exception();
                t=a;d=b;r=DocumentsContract.buildDocumentUriUsingTree(a,b);
            }
        }catch(Exception ignored){}
        tree=t;root=r;rootId=d;
    }
    boolean enabled(){return root!=null;}
    String sourceRoot(){return enabled()?tree.toString():"";}
    private void requireEnabled()throws Failure{if(!enabled())throw new Failure(403,"受信先フォルダを古いスマホで設定してください");}
    private void temperature()throws Failure{if(NascaSecurity.hot(context))throw new Failure(503,"端末が高温のため処理を一時停止しています");}
    static boolean validName(String s){
        if(s==null||s.isEmpty()||!s.equals(s.trim())||s.startsWith(".")||s.endsWith(".")||s.length()>120||s.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>220)return false;
        for(int i=0;i<s.length();i++){char ch=s.charAt(i);if(ch<32||ch==127||"/\\:*?\"<>|".indexOf(ch)>=0||Character.getType(ch)==Character.FORMAT)return false;}
        return true;
    }
    private static String mime(String name){
        String n=name.toLowerCase(Locale.ROOT);
        if(n.matches(".*\\.(jpg|jpeg|jpe)$"))return "image/jpeg";
        if(n.endsWith(".png"))return "image/png";
        if(n.endsWith(".gif"))return "image/gif";
        if(n.endsWith(".webp"))return "image/webp";
        if(n.matches(".*\\.(heic|heif)$"))return "image/heic";
        if(n.matches(".*\\.(mp4|m4v)$"))return "video/mp4";
        if(n.endsWith(".mov"))return "video/quicktime";
        if(n.endsWith(".3gp"))return "video/3gpp";
        if(n.endsWith(".webm"))return "video/webm";
        return "";
    }
    private List<Folder> folders()throws Exception{
        ArrayList<Folder> list=new ArrayList<>();if(!enabled())return list;
        Uri ch=DocumentsContract.buildChildDocumentsUriUsingTree(tree,rootId);
        try(Cursor c=cr.query(ch,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
            if(c==null)throw new IOException("フォルダを読めません");
            while(c.moveToNext()){
                String id=c.getString(0),name=c.getString(1);
                if(id!=null&&validName(name)&&Document.MIME_TYPE_DIR.equals(c.getString(2))&&id.startsWith(rootId+"/"))list.add(new Folder(name,id,DocumentsContract.buildDocumentUriUsingTree(tree,id)));
            }
        }
        list.sort(Comparator.comparing(f->f.name));return list;
    }
    private Folder getFolder(String id)throws Exception{
        requireEnabled();for(Folder f:folders())if(f.id.equals(id))return f;throw new Failure(404,"保存先フォルダがありません");
    }
    synchronized JSONObject info(String user)throws Exception{
        JSONArray a=new JSONArray();for(Folder f:folders())a.put(f.json());
        JSONArray pending=new JSONArray();
        for(Map.Entry<String,?> e:prefs.getAll().entrySet())if(e.getKey().startsWith("upload:")&&e.getValue() instanceof String){
            try{JSONObject p=new JSONObject((String)e.getValue());if(user.equals(p.optString("user"))&&sourceRoot().equals(p.optString("root"))&&!p.optBoolean("done"))pending.put(new JSONObject().put("id",p.getString("id")).put("folder",p.getString("folder")).put("name",p.getString("name")).put("size",p.getLong("size")).put("offset",p.optLong("offset")).put("fingerprint",p.optString("fingerprint")));}catch(Exception ignored){}
        }
        return new JSONObject().put("enabled",enabled()).put("user",user).put("folders",a).put("pending",pending).put("maxFile",MAX_FILE).put("chunk",MAX_CHUNK);
    }
    synchronized JSONObject createFolder(JSONObject req)throws Exception{
        requireEnabled();temperature();String n=req.optString("name","");
        if(!validName(n))throw new Failure(400,"使用できないフォルダ名です");
        for(Folder f:folders())if(n.equalsIgnoreCase(f.name))throw new Failure(409,"同じ名前のフォルダがあります");
        Uri u=DocumentsContract.createDocument(cr,root,Document.MIME_TYPE_DIR,n);
        if(u==null)throw new Failure(503,"フォルダを作成できません");
        String doc=DocumentsContract.getDocumentId(u);
        for(Folder f:folders())if(doc.equals(f.doc))return f.json();
        throw new Failure(503,"作成したフォルダを確認できません");
    }
    private static String id(JSONObject req)throws Failure{
        String s=req.optString("id","");
        if(!s.matches("[a-f0-9]{32}"))throw new Failure(400,"送信IDが不正です");
        return s;
    }
    private JSONObject get(String id)throws Exception{
        if(!id.matches("[a-f0-9]{32}"))throw new Failure(400,"送信IDが不正です");
        String s=prefs.getString("upload:"+id,null);return s==null?null:new JSONObject(s);
    }
    private void save(JSONObject s)throws Exception{
        if(!prefs.edit().putString("upload:"+s.getString("id"),s.toString()).commit())throw new IOException("転送状態を保存できません");
    }
    private JSONObject owned(String id,String user)throws Exception{
        requireEnabled();JSONObject p=get(id);
        if(p==null||!user.equals(p.optString("user"))||!sourceRoot().equals(p.optString("root")))throw new Failure(404,"送信データが見つかりません");
        return p;
    }
    private JSONObject response(JSONObject p)throws JSONException{
        return new JSONObject().put("id",p.getString("id")).put("offset",p.optLong("offset")).put("done",p.optBoolean("done")).put("name",p.optString("resultName",p.optString("name")));
    }
    private long freeBytes(){
        try{
            String vol=rootId.substring(0,rootId.indexOf(':'));StorageManager sm=context.getSystemService(StorageManager.class);
            for(File dir:context.getExternalFilesDirs(null)){
                if(dir==null)continue;StorageVolume sv=sm.getStorageVolume(dir);if(sv==null)continue;
                if((sv.isPrimary()&&vol.equalsIgnoreCase("primary"))||(sv.getUuid()!=null&&sv.getUuid().equalsIgnoreCase(vol)))return new StatFs(dir.getAbsolutePath()).getAvailableBytes();
            }
        }catch(Exception ignored){}
        try{
            String vol=rootId.substring(0,rootId.indexOf(':'));
            Uri u=DocumentsContract.buildRootsUri(tree.getAuthority());
            try(Cursor c=cr.query(u,new String[]{DocumentsContract.Root.COLUMN_ROOT_ID,DocumentsContract.Root.COLUMN_AVAILABLE_BYTES},null,null,null)){
                if(c!=null)while(c.moveToNext())if(vol.equalsIgnoreCase(c.getString(0))&&!c.isNull(1))return c.getLong(1);
            }
        }catch(Exception ignored){}
        return -1;
    }
    private void space(long n)throws Failure{
        long b=freeBytes();
        if(b<0)throw new Failure(503,"保存先の空き容量を安全に確認できません");
        if(b<n+RESERVE)throw new Failure(507,"保存先の空き容量が不足しています");
    }
    synchronized JSONObject begin(JSONObject req,String user)throws Exception{
        requireEnabled();temperature();
        String id=id(req),name=req.optString("name",""),folder=req.optString("folder",""),fingerprint=req.optString("fingerprint","");
        long size=req.optLong("size",-1);String mt=mime(name);
        if(!validName(name)||mt.isEmpty()||size<=0||size>MAX_FILE||!fingerprint.matches("[a-f0-9]{64}"))throw new Failure(400,"対応する写真・動画（1GB以下）を選択してください");
        Folder f=getFolder(folder);
        JSONObject old=get(id);
        if(old!=null){
            if(!user.equals(old.optString("user"))||!sourceRoot().equals(old.optString("root"))||!name.equals(old.optString("name"))||size!=old.optLong("size")||!folder.equals(old.optString("folder"))||!fingerprint.equals(old.optString("fingerprint")))throw new Failure(409,"別の送信IDです");
            return response(old);
        }
        int count=0;long reserved=0;
        for(Map.Entry<String,?> e:prefs.getAll().entrySet())if(e.getKey().startsWith("upload:")&&e.getValue() instanceof String){
            try{JSONObject p=new JSONObject((String)e.getValue());if(!p.optBoolean("done")&&sourceRoot().equals(p.optString("root"))){count++;reserved+=Math.max(0,p.optLong("size")-p.optLong("offset"));}}catch(Exception ignored){}
        }
        if(count>=12)throw new Failure(409,"未完了の送信が多すぎます。不要な送信を破棄してください");
        space(size+reserved);
        String extension=name.substring(name.lastIndexOf('.'));
        Uri temp=DocumentsContract.createDocument(cr,f.uri,mt,".nasca-"+id+extension);
        if(temp==null)throw new Failure(503,"一時ファイルを作成できません");
        try{
            String actual=displayName(temp);
            if(actual==null||!actual.startsWith(".nasca-"+id))throw new IOException("一時ファイル名を確認できません");
            JSONObject p=new JSONObject().put("id",id).put("user",user).put("root",sourceRoot()).put("folder",folder).put("name",name).put("size",size).put("mime",mt).put("fingerprint",fingerprint).put("temp",temp.toString()).put("offset",0).put("done",false);
            save(p);return response(p);
        }catch(Exception e){try{DocumentsContract.deleteDocument(cr,temp);}catch(Exception ignored){}throw e;}
    }
    private String displayName(Uri u)throws Exception{
        try(Cursor c=cr.query(u,new String[]{Document.COLUMN_DISPLAY_NAME},null,null,null)){return c!=null&&c.moveToFirst()?c.getString(0):null;}
    }
    private Uri stage(JSONObject p)throws Exception{
        Folder f=getFolder(p.getString("folder"));Uri u=Uri.parse(p.getString("temp"));
        if(!Objects.equals(u.getAuthority(),tree.getAuthority())||!DocumentsContract.getDocumentId(u).startsWith(f.doc+"/"))throw new Failure(409,"一時ファイルの保存先が不正です");
        String name=displayName(u);if(name==null||!name.startsWith(".nasca-"+p.getString("id")))throw new Failure(409,"一時ファイルを確認できません");
        return u;
    }
    synchronized JSONObject status(String id,String user)throws Exception{return response(owned(id,user));}
    synchronized JSONObject chunk(String id,String user,long offset,byte[] data)throws Exception{
        temperature();JSONObject p=owned(id,user);if(p.optBoolean("done"))return response(p);
        long current=p.getLong("offset"),size=p.getLong("size");
        if(data.length>0&&data.length<=MAX_CHUNK&&offset>=0&&offset<current&&offset+data.length<=current)return response(p);
        if(data.length<=0||data.length>MAX_CHUNK||offset!=current||offset+data.length>size||p.has("finalName"))throw new Failure(409,"送信位置が一致しません。送信を再開してください");
        space(data.length);Uri u=stage(p);
        ParcelFileDescriptor fd=cr.openFileDescriptor(u,"rw");
        if(fd==null)throw new IOException("ファイルを開けません");
        try(ParcelFileDescriptor.AutoCloseOutputStream stream=new ParcelFileDescriptor.AutoCloseOutputStream(fd)){
            FileChannel ch=stream.getChannel();if(ch.size()<current)throw new IOException("一時ファイルのサイズが不正です");
            if(ch.size()>current)ch.truncate(current);ch.position(current);
            try{stream.write(data);stream.flush();ch.force(true);p.put("offset",current+data.length);save(p);}
            catch(Exception e){ch.truncate(current);ch.force(true);throw e;}
        }
        return response(p);
    }
    private static boolean ascii(byte[] b,int off,String value){
        if(off+value.length()>b.length)return false;for(int i=0;i<value.length();i++)if(b[off+i]!=(byte)value.charAt(i))return false;return true;
    }
    private static boolean format(byte[] h,String mt){
        if(h.length<12)return false;
        switch(mt){
            case "image/jpeg":return (h[0]&255)==255&&(h[1]&255)==216&&(h[2]&255)==255;
            case "image/png":return (h[0]&255)==137&&ascii(h,1,"PNG")&&(h[4]&255)==13&&(h[5]&255)==10&&(h[6]&255)==26&&(h[7]&255)==10;
            case "image/gif":return ascii(h,0,"GIF87a")||ascii(h,0,"GIF89a");
            case "image/webp":return ascii(h,0,"RIFF")&&ascii(h,8,"WEBP");
            case "image/heic":return ascii(h,4,"ftyp")&&(ascii(h,8,"heic")||ascii(h,8,"heix")||ascii(h,8,"hevc")||ascii(h,8,"hevx")||ascii(h,8,"mif1")||ascii(h,8,"msf1"));
            case "video/webm":return (h[0]&255)==0x1a&&(h[1]&255)==0x45&&(h[2]&255)==0xdf&&(h[3]&255)==0xa3;
            default:return ascii(h,4,"ftyp")||("video/quicktime".equals(mt)&&(ascii(h,4,"moov")||ascii(h,4,"mdat")||ascii(h,4,"wide")));
        }
    }
    private String digest(Uri u,long size,String mt)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        long count=0;byte[] b=new byte[65536];byte[] header=new byte[32];int h=0;int check=0;
        try(InputStream in=cr.openInputStream(u)){
            if(in==null)throw new IOException("ファイルを確認できません");
            int n;while((n=in.read(b))!=-1){if(n==0)continue;if(h<header.length){int k=Math.min(n,header.length-h);System.arraycopy(b,0,header,h,k);h+=k;}md.update(b,0,n);count+=n;if(count>size)throw new Failure(409,"ファイルサイズが一致しません");if(++check%128==0)temperature();}
        }
        if(count!=size||!format(Arrays.copyOf(header,h),mt))throw new Failure(415,"ファイルの形式またはサイズを確認できません");
        StringBuilder s=new StringBuilder();for(byte x:md.digest())s.append(String.format(Locale.US,"%02x",x&255));return s.toString();
    }
    private Map<String,Uri> children(Folder f)throws Exception{
        Map<String,Uri> m=new HashMap<>();
        Uri ch=DocumentsContract.buildChildDocumentsUriUsingTree(tree,f.doc);
        try(Cursor c=cr.query(ch,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME},null,null,null)){
            if(c==null)throw new IOException("保存先を確認できません");
            while(c.moveToNext()){String id=c.getString(0),name=c.getString(1);if(id!=null&&name!=null)m.put(name.toLowerCase(Locale.ROOT),DocumentsContract.buildDocumentUriUsingTree(tree,id));}
        }
        return m;
    }
    private String unique(String name,Map<String,Uri> children)throws Failure{
        if(!children.containsKey(name.toLowerCase(Locale.ROOT)))return name;
        int x=name.lastIndexOf('.');String base=name.substring(0,x),ext=name.substring(x);
        for(int i=2;i<10000;i++){String n=base+" ("+i+")"+ext;if(validName(n)&&!children.containsKey(n.toLowerCase(Locale.ROOT)))return n;}
        throw new Failure(409,"同名ファイルが多いため保存できません");
    }
    private JSONObject complete(JSONObject p,Uri u,String digest,String resultName)throws Exception{
        String doc=DocumentsContract.getDocumentId(u);
        String mediaId=AlbumService.hash(tree.getAuthority()+"/"+doc);
        JSONObject meta=new JSONObject().put("user",new NascaInvites(context).name(p.getString("user"))).put("sha256",digest).put("folder",p.getString("folder")).put("name",resultName);
        p.put("done",true).put("resultName",resultName).put("offset",p.getLong("size"));
        if(!prefs.edit().putString("uploadMeta:"+mediaId,meta.toString()).putString("upload:"+p.getString("id"),p.toString()).commit())throw new IOException("完了状態を保存できません");
        return response(p);
    }
    synchronized JSONObject finish(String id,String user)throws Exception{
        temperature();JSONObject p=owned(id,user);if(p.optBoolean("done"))return response(p);
        long size=p.getLong("size");if(p.getLong("offset")!=size)throw new Failure(409,"送信がまだ完了していません");
        Folder f=getFolder(p.getString("folder"));Map<String,Uri> list=children(f);
        String mt=p.getString("mime");
        if(p.has("finalName")){
            String name=p.getString("finalName"),sha=p.getString("sha256");
            Uri existing=list.get(name.toLowerCase(Locale.ROOT));
            Uri temp=Uri.parse(p.getString("temp"));boolean stageExists=false;
            try{String tn=displayName(temp);stageExists=tn!=null&&tn.startsWith(".nasca-"+id);}catch(Exception ignored){}
            if(existing!=null){
                if(stageExists)throw new Failure(409,"保存先に同名ファイルがあるため処理を中止しました");
                if(!sha.equals(digest(existing,size,mt)))throw new Failure(409,"保存済みファイルを確認できません");
                return complete(p,existing,sha,displayName(existing));
            }
            if(!stageExists)throw new Failure(409,"一時ファイルが見つかりません");
            Uri renamed=DocumentsContract.renameDocument(cr,stage(p),name);
            if(renamed==null)throw new Failure(503,"保存名を確定できません");
            return complete(p,renamed,sha,displayName(renamed));
        }
        Uri temp=stage(p);String sha=digest(temp,size,mt);
        if(!sha.equals(p.getString("fingerprint")))throw new Failure(409,"元ファイルとの照合に失敗しました。未完了の送信を破棄して再送してください");
        // Only deduplicate files previously received into this same folder.
        for(Map.Entry<String,Uri> entry:list.entrySet()){
            if(entry.getKey().startsWith("."))continue;
            Uri candidate=entry.getValue();String mid=AlbumService.hash(tree.getAuthority()+"/"+DocumentsContract.getDocumentId(candidate));
            String raw=prefs.getString("uploadMeta:"+mid,null);if(raw==null)continue;
            JSONObject m=new JSONObject(raw);if(!sha.equals(m.optString("sha256")))continue;
            try{if(!sha.equals(digest(candidate,size,mt)))continue;}catch(Exception ex){continue;}
            // Preserve original sender metadata, and remove only our own staging file.
            p.put("done",true).put("resultName",displayName(candidate));save(p);
            try{DocumentsContract.deleteDocument(cr,temp);}catch(Exception ignored){}
            return response(p);
        }
        String name=unique(p.getString("name"),list);
        p.put("finalName",name).put("sha256",sha);save(p);
        temperature();
        Uri renamed=DocumentsContract.renameDocument(cr,temp,name);
        if(renamed==null)throw new Failure(503,"保存名を確定できません");
        return complete(p,renamed,sha,displayName(renamed));
    }
    synchronized JSONObject discard(String id,String user)throws Exception{
        JSONObject p=owned(id,user);
        if(p.optBoolean("done")||p.has("finalName"))throw new Failure(409,"保存完了または確定処理中のデータは削除できません");
        Uri temp=stage(p);
        if(!DocumentsContract.deleteDocument(cr,temp))throw new Failure(503,"一時ファイルを破棄できません");
        prefs.edit().remove("upload:"+id).commit();return new JSONObject().put("ok",true);
    }
    String uploader(String mediaId){
        try{return new JSONObject(prefs.getString("uploadMeta:"+mediaId,"{}")).optString("user","");}catch(Exception e){return "";}
    }
}
