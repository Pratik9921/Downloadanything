import sys, json, time, contextlib
import os, re
from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadError

def headers(f):
    return {k:v for k,v in (f.get('http_headers') or {}).items() if k.lower() in ('user-agent','referer','origin') and '\r' not in v and '\n' not in v}

def clips(info):
    if not info or info.get('has_drm') or info.get('is_live'):return
    if 'entries' in info:
        for item in info['entries'] or []:
            yield from clips(item)
        return
    formats=[f for f in reversed(info.get('formats') or [info]) if (f.get('url') or '').startswith('https://') and not f.get('has_drm') and f.get('protocol','https')=='https' and not f.get('fragments')]
    audio=next((a for a in formats if a.get('vcodec')=='none' and a.get('acodec')!='none' and a.get('ext') in ('m4a','mp4','aac')),None)
    if not audio:audio=next((a for a in formats if a.get('vcodec')=='none' and a.get('acodec')!='none' and a.get('ext')=='webm'),None)
    playlists=[f for f in reversed(info.get('formats') or []) if (f.get('url') or '').startswith('https://') and not f.get('has_drm') and f.get('protocol') in ('m3u8','m3u8_native') and f.get('vcodec')!='none' and f.get('acodec')!='none']
    choices={}
    ranks={}
    for f in formats+playlists:
        hls=f.get('protocol') in ('m3u8','m3u8_native')
        w,h=f.get('width') or 0,f.get('height') or 0
        quality=min(w,h) if w and h else h
        split=f.get('acodec')=='none'
        if f.get('vcodec')=='none' or (split and not audio):continue
        if not hls and f.get('ext')!='mp4' and not (split and f.get('ext')=='webm'):continue
        # Compare resolution before frame rate. Prefer a combined file at equal resolution.
        key=(w,h)
        rank=(not hls,not split, f.get('fps') or 0, f.get('vbr') or f.get('tbr') or 0)
        if key in ranks and rank<=ranks[key]:continue
        ranks[key]=rank
        title=str(info.get('title') or 'Public video')[:56]
        label=(str(quality)+'p' if quality else 'Original')
        video_size=f.get('filesize') or f.get('filesize_approx') or 0
        audio_size=(audio.get('filesize') or audio.get('filesize_approx') or 0) if split else 0
        size=video_size+audio_size if video_size and (not split or audio_size) else 0
        c=dict(url=f['url'],label=label,title=title,width=w,height=h,size=size,quality=quality,verify=split or bool(f.get('acodec')),headers=headers(f))
        if hls:c.update(hls=True,verify=True)
        if split:c.update(audio=audio['url'],audioHeaders=headers(audio),convert=audio.get('ext')=='webm')
        if audio:
            c.update(sound=audio['url'],soundHeaders=headers(audio),soundSize=audio.get('filesize') or audio.get('filesize_approx') or 0)
        choices[key]=c
    yield from sorted(choices.values(),key=lambda f:(f['width']*f['height'] or f['quality']**2,f['quality']),reverse=True)

def youtube_session(opts):
    from yt_dlp.extractor.youtube import YoutubeIE
    session=YoutubeDL(opts,auto_init=False)
    session.add_info_extractor(YoutubeIE())
    return session

def lookup(js, url, fast=True):
    from urllib.parse import urlparse
    opts=dict(quiet=True,format='bv*+ba/b',merge_output_format='mp4',no_warnings=True,noplaylist=True,playlistend=5,skip_download=True,cachedir=False,socket_timeout=12,retries=1,extractor_retries=1,js_runtimes={'quickjs':{'path':js}},ignore_no_formats_error=True)
    host=urlparse(url).hostname or ''
    youtube=any(host==d or host.endswith('.'+d) for d in ('youtube.com','youtu.be','youtube-nocookie.com'))
    direct=youtube and fast and re.fullmatch(r'https://www[.]youtube[.]com/watch[?]v=[a-zA-Z0-9_-]{11}',url)
    if youtube:
        # Keep webpage, configs and all supported renditions even on the first pass.
        if fast:
            opts.update(extractor_args={'youtube':{'skip':['translated_subs','dash'],'player_skip':['initial_data']}},check_formats=False,socket_timeout=5,extractor_retries=0,retries=0)
        if os.getenv('LOCALCLIP_CACHE'):
            opts['cachedir']=os.environ['LOCALCLIP_CACHE']
    for attempt in range(2):
        try:
            with (youtube_session(opts) if direct else YoutubeDL(opts)) as y:
                found=list(clips(y.extract_info(url,download=False)))[:36]
            break
        except DownloadError as exc:
            if youtube and fast:return lookup(js,url,False)
            transient=('connection aborted','connection reset','software caused','timed out','temporary failure','remote end closed')
            if attempt or not any(msg in str(exc).lower() for msg in transient):
                raise
            time.sleep(0.7)
    if youtube and fast and not found:return lookup(js,url,False)
    return found

def serve(js):
    # Preload the single-site extractor before the first paste. No network or shared cookies.
    try:
        with contextlib.redirect_stdout(sys.stderr), youtube_session(dict(quiet=True,no_warnings=True)):
            pass
    except Exception:
        pass
    # One URL per input line, one JSON array per output line. Exits when the app closes stdin.
    for line in sys.stdin:
        url=line.strip()
        if not url:continue
        try:
            with contextlib.redirect_stdout(sys.stderr):
                found=lookup(js,url)
        except Exception:
            print('lookup failed',file=sys.stderr,flush=True)
            found=[]
        print(json.dumps(found),flush=True)

if __name__=='__main__':
    serve(sys.argv[1])
