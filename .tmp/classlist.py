import zipfile, struct
apk = r"device_dump/SystemUI.apk"
def uleb(b,o):
    r=0;s=0
    while True:
        x=b[o];o+=1;r|=(x&0x7f)<<s;s+=7
        if not x&0x80: break
    return r,o
z=zipfile.ZipFile(apk)
names=set()
for n in sorted(z.namelist()):
    if n.startswith("classes") and n.endswith(".dex"):
        data=z.read(n)
        if data[:4]!=b"dex\n": continue
        g=lambda off: struct.unpack_from("<I",data,off)[0]
        sid_o=g(0x3C); tid_o=g(0x44); cdf_n,cdf_o=g(0x60),g(0x64)
        def string(i):
            off=g(sid_o+4*i)
            _,o=uleb(data,off)
            return data[o:data.index(b"\0",o)].decode("utf-8","replace")
        def typ(i): return string(g(tid_o+4*i))
        for c in range(cdf_n):
            off=cdf_o+32*c
            cname=typ(g(off))
            if "pipeline.wifi.ui" in cname or "pipeline.mobile.ui" in cname or "pipeline.shared.ui" in cname:
                names.add(cname)
print("\n".join(sorted(names)))
