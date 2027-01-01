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
