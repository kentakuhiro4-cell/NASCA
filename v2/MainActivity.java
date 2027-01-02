package jp.familyalbum.nas;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;

public class MainActivity extends Activity {
    private static final int INK=0xff182524, ACCENT=0xff17685c, MUTED=0xff657370, LINE=0xffe2e8e5, BG=0xfffafbf9;
    private SharedPreferences prefs;
    private NascaSecurity security;
    private LinearLayout root, content, nav, folderRows;
    private TextView status, address, battery, writeLabel, userList;
    private Button toggle; private NascaUpdater updater;
    private ImageView qr;
    private String lastQr="";
    private int tab=0;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){updateLive();handler.postDelayed(this,3000);}};
    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        prefs=getSharedPreferences("album",0);security=new NascaSecurity(this);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(0xfffafbf9);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        root=column();root.setBackgroundColor(BG);
        TextView title=text("NASCA",24,INK,true);title.setPadding(dp(20),dp(10),dp(20),dp(10));LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.addView(title,new LinearLayout.LayoutParams(0,dp(52),1));Button update=button("更新",false,()->{});LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(dp(116),dp(42));up.rightMargin=dp(12);top.addView(update,up);root.addView(top);updater=new NascaUpdater(this,update);
        line(root);
        content=column();content.setPadding(dp(18),dp(12),dp(18),dp(8));root.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        line(root);nav=new LinearLayout(this);nav.setOrientation(0);root.addView(nav,new LinearLayout.LayoutParams(-1,dp(58)));setContentView(root);
        if(state!=null)tab=state.getInt("tab",0);showTab(tab);NascaUpdater.restoreAfterReplacement(this);
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putInt("tab",tab);super.onSaveInstanceState(out);}
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(tick);handler.post(tick);if(updater!=null)updater.start();}
    @Override protected void onPause(){handler.removeCallbacks(tick);super.onPause();}
    private void showTab(int n){
        tab=n;content.removeAllViews();nav.removeAllViews();status=null;address=null;battery=null;qr=null;toggle=null;lastQr="";
        String[] names={"フォルダ","サーバー","設定"};
        String[] icons={"▤","◉","⚙"};
        for(int i=0;i<3;i++){
            final int k=i;LinearLayout item=column();item.setGravity(Gravity.CENTER);
            TextView icon=text(icons[i],21,i==n?ACCENT:MUTED,true);icon.setGravity(Gravity.CENTER);item.addView(icon);
            TextView label=text(names[i],12,i==n?ACCENT:MUTED,i==n);label.setGravity(Gravity.CENTER);item.addView(label);
            if(i==n)item.setBackgroundColor(0xffe7f1ed);
            item.setContentDescription(names[i]);item.setClickable(true);item.setOnClickListener(v->showTab(k));
            nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));
        }
        if(n==0)foldersTab();else if(n==1)serverTab();else settingsTab();
        updateLive();
    }
    private void foldersTab(){
        section("読み取り専用の共有フォルダ");
        note("昔の写真・動画は変更しません。");
        ScrollView list=new ScrollView(this);folderRows=column();list.addView(folderRows);content.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        Set<String> rs=roots();
        if(rs.isEmpty())folderRows.addView(text("フォルダが未登録です",15,MUTED,false));
        for(String s:rs){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView t=text(label(s),14,INK,false);t.setMaxLines(2);row.addView(t,new LinearLayout.LayoutParams(0,dp(48),1));
            Button b=button("解除",false,()->removeRoot(s));row.addView(b,new LinearLayout.LayoutParams(dp(78),dp(44)));folderRows.addView(row);line(folderRows);
        }
        addButton("＋ 共有フォルダを追加",false,()->pick(false));
        line(content);section("NASCAの受信先");
        writeLabel=text(prefs.getString("writeRoot","").isEmpty()?"未指定":label(prefs.getString("writeRoot","")),15,INK,false);writeLabel.setMaxLines(2);content.addView(writeLabel);
        note("microSDに NASCA フォルダを作成して選択。既存の共有範囲と重ねないでください。");
        addButton("受信先を選択",true,()->pick(true));
        if(!prefs.getString("writeRoot","").isEmpty())addButton("受信先の指定を解除",false,()->{
            if(!idle())return;
            new AlertDialog.Builder(this).setMessage("指定だけ解除します。SDカードのデータは削除しません。").setNegativeButton("戻る",null).setPositiveButton("解除",(d,w)->{
                releaseGrant(prefs.getString("writeRoot",""),true);prefs.edit().remove("writeRoot").apply();showTab(0);
            }).show();
        });
    }
    private void serverTab(){
        status=text("停止中",22,INK,true);content.addView(status);
        toggle=button("起動",true,()->{
            if(AlbumService.running){stopService(new Intent(this,AlbumService.class));return;}
            if(roots().isEmpty()&&prefs.getString("writeRoot","").isEmpty()){toast("共有フォルダを先に選択してください");return;}
            if(!security.users().contains("family")){toast("設定でパスワードを登録してください");showTab(2);return;}
            if(NascaSecurity.vpnAddress(this).isEmpty()){toast("Tailscaleを接続してから起動してください");return;}
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);
            startForegroundService(new Intent(this,AlbumService.class));
        });content.addView(toggle,new LinearLayout.LayoutParams(-1,dp(48)));
        note("自宅・外出先ともTailscaleの接続が必要です。");
        qr=new ImageView(this);qr.setScaleType(ImageView.ScaleType.FIT_CENTER);qr.setContentDescription("接続用QRコード");
        content.addView(qr,new LinearLayout.LayoutParams(-1,0,1));
        address=text("",14,INK,false);address.setGravity(Gravity.CENTER);address.setTextIsSelectable(true);content.addView(address);
        battery=text("",13,MUTED,false);battery.setGravity(Gravity.CENTER);content.addView(battery);
        Switch stable=new Switch(this);stable.setText("安定接続モード");stable.setTextColor(INK);stable.setChecked(prefs.getBoolean("stable",false));stable.setOnCheckedChangeListener((view,on)->{prefs.edit().putBoolean("stable",on).apply();if(AlbumService.running)toast("次回起動から反映されます");});content.addView(stable,new LinearLayout.LayoutParams(-1,dp(48)));
        note("通常は省電力待機。高温時は新しい画像処理・送信を一時停止。");
    }
    private void settingsTab(){
        section("家族アカウント");
        note("ユーザー名ごとに送信者を記録します。パスワードは半角12文字以上。");
        addButton(security.users().contains("family")?"family のパスワード変更":"family の初期パスワード設定",true,()->account("family"));
        addButton("家族アカウントを追加・変更",false,()->account(null));
        userList=text(security.users().isEmpty()?"登録なし":String.join("  /  ",security.users()),14,MUTED,false);userList.setMaxLines(3);content.addView(userList);
        addButton("家族アカウントを解除",false,()->{
            if(!idle())return;List<String> list=security.users();list.remove("family");if(list.isEmpty()){toast("解除できるアカウントがありません");return;}
            String[] a=list.toArray(new String[0]);new AlertDialog.Builder(this).setTitle("解除するユーザー").setItems(a,(d,i)->{
                new AlertDialog.Builder(this).setMessage(a[i]+" のログインを無効にします。写真は消えません。").setNegativeButton("戻る",null).setPositiveButton("解除",(x,y)->{security.remove(a[i]);showTab(2);}).show();
            }).show();
        });
        line(content);section("端末設定");
        addButton("バッテリー最適化設定",false,()->{try{startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception e){toast("端末設定から変更してください");}});
        note("異常発熱・電池の膨張がある場合は使用を停止してください。");
        TextView ver=text("NASCA  /  0.3.1",12,MUTED,false);ver.setGravity(Gravity.BOTTOM);content.addView(ver,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void account(String fixed){
        if(!idle())return;
        LinearLayout p=column();p.setPadding(dp(20),0,dp(20),0);
        EditText user=new EditText(this);user.setSingleLine();user.setHint("ユーザー名（例：hiro）");if(fixed!=null){user.setText(fixed);user.setEnabled(false);}p.addView(user);
        EditText pass=new EditText(this);pass.setSingleLine();pass.setHint("半角12〜64文字");pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);p.addView(pass);
        EditText confirm=new EditText(this);confirm.setSingleLine();confirm.setHint("確認用パスワード");confirm.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);p.addView(confirm);
        Button random=button("ランダムに作成",false,()->{String s=NascaSecurity.randomPassword();pass.setText(s);confirm.setText(s);pass.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);});p.addView(random);
        AlertDialog d=new AlertDialog.Builder(this).setTitle("アカウント設定").setView(p).setNegativeButton("戻る",null).setPositiveButton("保存",null).create();
        d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{
            String u=user.getText().toString().trim(),s=pass.getText().toString();
            if(fixed==null&&"family".equals(u)){user.setError("family は専用ボタンで設定");return;}
            if(!s.equals(confirm.getText().toString())){confirm.setError("一致していません");return;}
            if(!NascaSecurity.validUser(u)){user.setError("英数字・_-、1〜24文字");return;}
            if(!NascaSecurity.validPassword(s)){pass.setError("半角12〜64文字");return;}
            try{security.set(u,s);d.dismiss();showTab(2);toast("保存しました");}catch(Exception e){toast("保存に失敗しました");}
        }));d.show();
    }
    private void pick(boolean write){
        if(!idle())return;
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION|(write?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0));
        startActivityForResult(i,write?20:10);
    }
    static boolean overlap(Uri a,Uri b){
        if(!Objects.equals(a.getAuthority(),b.getAuthority()))return false;
        String x=DocumentsContract.getTreeDocumentId(a).toLowerCase(Locale.ROOT),y=DocumentsContract.getTreeDocumentId(b).toLowerCase(Locale.ROOT);
        return x.equals(y)||y.startsWith(x.endsWith(":")?x:x+"/")||x.startsWith(y.endsWith(":")?y:y+"/");
    }
    @Override protected void onActivityResult(int req,int res,Intent data){
        super.onActivityResult(req,res,data);if(updater!=null&&updater.result(req))return;if((req!=10&&req!=20)||res!=RESULT_OK||data==null||data.getData()==null)return;
        Uri u=data.getData();boolean write=req==20;
        try{
            String selected=DocumentsContract.getTreeDocumentId(u);
            if(write){
                if(!"com.android.externalstorage.documents".equals(u.getAuthority())||!selected.toUpperCase(Locale.ROOT).endsWith(":NASCA")&&!selected.toUpperCase(Locale.ROOT).endsWith("/NASCA"))throw new IllegalArgumentException("端末またはSDカードの NASCA フォルダを選択してください");
                for(String s:roots())if(overlap(u,Uri.parse(s)))throw new IllegalArgumentException("既存の共有フォルダと受信先が重なっています");
            }else{
                String w=prefs.getString("writeRoot","");if(!w.isEmpty()&&overlap(u,Uri.parse(w)))throw new IllegalArgumentException("受信先と共有範囲が重なっています");
                for(String s:roots())if(overlap(u,Uri.parse(s)))throw new IllegalArgumentException("すでに登録済みか、共有範囲が重なっています");
            }
            int flags=Intent.FLAG_GRANT_READ_URI_PERMISSION|(write?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0);
            if((data.getFlags()&flags)!=flags)throw new IllegalArgumentException("必要な権限がありません");
            getContentResolver().takePersistableUriPermission(u,flags);
            if(write){
                String old=prefs.getString("writeRoot","");if(!old.isEmpty()&&!old.equals(u.toString()))releaseGrant(old,true);
                prefs.edit().putString("writeRoot",u.toString()).apply();
            }else{Set<String> r=roots();r.add(u.toString());prefs.edit().putStringSet("roots",r).apply();}
            showTab(0);
        }catch(Exception e){toast(e.getMessage()==null?"フォルダを登録できませんでした":e.getMessage());}
    }
    private void removeRoot(String s){
        if(!idle())return;
        new AlertDialog.Builder(this).setMessage("共有の指定だけ解除します。写真・動画は削除しません。").setNegativeButton("戻る",null).setPositiveButton("解除",(d,w)->{
            releaseGrant(s,false);Set<String> r=roots();r.remove(s);prefs.edit().putStringSet("roots",r).apply();showTab(0);
        }).show();
    }
    private void releaseGrant(String s,boolean write){try{getContentResolver().releasePersistableUriPermission(Uri.parse(s),Intent.FLAG_GRANT_READ_URI_PERMISSION|(write?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0));}catch(Exception ignored){}}
    private Set<String> roots(){return new TreeSet<>(prefs.getStringSet("roots",Collections.emptySet()));}
    private String label(String s){try{return DocumentsContract.getTreeDocumentId(Uri.parse(s));}catch(Exception e){return "フォルダ";}}
    private boolean idle(){if(AlbumService.running){toast("先にサーバーを停止してください");return false;}return true;}
    private void updateLive(){
        if(tab!=1||status==null)return;
        boolean run=AlbumService.running;String ip=NascaSecurity.vpnAddress(this);
        status.setText(run?AlbumService.displayState():"停止中 "+AlbumService.state);
        toggle.setText(run?"停止":"起動");
        String url=ip.isEmpty()?"":"http://"+ip+":8788/";
        address.setText(url.isEmpty()?"Tailscale未接続":url);
        battery.setText("バッテリー "+NascaSecurity.battery(this)+(NascaSecurity.hot(this)?"  /  高温・処理制限中":""));
        if(!url.equals(lastQr)){lastQr=url;qr.setImageDrawable(null);if(!url.isEmpty())try{
            BitMatrix m=new MultiFormatWriter().encode(url,BarcodeFormat.QR_CODE,400,400);Bitmap b=Bitmap.createBitmap(400,400,Bitmap.Config.RGB_565);int[] px=new int[160000];
            for(int y=0;y<400;y++)for(int x=0;x<400;x++)px[y*400+x]=m.get(x,y)?Color.BLACK:Color.WHITE;
            b.setPixels(px,0,400,0,0,400,400);qr.setImageBitmap(b);
        }catch(Exception ignored){}}
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private void section(String s){TextView t=text(s,16,INK,true);t.setPadding(0,dp(6),0,dp(4));content.addView(t);}
    private void note(String s){TextView t=text(s,12,MUTED,false);t.setPadding(0,dp(4),0,dp(6));content.addView(t);}
    private void line(LinearLayout p){View v=new View(this);v.setBackgroundColor(LINE);p.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private Button button(String s,boolean primary,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(primary?Color.WHITE:ACCENT);b.setTextSize(14);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(10),0,dp(10),0);GradientDrawable g=new GradientDrawable();g.setColor(primary?ACCENT:BG);g.setCornerRadius(dp(6));if(!primary)g.setStroke(dp(1),LINE);b.setBackground(g);b.setOnClickListener(v->action.run());return b;}
    private void addButton(String s,boolean primary,Runnable a){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(43));lp.topMargin=dp(5);lp.bottomMargin=dp(5);content.addView(button(s,primary,a),lp);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
