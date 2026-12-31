from resolve import clips
audio = dict(url="https://cdn.example.org/a.m4a", vcodec="none", acodec="aac", ext="m4a", filesize=50000)
video = dict(url="https://cdn.example.org/v.mp4", width=1080, height=1920, acodec="none", vcodec="h264", ext="mp4", filesize=1000000)
direct = dict(video, url="https://cdn.example.org/va.mp4", acodec="aac")
items = list(clips(dict(formats=[video, audio])))
assert len(items)==1 and items[0]['label']=='1080p' and items[0]['size']==1050000
assert items[0]['audio']==audio['url'] and items[0]['verify']
for formats in [[direct,video,audio],[audio,video,direct]]:
    items=list(clips(dict(formats=formats)))
    assert len(items)==1 and items[0]['url']==direct['url'] and 'audio' not in items[0]
assert not list(clips(dict(formats=[video])))
assert not list(clips(dict(formats=[audio,dict(video,has_drm=True)])))
print('Portrait sizing, combined track preference and split audio checks passed')
small=dict(direct,url="https://cdn.example.org/low.mp4",height=720,width=1280)
large=dict(video,url="https://cdn.example.org/large.mp4",height=2160,width=3840)
items=list(clips(dict(formats=[small,audio,large,direct])))
assert [v['quality'] for v in items]==[2160,1080,720]
assert all(v['sound']==audio['url'] for v in items)
assert items[1]['url']==direct['url'] and 'audio' not in items[1]
assert items[0]['audio']==audio['url']
assert 'sound' not in list(clips(dict(formats=[direct])))[0]
print('Best available resolution, independent audio and combined MP4 fallback passed')
playlist = dict(direct, url='https://example.org/1080/index.m3u8', protocol='m3u8_native')
assert list(clips(dict(formats=[playlist])))[0]['hls']
assert not list(clips(dict(formats=[dict(playlist,has_drm=True)])))
assert not list(clips(dict(formats=[dict(playlist,acodec='none')])))
assert list(clips(dict(formats=[playlist,direct])))[0]['url']==direct['url']
assert list(clips(dict(formats=[playlist],age_limit=18)))[0]['hls']
print('Playlist ranking and metadata checks passed')
