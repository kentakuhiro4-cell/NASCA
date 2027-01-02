
/* Folder browsing and transfers. No external scripts, storage or analytics. */
const folderActions=$('folderActions'),sendPage=$('sendPage'),viewPage=document.querySelector('main.main');
let sharedApplied=false,sendInfo=null,sending=false,controller=null,stopSending=false;
let folderPath='',folderTree=new Map();
const folderParts=s=>s.replace(/^昔の写真 \/ /,'昔の写真/').split('/').filter(Boolean);
const folderKey=s=>folderParts(s).join('/');
const folderLeaf=s=>folderParts(s).at(-1)||'フォルダ';
const folderParent=s=>folderParts(s).slice(0,-1).join('/');
function rebuildFolderTree(){
    const next=new Map([['',{key:'',name:'',children:new Set(),actual:null}]]);
    function add(raw){let parent='';for(const part of folderParts(raw)){const key=parent?parent+'/'+part:part;
        if(!next.has(key))next.set(key,{key,name:part,children:new Set(),actual:null});
        next.get(parent).children.add(key);parent=key;}return next.get(parent);}
    for(const f of folderData)add(f.name).actual=f;
    for(const m of data)add(m.folder);
    folderTree=next;
}
function setKind(value){kind=value;for(const b of document.querySelectorAll('[data-type]'))b.setAttribute('aria-pressed',String(b.dataset.type===value));}
function folderState(path,replace=false,backTo=null){
    const url=new URL(location.href),actual=folderTree.get(path)?.actual;
    if(actual)url.searchParams.set('folder',actual.id);else url.searchParams.delete('folder');
    history[replace?'replaceState':'pushState']({nascaFolder:true,path,backTo},'',url);
}
function applySharedFolder(){
    rebuildFolderTree();
    if(!sharedApplied){
        const id=new URLSearchParams(location.search).get('folder'),f=folderData.find(x=>x.id===id),state=history.state;
        if(f||state?.nascaFolder){const wanted=f?folderKey(f.name):state.path;
            if(folderTree.has(wanted)){folderPath=wanted;setKind('folder');folderState(folderPath,true,state?.nascaFolder&&state.path===folderPath?state.backTo??null:null);sharedApplied=true;}
        }else if(!id)sharedApplied=true;
    }
    if(kind==='folder')while(folderPath&&!folderTree.has(folderPath))folderPath=folderParent(folderPath);
}
function showFolder(path,push=true){
    if(!folderTree.has(path))return;
    if(kind!=='folder'){setKind('folder');folderPath='';folderState('',false);}
    if(push&&path!==folderPath)folderState(path,false,folderPath);
    folderPath=path;setKind('folder');$('year').value='';$('month').value='';$('folder').value='';filter();window.scrollTo(0,0);
}
function openFolder(f){showFolder(folderKey(f.name));}
function parentFolder(){if(folderPath){const parent=folderParent(folderPath);if(history.state?.nascaFolder&&history.state.backTo===parent){history.back();return;}showFolder(parent,false);folderState(parent,true);}}
function selectGalleryTab(value){
    if(value==='folder'){if(kind!=='folder')showFolder('');else{filter();window.scrollTo(0,0);}}
    else{if(kind==='folder'){const url=new URL(location.href);url.searchParams.delete('folder');history.pushState({nascaGallery:value},'',url);}setKind(value);filter();window.scrollTo(0,0);}
}
window.addEventListener('popstate',e=>{
    if(!viewer.hidden)close();
    if(e.state?.nascaFolder&&folderTree.has(e.state.path)){setKind('folder');folderPath=e.state.path;}
    else{const id=new URLSearchParams(location.search).get('folder'),f=folderData.find(x=>x.id===id);
        if(f){folderPath=folderKey(f.name);setKind('folder');}else{setKind(e.state?.nascaGallery||'all');$('folder').value='';}}
    filter();window.scrollTo(0,0);
});
function shareFolder(f){
    const url=new URL('/',location.href);url.searchParams.set('folder',f.id);
    // Clipboard APIs can be unavailable over HTTP inside the encrypted VPN.
    if(navigator.share){navigator.share({title:'NASCA フォルダ',url:url.href}).catch(e=>{if(e.name!=='AbortError')prompt('家族へ送るリンク',url.href)});return;}
    if(navigator.clipboard){navigator.clipboard.writeText(url.href).then(()=>alert('リンクをコピーしました')).catch(()=>prompt('家族へ送るリンク',url.href));return;}
    prompt('家族へ送るリンク（Tailscale接続とログインが必要）',url.href);
}
function renderFolderActions(){
    folderActions.replaceChildren();const inTree=kind==='folder',f=inTree?folderTree.get(folderPath)?.actual:folderData.find(x=>x.name===$('folder').value);
    folderActions.hidden=!inTree&&!f;if(folderActions.hidden)return;
    if(inTree){
        const back=document.createElement('button');back.type='button';back.id='folderBack';back.textContent='‹ 戻る';back.disabled=!folderPath;back.onclick=parentFolder;
        const title=document.createElement('strong');title.className='folderHeading';title.textContent=folderLeaf(folderPath);folderActions.append(back,title);
        const home=document.createElement('button');home.type='button';home.textContent='最上位';home.disabled=!folderPath;home.onclick=()=>showFolder('');folderActions.append(home);
    }else{const title=document.createElement('strong');title.textContent=folderLeaf(f.name);folderActions.append(title);}
    if(!f)return;
    const share=document.createElement('button');share.type='button';share.textContent='共有リンク';share.onclick=()=>shareFolder(f);
    const zip=document.createElement('a');zip.textContent='一括保存（ZIP）';zip.href='/zip/'+f.id;zip.download='NASCA.zip';zip.onclick=e=>{if(!confirm('選択フォルダ内の写真・動画と子フォルダをZIPで保存します。続けますか？'))e.preventDefault();};
    folderActions.append(share,zip);
}
function renderFolderRows(){
    const node=folderTree.get(folderPath);if(!node)return 0;
    const children=[...node.children].map(k=>folderTree.get(k)).sort((a,b)=>a.name.localeCompare(b.name,'ja',{numeric:true}));
    for(const child of children){
        const row=document.createElement('div');row.className='folderRow';
        const open=document.createElement('button');open.className='folderOpen';open.type='button';open.onclick=()=>showFolder(child.key);
        const icon=document.createElement('span');icon.className='folderCover';icon.setAttribute('aria-hidden','true');
        const label=document.createElement('span');label.className='folderText';
        const name=document.createElement('strong');name.textContent=child.name;
        const count=document.createElement('small');const n=child.actual?.count||0;count.textContent='';count.hidden=true;
        const arrow=document.createElement('span');arrow.className='folderArrow';arrow.textContent='›';arrow.setAttribute('aria-hidden','true');
        label.append(name,count);open.append(icon,label,arrow);row.append(open);gallery.append(row);
    }return children.length;
}
const scrollRail=$('scrollRail'),scrollGrip=$('scrollGrip');let scrollDrag=null,scrollFrame=0;
function scrollMax(){return Math.max(0,document.documentElement.scrollHeight-window.innerHeight);}
function syncScrollGrip(){
    scrollFrame=0;const max=scrollMax();scrollRail.hidden=viewPage.hidden||!viewer.hidden||max<100;if(scrollRail.hidden)return;
    const travel=Math.max(0,scrollRail.clientHeight-scrollGrip.offsetHeight);
    scrollGrip.style.top=(travel*Math.min(1,Math.max(0,window.scrollY/max)))+'px';
    scrollGrip.setAttribute('aria-valuenow',String(Math.round(100*window.scrollY/max)));
}
function scheduleScrollGrip(){if(!scrollFrame)scrollFrame=requestAnimationFrame(syncScrollGrip);}
function dragTo(y){const r=scrollRail.getBoundingClientRect(),travel=Math.max(1,r.height-scrollGrip.offsetHeight);
    const ratio=Math.min(1,Math.max(0,(y-r.top-scrollDrag.grab)/travel));window.scrollTo(0,Math.round(scrollMax()*ratio));scheduleScrollGrip();}
