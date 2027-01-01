package jp.familyalbum.nas;

import android.content.*;
import android.net.*;
import android.os.*;
import android.util.Base64;
import org.json.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class NascaSecurity {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SharedPreferences prefs;
    private final Map<String,String> verified = new LinkedHashMap<>();
    private final Map<String,long[]> fails = new LinkedHashMap<>();
    NascaSecurity(Context c) { prefs = c.getSharedPreferences("album",0); }
    static String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        StringBuilder s = new StringBuilder();
        for(int i=0;i<14;i++) s.append(alphabet.charAt(RANDOM.nextInt(alphabet.length())));
        return s.toString();
    }
    synchronized JSONObject accounts() {
        try { return new JSONObject(prefs.getString("accounts","{}")); }
        catch(Exception e) { return new JSONObject(); }
    }
    static boolean validUser(String s) { return s != null && s.matches("[A-Za-z0-9_-]{1,24}"); }
    static boolean validPassword(String s) { return s != null && s.length()>=12 && s.length()<=64 && s.matches("[!-~]+") && !s.matches("(.)\\1{11,}"); }
    private static String b64(byte[] a) { return Base64.encodeToString(a,Base64.NO_WRAP); }
    private static byte[] un64(String s) { return Base64.decode(s,Base64.NO_WRAP); }
    private static byte[] derive(String s,byte[] salt) throws Exception {
        PBEKeySpec spec=new PBEKeySpec(s.toCharArray(),salt,120000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    synchronized void set(String user,String pass) throws Exception {
        if(!validUser(user)||!validPassword(pass)) throw new IllegalArgumentException("ユーザー名は英数字・_-、パスワードは半角12〜64文字");
        JSONObject a=accounts();
        if(!a.has(user)&&a.length()>=20) throw new IllegalArgumentException("登録上限は20人です");
        byte[] salt=new byte[16];RANDOM.nextBytes(salt);
        a.put(user,new JSONObject().put("salt",b64(salt)).put("hash",b64(derive(pass,salt))));
        if(!prefs.edit().putString("accounts",a.toString()).commit()) throw new IllegalStateException("設定保存に失敗");
        verified.clear();
    }
    synchronized void remove(String user) {
        if("family".equals(user))return;
        JSONObject a=accounts();a.remove(user);prefs.edit().putString("accounts",a.toString()).commit();verified.clear();
    }
    synchronized List<String> users() {
        List<String> list=new ArrayList<>();Iterator<String> it=accounts().keys();while(it.hasNext())list.add(it.next());Collections.sort(list);return list;
    }
    synchronized String auth(String peer,String header) {
        long now=System.currentTimeMillis();long[] fail=fails.get(peer);
        if(fail!=null&&now-fail[0]<60000&&fail[1]>=8)return null;
        if(fail!=null&&now-fail[0]>=60000){fails.remove(peer);fail=null;}
        try {
            if(header==null||header.length()>512||!header.startsWith("Basic "))throw new Exception();
            String key=AlbumService.hash(header);
            String cached=verified.get(key);if(cached!=null)return cached;
            String plain=new String(un64(header.substring(6)),StandardCharsets.UTF_8);
            int i=plain.indexOf(':');if(i<1)throw new Exception();
            String user=plain.substring(0,i),pass=plain.substring(i+1);
            if(!validUser(user)||!validPassword(pass))throw new Exception();
            JSONObject a=accounts().optJSONObject(user);if(a==null)throw new Exception();
            if(!MessageDigest.isEqual(derive(pass,un64(a.getString("salt"))),un64(a.getString("hash"))))throw new Exception();
            if(verified.size()>=64)verified.clear();verified.put(key,user);fails.remove(peer);return user;
        }catch(Exception e){
            if(fails.size()>=256&&!fails.containsKey(peer))fails.remove(fails.keySet().iterator().next());
            if(fail==null){fail=new long[]{now,0};fails.put(peer,fail);}fail[1]++;return null;
        }
    }
    static boolean tailAddress(InetAddress ip) {
        byte[] b=ip.getAddress();return b.length==4&&(b[0]&255)==100&&(b[1]&255)>=64&&(b[1]&255)<=127;
    }
    static String vpnAddress(Context c) {
        try {
            ConnectivityManager cm=c.getSystemService(ConnectivityManager.class);
            Network n=cm.getActiveNetwork();if(n==null)return "";
            NetworkCapabilities cap=cm.getNetworkCapabilities(n);
            if(cap==null||!cap.hasTransport(NetworkCapabilities.TRANSPORT_VPN))return "";
            LinkProperties lp=cm.getLinkProperties(n);if(lp==null)return "";
            for(LinkAddress la:lp.getLinkAddresses())if(tailAddress(la.getAddress()))return la.getAddress().getHostAddress();
        }catch(Exception ignored){}
        return "";
    }
    static boolean secureSocket(Context c,Socket s,String host) {
        String ip=vpnAddress(c);
        return !ip.isEmpty()&&tailAddress(s.getInetAddress())&&ip.equals(s.getLocalAddress().getHostAddress())&&(ip+":8788").equals(host);
    }
    static boolean hot(Context c) {
        try {
            PowerManager pm=c.getSystemService(PowerManager.class);
            if(Build.VERSION.SDK_INT>=29&&pm.getCurrentThermalStatus()>=PowerManager.THERMAL_STATUS_SEVERE)return true;
            Intent b=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            return b!=null&&b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)>=420;
        }catch(Exception e){return false;}
    }
    static String battery(Context c){
        Intent b=c.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(b==null)return "—";
        return b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)+"%  /  "+String.format(Locale.US,"%.1f°C",b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)/10.0);
    }
}
