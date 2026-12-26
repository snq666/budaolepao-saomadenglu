import sys, zipfile

base, dex, out = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(base, 'r') as zin, zipfile.ZipFile(out, 'w') as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        if item.filename == 'classes.dex':
            continue
        zout.writestr(item, data)
    with open(dex, 'rb') as f:
        zout.writestr('classes.dex', f.read(), zipfile.ZIP_DEFLATED)
print('wrote', out)