scrollRail.addEventListener('pointerdown',e=>{if(e.button!==0)return;e.preventDefault();scrollDrag={id:e.pointerId,grab:e.target===scrollGrip?e.clientY-scrollGrip.getBoundingClientRect().top:scrollGrip.offsetHeight/2};scrollRail.setPointerCapture(e.pointerId);dragTo(e.clientY);});
scrollRail.addEventListener('pointermove',e=>{if(scrollDrag?.id===e.pointerId)dragTo(e.clientY);});
for(const type of ['pointerup','pointercancel','lostpointercapture'])scrollRail.addEventListener(type,e=>{if(scrollDrag?.id===e.pointerId)scrollDrag=null;});
scrollGrip.addEventListener('keydown',e=>{let y=window.scrollY;switch(e.key){case 'ArrowDown':y+=100;break;case 'ArrowUp':y-=100;break;case 'PageDown':y+=innerHeight*.8;break;case 'PageUp':y-=innerHeight*.8;break;case 'Home':y=0;break;case 'End':y=scrollMax();break;default:return;}e.preventDefault();window.scrollTo(0,y);});
window.addEventListener('scroll',scheduleScrollGrip,{passive:true});window.addEventListener('resize',scheduleScrollGrip);
if('ResizeObserver'in window)new ResizeObserver(scheduleScrollGrip).observe(document.body);
new MutationObserver(scheduleScrollGrip).observe(viewer,{attributes:true,attributeFilter:['hidden']});
new MutationObserver(scheduleScrollGrip).observe(viewPage,{attributes:true,attributeFilter:['hidden']});
/* Final UI preferences are local to each browser, not shared on the server. */
let midnight=false,densityIndex=0;
try{midnight=localStorage.getItem('nasca-theme')==='midnight';densityIndex=Math.max(0,Math.min(2,Number(localStorage.getItem('nasca-density'))||0));}catch(e){}
function syncControls(){
    for(const id of ['year','month','sendFolder'])$(id).classList.toggle('unselected',!$(id).value);
}
function setTheme(){
    document.documentElement.classList.toggle('midnight',midnight);
    $('colorMode').setAttribute('aria-label','色：'+(midnight?'ミッドナイト':'モノクロ'));
    document.querySelector('meta[name=theme-color]').content=midnight?'#15171b':'#ffffff';
    try{localStorage.setItem('nasca-theme',midnight?'midnight':'mono');}catch(e){}
}
function setDensity(){
    document.documentElement.style.setProperty('--cols',[3,5,10][densityIndex]);
    $('density').textContent=['大','中','小'][densityIndex];
    $('density').setAttribute('aria-label','枠変更：'+['大','中','小'][densityIndex]);
    try{localStorage.setItem('nasca-density',String(densityIndex));}catch(e){}
    scheduleScrollGrip();
}
function cycleDensity(){densityIndex=(densityIndex+1)%3;setDensity();}
$('colorMode').onclick=()=>{midnight=!midnight;setTheme();};
$('sendFolder').addEventListener('change',syncControls);
new MutationObserver(syncControls).observe($('sendFolder'),{childList:true});
new MutationObserver(syncControls).observe($('year'),{childList:true});
new MutationObserver(syncControls).observe($('month'),{childList:true});
setTheme();setDensity();syncControls();
const splash=$('splash');
function startSplash(){
    splash.hidden=false;splash.classList.add('playing');
    setTimeout(()=>{splash.hidden=true;splash.classList.remove('playing');},5000);
}
startSplash();
function bytes(n){if(n>=1024*1024*1024)return (n/(1024*1024*1024)).toFixed(2)+' GB';if(n>=1024*1024)return (n/(1024*1024)).toFixed(1)+' MB';return (n/1024).toFixed(1)+' KB';}
async function requestJson(path,options={}){
    const parent=options.signal, local=new AbortController();
    const relay=()=>local.abort();
    if(parent?.aborted)relay();else parent?.addEventListener('abort',relay,{once:true});
    const timer=setTimeout(()=>local.abort(),180000);
    try{
        const r=await fetch(path,{cache:'no-store',credentials:'same-origin',...options,signal:local.signal});
        let result;try{result=await r.json();}catch(e){
            const err=Error(r.status===401?'再ログインしてください':'サーバーから応答を取得できません ('+r.status+')');err.status=r.status;err.retryable=r.ok||[408,429,500,502,503,504].includes(r.status);throw err;
        }
        if(!r.ok){const err=Error(result.error||('通信エラー '+r.status));err.status=r.status;err.retryable=[408,429,500,502,503,504].includes(r.status);throw err;}
        if(!result||typeof result!=='object'){const err=Error('応答形式が不正です');err.retryable=true;throw err;}
        return result;
    }catch(e){
        if(parent?.aborted)throw new DOMException('中断しました','AbortError');
        if(e instanceof TypeError||e.name==='AbortError'){const err=Error('通信が中断されました');err.retryable=true;throw err;}throw e;
    }finally{clearTimeout(timer);parent?.removeEventListener('abort',relay);}
}
function post(path,data,signal){return requestJson(path,{method:'POST',headers:{'Content-Type':'application/json','X-Nasca-Request':'1'},body:JSON.stringify(data),signal});}
function updateSendReady(){ $('startSend').disabled=sending||!sendInfo?.enabled||!$('sendFolder').value||!$('sendFiles').files.length; $('chooseFiles').disabled=sending||!sendInfo?.enabled; }
$('sendFolder').addEventListener('change',updateSendReady);
$('chooseFiles').onclick=()=>$('sendFiles').click();
function renderPending(){
    document.querySelector('.pendingSection').hidden=!sendInfo?.pending?.length;
    $('pendingRows').replaceChildren();
    if(!sendInfo||!sendInfo.pending||!sendInfo.pending.length){const p=document.createElement('p');p.className='muted';p.textContent='未完了の送信はありません。';$('pendingRows').append(p);return;}
    for(const item of sendInfo.pending){
        const row=document.createElement('div');row.className='sendRow';const name=document.createElement('span');name.textContent=item.name+'（'+bytes(item.offset)+' / '+bytes(item.size)+'）';
        const discard=document.createElement('button');discard.type='button';discard.textContent='破棄';discard.disabled=sending;discard.onclick=async()=>{
            if(!confirm('この未完了の送信データだけを破棄します。元の写真は削除しません。'))return;
            try{await post('/api/upload/discard',{id:item.id});await loadSendInfo();}catch(e){$('sendMessage').textContent=e.message;}
        };
        row.append(name,discard);$('pendingRows').append(row);
    }
}
async function loadSendInfo(){
    try{
        sendInfo=await requestJson('/api/write/info');$('sendUser').textContent='送信者：'+sendInfo.user;
        const previous=$('sendFolder').value;options($('sendFolder'),sendInfo.folders.map(x=>x.id),'選択してください',id=>sendInfo.folders.find(x=>x.id===id).name);
        if([...$('sendFolder').options].some(o=>o.value===previous))$('sendFolder').value=previous;
        updateSendReady();$('makeFolder').disabled=sending||!sendInfo.enabled;
        if(!sendInfo.enabled)$('sendMessage').textContent='古いスマホの「フォルダ」タブでNASCAの受信先を設定してください。';
        renderPending();
    }catch(e){$('startSend').disabled=true;$('chooseFiles').disabled=true;$('makeFolder').disabled=true;$('sendMessage').textContent=e.message;}
}
function navigate(send){
    if(sending&&!send){alert('送信中はこの画面を開いておいてください。中断してから移動できます。');return;}
    viewPage.hidden=send;sendPage.hidden=!send;
    if(send){$('navSend').setAttribute('aria-current','page');$('navView').removeAttribute('aria-current');loadSendInfo();}
    else{$('navView').setAttribute('aria-current','page');$('navSend').removeAttribute('aria-current');load();}
    window.scrollTo(0,0);
}
$('navView').onclick=()=>navigate(false);$('navSend').onclick=()=>navigate(true);
$('makeFolder').onclick=async()=>{
    const name=prompt('新しいフォルダ名（例：家族旅行）');if(!name)return;
    try{const folder=await post('/api/folder/create',{name:name.trim()});await loadSendInfo();$('sendFolder').value=folder.id;syncControls();updateSendReady();$('sendMessage').textContent='フォルダを作成しました。';}catch(e){$('sendMessage').textContent=e.message;}
};
$('sendFiles').onchange=()=>{
    updateSendReady();$('selectedFiles').replaceChildren();
    for(const f of $('sendFiles').files){const row=document.createElement('div');row.className='sendRow';const name=document.createElement('span');name.textContent=f.name;const size=document.createElement('small');size.textContent=bytes(f.size);row.append(name,size);$('selectedFiles').append(row);}
};
// Incremental SHA-256, using the standard FIPS 180-4 constants.
// Native WebCrypto is not required because the browser is on a private HTTP-over-VPN origin.
class NascaSha256 {
    constructor(){this.h=new Uint32Array([0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19]);this.buf=new Uint8Array(64);this.w=new Uint32Array(64);this.n=0;this.used=0;}
    update(bytes){
        this.n+=bytes.length;let i=0;
        if(this.used){const n=Math.min(64-this.used,bytes.length);this.buf.set(bytes.subarray(0,n),this.used);this.used+=n;i=n;if(this.used===64){this.block(this.buf,0);this.used=0;}}
        while(i+64<=bytes.length){this.block(bytes,i);i+=64;}
        if(i<bytes.length){this.buf.set(bytes.subarray(i),0);this.used=bytes.length-i;}
    }
    block(b,p){
        const w=this.w,h=this.h,k=NascaSha256.k;
        for(let i=0;i<16;i++,p+=4)w[i]=((b[p]<<24)|(b[p+1]<<16)|(b[p+2]<<8)|b[p+3])>>>0;
        const rot=(x,n)=>(x>>>n)|(x<<(32-n));
        for(let i=16;i<64;i++){const x=w[i-15],y=w[i-2];w[i]=(w[i-16]+(rot(x,7)^rot(x,18)^(x>>>3))+w[i-7]+(rot(y,17)^rot(y,19)^(y>>>10)))>>>0;}
        let a=h[0],c=h[2],b1=h[1],d=h[3],e=h[4],f=h[5],g=h[6],hh=h[7];
        for(let i=0;i<64;i++){
            const t1=(hh+(rot(e,6)^rot(e,11)^rot(e,25))+((e&f)^((~e)&g))+k[i]+w[i])>>>0;
            const t2=((rot(a,2)^rot(a,13)^rot(a,22))+((a&b1)^(a&c)^(b1&c)))>>>0;
            hh=g;g=f;f=e;e=(d+t1)>>>0;d=c;c=b1;b1=a;a=(t1+t2)>>>0;
        }
        h[0]=(h[0]+a)>>>0;h[1]=(h[1]+b1)>>>0;h[2]=(h[2]+c)>>>0;h[3]=(h[3]+d)>>>0;h[4]=(h[4]+e)>>>0;h[5]=(h[5]+f)>>>0;h[6]=(h[6]+g)>>>0;h[7]=(h[7]+hh)>>>0;
    }
    hex(){
        const n=this.n,bits=n*8,pad=new Uint8Array(this.used<56?64:128);pad.set(this.buf.subarray(0,this.used));pad[this.used]=128;
        const view=new DataView(pad.buffer);view.setUint32(pad.length-8,Math.floor(bits/0x100000000));view.setUint32(pad.length-4,bits>>>0);
        for(let p=0;p<pad.length;p+=64)this.block(pad,p);
        return Array.from(this.h,x=>x.toString(16).padStart(8,'0')).join('');
    }
}
NascaSha256.k=new Uint32Array([0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2]);
function cancelled(){if(stopSending)throw new DOMException('中断しました','AbortError');}
async function fileHash(f,index,count){
    const hash=new NascaSha256(),unit=4*1024*1024;
    for(let n=0;n<f.size;n+=unit){
        cancelled();const data=new Uint8Array(await f.slice(n,Math.min(n+unit,f.size)).arrayBuffer());cancelled();hash.update(data);
        $('transferProgress').value=Math.min(100,(n+data.length)*100/f.size);
        $('transferStatus').textContent=(index+1)+'/'+count+' ファイル確認中：'+f.name+'  '+Math.floor((n+data.length)*100/f.size)+'%';
        await new Promise(r=>setTimeout(r,0));
    }
    return hash.hex();
}
function newUploadId(){const b=new Uint8Array(16);crypto.getRandomValues(b);return Array.from(b,x=>x.toString(16).padStart(2,'0')).join('');}
function sessionKey(folder,file,fp){return 'nasca:upload:'+sendInfo.user+':'+folder+':'+fp+':'+file.name;}
function remembered(key){try{return localStorage.getItem(key);}catch(e){return null;}}
function remember(key,value){try{if(value)localStorage.setItem(key,value);else localStorage.removeItem(key);}catch(e){}}
function progress(file,offset,startAt,t,index,total){
    const pc=Math.floor(offset*100/file.size);$('transferProgress').value=pc;
    const speed=(offset-startAt)/Math.max(.1,(Date.now()-t)/1000),sec=speed>0?Math.ceil((file.size-offset)/speed):0;
    const eta=sec>0?' ／ 残り約 '+Math.floor(sec/60)+'分 '+sec%60+'秒':'';
    $('transferStatus').textContent=(index+1)+'/'+total+' '+file.name+' ／ '+pc+'%（'+bytes(offset)+' / '+bytes(file.size)+'）'+eta;
}
// Explicit binary buffers avoid browser-specific File/Blob request streaming.
// Every lost/ambiguous acknowledgement is reconciled with the durable server offset.
function transferError(message,status=0){const e=Error(message);e.status=status;e.retryable=!status||[408,409,429,500,502,503,504].includes(status);return e;}
function uploadRequest(path,body,headers,signal,timeout=90000){
    return new Promise((resolve,reject)=>{
        if(signal?.aborted){reject(new DOMException('中断しました','AbortError'));return;}
        const xhr=new XMLHttpRequest();let settled=false;
        const abort=()=>xhr.abort();
        function finish(error,value){if(settled)return;settled=true;signal?.removeEventListener('abort',abort);error?reject(error):resolve(value);}
        xhr.open('POST',path+'?request='+newUploadId(),true);xhr.timeout=timeout;
        xhr.setRequestHeader('X-Nasca-Request','1');for(const [k,v] of Object.entries(headers))xhr.setRequestHeader(k,v);
        xhr.onload=()=>{let data;try{data=JSON.parse(xhr.responseText);}catch(e){finish(transferError('応答を読み取れません（HTTP '+xhr.status+'）',xhr.status>=400?xhr.status:0));return;}
            if(xhr.status<200||xhr.status>=300){finish(transferError(data.error||'HTTP '+xhr.status,xhr.status));return;}finish(null,data);};
        xhr.onerror=()=>finish(transferError('通信応答なし'));
        xhr.ontimeout=()=>finish(transferError('応答待ち時間超過'));
        xhr.onabort=()=>finish(new DOMException('中断しました','AbortError'));
        signal?.addEventListener('abort',abort,{once:true});
        try{xhr.send(body);}catch(e){finish(transferError('送信開始に失敗：'+e.message));}
    });
}
function uploadJson(path,data,signal,timeout){return uploadRequest(path,JSON.stringify(data),{'Content-Type':'application/json'},signal,timeout);}
async function delayRetry(attempt,phase,offset,error){
    cancelled();$('transferStatus').textContent=phase+' ／ '+bytes(offset)+' 保存済み ／ 自動再試行 '+attempt+'/6：'+error.message;
    await new Promise(r=>setTimeout(r,Math.min(12000,500*2**(attempt-1))));cancelled();
}
async function sendOne(file,folder,index,total){
    if(file.size<1||file.size>sendInfo.maxFile)throw Error(file.name+' は1GB以下のファイルにしてください。');
    const fingerprint=await fileHash(file,index,total);cancelled();
    const key=sessionKey(folder,file,fingerprint),pending=(sendInfo.pending||[]).find(p=>p.folder===folder&&p.name===file.name&&p.size===file.size&&p.fingerprint===fingerprint);
    const id=pending?pending.id:remembered(key)||newUploadId();remember(key,id);
    const descriptor={id,folder,name:file.name,size:file.size,fingerprint};
    const signal=controller.signal;
    function checked(r){if(!r||r.id!==id||!Number.isSafeInteger(r.offset)||r.offset<0||r.offset>file.size||typeof r.done!=='boolean'||(r.done&&r.offset!==file.size))throw transferError('保存位置の応答が不正です');return r;}
    const begin=async()=>checked(await uploadJson('/api/upload/begin',descriptor,signal));
    const status=async()=>checked(await uploadJson('/api/upload/status',{id},signal));
    async function recover(fn,phase,offset){for(let attempt=0;;attempt++){cancelled();try{return await fn();}catch(e){if(e.name==='AbortError'||!e.retryable||attempt>=6)throw e;await delayRetry(attempt+1,phase,offset,e);}}}
    let result=await recover(begin,'送信準備',0),offset=result.offset;
    const startAt=offset,started=Date.now();progress(file,offset,startAt,started,index,total);
    const maxChunk=Math.min(Number(sendInfo.chunk)||4194304,4194304);let unit=maxChunk;
    while(!result.done&&offset<file.size){
        let advanced=false;
        for(let attempt=0;attempt<=6&&!advanced;attempt++){
            cancelled();const end=Math.min(offset+unit,file.size);
            $('transferStatus').textContent=(index+1)+'/'+total+' '+file.name+' ／ '+bytes(offset)+' → '+bytes(end)+' 送信中';
            let error;
            try{
                const body=await file.slice(offset,end).arrayBuffer();cancelled();
                if(body.byteLength!==end-offset)throw Error('元動画の読み込みサイズが不正です');
                result=checked(await uploadRequest('/api/upload/chunk',body,{'Content-Type':'application/octet-stream','X-Nasca-Upload':id,'X-Nasca-Offset':String(offset)},signal));
                if(result.offset!==end&&!result.done)throw transferError('保存位置の確認が必要です');
            }catch(e){
                if(e.name==='AbortError')throw e;error=e;
                // Query status even after an unexpected HTTP error: the data may already be durable.
                result=await recover(status,'保存位置を再確認',offset);
                if(result.offset!==offset&&result.offset!==end&&!result.done)throw Error('保存位置が予期しない値です：'+bytes(result.offset));
                if(result.offset===offset&&!result.done){
                    if(!error.retryable||attempt===6)throw Error('送信 '+bytes(offset)+'：'+error.message);
                    if(attempt>=1&&!['503','507'].includes(String(error.status)))unit=Math.max(262144,Math.floor(unit/2));
                    await delayRetry(attempt+1,'送信再開',offset,error);continue;
                }
            }
            offset=result.offset;advanced=true;progress(file,offset,startAt,started,index,total);
            await new Promise(r=>setTimeout(r,0));
        }
        if(!advanced)throw Error('送信が進みません：'+bytes(offset));
    }
    cancelled();$('transferStatus').textContent='保存データを検証中：'+file.name;
    if(!result.done){
        result=await recover(async()=>{try{return checked(await uploadJson('/api/upload/finish',{id},signal,600000));}
            catch(e){if(e.name==='AbortError')throw e;const state=await status();if(state.done)return state;if(state.offset!==file.size)throw Error('保存位置が一致しません');throw e;}},'最終検証',offset);
    }
    if(!result.done)throw Error('保存完了を確認できません。再試行してください。');
    remember(key,null);
}
$('startSend').onclick=async()=>{
    if(sending||!sendInfo||!sendInfo.enabled)return;
    const folder=$('sendFolder').value,files=Array.from($('sendFiles').files);
    if(!folder||!files.length){$('sendMessage').textContent='保存先と写真・動画を選択してください。';return;}
    sending=true;stopSending=false;controller=new AbortController();$('transferBox').hidden=false;
    $('sendMessage').textContent='送信が終わるまで画面を開いておいてください。';$('startSend').disabled=true;$('pauseSend').disabled=false;$('makeFolder').disabled=true;$('sendFolder').disabled=true;$('sendFiles').disabled=true;updateSendReady();renderPending();
    let count=0;
    try{for(let i=0;i<files.length;i++){cancelled();await sendOne(files[i],folder,i,files.length);count++;} $('sendMessage').textContent=count+'件の保存が完了しました。';$('sendFiles').value='';$('selectedFiles').replaceChildren();$('transferStatus').textContent='完了';}
    catch(e){$('sendMessage').textContent=(e.name==='AbortError'?'中断しました。保存済みの位置から再開できます。':e.message+' 同じファイルを選んで再試行できます。')+'（'+count+'件完了）';}
    finally{sending=false;controller=null;$('pauseSend').disabled=true;$('sendFolder').disabled=false;$('sendFiles').disabled=false;await loadSendInfo();}
};
$('pauseSend').onclick=()=>{stopSending=true;if(controller)controller.abort();$('pauseSend').disabled=true;};

