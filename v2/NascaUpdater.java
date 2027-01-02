package jp.familyalbum.nas;

import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

public final class NascaUpdater {
    private static final String PIN="0c8844e15316accc9e834e14ec26963336d7619d3f2a91dbe895fff980a3a9c1";
    private static final String REPO="kentakuhiro4-cell/NASCA";
    private static final String API="https://api.github.com/repos/"+REPO+"/releases/latest";
    private static final long MAX_APK=32L*1024*1024;
    private static final int JOB=83101, NOTICE=83102, PERMISSION=81, INSTALL=82;
    private final MainActivity activity;
    private final Button button;
    private boolean busy=false;
    private static final String CHANNEL="nasca_updates";
    private static final String PREF="nasca_update";
    static SharedPreferences pref(Context c){return c.getSharedPreferences(PREF,0);}
    NascaUpdater(MainActivity a,Button b){activity=a;button=b;button.setOnClickListener(v->check(true));}
    static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    static PackageInfo current(Context c)throws Exception{return c.getPackageManager().getPackageInfo(c.getPackageName(),flags());}
    private static int flags(){return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.US,"%02x",x&255));return s.toString();}
    private static String signer(PackageInfo p)throws Exception{
        Signature[] sig=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
        if(sig==null||sig.length!=1)throw new IOException("署名を確認できません");
        return hex(MessageDigest.getInstance("SHA-256").digest(sig[0].toByteArray()));
    }
    static boolean trusted(Context c){try{return PIN.equals(signer(current(c)));}catch(Exception e){return false;}}
    static File apk(Context c){return new File(c.getFilesDir(),"nasca-update.apk");}
    private static final class Release {
        final long code,size;final String tag,sha,notes,url;
        Release(long c,long s,String t,String h,String n,String u){code=c;size=s;tag=t;sha=h;notes=n;url=u;}
    }
    private static boolean allowed(URL u){
        String host=u.getHost().toLowerCase(Locale.ROOT);
        return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&
            (host.equals("api.github.com")||host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com"));
    }
    private static HttpsURLConnection connect(String link)throws Exception{
        URL url=new URL(link);
        for(int i=0;i<5;i++){
            if(!allowed(url))throw new IOException("配信先を確認できません");
            HttpsURLConnection h=(HttpsURLConnection)url.openConnection();
            h.setInstanceFollowRedirects(false);h.setConnectTimeout(12000);h.setReadTimeout(20000);
            h.setRequestProperty("User-Agent","NASCA-Updater");h.setRequestProperty("Accept","application/json, application/octet-stream");
            int code=h.getResponseCode();
            if(code==301||code==302||code==303||code==307||code==308){String next=h.getHeaderField("Location");h.disconnect();if(next==null)throw new IOException("配信先が不明です");url=new URL(url,next);continue;}
            return h;
        }throw new IOException("配信先を取得できません");
    }
    private static JSONObject json(String url,boolean missingOk)throws Exception{
        HttpsURLConnection h=connect(url);
        try{
            int code=h.getResponseCode();if(code==404&&missingOk)return null;
            if(code!=200)throw new IOException("配信確認に失敗しました（HTTP "+code+"）");
            try(InputStream in=h.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>512*1024)throw new IOException("更新情報が大きすぎます");out.write(b,0,n);}
                return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
            }
        }finally{h.disconnect();}
    }
    private static Release latest(Context c)throws Exception{
        JSONObject r=json(API,true);if(r==null)return null;
        String tag=r.optString("tag_name");
        if(r.optBoolean("draft")||r.optBoolean("prerelease")||!tag.matches("v[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}"))throw new IOException("配信情報が不正です");
        String base="https://github.com/"+REPO+"/releases/download/"+tag+"/";
        JSONArray assets=r.getJSONArray("assets");boolean hasMeta=false,hasApk=false;
        for(int i=0;i<assets.length();i++){String n=assets.getJSONObject(i).optString("name");hasMeta|=n.equals("nasca-update.json");hasApk|=n.equals("NASCA.apk");}
        if(!hasMeta||!hasApk)throw new IOException("正式な更新ファイルがありません");
        JSONObject m=json(base+"nasca-update.json",false);
        long code=m.getLong("versionCode"),size=m.getLong("size");String sha=m.getString("sha256");
        if(!tag.equals("v"+m.getString("versionName"))||!c.getPackageName().equals(m.getString("packageName"))||!PIN.equals(m.getString("signerSha256"))||code<1||code>Integer.MAX_VALUE||size<1||size>MAX_APK||!sha.matches("[a-f0-9]{64}"))throw new IOException("更新情報が不正です");
        if(code<=version(current(c)))return null;
        String notes=r.optString("body","");if(notes.length()>1200)notes=notes.substring(0,1200)+"…";
        return new Release(code,size,tag,sha,notes,base+"NASCA.apk");
    }
    private static void download(Context c,Release r)throws Exception{
        File tmp=new File(c.getFilesDir(),"nasca-update.tmp.apk");File dest=apk(c);
        HttpsURLConnection h=connect(r.url);
        try{
            if(h.getResponseCode()!=200)throw new IOException("ダウンロードに失敗しました");
            if(c.getFilesDir().getUsableSpace()<r.size+16*1024*1024)throw new IOException("端末の空き容量が不足しています");
            MessageDigest digest=MessageDigest.getInstance("SHA-256");long total=0;
            try(InputStream in=h.getInputStream();FileOutputStream out=new FileOutputStream(tmp)){
                byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){total+=n;if(total>r.size)throw new IOException("ファイルサイズが不正です");out.write(b,0,n);digest.update(b,0,n);}out.getFD().sync();
            }
            if(total!=r.size||!r.sha.equals(hex(digest.digest())))throw new IOException("ファイル照合に失敗しました");
            PackageInfo p=c.getPackageManager().getPackageArchiveInfo(tmp.getAbsolutePath(),flags());
            if(p==null||!c.getPackageName().equals(p.packageName)||version(p)!=r.code||!r.tag.equals("v"+p.versionName)||!PIN.equals(signer(p))||!trusted(c))throw new IOException("アプリの署名・バージョンを確認できません");
            if(dest.exists()&&!dest.delete())throw new IOException("古い更新ファイルを削除できません");
            if(!tmp.renameTo(dest))throw new IOException("更新ファイルを保存できません");
            pref(c).edit().putLong("verifiedCode",r.code).putString("verifiedSha",r.sha).commit();
        }finally{h.disconnect();tmp.delete();}
    }
    static boolean pending(Context c){
        for(java.util.Map.Entry<String,?> e:c.getSharedPreferences("album",0).getAll().entrySet()){
            if(e.getKey().startsWith("upload:")&&e.getValue() instanceof String)try{if(!new JSONObject((String)e.getValue()).optBoolean("done"))return true;}catch(Exception ignored){return true;}
        }return false;
    }
    void start(){
        if(!trusted(activity)){button.setText("更新（試験版）");return;}
        schedule(activity);check(false);
    }
    private void check(boolean manual){
        if(!trusted(activity)){if(manual)message("このAPKは試験署名です。正式署名版を一度インストールすると、以後はこのボタンで更新できます。");return;}
        if(busy)return;
        if(!manual&&System.currentTimeMillis()-pref(activity).getLong("lastCheck",0)<24*60*60*1000L){
            if(pref(activity).getBoolean("available",false))button.setText("更新あり");return;
        }
        busy=true;if(manual)button.setText("確認中…");
        new Thread(()->{
            try{Release r=latest(activity);pref(activity).edit().putLong("lastCheck",System.currentTimeMillis()).putBoolean("available",r!=null).apply();
                activity.runOnUiThread(()->{busy=false;if(activity.isFinishing()||activity.isDestroyed())return;button.setText(r==null?"更新":"更新あり");
                    if(manual){if(r==null)message("最新版です。");else new AlertDialog.Builder(activity).setTitle("NASCA "+r.tag+" に更新").setMessage((r.notes.isEmpty()?"新しいバージョンがあります。":r.notes)+"\n\n写真・設定を保持して更新します。").setNegativeButton("あとで",null).setPositiveButton("アップデート",(d,w)->get(r)).show();}
                });
            }catch(Exception e){activity.runOnUiThread(()->{busy=false;button.setText("更新");if(manual)message("確認できませんでした。通信状態を確認してください。\n"+e.getMessage());});}
        },"nasca-check").start();
    }
    private void get(Release r){
        if(busy)return;if(pending(activity)){message("未完了の送信があります。送信を完了するか、不要な送信を破棄してから更新してください。");return;}
        if(NascaSecurity.hot(activity)){message("端末が高温です。冷めてから更新してください。");return;}
        busy=true;button.setText("取得中…");button.setEnabled(false);
        new Thread(()->{
            try{download(activity,r);activity.runOnUiThread(()->{busy=false;button.setEnabled(true);button.setText("更新あり");if(!activity.isFinishing()&&!activity.isDestroyed())install();});}
            catch(Exception e){activity.runOnUiThread(()->{busy=false;button.setEnabled(true);button.setText("更新あり");message(e.getMessage());});}
        },"nasca-download").start();
    }
    private void install(){
        if(!trusted(activity)||!apk(activity).isFile()||pref(activity).getLong("verifiedCode",0)<=safeVersion(activity)){message("更新ファイルを再取得してください。");return;}
        if(!activity.getPackageManager().canRequestPackageInstalls()){
            try{activity.startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+activity.getPackageName())),PERMISSION);}
            catch(Exception e){message("設定からNASCAによるアプリのインストールを許可してください。");}return;
        }
        if(NascaSecurity.hot(activity)||!AlbumService.pauseForUpdate(activity)){message("処理中・高温、または未完了の送信があります。少し待って再試行してください。");return;}
        boolean wasRunning=AlbumService.running;
        if(!pref(activity).edit().putBoolean("resumeServer",wasRunning).putLong("installFrom",safeVersion(activity)).commit()){
            AlbumService.updatePaused=false;message("更新状態を保存できません");return;
        }
        try{
            if(wasRunning)activity.stopService(new Intent(activity,AlbumService.class));
            Uri uri=Uri.parse("content://"+activity.getPackageName()+".update/NASCA.apk");
            Intent i=new Intent(Intent.ACTION_INSTALL_PACKAGE,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT,true);
            i.setClipData(ClipData.newRawUri("NASCA",uri));activity.startActivityForResult(i,INSTALL);
        }catch(Exception e){AlbumService.updatePaused=false;restore(activity);message("インストーラーを開けませんでした。");}
    }
    boolean result(int request){
        if(request==PERMISSION){if(activity.getPackageManager().canRequestPackageInstalls())install();else message("インストールの許可が必要です。");return true;}
        if(request==INSTALL){AlbumService.updatePaused=false;restore(activity);return true;}return false;
    }
    private static long safeVersion(Context c){try{return version(current(c));}catch(Exception e){return 0;}}
    static void restoreAfterReplacement(Context c){if(safeVersion(c)>pref(c).getLong("installFrom",Long.MAX_VALUE))restore(c);}
    static void restore(Context c){
        AlbumService.updatePaused=false;
        if(!pref(c).getBoolean("resumeServer",false))return;
        if(AlbumService.running){pref(c).edit().remove("resumeServer").apply();return;}
        if(NascaSecurity.vpnAddress(c).isEmpty())return;
        try{c.startForegroundService(new Intent(c,AlbumService.class));}catch(Exception ignored){}
    }
    private void message(String s){if(!activity.isFinishing()&&!activity.isDestroyed())new AlertDialog.Builder(activity).setMessage(s==null?"更新できませんでした":s).setPositiveButton("OK",null).show();}
    static void schedule(Context c){
        JobScheduler jobs=c.getSystemService(JobScheduler.class);
        if(jobs!=null&&jobs.getPendingJob(JOB)==null)jobs.schedule(new JobInfo.Builder(JOB,new ComponentName(c,Daily.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(24*60*60*1000L).setPersisted(true).build());
    }
    public static class Daily extends JobService {
        private volatile Thread worker;
        @Override public boolean onStartJob(JobParameters p){
            worker=new Thread(()->{try{if(trusted(this)){Release r=latest(this);if(!Thread.currentThread().isInterrupted()){
                pref(this).edit().putLong("lastCheck",System.currentTimeMillis()).putBoolean("available",r!=null).apply();
                if(r!=null&&pref(this).getLong("notified",0)!=r.code){
                    NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"NASCA アップデート",NotificationManager.IMPORTANCE_DEFAULT));
                    if(Build.VERSION.SDK_INT<33||checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED){
                        PendingIntent open=PendingIntent.getActivity(this,JOB,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                        nm.notify(NOTICE,new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle("NASCAの更新があります").setContentText(r.tag+"：アプリの更新ボタンを押してください").setContentIntent(open).setAutoCancel(true).build());
                        pref(this).edit().putLong("notified",r.code).apply();
                    }
                }
            }}}catch(Exception ignored){}finally{if(!Thread.currentThread().isInterrupted())jobFinished(p,false);}},"nasca-daily");worker.start();return true;
        }
        @Override public boolean onStopJob(JobParameters p){if(worker!=null)worker.interrupt();return true;}
    }
    public static class Replaced extends BroadcastReceiver {
        @Override public void onReceive(Context c,Intent i){if(Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())){pref(c).edit().remove("available").remove("lastCheck").apply();apk(c).delete();schedule(c);restoreAfterReplacement(c);}}
    }
    public static class ApkProvider extends ContentProvider {
        @Override public boolean onCreate(){return true;}
        private File file(Uri u)throws FileNotFoundException{
            if(!"/NASCA.apk".equals(u.getPath())||!trusted(getContext()))throw new FileNotFoundException();
            File f=apk(getContext());if(!f.isFile())throw new FileNotFoundException();return f;
        }
        @Override public ParcelFileDescriptor openFile(Uri u,String mode)throws FileNotFoundException{if(!"r".equals(mode))throw new FileNotFoundException();return ParcelFileDescriptor.open(file(u),ParcelFileDescriptor.MODE_READ_ONLY);}
        @Override public String getType(Uri u){return "application/vnd.android.package-archive";}
        @Override public Cursor query(Uri u,String[] projection,String s,String[] args,String sort){
            try{File f=file(u);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor m=new MatrixCursor(cols);Object[] v=new Object[cols.length];for(int i=0;i<cols.length;i++){if(OpenableColumns.DISPLAY_NAME.equals(cols[i]))v[i]="NASCA.apk";else if(OpenableColumns.SIZE.equals(cols[i]))v[i]=f.length();}m.addRow(v);return m;}catch(Exception e){return null;}
        }
        @Override public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException();}
        @Override public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException();}
        @Override public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
    }
}
