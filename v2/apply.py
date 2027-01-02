from pathlib import Path
import shutil

src=Path("source")
overlay=Path("v2")
java=src/"app/src/main/java/jp/familyalbum/nas"
def sub(s,a,b):
    assert s.count(a)==1, (a[:140],s.count(a))
    return s.replace(a,b,1)
def save(p,s):
    p.write_text(s,encoding="utf-8")

for n in ("MainActivity.java","NascaSecurity.java","NascaTransfer.java","NascaUpdater.java","NascaInvites.java","NascaIndex.java"):
    shutil.copyfile(overlay/n,java/n)
p=src/"app/build.gradle"
s=p.read_text()
s=sub(s,"applicationId 'jp.familyalbum.nas'","applicationId 'jp.familyalbum.nas.v2'")
s=sub(s,"versionCode 2; versionName '0.1.1'","versionCode 10; versionName '0.4.0'")
save(p,s)
p=src/"app/src/main/AndroidManifest.xml"
s=p.read_text()
s=sub(s,'android:label="NASCA"','android:label="NASCA v2"')
s=sub(s,' <application ', ' <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>\n <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"/>\n <application ')
s=sub(s,' </application>', ''' <provider android:name=".NascaUpdater$ApkProvider" android:authorities="jp.familyalbum.nas.v2.update" android:exported="false" android:grantUriPermissions="true"/>
 <service android:name=".NascaUpdater$Daily" android:permission="android.permission.BIND_JOB_SERVICE" android:exported="true"/>
 <receiver android:name=".NascaUpdater$Replaced" android:exported="false"><intent-filter><action android:name="android.intent.action.MY_PACKAGE_REPLACED"/></intent-filter></receiver>
 </application>''')
