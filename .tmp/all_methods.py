import sys
sys.argv=['x']
exec(open('device_dump/phase2_inspect.py',encoding='utf-8-sig').read().split("subs = [")[0])
import zipfile
targets = {
 'Lcom/vivo/systemui/qs/paneltile/PanelTileView;',
 'Lcom/android/systemui/statusbar/notification/row/NotificationBackgroundView;',
 'Lcom/vivo/systemui/qs/tileimpl/QSTileBaseView;',
 'Lcom/vivo/systemui/qs/tileimpl/QSTileView;',
 'Lcom/android/systemui/qs/tileimpl/QSTileViewImpl;',
}
with zipfile.ZipFile('device_dump/SystemUI.apk') as z:
    for name in z.namelist():
        if not name.endswith('.dex'): continue
        d=Dex(z.read(name))
        for i in range(d.cs):
            off=d.co+32*i
            ci=struct.unpack_from('<I',d.b,off)[0]
            cn=d.tn(ci)
            if cn in targets:
                r=d.members(off)
                print(f'=== {cn} ({name}) super={r["super"]}')
                for m in r['methods']:
                    print(f'  {m[0]} {m[1]} {m[2]} code=0x{m[3]:x}')


