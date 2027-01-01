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

for n in ("MainActivity.java","NascaSecurity.java","NascaTransfer.java"):
    shutil.copyfile(overlay/n,java/n)
p=src/"app/build.gradle"
s=p.read_text()
s=sub(s,"applicationId 'jp.familyalbum.nas'","applicationId 'jp.familyalbum.nas.v2'")
s=sub(s,"versionCode 2; versionName '0.1.1'","versionCode 3; versionName '0.2.0'")
save(p,s)
p=src/"app/src/main/AndroidManifest.xml"
s=p.read_text()
s=sub(s,'android:label="NASCA"','android:label="NASCA v2"')
save(p,s)
p=java/"AlbumService.java"
s=p.read_text()
s=sub(s,"private String password;","private NascaSecurity security; private NascaTransfer transfer; private volatile boolean scanNeeded=false; private volatile Set<String> indexedFolders=Collections.emptySet(); private final Semaphore zipSlot=new Semaphore(1);")
s=sub(s,'String id,name,mime,folder,source;', 'String id,name,mime,folder,source,uploader="";')
s=sub(s,'.put("mime",mime);}', '.put("mime",mime).put("uploader",uploader);}')
s=sub(s,'password=getSharedPreferences("album",0).getString("password","");','security=new NascaSecurity(this);transfer=new NascaTransfer(this);')
s=sub(s,'写真・動画を読み取り専用で共有中','Tailscale経由で家族と共有中')
s=sub(s,'if(password.isEmpty()){state="パスワード未設定";','if(!security.users().contains("family")){state="パスワード未設定";')
s=sub(s,'running=true;state="起動中";','if(NascaSecurity.vpnAddress(this).isEmpty()){state="Tailscale未接続";stopSelf();return START_NOT_STICKY;}running=true;state="起動中";')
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
start=s.index(" private void serve(Socket socket)")
end=s.index(" private File picture(",start)
s=s[:start]+(overlay/"server-methods.txt").read_text(encoding="utf-8")+s[end:]
s=sub(s,'return f;}Bitmap b=null;', 'return f;}if(NascaSecurity.hot(this))return null;Bitmap b=null;')
s=sub(s,'if(mime!=null&&(mime.startsWith("image/")&&!mime.equals("image/svg+xml")||mime.startsWith("video/")))return mime;', 'if(mime!=null&&mime.matches("(?i)(image|video)/[a-z0-9.+-]+")&&!mime.equalsIgnoreCase("image/svg+xml")&&!mime.equalsIgnoreCase("image/svg"))return mime.toLowerCase(Locale.ROOT);')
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
s=sub(s,"function filter(){const y=","function filter(){if(kind==='folder'){renderFolders();return;}renderFolderActions();const y=")
s=sub(s,"$('hint').textContent=x.video?", "if(x.uploader)$('detail').textContent+=' ｜ 追加：'+x.uploader;$('hint').textContent=x.video?")
s=sub(s,"for(let el of document.querySelectorAll('[data-type]'))el.onclick=", (overlay/"web-v2.js").read_text(encoding="utf-8")+"\nfor(let el of document.querySelectorAll('[data-type]'))el.onclick=")
s=sub(s,"if(json.indexing){$('status').textContent=", "if(json.hot){$('status').textContent='端末が高温のため一部処理を停止しています。';}if(json.indexing){$('status').textContent=")
s=sub(s,"x.folder===f", "(x.folder===f||x.folder.startsWith(f+'/'))")
save(p,s)
print("NASCA v2 overlays applied")
