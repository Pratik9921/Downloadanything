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