/* Pull to refresh only at the top of the browsing page. No interference with viewer gestures. */
const pullIndicator=document.createElement('div');
pullIndicator.id='pullRefresh';pullIndicator.setAttribute('role','status');pullIndicator.hidden=true;
viewPage.prepend(pullIndicator);
let pullStart=null,pullDistance=0,pullBusy=false;
function resetPull(){pullStart=null;pullDistance=0;if(!pullBusy){pullIndicator.hidden=true;pullIndicator.style.height='0px';}}
async function refreshViewer(){
    if(pullBusy||viewPage.hidden||!viewer.hidden)return;
    pullBusy=true;pullIndicator.hidden=false;pullIndicator.style.height='42px';pullIndicator.textContent='更新中…';
    try{await load(true);}finally{pullBusy=false;resetPull();}
}
document.addEventListener('touchstart',e=>{
    resetPull();
    if(pullBusy||!viewer.hidden||viewPage.hidden||window.scrollY>1||e.touches.length!==1||!(viewPage.contains(e.target)||e.target.closest('header'))||e.target.closest('select,input,a,button:not(.tile):not(.folderOpen)'))return;
    pullStart={x:e.touches[0].clientX,y:e.touches[0].clientY};
},{passive:true});
document.addEventListener('touchmove',e=>{
    if(!pullStart||e.touches.length!==1){resetPull();return;}
    const dy=e.touches[0].clientY-pullStart.y,dx=e.touches[0].clientX-pullStart.x;
    if(dy<0||Math.abs(dx)>Math.max(16,dy)||window.scrollY>1){resetPull();return;}
    if(dy<12)return;
    if(e.cancelable)e.preventDefault();
    pullDistance=dy;pullIndicator.hidden=false;pullIndicator.style.height=Math.min(60,dy*.5)+'px';
    pullIndicator.textContent=dy>=82?'指を離して更新':'↓ 引っ張って更新';
},{passive:false});
document.addEventListener('touchend',()=>{const trigger=pullDistance>=82;resetPull();if(trigger)refreshViewer();},{passive:true});
document.addEventListener('touchcancel',resetPull,{passive:true});

/* A browser codec failure is not evidence that the original is damaged. */
function videoError(v,x){
    const code=v.error?.code||0,box=document.createElement('div');
    box.className='message';const title=document.createElement('p');
    title.textContent=code===2?'通信が途切れました。':code===3?'このブラウザで動画を解読できません。':code===4?'このブラウザに対応していない動画形式です。':'動画を再生できませんでした。';
    const format=document.createElement('p');format.style.fontSize='12px';format.textContent=x.name+' / '+(x.mime||'形式不明');
    const help=document.createElement('p');help.textContent='元動画は変更していません。「保存」で取得し、端末の動画プレイヤーでお試しください。';
    const retry=document.createElement('button');retry.type='button';retry.textContent='もう一度再生';retry.onclick=()=>render();
    const save=document.createElement('a');save.href='/download/'+x.id;save.download=x.name;save.textContent='元の動画を保存';save.style.cssText='display:block;margin:16px 0;color:white;text-decoration:underline';
    box.append(title,format,help,retry,save);stage.replaceChildren(box);
}
