import zipfile
z=zipfile.ZipFile(r"device_dump/SystemUI.apk")
for n in sorted(z.namelist()):
    if n.endswith(".dex"):
        d=z.read(n)
        for s in [b"pipeline/wifi/ui/view/ModernStatusBarWifiView",b"pipeline/mobile/ui/view/ModernStatusBarMobileView",b"vivo/systemui/battery/VivoBatteryMeterView"]:
            print(n, s.decode(), d.find(s))
