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
    private int INK=0xff171719, ACCENT=0xff171719, MUTED=0xff85858c, LINE=0xffe4e4e7, BG=0xffffffff, SURFACE=0xfff5f5f6, ON=0xffffffff;
    private boolean dark;
    private NascaInvites invites;
    private LinearLayout hero,qrArea,memberRows;
    private TextView runHint,vpnLabel,scanLabel,tempLabel;
    private ScrollView scroll;
    private Button inviteButton;
    private SharedPreferences prefs;
    private NascaSecurity security;
    private LinearLayout root, content, nav, folderRows;
    private TextView status, address, battery, writeLabel, userList;
    private Button toggle; private NascaUpdater updater;
    private ImageView qr;
    private String lastQr="";
    private int tab=1;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Runnable tick=new Runnable(){public void run(){updateLive();handler.postDelayed(this,3000);}};
    @Override public void onCreate(Bundle state){
        prefs=getSharedPreferences("album",0);dark=prefs.getBoolean("hostMidnight",false);
        if(dark){setTheme(android.R.style.Theme_Material_NoActionBar);INK=0xfff5f5f7;ACCENT=INK;MUTED=0xffa2a4aa;LINE=0xff363940;BG=0xff15171b;SURFACE=0xff202329;ON=BG;}
        else setTheme(android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);security=new NascaSecurity(this);invites=new NascaInvites(this);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(dark?0:View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|(Build.VERSION.SDK_INT>=26?View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR:0));
        root=column();root.setBackgroundColor(BG);
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setPadding(dp(16),0,dp(14),0);
        LinearLayout logo=column();logo.setGravity(Gravity.CENTER);for(int y=0;y<2;y++){LinearLayout row=new LinearLayout(this);for(int x=0;x<2;x++){View square=new View(this);GradientDrawable g=new GradientDrawable();g.setColor(x==y?INK:0xff969696);g.setCornerRadius(dp(3));square.setBackground(g);LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(dp(12),dp(12));cell.setMargins(dp(1),dp(1),dp(1),dp(1));row.addView(square,cell);}logo.addView(row);}top.addView(logo);
        TextView title=text("NASCA",22,INK,true);title.setLetterSpacing(.13f);title.setPadding(dp(9),0,0,0);top.addView(title,new LinearLayout.LayoutParams(0,dp(55),1));
        TextView ver=text("0.4.0",11,MUTED,false);top.addView(ver);Button update=button("更新",false,()->{});LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(dp(94),dp(39));up.leftMargin=dp(10);top.addView(update,up);root.addView(top);updater=new NascaUpdater(this,update);
        line(root);
        scroll=new ScrollView(this);scroll.setFillViewport(true);content=column();content.setPadding(dp(18),dp(20),dp(18),dp(25));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        line(root);nav=new LinearLayout(this);nav.setOrientation(0);root.addView(nav,new LinearLayout.LayoutParams(-1,dp(63)));setContentView(root);
        if(state!=null)tab=state.getInt("tab",1);showTab(tab);NascaUpdater.restoreAfterReplacement(this);
    }
    @Override protected void onSaveInstanceState(Bundle out){out.putInt("tab",tab);super.onSaveInstanceState(out);}
    @Override protected void onResume(){super.onResume();handler.removeCallbacks(tick);handler.post(tick);if(updater!=null)updater.start();}
    @Override protected void onPause(){handler.removeCallbacks(tick);super.onPause();}
    private void showTab(int n){
        tab=n;content.removeAllViews();nav.removeAllViews();status=null;address=null;battery=null;qr=null;toggle=null;hero=null;qrArea=null;memberRows=null;inviteButton=null;lastQr="";
        String[] names={"フォルダ","サーバー","設定"};String[] icons={"▱","▤","⚙"};
        for(int i:new int[]{1,0,2}){
            final int k=i;LinearLayout item=column();item.setGravity(Gravity.CENTER);
            TextView icon=text(icons[i],23,i==n?INK:MUTED,true);icon.setGravity(Gravity.CENTER);item.addView(icon);
            TextView label=text(names[i],12,i==n?INK:MUTED,i==n);label.setGravity(Gravity.CENTER);item.addView(label);
            item.setContentDescription(names[i]);item.setClickable(true);item.setOnClickListener(v->showTab(k));nav.addView(item,new LinearLayout.LayoutParams(0,-1,1));
        }
        if(n==0)foldersTab();else if(n==1)serverTab();else settingsTab();
        scroll.scrollTo(0,0);updateLive();
    }
    private void pageTitle(String title,String subtitle){content.addView(text(title,26,INK,true));note(subtitle);}
    private GradientDrawable rounded(int fill,int border,int radius){GradientDrawable g=new GradientDrawable();g.setColor(fill);g.setCornerRadius(dp(radius));if(border!=0)g.setStroke(dp(1),border);return g;}
    private void gap(int h){View v=new View(this);content.addView(v,new LinearLayout.LayoutParams(-1,dp(h)));}
    private TextView rowValue(String name){
        LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER_VERTICAL);TextView l=text(name,14,INK,true);r.addView(l,new LinearLayout.LayoutParams(0,dp(48),1));TextView v=text("—",13,MUTED,false);v.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);v.setMaxLines(3);r.addView(v,new LinearLayout.LayoutParams(dp(158),-2));content.addView(r);line(content);return v;
    }
    private void foldersTab(){
        pageTitle("フォルダ","家族に公開する写真・動画の場所を設定");gap(14);line(content);section("共有フォルダ　｜　閲覧のみ");
        note("昔の写真・動画は変更しません。");
        folderRows=column();content.addView(folderRows);
        Set<String> rs=roots();
        if(rs.isEmpty())folderRows.addView(text("フォルダが未登録です",15,MUTED,false));
        for(String s:rs){
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView t=text(label(s),14,INK,false);t.setMaxLines(2);row.addView(t,new LinearLayout.LayoutParams(0,dp(48),1));
            Button b=button("解除",false,()->removeRoot(s));row.addView(b,new LinearLayout.LayoutParams(dp(78),dp(44)));folderRows.addView(row);line(folderRows);
        }
        addButton("＋ 共有フォルダを追加",false,()->pick(false));
        gap(15);line(content);section("受信フォルダ　｜　受信・閲覧");
        writeLabel=text(prefs.getString("writeRoot","").isEmpty()?"未指定":label(prefs.getString("writeRoot","")),15,INK,false);writeLabel.setMaxLines(2);content.addView(writeLabel);
        note("送られた写真・動画は家族全員が見られます。共有フォルダへの重複登録は不要です。microSDなどのNASCAフォルダを指定してください。");
        addButton("受信先を選択",true,()->pick(true));
        if(!prefs.getString("writeRoot","").isEmpty())addButton("受信先の指定を解除",false,()->{
            if(!idle())return;
            new AlertDialog.Builder(this).setMessage("指定だけ解除します。SDカードのデータは削除しません。").setNegativeButton("戻る",null).setPositiveButton("解除",(d,w)->{
                releaseGrant(prefs.getString("writeRoot",""),true);prefs.edit().remove("writeRoot").apply();showTab(0);
            }).show();
        });
    }
    private void serverTab(){
        pageTitle("サーバー","家族の写真・動画を共有する端末");gap(10);
        hero=column();hero.setGravity(Gravity.CENTER);hero.setPadding(dp(17),dp(24),dp(17),dp(17));content.addView(hero,new LinearLayout.LayoutParams(-1,-2));
        status=text("停止中",32,0xff762929,true);status.setGravity(Gravity.CENTER);hero.addView(status);
        runHint=text("",13,0xff444444,false);runHint.setGravity(Gravity.CENTER);runHint.setPadding(0,dp(8),0,dp(20));hero.addView(runHint);
        toggle=button("起動する",true,()->{
            if(AlbumService.running){stopService(new Intent(this,AlbumService.class));return;}
            if(roots().isEmpty()&&prefs.getString("writeRoot","").isEmpty()){toast("共有フォルダを先に選択してください");showTab(0);return;}
            if(NascaSecurity.vpnAddress(this).isEmpty()){toast("Tailscaleを接続してから起動してください");return;}
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},11);
            startForegroundService(new Intent(this,AlbumService.class));
        });hero.addView(toggle,new LinearLayout.LayoutParams(-1,dp(49)));
        gap(17);line(content);vpnLabel=rowValue("Tailscale");scanLabel=rowValue("写真・動画の読み込み");battery=rowValue("バッテリー");tempLabel=rowValue("端末温度");gap(12);
        section("家族と接続");qrArea=column();qrArea.setGravity(Gravity.CENTER);content.addView(qrArea);
        qr=new ImageView(this);qr.setScaleType(ImageView.ScaleType.FIT_CENTER);qr.setContentDescription("接続用QRコード");qrArea.addView(qr,new LinearLayout.LayoutParams(dp(158),dp(158)));
        address=text("",12,MUTED,false);address.setGravity(Gravity.CENTER);address.setTextIsSelectable(true);address.setPadding(0,dp(10),0,dp(10));qrArea.addView(address);
        qrArea.addView(button("接続URLをコピー",false,()->copyText("NASCA 接続URL",address.getText().toString())),new LinearLayout.LayoutParams(-1,dp(44)));
        inviteButton=button("＋ 家族を招待する",true,this::invite);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(46));lp.topMargin=dp(9);qrArea.addView(inviteButton,lp);
        note("新しい家族は「招待する」から登録してください。外出先からもTailscale接続が必要です。");
    }
    private void copyText(String label,String value){if(value==null||value.isEmpty())return;android.content.ClipboardManager cb=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cb.setPrimaryClip(ClipData.newPlainText(label,value));toast("コピーしました");}
    private Bitmap qrCode(String url)throws Exception{
        BitMatrix matrix=new MultiFormatWriter().encode(url,BarcodeFormat.QR_CODE,400,400);Bitmap b=Bitmap.createBitmap(400,400,Bitmap.Config.RGB_565);int[] px=new int[160000];
        for(int y=0;y<400;y++)for(int x=0;x<400;x++)px[y*400+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
        b.setPixels(px,0,400,0,0,400,400);return b;
    }
    private void invite(){
        String ip=NascaSecurity.vpnAddress(this);if(!AlbumService.running||ip.isEmpty()){toast("Tailscaleを接続してサーバーを起動してください");return;}
        try{
            String token=invites.issue(),url="http://"+ip+":8788/join#"+token;
            LinearLayout p=column();p.setPadding(dp(22),dp(6),dp(22),0);p.setGravity(Gravity.CENTER);
            TextView how=text("家族の端末でTailscaleを接続し、このQRコードを読み取ってください。名前を入力するだけで登録できます。",14,INK,false);p.addView(how);
            ImageView code=new ImageView(this);code.setImageBitmap(qrCode(url));code.setContentDescription("一度だけ使える招待用QRコード");LinearLayout.LayoutParams image=new LinearLayout.LayoutParams(dp(224),dp(224));image.topMargin=dp(10);p.addView(code,image);
            TextView expiry=text("有効期限：10分間・1回限り\n新しいQRを発行すると前のQRは無効になります。",12,MUTED,false);expiry.setGravity(Gravity.CENTER);p.addView(expiry);
            Button copy=button("招待リンクをコピー",false,()->copyText("NASCA 招待",url));p.addView(copy,new LinearLayout.LayoutParams(-1,dp(44)));
            Button share=button("招待リンクを送る",false,()->startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,url),"招待を送る")));p.addView(share,new LinearLayout.LayoutParams(-1,dp(44)));
            AlertDialog d=new AlertDialog.Builder(this).setTitle("家族を招待する").setView(p).setNegativeButton("招待を無効化",(x,w)->invites.cancel(token)).setPositiveButton("閉じる",null).create();
            d.setOnDismissListener(x->{if(tab==2)refreshMembers();});d.show();
        }catch(Exception e){toast("招待を発行できませんでした");}
    }
    private void settingsTab(){
        pageTitle("設定","家族のアカウントと端末の管理");gap(14);line(content);section("家族");
        memberRows=column();content.addView(memberRows);refreshMembers();
        addButton("＋ 家族を招待する",true,this::invite);note("招待は10分間・1回限り。登録解除すると、その端末は次回アクセスから利用できなくなります。");
        addButton("従来のアカウント管理",false,this::legacyAccounts);
        gap(12);line(content);section("サーバー運用");
        Switch stable=new Switch(this);stable.setText("安定接続モード");stable.setTextColor(INK);stable.setChecked(prefs.getBoolean("stable",false));stable.setOnCheckedChangeListener((view,on)->{prefs.edit().putBoolean("stable",on).apply();if(AlbumService.running)toast("次回起動から反映されます");});content.addView(stable,new LinearLayout.LayoutParams(-1,dp(48)));
        note("ON：接続維持を優先　OFF：省電力を優先");
        addButton("バッテリー最適化設定",false,()->{try{startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception e){toast("端末設定から変更してください");}});
        note("異常発熱・電池の膨張がある場合は使用を停止してください。");
        gap(12);line(content);section("表示テーマ");
        LinearLayout themes=new LinearLayout(this);for(boolean night:new boolean[]{false,true}){Button b=button(night?"ミッドナイト":"モノクロ",dark==night,()->{if(dark!=night){prefs.edit().putBoolean("hostMidnight",night).apply();recreate();}});LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);lp.setMargins(0,0,dp(4),0);themes.addView(b,lp);}content.addView(themes);
        gap(18);line(content);section("アプリ情報");TextView v=rowValue("バージョン");v.setText("v0.4.0");TextView u=rowValue("更新確認");u.setText("自動・1日1回");note("アップデートは右上の「更新」から。");
    }
    private void refreshMembers(){
        if(memberRows==null)return;memberRows.removeAllViews();List<NascaInvites.Member> members=invites.members();
        if(members.isEmpty())memberRows.addView(text("招待で登録された端末はありません",13,MUTED,false));
        for(NascaInvites.Member item:members){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);TextView name=text(item.name+(item.expired?"（期限切れ）":""),16,INK,true);name.setMaxLines(2);row.addView(name,new LinearLayout.LayoutParams(0,dp(52),1));Button remove=button("解除",false,()->new AlertDialog.Builder(this).setTitle(item.name+" の登録解除").setMessage("この端末のNASCA認証を無効にします。写真・動画は削除しません。").setNegativeButton("戻る",null).setPositiveButton("解除",(d,w)->{if(invites.revoke(item.id)){refreshMembers();toast("解除しました");}else toast("解除できませんでした");}).show());row.addView(remove,new LinearLayout.LayoutParams(dp(72),dp(40)));memberRows.addView(row);line(memberRows);}
    }
    private void legacyAccounts(){
        if(!idle())return;
        List<String> users=security.users();ArrayList<String> choices=new ArrayList<>();choices.add(security.users().contains("family")?"family のパスワード変更":"family の初期パスワード設定");choices.add("アカウントを追加・変更");for(String user:users)if(!"family".equals(user))choices.add(user+" を解除");
        new AlertDialog.Builder(this).setTitle("従来のアカウント管理").setItems(choices.toArray(new String[0]),(d,i)->{
            if(i==0)account("family");else if(i==1)account(null);else{String user=choices.get(i).substring(0,choices.get(i).length()-" を解除".length());new AlertDialog.Builder(this).setMessage(user+" のログインを無効にします。写真は消えません。").setNegativeButton("戻る",null).setPositiveButton("解除",(x,y)->{security.remove(user);showTab(2);}).show();}
        }).setNegativeButton("戻る",null).show();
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
        boolean run=AlbumService.running;String ip=NascaSecurity.vpnAddress(this),state=AlbumService.displayState();
        hero.setBackground(rounded(run?0xffe5f3e9:0xfffbe8e8,0,12));
        status.setText(run?"稼働中":"停止中");status.setTextColor(run?0xff205939:0xff862f35);
        runHint.setText(run?"家族からアクセスできます":"家族からのアクセスを停止しています");
        if(run&&ip.isEmpty())runHint.setText("Tailscale未接続・接続を確認してください");
        toggle.setText(run?"停止する":"起動する");toggle.setBackground(rounded(run?0xffffffff:0xff242427,run?0xffa8c3b0:0,7));toggle.setTextColor(run?0xff244b34:Color.WHITE);
        vpnLabel.setText(ip.isEmpty()?"未接続":"接続済み");vpnLabel.setTextColor(ip.isEmpty()?(dark?0xffffb0b0:0xffa12626):(dark?0xff98d6af:0xff246a42));
        scanLabel.setText(run?(state.startsWith("待機中")||state.startsWith("接続中")?"完了":state):"停止中");
        Intent b=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));if(b!=null){int bs=b.getIntExtra(BatteryManager.EXTRA_STATUS,-1);battery.setText(b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)+"%"+((bs==BatteryManager.BATTERY_STATUS_CHARGING||bs==BatteryManager.BATTERY_STATUS_FULL)?"・充電中":""));tempLabel.setText(String.format(Locale.JAPAN,"%.1f°C",b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)/10.0)+(NascaSecurity.hot(this)?"・高温":""));}
        tempLabel.setTextColor(NascaSecurity.hot(this)?(dark?0xffffb0b0:0xffa12626):MUTED);
        String url=run&&!ip.isEmpty()?"http://"+ip+":8788/":"";qrArea.setVisibility(url.isEmpty()?View.GONE:View.VISIBLE);address.setText(url);
        if(!url.equals(lastQr)){lastQr=url;qr.setImageDrawable(null);if(!url.isEmpty())try{qr.setImageBitmap(qrCode(url));}catch(Exception ignored){}}
    }
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private void section(String s){TextView t=text(s,16,INK,true);t.setPadding(0,dp(6),0,dp(4));content.addView(t);}
    private void note(String s){TextView t=text(s,12,MUTED,false);t.setPadding(0,dp(4),0,dp(6));content.addView(t);}
    private void line(LinearLayout p){View v=new View(this);v.setBackgroundColor(LINE);p.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private Button button(String s,boolean primary,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(primary?ON:ACCENT);b.setTextSize(14);b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(10),0,dp(10),0);GradientDrawable g=new GradientDrawable();g.setColor(primary?ACCENT:SURFACE);g.setCornerRadius(dp(6));if(!primary)g.setStroke(dp(1),LINE);b.setBackground(g);b.setOnClickListener(v->action.run());return b;}
    private void addButton(String s,boolean primary,Runnable a){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(43));lp.topMargin=dp(5);lp.bottomMargin=dp(5);content.addView(button(s,primary,a),lp);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
