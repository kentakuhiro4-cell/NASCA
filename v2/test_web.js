const assert=require('node:assert/strict');
const crypto=require('node:crypto');
const fs=require('node:fs');
const vm=require('node:vm');
const html=fs.readFileSync('source/app/src/main/assets/index.html','utf8');
const js=html.match(/<script>([\s\S]*?)<\/script>/)[1];
new vm.Script(js); // parse the entire generated viewer
const start=js.indexOf('class NascaSha256'),end=js.indexOf('function cancelled()',start);
assert(start>=0&&end>start);
const Sha=vm.runInNewContext(js.slice(start,end)+'\nNascaSha256;');
for(const buffer of [Buffer.alloc(0),Buffer.from('abc'),Buffer.alloc(55,17),Buffer.alloc(56,19),Buffer.alloc(64,21),Buffer.alloc(65,33),crypto.randomBytes(12345),crypto.randomBytes(5*1024*1024+31)]){
  for(const chunk of [7,64,65536]){
    const h=new Sha();for(let i=0;i<buffer.length;i+=chunk)h.update(buffer.subarray(i,i+chunk));
    assert.equal(h.hex(),crypto.createHash('sha256').update(buffer).digest('hex'));
  }
}
for(const id of ['folderActions','navView','navSend','sendPage','sendFolder','sendFiles','transferProgress','pendingRows'])assert(html.includes('id="'+id+'"'),id);
console.log('PASS: generated HTML script syntax, SHA-256 standard comparison, required UI controls');

const manifest=JSON.parse(fs.readFileSync('source/app/src/main/assets/manifest.webmanifest','utf8'));
assert.equal(manifest.name,'NASCA');assert.equal(manifest.start_url,'/');assert.equal(manifest.scope,'/');
assert(html.includes('rel="apple-touch-icon" sizes="180x180" href="/nasca-icon-180.png"'));
assert(html.includes('rel="manifest" href="/manifest.webmanifest"'));
const server=fs.readFileSync('source/app/src/main/java/jp/familyalbum/nas/AlbumService.java','utf8');
for(const icon of manifest.icons){assert(server.includes('case "'+icon.src+'"'));assert(icon.type==='image/png');}
assert(server.includes('getDrawable(R.drawable.ic_album)'));
assert(server.indexOf('shortcutAsset(path,out,head)')<server.indexOf('String user=invites.auth'));
assert(server.indexOf('NascaSecurity.secureSocket(this,s')<server.indexOf('shortcutAsset(path,out,head)'));
console.log('PASS: home screen icon metadata, manifest and restricted branding routes');

for(const id of ['scrollRail','scrollGrip'])assert(html.includes('id="'+id+'"'),id);
assert(js.includes('function rebuildFolderTree()')&&js.includes('function parentFolder()'));

for(const id of ['splash','colorMode'])assert(html.includes('id="'+id+'"'),id);
assert(html.includes('class="memoryMark"'));
assert(js.includes('[3,5,10]'));

const manifestXml=fs.readFileSync('source/app/src/main/AndroidManifest.xml','utf8');
for(const key of ['REQUEST_INSTALL_PACKAGES','NascaUpdater$ApkProvider','NascaUpdater$Daily','MY_PACKAGE_REPLACED'])assert(manifestXml.includes(key),key);
const updater=fs.readFileSync('source/app/src/main/java/jp/familyalbum/nas/NascaUpdater.java','utf8');
assert(updater.includes('PIN.equals(signer(p))')&&updater.includes('r.sha.equals(hex(digest.digest()))')&&updater.includes('ACTION_INSTALL_PACKAGE'));
console.log('PASS: updater permissions, pinned signature, checksum and installer contracts (static only)');

const join=fs.readFileSync('source/app/src/main/assets/join.html','utf8');new vm.Script(join.match(/<script>([\s\S]*?)<\/script>/)[1]);
assert(join.includes("history.replaceState")&&join.includes("X-Nasca-Request"));
assert(server.indexOf("NascaSecurity.secureSocket")<server.indexOf("joinRequest(peer"));
assert(server.includes("HttpOnly; SameSite=Strict")&&server.includes("invites.auth(cookie,peer)"));
assert(server.includes("NascaIndex.Snapshot")&&server.includes("db.remember(m)")&&server.includes("db.replace(roots"));
assert(html.includes("function videoError")&&html.includes("元の動画を保存"));
console.log('PASS: invite page syntax, VPN-only registration route, durable index and original-video fallback (static contracts)');