save(p,s)
import xml.etree.ElementTree as ET
ET.parse(p)
p=java/"AlbumService.java"
s=p.read_text()
s=sub(s,"static volatile boolean running=false;", "static volatile boolean running=false; static volatile boolean updatePaused=false; static synchronized boolean pauseForUpdate(Context c){if(updatePaused||active.get()!=0||NascaUpdater.pending(c))return false;updatePaused=true;return true;}")
s=sub(s,"private String password;","private NascaSecurity security; private NascaTransfer transfer; private NascaInvites invites; private volatile boolean scanNeeded=false; private volatile Set<String> indexedFolders=Collections.emptySet(); private final Semaphore zipSlot=new Semaphore(1);")
s=sub(s,'String id,name,mime,folder,source;', 'String id,name,mime,folder,source,uploader="";')
s=sub(s,'.put("mime",mime);}', '.put("mime",mime).put("uploader",uploader);}')
s=sub(s,'password=getSharedPreferences("album",0).getString("password","");','security=new NascaSecurity(this);transfer=new NascaTransfer(this);invites=new NascaInvites(this);')
s=sub(s,'写真・動画を読み取り専用で共有中','Tailscale経由で家族と共有中')
s=sub(s,'if(password.isEmpty()){state="パスワード未設定";stopSelf();return START_NOT_STICKY;}','')
s=sub(s,'running=true;state="起動中";','if(NascaSecurity.vpnAddress(this).isEmpty()){state="Tailscale未接続";stopSelf();return START_NOT_STICKY;}running=true;NascaUpdater.pref(this).edit().remove("resumeServer").apply();state="起動中";')
s=sub(s,'ss.bind(new InetSocketAddress("0.0.0.0",8787));','String ip=NascaSecurity.vpnAddress(this);if(ip.isEmpty())throw new IOException("VPN required");ss.bind(new InetSocketAddress(ip,8788));')
s=sub(s,'if(!privatePeer(s.getInetAddress()))','if(!NascaSecurity.tailAddress(s.getInetAddress()))')
s=sub(s,'起動エラー：ポート8787を確認してください','起動エラー：Tailscaleの接続を確認')
s=sub(s,'private synchronized void scan(){if(indexing||stopping)return;indexing=true;','private synchronized void requestScan(){scanNeeded=true;if(!indexing)scan();}\n private synchronized void scan(){if(indexing||stopping)return;if(NascaSecurity.hot(this)){scanNeeded=true;state="高温・読み込み一時停止";return;}scanNeeded=false;indexing=true;')
s=sub(s,'Set<String> seen=new HashSet<>();Set<String> roots=', 'Set<String> seen=new HashSet<>();Set<String> discovered=new TreeSet<>();Set<String> roots=')
s=sub(s,'for(String r:roots){if(stopping)return;', 'String writable=transfer.sourceRoot();if(!writable.isEmpty())roots.add(writable);for(String r:roots){if(stopping)return;')
s=sub(s,'if(title.isEmpty())title="SDカード";walk(tree,root,title,list,seen,0);}', 'if(title.isEmpty())title="SDカード";title=r.equals(writable)?"NASCA":"昔の写真 / "+title+" ["+root.split(":",2)[0]+"]";walk(tree,root,title,list,seen,discovered,0);}indexedFolders=Collections.unmodifiableSet(discovered);')
s=sub(s,'if(stopping||Thread.currentThread().isInterrupted())return;String key=', 'if(stopping||Thread.currentThread().isInterrupted())return;if(n%20==0&&NascaSecurity.hot(this)){scanNeeded=true;state="高温・読み込み一時停止";return;}String key=')
s=sub(s,'finally{indexing=false;release(work);}});}', 'finally{indexing=false;release(work);if(scanNeeded&&!stopping&&!NascaSecurity.hot(this))scan();}});}')
s=sub(s,'Set<String> seen,int depth){if(stopping||depth>64)return;', 'Set<String> seen,Set<String> discovered,int depth){if(stopping||depth>64)return;discovered.add(folder);')
s=sub(s,'m.name=name;m.mime=guessed;', 'm.name=name;m.uploader=transfer.uploader(id);m.mime=guessed;')
s=sub(s,'walk(tree,dir[0],dir[1],list,seen,depth+1);','walk(tree,dir[0],dir[1],list,seen,discovered,depth+1);')
# Replace the old all-or-nothing date cache scan with a durable incremental index.
start=s.index(" private synchronized void requestScan()")
end=s.index(" private void publish(",start)
s=s[:start]+(overlay/"scan-methods.txt").read_text(encoding="utf-8")+s[end:]
start=s.index(" private void serve(Socket socket)")
end=s.index(" private File picture(",start)
s=s[:start]+(overlay/"server-methods.txt").read_text(encoding="utf-8")+s[end:]
s=sub(s,'return f;}Bitmap b=null;', 'return f;}if(NascaSecurity.hot(this))return null;Bitmap b=null;')
s=sub(s,'if(mime!=null&&(mime.startsWith("image/")&&!mime.equals("image/svg+xml")||mime.startsWith("video/")))return mime;', 'if(mime!=null&&mime.matches("(?i)(image|video)/[a-z0-9.+-]+")&&!mime.equalsIgnoreCase("image/svg+xml")&&!mime.equalsIgnoreCase("image/svg"))return mime.toLowerCase(Locale.ROOT);')
# Canonicalize known container aliases, never transcode or duplicate videos.
s=sub(s,'static String guess(String name,String mime){','static String guess(String name,String mime){String ext=name.toLowerCase(Locale.ROOT);if(ext.endsWith(".mp4")||ext.endsWith(".m4v"))return "video/mp4";if(ext.endsWith(".3gp")||ext.endsWith(".3gpp"))return "video/3gpp";if(ext.endsWith(".3g2")||ext.endsWith(".3gpp2"))return "video/3gpp2";if(ext.endsWith(".mov"))return "video/quicktime";if(ext.endsWith(".mpg")||ext.endsWith(".mpeg"))return "video/mpeg";if(ext.endsWith(".avi"))return "video/x-msvideo";if(ext.endsWith(".wmv"))return "video/x-ms-wmv";if(ext.endsWith(".asf"))return "video/x-ms-asf";')
s=sub(s,r'Cache-Control: private, max-age=3600\r\n',r'Cache-Control: no-store\r\n')
save(p,s)
p=src/"app/src/main/assets/index.html"
s=p.read_text()
s=sub(s,'<header><div class="brand">NASCA / FAMILY MEMORY</div><h1>NASCA</h1><p>懐かしい思い出を、いつでも。</p></header>', '<header><h1>NASCA</h1></header>')
s=sub(s,'<button data-type="video" aria-pressed="false">動画</button>', '<button data-type="video" aria-pressed="false">動画</button><button data-type="folder" aria-pressed="false">フォルダ</button>')
s=sub(s,'<div id="gallery"></div>', '<div id="folderActions" hidden></div><div id="gallery"></div>')
s=sub(s,'</main><section class="viewer"', '</main>'+ (overlay/"web-upload.html").read_text(encoding="utf-8") +'<section class="viewer"')
s=sub(s,'</style></head>',(overlay/"web-style.css").read_text(encoding="utf-8")+'</style></head>')
s=sub(s,'let data=[],filtered=[]', 'let data=[],folderData=[],filtered=[]')
s=sub(s,'data=json.items||[];selectors();','data=json.items||[];folderData=json.folders||[];selectors();applySharedFolder();')
s=sub(s,'new Set(data.map(x=>x.folder))','new Set([...folderData.map(x=>x.name),...data.map(x=>x.folder)])')
s=sub(s,"function filter(){const y=","function filter(){renderFolderActions();$('folder').hidden=kind==='folder';const y=")
s=sub(s,"$('hint').textContent=x.video?", "if(x.uploader)$('detail').textContent+=' ｜ 追加：'+x.uploader;$('hint').textContent=x.video?")
s=sub(s,"for(let el of document.querySelectorAll('[data-type]'))el.onclick=", (overlay/"web-v2.js").read_text(encoding="utf-8")+"\nfor(let el of document.querySelectorAll('[data-type]'))el.onclick=")
s=sub(s,"if(json.indexing){$('status').textContent=", "if(json.hot){$('status').textContent='端末が高温のため一部処理を停止しています。';}if(json.indexing){$('status').textContent=")
s=sub(s,"(kind==='all'||(kind==='video')===x.video)&&(!y||yearOf(x)===y)&&(!m||monthOf(x)===m)&&(!f||x.folder===f)", "kind==='folder'?(!!folderPath&&folderKey(x.folder)===folderPath&&(!y||yearOf(x)===y)&&(!m||monthOf(x)===m)):(kind==='all'||(kind==='video')===x.video)&&(!y||yearOf(x)===y)&&(!m||monthOf(x)===m)&&(!f||x.folder===f||x.folder.startsWith(f+'/'))")
s=sub(s,"shown=0;lastGroup='';grid=null;$('status').textContent=", "shown=0;lastGroup='';grid=null;const children=kind==='folder'?renderFolderRows():0;$('status').textContent=")
s=sub(s,"if(!filtered.length){let p=", "if(kind==='folder')$('status').textContent=children+' フォルダ ・ '+filtered.length+' 件';if(!filtered.length&&!children){let p=")
s=sub(s,"for(let el of document.querySelectorAll('[data-type]'))el.onclick=()=>{kind=el.dataset.type;for(let b of document.querySelectorAll('[data-type]'))b.setAttribute('aria-pressed',String(b===el));filter()}", "for(let el of document.querySelectorAll('[data-type]'))el.onclick=()=>selectGalleryTab(el.dataset.type)")
s=sub(s,"'すべてのフォルダ');}", "'すべてのフォルダ',folderLeaf);}")
s=sub(s,'<section class="viewer" id="viewer"', '<div id="scrollRail" hidden><button type="button" id="scrollGrip" role="slider" aria-label="スクロール位置" aria-orientation="vertical" aria-valuemin="0" aria-valuemax="100" aria-valuenow="0">≡</button></div><section class="viewer" id="viewer"')
s=sub(s,"async function load(){","async function load(refresh=false){")
s=sub(s,"fetch('/api/list',{cache:'no-store'})","fetch(refresh===true?'/api/list?refresh=1':'/api/list',{cache:'no-store',headers:refresh===true?{'X-Nasca-Request':'1'}:{}})")
s=sub(s,"$('reload').onclick=load","$('reload').onclick=()=>refreshViewer()")
s=sub(s,'viewport-fit=cover','viewport-fit=auto')
s=sub(s,'<title>NASCA</title>', '<meta name="application-name" content="NASCA"><link rel="icon" type="image/png" sizes="192x192" href="/nasca-icon-192.png"><link rel="apple-touch-icon" sizes="180x180" href="/nasca-icon-180.png"><link rel="manifest" href="/manifest.webmanifest"><title>NASCA</title>')
(src/"app/src/main/assets/manifest.webmanifest").write_text('{"id":"/","name":"NASCA","short_name":"NASCA","lang":"ja","start_url":"/","scope":"/","display":"standalone","background_color":"#FFFFFF","theme_color":"#FFFFFF","icons":[{"src":"/nasca-icon-192.png","sizes":"192x192","type":"image/png","purpose":"any"},{"src":"/nasca-icon-512.png","sizes":"512x512","type":"image/png","purpose":"any"}]}',encoding="utf-8")

