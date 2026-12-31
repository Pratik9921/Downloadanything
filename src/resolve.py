import sys, json, time
from yt_dlp import YoutubeDL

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
    choices={}
    for f in formats:
        w,h=f.get('width') or 0,f.get('height') or 0
        quality=min(w,h) if w and h else h
        split=f.get('acodec')=='none'
        if f.get('vcodec')=='none' or (split and not audio):continue
        if f.get('ext')!='mp4' and not (split and f.get('ext')=='webm'):continue
        if h in choices and (split or 'audio' not in choices[h]):continue
        title=str(info.get('title') or 'Public video')[:56]
        label=(str(quality)+'p' if quality else 'Original')
        video_size=f.get('filesize') or f.get('filesize_approx') or 0
        audio_size=(audio.get('filesize') or audio.get('filesize_approx') or 0) if split else 0
        size=video_size+audio_size if video_size and (not split or audio_size) else 0
        c=dict(url=f['url'],label=label,title=title,width=w,height=h,size=size,quality=quality,verify=split or bool(f.get('acodec')),headers=headers(f))
        if split:c.update(audio=audio['url'],audioHeaders=headers(audio),convert=audio.get('ext')=='webm')
        choices[h]=c
    for h in sorted(choices,reverse=True):yield choices[h]

if __name__=='__main__':
    opts=dict(quiet=True,no_warnings=True,noplaylist=True,playlistend=5,skip_download=True,cachedir=False,socket_timeout=12,retries=1,extractor_retries=1,js_runtimes={'quickjs':{'path':sys.argv[1]}},ignore_no_formats_error=True)
    from yt_dlp.utils import DownloadError
    for attempt in range(2):
        try:
            with YoutubeDL(opts) as y:
                data=y.extract_info(sys.argv[2],download=False)
                print(json.dumps(list(clips(data))[:36]))
            break
        except DownloadError as exc:
            transient=('connection aborted','connection reset','software caused','timed out','temporary failure','remote end closed')
            if attempt or not any(msg in str(exc).lower() for msg in transient):
                raise
            time.sleep(0.7)
