"""Browser-only smoke test. The mock does not test Android, SAF, VPN, or authentication."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import base64, hashlib, json, threading, shutil
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright

HTML=Path("source/app/src/main/assets/index.html").read_bytes()
IMG=base64.b64decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jR2sAAAAASUVORK5CYII=")
OLD="a"*64; NEW="b"*64; PHOTO="c"*64
folders=[{"id":OLD,"name":"昔の写真 / 2015年","count":1,"cover":PHOTO},{"id":"d"*64,"name":"昔の写真 / 2015年/旅行","count":0,"cover":""}]+[{"id":f"{n+100:064x}","name":f"昔の写真 / 2015年/フォルダ{n:02d}","count":0,"cover":""} for n in range(25)]
items=[{"id":PHOTO,"name":"sample.png","folder":folders[0]["name"],"video":False,"date":1451606400000,"dateSource":"撮影日","duration":0,"mime":"image/png","uploader":"father"}]
sessions={}
chunk_offsets=[]
fail_once=True
lost_reply=True
lost_offsets=set()
finish_lost=True
refresh_count=0
lock=threading.Lock()
UNIT=4*1024*1024
class H(BaseHTTPRequestHandler):
    def log_message(self,*a):pass
    def out(self,v,status=200,kind="application/json"):
        raw=json.dumps(v,ensure_ascii=False).encode() if kind=="application/json" else v
        self.send_response(status);self.send_header("Content-Type",kind);self.send_header("Content-Length",str(len(raw)));self.end_headers()
        try:self.wfile.write(raw)
        except (BrokenPipeError,ConnectionResetError):pass
    def do_GET(self):
        global refresh_count
        path=urlsplit(self.path).path
        if self.path=="/api/list?refresh=1":refresh_count+=1
        if path=="/":self.out(HTML,kind="text/html; charset=utf-8")
        elif path=="/api/list":self.out({"items":items,"folders":folders,"indexing":False,"errors":0})
        elif path=="/api/write/info":
            with lock:
                pending=[{k:v for k,v in s.items() if k!="data"} for s in sessions.values() if not s.get("done")]
                self.out({"enabled":True,"user":"hiro","folders":[{"id":NEW,"name":"旅行"}] if any(f["id"]==NEW for f in folders) else [],"pending":pending,"maxFile":1024**3,"chunk":UNIT})
        elif path.startswith(("/thumb/","/preview/","/media/")):self.out(IMG,kind="image/png")
        else:self.out({"error":"not found"},404)
    def do_POST(self):
        global fail_once,lost_reply,finish_lost
        path=urlsplit(self.path).path;raw=self.rfile.read(int(self.headers.get("Content-Length","0")))
        if self.headers.get("X-Nasca-Request")!="1":self.out({"error":"missing header"},403);return
        with lock:
            if path=="/api/folder/create":
                obj=json.loads(raw);assert obj["name"]=="旅行"
                folders.append({"id":NEW,"name":"NASCA/旅行","count":0,"cover":""})
                self.out({"id":NEW,"name":"旅行"})
            elif path=="/api/upload/begin":
                obj=json.loads(raw);s=sessions.setdefault(obj["id"],dict(obj,offset=0,done=False,data=bytearray()))
                assert s["fingerprint"]==obj["fingerprint"] and s["folder"]==obj["folder"]
                self.out({"id":s["id"],"offset":s["offset"],"done":s["done"],"name":s["name"]})
            elif path=="/api/upload/status":
                s=sessions[json.loads(raw)["id"]];self.out({"id":s["id"],"offset":s["offset"],"done":s["done"],"name":s["name"]})
            elif path=="/api/upload/chunk":
                s=sessions[self.headers["X-Nasca-Upload"]];offset=int(self.headers["X-Nasca-Offset"])
                chunk_offsets.append(offset)
                if offset==UNIT and fail_once:
                    fail_once=False;self.out({"error":"テスト用通信中断"},503);return
                assert s["offset"]==offset
                s["data"]+=raw;s["offset"]+=len(raw)
                if offset not in lost_offsets:
                    lost_offsets.add(offset);self.out(b"{",200,"application/json; charset=utf-8");return
                self.out({"id":s["id"],"offset":s["offset"],"done":False,"name":s["name"]})
            elif path=="/api/upload/finish":
                s=sessions[json.loads(raw)["id"]];assert hashlib.sha256(s["data"]).hexdigest()==s["fingerprint"];assert len(s["data"])==s["size"]
                s["done"]=True
                if finish_lost:
                    finish_lost=False;self.out(b"{",200,"application/json; charset=utf-8");return
                self.out({"id":s["id"],"offset":s["offset"],"done":True,"name":s["name"]})
            else:self.out({"error":"unknown"},404)

srv=ThreadingHTTPServer(("127.0.0.1",0),H)
threading.Thread(target=srv.serve_forever,daemon=True).start()
url=f"http://127.0.0.1:{srv.server_port}/"
sample=b"\x00\x00\x00\x18ftypmp42"+bytes(range(256))*(6*UNIT//256+3)
with sync_playwright() as p:
    chrome=shutil.which("google-chrome") or shutil.which("chromium") or shutil.which("chromium-browser")
    browser=p.chromium.launch(executable_path=chrome or None,headless=True,args=["--no-sandbox"])
    page=browser.new_page(viewport={"width":390,"height":844},is_mobile=True,has_touch=True)
    errs=[];page.on("pageerror",lambda e:errs.append(str(e)))
    page.goto(url);page.wait_for_selector("#splash",state="hidden");page.wait_for_selector(".tile")
    assert page.locator(".month span").first.inner_text()=="2016"
    assert page.locator(".month strong").first.inner_text()=="01"
    assert page.locator("#density").inner_text()=="大"
    page.locator("#density").click();assert page.locator("#density").inner_text()=="中"
    page.locator("#density").click();assert page.locator("#density").inner_text()=="小"
    page.locator("#density").click();assert page.locator("#density").inner_text()=="大"
    page.locator("#colorMode").click();assert page.locator("html").evaluate("(e)=>e.classList.contains('midnight')")
    page.locator("#colorMode").click();assert page.locator("#folder").is_hidden() and page.locator("#reload").is_hidden()
    assert page.locator("header").inner_text().strip()=="NASCA"
    page.locator('[data-type=folder]').click();page.wait_for_selector(".folderOpen")
    assert page.locator(".folderText strong").all_inner_texts()==["昔の写真"]
    page.locator(".folderOpen").first.click();assert page.locator(".folderText strong").all_inner_texts()==["2015年"]
    page.locator(".folderOpen").first.click();page.wait_for_selector(".tile",state="attached")
    assert page.locator(".folderText strong").count()==26
    page.wait_for_selector("#scrollGrip")
    page.locator("#scrollGrip").focus();page.keyboard.press("End");assert page.evaluate("window.scrollY")>0
    page.locator("#scrollGrip").focus();page.keyboard.press("Home")
    page.locator(".folderOpen").filter(has_text="旅行").click()
    assert page.locator(".folderHeading").inner_text()=="旅行"
    page.locator("#folderBack").click();page.wait_for_function("document.querySelector('.folderHeading').textContent==='2015年'")
    page.locator("#folderBack").click();page.wait_for_function("document.querySelector('.folderHeading').textContent==='昔の写真'")
    page.locator(".folderOpen").first.click();page.wait_for_selector(".tile",state="attached")
    assert page.locator("#folderActions a").get_attribute("href")=="/zip/"+OLD
    page.locator(".tile").first.click();page.locator("#info").click()
    assert "追加：father" in page.locator("#detail").inner_text()
    page.locator("#close").click()
    page.goto(url+"?folder="+OLD);page.wait_for_selector("#splash",state="hidden");page.wait_for_selector(".tile")
    assert page.locator(".folderHeading").inner_text()=="2015年"
    page.locator("#navSend").click();page.wait_for_function("!document.getElementById('makeFolder').disabled")
    page.once("dialog",lambda d:d.accept("旅行"));page.locator("#makeFolder").click()
    page.wait_for_function("document.getElementById('sendFolder').value==='"+NEW+"'")
    page.locator("#sendFiles").set_input_files({"name":"trip.mp4","mimeType":"video/mp4","buffer":sample})
    page.locator("#startSend").click()
    page.wait_for_function("document.getElementById('sendMessage').textContent.includes('1件の保存が完了')",timeout=120000)
    assert len(sessions)==1 and list(sessions.values())[0]["done"]
    assert chunk_offsets==[0,UNIT,UNIT,2*UNIT,3*UNIT,4*UNIT,5*UNIT,6*UNIT],chunk_offsets
    assert bytes(list(sessions.values())[0]["data"])==sample
    assert not errs,errs
    page.locator("#navView").click();page.wait_for_selector(".tile")
    page.evaluate("window.scrollTo(0,0)")
    page.evaluate("""() => {
      const el=document.querySelector('main.main');
      const fire=(type,y)=>{const t=new Touch({identifier:1,target:el,clientX:60,clientY:y});el.dispatchEvent(new TouchEvent(type,{bubbles:true,cancelable:true,touches:type==='touchend'?[]:[t],changedTouches:[t]}));};
      fire('touchstart',140);fire('touchmove',240);fire('touchend',240);
    }""")
    page.wait_for_function("document.getElementById('pullRefresh').hidden")
    assert refresh_count==1,refresh_count
    assert page.locator("#reload").is_hidden()
    page.screenshot(path="NASCA-v2-browser-test.png")
    browser.close()
srv.shutdown()
print("PASS: viewer header, folder list, share-link opening, ZIP link, sender detail, create folder, automatic recovery from committed-but-malformed replies and temporary failure, pull-to-refresh and button refresh, exact SHA-256 and original bytes (synthetic HTTP mock only)")
