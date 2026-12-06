path = 'ROADMAP.md'
s = open(path, encoding='utf-8-sig').read()
lines = s.split('\n')
out = []
for line in lines:
    if line.startswith('- [ ] Tune status bar padding'):
        out.append('- [x] iOS 27 battery rounded rectangle (3.5dp radius, 25dp x 12.5dp) + crisp `#FFFFFFFF` Wi-Fi tint')
        out.append(line)
    elif line.startswith('- [ ] Hook Vivo Funtouch OS 15 Quick Settings tile containers'):
        out.append('- [x] Hook Vivo Funtouch OS 15 Quick Settings tile containers (active & inactive states) \u2014 `PanelTileView`, `QSTileView`, `QSTileBaseView`, `QSTileViewImpl`')
    elif line.startswith('- [ ] Apply Liquid Glass `LayerDrawable`'):
        out.append('- [x] Apply Liquid Glass `LayerDrawable` (translucent dark fill, Apple 33dp tile radius, `1dp` top specular rim) + 23dp notification cards (`NotificationBackgroundView`)')
        out.append('- [ ] Evaluate AGSL single-pass glass shader (QWEA0) for API 35')
    else:
        out.append(line)
open(path,'w',encoding='utf-8').write('\n'.join(out))
print('roadmap ok')
