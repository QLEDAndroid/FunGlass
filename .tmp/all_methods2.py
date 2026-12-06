import struct, zipfile

def uleb(b, o):
    r=0; s=0
    while True:
        x=b[o]; o+=1; r|=(x&0x7f)<<s; s+=7
        if not(x&0x80): return r,o

def mutf8(b,o):
    n,o=uleb(b,o); out=[]
    for _ in range(n):
        c=b[o]; o+=1
        if c<0x80: out.append(chr(c))
        elif c>>5==0b110:
            c2=b[o]; o+=1; out.append(chr(((c&0x1f)<<6)|(c2&0x3f)))
        else:
            c2=b[o]; c3=b[o+1]; o+=2; out.append(chr(((c&0xf)<<12)|((c2&0x3f)<<6)|(c3&0x3f)))
    return ''.join(out),o

class Dex:
    def __init__(self,b):
        self.b=b
        h=struct.unpack_from('<20I',b,0x38)
        (ss,so,ts,to,ps,po,fs,fo,ms,mo,cs,co)=h[:12]
        self.s=[]
        for i in range(ss):
            o=struct.unpack_from('<I',b,so+4*i)[0]; s,_=mutf8(b,o); self.s.append(s)
        self.t=[struct.unpack_from('<I',b,to+4*i)[0] for i in range(ts)]
        self.cs=cs; self.co=co; self.fo=fo; self.mo=mo
        self.m=[struct.unpack_from('<HHI',b,mo+8*i)[2] for i in range(ms)]
    def tn(self,i): return self.s[self.t[i]]
    def find(self, exact):
        for i in range(self.cs):
            off=self.co+32*i
            ci=struct.unpack_from('<I',self.b,off)[0]
            if self.tn(ci)==exact: return off
    def members(self, off):
        b=self.b
        ci,acc,sup,ifs,src,ann,cdo,sv=struct.unpack_from('<8I',b,off)
        res={'super':self.s[self.t[sup]] if sup!=0xffffffff else None,'methods':[]}
        if cdo==0: return res
        o=cdo
        sf,o=uleb(b,o); inf,o=uleb(b,o); dm,o=uleb(b,o); vm,o=uleb(b,o)
        idx=0
        for _ in range(sf+inf):
            d,o=uleb(b,o); a,o=uleb(b,o); idx+=d
            fidx=struct.unpack_from('<HHI',b,self.fo+8*idx)[2]
        for kind,cnt in (('d',dm),('v',vm)):
            idx=0
            for _ in range(cnt):
                d,o=uleb(b,o); a,o=uleb(b,o); co2,o=uleb(b,o); idx+=d
                if idx>=len(self.m): raise SystemExit('over')
                ni=self.m[idx]
                res['methods'].append((kind,self.s[ni],hex(a),co2))
        return res

targets = [
 'Lcom/vivo/systemui/qs/paneltile/PanelTileView;',
 'Lcom/android/systemui/statusbar/notification/row/NotificationBackgroundView;',
 'Lcom/vivo/systemui/qs/tileimpl/QSTileBaseView;',
 'Lcom/vivo/systemui/qs/tileimpl/QSTileView;',
 'Lcom/android/systemui/qs/tileimpl/QSTileViewImpl;',
 'Lcom/android/systemui/qs/QuickQSPanel;',
 'Lcom/android/systemui/plugins/qs/QSTileView;',
]
with zipfile.ZipFile('device_dump/SystemUI.apk') as z:
    for name in z.namelist():
        if not name.endswith('.dex'): continue
        d=Dex(z.read(name))
        for cn in targets:
            off=d.find(cn)
            if off is None: continue
            r=d.members(off)
            print(f'=== {cn} ({name}) super={r["super"]}')
            for m in r['methods']:
                print(f'  {m[0]} {m[1]} acc={m[2]} code=0x{m[3]:x}')



