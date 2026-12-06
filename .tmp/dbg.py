import zipfile, struct
z=zipfile.ZipFile(r"device_dump/SystemUI.apk")
d=z.read("classes2.dex")
g=lambda off: struct.unpack_from("<I",d,off)[0]
sid_o=g(0x3C); tid_o=g(0x44); cdf_n,cdf_o=g(0x60),g(0x64)
def uleb(b,o):
    r=0;s=0
    while True:
        x=b[o];o+=1;r|=(x&0x7f)<<s;s+=7
        if not x&0x80: break
    return r,o
def string(i):
    off=g(sid_o+4*i)
    _,o=uleb(d,off)
    return d[o:d.index(b"\0",o)].decode("utf-8","replace")
def typ(i): return string(g(tid_o+4*i))
print("n",cdf_n,"o",hex(cdf_o),"sample type0",typ(0))
for c in range(5):
    off=cdf_o+32*c
    print(c, hex(g(off)), repr(typ(g(off))))