# Final competition design: keep server and transfer logic unchanged.
s=sub(s,'<header><h1>NASCA</h1></header>', '<header><h1 class="nascaBrand"><span class="memoryMark" aria-hidden="true"><i></i><i></i><i></i><i></i></span>NASCA</h1></header><div id="splash" hidden aria-hidden="true"><div class="nascaBrand"><span class="memoryMark" aria-hidden="true"><i></i><i></i><i></i><i></i></span>NASCA</div></div>')
s=sub(s,'>すべて</button>', '>全て</button>')
s=sub(s,'<select id="folder" aria-label="フォルダ">', '<select id="folder" aria-label="フォルダ" hidden>')
s=sub(s,'>表示サイズ</button>', '>大</button><button id="colorMode" type="button" aria-label="色切替">色</button>')
s=sub(s,"$('folder').hidden=kind==='folder';", "$('folder').hidden=true;")
s=sub(s,"'すべての年'", "'年'")
s=sub(s,"'すべての月'", "'月'")
s=sub(s,'<option value="">すべての年</option>', '<option value="">年</option>')
s=sub(s,'<option value="">すべての月</option>', '<option value="">月</option>')
s=sub(s,'<button id="reload">更新</button>', '<button id="reload" hidden>再読み込み</button>')
s=sub(s,"$('status').textContent=\u0060\u0024{filtered.length.toLocaleString('ja-JP')}件\u0024{filtered.length!==data.length?' / 全'+data.length+'件':''}\u0060;if(kind==='folder')$('status').textContent=children+' フォルダ ・ '+filtered.length+' 件';", "$('status').textContent='';$('reload').hidden=true;")
s=sub(s,"\u0060\u0024{data.length}件（更新済み）\u0060", "''")
s=sub(s,"\u0060読み込み・撮影日時確認中… \u0024{data.length}件\u0060", "'読み込み・撮影日時確認中…'")
s=sub(s,"$('status').textContent='接続できません。", "$('reload').hidden=false;$('status').textContent='接続できません。")
s=sub(s,'更新を押してください。', '再読み込みを押してください。')
s=sub(s,"h.textContent=group;", "if(dateOf(x)){const year=document.createElement('span'),month=document.createElement('strong');year.textContent=yearOf(x);month.textContent=String(monthOf(x)).padStart(2,'0');h.append(year,month);}else h.textContent=group;")
s=sub(s,"$('density').onclick=()=>{let defaults=window.innerWidth>=700?[6,8,4]:[4,5,3];cols=(cols+1)%defaults.length;document.documentElement.style.setProperty('--cols',defaults[cols])}", "$('density').onclick=cycleDensity")
s=sub(s,"for(let id of ['year','month','folder'])$(id).onchange=filter", "for(let id of ['year','month','folder'])$(id).onchange=()=>{filter();syncControls();}")


