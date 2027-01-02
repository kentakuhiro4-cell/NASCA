package jp.familyalbum.nas;

import android.content.*;
import org.json.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Private, revocable browser credentials; all changes serialized across Activity and Service. */
final class NascaInvites {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final Object LOCK=new Object();
    private static final long INVITE_TTL=600000L, SESSION_TTL=365L*24*60*60*1000;
    static final String COOKIE="nasca_session";
    private final SharedPreferences prefs;
    NascaInvites(Context c){prefs=c.getSharedPreferences("nasca_devices",0);}
    static String random(int size){byte[] b=new byte[size];RANDOM.nextBytes(b);StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.US,"%02x",x&255));return s.toString();}
    static boolean validToken(String s){return s!=null&&s.matches("[a-f0-9]{64}");}
    private static boolean equal(String a,String b){return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII),b.getBytes(StandardCharsets.US_ASCII));}
    private JSONObject devices(){try{return new JSONObject(prefs.getString("devices","{}"));}catch(Exception e){return new JSONObject();}}
    static class Member {final String id,name;final boolean expired;Member(String i,String n,boolean e){id=i;name=n;expired=e;}}
    List<Member> members(){synchronized(LOCK){JSONObject d=devices();List<Member> out=new ArrayList<>();Iterator<String> it=d.keys();long now=System.currentTimeMillis();while(it.hasNext()){String id=it.next();JSONObject x=d.optJSONObject(id);if(x!=null)out.add(new Member(id,x.optString("name",id),x.optLong("expires")<=now));}out.sort(Comparator.comparing(x->x.name));return out;}}
    String issue()throws Exception{synchronized(LOCK){String token=random(32);long now=System.currentTimeMillis();if(!prefs.edit().putString("inviteHash",AlbumService.hash(token)).putLong("inviteIssued",now).putLong("inviteExpiry",now+INVITE_TTL).commit())throw new Exception("招待を保存できません");return token;}}
    void cancel(String token){synchronized(LOCK){if(validToken(token)&&equal(AlbumService.hash(token),prefs.getString("inviteHash","")))prefs.edit().remove("inviteHash").remove("inviteIssued").remove("inviteExpiry").commit();}}
    boolean revoke(String id){synchronized(LOCK){JSONObject d=devices();if(!d.has(id))return false;d.remove(id);return prefs.edit().putString("devices",d.toString()).commit();}}
    static boolean validName(String name){
        if(name==null||!name.equals(name.trim())||name.isEmpty()||name.codePointCount(0,name.length())>24||name.getBytes(StandardCharsets.UTF_8).length>100)return false;
        for(int i=0;i<name.length();){int cp=name.codePointAt(i);if(Character.isISOControl(cp)||Character.getType(cp)==Character.FORMAT||Character.getType(cp)==Character.SURROGATE)return false;i+=Character.charCount(cp);}return true;
    }
    static class Joined {final String token;Joined(String t){token=t;}}
    Joined redeem(String token,String name,String peer)throws Exception{synchronized(LOCK){
        long now=System.currentTimeMillis(),issued=prefs.getLong("inviteIssued",0),expiry=prefs.getLong("inviteExpiry",0);
        if(!validToken(token)||issued<=0||now<issued||now>=expiry||!equal(AlbumService.hash(token),prefs.getString("inviteHash","")))throw new NascaTransfer.Failure(403,"招待の期限切れ、または使用済みです。新しいQRコードを読み取ってください。");
        if(!validName(name))throw new NascaTransfer.Failure(400,"名前は1〜24文字で入力してください。");
        JSONObject d=devices();if(d.length()>=40)throw new NascaTransfer.Failure(409,"登録上限です。ホストで不要な端末を解除してください。");
        String id="d_"+random(12),session=random(32);
        d.put(id,new JSONObject().put("name",name).put("hash",AlbumService.hash(session)).put("peer",peer).put("created",now).put("expires",now+SESSION_TTL));
        if(!prefs.edit().putString("devices",d.toString()).remove("inviteHash").remove("inviteIssued").remove("inviteExpiry").commit())throw new NascaTransfer.Failure(503,"登録を保存できませんでした。");
        return new Joined(session);
    }}
    String auth(String cookie,String peer){if(cookie==null||cookie.length()>4096)return null;String token=null;
        for(String part:cookie.split(";")){String p=part.trim();if(p.startsWith(COOKIE+"=")){if(token!=null)return null;token=p.substring(COOKIE.length()+1);}}
        if(!validToken(token))return null;String hash=AlbumService.hash(token);long now=System.currentTimeMillis();
        synchronized(LOCK){JSONObject d=devices();Iterator<String> it=d.keys();while(it.hasNext()){String id=it.next();JSONObject x=d.optJSONObject(id);if(x!=null&&x.optLong("created")<=now&&x.optLong("expires")>now&&peer.equals(x.optString("peer"))&&equal(hash,x.optString("hash")))return id;}return null;}
    }
    String name(String id){synchronized(LOCK){JSONObject x=devices().optJSONObject(id);return x==null?id:x.optString("name",id);}}
    boolean hasSessionCookie(String cookie){return cookie!=null&&cookie.contains(COOKIE+"=");}
}
