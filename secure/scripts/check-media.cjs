// Deterministic page fixtures. No network, accounts or live videos.
const vm=require('node:vm');
const fs=require('node:fs');
const path=require('node:path');
const assert=require('node:assert/strict');
const assets=path.join(__dirname,'../app/src/main/assets/secure-video');
const script=name=>fs.readFileSync(path.join(assets,name+'.js'),'utf8');
const id='abcDE012345', url='https://m.youtube.com/watch?v='+id;
const file='https://cdn.googlevideo.com/videoplayback?mime=video%2Fmp4';
const audio='https://cdn.googlevideo.com/videoplayback?mime=audio%2Fmp4';
const combined={url:file+'&itag=18',mimeType:'video/mp4; codecs="avc1, mp4a"',width:640,height:360};
const track={url:file,mimeType:'video/mp4; codecs="avc1"',width:1920,height:1080};
const sound={url:audio,mimeType:'audio/mp4; codecs="mp4a"',bitrate:128000};
const info={videoDetails:{videoId:id,title:'Test } { " '},playabilityStatus:{status:'OK'},
  streamingData:{formats:[combined],adaptiveFormats:[track,sound]}};
const el={currentSrc:'blob:test',paused:false,ended:false,readyState:4,getAttribute:()=>null,querySelectorAll:()=>[]};
let hits=0;
const button={getClientRects:()=>[1],getAttribute:()=>null,closest:()=>null,click:()=>++hits};
const hooks={}, doc={scripts:[],querySelector:()=>null,querySelectorAll:q=>
  q==='video,audio'?[el]:q.startsWith('ytm-')?[button]:[],addEventListener:(e,f)=>hooks[e]=f};
const event=[], env={URL,document:doc,performance:{getEntriesByType:()=>[],getEntriesByName:()=>[]},
 location:new URL(url),self:1,top:1,setTimeout:f=>f(),clearTimeout(){},addEventListener(){},
 __securePlayback:x=>event.push(x)};
vm.createContext(env);
vm.runInContext(script('inspect'),env);
function scan(v=info) {
  doc.scripts=[{textContent:'var ytInitialPlayerResponse = '+JSON.stringify(v)+';other();'}];
  return JSON.parse(JSON.stringify(env.__secureInspect()));
}
let result=scan();
assert.deepEqual(result[1].map(x=>x[5]),['pair','combined','audio']);
assert.equal(result[1][0][6],audio);
assert.equal(result[1][1][0],combined.url);
assert.equal(hits,0);
assert.equal(result[3],true);
assert.equal(env.__secureInspect(true),true);
assert.equal(hits,1);
const blocked=[
 {...info,videoDetails:{videoId:'abcdeeeeeee'}},
 {...info,videoDetails:{videoId:id,isLive:true}},
 {...info,playabilityStatus:{status:'LOGIN_REQUIRED'}},
 {...info,streamingData:{formats:[{...combined,signatureCipher:'test'}]}},
 {...info,streamingData:{formats:[{...combined,drmFamilies:['protected']}]}},
 {...info,streamingData:{adaptiveFormats:[track]}}
];
for(const item of blocked)assert.deepEqual(scan(item)[1],[]);
vm.runInContext(script('playback'),env);
hooks.playing();
el.paused=true; hooks.pause();
assert.deepEqual(event,[true,false]);
env.location=new URL('https://media.example.org/watch');
el.currentSrc='https://media.example.org/clip.mp4';el.paused=false;
assert.equal(scan()[1][0][0],el.currentSrc);
assert.equal(scan()[1].length,1);
const webView='('+script('inspect').split(' = ').slice(1).join(' = ').trim().slice(0,-1)+')()';
assert.equal(vm.runInContext(webView,env)[1][0][0],el.currentSrc);
console.log('PASS · page scan, current video, file pairing, playback events and exclusions');

(async()=>{
  let reads=0;
  env.AbortController=AbortController;
  env.TextDecoder=TextDecoder;
  env.location=new URL(url);
  el.currentSrc='blob:test';
  doc.scripts=[{textContent:'var ytInitialPlayerResponse = '+JSON.stringify(blocked[0])}];
  env.fetch=async(target,opts)=>{
    assert.equal(target,url);
    assert.equal(opts.credentials,'omit');
    assert.equal(opts.redirect,'error');
    reads++;
    return new Response('<script>window["ytInitialPlayerResponse"] = '+JSON.stringify(info)+';</script>',
      {headers:{'Content-Type':'text/html'}});
  };
  assert.equal(env.__secureInspect()[1].length,0);
  assert.equal(reads,0);
  const fresh=await env.__secureInspect(false,true);
  assert.equal(fresh[1][0][6],audio);
  assert.equal(reads,1);
  doc.scripts=[{textContent:'var ytInitialPlayerResponse = '+JSON.stringify(blocked[2])}];
  assert.equal((await env.__secureInspect(false,true))[1].length,0);
  assert.equal(reads,1);
  env.location=new URL('https://m.youtube.com.example.org/watch?v='+id);
  await env.__secureInspect(false,true);
  assert.equal(reads,1);
  console.log('PASS · one public document request for a navigation with stale metadata');
})().catch(e=>{console.error(e);process.exitCode=1});
