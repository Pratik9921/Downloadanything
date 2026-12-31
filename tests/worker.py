"""Offline checks for the long-lived resolver and quality-preserving YouTube lookup."""
import contextlib, io, json
from unittest.mock import patch
import resolve

url='https://www.youtube.com/watch?v=Abc-123_789'
def fixture(self,url,download=False):
    assert not download
    args=self.params.get('extractor_args',{}).get('youtube',{})
    limited=set(args.get('player_skip',[])).intersection({'webpage','configs'})
    height=360 if limited else 1080
    return dict(formats=[dict(url='https://media.example.org/a.mp4',vcodec='h264',acodec='aac',ext='mp4',height=height)])
with patch.object(resolve.YoutubeDL,'extract_info',fixture):
    assert resolve.lookup('fake',url)[0]['quality']==1080
with patch.object(resolve.YoutubeDL,'extract_info',side_effect=[{},fixture(type('Y',(),{'params':{}})(),url)]) as mock:
    assert resolve.lookup('fake',url)[0]['quality']==1080 and mock.call_count==2
stdout,stderr=io.StringIO(),io.StringIO()
with patch.object(resolve.sys,'stdin',io.StringIO((url+'\n')*3)),patch.object(resolve,'lookup',side_effect=[[1],Exception('private?token=SECRET'),[2]]),contextlib.redirect_stdout(stdout),contextlib.redirect_stderr(stderr):
    resolve.serve('fake')
assert [json.loads(line) for line in stdout.getvalue().splitlines()]==[[1],[],[2]]
assert 'SECRET' not in stderr.getvalue()
print('Worker reuse, error recovery, privacy and YouTube selection passed')

def fast_session(self,link,download=False):
    assert list(self._ies)==['Youtube']
    assert self.params['extractor_retries']==0 and self.params['socket_timeout']==5
    skip=self.params['extractor_args']['youtube']['skip']
    assert 'dash' in skip and 'hls' not in skip
    return fixture(self,link)

with patch.object(resolve.YoutubeDL,'extract_info',fast_session):
    assert resolve.lookup('fake',url)[0]['quality']==1080

calls=[]
def recover(self,link,download=False):
    calls.append(len(self._ies))
    if len(calls)==1:raise resolve.DownloadError('timed out')
    assert 'extractor_args' not in self.params or not self.params['extractor_args']
    return fixture(self,link)
with patch.object(resolve.YoutubeDL,'extract_info',recover):
    assert resolve.lookup('fake',url)[0]['quality']==1080
    assert len(calls)==2 and calls[0]==1 and calls[1]>1
print('YouTube single extractor, HLS and timeout recovery passed')
