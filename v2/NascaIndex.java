package jp.familyalbum.nas;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.*;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import org.json.*;
import java.util.*;

/** Private metadata only. No originals or transcoded copies. Atomic snapshots and durable per-file checkpoints. */
final class NascaIndex extends SQLiteOpenHelper {
    NascaIndex(Context c){super(c,"nasca-index-v1.db",null,1);}
    @Override public void onCreate(SQLiteDatabase d){
        d.execSQL("CREATE TABLE meta(k TEXT PRIMARY KEY,date INTEGER,source TEXT,duration INTEGER)");
        d.execSQL("CREATE TABLE files(id TEXT PRIMARY KEY,k TEXT,name TEXT,mime TEXT,folder TEXT,uri TEXT,size INTEGER,modified INTEGER,uploader TEXT,date INTEGER,source TEXT,duration INTEGER)");
        d.execSQL("CREATE TABLE state(k TEXT PRIMARY KEY,value TEXT)");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int old,int next){throw new IllegalStateException("Unsupported index version");}
    static String key(AlbumService.Media m){return m.id+":"+m.size+":"+m.modified;}
    static String scope(Set<String> roots){return AlbumService.hash(new TreeSet<>(roots).toString());}
    static boolean available(Context c,Set<String> roots){
        try{for(String raw:roots){Uri tree=Uri.parse(raw);boolean grant=false;
            for(UriPermission p:c.getContentResolver().getPersistedUriPermissions())if(p.isReadPermission()&&tree.equals(p.getUri())){grant=true;break;}
            if(!grant)return false;
            Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
            try(Cursor q=c.getContentResolver().query(doc,new String[]{Document.COLUMN_DOCUMENT_ID},null,null,null)){if(q==null||!q.moveToFirst())return false;}
        }return true;}catch(Exception e){return false;}
    }
    static class Snapshot {final List<AlbumService.Media> list;final Set<String> folders;Snapshot(List<AlbumService.Media> l,Set<String> f){list=l;folders=f;}}
    private String state(SQLiteDatabase d,String k){try(Cursor c=d.query("state",new String[]{"value"},"k=?",new String[]{k},null,null,null)){return c.moveToFirst()?c.getString(0):"";}}
    Snapshot restore(Context c,Set<String> roots)throws Exception{
        SQLiteDatabase d=getReadableDatabase();if(!scope(roots).equals(state(d,"scope"))||!available(c,roots))return null;
        Set<String> folders=new TreeSet<>();JSONArray a=new JSONArray(state(d,"folders"));for(int i=0;i<a.length();i++)folders.add(a.getString(i));
        ArrayList<AlbumService.Media> list=new ArrayList<>();
        try(Cursor q=d.rawQuery("SELECT f.id,f.name,f.mime,f.folder,f.uri,f.size,f.modified,f.uploader,COALESCE(m.date,f.date),COALESCE(m.source,f.source),COALESCE(m.duration,f.duration) FROM files f LEFT JOIN meta m ON m.k=f.k",null)){
            while(q.moveToNext()){
                AlbumService.Media x=new AlbumService.Media();x.id=q.getString(0);x.name=q.getString(1);x.mime=q.getString(2);x.folder=q.getString(3);x.uri=Uri.parse(q.getString(4));x.size=q.getLong(5);x.modified=q.getLong(6);x.uploader=q.getString(7);x.date=q.getLong(8);x.dateSource=q.getString(9);x.duration=q.getLong(10);x.video=x.mime.startsWith("video/");
                boolean permitted=false;for(String raw:roots){Uri root=Uri.parse(raw);if(Objects.equals(root.getAuthority(),x.uri.getAuthority())&&DocumentsContract.getTreeDocumentId(root).equals(DocumentsContract.getTreeDocumentId(x.uri))){permitted=true;break;}}
                if(!permitted||!x.id.equals(AlbumService.hash(x.uri.getAuthority()+"/"+DocumentsContract.getDocumentId(x.uri))))return null;
                list.add(x);
            }
        }return new Snapshot(list,folders);
    }
    boolean apply(AlbumService.Media x,JSONObject legacy)throws Exception{
        try(Cursor q=getReadableDatabase().query("meta",new String[]{"date","source","duration"},"k=?",new String[]{key(x)},null,null,null)){
            if(q.moveToFirst()){x.date=q.getLong(0);x.dateSource=q.getString(1);x.duration=q.getLong(2);return true;}
        }
        JSONObject old=legacy.optJSONObject(key(x));if(old==null)return false;
        x.date=old.optLong("date",x.modified);x.dateSource=old.optString("source","更新日");x.duration=old.optLong("duration",0);return true;
    }
    private void putState(SQLiteDatabase d,String k,String val){ContentValues v=new ContentValues();v.put("k",k);v.put("value",val);d.insertWithOnConflict("state",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    private void remember(SQLiteDatabase d,AlbumService.Media x){ContentValues v=new ContentValues();v.put("k",key(x));v.put("date",x.date);v.put("source",x.dateSource);v.put("duration",x.duration);d.insertWithOnConflict("meta",null,v,SQLiteDatabase.CONFLICT_REPLACE);}
    void remember(AlbumService.Media x){remember(getWritableDatabase(),x);}
    void replace(Set<String> roots,List<AlbumService.Media> list,Set<String> folders,Set<String> known)throws Exception{
        SQLiteDatabase d=getWritableDatabase();d.beginTransaction();
        try{
            d.delete("files",null,null);
            for(AlbumService.Media x:list){ContentValues v=new ContentValues();v.put("id",x.id);v.put("k",key(x));v.put("name",x.name);v.put("mime",x.mime);v.put("folder",x.folder);v.put("uri",x.uri.toString());v.put("size",x.size);v.put("modified",x.modified);v.put("uploader",x.uploader);v.put("date",x.date);v.put("source",x.dateSource);v.put("duration",x.duration);d.insertOrThrow("files",null,v);
                if(known.contains(x.id))remember(d,x);
            }
            putState(d,"scope",scope(roots));putState(d,"folders",new JSONArray(folders).toString());
            d.execSQL("DELETE FROM meta WHERE k NOT IN (SELECT k FROM files)");d.setTransactionSuccessful();
        }finally{d.endTransaction();}
    }
}
