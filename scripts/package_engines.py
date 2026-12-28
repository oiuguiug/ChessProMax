import os, zipfile, hashlib, json
OUT = "/tmp/out"
RELEASE_DIR = "engine_release"
os.makedirs(RELEASE_DIR, exist_ok=True)
def sha(p):
    h = hashlib.sha256()
    with open(p, 'rb') as f:
        for b in iter(lambda: f.read(65536), b''):
            h.update(b)
    return h.hexdigest()
for name in os.listdir(OUT):
    p = os.path.join(OUT, name)
    if os.path.isfile(p) and os.access(p, os.X_OK):
        zpath = os.path.join(RELEASE_DIR, name + ".zip")
        with zipfile.ZipFile(zpath, 'w', zipfile.ZIP_DEFLATED) as z:
            z.write(p, arcname=name)
        print(name, os.path.getsize(zpath), sha(zpath))
