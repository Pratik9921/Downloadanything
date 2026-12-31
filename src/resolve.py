import sys, json, time, contextlib
import os, re
from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadError

def headers(f):
    return {k:v for k,v in (f.get('http_headers') or {}).items() if k.lower() in ('user-agent','referer','origin') and '\r' not in v and '\n' not in v}

def is_h264(f):
    v=(f.get('vcodec') or '').lower()
    return not v or v.startswith(('avc1','avc','h264'))

def is_exotic_video(f):
    v=(f.get('vcodec') or '').lower()
    return v.startswith(('av01','av1','vp9','vp09','vp8','hev1','hvc1'))

def is_aac(f):
    a=(f.get('acodec') or '').lower()
    return not a or a.startswith(('mp4a','aac'))

def est_size(f, duration):
    exact = f.get('filesize') or f.get('filesize_approx') or 0
    if exact: return int(exact), False
    br = f.get('tbr') or f.get('vbr') or f.get('abr') or 0
    if br and duration:
        return int(br * 1000.0 * duration / 8.0), True
    return 0, True

def clips(info):
    if not info or info.get('has_drm') or info.get('is_live'):return
    if 'entries' in info:
        for item in info['entries'] or []:
            yield from clips(item)
        return
    duration = int(info.get('duration') or 0)
    author = str(info.get('uploader') or info.get('channel') or '')
    channel_id = str(info.get('channel_id') or '')
    thumb = str(info.get('thumbnail') or '')
    vid = str(info.get('id') or '')
    source_url = str(info.get('webpage_url') or info.get('original_url') or '')
    now_ms = int(time.time() * 1000)
    raw_formats=list(reversed(info.get('formats') or [info]))
    formats=[f for f in raw_formats if (f.get('url') or '').startswith('https://') and not f.get('has_drm') and f.get('protocol','https')=='https' and not f.get('fragments')]
    hls_master = next((f['url'] for f in raw_formats if (f.get('url') or '').startswith('https://') and not f.get('has_drm') and f.get('protocol') in ('m3u8','m3u8_native') and f.get('manifest_url') is None), '')
    if not hls_master:
        hls_master = next((f.get('manifest_url') for f in raw_formats if (f.get('manifest_url') or '').startswith('https://') and not f.get('has_drm') and '.m3u8' in (f.get('manifest_url') or '')), '')
    audio=next((a for a in formats if a.get('vcodec')=='none' and a.get('acodec') not in (None,'none') and a.get('ext') in ('m4a','mp4','aac') and is_aac(a)),None)
    if not audio:audio=next((a for a in formats if a.get('vcodec')=='none' and a.get('acodec') not in (None,'none') and a.get('ext') in ('m4a','mp4','aac')),None)
    if not audio:audio=next((a for a in formats if a.get('vcodec')=='none' and a.get('acodec') not in (None,'none') and a.get('ext')=='webm'),None)
    audio_needs_convert=bool(audio and (audio.get('ext')=='webm' or not is_aac(audio)))
    audio_size, audio_approx = est_size(audio, duration) if audio else (0, True)
    playlists=[f for f in raw_formats if (f.get('url') or '').startswith('https://') and not f.get('has_drm') and f.get('protocol') in ('m3u8','m3u8_native') and f.get('vcodec')!='none' and f.get('acodec')!='none']
    choices={}
    ranks={}
    compat={}
    for f in formats+playlists:
        hls=f.get('protocol') in ('m3u8','m3u8_native')
        w,h=f.get('width') or 0,f.get('height') or 0
        quality=min(w,h) if w and h else h
        split=f.get('acodec')=='none'
        if f.get('vcodec')=='none' or (split and not audio):continue
        if not hls and f.get('ext')!='mp4' and not (split and f.get('ext')=='webm'):continue
        playable_video=hls or (f.get('ext')=='mp4' and not is_exotic_video(f))
        playable_audio=hls or (is_aac(f) if not split else not audio_needs_convert)
        # Prefer standard H.264/AAC combined MP4 so stock Android players always play it.
        key=(w,h)
        rank=(not hls, not split, is_h264(f), playable_audio, f.get('ext')=='mp4', f.get('fps') or 0, f.get('vbr') or f.get('tbr') or 0)
        if key in ranks and rank<=ranks[key]:continue
        ranks[key]=rank
        compat[key]=1 if playable_video else 0
        title=str(info.get('title') or 'Public video')[:80]
        label=(str(quality)+'p' if quality else 'Original')
        video_size, v_approx = est_size(f, duration)
        a_sz = audio_size if split else 0
        size=video_size+a_sz if video_size and (not split or a_sz) else 0
        size_approx = v_approx or (split and audio_approx)
        needs_convert=bool(split and audio_needs_convert)
        c=dict(url=f['url'],label=label,title=title,author=author,channelId=channel_id,duration=duration,thumb=thumb,videoId=vid,sourceUrl=source_url,resolvedAt=now_ms,width=w,height=h,size=size,sizeApprox=size_approx,quality=quality,verify=split or bool(f.get('acodec')),headers=headers(f))
        if hls_master:c['hlsUrl']=hls_master
        if f.get('vcodec'):c['vcodec']=str(f['vcodec'])
        if f.get('acodec'):c['acodec']=str(f['acodec'])
        if hls:c.update(hls=True,verify=True)
        if split:c.update(audio=audio['url'],audioHeaders=headers(audio),convert=needs_convert)
        if not split and not is_aac(f) and f.get('acodec') not in (None,'none'):
            c['convert']=True
        if audio:
            c.update(sound=audio['url'],soundHeaders=headers(audio),soundSize=audio_size)
        choices[key]=c
    yield from sorted(choices.values(),key=lambda f:(compat.get((f['width'],f['height']),1), f['width']*f['height'] or f['quality']**2, f['quality']),reverse=True)

