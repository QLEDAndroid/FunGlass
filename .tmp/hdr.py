import zipfile, struct
apk = r"device_dump/SystemUI.apk"
z=zipfile.ZipFile(apk)
data=z.read("classes2.dex")
g=lambda off: struct.unpack_from("<I",data,off)[0]
print([hex(g(o)) for o in (0x38,0x3C,0x40,0x44,0x48,0x4C,0x50,0x54,0x58,0x5C,0x60,0x64,0x68)])
print("header_size",g(0x20),"endian",hex(g(0x24)))
