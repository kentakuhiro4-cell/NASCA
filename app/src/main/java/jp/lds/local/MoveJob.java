package jp.lds.local;
import android.Manifest;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Build;
import java.util.concurrent.atomic.AtomicBoolean;

public class MoveJob extends JobService {
    static final int JOB=17301;private AtomicBoolean cancel;
    static void schedule(Context c,boolean enabled){
        JobScheduler js=c.getSystemService(JobScheduler.class);
        if(!enabled){js.cancel(JOB);return;}
        js.schedule(new JobInfo.Builder(JOB,new ComponentName(c,MoveJob.class)).setPeriodic(15*60*1000L).setRequiresBatteryNotLow(true).setPersisted(true).build());
    }
    @Override public boolean onStartJob(JobParameters p){
        if(!Engine.prefs(this).getBoolean("auto",false))return false;
        AtomicBoolean token=new AtomicBoolean(false);cancel=token;
        new Thread(()->{Engine.Result r=Engine.run(this,token);if(!token.get()){
            if(r.failed>0)notifyError(this,r.message);jobFinished(p,false);
        }},"lds-auto").start();return true;
    }
    @Override public boolean onStopJob(JobParameters p){if(cancel!=null)cancel.set(true);return true;}
    static void notifyError(Context c,String msg){
        if(Build.VERSION.SDK_INT>=33&&c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)return;
        NotificationManager nm=c.getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("lds_errors","LDS 処理エラー",NotificationManager.IMPORTANCE_DEFAULT));
        PendingIntent open=PendingIntent.getActivity(c,1,new Intent(c,MainActivity.class),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(17302,new Notification.Builder(c,"lds_errors").setSmallIcon(android.R.drawable.stat_notify_error).setContentTitle("LDS：確認が必要です").setContentText(msg).setContentIntent(open).setAutoCancel(true).build());
    }
}
