import zipfile,struct
apk=r"device_dump/SystemUI.apk"
z=zipfile.ZipFile(apk)
data=z.read("classes2.dex")
g=lambda o: struct.unpack_from("<I",data,o)[0]
sid_o=g(0x3C); tid_n,tid_o=g(0x40),g(0x44); pid_n,pid_o=g(0x48),g(0x4C); mid_o=g(0x5C); cdf_n,cdf_o=g(0x60),g(0x64)
def uleb(o):
    r=0;s=0
    while True:
        x=data[o];o+=1;r|=(x&0x7f)<<s;s+=7
        if not x&0x80:return r,o
def string(i):
    off=g(sid_o+4*i); n,o=uleb(off)
    if n>200: return "<bad>"
    return data[o:o+n].decode("utf-8","replace")
def typ(i): return string(g(tid_o+4*i))
def proto(i):
    so,ro,po=struct.unpack_from("<III",data,pid_o+12*i)
    ret=typ(ro); n,o=uleb(po); tps=[typ(struct.unpack_from("<H",data,o+2*k)[0]) for k in range(n)]
    return "("+",".join(tps)+")"+ret
tgt="Lcom/vivo/systemui/battery/VivoBatteryMeterView;"
for c in range(cdf_n):
    off=cdf_o+32*c
    if typ(g(off))!=tgt: continue
    print("FOUND", typ(struct.unpack_from("<H",data,mid_o+8*0)[0]))
    sf=g(off+24); o=sf; sizes=[]
    for _ in range(4): v,o=uleb(o); sizes.append(v)
    for _ in range(sizes[0]+sizes[1]):
        v,o=uleb(o); v,o=uleb(o)
    for grp in (2,3):
        idx=0
        for _ in range(sizes[grp]):
            d,o=uleb(o); a,o=uleb(o); co,o=uleb(o)
            idx+=d
            c2,p,n=struct.unpack_from("<HHI",data,mid_o+8*idx)
            if string(n)=="onBatteryLevelChanged": print(string(n)+proto(p))
