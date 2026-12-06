import zipfile, struct
apk = r"device_dump/SystemUI.apk"
TARGETS = ["Lcom/vivo/systemui/battery/VivoBatteryMeterView;",
           "Lcom/android/systemui/statusbar/pipeline/wifi/ui/view/ModernStatusBarWifiView;",
           "Lcom/android/systemui/statusbar/pipeline/mobile/ui/view/ModernStatusBarMobileView;",
           "Lcom/android/systemui/statusbar/pipeline/shared/ui/view/ModernStatusBarView;",
           "Lcom/android/systemui/statusbar/StatusBarIconView;",
           "Lcom/android/systemui/battery/BatteryMeterView;"]
def uleb(b,o):
    r=0;s=0
    while True:
        x=b[o];o+=1;r|=(x&0x7f)<<s;s+=7
        if not x&0x80: break
    return r,o
def parse(data, tag):
    if data[:4]!=b"dex\n": return
    h=struct.unpack_from("<20I", data, 32)
    sid_o=h[7]; tid_o=h[9]; pid_o=h[11]; mid_o=h[15]; cdf_n,cdf_o=h[16],h[17]
    def string(i):
        off=struct.unpack_from("<I",data,sid_o+4*i)[0]
        n,o=uleb(data,off)
        return data[o:data.index(b"\0",o)].decode("utf-8","replace")
    def typ(i): return string(struct.unpack_from("<I",data,tid_o+4*i)[0])
    def proto(i):
        so,ro,po=struct.unpack_from("<III",data,pid_o+12*i)
        ret=typ(ro)
        if not po: return "()"+ret
        n=struct.unpack_from("<I",data,po)[0]
        tps=[typ(struct.unpack_from("<H",data,po+4+2*k)[0]) for k in range(n)]
        return "("+",".join(tps)+")"+ret
    def method(i):
        c,p,n=struct.unpack_from("<HHI",data,mid_o+8*i)
        return string(n)+proto(p)
    for c in range(cdf_n):
        off=cdf_o+32*c
        cname=typ(struct.unpack_from("<I",data,off)[0])
        if cname not in TARGETS: continue
        print("\n==",tag,cname,"super=",typ(struct.unpack_from("<I",data,off+8)[0]))
        sf_off=struct.unpack_from("<I",data,off+24)[0]
        if not sf_off: continue
        o=sf_off; sizes=[]
        for _ in range(4): v,o=uleb(data,o); sizes.append(v)
        for _ in range(sizes[0]+sizes[1]):
            v,o=uleb(data,o); v,o=uleb(data,o)
        for grp in (2,3):
            idx=0
            for _ in range(sizes[grp]):
                diff,o=uleb(data,o); acc,o=uleb(data,o); code,o=uleb(data,o)
                idx+=diff
                print("  M",method(idx))
z=zipfile.ZipFile(apk)
for n in sorted(z.namelist()):
    if n.startswith("classes") and n.endswith(".dex"):
        parse(z.read(n), n)
