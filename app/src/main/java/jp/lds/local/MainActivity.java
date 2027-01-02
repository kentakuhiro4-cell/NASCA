package jp.lds.local;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.text.DateFormat;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    static final int INK=0xff172924,GREEN=0xff155d49,BG=0xfff4f7f5,GRAY=0xff66746f,WHITE=Color.WHITE;
    SharedPreferences p;LinearLayout content;TextView stats,last,history,autoLabel;Switch auto,move,existing;Button run;boolean updating=false,manual=false;
    AtomicBoolean cancel=new AtomicBoolean(false);Handler handler=new Handler(Looper.getMainLooper());
    Runnable tick=new Runnable(){public void run(){refresh();handler.postDelayed(this,2000);}};
    @Override public void onCreate(Bundle b){super.onCreate(b);p=Engine.prefs(this);getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);draw();if(p.getBoolean("auto",false)){android.app.job.JobScheduler j=getSystemService(android.app.job.JobScheduler.class);if(j.getPendingJob(MoveJob.JOB)==null)MoveJob.schedule(this,true);}}
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(tick);handler.post(tick);}
    @Override protected void onPause(){handler.removeCallbacks(tick);super.onPause();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout col(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private TextView text(String t,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(t);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(null,Typeface.BOLD);return v;}
    private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout card(){LinearLayout l=col();l.setPadding(dp(16),dp(14),dp(16),dp(14));l.setBackground(bg(WHITE,14));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(12);content.addView(l,lp);return l;}
    private void note(LinearLayout l,String s){TextView v=text(s,13,GRAY,false);v.setPadding(0,dp(4),0,dp(8));l.addView(v);}
    private Button btn(LinearLayout l,String label,boolean primary,Runnable f){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(15);b.setTextColor(primary?WHITE:GREEN);b.setBackground(bg(primary?GREEN:0xffe8f2ed,8));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(46));lp.topMargin=dp(8);l.addView(b,lp);b.setOnClickListener(v->f.run());return b;}
    private void title(LinearLayout l,String s){l.addView(text(s,16,INK,true));}
    private String label(String k){String v=p.getString(k,"");if(v.isEmpty())return "未設定";try{return Engine.rootId(Uri.parse(v)).replace("primary:","内部ストレージ / ");}catch(Exception e){return "未設定";}}
    private void changed(SharedPreferences.Editor e){e.putLong("generation",p.getLong("generation",0)+1).commit();}
    private void draw(){
        updating=true;ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(BG);content=col();content.setPadding(dp(18),dp(18),dp(18),dp(22));sc.addView(content);setContentView(sc);
        TextView logo=text("LDS",34,GREEN,true);content.addView(logo);note(content,"LINE データシェアリング  /  v0.1.0");
        LinearLayout top=card();autoLabel=text("自動処理 OFF",21,INK,true);top.addView(autoLabel);
        auto=new Switch(this);auto.setText("自動処理を有効にする");auto.setTextColor(INK);auto.setChecked(p.getBoolean("auto",false));top.addView(auto);
        note(top,"約15分間隔で確認（Androidの省電力設定により遅れる場合があります）。");
        stats=text("",19,GREEN,true);top.addView(stats);last=text("",12,GRAY,false);top.addView(last);
        run=btn(top,"今すぐ確認する",true,()->startManual());
        LinearLayout cfg=card();title(cfg,"保存フォルダ");note(cfg,"① 内部ストレージの LINE 保存フォルダ");cfg.addView(text(label("source"),14,INK,false));btn(cfg,"移動元を選択",false,()->pick(false));
        note(cfg,"② microSDカード内の保存先フォルダ");cfg.addView(text(label("destination"),14,INK,false));btn(cfg,"SDカードの保存先を選択",false,()->pick(true));
        LinearLayout mode=card();title(mode,"処理方法");move=new Switch(this);move.setText("移動（元ファイルを削除）");move.setTextColor(INK);move.setChecked(p.getBoolean("move",false));mode.addView(move);
        note(mode,"OFF＝コピー。移動はSDカードに同じ内容が保存されたことを確認してから実行します。初回はコピーでお試しください。");
        existing=new Switch(this);existing.setText("既存の写真・動画も対象にする");existing.setTextColor(INK);existing.setChecked(p.getBoolean("existing",false));mode.addView(existing);
        note(mode,"OFF＝移動元設定以降の保存ファイルのみ。保存から2分以内・日時不明のファイル、サブフォルダは対象外。");
        LinearLayout log=card();title(log,"処理履歴（最近40件）");history=text("",12,GRAY,false);log.addView(history);note(content,"写真・動画は端末内だけで処理します。LINE公式アプリではありません。");
        auto.setOnCheckedChangeListener((v,on)->{if(updating)return;if(on&&!Engine.configured(this)){setChecked(auto,false);toast("先に2つのフォルダを選んでください");return;}changed(p.edit().putBoolean("auto",on));MoveJob.schedule(this,on);if(on){if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},19);startManual();}refresh();});
        move.setOnCheckedChangeListener((v,on)->{if(updating)return;if(!on){changed(p.edit().putBoolean("move",false));return;}setChecked(move,false);
            new AlertDialog.Builder(this).setTitle("移動を有効にしますか？").setMessage("SDカードにコピーし、内容を照合した後に内部ストレージの元ファイルを削除します。SDカードの故障に備え、別途バックアップをおすすめします。").setNegativeButton("戻る",null).setPositiveButton("移動を有効にする",(d,w)->{
                String s=p.getString("source","");if(s.isEmpty()||!Engine.hasGrant(this,Uri.parse(s),true)){toast("移動元に書き込み許可が必要です");return;}changed(p.edit().putBoolean("move",true));setChecked(move,true);
            }).show();});
        existing.setOnCheckedChangeListener((v,on)->{if(updating)return;changed(p.edit().putBoolean("existing",on));});
        updating=false;refresh();
    }
    private void setChecked(Switch s,boolean b){updating=true;s.setChecked(b);updating=false;}
    private void pick(boolean dest){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        startActivityForResult(i,dest?12:11);
    }
    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);if((req!=11&&req!=12)||res!=RESULT_OK||data==null||data.getData()==null)return;
        Uri u=data.getData();boolean dest=req==12;
        try{
            if(!Engine.validTree(this,u,dest))throw new Exception(dest?"microSDカード内のフォルダを選んでください":"内部ストレージ内のLINE保存フォルダを選んでください");
            int flags=data.getFlags()&(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            if((flags&Intent.FLAG_GRANT_READ_URI_PERMISSION)==0||(dest&&(flags&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0))throw new Exception("必要なフォルダ権限がありません");
            getContentResolver().takePersistableUriPermission(u,flags);
            String key=dest?"destination":"source",previous=p.getString(key,"");
            SharedPreferences.Editor e=p.edit().putString(key,u.toString()).putBoolean("auto",false);
            if(!dest&&!u.toString().equals(previous))e.putLong("cutoff",System.currentTimeMillis());
            if(!dest&&(flags&Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==0)e.putBoolean("move",false);
            changed(e);MoveJob.schedule(this,false);draw();toast("設定しました。自動処理は必要に応じてONにしてください。");
        }catch(Exception e){toast(e.getMessage()==null?"フォルダを選択できませんでした":e.getMessage());}
    }
    private void startManual(){
        if(manual)return;if(!Engine.configured(this)){toast("先にフォルダを設定してください");return;}
        manual=true;AtomicBoolean token=new AtomicBoolean(false);cancel=token;refresh();
        new Thread(()->{Engine.Result r=Engine.run(this,token);runOnUiThread(()->{manual=false;if(!isDestroyed()){refresh();toast(r.message);}});},"lds-manual").start();
    }
    private String fmt(long n){return n>=1024L*1024*1024?String.format(Locale.JAPAN,"%.2f GB",n/(1024.0*1024*1024)):String.format(Locale.JAPAN,"%.1f MB",n/(1024.0*1024));}
    private void refresh(){if(stats==null)return;boolean busy=Engine.LOCK.isLocked()||manual;autoLabel.setText(p.getBoolean("auto",false)?"自動処理 ON":"自動処理 OFF");stats.setText("累計 "+p.getLong("count",0)+" 件  /  "+fmt(p.getLong("bytes",0)));long t=p.getLong("last",0);last.setText(t==0?"まだ処理していません":DateFormat.getDateTimeInstance().format(new Date(t))+"\n"+p.getString("result",""));run.setEnabled(!busy);run.setText(busy?"処理中…":"今すぐ確認する");
        try{JSONArray a=new JSONArray(p.getString("history","[]"));StringBuilder s=new StringBuilder();for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);s.append(DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(j.getLong("time")))).append("\n").append(j.getString("message")).append("\n\n");}history.setText(a.length()==0?"履歴はありません":s.toString().trim());}catch(Exception ignored){}
    }
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
