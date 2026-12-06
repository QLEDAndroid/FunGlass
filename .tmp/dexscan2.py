import zipfile, struct
apk = r"device_dump/SystemUI.apk"
TARGETS = ["Lcom/vivo/systemui/battery/VivoBatteryMeterView;",
           "Lcom/android/systemui/battery/BatteryMeterView;",
           "Lcom/android/systemui/statusbar/pipeline/wifi/ui/view/ModernStatusBarWifiView;",
           "Lcom/android/systemui/statusbar/pipeline/mobile/ui/view/ModernStatusBarMobileView;",
           "Lcom/android/systemui/statusbar/StatusBarIconView;"]
def uleb(b,o):
    r=0;s=0
    while True:
        x=b[o];o+=1;r|=(x&0x7f)<<s;s+=7
        if not x&0x80: break
    return r,o
def parse(data, tag):
    if data[:4]!=b"dex\n": return
    g=lambda off: struct.unpack_from("<I",data,off)[0]
    sid_n,sid_o=g(0x38),g(0x3C)
    tid_o=g(0x44); pid_n,pid_o=g(0x48),g(0x4C)
    fid_n,fid_o=g(0x50),g(0x54)
    mid_n,mid_o=g(0x58),g(0x5C)
    cdf_n,cdf_o=g(0x60),g(0x64)
    def string(i):
        off=g(sid_o+4*i)
        n,o=uleb(data,off)
        return data[o:data.index(b"\0",o)].decode("utf-8","replace")
    def typ(i): return string(g(tid_o+4*i))
    def proto(i):
        so,ro,po=struct.unpack_from("<III",data,pid_o+12*i)
        ret=typ(ro)
        if not po: return "()"+ret
        n,o=uleb(data,po)
        tps=[]
        for _ in range(n):
            v,o=uleb(data,o); tps.append(typ(v))
        return "("+",".join(tps)+")"+ret
    def field(i):
        c,t,n=struct.unpack_from("<HHI",data,fid_o+8*i)
        return typ(t)+" "+string(n)
    def method(i):
        c,p,n=struct.unpack_from("<HHI",data,mid_o+8*i)
        return string(n)+proto(p)
    for c in range(cdf_n):
        off=cdf_o+32*c
        cname=typ(g(off))
        if cname not in TARGETS: continue
        print("\n==",tag,cname,"super=",typ(g(off+8)))
        cf_off=g(off+24)
        if not cf_off: continue
        o=cf_off; sizes=[]
        for _ in range(4): v,o=uleb(data,o); sizes.append(v)
        print("  FIELDS:")
        for grp in (0,1):
            idx=0
            for _ in range(sizes[grp]):
                diff,o=uleb(data,o); acc,o=uleb(data,o)
                idx+=diff
                print("   ",field(idx))
        print("  METHODS:")
        for grp in (2,3):
            idx=0
            for _ in range(sizes[grp]):
                diff,o=uleb(data,o); acc,o=uleb(data,o); code,o=uleb(data,o)
                idx+=diff
                print("   ",method(idx))
z=zipfile.ZipFile(apk)
for n in sorted(z.namelist()):
    if n.startswith("classes") and n.endswith(".dex"):
        parse(z.read(n), n)