_IE_CACHE={}
_SITE_IES=(
    (('youtube.com','youtu.be','youtube-nocookie.com'),'yt_dlp.extractor.youtube','YoutubeIE'),
    (('instagram.com','instagr.am'),'yt_dlp.extractor.instagram','InstagramIE'),
    (('facebook.com','fb.com'),'yt_dlp.extractor.facebook','FacebookIE'),
    (('tiktok.com',),'yt_dlp.extractor.tiktok','TikTokIE'),
    (('twitter.com','x.com'),'yt_dlp.extractor.twitter','TwitterIE'),
    (('reddit.com','redd.it'),'yt_dlp.extractor.reddit','RedditIE'),
    (('vimeo.com',),'yt_dlp.extractor.vimeo','VimeoIE'),
    (('dailymotion.com','dai.ly'),'yt_dlp.extractor.dailymotion','DailymotionIE'),
    (('pinterest.com','pinterest.in','pinterest.co.uk'),'yt_dlp.extractor.pinterest','PinterestIE'),
)

def _load_ie(module,name):
    key=(module,name)
    if key not in _IE_CACHE:
        try:
            mod=__import__(module,fromlist=[name])
            _IE_CACHE[key]=getattr(mod,name)
        except Exception:
            _IE_CACHE[key]=None
    return _IE_CACHE[key]

def _match_ie(host):
    for domains,mod,name in _SITE_IES:
        if any(host==d or host.endswith('.'+d) for d in domains):
            return _load_ie(mod,name)
    return None

def single_session(ie_cls,opts):
    session=YoutubeDL(opts,auto_init=False)
    session.add_info_extractor(ie_cls())
    return session

def youtube_session(opts):
    cls=_load_ie('yt_dlp.extractor.youtube','YoutubeIE')
    return single_session(cls,opts) if cls else YoutubeDL(opts)

def lookup(js, url, fast=True):
    from urllib.parse import urlparse
    cache_dir=os.getenv('LOCALCLIP_CACHE') or False
    opts=dict(quiet=True,no_color=True,format='bv*+ba/b',merge_output_format='mp4',no_warnings=True,noplaylist=True,playlistend=5,skip_download=True,cachedir=cache_dir,socket_timeout=8,retries=1,extractor_retries=1,js_runtimes={'quickjs':{'path':js}},ignore_no_formats_error=True,check_formats=False)
    host=(urlparse(url).hostname or '').lower()
    youtube=any(host==d or host.endswith('.'+d) for d in ('youtube.com','youtu.be','youtube-nocookie.com'))
    ie_cls=_match_ie(host) if fast else None
    direct_yt=youtube and fast and re.fullmatch(r'https://www[.]youtube[.]com/watch[?]v=[a-zA-Z0-9_-]{11}',url)
    direct_ie=None
    if direct_yt:
        direct_ie=_load_ie('yt_dlp.extractor.youtube','YoutubeIE')
    elif fast and not youtube and ie_cls is not None:
        direct_ie=ie_cls
    if youtube and fast:
        # Use verified working JS-less, PO-token-free clients (visionos up to 4K + ios_producer H.264/AAC up to 1080p).
        opts.update(extractor_args={'youtube':{'player_client':['visionos','ios_producer'],'skip':['translated_subs','dash'],'player_skip':['initial_data']}},check_formats=False,socket_timeout=5,extractor_retries=0,retries=0)
    elif fast:
        opts.update(socket_timeout=7,extractor_retries=0,retries=0)
    for attempt in range(2):
        try:
            if direct_yt:
                ctx=youtube_session(opts)
            elif direct_ie is not None:
                ctx=single_session(direct_ie,opts)
            else:
                ctx=YoutubeDL(opts)
            with ctx as y:
                found=list(clips(y.extract_info(url,download=False)))[:36]
            break
        except DownloadError as exc:
            if fast and (youtube or direct_ie is not None):return lookup(js,url,False)
            transient=('connection aborted','connection reset','software caused','timed out','temporary failure','remote end closed')
            if attempt or not any(msg in str(exc).lower() for msg in transient):
                raise
            time.sleep(0.4)
    if fast and not found and (youtube or direct_ie is not None):return lookup(js,url,False)
    return found

def serve(js):
    # Preload the YouTube extractor before the first paste. No network or shared cookies.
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
