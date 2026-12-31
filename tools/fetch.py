"""Download pinned build inputs and verify before use."""
from pathlib import Path
import hashlib, subprocess, json
cache = Path('.cache')
cache.mkdir(exist_ok=True)
maven = 'https://repo.maven.apache.org/maven2/'
google = 'https://dl.google.com/android/repository/'
base = maven+'io/github/junkfood02/youtubedl-android/'
urls = {
 'library.aar': base+'library/0.18.1/library-0.18.1.aar',
 'ff.aar': base+'ffmpeg/0.18.1/ffmpeg-0.18.1.aar',
 'jna.aar': maven+'net/java/dev/jna/jna/5.17.0/jna-5.17.0.aar',
 'ecj.jar': maven+'org/eclipse/jdt/ecj/3.36.0/ecj-3.36.0.jar',
 'platform-35_r02.zip': google+'platform-35_r02.zip',
 'build-tools_r35_linux.zip': google+'build-tools_r35_linux.zip',
}
packages={'video.zip':'yt-dlp/2026.12.12','ejs.zip':'yt-dlp-ejs/0.9.0'}
for line in Path('tools/SHA256SUMS').read_text().splitlines():
    digest,name=line.split()
    file=cache/name
    if not file.exists():
        if name in packages:
            data=json.loads(subprocess.check_output(['curl','-fsSL','--retry','2','https://pypi.org/pypi/'+packages[name]+'/json']))
            url=next(v['url'] for v in data['urls'] if v['digests']['sha256']==digest)
        else:
            url=urls[name]
        subprocess.run(['curl','-fSL','--retry','2',url,'-o',str(file)+'.part'],check=True)
        Path(str(file)+'.part').replace(file)
    if hashlib.sha256(file.read_bytes()).hexdigest()!=digest:
        raise SystemExit(f'Checksum mismatch. Remove {file} and retry.')
