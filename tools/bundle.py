import zipfile, pathlib, posixpath
z=zipfile.ZipFile('assets/py.zip')
with zipfile.ZipFile('assets/runtime.zip','w',8) as out:
 for f in z.infolist():
  n=f.filename
  if f.is_dir() or '__pycache__' in n:continue
  while f.external_attr>>28==10:
   dest=posixpath.normpath(posixpath.join(posixpath.dirname(f.filename),z.read(f).decode()))
   if dest not in z.namelist():break
   f=z.getinfo(dest)
  if f.external_attr>>28!=10:out.writestr(n,z.read(f))
 for p in pathlib.Path('mods').rglob('*'):
  if p.is_file() and '__pycache__' not in p.parts and '.data/' not in str(p):out.write(p,str(p))