# On a revoked browser session, offer re-registration rather than an authentication loop.
s=sub(s,"if(!res.ok)throw Error('HTTP '+res.status);let json=await res.json();", "if(res.status===401){location.replace('/join');return;}if(!res.ok)throw Error('HTTP '+res.status);let json=await res.json();")
s=sub(s,"v.addEventListener('error',()=>{if(v.isConnected){let p=document.createElement('p');p.className='message';p.textContent='この端末で再生できない形式です。「保存」で元の動画を取得できます。';stage.replaceChildren(p)}});", "v.addEventListener('error',()=>{if(v.isConnected)videoError(v,x)});")
s=s.replace('#245d52','#19191b')
shutil.copyfile(overlay/"join.html",src/"app/src/main/assets/join.html")
save(p,s)
# Shared monochrome Memory Window launcher and browser icon.
(src/"app/src/main/res/drawable/ic_album.xml").write_text('''<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
<path android:fillColor="#FFFFFF" android:pathData="M0,0H108V108H0Z"/>
<path android:fillColor="#171719" android:pathData="M31,28H47Q50,28 50,31V47Q50,50 47,50H31Q28,50 28,47V31Q28,28 31,28Z M61,58H77Q80,58 80,61V77Q80,80 77,80H61Q58,80 58,77V61Q58,58 61,58Z"/>
<path android:fillColor="#969696" android:pathData="M61,28H77Q80,28 80,31V47Q80,50 77,50H61Q58,50 58,47V31Q58,28 61,28Z M31,58H47Q50,58 50,61V77Q50,80 47,80H31Q28,80 28,77V61Q28,58 31,58Z"/>
</vector>''',encoding="utf-8")
print("NASCA v2 overlays applied")
