"""Generate update metadata only from the verified, signed APK."""
from pathlib import Path
import hashlib,json,re,sys
badging=Path(sys.argv[1]).read_text()
apk=Path(sys.argv[2])
m=re.search(r"package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",badging)
assert m and m[1]=="jp.familyalbum.nas.v2"
assert re.fullmatch(r"\d+\.\d+\.\d+",m[3])
data=apk.read_bytes()
assert 0<len(data)<=32*1024*1024
(apk.parent/"nasca-update.json").write_text(json.dumps({"packageName":m[1],"versionCode":int(m[2]),"versionName":m[3],"size":len(data),"sha256":hashlib.sha256(data).hexdigest(),"signerSha256":"0c8844e15316accc9e834e14ec26963336d7619d3f2a91dbe895fff980a3a9c1"},ensure_ascii=False),encoding="utf-8")
