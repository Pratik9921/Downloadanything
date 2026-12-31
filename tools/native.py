import zipfile,pathlib,subprocess,re,posixpath
z=zipfile.ZipFile('ff.zip')
out=zipfile.ZipFile('assets/merge.zip','w',8)
p=pathlib.Path('native');p.mkdir(exist_ok=True)
seen=set()
def load(f):
 for dep in re.findall(r'NEEDED.*?\[(.*?)\]',subprocess.check_output(['readelf','-d',f],text=True)):
  if dep in seen:continue
  seen.add(dep)
  if dep in ['libc.so','libm.so','libdl.so','liblog.so','libandroid.so','libmediandk.so','libOpenSLES.so','libz.so','libvulkan.so']:continue
  name='usr/lib/'+dep
  if name not in z.namelist():
   with zipfile.ZipFile('assets/runtime.zip') as rt: rt.getinfo(name)
   continue
  while z.getinfo(name).external_attr>>28==10:name='usr/lib/'+z.read(name).decode()
  (p/dep).write_bytes(z.read(name));out.write(p/dep,dep);load(p/dep)
load('lib/arm64-v8a/libffmpeg.so')
out.close();print(len(seen))
